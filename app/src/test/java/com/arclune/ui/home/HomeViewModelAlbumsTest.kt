package com.arclune.ui.home

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

/**
 * Home Albums stays intentionally compact (See All reaches the full Library
 * Albums tab): the shelf never carries more than 4 albums however large the
 * collection grows, while counts still reflect everything.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelAlbumsTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val viewModelStore = androidx.lifecycle.ViewModelStore()
    private var vmCounter = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    private fun song(id: String, album: String, dateAdded: Long): Song = Song(
        id = MediaId(id),
        title = "Title $id",
        artist = "Artist",
        album = album,
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Mockito.mock(Uri::class.java),
        dateAdded = dateAdded
    )

    private fun viewModel(
        songs: List<Song>,
        interacted: List<com.arclune.domain.model.InteractedPlaylist> = emptyList()
    ): HomeViewModel {
        val repository = Mockito.mock(MusicRepository::class.java)
        whenever(repository.getSongs()).thenReturn(flowOf(songs))
        whenever(repository.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        whenever(repository.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        whenever(repository.getPlaylists()).thenReturn(
            flowOf(emptyList<com.arclune.domain.model.Playlist>())
        )
        val permissionManager = Mockito.mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(true)
        val interactionUseCase =
            Mockito.mock(com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase::class.java)
        whenever(interactionUseCase()).thenReturn(flowOf(interacted))
        val playlistSongsUseCase =
            Mockito.mock(com.arclune.domain.usecase.GetPlaylistSongsUseCase::class.java)
        whenever(playlistSongsUseCase(org.mockito.kotlin.any())).thenReturn(flowOf(emptyList()))
        return HomeViewModel(
            GetSongsUseCase(repository),
            GetRecentlyPlayedUseCase(repository),
            permissionManager,
            com.arclune.domain.usecase.PlaySongUseCase(Mockito.mock(PlaybackController::class.java)),
            ToggleFavoriteUseCase(repository),
            AddSongToPlaylistUseCase(repository),
            CreatePlaylistUseCase(repository),
            GetPlaylistsUseCase(repository),
            interactionUseCase,
            playlistSongsUseCase,
            SongDownloadHelper(
                Mockito.mock(com.arclune.domain.usecase.ObserveDownloadsUseCase::class.java),
                Mockito.mock(com.arclune.domain.usecase.EnqueueDownloadUseCase::class.java)
            ),
            repository
        ).also { viewModelStore.put("home_${vmCounter++}", it) }
    }

    @Test
    fun albumsShelf_isCappedAtFourWhileCountsStayComplete(): Unit = runBlocking {
        val songs = listOf(
            song("1", "Album A", 1L), song("2", "Album B", 2L),
            song("3", "Album C", 3L), song("4", "Album D", 4L),
            song("5", "Album E", 5L), song("6", "Album F", 6L),
            song("7", "Album A", 7L), song("8", "Album B", 8L)
        )
        val vm = viewModel(songs)

        withTimeout(10_000L) {
            while (vm.uiState.value.totalSongs != songs.size) {
                kotlinx.coroutines.delay(50L)
            }
        }

        val state = vm.uiState.value
        assertThat(state.totalSongs).isEqualTo(8)
        assertThat(state.totalAlbums).isEqualTo(6)
        assertThat(state.albums).hasSize(4)
    }

    @Test
    fun albumsShelf_smallLibrary_showsAllAvailable(): Unit = runBlocking {
        val songs = listOf(song("1", "Album A", 1L), song("2", "Album B", 2L))
        val vm = viewModel(songs)

        withTimeout(10_000L) {
            while (vm.uiState.value.totalSongs != songs.size) {
                kotlinx.coroutines.delay(50L)
            }
        }

        assertThat(vm.uiState.value.albums).hasSize(2)
    }

    @Test
    fun mostInteracted_emptyUntilRealInteraction(): Unit = runBlocking {
        val vm = viewModel(listOf(song("1", "Album A", 1L)))

        withTimeout(10_000L) {
            while (vm.uiState.value.totalSongs == 0) {
                kotlinx.coroutines.delay(50L)
            }
        }

        // No history → no featured playlists (section stays hidden).
        assertThat(vm.mostInteractedPlaylists.value).isEmpty()
    }

    @Test
    fun mostInteracted_exposesRankedPlaylistsAndCovers(): Unit = runBlocking {
        val playlist = com.arclune.domain.model.Playlist(id = 3L, name = "Mix", songCount = 2)
        val entry = com.arclune.domain.model.InteractedPlaylist(playlist = playlist, playCount = 5)
        val vm = viewModel(listOf(song("1", "Album A", 1L)), interacted = listOf(entry))
        val collectJob = launch { vm.mostInteractedPlaylists.collect {} }

        withTimeout(10_000L) {
            while (vm.mostInteractedPlaylists.value.isEmpty()) {
                kotlinx.coroutines.delay(50L)
            }
        }
        collectJob.cancel()

        assertThat(vm.mostInteractedPlaylists.value.map { it.playlist.id }).containsExactly(3L)
        assertThat(vm.mostInteractedPlaylists.value.single().playCount).isEqualTo(5)
    }
}
