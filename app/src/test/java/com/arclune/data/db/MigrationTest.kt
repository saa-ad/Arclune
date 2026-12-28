package com.arclune.data.db

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Migration 1->2 test without MigrationTestHelper (which requires instrumentation file handling that hangs in unit tests).
 * Verifies that MIGRATION_1_2 correctly creates the downloads table and preserves Phase 7 data by applying the migration
 * to a real v1 SupportSQLiteDatabase and querying the result.
 * This is the smallest reliable alternative for this project’s unit-test environment (isReturnDefaultValues=true).
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private fun createV1Database(): androidx.sqlite.db.SupportSQLiteDatabase {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val helper = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(null)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`songId` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`songId`))")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `playlistId` INTEGER NOT NULL, `songId` TEXT NOT NULL, `position` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlistId` ON `playlist_songs` (`playlistId`)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlistId_songId` ON `playlist_songs` (`playlistId`, `songId`)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS `playback_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `songId` TEXT NOT NULL, `playedAt` INTEGER NOT NULL)")
                        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playback_history_playedAt` ON `playback_history` (`playedAt`)")
                    }
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        return helper.writableDatabase
    }

    @Test
    fun migrate1To2_preservesFavoritesPlaylistsHistoryAndCreatesDownloads() {
        val db = createV1Database()
        // Insert Phase 7 data
        db.execSQL("INSERT INTO favorites (songId, addedAt) VALUES ('song1', 1000)")
        db.execSQL("INSERT INTO playlists (id, name, createdAt, updatedAt) VALUES (1, 'My Playlist', 1000, 1000)")
        db.execSQL("INSERT INTO playlist_songs (id, playlistId, songId, position, addedAt) VALUES (1, 1, 'song1', 0, 1000)")
        db.execSQL("INSERT INTO playback_history (id, songId, playedAt) VALUES (1, 'song1', 1000)")

        // Apply migration 1->2
        ArcluneDatabase.MIGRATION_1_2.migrate(db)

        // Verify preserved
        var cursor = db.query("SELECT * FROM favorites")
        assertThat(cursor.count).isEqualTo(1)
        cursor.close()

        cursor = db.query("SELECT * FROM playlists")
        assertThat(cursor.count).isEqualTo(1)
        cursor.close()

        cursor = db.query("SELECT * FROM playlist_songs")
        assertThat(cursor.count).isEqualTo(1)
        cursor.close()

        cursor = db.query("SELECT * FROM playback_history")
        assertThat(cursor.count).isEqualTo(1)
        cursor.close()

        // Verify downloads table exists and empty
        cursor = db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='downloads'")
        assertThat(cursor.count).isEqualTo(1)
        cursor.close()

        cursor = db.query("SELECT * FROM downloads")
        assertThat(cursor.count).isEqualTo(0)
        cursor.close()

        db.close()
    }

    @Test
    fun migrate1To2_downloadTableHasCorrectIndexesAndSchema() {
        val db = createV1Database()
        ArcluneDatabase.MIGRATION_1_2.migrate(db)

        var cursor = db.query("SELECT sql FROM sqlite_master WHERE type='table' AND name='downloads'")
        assertThat(cursor.count).isEqualTo(1)
        cursor.moveToFirst()
        val sql = cursor.getString(0)
        assertThat(sql).contains("provider")
        assertThat(sql).contains("providerItemId")
        assertThat(sql).contains("status")
        cursor.close()

        cursor = db.query("SELECT name FROM sqlite_master WHERE type='index' AND tbl_name='downloads'")
        val indexes = mutableListOf<String>()
        while (cursor.moveToNext()) {
            indexes.add(cursor.getString(0))
        }
        cursor.close()
        assertThat(indexes).contains("index_downloads_provider_providerItemId")
        assertThat(indexes).contains("index_downloads_status")
        assertThat(indexes).contains("index_downloads_createdAt")

        db.close()
    }

    @Test
    fun migrate9To10_preservesSavedTracksAndAddsMetadataColumns() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "mig9to10test.db"
        context.deleteDatabase(dbName)

        // Build exact v10 schema, strip the 5 v10 columns from saved_provider_tracks to form v9 DDL.
        val schemaDb = androidx.room.Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val tables = mutableMapOf<String, String>()
        val indices = mutableListOf<String>()
        schemaDb.openHelper.readableDatabase
            .query(androidx.sqlite.db.SimpleSQLiteQuery("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL"))
            .use { cursor ->
                while (cursor.moveToNext()) {
                    val type = cursor.getString(0)
                    val sql = cursor.getString(2)
                    if (type == "table") {
                        val name = Regex("`?(\\w+)`?\\s*\\(").find(sql)?.groupValues?.get(1) ?: cursor.getString(1)
                        tables[name] = sql
                    } else if (!sql.contains("sqlite_")) {
                        indices += sql
                    }
                }
            }
        schemaDb.close()

        var savedV9Sql = tables.getValue("saved_provider_tracks")
        for (col in listOf("trackNumber", "discNumber", "language", "providerAlbumId", "providerArtistId")) {
            savedV9Sql = savedV9Sql
                .replace(Regex(",\\s*`$col` [^,)]+"), "")
        }
        var downloadsV9Sql = tables.getValue("downloads")
        for (col in listOf("providerAlbumId", "providerArtistId", "trackNumber", "discNumber", "year", "genres", "language")) {
            downloadsV9Sql = downloadsV9Sql
                .replace(Regex(",\\s*`$col` [^,)]+"), "")
        }

        val raw = context.openOrCreateDatabase(dbName, android.content.Context.MODE_PRIVATE, null)
        tables.forEach { (name, sql) ->
            if (name != "sqlite_sequence" && name != "room_master_table" && name != "android_metadata" &&
                name != "saved_albums" && name != "followed_artists" && name != "search_history" && name != "bookmarks"
            ) {
                val ddl = when (name) {
                    "saved_provider_tracks" -> savedV9Sql
                    "downloads" -> downloadsV9Sql
                    else -> sql
                }
                raw.execSQL(ddl)
            }
        }
        indices.filterNot {
            it.contains("saved_albums") || it.contains("followed_artists") || it.contains("search_history") || it.contains("bookmarks")
        }.forEach { raw.execSQL(it) }
        raw.execSQL(
            "INSERT INTO saved_provider_tracks (id, provider, providerTrackId, title, artist, album, artworkUrl, " +
                "durationMs, previewUrl, genres, releaseDate, licenseUrl, extraMetadata, savedAt) " +
                "VALUES (11, 'jamendo', 'j11', 'Old Saved', 'Old Artist', 'Old Album', NULL, " +
                "190000, NULL, '[\"electronic\"]', '2021-01-01', NULL, '{}', 5000)"
        )
        raw.execSQL("INSERT INTO favorites (songId, addedAt) VALUES ('saved_11', 5000)")
        raw.version = 9
        raw.close()

        val upgraded = androidx.room.Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(
                ArcluneDatabase.MIGRATION_9_10,
                ArcluneDatabase.MIGRATION_10_11,
                ArcluneDatabase.MIGRATION_11_12,
                ArcluneDatabase.MIGRATION_12_13,
                ArcluneDatabase.MIGRATION_13_14
            )
            .allowMainThreadQueries()
            .build()

        val row = kotlinx.coroutines.runBlocking {
            upgraded.savedProviderTrackDao().getById(11L)
        }
        assertThat(row).isNotNull()
        row!!
        assertThat(row.title).isEqualTo("Old Saved")
        assertThat(row.artist).isEqualTo("Old Artist")
        assertThat(row.genres).isEqualTo("[\"electronic\"]")
        assertThat(row.trackNumber).isEqualTo(0)
        assertThat(row.discNumber).isEqualTo(0)
        assertThat(row.language).isNull()
        assertThat(row.providerAlbumId).isNull()
        assertThat(row.providerArtistId).isNull()
        assertThat(kotlinx.coroutines.runBlocking { upgraded.favoriteDao().isFavorite("saved_11") }).isTrue()

        upgraded.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun savedProviderTrackDataSource_roundTripsRicherMetadataThroughRoomV10() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dataSource = com.arclune.data.sources.SavedProviderTrackDataSource(
            savedTrackDao = db.savedProviderTrackDao(),
            providers = emptyList(),
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )

        val savedId = kotlinx.coroutines.runBlocking {
            dataSource.saveTrack(
                com.arclune.domain.provider.ProviderTrack(
                    providerId = "jamendo",
                    providerTrackId = "track_55",
                    title = "Midnight",
                    artist = "Synth Artist",
                    album = "Neon",
                    durationMs = 200_000L,
                    genres = listOf("synthwave", "ambient"),
                    releaseDate = "2024-03-10",
                    trackNumber = 7,
                    discNumber = 2,
                    language = "en",
                    providerAlbumId = "alb_55",
                    providerArtistId = "art_55"
                )
            )
        }

        val hydrated = kotlinx.coroutines.runBlocking { dataSource.getSavedTrackById(savedId) }!!
        assertThat(hydrated.trackNumber).isEqualTo(7)
        assertThat(hydrated.discNumber).isEqualTo(2)
        assertThat(hydrated.genre).isEqualTo("synthwave")
        assertThat(hydrated.language).isEqualTo("en")
        assertThat(hydrated.providerAlbumId).isEqualTo("alb_55")
        assertThat(hydrated.providerArtistId).isEqualTo("art_55")
        assertThat(hydrated.year).isEqualTo(2024)

        db.close()
    }

    @Test
    fun migrate10To11_preservesDownloadsIncludingLegacyAliasesAndAddsMetadataColumns() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "mig10to11test.db"
        context.deleteDatabase(dbName)

        val schemaDb = androidx.room.Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val tables = mutableMapOf<String, String>()
        val indices = mutableListOf<String>()
        schemaDb.openHelper.readableDatabase
            .query(androidx.sqlite.db.SimpleSQLiteQuery("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL"))
            .use { cursor ->
                while (cursor.moveToNext()) {
                    val type = cursor.getString(0)
                    val sql = cursor.getString(2)
                    if (type == "table") {
                        val name = Regex("`?(\\w+)`?\\s*\\(").find(sql)?.groupValues?.get(1) ?: cursor.getString(1)
                        tables[name] = sql
                    } else if (!sql.contains("sqlite_")) {
                        indices += sql
                    }
                }
            }
        schemaDb.close()

        var downloadsV10Sql = tables.getValue("downloads")
        for (col in listOf("providerAlbumId", "providerArtistId", "trackNumber", "discNumber", "year", "genres", "language")) {
            downloadsV10Sql = downloadsV10Sql.replace(Regex(",\\s*`$col` [^,)]+"), "")
        }

        val raw = context.openOrCreateDatabase(dbName, android.content.Context.MODE_PRIVATE, null)
        tables.forEach { (name, sql) ->
            if (name != "sqlite_sequence" && name != "room_master_table" && name != "android_metadata" &&
                name != "saved_albums" && name != "followed_artists" && name != "search_history" && name != "bookmarks"
            ) {
                raw.execSQL(if (name == "downloads") downloadsV10Sql else sql)
            }
        }
        indices.filterNot {
            it.contains("saved_albums") || it.contains("followed_artists") || it.contains("search_history") || it.contains("bookmarks")
        }.forEach { raw.execSQL(it) }
        raw.execSQL(
            "INSERT INTO downloads (id, provider, providerItemId, title, artist, album, durationMs, sourceUrl, " +
                "destinationPath, localAudioUri, isDownloaded, artworkUrl, localArtworkUri, status, progress, totalBytes, downloadedBytes, createdAt, updatedAt, errorMessage) " +
                "VALUES (1, 'archiveorg', 'arch_1', 'Archive Track', 'Archive Artist', 'Archive Album', 210000, " +
                "'https://archive.org/download/arch_1/track.mp3', '/tmp/arch_1.mp3', 'file:///tmp/arch_1.mp3', 1, " +
                "NULL, NULL, 'COMPLETED', 100, 1024, 1024, 1000, 1000, NULL)"
        )
        raw.execSQL(
            "INSERT INTO downloads (id, provider, providerItemId, title, artist, album, durationMs, sourceUrl, " +
                "destinationPath, localAudioUri, isDownloaded, artworkUrl, localArtworkUri, status, progress, totalBytes, downloadedBytes, createdAt, updatedAt, errorMessage) " +
                "VALUES (2, 'internet_archive', 'arch_1', 'Canonical Track', 'Archive Artist', 'Archive Album', 210000, " +
                "'https://archive.org/download/arch_1/track.mp3', '/tmp/arch_1_can.mp3', 'file:///tmp/arch_1_can.mp3', 1, " +
                "NULL, NULL, 'COMPLETED', 100, 1024, 1024, 2000, 2000, NULL)"
        )
        raw.version = 10
        raw.close()

        val upgraded = androidx.room.Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(
                ArcluneDatabase.MIGRATION_10_11,
                ArcluneDatabase.MIGRATION_11_12,
                ArcluneDatabase.MIGRATION_12_13,
                ArcluneDatabase.MIGRATION_13_14
            )
            .allowMainThreadQueries()
            .build()

        val row1 = kotlinx.coroutines.runBlocking { upgraded.downloadDao().getById(1L) }!!
        val row2 = kotlinx.coroutines.runBlocking { upgraded.downloadDao().getById(2L) }!!
        assertThat(row1.provider).isEqualTo("archiveorg")
        assertThat(row2.provider).isEqualTo("internet_archive")
        assertThat(row1.providerAlbumId).isNull()
        assertThat(row1.providerArtistId).isNull()
        assertThat(row1.trackNumber).isEqualTo(0)
        assertThat(row1.discNumber).isEqualTo(0)
        assertThat(row1.year).isEqualTo(0)
        assertThat(row1.genres).isEqualTo("")
        assertThat(row1.language).isNull()

        upgraded.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun migrate11To12_preservesAllExistingUserDataAndCreatesSavedAlbumsAndFollowedArtists() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val dbName = "mig11to12test.db"
        context.deleteDatabase(dbName)

        val schemaDb = androidx.room.Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val tables = mutableMapOf<String, String>()
        val indices = mutableListOf<String>()
        schemaDb.openHelper.readableDatabase
            .query(androidx.sqlite.db.SimpleSQLiteQuery("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL"))
            .use { cursor ->
                while (cursor.moveToNext()) {
                    val type = cursor.getString(0)
                    val sql = cursor.getString(2)
                    if (type == "table") {
                        val name = Regex("`?(\\w+)`?\\s*\\(").find(sql)?.groupValues?.get(1) ?: cursor.getString(1)
                        tables[name] = sql
                    } else if (!sql.contains("sqlite_")) {
                        indices += sql
                    }
                }
            }
        schemaDb.close()

        val raw = context.openOrCreateDatabase(dbName, android.content.Context.MODE_PRIVATE, null)
        tables.forEach { (name, sql) ->
            if (name !in listOf("sqlite_sequence", "room_master_table", "android_metadata", "saved_albums", "followed_artists", "search_history", "bookmarks")) {
                raw.execSQL(sql)
            }
        }
        indices.filterNot {
            it.contains("saved_albums") || it.contains("followed_artists") || it.contains("search_history") || it.contains("bookmarks")
        }.forEach { raw.execSQL(it) }

        raw.execSQL("INSERT INTO favorites (songId, addedAt) VALUES ('fav_v11', 1000)")
        raw.execSQL("INSERT INTO playlists (id, name, createdAt, updatedAt) VALUES (7, 'Night Mix', 1000, 1000)")
        raw.execSQL("INSERT INTO playlist_songs (id, playlistId, songId, position, addedAt) VALUES (1, 7, 'fav_v11', 0, 1000)")
        raw.execSQL("INSERT INTO playback_history (id, songId, playedAt) VALUES (1, 'fav_v11', 2000)")
        raw.version = 11
        raw.close()

        val upgraded = androidx.room.Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(
                ArcluneDatabase.MIGRATION_11_12,
                ArcluneDatabase.MIGRATION_12_13,
                ArcluneDatabase.MIGRATION_13_14
            )
            .allowMainThreadQueries()
            .build()

        kotlinx.coroutines.runBlocking {
            assertThat(upgraded.favoriteDao().isFavorite("fav_v11")).isTrue()
            assertThat(upgraded.playlistDao().getById(7L)?.name).isEqualTo("Night Mix")
            assertThat(upgraded.playlistSongDao().getSongs(7L)).hasSize(1)
            assertThat(upgraded.historyDao().getRecentSongIds(5)).containsExactly("fav_v11")

            upgraded.savedAlbumDao().upsert(
                SavedAlbumEntity(
                    albumKey = "local:album_v12",
                    localAlbumId = "album_v12",
                    routeToken = "album_v12",
                    title = "Gunkali (Deluxe)",
                    artistName = "Kaavish",
                    year = 2020,
                    trackCount = 12,
                    editionTag = "Deluxe",
                    releaseType = "Deluxe Edition",
                    savedAt = 3000L
                )
            )
            upgraded.followedArtistDao().upsert(
                FollowedArtistEntity(
                    artistKey = "local:artist_v12",
                    localArtistId = "artist_v12",
                    routeToken = "artist_v12",
                    name = "Kaavish",
                    followedAt = 3000L
                )
            )

            assertThat(upgraded.savedAlbumDao().getAll().map { it.title }).containsExactly("Gunkali (Deluxe)")
            assertThat(upgraded.followedArtistDao().getAll().map { it.name }).containsExactly("Kaavish")
        }

        upgraded.close()
        context.deleteDatabase(dbName)
    }
}
