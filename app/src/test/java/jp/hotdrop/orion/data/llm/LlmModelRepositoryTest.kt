package jp.hotdrop.orion.data.llm

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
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

    private fun repository(
        monitor: EngineMonitor = EngineMonitor(),
        onOpen: () -> Unit = {},
    ) = DefaultLocalLlmRepository(
        files = files,
        source = { _, _, _, _ -> error("unexpected import") },
        engine = object : InferenceEngine {
            override fun open(model: File, cache: File) = onOpen()
            override fun close() = Unit
            override suspend fun generate(systemPrompt: String, prompt: String): InferenceResult {
                error("unexpected inference")
            }
        },
        dispatcher = Dispatchers.Default,
        monitor = monitor,
    )

    @Test
    fun onlyLoadedModelResumesSilentlyUntilManualUnload() = runBlocking {
        install("old")
        val initial = repository()
        initial.restore()
        initial.loadAutomatically()
        assertEquals(EnginePhase.STANDBY, initial.state.value.phase)
        initial.load()
        assertTrue(files.shouldRestoreLoad())
        val monitor = EngineMonitor()
        var opens = 0
        val restarted = repository(monitor) { opens++ }
        val signals = mutableListOf<EnginePhase>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            monitor.completions.toList(signals)
        }
        try {
            restarted.restore()
            restarted.loadAutomatically()
            restarted.loadAutomatically()
            assertEquals(1, opens)
            assertEquals(EnginePhase.ONLINE, restarted.state.value.phase)
            restarted.unload(automatic = true)
            assertTrue(files.shouldRestoreLoad())
            restarted.loadAutomatically()
            assertEquals(2, opens)
            yield()
            assertTrue(signals.isEmpty())
            restarted.unload()
            restarted.loadAutomatically()
            assertFalse(files.shouldRestoreLoad())
            assertEquals(EnginePhase.STANDBY, restarted.state.value.phase)
        } finally {
            observer.cancelAndJoin()
        }
    }

    @Test
    fun failedAutoLoadStopsRetriesUntilManualSuccess() = runBlocking {
        install("old")
        files.rememberLoad(enabled = true)
        var fail = true
        val repository = repository { if (fail) error("open failed") }
        repository.restore()
        assertTrue(runCatching { repository.loadAutomatically() }.isFailure)
        assertFalse(files.shouldRestoreLoad())
        assertEquals(EnginePhase.STANDBY, repository.state.value.phase)
        assertTrue(repository.state.value.error != null)
        fail = false
        repository.load()
        assertTrue(files.shouldRestoreLoad())
        repository.remove()
        assertFalse(files.shouldRestoreLoad())
    }

    @Test
    fun autoLoadFollowsRecoveredModelButNotReplacement() = runBlocking {
        install("old")
        files.rememberLoad(enabled = true)
        assertTrue(root.resolve("current").renameTo(root.resolve("previous")))
        assertTrue(files.shouldRestoreLoad())
        files.recover()
        assertTrue(runCatching { install("invalid") { error("invalid") } }.isFailure)
        assertTrue(files.shouldRestoreLoad())
        install("replacement")
        assertFalse(files.shouldRestoreLoad())
    }

    @Test
    fun onlySuccessfulForegroundOperationsProduceCompletionSignals() = runBlocking {
        install("old")
        val monitor = EngineMonitor()
        val signals = mutableListOf<EnginePhase>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            monitor.completions.toList(signals)
        }
        var fail = true
        val repository = DefaultLocalLlmRepository(
            files = files,
            source = { _, _, _, _ -> error("unexpected import") },
            engine = object : InferenceEngine {
                override fun open(model: File, cache: File) = Unit
                override fun close() = Unit
                override suspend fun generate(systemPrompt: String, prompt: String): InferenceResult {
                    if (fail) error("failed")
                    return InferenceResult(text = "ok", firstOutputMs = 1, elapsedMs = 2)
                }
            },
            dispatcher = Dispatchers.Default,
            monitor = monitor,
        )
        try {
            repository.restore()
            repository.load()
            assertTrue(runCatching { repository.diagnose() }.isFailure)
            assertEquals(EnginePhase.ONLINE, monitor.state.value.phase)
            assertTrue(monitor.state.value.error != null)
            fail = false
            repository.diagnose()
            repository.unload()
            yield()
            assertEquals(listOf(EnginePhase.LOADING, EnginePhase.GENERATING, EnginePhase.RELEASING), signals)
            assertTrue(monitor.completions.replayCache.isEmpty())
        } finally {
            observer.cancelAndJoin()
        }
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
        val monitor = EngineMonitor()
        val repository = DefaultLocalLlmRepository(
            monitor = monitor,
            files = files,
            source = { _, _, _, _ -> error("unexpected import") },
            engine = engine,
            dispatcher = Dispatchers.Default,
        )
        repository.restore()
        assertEquals(EnginePhase.STANDBY, repository.state.value.phase)
        repository.load()
        val signals = mutableListOf<EnginePhase>()
        val observer = launch(start = CoroutineStart.UNDISPATCHED) {
            monitor.completions.toList(signals)
        }
        val job = launch { repository.diagnose() }
        started.await()
        assertTrue(runCatching { repository.remove() }.isFailure)
        assertTrue(files.model.exists())
        assertFalse(engine.closed)
        job.cancelAndJoin()
        yield()
        observer.cancelAndJoin()
        assertTrue(signals.isEmpty())
        assertEquals(EnginePhase.ONLINE, repository.state.value.phase)
        repository.remove()
        assertTrue(engine.closed)
        assertEquals(EnginePhase.OFFLINE, repository.state.value.phase)
    }
    @Test
    fun speechPreservesDiagnosticsAndYieldsToManualOperations() = runBlocking {
        install("old")
        val monitor = EngineMonitor()
        var started = CompletableDeferred<Unit>()
        val repository = DefaultLocalLlmRepository(
            files = files,
            source = { _, _, _, _ -> error("unexpected import") },
            engine = object : InferenceEngine {
                override fun open(model: File, cache: File) = Unit
                override fun close() = Unit
                override suspend fun generate(systemPrompt: String, prompt: String): InferenceResult {
                    if (prompt == "wait") {
                        started.complete(Unit)
                        awaitCancellation()
                    }
                    if (prompt == "fail") error("private text")
                    return InferenceResult(text = prompt, firstOutputMs = 1, elapsedMs = 2)
                }
            },
            dispatcher = Dispatchers.Default,
            monitor = monitor,
        )
        repository.restore()
        repository.load()
        repository.diagnose()
        val original = checkNotNull(repository.state.value.diagnostic)
        repository.generate("system", "speech")
        assertEquals(original, repository.state.value.diagnostic)
        assertTrue(runCatching { repository.generate("system", "fail") }.isFailure)
        assertEquals(original, repository.state.value.diagnostic)
        assertEquals(null, repository.state.value.error)
        val first = launch { repository.generate("system", "wait") }
        started.await()
        assertTrue(repository.state.value.avatarGenerating)
        repository.diagnose()
        first.join()
        assertTrue(first.isCancelled)
        assertFalse(repository.state.value.avatarGenerating)
        started = CompletableDeferred()
        val second = launch { repository.generate("system", "wait") }
        started.await()
        repository.unload()
        second.join()
        assertTrue(second.isCancelled)
        assertEquals(EnginePhase.STANDBY, repository.state.value.phase)
    }
}
