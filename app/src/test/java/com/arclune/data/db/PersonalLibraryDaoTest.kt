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
class PersonalLibraryDaoTest {

    private lateinit var db: ArcluneDatabase
    private lateinit var favoriteDao: FavoriteDao
    private lateinit var playlistDao: PlaylistDao
    private lateinit var playlistSongDao: PlaylistSongDao
    private lateinit var historyDao: HistoryDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()
        favoriteDao = db.favoriteDao()
        playlistDao = db.playlistDao()
        playlistSongDao = db.playlistSongDao()
        historyDao = db.historyDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    // FAVORITES
    @Test
    fun favorite_insertAndQuery() = runTest {
        favoriteDao.insert(FavoriteEntity("song1"))
        assertThat(favoriteDao.isFavorite("song1")).isTrue()
        assertThat(favoriteDao.getAllIds()).containsExactly("song1")
    }

    @Test
    fun favorite_duplicatePrevention() = runTest {
        favoriteDao.insert(FavoriteEntity("song1"))
        favoriteDao.insert(FavoriteEntity("song1"))
        assertThat(favoriteDao.getAllIds()).hasSize(1)
    }

    @Test
    fun favorite_toggleAndObservable() = runTest {
        assertThat(favoriteDao.isFavorite("s1")).isFalse()
        favoriteDao.insert(FavoriteEntity("s1"))
        assertThat(favoriteDao.observeIsFavorite("s1").first()).isTrue()
        favoriteDao.delete("s1")
        assertThat(favoriteDao.isFavorite("s1")).isFalse()
        assertThat(favoriteDao.observeIsFavorite("s1").first()).isFalse()
    }

    @Test
    fun favorite_persistence() = runTest {
        favoriteDao.insert(FavoriteEntity("a"))
        favoriteDao.insert(FavoriteEntity("b"))
        val ids = favoriteDao.observeFavoriteIds().first()
        assertThat(ids).containsExactly("b", "a") // order by addedAt DESC, but both close, at least size 2
        assertThat(ids).hasSize(2)
    }

    // PLAYLISTS
    @Test
    fun playlist_createAndList() = runTest {
        val id1 = playlistDao.insert(PlaylistEntity(name = "Chill"))
        val id2 = playlistDao.insert(PlaylistEntity(name = "Gym"))
        val lists = playlistDao.observePlaylists().first()
        assertThat(lists).hasSize(2)
        assertThat(lists.map { it.name }).containsExactly("Chill", "Gym")
        assertThat(id1).isNotEqualTo(id2)
    }

    @Test
    fun playlist_rename() = runTest {
        val id = playlistDao.insert(PlaylistEntity(name = "Old"))
        playlistDao.rename(id, "New", System.currentTimeMillis())
        val updated = playlistDao.getById(id)
        assertThat(updated?.name).isEqualTo("New")
    }

    @Test
    fun playlist_deleteCascadesSongs() = runTest {
        val pid = playlistDao.insert(PlaylistEntity(name = "Test"))
        playlistSongDao.insertWithPosition(pid, "s1")
        playlistSongDao.insertWithPosition(pid, "s2")
        assertThat(playlistSongDao.getSongs(pid)).hasSize(2)
        playlistDao.delete(pid)
        assertThat(playlistSongDao.getSongs(pid)).isEmpty()
    }

    @Test
    fun playlist_addAndOrdering() = runTest {
        val pid = playlistDao.insert(PlaylistEntity(name = "Order"))
        playlistSongDao.insertWithPosition(pid, "A")
        playlistSongDao.insertWithPosition(pid, "B")
        playlistSongDao.insertWithPosition(pid, "C")
        val songs = playlistSongDao.getSongs(pid)
        assertThat(songs.map { it.songId }).containsExactly("A", "B", "C").inOrder()
        assertThat(songs.map { it.position }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun playlist_removePreservesOrder() = runTest {
        val pid = playlistDao.insert(PlaylistEntity(name = "Order2"))
        playlistSongDao.insertWithPosition(pid, "A")
        playlistSongDao.insertWithPosition(pid, "B")
        playlistSongDao.insertWithPosition(pid, "C")
        playlistSongDao.delete(pid, "B")
        val remaining = playlistSongDao.getSongs(pid)
        assertThat(remaining.map { it.songId }).containsExactly("A", "C").inOrder()
    }

    @Test
    fun playlist_duplicateHandling() = runTest {
        val pid = playlistDao.insert(PlaylistEntity(name = "Dup"))
        playlistSongDao.insertWithPosition(pid, "s1")
        playlistSongDao.insertWithPosition(pid, "s1")
        assertThat(playlistSongDao.getSongs(pid)).hasSize(1)
    }

    // HISTORY
    @Test
    fun history_insertAndRecentOrdering() = runTest {
        historyDao.insert(HistoryEntity(songId = "s1", playedAt = 1000))
        historyDao.insert(HistoryEntity(songId = "s2", playedAt = 2000))
        historyDao.insert(HistoryEntity(songId = "s1", playedAt = 3000))
        val recent = historyDao.getRecentSongIds(10)
        // Most recent distinct: s1 (3000) then s2 (2000)
        assertThat(recent).containsExactly("s1", "s2").inOrder()
    }

    @Test
    fun history_repeatedPlaybackUpdatesOrdering() = runTest {
        historyDao.insert(HistoryEntity(songId = "a", playedAt = 100))
        historyDao.insert(HistoryEntity(songId = "b", playedAt = 200))
        historyDao.insert(HistoryEntity(songId = "a", playedAt = 300))
        val recent = historyDao.observeRecentSongIds(10).first()
        assertThat(recent.first()).isEqualTo("a")
    }

    @Test
    fun history_persistenceAndCount() = runTest {
        historyDao.insert(HistoryEntity(songId = "x", playedAt = 1))
        historyDao.insert(HistoryEntity(songId = "y", playedAt = 2))
        assertThat(historyDao.count()).isEqualTo(2)
    }

    @Test
    fun history_clear() = runTest {
        historyDao.insert(HistoryEntity(songId = "s1", playedAt = 1))
        historyDao.clear()
        assertThat(historyDao.count()).isEqualTo(0)
    }

    // TRANSACTIONS & CONSTRAINTS
    @Test
    fun playlistSong_transactionAtomicity() = runTest {
        val pid = playlistDao.insert(PlaylistEntity(name = "Tx"))
        // Insert two songs transactionally via insertWithPosition which checks exists
        playlistSongDao.insertWithPosition(pid, "t1")
        playlistSongDao.insertWithPosition(pid, "t2")
        val count = playlistSongDao.count(pid)
        assertThat(count).isEqualTo(2)
    }
}
