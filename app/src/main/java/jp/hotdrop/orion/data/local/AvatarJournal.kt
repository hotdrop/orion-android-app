package jp.hotdrop.orion.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import jp.hotdrop.orion.model.AvatarEpisode
import jp.hotdrop.orion.model.AvatarSource
import jp.hotdrop.orion.model.AvatarTopic
import jp.hotdrop.orion.model.FusionMood

/** 発言の全文と出来事は別行。過去を語った場合も出来事の発生時刻を更新しない。 */
@Entity(tableName = "memories")
data class MemoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topic: AvatarTopic,
    val occurred: Long,
    val mood: FusionMood? = null,
    @Embedded(prefix = "source_") val source: AvatarSource? = null,
    val words: String? = null,
) {
    fun episode() = AvatarEpisode(
        topic = topic,
        occurred = occurred,
        mood = mood,
        source = source,
    )
}

/** 期限外と時計が戻って未来になった行は読み出し時にも除外する。 */
@Dao
interface JournalDao {
    @Insert
    suspend fun add(entry: MemoryEntry)

    @Query(
        """
        DELETE FROM memories WHERE occurred > :now OR occurred <= :episodes
            OR (words IS NOT NULL AND occurred <= :speech)
        """,
    )
    suspend fun prune(now: Long, episodes: Long, speech: Long)

    @Query(
        """
        SELECT * FROM memories WHERE occurred BETWEEN :episodes + 1 AND :now
            AND (words IS NULL OR occurred > :speech)
        ORDER BY occurred DESC, id DESC
        """,
    )
    suspend fun available(now: Long, episodes: Long, speech: Long): List<MemoryEntry>

    @Query("DELETE FROM memories WHERE source_topic = :topic AND source_id = :id")
    suspend fun forget(topic: AvatarTopic, id: String)

    @Query("DELETE FROM memories WHERE topic = 'READING' AND words IS NULL")
    suspend fun forgetReading()
}

/** Androidのバックアップはファイル単位なので、期限付きの記憶だけを別のDBに置く。 */
@Database(entities = [MemoryEntry::class], version = 1, exportSchema = true)
abstract class AvatarJournal : RoomDatabase() {
    abstract fun entries(): JournalDao
}
