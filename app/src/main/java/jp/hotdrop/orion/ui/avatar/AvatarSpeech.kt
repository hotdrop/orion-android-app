package jp.hotdrop.orion.ui.avatar

import android.os.SystemClock
import android.util.Log
import dagger.Lazy
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import jp.hotdrop.orion.BuildConfig
import jp.hotdrop.orion.data.AvatarMemoryRepository
import jp.hotdrop.orion.data.AvatarVisit
import jp.hotdrop.orion.data.llm.AvatarInference
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.data.llm.EnginePhase
import jp.hotdrop.orion.data.llm.LocalLlmRepository
import jp.hotdrop.orion.model.AvatarMood
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.FusionMood
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 認証済みの前面スコープに推論を一件だけ持つ。画面移動や仕草の変化で考え直さない。 */
internal class AvatarSpeech @Inject constructor(
    private val repository: Lazy<LocalLlmRepository>,
    private val monitor: EngineMonitor,
    private val memory: AvatarMemoryRepository,
) {
    private val builder = AvatarPromptBuilder()
    private val waiting = MutableStateFlow<AvatarLine?>(null)
    val pending = waiting.asStateFlow()
    private var host: CoroutineScope? = null
    private var job: Job? = null
    private var expiry: Job? = null
    private var showing = false
    private var lastReply: Long? = null
    private var date: LocalDate? = null
    private var expectedMood: FusionMood? = null
    private var trace: AvatarInference? = null
    private var greeted = false
    var beforeResonance: FusionMood? = null

    /** 完了通知の有無や購読開始の順序に依存せず、最初に利用可能になった時点で出迎える。 */
    fun attach(scope: CoroutineScope, mood: StateFlow<AvatarMood>, previous: AvatarVisit?) {
        host = scope
        scope.launch {
            monitor.state.collect { state ->
                if (state.phase != EnginePhase.ONLINE && !state.avatarGenerating) {
                    discard("エンジンの状態が変化")
                }
                if (!greeted && state.phase == EnginePhase.ONLINE && state.error == null) {
                    request(SpeechRequest(trigger = AvatarTopic.GREETING, mood = mood.value.mood, previous = previous))
                }
            }
        }
        scope.launch {
            memory.workCompleted.collect { source ->
                request(SpeechRequest(trigger = source.topic, mood = mood.value.mood, source = source))
            }
        }
    }

    fun detach() {
        host = null
        job?.cancel()
        discard("バックグラウンド移行")
        closed()
    }

    /** 非同期処理に入る前に排他を決める。入力や共鳴中も古い要求をキューに置かない。 */
    fun request(request: SpeechRequest): Boolean {
        val scope = host ?: return false
        val state = monitor.state.value
        if (state.phase != EnginePhase.ONLINE || state.error != null) return false
        if (job?.isCompleted == false || showing || waiting.value != null) return false
        val now = SystemClock.uptimeMillis()
        if (request.trigger == AvatarTopic.TAP && lastReply?.let { now - it < REPLY_INTERVAL_MS } == true) {
            return false
        }
        // ONLINEの通知より先にタップが届いても、最初の推論は挨拶にする。
        if (!greeted && request.trigger != AvatarTopic.GREETING) return false
        if (request.trigger == AvatarTopic.GREETING) greeted = true
        if (BuildConfig.DEBUG) {
            trace = AvatarInference(
                trigger = request.trigger.name,
                mood = request.mood.name,
                system = "",
                prompt = "",
            )
            update("PREPARING", "記憶の取得")
        }
        job = scope.launch {
            try {
                generate(request)
            } catch (cancelled: CancellationException) {
                update("CANCELLED", "操作または画面状態による中止")
                throw cancelled
            } catch (failure: Exception) {
                // 例外本文にはプロンプトや記録を含み得るため、処理段階と型だけを表示する。
                val stage = trace?.reason ?: "推論"
                if (BuildConfig.DEBUG) {
                    // 例外本文を含めず、RoomやSDK内の失敗箇所を追えるようにする。
                    val frames = failure.stackTrace.take(6).joinToString("\n")
                    Log.w(TAG, "${failure.javaClass.simpleName}\n$frames")
                }
                update("FAILED", "${stage}に失敗（${failure.javaClass.simpleName}）")
            }
        }
        return true
    }

    private suspend fun generate(request: SpeechRequest) {
        val engine = monitor.state.value
        val context = memory.context(
            now = System.currentTimeMillis(),
            related = request.trigger,
            includeRecords = request.selectsTopic,
        )
        if (request.source != null && !memory.valid(request.source)) {
            update("DISCARDED", "記録が変化")
            return
        }
        if (monitor.state.value !== engine) {
            update("CANCELLED", "準備中にエンジンの状態が変化")
            return
        }
        update("PREPARING", "プロンプトの作成")
        var retry: SpeechRejection? = null
        repeat(2) { index ->
            val prompt = builder.build(
                request = request,
                context = context,
                now = Instant.now(),
                retry = retry,
            )
            if (BuildConfig.DEBUG) {
                trace = AvatarInference(
                    trigger = request.trigger.name,
                    mood = request.mood.name,
                    system = prompt.system,
                    prompt = prompt.user,
                    retry = index,
                )
                update("GENERATING")
            }
            val result = repository.get().generate(systemPrompt = prompt.system, prompt = prompt.user)
            val parsed = prompt.parse(result.text, context.recentWords)
            val choice = parsed.choice
            val label = choice?.let {
                val index = prompt.choices.indexOf(it)
                if (prompt.choices.size > 1) "${'A' + index} / ${it.topic}" else it.topic.name
            }
            trace = trace?.copy(result = result, topic = label)
            val reason = parsed.reason
            if (reason != null) {
                update("REJECTED", parsed.rejectionLabel)
                if (!request.shouldRetry(reason, retryCount = index)) return
                retry = reason
                return@repeat
            }
            checkNotNull(choice)
            date = prompt.date
            expectedMood = request.mood.takeIf {
                request.trigger == AvatarTopic.RESONANCE || request.trigger == AvatarTopic.TAP ||
                    request.trigger == AvatarTopic.FLURRY
            }
            val lifetime = when {
                choice.unread != null -> 120_000L
                request.spontaneous || choice.episode != null -> 300_000L
                else -> INPUT_PAUSE_MS
            }
            val line = AvatarLine(
                text = parsed.text,
                created = SystemClock.uptimeMillis(),
                lifetime = lifetime,
                choice = choice,
            )
            waiting.value = line
            update("PENDING")
            expiry = host?.launch {
                delay(lifetime + 1)
                if (waiting.value === line) discard("表示期限切れ")
            }
            return
        }
    }

    /** 入力待ちの間にも時刻・編集・削除・気分は変化する。表示直前に再照合する。 */
    suspend fun accept(line: AvatarLine, mood: () -> FusionMood): Boolean {
        val choice = line.choice
        val now = System.currentTimeMillis()
        val current = try {
            memory.stillCurrent(
                source = choice.source,
                unread = choice.unread,
                todaySignals = choice.todaySignals,
                draft = choice.draft,
                resonances = choice.resonances,
                now = now,
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
        if (waiting.value !== line) return false
        if (!current || date != LocalDate.now() || choice.episode?.weight(now) == 0 ||
            (expectedMood != null && expectedMood != mood()) || monitor.state.value.phase != EnginePhase.ONLINE
        ) {
            discard("状況・記録・記憶が変化")
            return false
        }
        expiry?.cancel()
        waiting.value = null
        showing = true
        update("DISPLAYING")
        return true
    }

    fun discard(reason: String) {
        if (waiting.value == null) return
        expiry?.cancel()
        waiting.value = null
        update("DISCARDED", reason)
    }

    fun spoken() {
        lastReply = SystemClock.uptimeMillis()
        update("ACCEPTED", "全文表示")
    }

    fun closed() {
        if (showing && trace?.status == "DISPLAYING") update("DISCARDED", "復号中に終了")
        showing = false
    }

    private fun update(status: String, reason: String? = null) {
        val next = trace?.copy(status = status, reason = reason) ?: return
        trace = next
        monitor.trace(next)
        if (BuildConfig.DEBUG) {
            val timing = next.result?.let { " first=${it.firstOutputMs}ms total=${it.elapsedMs}ms" }.orEmpty()
            Log.d(TAG, "${next.trigger} $status retry=${next.retry}$timing ${reason.orEmpty()}")
        }
    }

    private companion object {
        const val TAG = "AvatarSpeech"
    }
}
