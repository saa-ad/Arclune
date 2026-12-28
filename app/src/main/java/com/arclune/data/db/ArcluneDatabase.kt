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
        AppUsageSessionEntity::class,
        SavedAlbumEntity::class,
        FollowedArtistEntity::class,
        SearchHistoryEntity::class,
        BookmarkEntity::class
    ],
    version = 14,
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
    abstract fun savedAlbumDao(): SavedAlbumDao
    abstract fun followedArtistDao(): FollowedArtistDao
    abstract fun searchHistoryDao(): SearchHistoryDao
    abstract fun bookmarkDao(): BookmarkDao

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

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `saved_provider_tracks` ADD COLUMN `trackNumber` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `saved_provider_tracks` ADD COLUMN `discNumber` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `saved_provider_tracks` ADD COLUMN `language` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `saved_provider_tracks` ADD COLUMN `providerAlbumId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `saved_provider_tracks` ADD COLUMN `providerArtistId` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `providerAlbumId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `providerArtistId` TEXT DEFAULT NULL")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `trackNumber` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `discNumber` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `year` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `genres` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `downloads` ADD COLUMN `language` TEXT DEFAULT NULL")
            }
        }

        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_albums` (
                        `albumKey` TEXT NOT NULL,
                        `canonicalReleaseId` TEXT DEFAULT NULL,
                        `localAlbumId` TEXT DEFAULT NULL,
                        `providerId` TEXT DEFAULT NULL,
                        `providerAlbumId` TEXT DEFAULT NULL,
                        `routeToken` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `artistName` TEXT NOT NULL,
                        `artworkUrl` TEXT DEFAULT NULL,
                        `year` INTEGER NOT NULL DEFAULT 0,
                        `trackCount` INTEGER NOT NULL DEFAULT 0,
                        `editionTag` TEXT DEFAULT NULL,
                        `releaseType` TEXT DEFAULT NULL,
                        `savedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`albumKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_albums_localAlbumId` ON `saved_albums` (`localAlbumId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_albums_providerId_providerAlbumId` ON `saved_albums` (`providerId`, `providerAlbumId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_saved_albums_savedAt` ON `saved_albums` (`savedAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `followed_artists` (
                        `artistKey` TEXT NOT NULL,
                        `canonicalArtistId` TEXT DEFAULT NULL,
                        `localArtistId` TEXT DEFAULT NULL,
                        `providerId` TEXT DEFAULT NULL,
                        `providerArtistId` TEXT DEFAULT NULL,
                        `routeToken` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `artworkUrl` TEXT DEFAULT NULL,
                        `followedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`artistKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_followed_artists_localArtistId` ON `followed_artists` (`localArtistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_followed_artists_providerId_providerArtistId` ON `followed_artists` (`providerId`, `providerArtistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_followed_artists_followedAt` ON `followed_artists` (`followedAt`)")
            }
        }

        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `search_history` (
                        `query` TEXT PRIMARY KEY NOT NULL,
                        `searchedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_search_history_searchedAt` ON `search_history` (`searchedAt`)")
            }
        }

        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `bookmarks` (
                        `bookmarkKey` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `canonicalId` TEXT NOT NULL,
                        `localId` TEXT,
                        `providerId` TEXT,
                        `providerItemId` TEXT,
                        `routeToken` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `subtitle` TEXT NOT NULL,
                        `artworkUrl` TEXT,
                        `year` INTEGER NOT NULL,
                        `releaseDate` TEXT,
                        `trackCount` INTEGER NOT NULL,
                        `durationMs` INTEGER NOT NULL,
                        `editionTag` TEXT,
                        `releaseType` TEXT,
                        `extraMetadata` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        PRIMARY KEY(`bookmarkKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_entityType` ON `bookmarks` (`entityType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_createdAt` ON `bookmarks` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_localId` ON `bookmarks` (`localId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_bookmarks_providerId_providerItemId` ON `bookmarks` (`providerId`, `providerItemId`)")

                // 1. Saved provider-backed favorites (canonicalized via saved_provider_tracks)
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `bookmarks` (
                        `bookmarkKey`, `entityType`, `canonicalId`, `localId`, `providerId`,
                        `providerItemId`, `routeToken`, `title`, `subtitle`, `artworkUrl`,
                        `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`,
                        `releaseType`, `extraMetadata`, `createdAt`
                    )
                    SELECT
                        'song:canon:' || LOWER(TRIM(s.provider)) || ':' || TRIM(s.providerTrackId),
                        'SONG',
                        LOWER(TRIM(s.provider)) || ':' || TRIM(s.providerTrackId),
                        f.songId,
                        LOWER(TRIM(s.provider)),
                        TRIM(s.providerTrackId),
                        f.songId,
                        s.title,
                        s.artist,
                        s.artworkUrl,
                        0,
                        s.releaseDate,
                        0,
                        s.durationMs,
                        NULL,
                        NULL,
                        '',
                        f.addedAt
                    FROM `favorites` f
                    INNER JOIN `saved_provider_tracks` s ON f.songId = 'saved_' || s.id
                    WHERE TRIM(s.provider) != '' AND TRIM(s.providerTrackId) != ''
                    """.trimIndent()
                )

                // 2. Download-backed favorites (canonicalized via downloads)
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `bookmarks` (
                        `bookmarkKey`, `entityType`, `canonicalId`, `localId`, `providerId`,
                        `providerItemId`, `routeToken`, `title`, `subtitle`, `artworkUrl`,
                        `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`,
                        `releaseType`, `extraMetadata`, `createdAt`
                    )
                    SELECT
                        'song:canon:' || LOWER(TRIM(d.provider)) || ':' || TRIM(d.providerItemId),
                        'SONG',
                        LOWER(TRIM(d.provider)) || ':' || TRIM(d.providerItemId),
                        f.songId,
                        LOWER(TRIM(d.provider)),
                        TRIM(d.providerItemId),
                        f.songId,
                        d.title,
                        d.artist,
                        COALESCE(NULLIF(d.localArtworkUri, ''), d.artworkUrl),
                        d.year,
                        NULL,
                        0,
                        d.durationMs,
                        NULL,
                        NULL,
                        '',
                        f.addedAt
                    FROM `favorites` f
                    INNER JOIN `downloads` d ON f.songId = 'download_' || d.id
                    WHERE TRIM(d.provider) != '' AND TRIM(d.providerItemId) != ''
                    """.trimIndent()
                )

                // 3. Remaining favorites (device, curated, raw provider:trackId, or unresolved legacy ids).
                // Preserved non-destructively so BookmarksRepository can hydrate live or show fallback.
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `bookmarks` (
                        `bookmarkKey`, `entityType`, `canonicalId`, `localId`, `providerId`,
                        `providerItemId`, `routeToken`, `title`, `subtitle`, `artworkUrl`,
                        `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`,
                        `releaseType`, `extraMetadata`, `createdAt`
                    )
                    SELECT
                        CASE
                            WHEN instr(f.songId, ':') > 1
                                 AND f.songId NOT LIKE 'file:%'
                                 AND f.songId NOT LIKE 'content:%'
                                 AND f.songId NOT LIKE 'http:%'
                                 AND f.songId NOT LIKE 'https:%'
                                 AND f.songId NOT LIKE 'full:%'
                                 AND f.songId NOT LIKE 'online:%'
                                 AND f.songId NOT LIKE 'preview:%'
                            THEN 'song:canon:' || LOWER(substr(f.songId, 1, instr(f.songId, ':') - 1)) || ':' || substr(f.songId, instr(f.songId, ':') + 1)
                            ELSE 'song:local:' || f.songId
                        END,
                        'SONG',
                        CASE
                            WHEN instr(f.songId, ':') > 1
                                 AND f.songId NOT LIKE 'file:%'
                                 AND f.songId NOT LIKE 'content:%'
                                 AND f.songId NOT LIKE 'http:%'
                                 AND f.songId NOT LIKE 'https:%'
                                 AND f.songId NOT LIKE 'full:%'
                                 AND f.songId NOT LIKE 'online:%'
                                 AND f.songId NOT LIKE 'preview:%'
                            THEN LOWER(substr(f.songId, 1, instr(f.songId, ':') - 1)) || ':' || substr(f.songId, instr(f.songId, ':') + 1)
                            ELSE f.songId
                        END,
                        f.songId,
                        CASE
                            WHEN instr(f.songId, ':') > 1
                                 AND f.songId NOT LIKE 'file:%'
                                 AND f.songId NOT LIKE 'content:%'
                                 AND f.songId NOT LIKE 'http:%'
                                 AND f.songId NOT LIKE 'https:%'
                                 AND f.songId NOT LIKE 'full:%'
                                 AND f.songId NOT LIKE 'online:%'
                                 AND f.songId NOT LIKE 'preview:%'
                            THEN LOWER(substr(f.songId, 1, instr(f.songId, ':') - 1))
                            ELSE NULL
                        END,
                        CASE
                            WHEN instr(f.songId, ':') > 1
                                 AND f.songId NOT LIKE 'file:%'
                                 AND f.songId NOT LIKE 'content:%'
                                 AND f.songId NOT LIKE 'http:%'
                                 AND f.songId NOT LIKE 'https:%'
                                 AND f.songId NOT LIKE 'full:%'
                                 AND f.songId NOT LIKE 'online:%'
                                 AND f.songId NOT LIKE 'preview:%'
                            THEN substr(f.songId, instr(f.songId, ':') + 1)
                            ELSE NULL
                        END,
                        f.songId,
                        '',
                        '',
                        NULL,
                        0,
                        NULL,
                        0,
                        0,
                        NULL,
                        NULL,
                        '',
                        f.addedAt
                    FROM `favorites` f
                    WHERE NOT EXISTS (
                        SELECT 1 FROM `saved_provider_tracks` s WHERE f.songId = 'saved_' || s.id
                    )
                    AND NOT EXISTS (
                        SELECT 1 FROM `downloads` d WHERE f.songId = 'download_' || d.id
                    )
                    """.trimIndent()
                )

                // 4. Saved albums -> ALBUM bookmarks
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `bookmarks` (
                        `bookmarkKey`, `entityType`, `canonicalId`, `localId`, `providerId`,
                        `providerItemId`, `routeToken`, `title`, `subtitle`, `artworkUrl`,
                        `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`,
                        `releaseType`, `extraMetadata`, `createdAt`
                    )
                    SELECT
                        'album:' || albumKey,
                        'ALBUM',
                        COALESCE(NULLIF(canonicalReleaseId, ''), albumKey),
                        localAlbumId,
                        providerId,
                        providerAlbumId,
                        routeToken,
                        title,
                        artistName,
                        artworkUrl,
                        year,
                        NULL,
                        trackCount,
                        0,
                        editionTag,
                        releaseType,
                        '',
                        savedAt
                    FROM `saved_albums`
                    """.trimIndent()
                )

                // 5. Followed artists -> ARTIST bookmarks
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `bookmarks` (
                        `bookmarkKey`, `entityType`, `canonicalId`, `localId`, `providerId`,
                        `providerItemId`, `routeToken`, `title`, `subtitle`, `artworkUrl`,
                        `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`,
                        `releaseType`, `extraMetadata`, `createdAt`
                    )
                    SELECT
                        'artist:' || artistKey,
                        'ARTIST',
                        COALESCE(NULLIF(canonicalArtistId, ''), artistKey),
                        localArtistId,
                        providerId,
                        providerArtistId,
                        routeToken,
                        name,
                        '',
                        artworkUrl,
                        0,
                        NULL,
                        0,
                        0,
                        NULL,
                        NULL,
                        '',
                        followedAt
                    FROM `followed_artists`
                    """.trimIndent()
                )

                // 6. Legacy "Bookmarks" playlist tracks (non-destructive copy; playlist left intact)
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `bookmarks` (
                        `bookmarkKey`, `entityType`, `canonicalId`, `localId`, `providerId`,
                        `providerItemId`, `routeToken`, `title`, `subtitle`, `artworkUrl`,
                        `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`,
                        `releaseType`, `extraMetadata`, `createdAt`
                    )
                    SELECT
                        'song:canon:' || LOWER(TRIM(s.provider)) || ':' || TRIM(s.providerTrackId),
                        'SONG',
                        LOWER(TRIM(s.provider)) || ':' || TRIM(s.providerTrackId),
                        ps.songId,
                        LOWER(TRIM(s.provider)),
                        TRIM(s.providerTrackId),
                        ps.songId,
                        s.title,
                        s.artist,
                        s.artworkUrl,
                        0,
                        s.releaseDate,
                        0,
                        s.durationMs,
                        NULL,
                        NULL,
                        '',
                        p.updatedAt
                    FROM `playlist_songs` ps
                    INNER JOIN `playlists` p ON ps.playlistId = p.id
                    INNER JOIN `saved_provider_tracks` s ON ps.songId = 'saved_' || s.id
                    WHERE LOWER(TRIM(p.name)) = 'bookmarks'
                      AND TRIM(s.provider) != ''
                      AND TRIM(s.providerTrackId) != ''
                    """.trimIndent()
                )
            }
        }
    }
}
