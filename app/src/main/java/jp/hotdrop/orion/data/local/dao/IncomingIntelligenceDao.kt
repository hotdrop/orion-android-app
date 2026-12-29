package jp.hotdrop.orion.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import jp.hotdrop.orion.data.local.entity.IncomingIntelligenceEntity
import jp.hotdrop.orion.data.local.entity.ReportSummary
import kotlinx.coroutines.flow.Flow

/** 各操作で変更する列を限定し、別の画面で更新されたメモや既読状態を上書きしない。 */
@Dao
interface IncomingIntelligenceDao {
    @Query("SELECT id, title, createdAt, updatedAt, isNew, isFavorite, memo FROM reports ORDER BY updatedAt DESC, rowid DESC")
    fun observe(): Flow<List<ReportSummary>>

    @Query("SELECT * FROM reports WHERE id = :id")
    suspend fun find(id: String): IncomingIntelligenceEntity?

    @Insert
    suspend fun insert(report: IncomingIntelligenceEntity)

    @Query("UPDATE reports SET markdown = :markdown, title = :title, updatedAt = :now WHERE id = :id")
    suspend fun edit(id: String, markdown: String, title: String, now: Long): Int

    @Query("UPDATE reports SET isNew = 0 WHERE id = :id")
    suspend fun markRead(id: String): Int

    @Query("UPDATE reports SET isFavorite = NOT isFavorite WHERE id = :id")
    suspend fun toggleFavorite(id: String): Int

    @Query("UPDATE reports SET memo = :memo WHERE id = :id")
    suspend fun saveMemo(id: String, memo: String): Int

    @Query("DELETE FROM reports WHERE id = :id")
    suspend fun delete(id: String): Int
}
