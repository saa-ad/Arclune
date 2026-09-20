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
}
