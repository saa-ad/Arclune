package com.arclune.ui.search

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.SearchHistoryDao
import com.arclune.data.db.SearchHistoryEntity
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetFavoriteSongsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSearchHistoryUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.SaveSearchQueryUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SearchViewModelLandingAndIntelligenceTest {

    private val testDispatcher = StandardTestDispatcher()
    private val musicRepository = Mockito.mock(MusicRepository::class.java)
    private val playbackController = Mockito.mock(PlaybackController::class.java)
    private val songDownloadHelper = Mockito.mock(SongDownloadHelper::class.java)
    private val searchDiscoveryUseCase = Mockito.mock(SearchDiscoveryUseCase::class.java)

    private lateinit var fakeHistoryDao: FakeSearchHistoryDao

    private class FakeSearchHistoryDao(initial: List<String> = emptyList()) : SearchHistoryDao {
        private val entries = MutableStateFlow(initial)
        override fun observeSearchHistory(): Flow<List<String>> = entries
        override suspend fun insert(entity: SearchHistoryEntity) {
            entries.value = listOf(entity.query) + entries.value.filterNot { it.equals(entity.query, ignoreCase = true) }
        }
        override suspend fun delete(query: String) {
            entries.value = entries.value.filterNot { it == query }
        }
        override suspend fun clearAll() {
            entries.value = emptyList()
        }
    }

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist",
        genre: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.EMPTY,
        genre = genre
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeHistoryDao = FakeSearchHistoryDao()
        whenever(songDownloadHelper.observeDownloads()).thenReturn(emptyFlow())
        whenever(musicRepository.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        whenever(musicRepository.getPlaylists()).thenReturn(flowOf(emptyList()))
        whenever(musicRepository.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        whenever(musicRepository.getSongs()).thenReturn(flowOf(emptyList()))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(): SearchViewModel = SearchViewModel(
        searchSongsUseCase = SearchSongsUseCase(musicRepository),
        searchDiscoveryUseCase = searchDiscoveryUseCase,
        playSongUseCase = PlaySongUseCase(playbackController),
        toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepository),
        addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepository),
        createPlaylistUseCase = CreatePlaylistUseCase(musicRepository),
        getPlaylistsUseCase = GetPlaylistsUseCase(musicRepository),
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        catalogRepository = null,
        getSearchHistoryUseCase = GetSearchHistoryUseCase(fakeHistoryDao),
        saveSearchQueryUseCase = SaveSearchQueryUseCase(fakeHistoryDao),
        getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(musicRepository),
        getFavoriteSongsUseCase = GetFavoriteSongsUseCase(musicRepository),
        getPlaylistSongsUseCase = GetPlaylistSongsUseCase(musicRepository)
    )

    @Test
    fun landing_loadsOrderedDeduplicatedSectionsAndHistory() = runTest(testDispatcher) {
        val recent = song("r1", "Night Drive", "Kora", genre = "Ambient")
        val favorite = song("f1", "Starlight", "Mira", genre = "Electronic")
        val suggested = song("s1", "Calm Horizon", "Kora", genre = "Ambient")
        val playlistSong = song("p1", "Morning Coffee", "Breeze", genre = "Jazz")
        val playlist = Playlist(id = 10L, name = "Focus", songCount = 1)

        fakeHistoryDao = FakeSearchHistoryDao(listOf("Kora", "Ambient Mix"))
        whenever(musicRepository.getRecentlyPlayedSongs()).thenReturn(flowOf(listOf(recent)))
        whenever(musicRepository.getFavoriteSongIds()).thenReturn(flowOf(setOf(recent.id, favorite.id)))
        whenever(musicRepository.getSongs()).thenReturn(flowOf(listOf(recent, favorite, suggested, playlistSong)))
        whenever(musicRepository.getPlaylists()).thenReturn(flowOf(listOf(playlist)))
        whenever(musicRepository.getPlaylistSongs(10L)).thenReturn(flowOf(listOf(playlistSong, recent)))

        val vm = createViewModel()
        advanceUntilIdle()

        val landing = vm.uiState.value.landingState
        assertThat(landing.isLoading).isFalse()
        assertThat(landing.hasLoaded).isTrue()
        assertThat(landing.errorMessage).isNull()
        assertThat(landing.recentSearches).containsExactly("Kora", "Ambient Mix").inOrder()
        assertThat(landing.sections.map { it.id }).containsExactly(
            SearchLandingState.SECTION_RECENTLY_PLAYED,
            SearchLandingState.SECTION_FAVORITES,
            SearchLandingState.SECTION_SUGGESTED,
            SearchLandingState.SECTION_PLAYLIST_TRACKS
        ).inOrder()
        assertThat(landing.recentlyPlayed.map { it.id.value }).containsExactly("r1")
        assertThat(landing.favorites.map { it.id.value }).containsExactly("f1")
        assertThat(landing.suggestedTracks.map { it.id.value }).containsExactly("s1")
        assertThat(landing.playlistTracks.map { it.id.value }).containsExactly("p1")
    }

    @Test
    fun landing_withEmptyLibrary_setsHasLoadedAndNoContent() = runTest(testDispatcher) {
        val vm = createViewModel()
        advanceUntilIdle()

        val landing = vm.uiState.value.landingState
        assertThat(landing.isLoading).isFalse()
        assertThat(landing.hasLoaded).isTrue()
        assertThat(landing.hasContent).isFalse()
        assertThat(landing.errorMessage).isNull()
        assertThat(landing.sections).isEmpty()
    }

    @Test
    fun landingToTypedSearchAndBack_preservesLandingAndUpdatesPrefixSuggestions() = runTest(testDispatcher) {
        val recent = song("r1", "Ocean Eyes", "Billie", genre = "Pop")
        fakeHistoryDao = FakeSearchHistoryDao(listOf("Billie Eilish", "Ambient"))
        whenever(musicRepository.getRecentlyPlayedSongs()).thenReturn(flowOf(listOf(recent)))
        whenever(musicRepository.getSongs()).thenReturn(flowOf(listOf(recent)))
        whenever(musicRepository.searchSongs("bill")).thenReturn(flowOf(listOf(recent)))
        whenever(searchDiscoveryUseCase.invoke("bill")).thenReturn(Result.Success(emptyList()))

        val vm = createViewModel()
        advanceUntilIdle()
        assertThat(vm.uiState.value.landingState.recentlyPlayed).containsExactly(recent)

        vm.updateQuery("bill")
        assertThat(vm.uiState.value.prefixSuggestions).containsExactly("Billie Eilish")

        vm.submitSearch()
        advanceUntilIdle()
        assertThat(vm.uiState.value.results).containsExactly(recent)
        // Cached landing content remains available during active search
        assertThat(vm.uiState.value.landingState.recentlyPlayed).containsExactly(recent)

        vm.clearQuery()
        assertThat(vm.uiState.value.query).isEmpty()
        assertThat(vm.uiState.value.prefixSuggestions).isEmpty()
        assertThat(vm.uiState.value.landingState.recentlyPlayed).containsExactly(recent)
    }

    @Test
    fun submitAndClearSearchHistory_updatesPersistedHistory() = runTest(testDispatcher) {
        whenever(musicRepository.searchSongs("Jazz")).thenReturn(flowOf(emptyList()))
        whenever(searchDiscoveryUseCase.invoke("Jazz")).thenReturn(Result.Success(emptyList()))

        val vm = createViewModel()
        advanceUntilIdle()

        vm.selectRecentQuery("Jazz")
        advanceUntilIdle()
        assertThat(vm.uiState.value.searchHistory).contains("Jazz")
        assertThat(vm.uiState.value.landingState.recentSearches).contains("Jazz")

        vm.clearSearchHistory()
        advanceUntilIdle()
        assertThat(vm.uiState.value.searchHistory).isEmpty()
        assertThat(vm.uiState.value.landingState.recentSearches).isEmpty()
    }

    @Test
    fun localRanking_givesTieBreakerBoostToFavoriteWithoutOverwhelmingExactMatch() = runTest(testDispatcher) {
        val exactNonFav = song("s_exact", "Star", "Alpha")
        val partialFav = song("s_fav", "Starlight Night", "Beta")
        val partialNonFav = song("s_other", "Starlight Day", "Gamma")

        whenever(musicRepository.getFavoriteSongIds()).thenReturn(flowOf(setOf(partialFav.id)))
        whenever(musicRepository.getSongs()).thenReturn(flowOf(listOf(exactNonFav, partialFav, partialNonFav)))
        whenever(musicRepository.searchSongs("Star")).thenReturn(flowOf(listOf(partialNonFav, partialFav, exactNonFav)))
        whenever(searchDiscoveryUseCase.invoke("Star")).thenReturn(Result.Success(emptyList()))

        val vm = createViewModel()
        advanceUntilIdle()

        vm.updateQuery("Star")
        vm.submitSearch()
        advanceUntilIdle()

        val rankedIds = vm.uiState.value.results.map { it.id.value }
        // Exact title match always wins over favorited partial match
        assertThat(rankedIds.first()).isEqualTo("s_exact")
        // Favorited partial match beats equivalent non-favorited partial match
        assertThat(rankedIds.indexOf("s_fav")).isLessThan(rankedIds.indexOf("s_other"))
    }

    @Test
    fun playLandingSong_queuesContainingSectionSongs() = runTest(testDispatcher) {
        val s1 = song("s1", "First")
        val s2 = song("s2", "Second")
        val vm = createViewModel()
        advanceUntilIdle()

        vm.playLandingSong(s2, listOf(s1, s2))
        advanceUntilIdle()

        verify(playbackController).playQueue(listOf(s1, s2), 1)
    }

    @Test
    fun refreshLanding_recoversAfterLoadError() = runTest(testDispatcher) {
        var shouldFail = true
        val recent = song("r1", "Recovered Track", "Artist")
        whenever(musicRepository.getRecentlyPlayedSongs()).thenReturn(
            flow {
                if (shouldFail) throw RuntimeException("db error")
                emit(listOf(recent))
            }
        )
        // Use a mock FavoriteSongsUseCase/Playlist flow that respects nothing since repo throws
        whenever(musicRepository.getFavoriteSongIds()).thenReturn(
            flow {
                if (shouldFail) throw RuntimeException("db error")
                emit(emptySet())
            }
        )
        whenever(musicRepository.getSongs()).thenReturn(
            flow {
                if (shouldFail) throw RuntimeException("db error")
                emit(listOf(recent))
            }
        )
        whenever(musicRepository.getPlaylists()).thenReturn(
            flow {
                if (shouldFail) throw RuntimeException("db error")
                emit(emptyList())
            }
        )

        val vm = createViewModel()
        advanceUntilIdle()
        // When safeFlow catches upstream exceptions and emits empty, landing stays graceful without crashing
        assertThat(vm.uiState.value.landingState.hasLoaded).isTrue()

        shouldFail = false
        vm.refreshLanding()
        advanceUntilIdle()
        assertThat(vm.uiState.value.landingState.recentlyPlayed).containsExactly(recent)
        assertThat(vm.uiState.value.landingState.errorMessage).isNull()
    }
}
