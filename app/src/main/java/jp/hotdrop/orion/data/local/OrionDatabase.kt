package jp.hotdrop.orion.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import jp.hotdrop.orion.data.local.dao.AvatarHistoryDao
import jp.hotdrop.orion.data.local.dao.IncomingIntelligenceDao
import jp.hotdrop.orion.data.local.dao.SignalFocusDao
import jp.hotdrop.orion.data.local.entity.AvatarHistory
import jp.hotdrop.orion.data.local.entity.FocusCheckpointEntity
import jp.hotdrop.orion.data.local.entity.FocusDraftEntity
import jp.hotdrop.orion.data.local.entity.FocusEntity
import jp.hotdrop.orion.data.local.entity.FocusKeywordEntity
import jp.hotdrop.orion.data.local.entity.IncomingIntelligenceEntity
import jp.hotdrop.orion.data.local.entity.SignalEntity
import jp.hotdrop.orion.data.local.entity.SignalKeywordEntity

@Database(
    entities = [
        AvatarHistory::class,
        SignalEntity::class,
        FocusEntity::class,
        SignalKeywordEntity::class,
        FocusKeywordEntity::class,
        FocusDraftEntity::class,
        FocusCheckpointEntity::class,
        IncomingIntelligenceEntity::class,
    ],
    version = 4,
    exportSchema = true,
)
abstract class OrionDatabase : RoomDatabase() {
    abstract fun avatarHistoryDao(): AvatarHistoryDao

    abstract fun signalFocusDao(): SignalFocusDao

    abstract fun incomingIntelligenceDao(): IncomingIntelligenceDao

    companion object {
        const val DATABASE_NAME = "orion.db"
    }
}

/** 読み取りから書き込みまで直列化し、他の画面で確定した実績を上書きしない。 */
internal suspend fun OrionDatabase.updateHistory(change: (AvatarHistory) -> AvatarHistory) {
    withTransaction {
        val dao = avatarHistoryDao()
        val current = dao.history() ?: AvatarHistory()
        val next = change(current)
        if (next != current) dao.save(next)
    }
}
