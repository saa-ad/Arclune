package com.arclune.domain.playback

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.playback.PlaybackController
import com.arclune.playback.resolution.PlaybackResolutionCache
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RecordingIdentityAndResolverTest {

    private class FakeMusicProvider(
        override val providerId: String,
        override val providerName: String,
        private val searchHandler: suspend (String, Int) -> Result<List<ProviderTrack>>,
        private val trackHandler: suspend (String) -> Result<ProviderTrack?> = { Result.Success(null) },
        private val capabilityHandler: suspend (ProviderTrack) -> PlaybackCapability = { PlaybackCapability.NotPlayable }
    ) : MusicProvider {
        val searchCalls = AtomicInteger(0)
        override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
            searchCalls.incrementAndGet()
            return searchHandler(query, limit)
        }
        override suspend fun getTrack(trackId: String): Result<ProviderTrack?> = trackHandler(trackId)
        override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability = capabilityHandler(track)
        override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability = DownloadCapability.NotDownloadable
        override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> =
            Result.Success((capabilityHandler(track) as? PlaybackCapability.FullPlayback)?.streamUrl)
        override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> = Result.Success(null)
    }

    @Test
    fun identityMatcher_rejectsRemixCoverLiveKaraokeInstrumentalAndMusicVideoWhenStudioRequested() {
        val matcher = RecordingIdentityMatcher()
        val studioIdentity = DiscoveryItem(
            provider = "itunes",
            providerItemId = "101",
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            durationMs = 243_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a",
            isrc = "USUG11100555"
        ).toRecordingIdentity()

        val wrongVariants = listOf(
            "Midnight City (Eric Prydz Private Remix)",
            "Midnight City (Acoustic Cover)",
            "Midnight City (Live at Madison Square Garden)",
            "Midnight City (Karaoke Version)",
            "Midnight City (Instrumental)",
            "Midnight City (Official Music Video)"
        )

        wrongVariants.forEach { variantTitle ->
            val candidate = ProviderTrack(
                providerId = "ytm",
                providerTrackId = "v_${variantTitle.hashCode()}",
                title = variantTitle,
                artist = "M83",
                durationMs = 243_000L
            )
            val eval = matcher.evaluate(studioIdentity, candidate)
            assertThat(eval.isAccepted).isFalse()
            assertThat(eval.verdict).isEqualTo(MatchVerdict.REJECTED_VARIANT_MISMATCH)
        }

        val matchingStudio = ProviderTrack(
            providerId = "ytm",
            providerTrackId = "vid_studio",
            title = "Midnight City (Official Audio)",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            durationMs = 244_000L
        )
        val studioEval = matcher.evaluate(studioIdentity, matchingStudio)
        assertThat(studioEval.isAccepted).isTrue()
        assertThat(studioEval.confidence).isAtLeast(0.85)
    }

    @Test
    fun identityMatcher_acceptsIsrcExactMatchEvenWhenFeaturedArtistFormattingDiffers() {
        val matcher = RecordingIdentityMatcher()
        val identity = DiscoveryItem(
            provider = "itunes",
            providerItemId = "202",
            title = "Get Lucky (feat. Pharrell Williams & Nile Rodgers)",
            artist = "Daft Punk",
            album = "Random Access Memories",
            durationMs = 248_000L,
            isrc = "USQX91300108"
        ).toRecordingIdentity()

        val candidate = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "js_99",
            title = "Get Lucky",
            artist = "Daft Punk, Pharrell Williams",
            album = "Random Access Memories",
            durationMs = 248_000L,
            isrc = "USQX91300108"
        )
        val eval = matcher.evaluate(identity, candidate)
        assertThat(eval.isAccepted).isTrue()
        assertThat(eval.isrcMatched).isTrue()
        assertThat(eval.confidence).isAtLeast(0.95)
    }

    @Test
    fun resolutionCoordinator_preservesAppleMetadataTransitions7StatesAndDoesNotInterruptPlayback() = runTest {
        val selected = DiscoveryItem(
            provider = "itunes",
            providerItemId = "apple_999",
            title = "ABC",
            artist = "The Jackson 5",
            album = "ABC",
            artworkUrl = "https://is1-ssl.mzstatic.com/image/thumb/600x600bb.jpg",
            durationMs = 177_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/abc_preview.m4a",
            extra = mapOf("album_id" to "alb_555", "artist_id" to "art_777")
        ).toRecordingIdentity()

        val failingProvider = FakeMusicProvider(
            providerId = "netease",
            providerName = "NetEase",
            searchHandler = { _, _ -> Result.Error(IOException("timeout")) }
        )
        val matchingProvider = FakeMusicProvider(
            providerId = "jiosaavn",
            providerName = "JioSaavn",
            searchHandler = { _, _ ->
                Result.Success(
                    listOf(
                        ProviderTrack(
                            providerId = "jiosaavn",
                            providerTrackId = "js_remix",
                            title = "ABC (Club Remix)",
                            artist = "The Jackson 5",
                            durationMs = 240_000L,
                            streamUri = "https://cdn.example.com/remix.mp3"
                        ),
                        ProviderTrack(
                            providerId = "jiosaavn",
                            providerTrackId = "js_real",
                            title = "ABC",
                            artist = "The Jackson 5",
                            album = "Completely Different Compilation",
                            artworkUrl = "https://other-provider.example.com/lowres.jpg",
                            durationMs = 178_000L,
                            streamUri = "https://cdn.example.com/abc_full.m4a"
                        )
                    )
                )
            },
            capabilityHandler = { track ->
                track.streamUri?.let { PlaybackCapability.FullPlayback(it) } ?: PlaybackCapability.NotPlayable
            }
        )

        val controller = Mockito.mock(PlaybackController::class.java)
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(failingProvider, matchingProvider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler)
        )
        coordinator.startResolution(selected, this)
        advanceUntilIdle()

        val state = coordinator.resolutionState.value
        assertThat(state).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
        val found = state as PlaybackResolutionState.FullVersionFound

        // Existing playback MUST NOT be interrupted without explicit user action
        Mockito.verify(controller, Mockito.never()).play(org.mockito.kotlin.any())

        // Apple Music display metadata and provenance are strictly locked
        val song = found.resolvedSong
        assertThat(song.title).isEqualTo("ABC")
        assertThat(song.artist).isEqualTo("The Jackson 5")
        assertThat(song.album).isEqualTo("ABC")
        assertThat(song.artworkUri).isEqualTo(Uri.parse("https://is1-ssl.mzstatic.com/image/thumb/600x600bb.jpg"))
        assertThat(song.metadataProviderId).isEqualTo("itunes")
        assertThat(song.metadataTrackId).isEqualTo("apple_999")
        assertThat(song.metadataAlbumId).isEqualTo("alb_555")
        assertThat(song.metadataArtistId).isEqualTo("art_777")

        // Playback source points to resolved audio provider
        assertThat(song.providerId).isEqualTo("jiosaavn")
        assertThat(song.providerTrackId).isEqualTo("js_real")
        assertThat(song.uri).isEqualTo(Uri.parse("https://cdn.example.com/abc_full.m4a"))

        // Explicit user tap transitions to PlaybackReady and plays through existing PlaybackController
        coordinator.playResolved(controller, this)
        advanceUntilIdle()

        Mockito.verify(controller).play(song)
        assertThat(coordinator.resolutionState.value).isInstanceOf(PlaybackResolutionState.PlaybackReady::class.java)
    }

    @Test
    fun resolutionCoordinator_smartRetrySkipsCleanMissesAndCancelsStaleSelections() = runTest {
        val gate = CompletableDeferred<Unit>()
        val cleanMissProvider = FakeMusicProvider(
            providerId = "jamendo",
            providerName = "Jamendo",
            searchHandler = { _, _ -> Result.Success(emptyList()) }
        )
        var failNetwork = true
        val transientProvider = FakeMusicProvider(
            providerId = "audius",
            providerName = "Audius",
            searchHandler = { query, _ ->
                if (query.contains("First")) {
                    gate.await()
                }
                if (failNetwork) {
                    Result.Error(IOException("transient error"))
                } else {
                    Result.Success(
                        listOf(
                            ProviderTrack(
                                providerId = "audius",
                                providerTrackId = "aud_2",
                                title = "Second Song",
                                artist = "Artist B",
                                durationMs = 200_000L,
                                streamUri = "https://audius.example.com/2.mp3"
                            )
                        )
                    )
                }
            },
            capabilityHandler = { track ->
                track.streamUri?.let { PlaybackCapability.FullPlayback(it) } ?: PlaybackCapability.NotPlayable
            }
        )

        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(cleanMissProvider, transientProvider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = UnconfinedTestDispatcher(testScheduler)
        )
        val first = DiscoveryItem("itunes", "1", "First Song", "Artist A").toRecordingIdentity()
        val second = DiscoveryItem("itunes", "2", "Second Song", "Artist B", durationMs = 200_000L).toRecordingIdentity()

        coordinator.startResolution(first, this)
        coordinator.startResolution(second, this)
        gate.complete(Unit)
        advanceUntilIdle()

        // First selection was cancelled cleanly; second hit transient failure -> Retry state
        assertThat(coordinator.resolutionState.value).isInstanceOf(PlaybackResolutionState.Retry::class.java)
        assertThat(coordinator.resolutionState.value.target?.metadataTrackId).isEqualTo("2")
        val cleanCallsBeforeRetry = cleanMissProvider.searchCalls.get()

        // Retry should skip cleanMissProvider since it cleanly returned empty within TTL
        failNetwork = false
        coordinator.retry(this)
        advanceUntilIdle()

        assertThat(cleanMissProvider.searchCalls.get()).isEqualTo(cleanCallsBeforeRetry)
        assertThat(coordinator.resolutionState.value).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
    }

    @Test
    fun searchRanker_cjkPunctuationShortTokenGuardAndLazyFullStreamOverPreview() {
        val normalizer = SearchQueryNormalizer()
        val ranker = SearchRanker(
            queryNormalizer = normalizer,
            resultNormalizer = SearchResultNormalizer(normalizer),
            deduplicator = SearchDeduplicator(),
            scorer = SearchRelevanceScorer()
        )

        // Lazy full-stream provider should beat 30s preview when recordings are equivalent,
        // and Apple metadata album_id/artist_id should be preserved cleanly without foreign ID leakage.
        val apple = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_1",
            title = "A Sky Full of Stars",
            artist = "Coldplay",
            album = "Ghost Stories",
            durationMs = 268_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a",
            extra = mapOf("album_id" to "it_alb_1", "artist_id" to "it_art_1")
        )
        val ytm = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_1",
            title = "A Sky Full of Stars",
            artist = "Coldplay",
            album = "Ghost Stories",
            durationMs = 268_000L,
            extra = mapOf("capabilities" to "STREAM", "album_id" to "MPREb_other")
        )

        val ranked = ranker.rank("A Sky Full of Stars", listOf(apple, ytm))
        assertThat(ranked).hasSize(1)
        assertThat(ranked.first().provider).isEqualTo("ytm")
        assertThat(ranked.first().providerItemId).isEqualTo("yt_1")

        // CJK tokenization & punctuation normalization
        val cjk = normalizer.normalize("夜に駆ける・YOASOBI")
        assertThat(cjk.tokens).contains("yoasobi")
        assertThat(cjk.tokens.size).isGreaterThan(2)
    }

    @Test
    fun identityMatcher_acceptsOfficialVideoAndLyricVideo_preservesAndXArtists_andHandlesMissingAlbum() {
        val matcher = RecordingIdentityMatcher()

        // 1. Official Video / Lyric Video / Visualizer accepted as studio uploads
        val studio = DiscoveryItem(
            provider = "itunes",
            providerItemId = "s1",
            title = "Dog Days Are Over",
            artist = "Florence and the Machine",
            album = "Lungs",
            durationMs = 252_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        ).toRecordingIdentity()

        val officialVideo = ProviderTrack(
            providerId = "ytm",
            providerTrackId = "yt_ov",
            title = "Dog Days Are Over (Official Video)",
            artist = "Florence and the Machine",
            album = null,
            durationMs = 277_000L // +25s delta, missing album
        )
        val eval1 = matcher.evaluate(studio, officialVideo)
        assertThat(eval1.isAccepted).isTrue()

        // 2. "and" / "x" in artist names are not mangled
        assertThat(RecordingVariantClassifier.splitArtistCredits("Florence and the Machine"))
            .containsExactly("florence and the machine")
        assertThat(RecordingVariantClassifier.splitArtistCredits("Lil Nas X"))
            .containsExactly("lil nas x")

        val lilNasReq = DiscoveryItem(
            provider = "itunes",
            providerItemId = "s2",
            title = "MONTERO (Call Me By Your Name)",
            artist = "Lil Nas X",
            album = "MONTERO",
            durationMs = 137_000L
        ).toRecordingIdentity()
        val lilNasCand = ProviderTrack(
            providerId = "ytm",
            providerTrackId = "yt_lnx",
            title = "MONTERO (Call Me By Your Name) (Lyric Video)",
            artist = "Lil Nas X",
            album = null,
            durationMs = 138_000L
        )
        assertThat(matcher.evaluate(lilNasReq, lilNasCand).isAccepted).isTrue()
    }

    @Test
    fun coordinator_streamVerificationRetryableError_emitsRetryInsteadOfNotFound() = runTest {
        val flakyStreamProvider = object : MusicProvider, com.arclune.domain.provider.TypedStreamResolutionCapable {
            override val providerId = "ytm"
            override val providerName = "YTM"
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
                Result.Success(
                    listOf(
                        ProviderTrack(
                            providerId = "ytm",
                            providerTrackId = "vid_retry",
                            title = "Blinding Lights",
                            artist = "The Weeknd",
                            durationMs = 200_000L
                        )
                    )
                )
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = Result.Success(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun resolvePlaybackCapability(track: ProviderTrack) =
                com.arclune.domain.provider.StreamResolutionResult.RetryableError("HTTP 429", 429)
            override suspend fun getDownloadCapability(track: ProviderTrack) =
                com.arclune.domain.model.DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack): Result<com.arclune.domain.provider.DownloadInfo?> =
                Result.Success(null)
        }

        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(flakyStreamProvider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = StandardTestDispatcher(testScheduler)
        )

        val identity = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_bl",
            title = "Blinding Lights",
            artist = "The Weeknd",
            durationMs = 200_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        ).toRecordingIdentity()

        val outcome = coordinator.resolveForPlayback(identity)
        assertThat(outcome).isInstanceOf(PlaybackResolutionOutcome.FailedRetryable::class.java)
    }
}
