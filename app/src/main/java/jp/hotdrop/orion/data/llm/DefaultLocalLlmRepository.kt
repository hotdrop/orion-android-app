package jp.hotdrop.orion.data.llm

import android.net.Uri
import java.io.File
import kotlin.time.measureTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 推論中の交換・削除や二重ロードを防ぐ。UIスレッドではSDKもファイルも触らない。
 * 終了処理まで排他を維持し、呼び出し元のキャンセル後も実際の状態を再取得する。
 */
internal class DefaultLocalLlmRepository(
    private val files: LlmModelRepository,
    private val source: ModelSource,
    private val engine: InferenceEngine,
    private val dispatcher: CoroutineDispatcher,
    private val monitor: EngineMonitor,
) : LocalLlmRepository {
    private val mutableState = monitor.current
    override val state = monitor.state
    private val lock = Mutex()
    private var loaded = false

    @Volatile
    private var speech: Job? = null

    suspend fun restore() = operation(EnginePhase.CHECKING) {
        files.recover()
    }

    override suspend fun install(uri: Uri) = operation(EnginePhase.COPYING) {
        release()
        source.copyDocument(
            files = files,
            uri = uri,
            onProgress = { bytes ->
                if (bytes - state.value.copiedBytes >= PROGRESS_STEP) {
                    mutableState.value = state.value.copy(copiedBytes = bytes)
                }
            },
            validate = { candidate ->
                mutableState.value = state.value.copy(phase = EnginePhase.VERIFYING)
                files.clearCache()
                try {
                    initialize(candidate)
                } finally {
                    release()
                    files.clearCache()
                }
            },
        )
        mutableState.value = state.value.copy(loadMs = null, diagnostic = null)
    }

    override suspend fun load() = operation(EnginePhase.LOADING) {
        if (!loaded) loadModel()
    }

    /** 起動時の復旧や復帰直前の解放だけを待つ。別の操作やエラーの上に自動LOADを重ねない。 */
    override suspend fun loadAutomatically() {
        when (state.value.phase) {
            EnginePhase.CHECKING, EnginePhase.RELEASING, EnginePhase.STANDBY -> Unit
            else -> return
        }
        val ready = lock.withLock { state.value }
        if (ready.phase != EnginePhase.STANDBY || ready.error != null) return
        if (!withContext(Dispatchers.IO) { files.shouldRestoreLoad() }) return
        // ファイル確認中に利用者が別の操作を開始したら、そちらを優先する。
        if (state.value !== ready) return
        operation(EnginePhase.LOADING, notify = false) {
            // SDKの初期化開始後は画面を離れても設定の復元まで完了させる。
            // 異常終了時の起動ループを防ぐため、成功時だけ再設定する。
            withContext(NonCancellable) {
                files.rememberLoad(enabled = false)
                loadModel()
            }
        }
    }

    private suspend fun loadModel() {
        val duration = measureTime { initialize(files.model) }
        mutableState.value = state.value.copy(loadMs = duration.inWholeMilliseconds)
        files.rememberLoad(enabled = true)
    }

    private suspend fun initialize(model: File) {
        check(model.isFile) { "モデルを登録してください。" }
        withContext(dispatcher) {
            engine.open(model, files.cache)
            loaded = true
        }
    }

    override suspend fun unload(automatic: Boolean) = operation(EnginePhase.RELEASING, notify = !automatic) {
        if (!automatic) files.rememberLoad(enabled = false)
        release()
    }

    private suspend fun release() {
        withContext(NonCancellable + dispatcher) {
            if (loaded) {
                engine.close()
                loaded = false
            }
        }
    }

    override suspend fun remove() = operation(EnginePhase.REMOVING) {
        release()
        files.remove()
        mutableState.value = EngineState(phase = EnginePhase.REMOVING)
    }

    override suspend fun clearCache() = operation(EnginePhase.CLEARING) {
        release()
        files.clearCache()
    }

    override suspend fun diagnose() = operation(EnginePhase.GENERATING) {
        val result = infer(
            systemPrompt = "日本語で一文だけ答えてください。",
            prompt = "オリオン座の三つ星について短く説明してください。",
        )
        check(result.text.isNotBlank()) { "出力がありません。" }
        mutableState.value = state.value.copy(diagnostic = result)
    }

    /** 発言は割り込み可能な子ジョブに限定し、呼び出し元や診断を巻き込まない。 */
    override suspend fun generate(systemPrompt: String, prompt: String) = coroutineScope {
        operation(EnginePhase.GENERATING, notify = false, avatar = true) {
            infer(systemPrompt = systemPrompt, prompt = prompt)
        }
    }

    private suspend fun infer(systemPrompt: String, prompt: String): InferenceResult {
        check(loaded) { "先にLOADしてください。" }
        return withContext(dispatcher) {
            engine.generate(systemPrompt = systemPrompt, prompt = prompt)
        }
    }

    /** 待ち行列に古い削除要求などを残さず、操作中の新規要求は受け付けない。 */
    private suspend fun <T> operation(
        phase: EnginePhase,
        notify: Boolean = true,
        avatar: Boolean = false,
        block: suspend () -> T,
    ): T {
        // SDKが会話を閉じるまではロックを解放しない。待機中もメインスレッドは塞がない。
        if (!avatar) speech?.cancelAndJoin()
        check(lock.tryLock()) { "別の処理を実行中です。" }
        var succeeded = false
        try {
            if (avatar) speech = currentCoroutineContext().job
            val initial = state.value
            mutableState.value = initial.copy(
                phase = phase,
                copiedBytes = 0,
                avatarGenerating = avatar,
                diagnostic = if (!avatar && phase == EnginePhase.GENERATING) null else initial.diagnostic,
                error = null,
            )
            val result = withContext(Dispatchers.IO) { block() }
            succeeded = true
            return result
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            if (!avatar) report(state.value.phase, failure)
            throw failure
        } catch (failure: LinkageError) {
            if (!avatar) report(state.value.phase, failure)
            throw IllegalStateException("推論ライブラリを読み込めません。", failure)
        } finally {
            try {
                // ONLINEの通知から解錠までにメインスレッドへの復帰待ちを挟まない。
                withContext(NonCancellable) {
                    mutableState.value = withContext(Dispatchers.IO) { refreshedState() }
                    if (succeeded && notify) monitor.finish(phase)
                }
            } finally {
                if (avatar) speech = null
                lock.unlock()
            }
        }
    }

    private fun report(phase: EnginePhase, failure: Throwable) {
        val reason = failure.message?.take(180) ?: failure.javaClass.simpleName
        mutableState.value = state.value.copy(error = "${phase.name} 失敗　$reason")
    }

    private fun refreshedState(): EngineState {
        val model = try {
            files.info()
        } catch (failure: Exception) {
            report(EnginePhase.CHECKING, failure)
            state.value.model
        }
        val phase = when {
            loaded -> EnginePhase.ONLINE
            model != null -> EnginePhase.STANDBY
            else -> EnginePhase.OFFLINE
        }
        return state.value.copy(
            avatarGenerating = false,
            model = model,
            phase = phase,
            cacheBytes = files.cacheBytes(),
        )
    }

    private companion object {
        const val PROGRESS_STEP = 16L * 1024 * 1024
    }
}

/**
 * 診断画面ではRepositoryが公開するエラーを表示する。キャンセルは親へ伝播する。
 */
internal suspend fun runEngineCommand(block: suspend () -> Unit) {
    try {
        block()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // 失敗後の状態と再試行操作はEngineStateから復元する。
    }
}
