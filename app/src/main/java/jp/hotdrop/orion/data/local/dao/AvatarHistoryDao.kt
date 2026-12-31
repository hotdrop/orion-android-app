package jp.hotdrop.orion.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import jp.hotdrop.orion.data.local.entity.AvatarHistory
import jp.hotdrop.orion.model.AvatarSource
import jp.hotdrop.orion.model.AvatarTopic

/** 同じKeywordの直近の出典を残し、発言後の編集や削除を追跡する。 */
data class AvatarKeyword(
    val display: String,
    val topic: AvatarTopic,
    val id: String,
    val version: Long,
) {
    fun source() = AvatarSource(topic, id, version)
}

/** 履歴の読み書きと、発言に必要な集計だけを行う。本文・メモ・下書き本文は返さない。 */
@Dao
interface AvatarHistoryDao {
    @Query("SELECT * FROM avatar_history WHERE id = 1")
    suspend fun history(): AvatarHistory?

    @Upsert
    suspend fun save(value: AvatarHistory)

    @Query("SELECT count(*) FROM reports WHERE isNew = 1")
    suspend fun unread(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM focus_draft)")
    suspend fun hasDraft(): Boolean

    @Query("SELECT count(*) FROM signals WHERE createdAt >= :start AND createdAt <= :now")
    suspend fun todaySignals(start: Long, now: Long): Int

    @Query("SELECT id FROM reports ORDER BY updatedAt DESC, rowid DESC LIMIT 3")
    suspend fun latestReports(): List<String>

    @Query(
        """
        WITH recent AS (
            SELECT k.display, k.normalized, 'SIGNAL' AS topic, CAST(s.id AS TEXT) AS id, s.updatedAt AS version
            FROM signal_keywords k JOIN signals s ON s.id = k.signalId
            UNION ALL
            SELECT k.display, k.normalized, 'FOCUS', CAST(f.id AS TEXT), f.updatedAt
            FROM focus_keywords k JOIN focuses f ON f.id = k.focusId
            ORDER BY version DESC LIMIT 100
        )
        SELECT display, topic, id, max(version) AS version FROM recent
        GROUP BY normalized ORDER BY count(*) DESC, version DESC LIMIT 5
        """,
    )
    suspend fun keywords(): List<AvatarKeyword>

    @Query("SELECT updatedAt FROM signals WHERE id = :id")
    suspend fun signalVersion(id: Long): Long?

    @Query("SELECT updatedAt FROM focuses WHERE id = :id")
    suspend fun focusVersion(id: Long): Long?

    @Query("SELECT updatedAt FROM reports WHERE id = :id")
    suspend fun reportVersion(id: String): Long?
}
