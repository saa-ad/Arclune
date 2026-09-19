package com.arclune.ui.favorites

import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.GetFavoriteSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import android.net.Uri
import org.mockito.Mockito

@OptIn(ExperimentalCoroutinesApi::class)
class FavoritesViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var viewModel: FavoritesViewModel
    private lateinit var fakeRepo: FakeFavRepo
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun makeSong(id: String) = Song(MediaId(id), "Title $id", "Artist", "Album", 1000, SongSource.DEVICE, dummyUri)

    private class FakeFavRepo : MusicRepository {
        private val _favIds = MutableStateFlow<Set<MediaId>>(emptySet())
        private val _songs = MutableStateFlow<List<Song>>(emptyList())
        fun setSongs(songs: List<Song>) { _songs.value = songs }
        override fun getSongs() = _songs
        override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
        override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
        override fun getPlaylists() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
        override fun getPlaylistsWithCounts() = flowOf(emptyList<com.arclune.domain.model.Playlist>())
        override fun getFavoriteSongIds(): kotlinx.coroutines.flow.Flow<Set<MediaId>> = _favIds
        override fun getRecentlyPlayedSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun searchSongs(query: String) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun getPlaylistSongs(playlistId: Long) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override suspend fun isFavorite(songId: MediaId) = _favIds.value.contains(songId)
        override fun observeIsFavorite(songId: MediaId) = flowOf(_favIds.value.contains(songId))
        override suspend fun toggleFavorite(songId: MediaId): Boolean {
            val current = _favIds.value
            return if (current.contains(songId)) {
                _favIds.value = current - songId
                false
            } else {
                _favIds.value = current + songId
                true
            }
        }
        override suspend fun createPlaylist(name: String) = 0L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakeFavRepo()
        fakeRepo.setSongs(listOf(makeSong("1"), makeSong("2")))
        val fakeController = object : PlaybackController {
            private val _s = MutableStateFlow(com.arclune.domain.model.PlaybackState())
            override val playbackState: StateFlow<com.arclune.domain.model.PlaybackState> = _s.asStateFlow()
            override suspend fun play(song: Song) {}
            override suspend fun playQueue(songs: List<Song>, startIndex: Int) {}
            override fun pause() {}
            override fun resume() {}
            override fun seekTo(positionMs: Long) {}
            override fun skipNext() {}
            override fun skipPrevious() {}
            override fun toggleShuffle() {}
            override fun cycleRepeatMode() {}
        }
        val playUseCase = PlaySongUseCase(fakeController)
        viewModel = FavoritesViewModel(GetFavoriteSongsUseCase(fakeRepo), ToggleFavoriteUseCase(fakeRepo), playUseCase)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_empty() = runTest(testDispatcher) {
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        assertThat(viewModel.uiState.value.songs).isEmpty()
    }

    @Test
    fun toggleFavorite_updatesState() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.toggleFavorite(makeSong("1"))
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.songs.map { it.id.value }).contains("1")
        viewModel.toggleFavorite(makeSong("1"))
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.songs).isEmpty()
    }
}
