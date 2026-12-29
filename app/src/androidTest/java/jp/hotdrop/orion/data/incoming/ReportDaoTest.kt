package jp.hotdrop.orion.data.incoming

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import jp.hotdrop.orion.data.IncomingIntelligenceRepository
import jp.hotdrop.orion.data.local.OrionDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportDaoTest {
    @Test
    fun editingKeepsPersonalFieldsAndDeletionIsScopedToOneReport() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            OrionDatabase::class.java,
        ).build()
        try {
            val repository = IncomingIntelligenceRepository(db.incomingIntelligenceDao())
            val source = "# Weekly\n\n本文  \n"
            val id = repository.save(id = null, markdown = source).id
            val other = repository.save(id = null, markdown = source).id
            assertNotEquals(id, other)
            val before = checkNotNull(repository.find(id))
            assertTrue(before.isNew)
            assertEquals(source, before.markdown)
            repository.markRead(id)
            repository.toggleFavorite(id)
            repository.saveMemo(id = id, memo = "note")
            repository.save(id = id, markdown = "# Revised")
            val edited = checkNotNull(repository.find(id))
            assertEquals("Revised", edited.title)
            assertEquals(before.createdAt, edited.createdAt)
            assertEquals("note", edited.memo)
            assertTrue(edited.isFavorite)
            assertFalse(edited.isNew)
            repository.delete(id)
            assertNull(repository.find(id))
            assertEquals(other, repository.observe().first().single().id)
        } finally {
            db.close()
        }
    }
}
