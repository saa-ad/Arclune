package com.arclune.playback.resolution

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.PlaybackContext
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.RecordingIdentity
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.playback.PlaybackController
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class FullVersionResolutionLifecycleTest {

    private val testDispatcher = StandardTestDispatcher()

    private class FakeProvider(
        override val providerId: String = "jiosaavn",
        private val searchHandler: suspend (String) -> Result<List<ProviderTrack>>,
        private val streamHandler: suspend (ProviderTrack) -> StreamResolutionResult = {
            StreamResolutionResult.Success(
                com.arclune.domain.model.PlaybackCapability.FullPlayback("https://stream.example/${it.providerTrackId}.mp3")
            )
        }
    ) : MusicProvider, com.arclune.domain.provider.TypedStreamResolutionCapable {
        override val providerName: String = providerId
        override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
            searchHandler(query)
        override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> =
            Result.Success(null)
        override suspend fun getPlaybackCapability(track: ProviderTrack): com.arclune.domain.model.PlaybackCapability =
            when (val r = streamHandler(track)) {
                is StreamResolutionResult.Success -> r.capability
                is StreamResolutionResult.PreviewOnly -> r.capability
                else -> com.arclune.domain.model.PlaybackCapability.NotPlayable
            }
        override suspend fun getDownloadCapability(track: ProviderTrack): com.arclune.domain.model.DownloadCapability =
            com.arclune.domain.model.DownloadCapability.NotDownloadable
        override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> =
            when (val r = streamHandler(track)) {
                is StreamResolutionResult.Success -> Result.Success(r.capability.streamUrl)
                else -> Result.Success(null)
            }
        override suspend fun resolvePlaybackCapability(track: ProviderTrack): StreamResolutionResult =
            streamHandler(track)
        override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<com.arclune.domain.provider.DownloadInfo?>(null)
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun makeIdentity(id: String, title: String, artist: String, durationMs: Long = 200_000L) =
        RecordingIdentity(
            title = title,
            mainArtist = artist,
            durationMs = durationMs,
            metadataProviderId = "itunes",
            metadataTrackId = id,
            previewUrl = "https://preview.example/$id.m4a"
        )

    private fun makeTrack(id: String, title: String, artist: String, durationMs: Long = 200_000L) =
        ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = id,
            title = title,
            artist = artist,
            durationMs = durationMs
        )

    private fun makePreviewSong(id: String, title: String, artist: String) = Song(
        id = MediaId("preview_itunes_$id"),
        title = title,
        artist = artist,
        album = "Album",
        durationMs = 30_000L,
        source = SongSource.PREVIEW,
        uri = Mockito.mock(Uri::class.java),
        providerId = "itunes",
        providerTrackId = id
    )

    @Test
    fun switchingSongsDuringInFlightLookup_cancelsStaleResultAndAppliesOnlyLatest() = runTest(testDispatcher) {
        val gateA = CompletableDeferred<Result<List<ProviderTrack>>>()
        val provider = FakeProvider(
            searchHandler = { query ->
                when {
                    query.contains("Alpha") -> gateA.await()
                    query.contains("Beta") -> Result.Success(listOf(makeTrack("b1", "Beta", "Artist B")))
                    else -> Result.Success(emptyList())
                }
            }
        )
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(provider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        ).apply { uriParser = { Mockito.mock(Uri::class.java) } }

        val idA = makeIdentity("a1", "Alpha", "Artist A")
        val idB = makeIdentity("b1", "Beta", "Artist B")

        coordinator.startResolution(idA)
        testDispatcher.scheduler.runCurrent()

        // Switch to song B while song A is still in flight
        coordinator.startResolution(idB)
        advanceUntilIdle()

        val stateAfterB = coordinator.resolutionState.value
        assertThat(stateAfterB).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
        assertThat((stateAfterB as PlaybackResolutionState.FullVersionFound).target.stableKey).isEqualTo(idB.stableKey)

        // Now release stale result for A — it must NOT overwrite B
        gateA.complete(Result.Success(listOf(makeTrack("a1", "Alpha", "Artist A"))))
        advanceUntilIdle()

        val finalState = coordinator.resolutionState.value
        assertThat(finalState).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
        assertThat((finalState as PlaybackResolutionState.FullVersionFound).target.stableKey).isEqualTo(idB.stableKey)
    }

    @Test
    fun callerScopeCancellation_doesNotKillCoordinatorLookup() = runTest(testDispatcher) {
        val gate = CompletableDeferred<Result<List<ProviderTrack>>>()
        val provider = FakeProvider(
            searchHandler = { gate.await() }
        )
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(provider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        ).apply { uriParser = { Mockito.mock(Uri::class.java) } }

        val tempCallerScope = CoroutineScope(SupervisorJob() + testDispatcher)
        val id = makeIdentity("c1", "Gamma", "Artist G")

        coordinator.startResolution(id, scope = tempCallerScope)
        testDispatcher.scheduler.runCurrent()

        // Simulate user navigating away and ViewModel scope cancelling
        tempCallerScope.cancel()
        gate.complete(Result.Success(listOf(makeTrack("c1", "Gamma", "Artist G"))))
        advanceUntilIdle()

        val state = coordinator.resolutionState.value
        assertThat(state).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
    }

    @Test
    fun retryAfterFailureAndRepeatedTransitions_stayFunctional() = runTest(testDispatcher) {
        var failFirst = true
        val provider = FakeProvider(
            searchHandler = { query ->
                if (failFirst) {
                    failFirst = false
                    Result.Error(RuntimeException("Transient network error"))
                } else {
                    Result.Success(listOf(makeTrack("r1", query.substringBefore(" "), "Artist R")))
                }
            }
        )
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(provider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        ).apply { uriParser = { Mockito.mock(Uri::class.java) } }

        val id = makeIdentity("r1", "Delta", "Artist R")
        coordinator.startResolution(id)
        advanceUntilIdle()
        val firstState = coordinator.resolutionState.value
        assertThat(
            firstState is PlaybackResolutionState.Retry || firstState is PlaybackResolutionState.NotFound
        ).isTrue()

        coordinator.retry()
        advanceUntilIdle()
        assertThat(coordinator.resolutionState.value).isInstanceOf(PlaybackResolutionState.FullVersionFound::class.java)
    }

    @Test
    fun playResolved_preservesPositionAndContext_andRejectsMismatchedActiveSong() = runTest(testDispatcher) {
        val provider = FakeProvider(
            searchHandler = { Result.Success(listOf(makeTrack("p1", "Echo", "Artist E"))) }
        )
        val coordinator = PlaybackResolutionCoordinator(
            providers = listOf(provider),
            matcher = RecordingIdentityMatcher(),
            cache = PlaybackResolutionCache(),
            ioDispatcher = testDispatcher
        ).apply { uriParser = { Mockito.mock(Uri::class.java) } }

        val previewEcho = makePreviewSong("p1", "Echo", "Artist E")
        val otherSong = makePreviewSong("other", "Different Track", "Someone Else")
        val stateFlow = MutableStateFlow(
            PlaybackState(
                currentSong = previewEcho,
                currentPositionMs = 14_500L,
                playbackContext = PlaybackContext.playlist(42L, "Night Drive")
            )
        )
        val controller = Mockito.mock(PlaybackController::class.java)
        whenever(controller.playbackState).thenReturn(stateFlow)
        whenever(controller.replaceActiveSongPreservingPosition(any(), any(), any(), any()))
            .thenReturn(true)

        val idEcho = makeIdentity("p1", "Echo", "Artist E")
        coordinator.startResolution(idEcho)
        advanceUntilIdle()

        // Mismatched active song must NOT be replaced
        stateFlow.value = stateFlow.value.copy(currentSong = otherSong)
        coordinator.playResolved(controller, this)
        advanceUntilIdle()
        verify(controller, org.mockito.kotlin.never()).replaceActiveSongPreservingPosition(any(), any(), any(), any())

        // Matching active song replaces in-place while preserving position
        stateFlow.value = stateFlow.value.copy(currentSong = previewEcho)
        coordinator.playResolved(controller, this)
        advanceUntilIdle()
        verify(controller).replaceActiveSongPreservingPosition(
            expectedSongId = eq(previewEcho.id.value),
            replacement = any(),
            positionMs = eq(14_500L),
            resumePlayback = eq(true)
        )
    }
}
