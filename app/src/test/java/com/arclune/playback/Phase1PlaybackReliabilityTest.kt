package com.arclune.playback

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.discovery.kugou.KuGouMusicProvider
import com.arclune.data.discovery.netease.NetEaseMusicProvider
import com.arclune.data.discovery.ytm.YouTubeMusicClient
import com.arclune.data.discovery.ytm.YouTubeMusicProvider
import com.arclune.data.discovery.ytm.YouTubeMusicStreamResolver
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.ui.discover.DiscoverViewModel
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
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
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase1PlaybackReliabilityTest {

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
    fun ytmProvider_returnsRetryableErrorOnHttp503_andUnavailableOnCipheredOnly() = runTest(testDispatcher) {
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val client = YouTubeMusicClient(
                okHttpClient = OkHttpClient(),
                gson = Gson(),
                ioDispatcher = testDispatcher
            ).apply {
                musicBaseUrl = baseUrl
                playerBaseUrl = baseUrl
                validateCandidateUrls = false
            }
            val provider = YouTubeMusicProvider(client, YouTubeMusicStreamResolver(client))
            val track = ProviderTrack(providerId = "ytm", providerTrackId = "vid1", title = "Song", artist = "Artist")

            val cipheredJson = """{"playabilityStatus":{"status":"OK"},"streamingData":{"adaptiveFormats":[{"mimeType":"audio/mp4","signatureCipher":"s=abc"}]}}"""
            var returnCiphered = false
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                    val path = request.path.orEmpty()
                    return when {
                        path.contains("visitor_id") -> MockResponse().setResponseCode(200)
                            .setBody("""{"responseContext":{"visitorData":"vis_1"}}""")
                        returnCiphered -> MockResponse().setResponseCode(200).setBody(cipheredJson)
                        else -> MockResponse().setResponseCode(503)
                    }
                }
            }
            val retryOutcome = provider.resolvePlaybackCapability(track)
            assertThat(retryOutcome).isInstanceOf(StreamResolutionResult.RetryableError::class.java)

            // Valid JSON with ciphered-only format (no direct url) -> Unavailable
            returnCiphered = true
            val unavailOutcome = provider.resolvePlaybackCapability(track)
            assertThat(unavailOutcome).isEqualTo(StreamResolutionResult.Unavailable)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun kugouProvider_returnsErrorOnHttp500_insteadOfEmptySuccess() = runTest(testDispatcher) {
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val provider = KuGouMusicProvider(OkHttpClient(), Gson(), testDispatcher).apply {
                searchBaseUrl = "$baseUrl/search"
                searchFallbackUrl = ""
                songInfoBaseUrl = "$baseUrl/song"
                songInfoFallbackUrl = ""
            }
            server.enqueue(MockResponse().setResponseCode(500))
            val pageResult = provider.searchTracksPage("test", 10, null)
            assertThat(pageResult).isInstanceOf(CatalogResult.Error::class.java)

            server.enqueue(MockResponse().setResponseCode(502))
            val streamOutcome = provider.resolvePlaybackCapability(
                ProviderTrack(providerId = "kugou", providerTrackId = "hash1", title = "T", artist = "A")
            )
            assertThat(streamOutcome).isInstanceOf(StreamResolutionResult.RetryableError::class.java)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun netEaseProvider_returnsRetryableErrorOnHttp429() = runTest(testDispatcher) {
        val server = MockWebServer()
        server.start()
        try {
            val baseUrl = server.url("/").toString().trimEnd('/')
            val provider = NetEaseMusicProvider(OkHttpClient(), Gson(), testDispatcher).apply {
                eapiBaseUrl = "$baseUrl/eapi"
            }
            server.enqueue(MockResponse().setResponseCode(429))
            val outcome = provider.resolvePlaybackCapability(
                ProviderTrack(providerId = "netease", providerTrackId = "ne1", title = "T", artist = "A")
            )
            assertThat(outcome).isInstanceOf(StreamResolutionResult.RetryableError::class.java)
            assertThat((outcome as StreamResolutionResult.RetryableError).httpCode).isEqualTo(429)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun songResolver_mapsRetryableStreamErrorToRetryableResolverError() = runTest(testDispatcher) {
        val provider = object : MusicProvider, com.arclune.domain.provider.TypedStreamResolutionCapable {
            override val providerId = "ytm"
            override val providerName = "YTM"
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> = Result.Success(emptyList())
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> =
                Result.Success(ProviderTrack("ytm", providerTrackId, "Title", "Artist"))
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun resolvePlaybackCapability(track: ProviderTrack) =
                StreamResolutionResult.RetryableError("timeout", 504)
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> = Result.Success(null)
        }

        val resolver = SongResolver(listOf(provider), testDispatcher)
        val song = Song(
            id = MediaId("full:ytm:vid1"),
            title = "Title",
            artist = "Artist",
            album = "",
            durationMs = 180_000L,
            uri = Uri.EMPTY,
            source = SongSource.ARCLUNE_DOWNLOAD,
            providerId = "ytm",
            providerTrackId = "vid1"
        )
        val result = resolver.resolveDetailed(song)
        assertThat(result).isInstanceOf(SongResolutionResult.Failure::class.java)
        val failure = result as SongResolutionResult.Failure
        assertThat(failure.category).isEqualTo(PlaybackFailureCategory.RESOLVER_ERROR)
        assertThat(failure.retryable).isTrue()
    }

    @Test
    fun discoverViewModel_ytmPlayButtonRemainsStable_andPlayFullAcknowledgesImmediatelyWithoutPreviewDowngrade() =
        runTest(testDispatcher) {
            val ytmItem = DiscoveryItem(
                provider = "ytm",
                providerItemId = "yt_abc",
                title = "Faasle",
                artist = "Kaavish",
                durationMs = 240_000L,
                previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a",
                extra = mapOf("capabilities" to "STREAM")
            )

            val discoveryRepo: DiscoveryRepository = mock()
            whenever(discoveryRepo.search("Faasle")).thenReturn(Result.Success(listOf(ytmItem)))
            val downloadRepo: DownloadRepository = mock()
            whenever(downloadRepo.getDownloadCapability(any())).thenReturn(DownloadCapability.NotDownloadable)
            val capabilityRepo = object : PlaybackCapabilityRepository {
                override suspend fun getPlaybackCapability(item: DiscoveryItem) = PlaybackCapability.NotPlayable
            }
            val savedSource: SavedProviderTrackDataSource = mock()
            whenever(savedSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))

            val recordingController = object : PlaybackController {
                private val state = MutableStateFlow(PlaybackState())
                override val playbackState: StateFlow<PlaybackState> = state
                var beganExternalResolution = false
                var failedExternalResolution = false
                var playedPreviewFallback = false

                override fun beginExternalResolution(song: Song) {
                    beganExternalResolution = true
                    state.value = state.value.copy(currentSong = song, lifecycleState = PlaybackLifecycleState.RESOLVING)
                }

                override fun failExternalResolution(song: Song, category: PlaybackFailureCategory, retryable: Boolean) {
                    failedExternalResolution = true
                    state.value = state.value.copy(lifecycleState = PlaybackLifecycleState.FAILED)
                }

                override suspend fun play(song: Song) {
                    if (song.source == SongSource.PREVIEW) playedPreviewFallback = true
                }
                override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
                    if (songs.getOrNull(startIndex)?.source == SongSource.PREVIEW) playedPreviewFallback = true
                }
                override fun pause() {}
                override fun resume() {}
                override fun seekTo(positionMs: Long) {}
                override fun skipNext() {}
                override fun skipPrevious() {}
                override fun toggleShuffle() {}
                override fun cycleRepeatMode() {}
            }

            val normalizer = SearchQueryNormalizer()
            val ranker = SearchRanker(
                normalizer,
                SearchResultNormalizer(normalizer),
                SearchDeduplicator(),
                SearchRelevanceScorer()
            )
            val vm = DiscoverViewModel(
                searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepo, ranker, testDispatcher),
                getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(downloadRepo),
                getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capabilityRepo),
                enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo),
                playbackController = recordingController,
                savedTrackDataSource = savedSource,
                providers = emptyList()
            )

            vm.onQueryChange("Faasle")
            vm.search("Faasle")
            advanceUntilIdle()

            // YTM item should NOT be in fullPlaybackIds solely from STREAM, and stays in resolvablePlaybackIds even after NotPlayable enrichment
            val ui = vm.uiState.value
            val key = "ytm:yt_abc"
            assertThat(ui.fullPlaybackIds).doesNotContain(key)
            assertThat(ui.resolvablePlaybackIds).contains(key)

            // Tapping Play immediately acknowledges via beginExternalResolution and never silently downgrades to preview
            vm.playFull(ytmItem)
            assertThat(recordingController.beganExternalResolution).isTrue()
            assertThat(recordingController.playbackState.value.isLoading).isTrue()

            advanceUntilIdle()
            assertThat(recordingController.failedExternalResolution).isTrue()
            assertThat(recordingController.playbackState.value.isLoading).isFalse()
            assertThat(recordingController.playedPreviewFallback).isFalse()
            assertThat(vm.uiState.value.playbackErrorMessage).isNotNull()
        }
}
