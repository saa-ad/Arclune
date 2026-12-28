package com.arclune.ui.search

import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogProviderFailure
import com.arclune.domain.repository.CatalogRepository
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
import com.arclune.ui.library.CatalogCollectionRoute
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
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.whenever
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
        whenever(musicRepository.getPlaylists()).thenReturn(emptyFlow())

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

    private fun createViewModel(catalogRepository: CatalogRepository? = null): SearchViewModel {
        return if (catalogRepository != null) {
            SearchViewModel(
                searchSongsUseCase = searchSongsUseCase,
                searchDiscoveryUseCase = searchDiscoveryUseCase,
                playSongUseCase = playSongUseCase,
                toggleFavoriteUseCase = toggleFavoriteUseCase,
                addSongToPlaylistUseCase = addSongToPlaylistUseCase,
                createPlaylistUseCase = createPlaylistUseCase,
                getPlaylistsUseCase = getPlaylistsUseCase,
                songDownloadHelper = songDownloadHelper,
                musicRepository = musicRepository,
                catalogRepository = catalogRepository
            )
        } else {
            SearchViewModel(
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
    }

    private open class FakeSearchCatalogRepository : CatalogRepository {
        var albumSearchHandler: suspend (String) -> CatalogBatchResult<CatalogAlbum> = { CatalogBatchResult(emptyList()) }
        var artistSearchHandler: suspend (String) -> CatalogBatchResult<CatalogArtist> = { CatalogBatchResult(emptyList()) }
        var supportedAlbums = setOf("itunes", "audius")
        var supportedArtists = setOf("itunes", "audius")

        override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?) =
            CatalogBatchResult<CatalogTrack>(emptyList())

        override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) =
            albumSearchHandler(query)

        override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) =
            artistSearchHandler(query)

        override suspend fun getAlbum(providerId: String, providerAlbumId: String) =
            CatalogResult.Unsupported(providerId, "getAlbum")

        override suspend fun getArtist(providerId: String, providerArtistId: String): CatalogResult<CatalogArtistResolution> =
            CatalogResult.Unsupported(providerId, "getArtist")

        override suspend fun getArtistAlbums(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
            CatalogResult.Unsupported(providerId, "getArtistAlbums")

        override suspend fun getArtistTracks(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
            CatalogResult.Unsupported(providerId, "getArtistTracks")

        override suspend fun getRelatedTracks(providerId: String, providerTrackId: String, limit: Int, offset: Int) =
            CatalogResult.Unsupported(providerId, "getRelatedTracks")

        override fun supportsAlbumDetail(providerId: String) = providerId.lowercase() in supportedAlbums
        override fun supportsArtistDetail(providerId: String) = providerId.lowercase() in supportedArtists
    }

    @Test
    fun initialUiState_hasEmptyResultsAndNotSearching() {
        val viewModel = createViewModel()
        val state = viewModel.uiState.value

        assertThat(state.query).isEmpty()
        assertThat(state.selectedCategory).isEqualTo(SearchCategory.ALL)
        assertThat(state.results).isEmpty()
        assertThat(state.localAlbums).isEmpty()
        assertThat(state.localArtists).isEmpty()
        assertThat(state.onlineResults).isEmpty()
        assertThat(state.onlineAlbums).isEmpty()
        assertThat(state.onlineArtists).isEmpty()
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

        // Explicit submission (Phase 1): typing alone does not fire provider calls
        advanceTimeBy(350)
        assertThat(viewModel.uiState.value.query).isEqualTo("test")
        assertThat(viewModel.uiState.value.onlineResults).isEmpty()

        viewModel.submitSearch()
        advanceUntilIdle()

        val finalState = viewModel.uiState.value
        assertThat(finalState.results).containsExactly(testSong)
        assertThat(finalState.onlineResults).containsExactly(onlineItem)
        assertThat(finalState.isSearchingOnline).isFalse()
    }

    @Test
    fun blankSearchQuery_resetsAllLocalAndRemoteEntityResults() = runTest(testDispatcher) {
        val fakeCatalog = FakeSearchCatalogRepository().apply {
            albumSearchHandler = { CatalogBatchResult(listOf(CatalogAlbum("itunes", "alb1", "Darshan Hits", "Darshan"))) }
            artistSearchHandler = { CatalogBatchResult(listOf(CatalogArtist("itunes", "art1", "Darshan Raval"))) }
        }
        whenever(musicRepository.searchSongs("darshan")).thenReturn(flowOf(emptyList()))
        whenever(searchDiscoveryUseCase.invoke("darshan")).thenReturn(
            Result.Success(listOf(DiscoveryItem("jiosaavn", "js1", "Darshan Track", "Darshan")))
        )

        val viewModel = createViewModel(fakeCatalog)
        viewModel.updateQuery("darshan")
        viewModel.submitSearch()
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.onlineAlbums).hasSize(1)
        assertThat(viewModel.uiState.value.onlineArtists).hasSize(1)

        viewModel.updateQuery("   ")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.query).isEqualTo("   ")
        assertThat(state.results).isEmpty()
        assertThat(state.localAlbums).isEmpty()
        assertThat(state.localArtists).isEmpty()
        assertThat(state.onlineResults).isEmpty()
        assertThat(state.onlineAlbums).isEmpty()
        assertThat(state.onlineArtists).isEmpty()
        assertThat(state.isSearchingOnline).isFalse()
        assertThat(state.isSearchingAlbums).isFalse()
        assertThat(state.isSearchingArtists).isFalse()
    }

    @Test
    fun separatedSearchEntities_categorySelection_andNavigabilityGating_workAcrossLocalAndRemote() = runTest(testDispatcher) {
        val localTrack = Song(
            id = MediaId("loc_1"),
            title = "Local Track Only",
            artist = "Darshan",
            album = "Local Album Only",
            durationMs = 150_000L,
            source = SongSource.DEVICE,
            uri = android.net.Uri.parse("file:///loc1.mp3")
        )
        val localAlbum = Album(MediaId("loc_alb_1"), "Darshan Unplugged Local", "Darshan Raval", songCount = 5)
        val localArtist = Artist(MediaId("loc_art_1"), "Darshan Raval", songCount = 6, albumCount = 2)

        val remoteTrack = DiscoveryItem("jiosaavn", "tr_rem_1", "Remote Darshan Track", "Darshan Raval")
        val navigableAlbum = CatalogAlbum("itunes", "it_alb_1", "Darshan Remote Album", "Darshan Raval", trackCount = 8)
        val nonNavigableAlbum = CatalogAlbum("jiosaavn", "jio_alb_1", "Unsupported Album", "Darshan")
        val navigableArtist = CatalogArtist("audius", "au_art_1", "Darshan")
        val nonNavigableArtist = CatalogArtist("jiosaavn", "jio_art_1", "Darshan Jio")

        val fakeCatalog = FakeSearchCatalogRepository().apply {
            albumSearchHandler = {
                CatalogBatchResult(listOf(navigableAlbum, nonNavigableAlbum), succeededProviders = setOf("itunes", "jiosaavn"))
            }
            artistSearchHandler = {
                CatalogBatchResult(listOf(navigableArtist, nonNavigableArtist), succeededProviders = setOf("audius", "jiosaavn"))
            }
        }
        whenever(musicRepository.searchSongs("Darshan")).thenReturn(flowOf(listOf(localTrack)))
        whenever(musicRepository.getAlbums()).thenReturn(flowOf(listOf(localAlbum)))
        whenever(musicRepository.getArtists()).thenReturn(flowOf(listOf(localArtist)))
        whenever(searchDiscoveryUseCase.invoke("Darshan")).thenReturn(Result.Success(listOf(remoteTrack)))

        val vm = createViewModel(fakeCatalog)
        vm.updateQuery("Darshan")
        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.localArtists).containsExactly(localArtist)
        assertThat(state.localAlbums).containsExactly(localAlbum)
        assertThat(state.results).containsExactly(localTrack)
        assertThat(state.onlineResults).containsExactly(remoteTrack)
        assertThat(state.onlineAlbums.map { it.routeId }).containsExactly(
            CatalogCollectionRoute.albumRouteIdOrNull(navigableAlbum),
            null // jiosaavn is NOT supported -> never claims navigability
        ).inOrder()
        assertThat(state.onlineArtists.map { it.routeId }).containsExactly(
            CatalogCollectionRoute.artistRouteIdOrNull(navigableArtist),
            null
        ).inOrder()

        vm.selectCategory(SearchCategory.ALBUMS)
        assertThat(vm.uiState.value.selectedCategory).isEqualTo(SearchCategory.ALBUMS)
        vm.selectCategory(SearchCategory.ARTISTS)
        assertThat(vm.uiState.value.selectedCategory).isEqualTo(SearchCategory.ARTISTS)
        vm.selectCategory(SearchCategory.SONGS)
        assertThat(vm.uiState.value.selectedCategory).isEqualTo(SearchCategory.SONGS)
    }

    @Test
    fun partialFailure_keepsHealthyResults_andRetryRecoversFailedSearch() = runTest(testDispatcher) {
        var failArtists = true
        val fakeCatalog = FakeSearchCatalogRepository().apply {
            albumSearchHandler = {
                CatalogBatchResult(
                    items = listOf(CatalogAlbum("itunes", "a1", "Darshan Live", "Darshan")),
                    succeededProviders = setOf("itunes"),
                    failedProviders = mapOf("audius" to CatalogProviderFailure("audius", "Timeout"))
                )
            }
            artistSearchHandler = {
                if (failArtists) {
                    CatalogBatchResult(
                        items = emptyList(),
                        failedProviders = mapOf("itunes" to CatalogProviderFailure("itunes", "Offline"))
                    )
                } else {
                    CatalogBatchResult(
                        items = listOf(CatalogArtist("itunes", "art_1", "Darshan")),
                        succeededProviders = setOf("itunes")
                    )
                }
            }
        }
        whenever(musicRepository.searchSongs("Darshan")).thenReturn(flowOf(emptyList()))
        whenever(searchDiscoveryUseCase.invoke("Darshan")).thenReturn(
            Result.Success(listOf(DiscoveryItem("audius", "t1", "Darshan Intro", "Darshan")))
        )

        val vm = createViewModel(fakeCatalog)
        vm.updateQuery("Darshan")
        vm.submitSearch()
        advanceUntilIdle()

        val partialState = vm.uiState.value
        assertThat(partialState.onlineResults).hasSize(1)
        assertThat(partialState.onlineAlbums).hasSize(1)
        assertThat(partialState.artistErrorMessage).contains("Offline")
        assertThat(partialState.partialWarningMessage).isEqualTo("Some music providers could not be reached.")

        // Recover artists on retry without failing stale state
        failArtists = false
        fakeCatalog.albumSearchHandler = {
            CatalogBatchResult(
                items = listOf(CatalogAlbum("itunes", "a1", "Darshan Live", "Darshan")),
                succeededProviders = setOf("itunes")
            )
        }
        vm.retrySearch()
        advanceUntilIdle()

        val recovered = vm.uiState.value
        assertThat(recovered.onlineArtists).hasSize(1)
        assertThat(recovered.artistErrorMessage).isNull()
        assertThat(recovered.partialWarningMessage).isNull()
    }

    @Test
    fun staleQueryChange_clearsOldResultsBeforeNewResultsArrive() = runTest(testDispatcher) {
        val fakeCatalog = FakeSearchCatalogRepository().apply {
            albumSearchHandler = { q ->
                if (q == "first") CatalogBatchResult(listOf(CatalogAlbum("itunes", "alb1", "First Album", "Artist")))
                else CatalogBatchResult(emptyList())
            }
            artistSearchHandler = { CatalogBatchResult(emptyList()) }
        }
        whenever(musicRepository.searchSongs("first")).thenReturn(flowOf(emptyList()))
        whenever(searchDiscoveryUseCase.invoke("first")).thenReturn(
            Result.Success(listOf(DiscoveryItem("audius", "tr1", "First Track", "Artist")))
        )
        whenever(musicRepository.searchSongs("second")).thenReturn(flowOf(emptyList()))
        whenever(searchDiscoveryUseCase.invoke("second")).thenReturn(Result.Success(emptyList()))

        val vm = createViewModel(fakeCatalog)
        vm.updateQuery("first")
        vm.submitSearch()
        advanceUntilIdle()
        assertThat(vm.uiState.value.onlineAlbums).hasSize(1)
        assertThat(vm.uiState.value.onlineResults).hasSize(1)

        // Submitting a new query clears previous query's stale album/track results immediately
        vm.updateQuery("second")
        vm.submitSearch()
        assertThat(vm.uiState.value.onlineAlbums).isEmpty()
        assertThat(vm.uiState.value.onlineResults).isEmpty()
        advanceUntilIdle()
        assertThat(vm.uiState.value.onlineAlbums).isEmpty()
        assertThat(vm.uiState.value.onlineResults).isEmpty()
    }

    @Test
    fun libraryTabHierarchy_conformsToPhase10BRequirements() {
        val tabs = LibraryTab.entries.map { it.title }
        assertThat(tabs).containsExactly("Downloads", "Albums", "Artists", "Songs").inOrder()
    }
}
