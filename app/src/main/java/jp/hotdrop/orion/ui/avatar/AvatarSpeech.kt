package jp.hotdrop.orion.ui.avatar

import android.os.SystemClock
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
    private var previous: AvatarVisit? = null
    var beforeResonance: FusionMood? = null

    /** 復帰時の自動LOADでは挨拶を繰り返さない。未ロード時はSDKを初期化しない。 */
    fun attach(scope: CoroutineScope, mood: StateFlow<AvatarMood>) {
        host = scope
        scope.launch {
            memory.workCompleted.collect { source ->
                request(SpeechRequest(trigger = source.topic, mood = mood.value.mood, source = source))
            }
        }
        scope.launch {
            monitor.state.collect { state ->
                if (state.phase != EnginePhase.ONLINE && !state.avatarGenerating) {
                    discard("エンジンの状態が変化")
                }
            }
        }
    }

    fun greet(previous: AvatarVisit?, mood: FusionMood) {
        if (greeted) return
        this.previous = previous
        greeted = request(SpeechRequest(trigger = AvatarTopic.GREETING, mood = mood, previous = previous))
    }

    /** 初回の手動LOADで初めて話せる場合も、同じ起動中に二度出迎えない。 */
    fun onLoaded(mood: FusionMood) {
        greet(previous, mood)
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
        job = scope.launch {
            try {
                generate(request)
            } catch (cancelled: CancellationException) {
                update("CANCELLED", "操作または画面状態による中止")
                throw cancelled
            } catch (_: Exception) {
                // SDK例外に含まれ得るプロンプトや記録をログや永続状態に出さない。
                update("FAILED", "情報取得または推論に失敗")
            }
        }
        return true
    }

    private suspend fun generate(request: SpeechRequest) {
        val engine = monitor.state.value
        trace = null
        val context = memory.context(
            now = System.currentTimeMillis(),
            related = request.trigger,
            includeRecords = request.retryable,
        )
        if (monitor.state.value !== engine) return
        if (request.source != null && !memory.valid(request.source)) return
        val attempts = if (request.retryable) 2 else 1
        repeat(attempts) { index ->
            val prompt = builder.build(
                request = request,
                context = context,
                now = Instant.now(),
                retry = index > 0,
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
            if (choice == null || parsed.reason != null) {
                update("REJECTED", parsed.reason)
                return@repeat
            }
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
    }
}
