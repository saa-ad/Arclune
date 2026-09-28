package com.arclune.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PlaylistDynamicCountTest {

    private lateinit var db: ArcluneDatabase
    private lateinit var playlistDao: PlaylistDao
    private lateinit var playlistSongDao: PlaylistSongDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()

        playlistDao = db.playlistDao()
        playlistSongDao = db.playlistSongDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun observePlaylistsWithCounts_dynamicallyUpdatesWhenSongsChange() = runTest {
        // 1. Create playlist
        val playlistId = playlistDao.insert(PlaylistEntity(name = "Indie Mix"))

        val initialList = playlistDao.observePlaylistsWithCounts().first()
        assertThat(initialList).hasSize(1)
        assertThat(initialList[0].songCount).isEqualTo(0)

        // 2. Add two songs
        playlistSongDao.insertWithPosition(playlistId, "song_a")
        playlistSongDao.insertWithPosition(playlistId, "song_b")

        val twoSongsList = playlistDao.observePlaylistsWithCounts().first()
        assertThat(twoSongsList[0].songCount).isEqualTo(2)

        val singleWithCount = playlistDao.getPlaylistWithCount(playlistId)
        assertThat(singleWithCount?.songCount).isEqualTo(2)

        // 3. Remove 1 song — dynamic query must immediately reflect 1 track (no ghost count)
        playlistSongDao.delete(playlistId, "song_a")

        val oneSongList = playlistDao.observePlaylistsWithCounts().first()
        assertThat(oneSongList[0].songCount).isEqualTo(1)

        val updatedSingle = playlistDao.observePlaylistWithCount(playlistId).first()
        assertThat(updatedSingle?.songCount).isEqualTo(1)

        // 4. Remove last song
        playlistSongDao.delete(playlistId, "song_b")
        val emptyList = playlistDao.observePlaylistsWithCounts().first()
        assertThat(emptyList[0].songCount).isEqualTo(0)
    }

    @Test
    fun observePlaylistsWithCounts_multiplePlaylistsHaveIndependentCounts() = runTest {
        val p1 = playlistDao.insert(PlaylistEntity(name = "Rock"))
        val p2 = playlistDao.insert(PlaylistEntity(name = "Jazz"))

        playlistSongDao.insertWithPosition(p1, "track_1")
        playlistSongDao.insertWithPosition(p1, "track_2")
        playlistSongDao.insertWithPosition(p1, "track_3")

        playlistSongDao.insertWithPosition(p2, "track_1")

        val list = playlistDao.observePlaylistsWithCounts().first()
        val rock = list.first { it.id == p1 }
        val jazz = list.first { it.id == p2 }

        assertThat(rock.songCount).isEqualTo(3)
        assertThat(jazz.songCount).isEqualTo(1)
    }
}
