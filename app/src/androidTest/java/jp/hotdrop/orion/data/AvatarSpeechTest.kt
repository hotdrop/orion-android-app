package jp.hotdrop.orion.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dagger.Lazy
import java.io.File
import jp.hotdrop.orion.data.llm.DefaultLocalLlmRepository
import jp.hotdrop.orion.data.llm.EngineMonitor
import jp.hotdrop.orion.data.llm.InferenceEngine
import jp.hotdrop.orion.data.llm.InferenceResult
import jp.hotdrop.orion.data.llm.LlmModelRepository
import jp.hotdrop.orion.data.local.AvatarJournal
import jp.hotdrop.orion.data.local.OrionDatabase
import jp.hotdrop.orion.model.AvatarMood
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.ui.avatar.AvatarSpeech
import jp.hotdrop.orion.ui.avatar.SpeechRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** 実際のRoomと推論の排他を通し、ローカルモデルの出力だけを置き換える。 */
class AvatarSpeechTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun manualLoadStartsGreeting() = checkGreeting(automatic = false, alreadyOnline = false)

    @Test
    fun autoLoadWithoutCompletionEventStartsGreeting() = checkGreeting(automatic = true, alreadyOnline = false)

    @Test
    fun onlineBeforeAttachStartsGreeting() = checkGreeting(automatic = false, alreadyOnline = true)

    private fun checkGreeting(automatic: Boolean, alreadyOnline: Boolean) = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, OrionDatabase::class.java).build()
        val journal = Room.inMemoryDatabaseBuilder(context, AvatarJournal::class.java).build()
        val memory = AvatarMemoryRepository(db, journal)
        val monitor = EngineMonitor()
        val files = LlmModelRepository(folder.newFolder(), folder.newFolder()) { _, _ -> }
        val answers = ArrayDeque(listOf("English", "A|おはようございます。", "記録しましたね。", "English"))
        val engine = object : InferenceEngine {
            override fun open(model: File, cache: File) = Unit
            override fun close() = Unit
            override suspend fun generate(systemPrompt: String, prompt: String) =
                InferenceResult(text = answers.removeFirst(), firstOutputMs = 120, elapsedMs = 340)
        }
        val llm = DefaultLocalLlmRepository(
            files = files,
            source = { _, _, _, _ -> error("unexpected import") },
            engine = engine,
            dispatcher = Dispatchers.Default,
            monitor = monitor,
        )
        val speech = AvatarSpeech(Lazy { llm }, monitor, memory)
        val session = Job()
        val mood = FusionMood.CALM
        try {
            withTimeout(15_000L) {
                val scope = CoroutineScope(coroutineContext + session)
                val moods = MutableStateFlow(AvatarMood(mood, System.currentTimeMillis()))
                if (!alreadyOnline) {
                    speech.attach(scope, moods, previous = null)
                    assertFalse(speech.request(SpeechRequest(AvatarTopic.TAP, mood)))
                }
                files.install(
                    name = "test.litertlm",
                    size = null,
                    source = "fake".byteInputStream(),
                    onProgress = {},
                    validate = {},
                )
                if (automatic) {
                    files.rememberLoad(enabled = true)
                    llm.restore()
                    llm.loadAutomatically()
                } else {
                    llm.load()
                }
                if (alreadyOnline) speech.attach(scope, moods, previous = null)
                assertFalse(speech.request(SpeechRequest(AvatarTopic.RESONANCE, mood)))
                val greeting = speech.pending.filterNotNull().first()
                assertEquals("おはようございます。", greeting.text)
                assertEquals("GREETING", monitor.inference.value?.trigger)
                assertEquals(1, monitor.inference.value?.retry)
                assertTrue(speech.accept(greeting) { mood })
                speech.spoken()
                speech.closed()
                assertEquals("ACCEPTED", monitor.inference.value?.status)
                assertFalse(speech.request(SpeechRequest(AvatarTopic.TAP, mood)))
                val records = SignalFocusRepository(db, memory)
                val id = records.saveSignal(null, "private", "Kotlin")
                val pending = speech.pending.filterNotNull().first()
                assertFalse(checkNotNull(monitor.inference.value).prompt.contains("private"))
                records.deleteSignal(id)
                assertFalse(speech.accept(pending) { mood })
                assertEquals("DISCARDED", monitor.inference.value?.status)
                assertTrue(speech.request(SpeechRequest(AvatarTopic.FLURRY, mood)))
                val rejected = monitor.inference.filterNotNull().first { it.status == "REJECTED" }
                assertEquals(0, rejected.retry)
                assertEquals("English", rejected.result?.text)
                assertTrue(answers.isEmpty())
            }
        } finally {
            speech.detach()
            session.cancelAndJoin()
            journal.close()
            db.close()
        }
    }
}
