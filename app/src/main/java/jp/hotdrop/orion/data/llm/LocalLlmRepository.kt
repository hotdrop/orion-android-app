package jp.hotdrop.orion.data.llm

import android.net.Uri
import java.io.File
import kotlinx.coroutines.flow.StateFlow

enum class EnginePhase {
    CHECKING, OFFLINE, COPYING, VERIFYING, STANDBY, LOADING, ONLINE, GENERATING, RELEASING, REMOVING, CLEARING
}

data class InferenceResult(
    val text: String,
    val firstOutputMs: Long,
    val elapsedMs: Long,
)

data class EngineState(
    val phase: EnginePhase = EnginePhase.CHECKING,
    val model: ModelInfo? = null,
    val cacheBytes: Long = 0,
    val copiedBytes: Long = 0,
    val loadMs: Long? = null,
    val diagnostic: InferenceResult? = null,
    val error: String? = null,
    val avatarGenerating: Boolean = false,
) {
    val busy: Boolean
        get() = phase != EnginePhase.OFFLINE && phase != EnginePhase.STANDBY && phase != EnginePhase.ONLINE
}

/** 端末内の推論窓口。操作失敗はstateに反映し、生成の呼び出し元には例外も返す。 */
interface LocalLlmRepository {
    val state: StateFlow<EngineState>
    suspend fun install(uri: Uri)
    suspend fun load()
    suspend fun loadAutomatically()
    suspend fun unload(automatic: Boolean = false)
    suspend fun remove()
    suspend fun clearCache()
    suspend fun diagnose()
    suspend fun generate(systemPrompt: String, prompt: String): InferenceResult
}

/** SDKのハンドルは専用スレッドでのみ操作し、会話は生成ごとに破棄する。 */
internal interface InferenceEngine : AutoCloseable {
    fun open(model: File, cache: File)
    suspend fun generate(systemPrompt: String, prompt: String): InferenceResult
}
