package com.arclune.ui.playlists

import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var viewModel: PlaylistsViewModel
    private lateinit var fakeRepo: FakePlaylistRepo

    private class FakePlaylistRepo : MusicRepository {
        private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
        private var nextId = 1L
        override fun getSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
        override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
        override fun getPlaylists() = _playlists
        override fun getPlaylistsWithCounts() = _playlists
        override fun getFavoriteSongIds() = flowOf(emptySet<MediaId>())
        override fun getRecentlyPlayedSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun searchSongs(query: String) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun getPlaylistSongs(playlistId: Long) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override suspend fun isFavorite(songId: MediaId) = false
        override fun observeIsFavorite(songId: MediaId) = flowOf(false)
        override suspend fun toggleFavorite(songId: MediaId) = false
        override suspend fun createPlaylist(name: String): Long {
            val trimmed = name.trim()
            if (trimmed.isBlank()) throw IllegalArgumentException("blank")
            val pl = Playlist(id = nextId++, name = trimmed, songCount = 0, createdAt = System.currentTimeMillis())
            _playlists.value = _playlists.value + pl
            return pl.id
        }
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {
            val trimmed = newName.trim()
            require(trimmed.isNotBlank())
            _playlists.value = _playlists.value.map { if (it.id == playlistId) it.copy(name = trimmed) else it }
        }
        override suspend fun deletePlaylist(playlistId: Long) {
            _playlists.value = _playlists.value.filter { it.id != playlistId }
        }
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakePlaylistRepo()
        viewModel = PlaylistsViewModel(
            GetPlaylistsUseCase(fakeRepo),
            CreatePlaylistUseCase(fakeRepo),
            RenamePlaylistUseCase(fakeRepo),
            DeletePlaylistUseCase(fakeRepo)
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_empty() = runTest(testDispatcher) {
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        assertThat(viewModel.uiState.value.playlists).isEmpty()
    }

    @Test
    fun createPlaylist_updatesState() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("My Playlist")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists.map { it.name }).contains("My Playlist")
    }

    @Test
    fun renamePlaylist_updatesState() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("Old")
        advanceUntilIdle()
        val id = viewModel.uiState.value.playlists.first().id
        viewModel.renamePlaylist(id, "New")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists.first().name).isEqualTo("New")
    }

    @Test
    fun deletePlaylist_removes() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("ToDelete")
        advanceUntilIdle()
        val id = viewModel.uiState.value.playlists.first().id
        viewModel.deletePlaylist(id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists).isEmpty()
    }

    @Test
    fun createBlankName_doesNotCreate() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("   ")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists).isEmpty()
    }
}
