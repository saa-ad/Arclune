package com.arclune.data.db

import android.content.Context
import androidx.room.Room
import androidx.work.WorkManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context
    ): ArcluneDatabase {
        return Room.databaseBuilder(
            context,
            ArcluneDatabase::class.java,
            "arclune.db"
        )
            .addMigrations(ArcluneDatabase.MIGRATION_1_2, ArcluneDatabase.MIGRATION_2_3)
            .build()
    }

    @Provides
    fun provideFavoriteDao(db: ArcluneDatabase): FavoriteDao = db.favoriteDao()

    @Provides
    fun providePlaylistDao(db: ArcluneDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun providePlaylistSongDao(db: ArcluneDatabase): PlaylistSongDao = db.playlistSongDao()

    @Provides
    fun provideHistoryDao(db: ArcluneDatabase): HistoryDao = db.historyDao()

    @Provides
    fun provideDownloadDao(db: ArcluneDatabase): DownloadDao = db.downloadDao()

    @Provides
    fun provideSavedProviderTrackDao(db: ArcluneDatabase): SavedProviderTrackDao =
        db.savedProviderTrackDao()

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)
}
