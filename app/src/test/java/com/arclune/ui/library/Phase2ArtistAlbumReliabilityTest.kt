package com.arclune.ui.library

import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.platform.PermissionManager
import com.arclune.data.repository.CatalogRepositoryImpl
import com.arclune.domain.catalog.AlbumDetailCapable
import com.arclune.domain.catalog.AlbumSearchCapable
import com.arclune.domain.catalog.ArtistAlbumsCapable
import com.arclune.domain.catalog.ArtistDetailCapable
import com.arclune.domain.catalog.ArtistSearchCapable
import com.arclune.domain.catalog.ArtistTracksCapable
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.navigation.Screen
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase2ArtistAlbumReliabilityTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createCatalogRepository(
        albumSearchProviders: Set<AlbumSearchCapable> = emptySet(),
        albumDetailProviders: Set<AlbumDetailCapable> = emptySet(),
        artistSearchProviders: Set<ArtistSearchCapable> = emptySet(),
        artistDetailProviders: Set<ArtistDetailCapable> = emptySet(),
        artistAlbumsProviders: Set<ArtistAlbumsCapable> = emptySet(),
        artistTracksProviders: Set<ArtistTracksCapable> = emptySet()
    ): CatalogRepositoryImpl {
        val musicRepo: MusicRepository = mock()
        whenever(musicRepo.getSongs()).thenReturn(flowOf(emptyList()))
        val discoveryRepo: DiscoveryRepository = mock()
        val normalizer = SearchQueryNormalizer()
        val ranker = SearchRanker(
            normalizer,
            SearchResultNormalizer(normalizer),
            SearchDeduplicator(),
            SearchRelevanceScorer()
        )
        return CatalogRepositoryImpl(
            discoveryRepository = discoveryRepo,
            musicRepository = musicRepo,
            albumSearchProviders = albumSearchProviders,
            albumDetailProviders = albumDetailProviders,
            artistSearchProviders = artistSearchProviders,
            artistDetailProviders = artistDetailProviders,
            artistAlbumsProviders = artistAlbumsProviders,
            artistTracksProviders = artistTracksProviders,
            relatedTracksProviders = emptySet<com.arclune.domain.catalog.RelatedTracksCapable>(),
            ioDispatcher = testDispatcher,
            defaultDispatcher = testDispatcher,
            searchRanker = ranker
        )
    }

    @Test
    fun catalogRepository_deduplicatesCrossProviderAlbumsAndArtists_preservesEditionsAndPartialSuccess() =
        runTest(testDispatcher) {
            val itunesSearch = object : AlbumSearchCapable, ArtistSearchCapable {
                override val providerId = "itunes"
                override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                    CatalogResult.Success(
                        listOf(
                            CatalogAlbum("itunes", "it_1", "Gunkali", "Kaavish", year = 2011, trackCount = 9),
                            CatalogAlbum("itunes", "it_2", "Gunkali (Deluxe)", "Kaavish", year = 2011, trackCount = 12)
                        )
                    )
                override suspend fun searchArtists(query: String, limit: Int, offset: Int) =
                    CatalogResult.Success(
                        listOf(CatalogArtist("itunes", "it_a1", "Kaavish", artworkUrl = "https://itunes.img/k.jpg"))
                    )
            }
            val ytmSearch = object : AlbumSearchCapable, ArtistSearchCapable {
                override val providerId = "ytm"
                override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                    CatalogResult.Success(
                        listOf(CatalogAlbum("ytm", "yt_1", "Gunkali", "Kaavish", year = 2011))
                    )
                override suspend fun searchArtists(query: String, limit: Int, offset: Int) =
                    CatalogResult.Error("ytm", "Transient timeout")
            }

            val repo = createCatalogRepository(
                albumSearchProviders = setOf(itunesSearch, ytmSearch),
                artistSearchProviders = setOf(itunesSearch, ytmSearch)
            )

            val albumBatch = repo.searchAlbums("Gunkali")
            assertThat(albumBatch.items).hasSize(2)
            assertThat(albumBatch.items.map { it.title }).containsExactly("Gunkali", "Gunkali (Deluxe)")

            val artistBatch = repo.searchArtists("Kaavish")
            assertThat(artistBatch.items).hasSize(1)
            assertThat(artistBatch.items.first().name).isEqualTo("Kaavish")
            assertThat(artistBatch.failedProviders).containsKey("ytm")
            assertThat(artistBatch.succeededProviders).contains("itunes")
        }

    @Test
    fun artistDetailViewModel_progressiveLoadingPreservesPartialSuccess_andDoesNotDependOnHistory() =
        runTest(testDispatcher) {
            val ytmArtistProvider = object : ArtistDetailCapable, ArtistAlbumsCapable, ArtistTracksCapable {
                override val providerId = "ytm"
                override suspend fun getArtist(providerArtistId: String) =
                    CatalogResult.Success(
                        CatalogArtist(
                            providerId = "ytm",
                            providerArtistId = providerArtistId,
                            name = "Bayaan",
                            artworkUrl = "https://ytm.img/bayaan.jpg"
                        )
                    )
                override suspend fun getArtistAlbums(providerArtistId: String, limit: Int, offset: Int) =
                    CatalogResult.Error("ytm", "Albums failed")
                override suspend fun getArtistAlbumsPage(providerArtistId: String, limit: Int, cursor: CatalogCursor?) =
                    CatalogResult.Error("ytm", "Albums failed")
                override suspend fun getArtistTracks(providerArtistId: String, limit: Int, offset: Int) =
                    CatalogResult.Success(emptyList<CatalogTrack>())
                override suspend fun getArtistTracksPage(providerArtistId: String, limit: Int, cursor: CatalogCursor?) =
                    CatalogResult.Success(
                        CatalogPage(
                            items = listOf(
                                CatalogTrack(
                                    providerId = "ytm",
                                    providerTrackId = "t1",
                                    title = "Nahi Milta",
                                    artist = "Bayaan",
                                    durationMs = 245_000L,
                                    availability = TrackAvailability.Streamable(true)
                                )
                            ),
                            nextCursor = null,
                            hasMore = false
                        )
                    )
            }

            val repo = createCatalogRepository(
                artistDetailProviders = setOf(ytmArtistProvider),
                artistAlbumsProviders = setOf(ytmArtistProvider),
                artistTracksProviders = setOf(ytmArtistProvider)
            )

            val musicRepo: MusicRepository = mock()
            whenever(musicRepo.getSongs()).thenReturn(flowOf(emptyList()))
            val pbController: PlaybackController = mock()
            val permissionManager = PermissionManager(ApplicationProvider.getApplicationContext())

            val routeId = CatalogCollectionRoute.artistRouteIdOrNull("ytm", "UC_bayaan")!!
            val vm = ArtistDetailViewModel(
                savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to routeId)),
                getSongsUseCase = GetSongsUseCase(musicRepo),
                permissionManager = permissionManager,
                playSongUseCase = PlaySongUseCase(pbController),
                defaultDispatcher = testDispatcher,
                actionDependencies = CollectionDetailSongActionDependencies.Empty,
                catalogRepository = repo
            )

            advanceUntilIdle()

            val loaded = vm.uiState.value.contentState as ArtistDetailContentState.Loaded
            assertThat(loaded.artist.name).isEqualTo("Bayaan")
            assertThat(loaded.providerLabel).isEqualTo("YouTube Music")
            assertThat(loaded.tracksSectionState).isEqualTo(ArtistSectionState.Loaded)
            assertThat(loaded.tracks).hasSize(1)
            assertThat(loaded.albumsSectionState).isInstanceOf(ArtistSectionState.Failed::class.java)
        }

    @Test
    fun albumDetailViewModel_ytmTokenPaginationWorks_andItunesDoesNotFabricateOffsetPagination() =
        runTest(testDispatcher) {
            val ytmAlbumProvider = object : AlbumDetailCapable {
                override val providerId = "ytm"
                override suspend fun getAlbum(providerAlbumId: String) =
                    CatalogResult.Success(
                        CatalogAlbum(
                            providerId = "ytm",
                            providerAlbumId = providerAlbumId,
                            title = "Suno",
                            artist = "Bayaan",
                            trackCount = 2,
                            tracks = listOf(
                                CatalogTrack("ytm", "t1", "Track 1", "Bayaan", trackNumber = 1, availability = TrackAvailability.Streamable(true))
                            ),
                            tracksNextCursor = CatalogCursor.Token("next_tok")
                        )
                    )
                override suspend fun getAlbumTracksPage(providerAlbumId: String, limit: Int, cursor: CatalogCursor?) =
                    CatalogResult.Success(
                        CatalogPage(
                            items = listOf(
                                CatalogTrack("ytm", "t2", "Track 2", "Bayaan", trackNumber = 2, availability = TrackAvailability.Streamable(true))
                            ),
                            nextCursor = null,
                            hasMore = false
                        )
                    )
            }
            val itunesAlbumProvider = object : AlbumDetailCapable {
                override val providerId = "itunes"
                override suspend fun getAlbum(providerAlbumId: String) =
                    CatalogResult.Success(
                        CatalogAlbum(
                            providerId = "itunes",
                            providerAlbumId = providerAlbumId,
                            title = "Suno",
                            artist = "Bayaan",
                            trackCount = 10,
                            tracks = listOf(
                                CatalogTrack("itunes", "it1", "Track 1", "Bayaan", trackNumber = 1, availability = TrackAvailability.PreviewAvailable("https://p.m4a"))
                            )
                        )
                    )
            }

            val repo = createCatalogRepository(albumDetailProviders = setOf(ytmAlbumProvider, itunesAlbumProvider))
            val musicRepo: MusicRepository = mock()
            whenever(musicRepo.getSongs()).thenReturn(flowOf(emptyList()))
            val pbController: PlaybackController = mock()
            val permissionManager = PermissionManager(ApplicationProvider.getApplicationContext())

            fun buildVm(routeId: String) = AlbumDetailViewModel(
                savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to routeId)),
                getSongsUseCase = GetSongsUseCase(musicRepo),
                permissionManager = permissionManager,
                playSongUseCase = PlaySongUseCase(pbController),
                defaultDispatcher = testDispatcher,
                actionDependencies = CollectionDetailSongActionDependencies.Empty,
                catalogRepository = repo
            )

            val ytmVm = buildVm(CatalogCollectionRoute.albumRouteIdOrNull("ytm", "MPREb_suno")!!)
            advanceUntilIdle()
            val ytmLoaded = ytmVm.uiState.value.contentState as AlbumDetailContentState.Loaded
            assertThat(ytmLoaded.hasMoreTracks).isTrue()
            assertThat(ytmLoaded.nextTracksCursor).isEqualTo(CatalogCursor.Token("next_tok"))

            ytmVm.loadMoreTracks()
            advanceUntilIdle()
            val ytmAfterPage = ytmVm.uiState.value.contentState as AlbumDetailContentState.Loaded
            assertThat(ytmAfterPage.tracks).hasSize(2)
            assertThat(ytmAfterPage.hasMoreTracks).isFalse()

            val itunesVm = buildVm(CatalogCollectionRoute.albumRouteIdOrNull("itunes", "12345")!!)
            advanceUntilIdle()
            val itunesLoaded = itunesVm.uiState.value.contentState as AlbumDetailContentState.Loaded
            assertThat(itunesLoaded.hasMoreTracks).isFalse()
            assertThat(itunesLoaded.providerLabel).isEqualTo("Apple Music")
        }
}
