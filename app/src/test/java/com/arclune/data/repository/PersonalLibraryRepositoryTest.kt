package com.arclune.data.repository

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PersonalLibraryRepositoryTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)
    private lateinit var db: ArcluneDatabase
    private lateinit var repository: MusicRepositoryImpl
    private lateinit var localSource: LocalMusicSource
    private lateinit var songs: List<Song>
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()

        songs = listOf(
            Song(MediaId("1"), "A", "Art", "Alb", 1000, SongSource.DEVICE, dummyUri),
            Song(MediaId("2"), "B", "Art", "Alb", 1000, SongSource.DEVICE, dummyUri),
            Song(MediaId("3"), "C", "Art", "Alb", 1000, SongSource.DEVICE, dummyUri)
        )
        localSource = LocalMusicSource(songs)
        downloadedMediaDataSource = Mockito.mock(DownloadedMediaDataSource::class.java)
        whenever(downloadedMediaDataSource.observeDownloadedSongs()).thenReturn(flowOf(emptyList()))
        runTest { whenever(downloadedMediaDataSource.getDownloadedSongs()).thenReturn(emptyList()) }
        val savedProviderTrackDataSource = SavedProviderTrackDataSource(
            db.savedProviderTrackDao(),
            emptyList(),
            Dispatchers.Default
        )
        repository = MusicRepositoryImpl(
            localSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            db.favoriteDao(),
            db.playlistDao(),
            db.playlistSongDao(),
            db.historyDao()
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    // Favorites
    @Test
    fun toggleFavorite_persistsAndDuplicatesPrevented() = runTest {
        assertThat(repository.toggleFavorite(MediaId("1"))).isTrue()
        assertThat(repository.isFavorite(MediaId("1"))).isTrue()
        // duplicate toggle should unfavorite
        assertThat(repository.toggleFavorite(MediaId("1"))).isFalse()
        assertThat(repository.isFavorite(MediaId("1"))).isFalse()
        // favorite again
        repository.toggleFavorite(MediaId("1"))
        // direct duplicate insert via DAO would be ignored, but toggle toggles
        val favIds = repository.getFavoriteSongIds().first()
        assertThat(favIds).hasSize(1)
    }

    @Test
    fun favorites_resolveMissingSongSafely() = runTest {
        repository.toggleFavorite(MediaId("999")) // non-existent
        val favSongs = repository.getFavoriteSongIds().first()
        assertThat(favSongs).contains(MediaId("999"))
        // But recently played or favorite songs flow via repository's getFavoriteSongs would filter? Here we test getFavoriteSongIds still contains, but getRecentlyPlayed would filter
        // Verify that getFavoriteSongIds still emits, but resolution to Song filters missing
        // Simulate GetFavoriteSongsUseCase filtering
        val all = localSource.getSongs()
        val favFiltered = all.filter { it.id.value in favSongs.map { it.value } }
        assertThat(favFiltered).isEmpty() // 999 not in library
    }

    // Playlists
    @Test
    fun playlist_createRenameDelete() = runTest {
        val id = repository.createPlaylist("My Mix")
        assertThat(id).isGreaterThan(0L)
        var lists = repository.getPlaylists().first()
        assertThat(lists.map { it.name }).contains("My Mix")
        repository.renamePlaylist(id, "New Name")
        lists = repository.getPlaylists().first()
        assertThat(lists.first().name).isEqualTo("New Name")
        repository.deletePlaylist(id)
        lists = repository.getPlaylists().first()
        assertThat(lists).isEmpty()
    }

    @Test
    fun playlist_addRemoveAndOrdering() = runTest {
        val pid = repository.createPlaylist("Order")
        repository.addSongToPlaylist(pid, MediaId("1"))
        repository.addSongToPlaylist(pid, MediaId("2"))
        repository.addSongToPlaylist(pid, MediaId("3"))
        var songs = repository.getPlaylistSongs(pid).first()
        assertThat(songs.map { it.id.value }).containsExactly("1", "2", "3").inOrder()
        repository.removeSongFromPlaylist(pid, MediaId("2"))
        songs = repository.getPlaylistSongs(pid).first()
        assertThat(songs.map { it.id.value }).containsExactly("1", "3").inOrder()
    }

    @Test
    fun playlist_duplicatePrevention() = runTest {
        val pid = repository.createPlaylist("Dup")
        repository.addSongToPlaylist(pid, MediaId("1"))
        repository.addSongToPlaylist(pid, MediaId("1"))
        val songs = repository.getPlaylistSongs(pid).first()
        assertThat(songs).hasSize(1)
    }

    @Test
    fun playlist_missingSongFiltered() = runTest {
        val pid = repository.createPlaylist("Missing")
        repository.addSongToPlaylist(pid, MediaId("999"))
        repository.addSongToPlaylist(pid, MediaId("1"))
        val songs = repository.getPlaylistSongs(pid).first()
        assertThat(songs.map { it.id.value }).containsExactly("1")
    }

    @Test
    fun playlist_savedProviderTrackResolvedInPlaylist() = runTest {
        val savedTrackDataSource = SavedProviderTrackDataSource(
            db.savedProviderTrackDao(),
            emptyList(),
            Dispatchers.Default
        )
        val providerTrack = com.arclune.domain.provider.ProviderTrack(
            providerId = "jamendo",
            providerTrackId = "j100",
            title = "Jam Song",
            artist = "Jam Artist",
            album = "Jam Album",
            previewUrl = "https://example.com/jam.mp3"
        )
        val entityId = savedTrackDataSource.saveTrack(providerTrack)
        val songId = MediaId("saved_$entityId")

        val pid = repository.createPlaylist("Bookmarks")
        repository.addSongToPlaylist(pid, songId)

        // Verify duplicate add does not create duplicate
        repository.addSongToPlaylist(pid, songId)

        val playlistSongs = repository.getPlaylistSongs(pid).first()
        assertThat(playlistSongs).hasSize(1)
        assertThat(playlistSongs.first().title).isEqualTo("Jam Song")
        assertThat(playlistSongs.first().artist).isEqualTo("Jam Artist")
    }

    // History
    @Test
    fun history_recordAndOrdering() = runTest {
        repository.recordRecentlyPlayed(MediaId("1"))
        Thread.sleep(10)
        repository.recordRecentlyPlayed(MediaId("2"))
        Thread.sleep(10)
        repository.recordRecentlyPlayed(MediaId("1"))
        val recent = repository.getRecentlyPlayedSongs().first()
        // Most recent distinct: 1 then 2
        assertThat(recent.map { it.id.value }).containsExactly("1", "2").inOrder()
    }

    @Test
    fun history_missingSongFiltered() = runTest {
        repository.recordRecentlyPlayed(MediaId("999"))
        val recent = repository.getRecentlyPlayedSongs().first()
        assertThat(recent).isEmpty()
    }

    @Test
    fun history_persistence() = runTest {
        repository.recordRecentlyPlayed(MediaId("2"))
        val recent = repository.getRecentlyPlayedSongs().first()
        assertThat(recent.map { it.id.value }).contains("2")
    }
}
