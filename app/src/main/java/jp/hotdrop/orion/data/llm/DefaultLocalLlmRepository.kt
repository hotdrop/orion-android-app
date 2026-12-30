package jp.hotdrop.orion.data.llm

import android.net.Uri
import java.io.File
import kotlin.time.measureTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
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
) : LocalLlmRepository {
    private val mutableState = MutableStateFlow(EngineState())
    override val state = mutableState.asStateFlow()
    private val lock = Mutex()
    private var loaded = false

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
        if (!loaded) {
            val duration = measureTime { initialize(files.model) }
            mutableState.value = state.value.copy(loadMs = duration.inWholeMilliseconds)
        }
    }

    private suspend fun initialize(model: File) {
        check(model.isFile) { "モデルを登録してください。" }
        withContext(dispatcher) {
            engine.open(model, files.cache)
            loaded = true
        }
    }

    override suspend fun unload() = operation(EnginePhase.RELEASING) {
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
        mutableState.value = state.value.copy(diagnostic = result)
    }

    override suspend fun generate(systemPrompt: String, prompt: String) =
        operation(EnginePhase.GENERATING) {
            infer(systemPrompt = systemPrompt, prompt = prompt)
        }

    private suspend fun infer(systemPrompt: String, prompt: String): InferenceResult {
        check(loaded) { "先にLOADしてください。" }
        return withContext(dispatcher) {
            engine.generate(systemPrompt = systemPrompt, prompt = prompt)
        }
    }

    /** 待ち行列に古い削除要求などを残さず、操作中の新規要求は受け付けない。 */
    private suspend fun <T> operation(phase: EnginePhase, block: suspend () -> T): T {
        check(lock.tryLock()) { "別の処理を実行中です。" }
        try {
            val initial = state.value
            mutableState.value = initial.copy(
                phase = phase,
                copiedBytes = 0,
                diagnostic = if (phase == EnginePhase.GENERATING) null else initial.diagnostic,
                error = null,
            )
            return withContext(Dispatchers.IO) { block() }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            report(state.value.phase, failure)
            throw failure
        } catch (failure: LinkageError) {
            report(state.value.phase, failure)
            throw IllegalStateException("推論ライブラリを読み込めません。", failure)
        } finally {
            try {
                withContext(NonCancellable + Dispatchers.IO) {
                    refresh()
                }
            } finally {
                lock.unlock()
            }
        }
    }

    private fun report(phase: EnginePhase, failure: Throwable) {
        val reason = failure.message?.take(180) ?: failure.javaClass.simpleName
        mutableState.value = state.value.copy(error = "${phase.name} 失敗　$reason")
    }

    private fun refresh() {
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
        mutableState.value = state.value.copy(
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
