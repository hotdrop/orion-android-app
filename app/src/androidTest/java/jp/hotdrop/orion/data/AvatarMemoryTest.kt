package jp.hotdrop.orion.data

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import java.time.LocalDate
import jp.hotdrop.orion.data.local.AvatarJournal
import jp.hotdrop.orion.data.local.MIGRATION_3_4
import jp.hotdrop.orion.data.local.OrionDatabase
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.EPISODE_MS
import jp.hotdrop.orion.model.FusionMood
import jp.hotdrop.orion.model.HOUR_MS
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AvatarMemoryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private inline fun <T : RoomDatabase> T.withDatabase(block: (T) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }

    @get:Rule
    val helper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        OrionDatabase::class.java,
    )

    @Test
    fun migrationSeedsOnlyExistingWork() {
        val name = "avatar-migration"
        helper.createDatabase(name, 3).use { db ->
            db.execSQL("INSERT INTO signals VALUES (1,'a',1,2), (2,'b',4,5)")
            db.execSQL("INSERT INTO focuses VALUES (1,'analysis','note',3,4)")
        }
        helper.runMigrationsAndValidate(name, 4, true, MIGRATION_3_4).use { db ->
            db.query("SELECT met, signals, focuses, reports, resonances FROM avatar_history").use {
                assertTrue(it.moveToFirst())
                assertEquals(LocalDate.of(2026, 12, 31).toEpochDay(), it.getLong(0))
                assertEquals(listOf(2, 1, 0, 0), (1..4).map(it::getInt))
                assertFalse(it.moveToNext())
            }
        }
    }

    @Test
    fun restartRestoresOnlyLiveMemoriesAndLongTermSurvivesWithoutJournal() = runBlocking {
        val name = "avatar-history-test"
        val file = context.noBackupFilesDir.resolve("avatar-journal-test.db")
        fun open() = Room.databaseBuilder(context, OrionDatabase::class.java, name).build()
        fun journal() = Room.databaseBuilder(context, AvatarJournal::class.java, file.absolutePath).build()
        val time = 1_800_000_000_000L
        try {
            open().withDatabase { db ->
                assertEquals(4, db.openHelper.readableDatabase.version)
                journal().withDatabase { log ->
                    val memory = AvatarMemoryRepository(db, log)
                    memory.visit(time)
                    memory.resonate(now = time, mood = FusionMood.DEPRESSED, manual = false)
                    memory.spoken(now = time, topic = AvatarTopic.RESONANCE, words = "test")
                    assertTrue(file.exists())
                }
            }
            open().withDatabase { db ->
                journal().withDatabase { log ->
                    val memory = AvatarMemoryRepository(db, log)
                    assertEquals(listOf("test"), memory.context(time + HOUR_MS - 1).recentWords)
                    val expired = memory.context(time + HOUR_MS)
                    assertTrue(expired.recentWords.isEmpty())
                    assertEquals(FusionMood.DEPRESSED, expired.memory?.mood)
                    assertEquals(AvatarTopic.RESONANCE, memory.context(time + EPISODE_MS - 1).memory?.topic)
                    memory.visit(time + EPISODE_MS)
                    assertNull(memory.context(time + EPISODE_MS).memory)
                }
                Room.inMemoryDatabaseBuilder(context, AvatarJournal::class.java).build().withDatabase { fresh ->
                    val restored = AvatarMemoryRepository(db, fresh).context(time + EPISODE_MS)
                    assertEquals(1L, restored.history.resonances)
                    assertEquals(0, restored.todayResonances)
                    assertTrue(restored.recentWords.isEmpty())
                }
            }
        } finally {
            context.deleteDatabase(name)
            android.database.sqlite.SQLiteDatabase.deleteDatabase(file)
        }
    }

    @Test
    fun wordsAndTopicsExpireSeparatelyAndManualLoadKeepsFirstDate() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, OrionDatabase::class.java).build().withDatabase { db ->
            Room.inMemoryDatabaseBuilder(context, AvatarJournal::class.java).build().withDatabase { log ->
                val memory = AvatarMemoryRepository(db, log)
                val now = System.currentTimeMillis()
                memory.spoken(now = now, topic = AvatarTopic.GREETING, words = "test")
                assertNull(memory.context(now).history.firstWords)
                assertNull(memory.context(now).memory)
                assertEquals(AvatarTopic.GREETING, memory.context(now + HOUR_MS).memory?.topic)
                assertNull(memory.context(now + EPISODE_MS).memory)
                memory.awaken(now)
                val day = LocalDate.now().toEpochDay()
                memory.awaken(now + 24 * HOUR_MS)
                val later = memory.context(now + 24 * HOUR_MS)
                assertEquals(day, later.history.firstAwakening)
                assertTrue(later.recentWords.isEmpty())
            }
        }
    }

    @Test
    fun editingAndDeletingInvalidatesOnlyRelatedFacts() = runBlocking {
        Room.inMemoryDatabaseBuilder(context, OrionDatabase::class.java).build().withDatabase { db ->
            Room.inMemoryDatabaseBuilder(context, AvatarJournal::class.java).build().withDatabase { log ->
                val memory = AvatarMemoryRepository(db, log)
                val reports = IncomingIntelligenceRepository(db, memory)
                val records = SignalFocusRepository(db, memory)
                val now = System.currentTimeMillis()
                memory.resonate(now = now, mood = FusionMood.DEPRESSED, manual = true)
                val id = reports.save(id = null, markdown = "# Orbit\nsecret").id
                val source = memory.context(System.currentTimeMillis()).headings.keys.single()
                memory.spoken(now = now, topic = AvatarTopic.REPORT, words = "Orbit", source = source)
                reports.save(id = id, markdown = "secret\n~~~\n# hidden\n~~~")
                val edited = memory.context(System.currentTimeMillis())
                assertTrue(edited.headings.isEmpty())
                assertTrue(edited.recentWords.isEmpty())
                assertEquals(1, edited.unread)
                reports.markRead(id)
                reports.delete(id)
                val signal = records.saveSignal(null, "secret", "Kotlin")
                val draft = checkNotNull(records.beginAnalysis())
                assertTrue(memory.context(System.currentTimeMillis()).hasDraft)
                val focus = records.completeAnalysis(draft.copy(analysis = "secret", note = "secret"))
                val current = memory.context(System.currentTimeMillis())
                assertFalse(current.hasDraft)
                assertEquals(1, current.todaySignals)
                val keyword = current.keywords.single()
                assertEquals("Kotlin", keyword.display)
                memory.spoken(
                    now = System.currentTimeMillis(),
                    topic = AvatarTopic.SIGNAL,
                    words = "Kotlin",
                    source = keyword.source(),
                )
                records.saveSignal(id = signal, body = "changed", keywords = "Compose")
                val revised = memory.context(System.currentTimeMillis())
                assertTrue(revised.recentWords.isEmpty())
                assertEquals("Compose", revised.keywords.single().display)
                assertFalse(current.toString().contains("secret"))
                records.deleteSignal(signal)
                records.deleteFocus(focus)
                val after = memory.context(System.currentTimeMillis())
                assertEquals(AvatarTopic.RESONANCE, after.memory?.topic)
                assertNull(after.history.firstRecovery)
                assertNull(after.lastWork)
                assertEquals(1L, after.history.signals)
                assertEquals(1L, after.history.focuses)
                assertEquals(1L, after.history.reports)
                (1..5).map { async { records.saveSignal(null, "test", "") } }.awaitAll()
                assertEquals(6L, memory.context(System.currentTimeMillis()).history.signals)
            }
        }
    }
}
