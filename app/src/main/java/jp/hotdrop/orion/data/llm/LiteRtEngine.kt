package jp.hotdrop.orion.data.llm

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import java.io.File
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect

/** CPUでの短文診断に限定し、生成チャンク数をトークン数として扱わない。 */
internal class LiteRtEngine : InferenceEngine {
    private var engine: Engine? = null

    override fun open(model: File, cache: File) {
        check(engine == null)
        check(cache.isDirectory || cache.mkdirs())
        val config = EngineConfig(
            modelPath = model.absolutePath,
            backend = Backend.CPU(),
            maxNumTokens = 1024,
            cacheDir = cache.absolutePath,
        )
        val candidate = Engine(config)
        try {
            candidate.initialize()
            engine = candidate
        } catch (failure: Throwable) {
            try {
                candidate.close()
            } catch (cleanup: Exception) {
                failure.addSuppressed(cleanup)
            }
            throw failure
        }
    }

    override suspend fun generate(systemPrompt: String, prompt: String): InferenceResult {
        val config = ConversationConfig(systemInstruction = Contents.of(systemPrompt))
        val start = TimeSource.Monotonic.markNow()
        checkNotNull(engine).createConversation(config).use { conversation ->
            val output = StringBuilder()
            var first: Long? = null
            try {
                conversation.sendMessageAsync(prompt).collect { message ->
                    val chunk = message.toString()
                    if (chunk.isNotBlank() && first == null) first = start.elapsedNow().inWholeMilliseconds
                    output.append(chunk)
                }
            } catch (cancelled: CancellationException) {
                conversation.cancelProcess()
                throw cancelled
            }
            return InferenceResult(
                text = output.toString().trim(),
                firstOutputMs = checkNotNull(first) { "出力がありません。" },
                elapsedMs = start.elapsedNow().inWholeMilliseconds,
            )
        }
    }

    override fun close() {
        engine?.close()
        engine = null
    }
}
