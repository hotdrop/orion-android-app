package jp.hotdrop.orion.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import jp.hotdrop.orion.data.local.MIGRATION_1_2
import jp.hotdrop.orion.data.local.MIGRATION_2_3
import jp.hotdrop.orion.data.local.MIGRATION_3_4
import jp.hotdrop.orion.data.local.OrionDatabase
import jp.hotdrop.orion.data.local.dao.IncomingIntelligenceDao

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OrionDatabase =
        Room.databaseBuilder(
            context,
            OrionDatabase::class.java,
            OrionDatabase.DATABASE_NAME,
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()

    @Provides
    @Singleton
    fun provideIncomingIntelligenceDao(database: OrionDatabase): IncomingIntelligenceDao =
        database.incomingIntelligenceDao()
}
