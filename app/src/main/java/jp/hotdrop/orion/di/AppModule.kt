package jp.hotdrop.orion.di

import android.content.Context
import androidx.room.Room
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import jp.hotdrop.orion.data.local.AvatarJournal
import jp.hotdrop.orion.data.local.MIGRATION_1_2
import jp.hotdrop.orion.data.local.MIGRATION_2_3
import jp.hotdrop.orion.data.local.MIGRATION_3_4
import jp.hotdrop.orion.data.local.OrionDatabase

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides
    @Singleton
    fun provideJournal(@ApplicationContext context: Context): AvatarJournal =
        Room.databaseBuilder(
            context,
            AvatarJournal::class.java,
            context.noBackupFilesDir.resolve("avatar-journal.db").absolutePath,
        ).build()

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): OrionDatabase =
        Room.databaseBuilder(
            context,
            OrionDatabase::class.java,
            OrionDatabase.DATABASE_NAME,
        ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
            .build()
}
