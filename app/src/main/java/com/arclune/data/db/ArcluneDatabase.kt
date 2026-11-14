package com.arclune.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        FavoriteEntity::class,
        PlaylistEntity::class,
        PlaylistSongEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
        SavedProviderTrackEntity::class,
        LyricsEntity::class,
        PlaybackSessionEntity::class,
        AppUsageSessionEntity::class
    ],
    version = 9,
    exportSchema = false
)
abstract class ArcluneDatabase : RoomDatabase() {
    abstract fun favoriteDao(): FavoriteDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun playlistSongDao(): PlaylistSongDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao
    abstract fun savedProviderTrackDao(): SavedProviderTrackDao
    abstract fun lyricsDao(): LyricsDao
    abstract fun playbackSessionDao(): PlaybackSessionDao
    abstract fun appUsageSessionDao(): AppUsageSessionDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `downloads` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `providerItemId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT,
                        `sourceUrl` TEXT,
                        `destinationPath` TEXT,
                        `status` TEXT NOT NULL,
                        `progress` INTEGER NOT NULL,
                        `totalBytes` INTEGER,
                        `downloadedBytes` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        `errorMessage` TEXT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_downloads_provider_providerItemId` ON `downloads` (`provider`, `providerItemId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_status` ON `downloads` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_downloads_createdAt` ON `downloads` (`createdAt`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_provider_tracks` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `provider` TEXT NOT NULL,
                        `providerTrackId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT,
                        `artworkUrl` TEXT,
                        `durationMs` INTEGER NOT NULL,
                        `previewUrl` TEXT,
                        `genres` TEXT NOT NULL,
                        `releaseDate` TEXT,
                        `licenseUrl` TEXT,
                        `extraMetadata` TEXT NOT NULL,
                        `savedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_saved_provider_tracks_provider_providerTrackId` ON `saved_provider_tracks` (`provider`, `providerTrackId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_provider_tracks_savedAt` ON `saved_provider_tracks` (`savedAt`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `playlists` ADD COLUMN `coverPath` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `durationMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `localAudioUri` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `isDownloaded` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `artworkUrl` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `localArtworkUri` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `lyrics` (
                        `providerTrackId` TEXT PRIMARY KEY NOT NULL,
                        `lyricsType` TEXT NOT NULL,
                        `plainText` TEXT,
                        `syncedLyricsJson` TEXT,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_lyrics_providerTrackId` ON `lyrics` (`providerTrackId`)")
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `lyrics` ADD COLUMN `offsetMs` INTEGER NOT NULL DEFAULT 0")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `playback_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `songId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artist` TEXT NOT NULL,
                        `album` TEXT NOT NULL DEFAULT '',
                        `artworkUri` TEXT DEFAULT NULL,
                        `playlistId` INTEGER DEFAULT NULL,
                        `playedAt` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL DEFAULT 0,
                        `listenedMs` INTEGER NOT NULL DEFAULT 0,
                        `isQualifyingPlay` INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_sessions_playedAt` ON `playback_sessions` (`playedAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_sessions_songId` ON `playback_sessions` (`songId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_sessions_artist` ON `playback_sessions` (`artist`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_sessions_playlistId` ON `playback_sessions` (`playlistId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_usage_sessions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `startTime` INTEGER NOT NULL,
                        `endTime` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_app_usage_sessions_startTime` ON `app_usage_sessions` (`startTime`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_app_usage_sessions_endTime` ON `app_usage_sessions` (`endTime`)")
            }
        }

        /**
         * Phase 1.3: version 6 and 7 share an identical schema (the 3→8 jump
         * added no 6→7 delta), but without this step Room has no upgrade path
         * and `fallbackToDestructiveMigration` would silently wipe the whole
         * database for any pre-existing v6-or-earlier install. No-op by
         * correctness, not by omission.
         */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Intentionally empty: no schema change between 6 and 7.
            }
        }
    }
}
