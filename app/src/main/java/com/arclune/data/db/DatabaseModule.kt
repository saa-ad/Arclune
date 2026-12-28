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
            .addMigrations(
                ArcluneDatabase.MIGRATION_1_2,
                ArcluneDatabase.MIGRATION_2_3,
                ArcluneDatabase.MIGRATION_3_4,
                ArcluneDatabase.MIGRATION_4_5,
                ArcluneDatabase.MIGRATION_5_6,
                ArcluneDatabase.MIGRATION_6_7,
                ArcluneDatabase.MIGRATION_7_8,
                ArcluneDatabase.MIGRATION_8_9,
                ArcluneDatabase.MIGRATION_9_10,
                ArcluneDatabase.MIGRATION_10_11,
                ArcluneDatabase.MIGRATION_11_12,
                ArcluneDatabase.MIGRATION_12_13,
                ArcluneDatabase.MIGRATION_13_14
            )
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
    fun provideLyricsDao(db: ArcluneDatabase): LyricsDao = db.lyricsDao()

    @Provides
    fun providePlaybackSessionDao(db: ArcluneDatabase): PlaybackSessionDao = db.playbackSessionDao()

    @Provides
    fun provideAppUsageSessionDao(db: ArcluneDatabase): AppUsageSessionDao = db.appUsageSessionDao()

    @Provides
    fun provideSavedAlbumDao(db: ArcluneDatabase): SavedAlbumDao = db.savedAlbumDao()

    @Provides
    fun provideFollowedArtistDao(db: ArcluneDatabase): FollowedArtistDao = db.followedArtistDao()

    @Provides
    fun provideSearchHistoryDao(db: ArcluneDatabase): SearchHistoryDao = db.searchHistoryDao()

    @Provides
    fun provideBookmarkDao(db: ArcluneDatabase): BookmarkDao = db.bookmarkDao()

    @Provides
    @Singleton
    fun provideWorkManager(@ApplicationContext context: Context): WorkManager =
        WorkManager.getInstance(context)
}
