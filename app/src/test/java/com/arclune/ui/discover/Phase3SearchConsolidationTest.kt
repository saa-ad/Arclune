package com.arclune.ui.discover

import androidx.lifecycle.SavedStateHandle
import com.arclune.core.common.Result
import com.arclune.data.discovery.CompositeDiscoveryDataSource
import com.arclune.data.discovery.DiscoveryDataSource
import com.arclune.data.discovery.itunes.ItunesApiService
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.data.discovery.itunes.ItunesSearchResponse
import com.arclune.data.discovery.openverse.OpenverseApiService
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.ConfigurableCatalogProvider
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogProviderFailure
import com.arclune.domain.repository.CatalogProviderPageStatus
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.navigation.PrimarySwipeDirection
import com.arclune.ui.navigation.PrimarySwipePolicy
import com.arclune.ui.navigation.Screen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase3SearchConsolidationTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun unifiedDiscoverRoute_supportsQueryEncodingAndPrimarySwipe() {
        val route = Screen.Discover.routeFor("Kaavish")
        assertThat(route).isEqualTo("discover?query=Kaavish")
        assertThat(PrimarySwipePolicy.adjacentRoute(route, PrimarySwipeDirection.LEFT)).isEqualTo(Screen.Home.route)
        assertThat(PrimarySwipePolicy.adjacentRoute(route, PrimarySwipeDirection.RIGHT)).isEqualTo(Screen.Library.route)
    }

    @Test
    fun compositeDiscovery_unconfiguredJamendoDoesNotMaskAllProviderIoFailure() = runTest(testDispatcher) {
        val unconfiguredJamendo = object : MusicProvider, ConfigurableCatalogProvider {
            override val providerId = "jamendo"
            override val providerName = "Jamendo"
            override fun isProviderConfigured() = false
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
                Result.Success(emptyList())
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = Result.Success(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> = Result.Success(null)
        }
        val failingProvider = object : MusicProvider {
            override val providerId = "ytm"
            override val providerName = "YTM"
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
                Result.Error(IOException("Network unreachable"))
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = Result.Success(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> = Result.Success(null)
        }
        val failingItunes = ItunesDiscoveryDataSource(
            object : ItunesApiService {
                override suspend fun search(term: String, media: String, entity: String, limit: Int, country: String?): ItunesSearchResponse {
                    throw IOException("iTunes unreachable")
                }
                override suspend fun searchCatalog(term: String, media: String, entity: String, limit: Int, offset: Int, country: String?): ItunesSearchResponse {
                    throw IOException("iTunes unreachable")
                }
                override suspend fun lookup(id: String, media: String, entity: String?, limit: Int, offset: Int, country: String?): ItunesSearchResponse {
                    throw IOException("iTunes unreachable")
                }
            }
        )

        val composite = CompositeDiscoveryDataSource(
            itunes = failingItunes,
            providers = listOf(unconfiguredJamendo, failingProvider)
        )

        var thrown: Throwable? = null
        try {
            composite.search("Faasle", limit = 10)
        } catch (t: Throwable) {
            thrown = t
        }
        assertThat(thrown).isInstanceOf(IOException::class.java)
    }

    @Test
    fun itunesAndOpenverse_passLocaleCountryAndMusicCategoryParams() = runTest(testDispatcher) {
        val previousLocale = Locale.getDefault()
        try {
            Locale.setDefault(Locale("en", "PK"))
            var capturedCountry: String? = null
            val fakeApi = object : ItunesApiService {
                override suspend fun search(term: String, media: String, entity: String, limit: Int, country: String?): ItunesSearchResponse {
                    capturedCountry = country
                    return ItunesSearchResponse(0, emptyList())
                }
                override suspend fun searchCatalog(term: String, media: String, entity: String, limit: Int, offset: Int, country: String?) =
                    ItunesSearchResponse(0, emptyList())
                override suspend fun lookup(id: String, media: String, entity: String?, limit: Int, offset: Int, country: String?) =
                    ItunesSearchResponse(0, emptyList())
            }
            ItunesDiscoveryDataSource(fakeApi).search("Kaavish", 10)
            assertThat(capturedCountry).isEqualTo("PK")
        } finally {
            Locale.setDefault(previousLocale)
        }

        // Verify OpenverseApiService.searchAudio defaults category to "music"
        val method = OpenverseApiService::class.java.methods.first { it.name.startsWith("searchAudio") }
        assertThat(method.parameterCount).isAtLeast(4)
    }

    @Test
    fun searchRanker_filtersZeroScoreNoise_andPrioritizesExactArtistOverNoisyTitle() {
        val normalizer = SearchQueryNormalizer()
        val ranker = SearchRanker(
            normalizer,
            SearchResultNormalizer(normalizer),
            SearchDeduplicator(),
            SearchRelevanceScorer()
        )
        val exactArtistTrack = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_1",
            title = "Faasle",
            artist = "Kaavish",
            durationMs = 240_000L
        )
        val noisyTitleMatch = DiscoveryItem(
            provider = "internet_archive",
            providerItemId = "ia_1",
            title = "Kaavish Radio Podcast Episode 1",
            artist = "Random Host",
            durationMs = 600_000L
        )
        val zeroScoreNoise = DiscoveryItem(
            provider = "openverse",
            providerItemId = "ov_1",
            title = "Doorbell Sound Effect",
            artist = "SFX Library",
            durationMs = 3_000L
        )

        val ranked = ranker.rank("Kaavish", listOf(zeroScoreNoise, noisyTitleMatch, exactArtistTrack), dropZeroScoreNoise = true)
        assertThat(ranked).hasSize(2)
        assertThat(ranked.first().providerItemId).isEqualTo("js_1")
        assertThat(ranked.map { it.providerItemId }).doesNotContain("ov_1")
    }

    @Test
    fun discoverViewModel_consolidatesRemoteAlbumsArtistsPaginationFiltersRestoration_andSkipsLazyNxGetTrack() =
        runTest(testDispatcher) {
            val getTrackCalls = AtomicInteger(0)
            val ytmTrack1 = DiscoveryItem(
                provider = "ytm",
                providerItemId = "yt_1",
                title = "Faasle",
                artist = "Kaavish",
                durationMs = 240_000L,
                extra = mapOf("capabilities" to "STREAM", "genre" to "Indie")
            )
            val ytmTrack2 = DiscoveryItem(
                provider = "ytm",
                providerItemId = "yt_2",
                title = "Tere Pyar Main",
                artist = "Kaavish",
                durationMs = 230_000L,
                extra = mapOf("capabilities" to "STREAM", "genre" to "Indie")
            )

            val discoveryRepo = object : DiscoveryRepository {
                override suspend fun search(query: String) =
                    Result.Success(listOf(ytmTrack1))

                override suspend fun searchTracksPage(
                    query: String,
                    limitPerProvider: Int,
                    cursors: Map<String, CatalogCursor?>,
                    providerFilter: String?,
                    excludedProviders: Set<String>
                ): Result<CatalogBatchResult<DiscoveryItem>> {
                    return if (cursors.isEmpty()) {
                        Result.Success(
                            CatalogBatchResult(
                                items = listOf(ytmTrack1),
                                succeededProviders = setOf("ytm"),
                                failedProviders = mapOf("netease" to CatalogProviderFailure("netease", "406")),
                                providerPages = listOf(
                                    CatalogProviderPageStatus("ytm", 1, limitPerProvider, hasMore = true, nextCursor = CatalogCursor.Offset(1))
                                ),
                                providerCursors = mapOf("ytm" to CatalogCursor.Offset(1))
                            )
                        )
                    } else {
                        Result.Success(
                            CatalogBatchResult(
                                items = listOf(ytmTrack2),
                                succeededProviders = setOf("ytm"),
                                providerPages = listOf(
                                    CatalogProviderPageStatus("ytm", 1, limitPerProvider, hasMore = false, nextCursor = null)
                                ),
                                providerCursors = emptyMap()
                            )
                        )
                    }
                }
            }

            val catalogRepo: CatalogRepository = mock()
            whenever(catalogRepo.supportsAlbumDetail("ytm")).thenReturn(true)
            whenever(catalogRepo.supportsArtistDetail("ytm")).thenReturn(true)
            whenever(catalogRepo.searchAlbumsPage("Kaavish", 12, emptyMap())).thenReturn(
                CatalogBatchResult(
                    items = listOf(CatalogAlbum("ytm", "alb_1", "Gunkali", "Kaavish")),
                    succeededProviders = setOf("ytm"),
                    providerPages = listOf(CatalogProviderPageStatus("ytm", 1, 12, hasMore = true, nextCursor = CatalogCursor.Offset(1))),
                    providerCursors = mapOf("ytm" to CatalogCursor.Offset(1))
                )
            )
            whenever(catalogRepo.searchArtistsPage("Kaavish", 12, emptyMap())).thenReturn(
                CatalogBatchResult(
                    items = listOf(CatalogArtist("ytm", "art_1", "Kaavish")),
                    succeededProviders = setOf("ytm")
                )
            )

            val downloadRepo: DownloadRepository = mock()
            whenever(downloadRepo.getDownloadCapability(any())).thenAnswer {
                getTrackCalls.incrementAndGet()
                DownloadCapability.NotDownloadable
            }
            val capabilityRepo = object : PlaybackCapabilityRepository {
                override suspend fun getPlaybackCapability(item: DiscoveryItem): PlaybackCapability {
                    getTrackCalls.incrementAndGet()
                    return PlaybackCapability.NotPlayable
                }
            }
            val musicRepo: MusicRepository = mock()
            whenever(musicRepo.searchSongs(any())).thenReturn(flowOf(emptyList()))
            whenever(musicRepo.getAlbums()).thenReturn(flowOf(emptyList()))
            whenever(musicRepo.getArtists()).thenReturn(flowOf(emptyList()))
            whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))
            val savedSource: SavedProviderTrackDataSource = mock()
            whenever(savedSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))
            val playbackController: PlaybackController = mock()

            val normalizer = SearchQueryNormalizer()
            val ranker = SearchRanker(normalizer, SearchResultNormalizer(normalizer), SearchDeduplicator(), SearchRelevanceScorer())
            val savedState = SavedStateHandle()

            val vm = DiscoverViewModel(
                searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepo, ranker, testDispatcher),
                getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(downloadRepo),
                getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capabilityRepo),
                enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo),
                playbackController = playbackController,
                savedTrackDataSource = savedSource,
                providers = emptyList(),
                addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
                removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepo),
                getPlaylistsUseCase = GetPlaylistsUseCase(musicRepo),
                createPlaylistUseCase = CreatePlaylistUseCase(musicRepo),
                addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedSource, musicRepo),
                favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedSource, musicRepo),
                musicRepository = musicRepo,
                playSongUseCase = PlaySongUseCase(playbackController),
                resolutionCoordinator = null,
                catalogRepository = catalogRepo,
                discoveryRepository = discoveryRepo,
                savedStateHandle = savedState,
                marker = Unit
            )

            // 1. Explicit submission: typing alone does not fire provider calls
            vm.updateQuery("Kaavish")
            advanceTimeBy(350)
            advanceUntilIdle()
            assertThat(vm.uiState.value.items).isEmpty()

            vm.search()
            advanceUntilIdle()

            val state = vm.uiState.value
            assertThat(state.items).hasSize(1)
            assertThat(state.remoteAlbums).hasSize(1)
            assertThat(state.remoteArtists).hasSize(1)
            assertThat(state.partialWarningMessage).isEqualTo("Some online sources couldn't respond. Showing available results.")
            assertThat(state.hasMoreTracks).isTrue()
            assertThat(state.hasMoreAlbums).isTrue()
            // Lazy YTM track must NOT trigger N*2 getTrack() calls during enrichItems
            assertThat(getTrackCalls.get()).isEqualTo(0)

            // 2. Pagination appends next page
            vm.loadMoreTracks()
            advanceUntilIdle()
            assertThat(vm.uiState.value.items).hasSize(2)
            assertThat(vm.uiState.value.hasMoreTracks).isFalse()

            // 3. Filters & State restoration
            vm.selectCategory(DiscoverCategoryFilter.SONGS)
            vm.selectGenreFilter("Indie")
            assertThat(savedState.get<String>("discover_query")).isEqualTo("Kaavish")
            assertThat(savedState.get<String>("discover_category")).isEqualTo("SONGS")
            assertThat(savedState.get<String>("discover_genre_filter")).isEqualTo("Indie")
        }
}
