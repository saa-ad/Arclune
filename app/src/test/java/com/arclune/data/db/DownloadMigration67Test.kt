package com.arclune.data.db

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import com.arclune.domain.model.DownloadStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Phase 1.3 regression test: a pre-existing v6 database must survive the
 * upgrade to v8 with all user data intact.
 *
 * Context: the 3→8 version jump added no 6→7 schema delta, and no
 * MIGRATION_6_7 was registered — so any v6-or-earlier database opening at v8
 * fell into `fallbackToDestructiveMigration` and was silently wiped
 * (favorites, playlists, history, downloads, saved tracks, lyrics).
 *
 * The test derives the exact v6 DDL from Room's own v8 schema (dropping only
 * the known post-v6 columns), builds a v6 file database with real rows,
 * upgrades it through the registered migrations, and asserts survival.
 */
@RunWith(RobolectricTestRunner::class)
class DownloadMigration67Test {

    private val dbName = "mig67test.db"

    @After
    fun tearDown() {
        ApplicationProvider.getApplicationContext<Context>().deleteDatabase(dbName)
    }

    /** Removes one column definition from a CREATE TABLE statement; fails loudly otherwise. */
    private fun dropColumn(createSql: String, column: String): String {
        val middle = Regex(",\\s*`$column` [^,)]+")
        val first = Regex("`$column` [^,)]+,\\s*")
        val afterMiddle = middle.replace(createSql, "")
        if (afterMiddle != createSql) {
            check(middle.findAll(createSql).count() == 1) { "ambiguous drop of $column in: $createSql" }
            return afterMiddle
        }
        val afterFirst = first.replace(createSql, "")
        check(afterFirst != createSql && first.findAll(createSql).count() == 1) {
            "cannot drop $column from: $createSql"
        }
        return afterFirst
    }

    @Test
    fun v6Database_upgradesToV8_preservingAllUserData() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()

        // 1. Exact v8 DDL straight from Room, then surgically back to v6 shape.
        val schemaDb = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val tables = mutableMapOf<String, String>()
        val indices = mutableListOf<String>()
        schemaDb.openHelper.readableDatabase
            .query(SimpleSQLiteQuery("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL"))
            .use { cursor ->
                while (cursor.moveToNext()) {
                    val type = cursor.getString(0)
                    val sql = cursor.getString(2)
                    if (type == "table") {
                        val name = Regex("`?(\\w+)`?\\s*\\(").find(sql)?.groupValues?.get(1) ?: cursor.getString(1)
                        tables[name] = sql
                    } else {
                        indices += sql
                    }
                }
            }
        schemaDb.close()
        assertThat(tables.keys).containsAtLeast(
            "favorites", "playlists", "playlist_songs", "playback_history",
            "downloads", "saved_provider_tracks", "lyrics"
        )

        // v6 already contains every earlier migration's columns (coverPath via
        // 3_4, the download columns via 4_5). The ONLY post-v6 delta is the
        // lyrics offsetMs column (added by 7_8) — which is exactly why the
        // missing 6_7 step was a pure no-op rather than a schema gap.
        val lyricsDdl = dropColumn(tables.getValue("lyrics"), "offsetMs")
        val downloadsDdl = listOf(
            "providerAlbumId",
            "providerArtistId",
            "trackNumber",
            "discNumber",
            "year",
            "genres",
            "language"
        ).fold(tables.getValue("downloads")) { sql, column ->
            dropColumn(sql, column)
        }
        val savedTracksDdl = listOf(
            "trackNumber",
            "discNumber",
            "language",
            "providerAlbumId",
            "providerArtistId"
        ).fold(tables.getValue("saved_provider_tracks")) { sql, column ->
            dropColumn(sql, column)
        }

        // 2. Build a v6 file database with real user rows.
        context.deleteDatabase(dbName)
        val raw = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        raw.execSQL(tables.getValue("favorites"))
        raw.execSQL(tables.getValue("playlists"))
        raw.execSQL(tables.getValue("playlist_songs"))
        raw.execSQL(tables.getValue("playback_history"))
        raw.execSQL(downloadsDdl)
        raw.execSQL(savedTracksDdl)
        raw.execSQL(lyricsDdl)
        val v6Tables = setOf("favorites", "playlists", "playlist_songs", "playback_history", "downloads", "saved_provider_tracks", "lyrics")
        indices.filter { idx -> v6Tables.any { t -> idx.contains("`$t`") || idx.contains(" $t ") } }
            .forEach { raw.execSQL(it) }

        raw.execSQL("INSERT INTO favorites (songId, addedAt) VALUES ('device_1', 1000)")
        raw.execSQL("INSERT INTO playlists (name, createdAt, updatedAt) VALUES ('Roadtrip', 1000, 1000)")
        raw.execSQL(
            "INSERT INTO playlist_songs (playlistId, songId, position, addedAt) " +
                "VALUES (1, 'download_9', 0, 1000)"
        )
        raw.execSQL("INSERT INTO playback_history (songId, playedAt) VALUES ('device_1', 2000)")
        raw.execSQL(
            "INSERT INTO downloads (provider, providerItemId, title, artist, album, sourceUrl, " +
                "destinationPath, status, progress, totalBytes, downloadedBytes, createdAt, updatedAt, errorMessage, " +
                "durationMs, localAudioUri, isDownloaded, artworkUrl, localArtworkUri) " +
                "VALUES ('jamendo', 'mig_track', 'Mig Title', 'Mig Artist', 'Mig Album', " +
                "'https://example.invalid/m.mp3', '/files/downloads/mig/m.mp3', 'COMPLETED', 100, 5000, 5000, 1000, 1000, NULL, " +
                "180000, 'file:///files/downloads/mig/m.mp3', 1, NULL, NULL)"
        )
        raw.execSQL(
            "INSERT INTO saved_provider_tracks (provider, providerTrackId, title, artist, album, artworkUrl, " +
                "durationMs, previewUrl, genres, releaseDate, licenseUrl, extraMetadata, savedAt) " +
                "VALUES ('jamendo', 'saved_1', 'Saved', 'Artist', NULL, NULL, 180000, NULL, '[]', NULL, NULL, '{}', 1000)"
        )
        raw.execSQL(
            "INSERT INTO lyrics (providerTrackId, lyricsType, plainText, syncedLyricsJson, updatedAt) " +
                "VALUES ('mig_track', 'PLAIN', 'la la', NULL, 1000)"
        )
        raw.version = 6
        raw.close()

        // 3. Open through the production migration path (6→7 no-op, 7→8 offsetMs, 8→9 activity sessions, 9→10 saved track metadata, 10→11 download metadata, 11→12 saved albums & followed artists).
        val upgraded = Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(
                ArcluneDatabase.MIGRATION_6_7,
                ArcluneDatabase.MIGRATION_7_8,
                ArcluneDatabase.MIGRATION_8_9,
                ArcluneDatabase.MIGRATION_9_10,
                ArcluneDatabase.MIGRATION_10_11,
                ArcluneDatabase.MIGRATION_11_12,
                ArcluneDatabase.MIGRATION_12_13,
                ArcluneDatabase.MIGRATION_13_14
            )
            .allowMainThreadQueries()
            .build()

        // 4. Every user row survives with content intact.
        assertThat(upgraded.favoriteDao().isFavorite("device_1")).isTrue()
        val playlists = upgraded.playlistDao().observePlaylists().first()
        assertThat(playlists.map { it.name }).contains("Roadtrip")
        assertThat(upgraded.playlistSongDao().getSongs(playlists.first { it.name == "Roadtrip" }.id)
            .map { it.songId }).contains("download_9")
        assertThat(upgraded.historyDao().observeRecentSongIds(10).first()).contains("device_1")
        val download = upgraded.downloadDao().findByProviderItem("jamendo", "mig_track")
        assertThat(download).isNotNull()
        assertThat(download!!.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(download.title).isEqualTo("Mig Title")
        assertThat(upgraded.savedProviderTrackDao().getById(1L)?.title).isEqualTo("Saved")
        val lyrics = upgraded.lyricsDao().getLyricsByTrackId("mig_track")
        assertThat(lyrics).isNotNull()
        assertThat(lyrics!!.plainText).isEqualTo("la la")
        assertThat(lyrics.offsetMs).isEqualTo(0L)

        upgraded.close()
        assertThat(File(context.getDatabasePath(dbName).absolutePath).exists()).isTrue()
    }
}
