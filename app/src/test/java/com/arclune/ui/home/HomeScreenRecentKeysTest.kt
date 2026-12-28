package com.arclune.ui.home

import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeScreenRecentKeysTest {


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

    private fun testSong(id: String, title: String): Song = Song(
        id = MediaId(id),
        title = title,
        artist = "Test Artist",
        album = "Test Album",
        durationMs = 180_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = android.net.Uri.EMPTY
    )

    @Test
    fun homeViewModel_duplicateRecentlyPlayedIds_deduplicatedInUiState(): Unit = runBlocking {
        // Reproduces the exact Samsung M21 crash condition:
        // Recently played flow contains duplicate "download_1" entries
        // (from earlier stream play + later download play of the same track).
        val duplicateSongs = listOf(
            testSong("download_1", "Track 1"),
            testSong("download_1", "Track 1"),
            testSong("download_2", "Track 2")
        )

        val repository = mock(MusicRepository::class.java)
        whenever(repository.getSongs()).thenReturn(flowOf(duplicateSongs))
        whenever(repository.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        whenever(repository.getRecentlyPlayedSongs()).thenReturn(flowOf(duplicateSongs))
        whenever(repository.getPlaylists()).thenReturn(flowOf(emptyList()))

        val permissionManager = mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(true)

        val interactionUseCase = mock(GetMostInteractedPlaylistsUseCase::class.java)
        whenever(interactionUseCase()).thenReturn(flowOf(emptyList()))

        val playlistSongsUseCase = mock(GetPlaylistSongsUseCase::class.java)
        whenever(playlistSongsUseCase(any())).thenReturn(flowOf(emptyList()))

        val songDownloadHelper = SongDownloadHelper(
            mock(com.arclune.domain.usecase.ObserveDownloadsUseCase::class.java),
            mock(com.arclune.domain.usecase.EnqueueDownloadUseCase::class.java)
        )

        val viewModel = HomeViewModel(
            getSongsUseCase = GetSongsUseCase(repository),
            getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(repository),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(mock(PlaybackController::class.java)),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repository),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repository),
            createPlaylistUseCase = CreatePlaylistUseCase(repository),
            getPlaylistsUseCase = GetPlaylistsUseCase(repository),
            getMostInteractedPlaylistsUseCase = interactionUseCase,
            getPlaylistSongsUseCase = playlistSongsUseCase,
            songDownloadHelper = songDownloadHelper,
            musicRepository = repository
        ).also { viewModelStore.put("home_${vmCounter++}", it) }

        withTimeout(10_000L) {
            while (viewModel.uiState.value.recentlyPlayed.isEmpty()) {
                kotlinx.coroutines.delay(50L)
            }
        }

        val recentSongs = viewModel.uiState.value.recentlyPlayed
        assertThat(recentSongs).hasSize(2)
        assertThat(recentSongs.map { it.id.value }).containsExactly("download_1", "download_2").inOrder()

        // Verify that LazyColumn item keys will be completely unique
        val keys = recentSongs.map { "history_${it.id.value}" }
        assertThat(keys.toSet().size).isEqualTo(keys.size)
    }
}
