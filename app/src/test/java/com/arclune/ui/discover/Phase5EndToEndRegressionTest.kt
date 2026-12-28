package com.arclune.ui.discover

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.arclune.core.common.Result
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.CatalogBatchResult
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
import com.arclune.playback.resolution.PlaybackResolutionCache
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase5EndToEndRegressionTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class RecordingPlaybackController : PlaybackController {
        private val state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = state
        val playedSongs = mutableListOf<Song>()
        var pauseCalls = 0

        override fun beginExternalResolution(song: Song) {
            state.value = state.value.copy(currentSong = song, lifecycleState = PlaybackLifecycleState.RESOLVING)
        }

        override fun failExternalResolution(song: Song, category: PlaybackFailureCategory, retryable: Boolean) {
            state.value = state.value.copy(lifecycleState = PlaybackLifecycleState.FAILED)
        }

        override suspend fun play(song: Song) {
            playedSongs.add(song)
            state.value = state.value.copy(
                currentSong = song,
                isPlaying = true,
                lifecycleState = PlaybackLifecycleState.PLAYING
            )
        }

        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
            songs.getOrNull(startIndex)?.let { play(it) }
        }

        override fun pause() {
            pauseCalls++
            state.value = state.value.copy(isPlaying = false, lifecycleState = PlaybackLifecycleState.READY)
        }

        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun cycleRepeatMode() {}
    }

    @Test
    fun endToEnd_previewToBackgroundResolutionRetryAndFullPlay_plusExitCleanup() = runTest(testDispatcher) {
        var failSearch = true
        val ytmProvider = object : MusicProvider {
            override val providerId = "ytm"
            override val providerName = "YouTube Music"
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
                return if (failSearch) {
                    Result.Error(IOException("Temporary network blip"))
                } else {
                    Result.Success(
                        listOf(
                            ProviderTrack(
                                providerId = "ytm",
                                providerTrackId = "yt_full_1",
                                title = "Faasle",
                                artist = "Kaavish",
                                durationMs = 240_000L,
                                streamUri = "https://stream.example.com/faasle.m4a"
                            )
                        )
                    )
                }
            }
            override suspend fun getTrack(providerTrackId: String) = Result.Success(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) =
                PlaybackCapability.FullPlayback("https://stream.example.com/faasle.m4a")
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
        }

        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(ytmProvider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        )

        val itunesItem = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_1",
            title = "Faasle",
            artist = "Kaavish",
            durationMs = 30_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )

        val discoveryRepo = object : DiscoveryRepository {
            override suspend fun search(query: String) = Result.Success(listOf(itunesItem))
        }
        val catalogRepo: CatalogRepository = mock()
        whenever(catalogRepo.supportsAlbumDetail("ytm")).thenReturn(true)
        whenever(catalogRepo.supportsArtistDetail("ytm")).thenReturn(true)
        whenever(catalogRepo.searchAlbumsPage("Faasle", 12, emptyMap())).thenReturn(
            CatalogBatchResult(items = listOf(CatalogAlbum("ytm", "alb_1", "Gunkali", "Kaavish")))
        )
        whenever(catalogRepo.searchArtistsPage("Faasle", 12, emptyMap())).thenReturn(
            CatalogBatchResult(items = listOf(CatalogArtist("ytm", "art_1", "Kaavish")))
        )

        val downloadRepo: DownloadRepository = mock()
        whenever(downloadRepo.getDownloadCapability(any())).thenReturn(DownloadCapability.NotDownloadable)
        val capabilityRepo = object : PlaybackCapabilityRepository {
            override suspend fun getPlaybackCapability(item: DiscoveryItem) =
                PlaybackCapability.PreviewOnly("https://audio-ssl.itunes.apple.com/preview.m4a")
        }
        val musicRepo: MusicRepository = mock()
        whenever(musicRepo.searchSongs(any())).thenReturn(flowOf(emptyList()))
        whenever(musicRepo.getAlbums()).thenReturn(flowOf(emptyList()))
        whenever(musicRepo.getArtists()).thenReturn(flowOf(emptyList()))
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))
        val savedSource: SavedProviderTrackDataSource = mock()
        whenever(savedSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))

        val controller = RecordingPlaybackController()
        val normalizer = SearchQueryNormalizer()
        val ranker = SearchRanker(normalizer, SearchResultNormalizer(normalizer), SearchDeduplicator(), SearchRelevanceScorer())

        val vm = DiscoverViewModel(
            searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepo, ranker, testDispatcher),
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(downloadRepo),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capabilityRepo),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo),
            playbackController = controller,
            savedTrackDataSource = savedSource,
            providers = listOf(ytmProvider),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepo),
            getPlaylistsUseCase = GetPlaylistsUseCase(musicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(musicRepo),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedSource, musicRepo),
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedSource, musicRepo),
            musicRepository = musicRepo,
            playSongUseCase = PlaySongUseCase(controller),
            resolutionCoordinator = coordinator,
            catalogRepository = catalogRepo,
            discoveryRepository = discoveryRepo,
            savedStateHandle = SavedStateHandle(),
            marker = Unit
        )

        // 1. Search -> finds iTunes track + YTM Album/Artist routes
        vm.search("Faasle")
        advanceUntilIdle()
        assertThat(vm.uiState.value.remoteAlbums.first().routeId).isNotNull()
        assertThat(vm.uiState.value.remoteArtists.first().routeId).isNotNull()

        // 2. Preview starts & background resolution hits Retry on IOException
        vm.togglePreview(itunesItem)
        advanceUntilIdle()
        assertThat(controller.playedSongs.last().source).isEqualTo(SongSource.PREVIEW)
        assertThat(vm.playbackResolutionState.value).isInstanceOf(PlaybackResolutionState.Retry::class.java)

        // 3. Retry succeeds -> FullVersionFound -> playResolvedFullSong plays full track
        failSearch = false
        vm.retryFullSongResolution()
        advanceUntilIdle()
        assertThat(vm.playbackResolutionState.value).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)

        vm.playResolvedFullSong()
        advanceUntilIdle()
        assertThat(controller.playedSongs.last().uri.toString()).isEqualTo("https://stream.example.com/faasle.m4a")

        // 4. Preview cleanup on exit does NOT pause active full-track playback when previewingId is null
        val pausesBefore = controller.pauseCalls
        vm.stopPreview()
        assertThat(controller.pauseCalls).isEqualTo(pausesBefore)

        // 5. When a preview IS active, stopPreview pauses it cleanly
        vm.togglePreview(itunesItem)
        advanceUntilIdle()
        assertThat(vm.uiState.value.previewingId).isNotNull()
        vm.stopPreview()
        assertThat(vm.uiState.value.previewingId).isNull()
        assertThat(controller.pauseCalls).isEqualTo(pausesBefore + 1)
    }

    @Test
    fun rapidTrackSelection_cancelsStaleRequestAndPlaysLatestOnly() = runTest(testDispatcher) {
        val gateA = CompletableDeferred<PlaybackCapability>()
        val itemA = DiscoveryItem("jiosaavn", "js_a", "Song A", "Artist A")
        val itemB = DiscoveryItem("jiosaavn", "js_b", "Song B", "Artist B")

        val capabilityRepo = object : PlaybackCapabilityRepository {
            override suspend fun getPlaybackCapability(item: DiscoveryItem): PlaybackCapability {
                return if (item.providerItemId == "js_a") {
                    gateA.await()
                } else {
                    PlaybackCapability.FullPlayback("https://cdn.example.com/b.mp3")
                }
            }
        }
        val musicRepo: MusicRepository = mock()
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))
        val savedSource: SavedProviderTrackDataSource = mock()
        val controller = RecordingPlaybackController()
        val normalizer = SearchQueryNormalizer()
        val ranker = SearchRanker(normalizer, SearchResultNormalizer(normalizer), SearchDeduplicator(), SearchRelevanceScorer())

        val vm = DiscoverViewModel(
            searchDiscoveryUseCase = SearchDiscoveryUseCase(mock(), ranker, testDispatcher),
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(mock<DownloadRepository>()),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capabilityRepo),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(mock<DownloadRepository>()),
            playbackController = controller,
            savedTrackDataSource = savedSource,
            providers = emptyList(),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepo),
            getPlaylistsUseCase = GetPlaylistsUseCase(musicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(musicRepo),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedSource, musicRepo),
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedSource, musicRepo),
            musicRepository = musicRepo,
            playSongUseCase = PlaySongUseCase(controller),
            resolutionCoordinator = null,
            catalogRepository = null,
            discoveryRepository = null,
            savedStateHandle = SavedStateHandle(),
            marker = Unit
        )

        vm.playFull(itemA)
        vm.playFull(itemB)
        gateA.complete(PlaybackCapability.FullPlayback("https://cdn.example.com/a.mp3"))
        advanceUntilIdle()

        assertThat(controller.playedSongs.map { it.title }).containsExactly("Song B")
    }
}
