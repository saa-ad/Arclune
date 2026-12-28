package com.arclune.playback

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.playback.queue.QueueManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackLifecycleCoordinationTest {

    private lateinit var mockContext: Context
    private lateinit var mockPrefs: SharedPreferences
    private lateinit var mockEditor: SharedPreferences.Editor
    private lateinit var queueManager: QueueManager
    private lateinit var broadcaster: AudioSessionBroadcaster

    @Before
    fun setUp() {
        mockContext = Mockito.mock(Context::class.java)
        mockPrefs = Mockito.mock(SharedPreferences::class.java)
        mockEditor = Mockito.mock(SharedPreferences.Editor::class.java)
        whenever(mockContext.getSharedPreferences(any(), any())).thenReturn(mockPrefs)
        whenever(mockPrefs.edit()).thenReturn(mockEditor)
        whenever(mockEditor.putBoolean(any(), any())).thenReturn(mockEditor)
        whenever(mockEditor.putInt(any(), any())).thenReturn(mockEditor)
        whenever(mockPrefs.getBoolean(any(), any())).thenReturn(false)
        whenever(mockPrefs.getInt(any(), any())).thenReturn(Player.REPEAT_MODE_OFF)
        queueManager = QueueManager()
        broadcaster = AudioSessionBroadcaster()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildController(
        providers: List<MusicProvider>,
        dispatcher: kotlinx.coroutines.CoroutineDispatcher
    ): PlaybackControllerImpl = PlaybackControllerImpl(
        context = mockContext,
        queueManager = queueManager,
        audioSessionBroadcaster = broadcaster,
        providers = providers,
        mainDispatcher = dispatcher,
        ioDispatcher = dispatcher
    )

    private fun injectController(
        controllerImpl: PlaybackControllerImpl,
        mockController: MediaController
    ) {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(controllerImpl, mockController)
    }

    private fun getPlayerListener(controllerImpl: PlaybackControllerImpl): Player.Listener {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        return field.get(controllerImpl) as Player.Listener
    }

    private class AsyncMockPlayerHarness {
        val submittedItems = mutableListOf<MediaItem>()
        var currentIndex = 0
        var playbackStateVal = Player.STATE_IDLE
        var playingVal = false
        var playWhenReadyVal = false
        var positionVal = 0L
        var durationVal = 0L
        var repeatModeVal = Player.REPEAT_MODE_OFF
        var shuffleEnabledVal = false
        var prepareCalls = 0
        var playCalls = 0
        val setMediaItemUris = mutableListOf<Uri?>()

        val mock: MediaController = Mockito.mock(MediaController::class.java).also { m ->
            whenever(m.mediaItemCount).thenAnswer { submittedItems.size }
            whenever(m.currentMediaItemIndex).thenAnswer { currentIndex }
            whenever(m.currentMediaItem).thenAnswer { submittedItems.getOrNull(currentIndex) }
            whenever(m.getMediaItemAt(any())).thenAnswer { inv ->
                submittedItems[inv.getArgument<Int>(0)]
            }
            whenever(m.playbackState).thenAnswer { playbackStateVal }
            whenever(m.isPlaying).thenAnswer { playingVal }
            whenever(m.currentPosition).thenAnswer { positionVal }
            whenever(m.duration).thenAnswer { durationVal }
            whenever(m.repeatMode).thenAnswer { repeatModeVal }
            whenever(m.shuffleModeEnabled).thenAnswer { shuffleEnabledVal }
            whenever(m.hasNextMediaItem()).thenAnswer { currentIndex + 1 < submittedItems.size }
            whenever(m.hasPreviousMediaItem()).thenAnswer { currentIndex > 0 }
            whenever(m.prepare()).thenAnswer { prepareCalls++; Unit }
            whenever(m.play()).thenAnswer {
                playCalls++
                playWhenReadyVal = true
                Unit
            }
            whenever(m.pause()).thenAnswer {
                playWhenReadyVal = false
                playingVal = false
                Unit
            }
            whenever(m.seekTo(any<Int>(), any<Long>())).thenAnswer { inv ->
                currentIndex = inv.getArgument(0)
                positionVal = inv.getArgument(1)
                Unit
            }
            whenever(m.seekToNextMediaItem()).thenAnswer {
                if (currentIndex + 1 < submittedItems.size) {
                    currentIndex++
                    positionVal = 0L
                }
                Unit
            }
            whenever(m.seekToPreviousMediaItem()).thenAnswer {
                if (currentIndex > 0) {
                    currentIndex--
                    positionVal = 0L
                }
                Unit
            }
            whenever(m.setMediaItem(any<MediaItem>(), any<Long>())).thenAnswer { inv ->
                val item = inv.getArgument<MediaItem>(0)
                setMediaItemUris.add(item.localConfiguration?.uri)
                submittedItems.clear()
                submittedItems.add(item)
                currentIndex = 0
                positionVal = inv.getArgument(1)
                playingVal = false
                playbackStateVal = Player.STATE_IDLE
                Unit
            }
            whenever(m.setMediaItems(any<List<MediaItem>>(), any<Int>(), any<Long>())).thenAnswer { inv ->
                val list = inv.getArgument<List<MediaItem>>(0)
                list.forEach { setMediaItemUris.add(it.localConfiguration?.uri) }
                submittedItems.clear()
                submittedItems.addAll(list)
                currentIndex = inv.getArgument(1)
                positionVal = inv.getArgument(2)
                playingVal = false
                playbackStateVal = Player.STATE_IDLE
                Unit
            }
            whenever(m.addMediaItem(any<Int>(), any<MediaItem>())).thenAnswer { inv ->
                val idx = inv.getArgument<Int>(0)
                val item = inv.getArgument<MediaItem>(1)
                setMediaItemUris.add(item.localConfiguration?.uri)
                submittedItems.add(idx, item)
                if (idx <= currentIndex) currentIndex++
                Unit
            }
        }
    }

    private fun eventsOf(vararg eventCodes: Int): Player.Events {
        val events = Mockito.mock(Player.Events::class.java)
        whenever(events.contains(any<Int>())).thenAnswer { inv ->
            inv.getArgument<Int>(0) in eventCodes
        }
        return events
    }

    private fun remoteSong(
        id: String,
        providerId: String = "jiosaavn",
        trackId: String = id,
        artworkUrl: String? = "https://art.example.com/$id.jpg"
    ) = Song(
        id = MediaId(id),
        title = "Title $id",
        artist = "Artist $id",
        album = "Album $id",
        durationMs = 210_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = Uri.EMPTY,
        artworkUri = artworkUrl?.let { Uri.parse(it) },
        providerId = providerId,
        providerTrackId = trackId
    )

    private fun localSong(id: String, artworkUrl: String? = "content://media/art/$id") = Song(
        id = MediaId(id),
        title = "Local $id",
        artist = "Local Artist",
        album = "Local Album",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("content://media/external/audio/media/$id"),
        artworkUri = artworkUrl?.let { Uri.parse(it) }
    )

    private class ControllableProvider(
        override val providerId: String,
        private val onGetTrack: suspend (String) -> Result<ProviderTrack?>,
        private val onCapability: suspend (ProviderTrack) -> PlaybackCapability = { track ->
            PlaybackCapability.FullPlayback(track.streamUri ?: "https://stream.example.com/${track.providerTrackId}.mp3")
        }
    ) : MusicProvider {
        override val providerName: String = providerId
        override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
            Result.Success(emptyList())
        override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> =
            onGetTrack(providerTrackId)
        override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
            onCapability(track)
        override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
        override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)
        override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success(null)
    }

    // ── Lifecycle tests ──────────────────────────────────────────────────────

    @Test
    fun playQueue_publishesResolvingImmediatelyBeforeResolverCompletes_andNeverSetsOptimisticIsPlaying() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val gate = CompletableDeferred<Result<ProviderTrack?>>()
        val provider = ControllableProvider("jiosaavn", onGetTrack = { gate.await() })
        val controller = buildController(listOf(provider), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)

        val target = remoteSong("track_slow")
        val launchJob = launch(start = CoroutineStart.UNDISPATCHED) { controller.playQueue(listOf(target), 0) }
        runCurrent()

        // Immediately upon acceptance (before resolver gate completes):
        val resolvingState = controller.playbackState.value
        assertThat(resolvingState.lifecycleState).isEqualTo(PlaybackLifecycleState.RESOLVING)
        assertThat(resolvingState.currentSong).isEqualTo(target)
        assertThat(resolvingState.pendingSong).isEqualTo(target)
        assertThat(resolvingState.isLoading).isTrue()
        assertThat(resolvingState.isPlaying).isFalse()
        assertThat(resolvingState.error).isNull()
        assertThat(resolvingState.activeRequestId).isGreaterThan(0L)
        assertThat(harness.setMediaItemUris).isEmpty()

        // Complete resolver -> MediaItem submitted -> transitions to PREPARING (still NOT optimistic isPlaying!)
        gate.complete(
            Result.Success(
                ProviderTrack(
                    providerId = "jiosaavn",
                    providerTrackId = "track_slow",
                    title = target.title,
                    artist = target.artist,
                    streamUri = "https://cdn.example.com/slow.mp3"
                )
            )
        )
        advanceUntilIdle()
        launchJob.join()

        val preparingState = controller.playbackState.value
        assertThat(preparingState.lifecycleState).isEqualTo(PlaybackLifecycleState.PREPARING)
        assertThat(preparingState.isPlaying).isFalse()
        assertThat(preparingState.isLoading).isTrue()
        assertThat(preparingState.currentSong?.uri.toString()).isEqualTo("https://cdn.example.com/slow.mp3")
        assertThat(harness.prepareCalls).isEqualTo(1)
        assertThat(harness.playCalls).isEqualTo(1)
    }

    @Test
    fun playerListenerTransitions_coverBufferingReadyPlayingAndPausedAccurately() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val controller = buildController(emptyList(), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)
        val listener = getPlayerListener(controller)

        val song = localSong("1")
        controller.play(song)

        // After commit with async player still in STATE_IDLE -> PREPARING
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.PREPARING)
        assertThat(controller.playbackState.value.isPlaying).isFalse()
        assertThat(controller.playbackState.value.isLoading).isTrue()

        // BUFFERING
        harness.playbackStateVal = Player.STATE_BUFFERING
        harness.playingVal = false
        listener.onEvents(harness.mock, eventsOf(Player.EVENT_PLAYBACK_STATE_CHANGED))
        val buffering = controller.playbackState.value
        assertThat(buffering.lifecycleState).isEqualTo(PlaybackLifecycleState.BUFFERING)
        assertThat(buffering.isBuffering).isTrue()
        assertThat(buffering.isPlaying).isFalse()
        assertThat(buffering.isLoading).isTrue()

        // READY (prepared, paused - must NOT be mistaken for loading)
        harness.playbackStateVal = Player.STATE_READY
        harness.playingVal = false
        listener.onEvents(harness.mock, eventsOf(Player.EVENT_PLAYBACK_STATE_CHANGED))
        val ready = controller.playbackState.value
        assertThat(ready.lifecycleState).isEqualTo(PlaybackLifecycleState.READY)
        assertThat(ready.isBuffering).isFalse()
        assertThat(ready.isPlaying).isFalse()
        assertThat(ready.isLoading).isFalse()

        // PLAYING
        harness.playingVal = true
        harness.durationVal = 180_000L
        listener.onEvents(harness.mock, eventsOf(Player.EVENT_IS_PLAYING_CHANGED))
        val playing = controller.playbackState.value
        assertThat(playing.lifecycleState).isEqualTo(PlaybackLifecycleState.PLAYING)
        assertThat(playing.isPlaying).isTrue()
        assertThat(playing.isBuffering).isFalse()
        assertThat(playing.isLoading).isFalse()
        assertThat(playing.confirmedMediaId).isEqualTo("1")

        // PLAYING -> BUFFERING mid-track
        harness.playingVal = false
        harness.playbackStateVal = Player.STATE_BUFFERING
        listener.onEvents(harness.mock, eventsOf(Player.EVENT_PLAYBACK_STATE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED))
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.BUFFERING)
        assertThat(controller.playbackState.value.isBuffering).isTrue()
        assertThat(controller.playbackState.value.isLoading).isTrue()

        // PLAYING -> READY when playback ends normally
        harness.playbackStateVal = Player.STATE_ENDED
        harness.playingVal = false
        listener.onEvents(harness.mock, eventsOf(Player.EVENT_PLAYBACK_STATE_CHANGED))
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.READY)
        assertThat(controller.playbackState.value.isLoading).isFalse()
        assertThat(controller.playbackState.value.isPlaying).isFalse()
    }

    @Test
    fun outgoingPlayingTrack_preservedSeparatelyWhileNextSelectionIsResolving_andOutgoingEventsDoNotClobberSelection() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val gateB = CompletableDeferred<Result<ProviderTrack?>>()
        val provider = ControllableProvider("jiosaavn", onGetTrack = { gateB.await() })
        val controller = buildController(listOf(provider), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)
        val listener = getPlayerListener(controller)

        // Start local track A and transition to PLAYING
        val songA = localSong("A")
        controller.play(songA)
        harness.playbackStateVal = Player.STATE_READY
        harness.playingVal = true
        harness.positionVal = 42_000L
        listener.onEvents(harness.mock, eventsOf(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED))
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.PLAYING)

        // Now tap remote track B while A continues playing in ExoPlayer
        val songB = remoteSong("B")
        val jobB = launch(start = CoroutineStart.UNDISPATCHED) { controller.play(songB) }

        val resolvingB = controller.playbackState.value
        assertThat(resolvingB.currentSong).isEqualTo(songB)
        assertThat(resolvingB.pendingSong).isEqualTo(songB)
        assertThat(resolvingB.lifecycleState).isEqualTo(PlaybackLifecycleState.RESOLVING)
        // Must NOT claim B is already playing, while preserving A's outgoing playing state separately
        assertThat(resolvingB.isPlaying).isFalse()
        assertThat(resolvingB.currentPositionMs).isEqualTo(0L)
        assertThat(resolvingB.activePlayerSong).isEqualTo(songA)
        assertThat(resolvingB.confirmedMediaId).isEqualTo("A")
        assertThat(resolvingB.isPlayerCurrentlyPlaying).isTrue()

        // Outgoing player event & progress ticker ticks from A must NOT overwrite B's selection/position
        harness.positionVal = 45_000L
        advanceTimeBy(120L)
        runCurrent()
        listener.onEvents(harness.mock, eventsOf(Player.EVENT_POSITION_DISCONTINUITY))
        assertThat(controller.playbackState.value.currentSong).isEqualTo(songB)
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.RESOLVING)
        assertThat(controller.playbackState.value.currentPositionMs).isEqualTo(0L)

        gateB.complete(
            Result.Success(
                ProviderTrack("jiosaavn", "B", songB.title, songB.artist, streamUri = "https://cdn.example.com/B.mp3")
            )
        )
        advanceUntilIdle()
        jobB.join()
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.PREPARING)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(songB.id)
    }

    // ── Request supersession tests ───────────────────────────────────────────

    @Test
    fun supersededSlowTrack_cannotOverwriteNewerTrackStateOrQueue_evenIfResolverCompletesOrFailsLate() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val gateA = CompletableDeferred<Result<ProviderTrack?>>()
        val gateB = CompletableDeferred<Result<ProviderTrack?>>()
        val provider = ControllableProvider("jiosaavn", onGetTrack = { trackId ->
            when (trackId) {
                "A" -> gateA.await()
                else -> gateB.await()
            }
        })
        val controller = buildController(listOf(provider), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)

        val songA = remoteSong("A")
        val songB = remoteSong("B")
        val songC = remoteSong("C")

        val jobA = launch(start = CoroutineStart.UNDISPATCHED) { controller.play(songA) }
        runCurrent()
        val reqA = controller.playbackState.value.activeRequestId
        val jobB = launch(start = CoroutineStart.UNDISPATCHED) { controller.play(songB) }
        runCurrent()
        val reqB = controller.playbackState.value.activeRequestId
        assertThat(reqB).isGreaterThan(reqA)
        assertThat(controller.playbackState.value.currentSong).isEqualTo(songB)

        // Resolve B cleanly first
        gateB.complete(
            Result.Success(ProviderTrack("jiosaavn", "B", songB.title, songB.artist, streamUri = "https://cdn.example.com/B.mp3"))
        )
        advanceUntilIdle()
        jobB.join()

        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(MediaId("B"))
        assertThat(queueManager.currentSong?.id).isEqualTo(MediaId("B"))
        assertThat(harness.submittedItems.single().mediaId).isEqualTo("B")

        // Now complete slow A with a failure (or result) - it MUST be completely ignored
        gateA.complete(Result.Error(IOException("late failure for A")))
        advanceUntilIdle()
        jobA.join()

        val stateAfterStaleA = controller.playbackState.value
        assertThat(stateAfterStaleA.currentSong?.id).isEqualTo(MediaId("B"))
        assertThat(stateAfterStaleA.lifecycleState).isEqualTo(PlaybackLifecycleState.PREPARING)
        assertThat(stateAfterStaleA.error).isNull()
        assertThat(harness.submittedItems.single().mediaId).isEqualTo("B")

        // Rapid taps A -> B -> C with pre-resolved / immediate tracks leave C authoritative
        val local1 = localSong("1")
        val local2 = localSong("2")
        val local3 = localSong("3")
        val j1 = launch { controller.play(local1) }
        val j2 = launch { controller.play(local2) }
        val j3 = launch { controller.play(local3) }
        advanceUntilIdle()
        j1.join(); j2.join(); j3.join()
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(MediaId("3"))
        assertThat(queueManager.currentSong?.id).isEqualTo(MediaId("3"))
        assertThat(harness.submittedItems.single().mediaId).isEqualTo("3")
        assertThat(songC.id.value).isEqualTo("C")
    }

    @Test
    fun skipNextSkipPreviousAndPlayQueueIndex_participateInSameRequestCoordination() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val slowNextGate = CompletableDeferred<Result<ProviderTrack?>>()
        val slowPlayGate = CompletableDeferred<Result<ProviderTrack?>>()
        val provider = ControllableProvider("jiosaavn", onGetTrack = { id ->
            when (id) {
                "R_NEXT" -> slowNextGate.await()
                "R_PLAY" -> slowPlayGate.await()
                else -> Result.Success(
                    ProviderTrack("jiosaavn", id, "T $id", "Artist", streamUri = "https://cdn.example.com/$id.mp3")
                )
            }
        })
        val controller = buildController(listOf(provider), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)

        // Start queue [local0, local1, remoteNext] at index 1
        val q0 = localSong("L0")
        val q1 = localSong("L1")
        val q2 = remoteSong("R_NEXT", trackId = "R_NEXT")
        controller.playQueue(listOf(q0, q1, q2), 1)
        advanceUntilIdle()

        // 1. playQueueIndex(2) enters RESOLVING for remote R_NEXT, then is superseded by playQueueIndex(0)
        val reqBeforeIdx2 = controller.playbackState.value.activeRequestId
        controller.playQueueIndex(2)
        val resolvingReqId = controller.playbackState.value.activeRequestId
        assertThat(resolvingReqId).isGreaterThan(reqBeforeIdx2)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(q2.id)
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.RESOLVING)

        controller.playQueueIndex(0)
        advanceUntilIdle()
        val afterIdx0ReqId = controller.playbackState.value.activeRequestId
        assertThat(afterIdx0ReqId).isGreaterThan(resolvingReqId)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(q0.id)
        assertThat(queueManager.currentIndex).isEqualTo(0)

        // Complete stale R_NEXT failure -> must NOT overwrite L0
        slowNextGate.complete(Result.Error(IOException("stale next failure")))
        advanceUntilIdle()
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(q0.id)
        assertThat(controller.playbackState.value.error).isNull()

        // 2. skipNext moves forward cleanly to L1, then skipPrevious supersedes a slow pending play(R_PLAY)
        controller.skipNext()
        advanceUntilIdle()
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(q1.id)
        assertThat(queueManager.currentIndex).isEqualTo(1)

        val slowPlay = remoteSong("R_PLAY", trackId = "R_PLAY")
        val slowJob = launch(start = CoroutineStart.UNDISPATCHED) { controller.play(slowPlay) }
        runCurrent()
        val rPlayReqId = controller.playbackState.value.activeRequestId
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.RESOLVING)

        harness.positionVal = 500L
        controller.skipPrevious()
        advanceUntilIdle()
        val afterSkipPrevReqId = controller.playbackState.value.activeRequestId
        assertThat(afterSkipPrevReqId).isGreaterThan(rPlayReqId)
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(q0.id)
        assertThat(queueManager.currentIndex).isEqualTo(0)

        slowPlayGate.complete(Result.Error(IOException("stale R_PLAY error")))
        advanceUntilIdle()
        slowJob.join()
        assertThat(controller.playbackState.value.currentSong?.id).isEqualTo(q0.id)
        assertThat(controller.playbackState.value.error).isNull()
    }

    // ── Failure & retry contract tests ───────────────────────────────────────

    @Test
    fun emptyUri_resolverException_andPreviewDowngrade_produceFailedWithoutSubmittingMediaItem_andRetrySucceeds() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        var shouldThrow = true
        var returnPreview = false
        val provider = ControllableProvider(
            providerId = "jiosaavn",
            onGetTrack = { id ->
                if (shouldThrow) throw IOException("socket timeout: secret-token=xyz")
                Result.Success(ProviderTrack("jiosaavn", id, "Song $id", "Artist", streamUri = "https://cdn.example.com/$id.mp3"))
            },
            onCapability = { track ->
                if (returnPreview) PlaybackCapability.PreviewOnly("https://audio-ssl.itunes.apple.com/30s.m4a")
                else PlaybackCapability.FullPlayback(track.streamUri!!)
            }
        )
        val controller = buildController(listOf(provider), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)

        // 1. Empty URI with no provider -> UNAVAILABLE_SOURCE, never submits MediaItem
        val noSourceSong = Song(
            id = MediaId("broken_empty"),
            title = "Broken",
            artist = "Nobody",
            album = "None",
            durationMs = 120_000L,
            source = SongSource.DEVICE,
            uri = Uri.EMPTY
        )
        controller.play(noSourceSong)
        val emptyState = controller.playbackState.value
        assertThat(emptyState.lifecycleState).isEqualTo(PlaybackLifecycleState.FAILED)
        assertThat(emptyState.isPlaying).isFalse()
        assertThat(emptyState.error?.category).isEqualTo(PlaybackFailureCategory.UNAVAILABLE_SOURCE)
        assertThat(emptyState.error?.failedSong).isEqualTo(noSourceSong)
        assertThat(harness.setMediaItemUris).isEmpty()

        // 2. Preview-only capability for a full-playback track -> UNSUPPORTED_OR_PREVIEW_ONLY, never plays 30s snippet as full
        shouldThrow = false
        returnPreview = true
        val fullTrackDowngraded = remoteSong("downgraded")
        controller.play(fullTrackDowngraded)
        val previewFailState = controller.playbackState.value
        assertThat(previewFailState.lifecycleState).isEqualTo(PlaybackLifecycleState.FAILED)
        assertThat(previewFailState.error?.category).isEqualTo(PlaybackFailureCategory.UNSUPPORTED_OR_PREVIEW_ONLY)
        assertThat(previewFailState.error?.retryable).isFalse()
        assertThat(harness.setMediaItemUris).isEmpty()

        // 3. Resolver exception -> RESOLVER_ERROR, retryable = true, no raw exception text leaked
        shouldThrow = true
        returnPreview = false
        val recoverableSong = remoteSong("recoverable")
        controller.play(recoverableSong)
        val errState = controller.playbackState.value
        assertThat(errState.lifecycleState).isEqualTo(PlaybackLifecycleState.FAILED)
        assertThat(errState.error?.category).isEqualTo(PlaybackFailureCategory.RESOLVER_ERROR)
        assertThat(errState.error?.retryable).isTrue()
        assertThat(errState.error?.userMessage).doesNotContain("secret-token")
        assertThat(errState.error?.userMessage).doesNotContain("IOException")
        assertThat(harness.setMediaItemUris).isEmpty()

        // Retry after network recovers -> transitions to PREPARING and submits valid MediaItem
        shouldThrow = false
        controller.retryFailedPlayback()
        val retried = controller.playbackState.value
        assertThat(retried.lifecycleState).isEqualTo(PlaybackLifecycleState.PREPARING)
        assertThat(retried.error).isNull()
        assertThat(harness.submittedItems.single().mediaId).isEqualTo("recoverable")
    }

    @Test
    fun controllerConnectionFailure_andExhaustedErrorSkips_publishFailed_whileSuccessfulAutoSkipAvoidsFalseFailed() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        // 1. No MediaController & mocked Context -> getController() throws -> CONTROLLER_UNAVAILABLE
        val disconnectedController = buildController(emptyList(), dispatcher)
        disconnectedController.play(localSong("offline_ipc"))
        val connFail = disconnectedController.playbackState.value
        assertThat(connFail.lifecycleState).isEqualTo(PlaybackLifecycleState.FAILED)
        assertThat(connFail.error?.category).isEqualTo(PlaybackFailureCategory.CONTROLLER_UNAVAILABLE)
        assertThat(connFail.error?.retryable).isTrue()

        // 2. Player error with next item auto-skips WITHOUT flashing FAILED
        val controller = buildController(emptyList(), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)
        val listener = getPlayerListener(controller)
        val s1 = localSong("s1")
        val s2 = localSong("s2")
        controller.playQueue(listOf(s1, s2), 0)

        listener.onPlayerError(
            PlaybackException("bad stream", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        )
        val autoSkippedState = controller.playbackState.value
        assertThat(autoSkippedState.lifecycleState).isEqualTo(PlaybackLifecycleState.PREPARING)
        assertThat(autoSkippedState.currentSong?.id).isEqualTo(s2.id)
        assertThat(autoSkippedState.error).isNull()

        // 3. Exhausting errors on final item publishes FAILED
        listener.onPlayerError(
            PlaybackException("still broken", null, PlaybackException.ERROR_CODE_IO_UNSPECIFIED)
        )
        val exhaustedState = controller.playbackState.value
        assertThat(exhaustedState.lifecycleState).isEqualTo(PlaybackLifecycleState.FAILED)
        assertThat(exhaustedState.isPlaying).isFalse()
        assertThat(exhaustedState.error?.category).isEqualTo(PlaybackFailureCategory.PLAYER_ERROR)
    }

    // ── Artwork decoupling tests ─────────────────────────────────────────────

    @Test
    fun slowArtworkResolution_doesNotBlockPreparation_missingArtworkSucceeds_andCachedBytesAndUriArePreserved() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(dispatcher)

        val artworkGate = CompletableDeferred<ByteArray?>()
        val controller = buildController(emptyList(), dispatcher)
        val harness = AsyncMockPlayerHarness()
        injectController(controller, harness.mock)

        controller.cachedArtworkBytesProvider = { null }
        controller.asyncArtworkBytesLoader = { artworkGate.await() }

        // 1. Slow remote artwork: playback preparation finishes IMMEDIATELY while artworkGate stays incomplete
        val songWithArt = localSong("art_track", artworkUrl = "https://img.example.com/cover.jpg")
        controller.play(songWithArt)

        assertThat(harness.prepareCalls).isEqualTo(1)
        assertThat(harness.playCalls).isEqualTo(1)
        assertThat(controller.playbackState.value.lifecycleState).isEqualTo(PlaybackLifecycleState.PREPARING)
        val submittedMeta = harness.submittedItems.single().mediaMetadata
        assertThat(submittedMeta.artworkUri).isEqualTo(Uri.parse("https://img.example.com/cover.jpg"))
        assertThat(submittedMeta.title.toString()).isEqualTo(songWithArt.title)
        assertThat(artworkGate.isCompleted).isFalse()
        artworkGate.complete(byteArrayOf(1, 2, 3))

        // 2. Missing artwork still prepares cleanly
        val noArtSong = localSong("no_art", artworkUrl = null)
        controller.play(noArtSong)
        assertThat(harness.prepareCalls).isEqualTo(2)
        assertThat(harness.submittedItems.single().mediaMetadata.artworkUri).isNull()

        // 3. Immediately cached artwork bytes are attached to MediaItem metadata without blocking
        val fakePng = byteArrayOf(10, 20, 30, 40)
        controller.cachedArtworkBytesProvider = { fakePng }
        controller.play(songWithArt)
        val cachedMeta = harness.submittedItems.single().mediaMetadata
        assertThat(cachedMeta.artworkData).isEqualTo(fakePng)
        assertThat(cachedMeta.artworkDataType).isEqualTo(MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        assertThat(cachedMeta.artworkUri).isEqualTo(Uri.parse("https://img.example.com/cover.jpg"))
    }
}
