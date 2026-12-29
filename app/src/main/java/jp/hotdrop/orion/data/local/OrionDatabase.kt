package jp.hotdrop.orion.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import jp.hotdrop.orion.data.local.dao.IncomingIntelligenceDao
import jp.hotdrop.orion.data.local.dao.SignalFocusDao
import jp.hotdrop.orion.data.local.entity.FocusCheckpointEntity
import jp.hotdrop.orion.data.local.entity.FocusDraftEntity
import jp.hotdrop.orion.data.local.entity.FocusEntity
import jp.hotdrop.orion.data.local.entity.FocusKeywordEntity
import jp.hotdrop.orion.data.local.entity.IncomingIntelligenceEntity
import jp.hotdrop.orion.data.local.entity.SignalEntity
import jp.hotdrop.orion.data.local.entity.SignalKeywordEntity

@Database(
    entities = [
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
    abstract fun signalFocusDao(): SignalFocusDao

    abstract fun incomingIntelligenceDao(): IncomingIntelligenceDao

    companion object {
        const val DATABASE_NAME = "orion.db"
    }
}
