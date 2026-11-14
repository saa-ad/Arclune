package com.arclune.ui.search

import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.LibraryTab
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SearchViewModelPhase10BTest {

    private val testDispatcher = StandardTestDispatcher()
    private val musicRepository = Mockito.mock(MusicRepository::class.java)
    private val playbackController = Mockito.mock(PlaybackController::class.java)
    private val songDownloadHelper = Mockito.mock(SongDownloadHelper::class.java)
    private val searchDiscoveryUseCase = Mockito.mock(SearchDiscoveryUseCase::class.java)

    private lateinit var searchSongsUseCase: SearchSongsUseCase
    private lateinit var playSongUseCase: PlaySongUseCase
    private lateinit var toggleFavoriteUseCase: ToggleFavoriteUseCase
    private lateinit var addSongToPlaylistUseCase: AddSongToPlaylistUseCase
    private lateinit var createPlaylistUseCase: CreatePlaylistUseCase
    private lateinit var getPlaylistsUseCase: GetPlaylistsUseCase

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        whenever(songDownloadHelper.observeDownloads()).thenReturn(emptyFlow())
        whenever(musicRepository.getFavoriteSongIds()).thenReturn(emptyFlow())

        searchSongsUseCase = SearchSongsUseCase(musicRepository)
        playSongUseCase = PlaySongUseCase(playbackController)
        toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepository)
        addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepository)
        createPlaylistUseCase = CreatePlaylistUseCase(musicRepository)
        getPlaylistsUseCase = GetPlaylistsUseCase(musicRepository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): SearchViewModel {
        return SearchViewModel(
            searchSongsUseCase = searchSongsUseCase,
            searchDiscoveryUseCase = searchDiscoveryUseCase,
            playSongUseCase = playSongUseCase,
            toggleFavoriteUseCase = toggleFavoriteUseCase,
            addSongToPlaylistUseCase = addSongToPlaylistUseCase,
            createPlaylistUseCase = createPlaylistUseCase,
            getPlaylistsUseCase = getPlaylistsUseCase,
            songDownloadHelper = songDownloadHelper,
            musicRepository = musicRepository
        )
    }

    @Test
    fun initialUiState_hasEmptyResultsAndNotSearching() {
        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertThat(state.query).isEmpty()
        assertThat(state.results).isEmpty()
        assertThat(state.onlineResults).isEmpty()
        assertThat(state.isSearching).isFalse()
        assertThat(state.isSearchingOnline).isFalse()
    }

    @Test
    fun searchQuery_triggersDebouncedDualSearch() = runTest(testDispatcher) {
        val testSong = Song(
            id = MediaId("song_1"),
            title = "Test Song",
            artist = "Test Artist",
            album = "Test Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = android.net.Uri.EMPTY
        )
        val onlineItem = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "123",
            title = "Online Song",
            artist = "Online Artist",
            artworkUrl = null,
            durationMs = 210_000L
        )

        whenever(musicRepository.searchSongs("test")).thenReturn(flowOf(listOf(testSong)))
        whenever(searchDiscoveryUseCase.invoke("test")).thenReturn(Result.Success(listOf(onlineItem)))

        val viewModel = createViewModel()
        viewModel.updateQuery("test")

        // Before debounce elapsed (300ms), search has not executed
        advanceTimeBy(100)
        assertThat(viewModel.uiState.value.query).isEqualTo("test")

        // Advance through debounce and execution
        advanceTimeBy(350)
        advanceUntilIdle()

        val finalState = viewModel.uiState.value
        assertThat(finalState.results).containsExactly(testSong)
        assertThat(finalState.onlineResults).containsExactly(onlineItem)
        assertThat(finalState.isSearchingOnline).isFalse()
    }

    @Test
    fun blankSearchQuery_resetsBothLocalAndOnlineResults() = runTest(testDispatcher) {
        val viewModel = createViewModel()
        viewModel.updateQuery("query")
        advanceTimeBy(350)

        viewModel.updateQuery("   ")
        advanceTimeBy(350)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.query).isEqualTo("   ")
        assertThat(state.results).isEmpty()
        assertThat(state.onlineResults).isEmpty()
        assertThat(state.isSearchingOnline).isFalse()
    }

    @Test
    fun libraryTabHierarchy_conformsToPhase10BRequirements() {
        val tabs = LibraryTab.entries.map { it.title }
        assertThat(tabs).containsExactly("Downloads", "Albums", "Artists", "Songs").inOrder()
    }
}
