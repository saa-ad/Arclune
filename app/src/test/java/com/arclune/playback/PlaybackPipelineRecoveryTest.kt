package com.arclune.playback

import android.net.Uri
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.discovery.audius.AudiusMusicProvider
import com.arclune.data.discovery.ytm.YouTubeMusicClient
import com.arclune.data.discovery.ytm.YouTubeMusicProvider
import com.arclune.data.discovery.ytm.YouTubeMusicStreamResolver
import com.arclune.data.download.ProviderDownloadSource
import com.arclune.data.playback.ProviderPlaybackSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.PlaybackResolutionOutcome
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.RecordingIdentity
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.provider.TypedStreamResolutionCapable
import com.arclune.playback.resolution.PlaybackResolutionCache
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.arclune.ui.player.PlayerContent
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackPipelineRecoveryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScheduler: TestCoroutineScheduler
    private lateinit var testDispatcher: kotlinx.coroutines.test.TestDispatcher

    @Before
    fun setUp() {
        testScheduler = TestCoroutineScheduler()
        testDispatcher = UnconfinedTestDispatcher(testScheduler)
    }

    @After
    fun tearDown() {
        // Coroutine tests use UnconfinedTestDispatcher directly without mutating Dispatchers.Main.
    }

    private fun fakeProvider(
        id: String,
        searchTracks: suspend (String) -> Result<List<ProviderTrack>> = { Result.Success(emptyList()) },
        trackById: suspend (String) -> Result<ProviderTrack?> = { Result.Success(null) },
        typedResolution: suspend (ProviderTrack) -> StreamResolutionResult = { StreamResolutionResult.Unavailable },
        downloadCap: suspend (ProviderTrack) -> DownloadCapability = { DownloadCapability.NotDownloadable }
    ): MusicProvider = object : MusicProvider, TypedStreamResolutionCapable {
        override val providerId: String = id
        override val providerName: String = id
        override suspend fun search(query: String, limit: Int) = searchTracks(query)
        override suspend fun getTrack(providerTrackId: String) = trackById(providerTrackId)
        override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
            when (val r = typedResolution(track)) {
                is StreamResolutionResult.Success -> r.capability
                is StreamResolutionResult.PreviewOnly -> r.capability
                else -> PlaybackCapability.NotPlayable
            }
        override suspend fun resolvePlaybackCapability(track: ProviderTrack) = typedResolution(track)
        override suspend fun getDownloadCapability(track: ProviderTrack) = downloadCap(track)
        override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
        override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
    }

    @Test
    fun `1_fullTrackResolution_diversifiesAcrossProvidersWhenTopProviderUnavailable`() = runTest(testDispatcher) {
        // 5 YTM candidates all unavailable, 1 JioSaavn candidate playable -> must still reach JioSaavn!
        val ytmTracks = (1..5).map { idx ->
            ProviderTrack("ytm", "yt_$idx", "Midnight City", "M83", durationMs = 243_000L)
        }
        val jioTrack = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "jio_1",
            title = "Midnight City",
            artist = "M83",
            durationMs = 243_000L,
            streamUri = "https://cdn.jiosaavn.test/midnight.mp4"
        )
        val ytmProvider = fakeProvider(
            id = "ytm",
            searchTracks = { Result.Success(ytmTracks) },
            typedResolution = { StreamResolutionResult.Unavailable }
        )
        val jioProvider = fakeProvider(
            id = "jiosaavn",
            searchTracks = { Result.Success(listOf(jioTrack)) },
            typedResolution = { t -> StreamResolutionResult.Success(PlaybackCapability.FullPlayback(t.streamUri!!)) }
        )

        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(ytmProvider, jioProvider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        )

        val identity = RecordingIdentity(
            title = "Midnight City",
            mainArtist = "M83",
            albumTitle = "Hurry Up, We're Dreaming",
            durationMs = 243_000L,
            metadataProviderId = "itunes",
            metadataTrackId = "it_100"
        )

        val outcome = coordinator.resolveForPlayback(identity)
        assertThat(outcome).isInstanceOf(PlaybackResolutionOutcome.Resolved::class.java)
        val resolved = (outcome as PlaybackResolutionOutcome.Resolved).song
        assertThat(resolved.providerId).isEqualTo("jiosaavn")
        assertThat(resolved.metadataProviderId).isEqualTo("itunes")
        assertThat(resolved.uri.toString()).isEqualTo("https://cdn.jiosaavn.test/midnight.mp4")
    }

    @Test
    fun `2_genuinePreviewOnlyTrack_staysPreviewOnlyInProviderPlaybackSource`() = runTest(testDispatcher) {
        val source = ProviderPlaybackSource(emptyList())
        val itunesItem = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_999",
            title = "Preview Song",
            artist = "Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a",
            extra = mapOf("streamUrl" to "https://audio-ssl.itunes.apple.com/preview.m4a")
        )

        val cap = source.getCapability(itunesItem)
        assertThat(cap).isInstanceOf(PlaybackCapability.PreviewOnly::class.java)
        assertThat((cap as PlaybackCapability.PreviewOnly).previewUrl)
            .isEqualTo("https://audio-ssl.itunes.apple.com/preview.m4a")
    }

    @Test
    fun `3_networkFailureAndRetry_preservesRetryableStateAndRecovers`() = runTest(testDispatcher) {
        val attempt = AtomicInteger(0)
        val provider = fakeProvider(
            id = "audius",
            searchTracks = {
                if (attempt.incrementAndGet() == 1) {
                    Result.Error(IOException("Timeout"))
                } else {
                    Result.Success(
                        listOf(
                            ProviderTrack(
                                "audius", "au_1", "Resilient Track", "Artist",
                                durationMs = 200_000L, streamUri = "https://audius.test/stream.mp3"
                            )
                        )
                    )
                }
            },
            typedResolution = { t -> StreamResolutionResult.Success(PlaybackCapability.FullPlayback(t.streamUri!!)) }
        )

        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(provider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        )
        val identity = RecordingIdentity(
            title = "Resilient Track",
            mainArtist = "Artist",
            durationMs = 200_000L,
            metadataProviderId = "itunes",
            metadataTrackId = "it_2"
        )

        coordinator.startResolution(identity, this)
        advanceUntilIdle()
        assertThat(coordinator.resolutionState.value).isInstanceOf(PlaybackResolutionState.Retry::class.java)

        coordinator.retry(this)
        advanceUntilIdle()
        assertThat(coordinator.resolutionState.value).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
    }

    @Test
    fun `4_expiredUrlRecovery_ytmStreamResolverReResolvesAfterInvalidation`() = runTest(testDispatcher) {
        val server = MockWebServer()
        server.start()
        try {
            val playerJson1 = """
                {
                  "playabilityStatus": {"status": "OK"},
                  "streamingData": {
                    "expiresInSeconds": "3600",
                    "adaptiveFormats": [
                      {"mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000, "url": "https://googlevideo.test/stream1"}
                    ]
                  }
                }
            """.trimIndent()
            val playerJson2 = """
                {
                  "playabilityStatus": {"status": "OK"},
                  "streamingData": {
                    "expiresInSeconds": "3600",
                    "adaptiveFormats": [
                      {"mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000, "url": "https://googlevideo.test/stream2"}
                    ]
                  }
                }
            """.trimIndent()
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_1"}}"""))
            server.enqueue(MockResponse().setResponseCode(200).setBody(playerJson1))
            server.enqueue(MockResponse().setResponseCode(200).setBody(playerJson2))

            val client = YouTubeMusicClient(
                okHttpClient = OkHttpClient(),
                gson = com.google.gson.Gson(),
                ioDispatcher = testDispatcher
            ).apply {
                val base = server.url("/").toString().trimEnd('/')
                musicBaseUrl = base
                playerBaseUrl = base
                validateCandidateUrls = false
            }
            val resolver = YouTubeMusicStreamResolver(client)

            val first = resolver.resolveStream("vid123")
            assertThat(first?.url).isEqualTo("https://googlevideo.test/stream1")

            resolver.invalidate("vid123")
            val second = resolver.resolveStream("vid123")
            assertThat(second?.url).isEqualTo("https://googlevideo.test/stream2")
            assertThat(server.requestCount).isEqualTo(3)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `5_and_6_rapidTrackSwitchingAndStaleNotificationPrevention`() = runTest(testDispatcher) {
        val gateA = CompletableDeferred<List<ProviderTrack>>()
        val provider = fakeProvider(
            id = "audius",
            searchTracks = { q ->
                if (q.contains("Song A")) {
                    Result.Success(gateA.await())
                } else {
                    Result.Success(
                        listOf(ProviderTrack("audius", "au_b", "Song B", "Artist B", durationMs = 180_000L, streamUri = "https://audius.test/b.mp3"))
                    )
                }
            },
            typedResolution = { t -> StreamResolutionResult.Success(PlaybackCapability.FullPlayback(t.streamUri!!)) }
        )
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(provider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        )

        val idA = RecordingIdentity("Song A", "Artist A", durationMs = 180_000L, metadataProviderId = "itunes", metadataTrackId = "a")
        val idB = RecordingIdentity("Song B", "Artist B", durationMs = 180_000L, metadataProviderId = "itunes", metadataTrackId = "b")

        coordinator.startResolution(idA, this)
        // Rapidly switch to Song B before Song A completes
        coordinator.startResolution(idB, this)
        advanceUntilIdle()

        // Complete stale Song A request late
        gateA.complete(
            listOf(ProviderTrack("audius", "au_a", "Song A", "Artist A", durationMs = 180_000L, streamUri = "https://audius.test/a.mp3"))
        )
        advanceUntilIdle()

        val state = coordinator.resolutionState.value
        assertThat(state).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
        assertThat(state.target?.title).isEqualTo("Song B")

        // Direct queue prefetch resolveForPlayback does not clobber active interactive banner;
        // explicit dismiss() (fired on active song change) resets state cleanly to Waiting().
        val idC = RecordingIdentity("Song C", "Artist C", durationMs = 180_000L, metadataProviderId = "itunes", metadataTrackId = "c")
        coordinator.resolveForPlayback(idC)
        assertThat(coordinator.resolutionState.value).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
        coordinator.dismiss()
        assertThat(coordinator.resolutionState.value).isEqualTo(PlaybackResolutionState.Waiting())
    }

    @Test
    fun `7_songResolverPropagatesErrorsDistinguishingRetryableFromPreviewOnly`() = runTest(testDispatcher) {
        val failingProvider = fakeProvider(
            id = "jiosaavn",
            trackById = { Result.Error(IOException("Network down")) }
        )
        val previewProvider = fakeProvider(
            id = "itunes",
            trackById = { Result.Success(ProviderTrack("itunes", "it_1", "Song", "Artist", previewUrl = "https://audio.itunes.apple.com/p.m4a")) },
            typedResolution = { StreamResolutionResult.PreviewOnly(PlaybackCapability.PreviewOnly("https://audio.itunes.apple.com/p.m4a")) }
        )
        val resolver = SongResolver(listOf(failingProvider, previewProvider), testDispatcher)

        val retryableSong = Song(
            id = MediaId("full:jiosaavn:j1"),
            title = "Song",
            artist = "Artist",
            album = "",
            durationMs = 200_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "j1"
        )
        val netFailure = resolver.resolveDetailed(retryableSong)
        assertThat(netFailure).isEqualTo(SongResolutionResult.Failure(PlaybackFailureCategory.RESOLVER_ERROR, retryable = true))

        val previewDowngradeSong = retryableSong.copy(
            id = MediaId("full:itunes:it_1"),
            providerId = "itunes",
            providerTrackId = "it_1"
        )
        val previewFailure = resolver.resolveDetailed(previewDowngradeSong)
        assertThat(previewFailure).isEqualTo(SongResolutionResult.Failure(PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY, retryable = false))
    }

    @Test
    fun `8_and_9_fullPlayerReflectsLifecycleStatesAndRendersArtworkDuringResolving`() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        android.provider.Settings.Global.putFloat(
            activity.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )

        val resolvingSong = Song(
            id = MediaId("full:ytm:vid1"),
            title = "Starlight",
            artist = "Muse",
            album = "Black Holes",
            durationMs = 240_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            artworkUri = Uri.parse("https://art.test/starlight.jpg")
        )

        var lifecycle by mutableStateOf(PlaybackLifecycleState.RESOLVING)
        var isPlaying by mutableStateOf(false)
        var currentSong by mutableStateOf(resolvingSong)

        com.arclune.testing.RobolectricComposeHarness.withCompose(
            activity = activity,
            widthPx = 1080,
            heightPx = 2400,
            content = {
                ArcluneTheme {
                    PlayerContent(
                        song = currentSong,
                        isPlaying = isPlaying,
                        lifecycleState = lifecycle,
                        // Empty queue during RESOLVING: artwork must STILL render!
                        queue = emptyList()
                    )
                }
            }
        ) { pump ->
            fun nodes(): List<SemanticsNode> {
                val roots = mutableListOf<RootForTest>()
                fun findRoots(view: View) {
                    if (view is RootForTest) roots.add(view)
                    if (view is ViewGroup) {
                        for (i in 0 until view.childCount) findRoots(view.getChildAt(i))
                    }
                }
                findRoots(activity.window.decorView)
                val out = mutableListOf<SemanticsNode>()
                fun visit(n: SemanticsNode) {
                    out.add(n)
                    n.children.forEach(::visit)
                }
                roots.forEach { visit(it.semanticsOwner.unmergedRootSemanticsNode) }
                return out
            }

            fun descriptions() = nodes().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }

            // Artwork is rendered even when queue is empty/resolving, and Play button shows Loading.
            repeat(2) { pump() }
            assertThat(descriptions()).contains("Starlight artwork")
            assertThat(descriptions()).contains("Loading")

            // Transition to PLAYING -> Pause control
            Snapshot.withMutableSnapshot {
                lifecycle = PlaybackLifecycleState.PLAYING
                isPlaying = true
            }
            repeat(3) { pump() }
            assertThat(descriptions()).contains("Pause")

            // Transition to FAILED -> Retry control
            Snapshot.withMutableSnapshot {
                lifecycle = PlaybackLifecycleState.FAILED
                isPlaying = false
            }
            repeat(3) { pump() }
            assertThat(descriptions()).contains("Retry")

            // Update song -> artwork updates
            Snapshot.withMutableSnapshot {
                currentSong = resolvingSong.copy(
                    id = MediaId("full:jiosaavn:j2"),
                    title = "Supermassive",
                    artworkUri = Uri.parse("https://art.test/supermassive.jpg")
                )
            }
            repeat(3) { pump() }
            assertThat(descriptions()).contains("Supermassive artwork")
        }

        android.provider.Settings.Global.putFloat(
            activity.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        )
        controller.pause().stop().destroy()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `10_downloadCapability_distinguishesDownloadableFromStreamOnlyAndDelegatesYtm`() = runTest(testDispatcher) {
        val audiusProvider = AudiusMusicProvider(OkHttpClient(), com.google.gson.Gson(), testDispatcher)
        val ytmProvider = fakeProvider(
            id = "ytm",
            downloadCap = { track ->
                if (track.providerTrackId == "yt_vid_ok") {
                    DownloadCapability.Downloadable(
                        sourceUrl = "ytm:${track.providerTrackId}",
                        fileName = "${track.artist} - ${track.title}.m4a"
                    )
                } else {
                    DownloadCapability.NotDownloadable
                }
            }
        )
        val downloadSource = ProviderDownloadSource(listOf(audiusProvider, ytmProvider))

        val ytmUnavailableItem = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_vid_1",
            title = "YTM Track",
            artist = "Artist"
        )
        assertThat(downloadSource.getCapability(ytmUnavailableItem)).isEqualTo(DownloadCapability.NotDownloadable)

        val ytmAvailableItem = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_vid_ok",
            title = "YTM Ok",
            artist = "Artist"
        )
        assertThat(downloadSource.getCapability(ytmAvailableItem)).isEqualTo(
            DownloadCapability.Downloadable(
                sourceUrl = "ytm:yt_vid_ok",
                fileName = "Artist - YTM Ok.m4a"
            )
        )

        val mp3pmItem = DiscoveryItem(
            provider = "mp3pm",
            providerItemId = "mp3_1",
            title = "MP3PM Track",
            artist = "Artist",
            extra = mapOf("streamUri" to "https://mp3pm.test/stream.mp3")
        )
        assertThat(downloadSource.getCapability(mp3pmItem)).isEqualTo(DownloadCapability.NotDownloadable)

        val streamOnlyAudius = ProviderTrack(
            providerId = "audius",
            providerTrackId = "au_1",
            title = "Stream Only",
            artist = "Artist",
            extra = mapOf(
                "streamUri" to "https://audius.test/stream.mp3",
                "isDownloadable" to "false"
            )
        )
        assertThat(audiusProvider.getDownloadCapability(streamOnlyAudius))
            .isEqualTo(DownloadCapability.NotDownloadable)

        val downloadableAudius = ProviderTrack(
            providerId = "audius",
            providerTrackId = "au_2",
            title = "Downloadable",
            artist = "Artist",
            extra = mapOf(
                "streamUri" to "https://audius.test/stream.mp3",
                "isDownloadable" to "true"
            )
        )
        val cap = audiusProvider.getDownloadCapability(downloadableAudius)
        assertThat(cap).isInstanceOf(DownloadCapability.Downloadable::class.java)
        assertThat((cap as DownloadCapability.Downloadable).sourceUrl).isEqualTo("https://audius.test/stream.mp3")
    }

    @Test
    fun `11_offlinePlayback_completedDownloadPlaysLocallyWithoutNetwork`() = runTest(testDispatcher) {
        val localFile = tempFolder.newFile("offline_track.mp3").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val failingProvider = fakeProvider(
            id = "audius",
            trackById = { Result.Error(IOException("Offline")) }
        )
        val resolver = SongResolver(listOf(failingProvider), testDispatcher)
        val downloadedSong = Song(
            id = MediaId("dl_1"),
            title = "Offline Track",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.fromFile(localFile),
            providerId = "audius",
            providerTrackId = "au_dl_1"
        )

        val result = resolver.resolveDetailed(downloadedSong)
        assertThat(result).isInstanceOf(SongResolutionResult.Success::class.java)
        assertThat((result as SongResolutionResult.Success).song.uri).isEqualTo(Uri.fromFile(localFile))
    }

    @Test
    fun `12_queueCorrectness_playResolvedReplacesTargetItemAtExactIndex`() = runTest(testDispatcher) {
        val track = ProviderTrack("audius", "au_2", "Track 2", "Artist 2", durationMs = 210_000L, streamUri = "https://audius.test/2.mp3")
        val provider = fakeProvider(
            id = "audius",
            searchTracks = { Result.Success(listOf(track)) },
            typedResolution = { t -> StreamResolutionResult.Success(PlaybackCapability.FullPlayback(t.streamUri!!)) }
        )
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(provider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        )

        val s1 = Song(MediaId("s1"), "Track 1", "Artist 1", "", 180_000L, SongSource.DEVICE, Uri.parse("file:///1.mp3"))
        val s2Preview = Song(
            MediaId("prev_2"), "Track 2", "Artist 2", "", 210_000L,
            SongSource.PREVIEW, Uri.parse("https://audio.itunes.apple.com/2.m4a"),
            providerId = "itunes", providerTrackId = "it_2"
        )
        val s3 = Song(MediaId("s3"), "Track 3", "Artist 3", "", 190_000L, SongSource.DEVICE, Uri.parse("file:///3.mp3"))

        val identity = RecordingIdentity("Track 2", "Artist 2", durationMs = 210_000L, metadataProviderId = "itunes", metadataTrackId = "it_2")
        coordinator.startResolution(identity, this)
        advanceUntilIdle()

        val capturedQueue = mutableListOf<Song>()
        var capturedIndex = -1
        val playbackController: PlaybackController = object : PlaybackController {
            override val playbackState = kotlinx.coroutines.flow.MutableStateFlow(com.arclune.domain.model.PlaybackState())
            override val queueFlow = kotlinx.coroutines.flow.MutableStateFlow(emptyList<Song>())
            override suspend fun play(song: Song) {}
            override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
                capturedQueue.addAll(songs)
                capturedIndex = startIndex
            }
            override suspend fun playQueue(songs: List<Song>, startIndex: Int, playlistId: Long?) {}
            override fun setPlaylistAttribution(playlistId: Long?) {}
            override fun pause() {}
            override fun resume() {}
            override fun seekTo(positionMs: Long) {}
            override fun skipNext() {}
            override fun skipPrevious() {}
            override fun toggleShuffle() {}
            override fun cycleRepeatMode() {}
            override fun removeQueueItem(index: Int) {}
            override fun moveQueueItem(fromIndex: Int, toIndex: Int) {}
            override fun clearQueue() {}
            override fun playQueueIndex(index: Int) {}
            override fun scheduleArtworkPreload(queue: List<Song>, index: Int) {}
            override fun beginExternalResolution(song: Song) {}
            override fun failExternalResolution(song: Song, category: PlaybackFailureCategory, retryable: Boolean) {}
            override fun clearError() {}
        }

        coordinator.playResolved(playbackController, this, queueContext = listOf(s1, s2Preview, s3))
        advanceUntilIdle()

        assertThat(capturedIndex).isEqualTo(1)
        assertThat(capturedQueue).hasSize(3)
        assertThat(capturedQueue[0].id).isEqualTo(s1.id)
        assertThat(capturedQueue[1].uri.toString()).isEqualTo("https://audius.test/2.mp3")
        assertThat(capturedQueue[2].id).isEqualTo(s3.id)
    }

    @Test
    fun `13_ytmPlayAction_invokesStreamResolutionEvenWhenGetTrackReturnsNull_andSucceeds`() = runTest(testDispatcher) {
        val server = MockWebServer()
        server.start()
        try {
            // 1. visitor_id seed
            // 2. ANDROID_VR 1.43.32 returns valid direct audio URL
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_1"}}"""))
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "playabilityStatus": {"status": "OK"},
                      "streamingData": {
                        "expiresInSeconds": "3600",
                        "adaptiveFormats": [
                          {"mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000, "url": "https://googlevideo.test/direct_ytm.m4a"}
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            val client = YouTubeMusicClient(
                okHttpClient = OkHttpClient(),
                gson = com.google.gson.Gson(),
                ioDispatcher = testDispatcher
            ).apply {
                val base = server.url("/").toString().trimEnd('/')
                musicBaseUrl = base
                playerBaseUrl = base
                validateCandidateUrls = false
            }
            val streamResolver = YouTubeMusicStreamResolver(client)
            val ytmProvider = YouTubeMusicProvider(client, streamResolver)
            val playbackSource = ProviderPlaybackSource(listOf(ytmProvider))

            val ytmItem = DiscoveryItem(
                provider = "ytm",
                providerItemId = "yt_direct_1",
                title = "Direct Song",
                artist = "Artist",
                durationMs = 200_000L
            )
            val cap = playbackSource.getCapability(ytmItem)
            assertThat(cap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
            assertThat((cap as PlaybackCapability.FullPlayback).streamUrl).isEqualTo("ytm:yt_direct_1")
            assertThat(streamResolver.resolveStream("yt_direct_1")?.url)
                .isEqualTo("https://googlevideo.test/direct_ytm.m4a")
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `14_unrelatedRecordingRejected_andFreshResolvedSongPreservedBySongResolver`() = runTest(testDispatcher) {
        val unrelatedTrack = ProviderTrack(
            providerId = "audius",
            providerTrackId = "au_remix",
            title = "Midnight City (Nightcore Remix)",
            artist = "Different DJ",
            durationMs = 243_000L,
            streamUri = "https://audius.test/remix.mp3"
        )
        val audiusProvider = fakeProvider(
            id = "audius",
            searchTracks = { Result.Success(listOf(unrelatedTrack)) },
            typedResolution = { t -> StreamResolutionResult.Success(PlaybackCapability.FullPlayback(t.streamUri!!)) }
        )
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(audiusProvider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        )
        val identity = RecordingIdentity(
            title = "Midnight City",
            mainArtist = "M83",
            durationMs = 243_000L,
            metadataProviderId = "ytm",
            metadataTrackId = "yt_1"
        )
        val outcome = coordinator.resolveForPlayback(identity)
        assertThat(outcome).isInstanceOf(PlaybackResolutionOutcome.NotFound::class.java)

        // Freshly resolved HTTP song is preserved by SongResolver even if getTrack returns null
        val jioNullGetTrack = fakeProvider(
            id = "jiosaavn",
            trackById = { Result.Success(null) }
        )
        val songResolver = SongResolver(listOf(jioNullGetTrack), testDispatcher)
        val freshSong = Song(
            id = MediaId("full:jiosaavn:jio_99"),
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up",
            durationMs = 243_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://cdn.jiosaavn.test/midnight.mp4"),
            providerId = "jiosaavn",
            providerTrackId = "jio_99"
        )
        val resolved = songResolver.resolveDetailed(freshSong)
        assertThat(resolved).isEqualTo(SongResolutionResult.Success(freshSong))
    }

    @Test
    fun `15_ytmInnerTube_fallsBackThroughProfiles_validatesHead_andRotatesVisitorData`() = runTest(testDispatcher) {
        val server = MockWebServer()
        server.start()
        try {
            // 1. visitor_id seed
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_seed_1"}}"""))
            // 2. ANDROID_VR 1.43.32 -> LOGIN_REQUIRED
            server.enqueue(MockResponse().setResponseCode(200).setBody("""{"playabilityStatus":{"status":"LOGIN_REQUIRED"}}"""))
            // 3. VISIONOS -> HTTP 403
            server.enqueue(MockResponse().setResponseCode(403))
            // 4. IOS -> OK with direct audio/mp4 URL
            val streamUrl = server.url("/stream_ios.m4a").toString()
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "playabilityStatus": {"status": "OK"},
                      "streamingData": {
                        "expiresInSeconds": "3600",
                        "adaptiveFormats": [
                          {"mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000, "url": "$streamUrl"}
                        ]
                      }
                    }
                    """.trimIndent()
                )
            )
            // 5. HEAD validation -> 200 OK
            server.enqueue(MockResponse().setResponseCode(200))

            val client = YouTubeMusicClient(
                okHttpClient = OkHttpClient(),
                gson = com.google.gson.Gson(),
                ioDispatcher = testDispatcher
            ).apply {
                val base = server.url("/").toString().trimEnd('/')
                musicBaseUrl = base
                playerBaseUrl = base
                validateCandidateUrls = true
            }

            val outcome = client.resolveDirectAudioStreamOutcome("vid_ios_ok")
            assertThat(outcome).isInstanceOf(YouTubeMusicClient.YtmStreamOutcome.Resolved::class.java)
            val resolved = (outcome as YouTubeMusicClient.YtmStreamOutcome.Resolved).stream
            assertThat(resolved.clientName).isEqualTo("IOS")
            assertThat(resolved.url).isEqualTo(streamUrl)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun `16_jamendoAndInternetArchiveRemoved_remainingProvidersPreserved`() {
        val transparencyIds = com.arclune.ui.settings.ProviderTransparency.services.map { it.id }
        assertThat(transparencyIds).doesNotContain("jamendo")
        assertThat(transparencyIds).doesNotContain("internet_archive")
        assertThat(transparencyIds).containsAtLeast("ytm", "jiosaavn", "musopen", "ccmixter", "netease", "kugou")

        assertThat(com.arclune.ui.library.CatalogCollectionRoute.isKnownAlbumDetailSupported("jamendo")).isFalse()
        assertThat(com.arclune.ui.library.CatalogCollectionRoute.isKnownAlbumDetailSupported("internet_archive")).isFalse()
        assertThat(com.arclune.ui.library.CatalogCollectionRoute.isKnownAlbumDetailSupported("ytm")).isTrue()
        assertThat(com.arclune.ui.library.CatalogCollectionRoute.isKnownAlbumDetailSupported("audius")).isTrue()
    }
}
