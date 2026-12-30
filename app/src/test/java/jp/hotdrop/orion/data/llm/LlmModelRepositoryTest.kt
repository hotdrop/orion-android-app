package jp.hotdrop.orion.data.llm

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LlmModelRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { folder.newFolder("llm") }
    private val allocations = mutableListOf<Long>()
    private val files by lazy {
        LlmModelRepository(
            root = root,
            cache = folder.newFolder("cache"),
            allocateBytes = { descriptor, bytes ->
                assertTrue(descriptor.valid())
                allocations.add(bytes)
                if (bytes == Long.MAX_VALUE) throw IOException("容量不足")
            },
        )
    }

    private suspend fun install(
        text: String,
        size: Long? = null,
        validate: suspend (File) -> Unit = {},
    ) {
        files.install(
            name = "$text.litertlm",
            size = size,
            source = text.byteInputStream(),
            onProgress = {},
            validate = validate,
        )
    }

    @Test
    fun replacesOnlyAfterValidationAndRemovesOnlyOwnedFiles() = runBlocking {
        val original = folder.newFile("original.litertlm")
        install("old")
        install("new") { candidate ->
            assertEquals("old", files.model.readText())
            assertEquals("new", candidate.readText())
        }
        assertEquals("new.litertlm", files.info()?.name)
        assertEquals(listOf("current"), root.list()?.toList())
        files.cache.mkdirs()
        files.cache.resolve("data").writeText("cache")
        files.remove()
        assertEquals(0L, files.cacheBytes())
        assertTrue(original.isFile)
        assertFalse(files.model.exists())
    }

    @Test
    fun reservesSpaceOnlyForKnownSizesAndPreservesModelOnAllocationFailure() = runBlocking {
        install("old")
        assertTrue(allocations.isEmpty())
        install("new", size = 3L)
        assertEquals(listOf(3L), allocations)
        val failure = runCatching { install("large", size = Long.MAX_VALUE) }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals("new", files.model.readText())
        assertFalse(root.resolve("staging").exists())
    }

    @Test
    fun invalidOrIncompleteInputPreservesPreviousModel() = runBlocking {
        install("old")
        assertTrue(runCatching { install("invalid") { error("invalid") } }.isFailure)
        assertTrue(runCatching { install("short", 100) }.isFailure)
        assertTrue(runCatching { install("") }.isFailure)
        assertEquals("old", files.model.readText())
        assertEquals(listOf("current"), root.list()?.toList())
    }

    @Test
    fun cancelledVerificationDiscardsStaging() = runBlocking {
        install("old")
        val started = CompletableDeferred<Unit>()
        val copy = launch {
            install("new") {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        started.await()
        copy.cancelAndJoin()
        assertEquals("old", files.model.readText())
        assertFalse(root.resolve("staging").exists())
    }

    @Test
    fun interruptedSwapRestoresOnlyIfNewVersionWasNotPublished() = runBlocking {
        install("old")
        val previous = root.resolve("previous")
        assertTrue(root.resolve("current").renameTo(previous))
        root.resolve("staging").mkdir()
        files.recover()
        assertEquals("old", files.model.readText())
        previous.mkdir()
        files.recover()
        assertFalse(previous.exists())
        assertEquals("old", files.model.readText())
    }

    @Test
    fun concurrentRemovalIsRejectedAndCancellationReleasesLock() = runBlocking {
        install("old")
        val started = CompletableDeferred<Unit>()
        val engine = object : InferenceEngine {
            var closed = false
            override fun open(model: File, cache: File) = Unit
            override fun close() {
                closed = true
            }

            override suspend fun generate(systemPrompt: String, prompt: String): InferenceResult {
                started.complete(Unit)
                awaitCancellation()
            }
        }
        val repository = DefaultLocalLlmRepository(
            files = files,
            source = ModelSource { _, _, _, _ -> error("unexpected import") },
            engine = engine,
            dispatcher = Dispatchers.Default,
        )
        repository.restore()
        assertEquals(EnginePhase.STANDBY, repository.state.value.phase)
        repository.load()
        val job = launch { repository.diagnose() }
        started.await()
        assertTrue(runCatching { repository.remove() }.isFailure)
        assertTrue(files.model.exists())
        assertFalse(engine.closed)
        job.cancelAndJoin()
        assertEquals(EnginePhase.ONLINE, repository.state.value.phase)
        repository.remove()
        assertTrue(engine.closed)
        assertEquals(EnginePhase.OFFLINE, repository.state.value.phase)
    }
}
