package com.arclune.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class SongDeletionTransactionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var db: ArcluneDatabase
    private lateinit var playlistDao: PlaylistDao
    private lateinit var playlistSongDao: PlaylistSongDao
    private lateinit var favoriteDao: FavoriteDao
    private lateinit var historyDao: HistoryDao
    private lateinit var downloadDao: DownloadDao
    private lateinit var savedProviderTrackDao: SavedProviderTrackDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()

        playlistDao = db.playlistDao()
        playlistSongDao = db.playlistSongDao()
        favoriteDao = db.favoriteDao()
        historyDao = db.historyDao()
        downloadDao = db.downloadDao()
        savedProviderTrackDao = db.savedProviderTrackDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun deleteSongTransaction_cascadesAcrossAllTablesAndDeletesLocalFiles() = runTest {
        // 1. Setup mock song files on disk
        val audioFile = tempFolder.newFile("sample_track.mp3")
        val tmpFile = File(audioFile.parentFile, "${audioFile.name}.tmp").apply { createNewFile() }
        val lrcFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.lrc").apply { createNewFile() }
        val jsonFile = File(audioFile.parentFile, "${audioFile.nameWithoutExtension}.json").apply { createNewFile() }
        val lyricsFile = tempFolder.newFile("custom_lyrics.lrc")

        assertThat(audioFile.exists()).isTrue()
        assertThat(tmpFile.exists()).isTrue()
        assertThat(lrcFile.exists()).isTrue()
        assertThat(jsonFile.exists()).isTrue()
        assertThat(lyricsFile.exists()).isTrue()

        // 2. Setup database rows across all tables
        val songId = "download_42"
        val dlId = 42L

        downloadDao.insert(
            DownloadEntity(
                id = dlId,
                provider = "jamendo",
                providerItemId = "item_42",
                title = "Sample Track",
                artist = "Test Artist",
                status = "COMPLETED",
                destinationPath = audioFile.absolutePath
            )
        )

        val playlistId = playlistDao.insert(PlaylistEntity(name = "Favorites 2026"))
        playlistSongDao.insertWithPosition(playlistId, songId)
        favoriteDao.insert(FavoriteEntity(songId = songId))
        historyDao.insert(HistoryEntity(songId = songId, playedAt = System.currentTimeMillis()))

        // Verify initial state
        assertThat(downloadDao.getById(dlId)).isNotNull()
        assertThat(favoriteDao.isFavorite(songId)).isTrue()
        assertThat(playlistSongDao.getSongs(playlistId)).hasSize(1)
        assertThat(historyDao.observeRecentSongIds(10).first()).contains(songId)

        // 3. Execute Room transaction
        playlistSongDao.deleteSongTransaction(
            songId = songId,
            downloadId = dlId,
            savedTrackId = null,
            filePath = audioFile.absolutePath,
            lyricsPath = lyricsFile.absolutePath
        )

        // 4. Assert: Database rows are completely removed
        assertThat(downloadDao.getById(dlId)).isNull()
        assertThat(favoriteDao.isFavorite(songId)).isFalse()
        assertThat(playlistSongDao.getSongs(playlistId)).isEmpty()
        assertThat(historyDao.observeRecentSongIds(10).first()).doesNotContain(songId)

        // 5. Assert: Physical files are completely deleted
        assertThat(audioFile.exists()).isFalse()
        assertThat(tmpFile.exists()).isFalse()
        assertThat(lrcFile.exists()).isFalse()
        assertThat(jsonFile.exists()).isFalse()
        assertThat(lyricsFile.exists()).isFalse()
    }

    @Test
    fun deleteSongTransaction_savedProviderTrack_deletesRowAndRelationships() = runTest {
        val savedTrackId = savedProviderTrackDao.insert(
            SavedProviderTrackEntity(
                provider = "jiosaavn",
                providerTrackId = "jio_123",
                title = "Taare",
                artist = "Artist"
            )
        )
        val songId = "saved_$savedTrackId"
        val playlistId = playlistDao.insert(PlaylistEntity(name = "Discoveries"))
        playlistSongDao.insertWithPosition(playlistId, songId)
        favoriteDao.insert(FavoriteEntity(songId = songId))

        assertThat(savedProviderTrackDao.getById(savedTrackId)).isNotNull()
        assertThat(favoriteDao.isFavorite(songId)).isTrue()
        assertThat(playlistSongDao.getSongs(playlistId)).hasSize(1)

        playlistSongDao.deleteSongTransaction(
            songId = songId,
            downloadId = null,
            savedTrackId = savedTrackId,
            filePath = null,
            lyricsPath = null
        )

        assertThat(savedProviderTrackDao.getById(savedTrackId)).isNull()
        assertThat(favoriteDao.isFavorite(songId)).isFalse()
        assertThat(playlistSongDao.getSongs(playlistId)).isEmpty()
    }
}
