package com.arclune.playback

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.arclune.core.model.MediaId
import com.arclune.core.util.SeekPositionReconciler
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.playback.mapper.SongMediaItemMapper
import com.arclune.playback.queue.QueueManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
import kotlin.random.Random

/**
 * Regression tests for:
 * - Shuffle toggling preserving the currently playing song identity and playback position
 *   without resetting, seeking to 0, or recreating/reloading MediaItems.
 * - Returning to an already-active song via queue/roulette selection preserving position.
 * - Queue move/remove under shuffle resolving by stable song mediaId.
 * - Previous/next navigation in shuffle returning cleanly to prior songs.
 * - Atomic media-item transition state mapping without stale song/position pairing.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class ShuffleAndPositionPreservationTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var mockContext: Context
    private lateinit var mockPrefs: SharedPreferences
    private lateinit var mockEditor: SharedPreferences.Editor
    private lateinit var queueManager: QueueManager
    private lateinit var broadcaster: AudioSessionBroadcaster
    private lateinit var playbackController: PlaybackControllerImpl

    private fun createSong(id: String): Song = Song(
        id = MediaId(id),
        title = "Title $id",
        artist = "Artist $id",
        album = "Album $id",
        durationMs = 240_000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("content://media/external/audio/media/$id")
    )

    private class StatefulControllerHarness(
        initialItems: List<Song>,
        initialIndex: Int,
        initialPositionMs: Long,
        initialPlaying: Boolean
    ) {
        val items = initialItems.map { SongMediaItemMapper.toMediaItem(it) }.toMutableList()
        var currentIndex = initialIndex
        var positionMs = initialPositionMs
        var playing = initialPlaying
        var repeatModeVal = Player.REPEAT_MODE_OFF
        var shuffleEnabledVal = false
        var setMediaItemCalls = 0
        var setMediaItemsCalls = 0
        var prepareCalls = 0
        val seekCalls = mutableListOf<Pair<Int, Long>>()

        val mock: MediaController = Mockito.mock(MediaController::class.java).also { m ->
            whenever(m.mediaItemCount).thenAnswer { items.size }
            whenever(m.currentMediaItemIndex).thenAnswer { currentIndex }
            whenever(m.currentMediaItem).thenAnswer { items.getOrNull(currentIndex) }
            whenever(m.getMediaItemAt(any())).thenAnswer { inv ->
                val idx = inv.getArgument<Int>(0)
                items[idx]
            }
            whenever(m.currentPosition).thenAnswer { positionMs }
            whenever(m.duration).thenReturn(240_000L)
            whenever(m.isPlaying).thenAnswer { playing }
            whenever(m.playbackState).thenReturn(Player.STATE_READY)
            whenever(m.repeatMode).thenAnswer { repeatModeVal }
            whenever(m.shuffleModeEnabled).thenAnswer { shuffleEnabledVal }
            whenever(m.setShuffleModeEnabled(any<Boolean>())).thenAnswer { inv ->
                shuffleEnabledVal = inv.getArgument(0)
                Unit
            }
            whenever(m.hasNextMediaItem()).thenAnswer { currentIndex + 1 < items.size }
            whenever(m.hasPreviousMediaItem()).thenAnswer { currentIndex > 0 }
            whenever(m.play()).thenAnswer { playing = true; Unit }
            whenever(m.pause()).thenAnswer { playing = false; Unit }
            whenever(m.prepare()).thenAnswer { prepareCalls++; Unit }
            whenever(m.setMediaItem(any<MediaItem>(), any<Long>())).thenAnswer { inv ->
                setMediaItemCalls++
                items.clear()
                items.add(inv.getArgument(0))
                currentIndex = 0
                positionMs = inv.getArgument(1)
                Unit
            }
            whenever(m.setMediaItems(any<List<MediaItem>>(), any<Int>(), any<Long>())).thenAnswer { inv ->
                setMediaItemsCalls++
                items.clear()
                items.addAll(inv.getArgument(0))
                currentIndex = inv.getArgument(1)
                positionMs = inv.getArgument(2)
                Unit
            }
            whenever(m.seekTo(any<Long>())).thenAnswer { inv ->
                val pos = inv.getArgument<Long>(0)
                positionMs = pos
                seekCalls.add(currentIndex to pos)
                Unit
            }
            whenever(m.seekTo(any<Int>(), any<Long>())).thenAnswer { inv ->
                val idx = inv.getArgument<Int>(0)
                val pos = inv.getArgument<Long>(1)
                currentIndex = idx
                positionMs = pos
                seekCalls.add(idx to pos)
                Unit
            }
            whenever(m.removeMediaItem(any())).thenAnswer { inv ->
                val idx = inv.getArgument<Int>(0)
                items.removeAt(idx)
                if (idx < currentIndex) currentIndex--
                Unit
            }
            whenever(m.removeMediaItems(any(), any())).thenAnswer { inv ->
                val from = inv.getArgument<Int>(0)
                val to = inv.getArgument<Int>(1)
                val count = to - from
                repeat(count) { items.removeAt(from) }
                if (to <= currentIndex) {
                    currentIndex -= count
                } else if (from <= currentIndex) {
                    currentIndex = from.coerceAtMost((items.size - 1).coerceAtLeast(0))
                }
                Unit
            }
            whenever(m.addMediaItems(any<Int>(), any<List<MediaItem>>())).thenAnswer { inv ->
                val idx = inv.getArgument<Int>(0)
                val added = inv.getArgument<List<MediaItem>>(1)
                items.addAll(idx, added)
                if (idx <= currentIndex) currentIndex += added.size
                Unit
            }
            whenever(m.addMediaItems(any<List<MediaItem>>())).thenAnswer { inv ->
                val added = inv.getArgument<List<MediaItem>>(0)
                items.addAll(added)
                Unit
            }
            whenever(m.moveMediaItem(any(), any())).thenAnswer { inv ->
                val from = inv.getArgument<Int>(0)
                val to = inv.getArgument<Int>(1)
                val moved = items.removeAt(from)
                items.add(to, moved)
                when {
                    currentIndex == from -> currentIndex = to
                    from < currentIndex && to >= currentIndex -> currentIndex--
                    from > currentIndex && to <= currentIndex -> currentIndex++
                }
                Unit
            }
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockContext = Mockito.mock(Context::class.java)
        mockPrefs = Mockito.mock(SharedPreferences::class.java)
        mockEditor = Mockito.mock(SharedPreferences.Editor::class.java)
        whenever(mockContext.getSharedPreferences(any(), any())).thenReturn(mockPrefs)
        whenever(mockPrefs.edit()).thenReturn(mockEditor)
        whenever(mockEditor.putBoolean(any(), any())).thenReturn(mockEditor)
        whenever(mockEditor.putInt(any(), any())).thenReturn(mockEditor)
        whenever(mockPrefs.getBoolean(any(), any())).thenReturn(false)
        whenever(mockPrefs.getInt(any(), any())).thenReturn(Player.REPEAT_MODE_OFF)

        queueManager = QueueManager(Random(42))
        broadcaster = AudioSessionBroadcaster()
        playbackController = PlaybackControllerImpl(
            mockContext,
            queueManager,
            broadcaster,
            emptyList(),
            testDispatcher,
            testDispatcher
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun injectController(mock: MediaController) {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(playbackController, mock)
    }

    private fun playerListener(): Player.Listener {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        return field.get(playbackController) as Player.Listener
    }

    @Test
    fun toggleShuffle_preservesCurrentSongIdentityAndPlaybackPositionWithoutReload() {
        val songs = listOf(createSong("A"), createSong("B"), createSong("C"), createSong("D"))
        queueManager.setQueue(songs, startIndex = 1, shuffleEnabled = false) // Playing B

        val harness = StatefulControllerHarness(
            initialItems = songs,
            initialIndex = 1,
            initialPositionMs = 48_500L,
            initialPlaying = true
        )
        injectController(harness.mock)

        // 1. Toggle Shuffle ON
        playbackController.toggleShuffle()

        assertThat(queueManager.isShuffleEnabled).isTrue()
        assertThat(playbackController.playbackState.value.shuffleState).isEqualTo(ShuffleState.ON)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("B")
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(48_500L)
        assertThat(harness.positionMs).isEqualTo(48_500L)
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("B")
        assertThat(harness.items.map { it.mediaId }).isEqualTo(queueManager.queue.map { it.id.value })
        // Must NEVER reset/reload/seek active item
        assertThat(harness.setMediaItemCalls).isEqualTo(0)
        assertThat(harness.setMediaItemsCalls).isEqualTo(0)
        assertThat(harness.prepareCalls).isEqualTo(0)
        assertThat(harness.seekCalls).isEmpty()

        // 2. Advance position slightly and toggle Shuffle OFF
        harness.positionMs = 63_200L
        playbackController.toggleShuffle()

        assertThat(queueManager.isShuffleEnabled).isFalse()
        assertThat(playbackController.playbackState.value.shuffleState).isEqualTo(ShuffleState.OFF)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("B")
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(63_200L)
        assertThat(harness.positionMs).isEqualTo(63_200L)
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("B")
        assertThat(harness.items.map { it.mediaId }).containsExactly("A", "B", "C", "D").inOrder()
        assertThat(harness.setMediaItemCalls).isEqualTo(0)
        assertThat(harness.setMediaItemsCalls).isEqualTo(0)
        assertThat(harness.prepareCalls).isEqualTo(0)
        assertThat(harness.seekCalls).isEmpty()
    }

    @Test
    fun playQueueIndex_selectingCurrentlyActiveTrack_preservesPositionAndResumesIfPaused() {
        val songs = listOf(createSong("A"), createSong("B"), createSong("C"))
        queueManager.setQueue(songs, startIndex = 1, shuffleEnabled = false) // B at index 1

        val harness = StatefulControllerHarness(
            initialItems = songs,
            initialIndex = 1,
            initialPositionMs = 62_000L,
            initialPlaying = false
        )
        injectController(harness.mock)

        // Selecting already-active track B while paused at 62s resumes without resetting to 0
        playbackController.playQueueIndex(1)

        assertThat(harness.playing).isTrue()
        assertThat(harness.positionMs).isEqualTo(62_000L)
        assertThat(harness.seekCalls).isEmpty()
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("B")

        // Selecting a different track C starts C at 0ms
        playbackController.playQueueIndex(2)

        assertThat(harness.currentIndex).isEqualTo(2)
        assertThat(harness.positionMs).isEqualTo(0L)
        assertThat(harness.seekCalls).containsExactly(2 to 0L)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("C")
    }

    @Test
    fun moveAndRemoveUnderShuffle_useSongIdentityAndPreserveActiveTrackPosition() {
        val songs = listOf(createSong("A"), createSong("B"), createSong("C"), createSong("D"))
        queueManager.setQueue(songs, startIndex = 1, shuffleEnabled = true) // B is at index 0
        val shuffledOrder = queueManager.queue

        val harness = StatefulControllerHarness(
            initialItems = shuffledOrder,
            initialIndex = 0,
            initialPositionMs = 33_000L,
            initialPlaying = true
        )
        injectController(harness.mock)

        // Move index 1 to index 3 (away from active index 0)
        val movedId = queueManager.queue[1].id.value
        playbackController.moveQueueItem(1, 3)

        assertThat(queueManager.queue[3].id.value).isEqualTo(movedId)
        assertThat(harness.items.map { it.mediaId }).isEqualTo(queueManager.queue.map { it.id.value })
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("B")
        assertThat(harness.positionMs).isEqualTo(33_000L)

        // Remove index 2 (not B)
        val removedId = queueManager.queue[2].id.value
        playbackController.removeQueueItem(2)

        assertThat(queueManager.queue.map { it.id.value }).doesNotContain(removedId)
        assertThat(harness.items.map { it.mediaId }).isEqualTo(queueManager.queue.map { it.id.value })
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("B")
        assertThat(harness.positionMs).isEqualTo(33_000L)
    }

    @Test
    fun skipNextAndPrevious_inShuffle_returnToPreviousSongAndRespectThreshold() {
        val songs = listOf(createSong("A"), createSong("B"), createSong("C"), createSong("D"))
        queueManager.setQueue(songs, startIndex = 0, shuffleEnabled = true) // A at index 0
        val shuffledOrder = queueManager.queue
        val secondSongId = shuffledOrder[1].id.value

        val harness = StatefulControllerHarness(
            initialItems = shuffledOrder,
            initialIndex = 0,
            initialPositionMs = 15_000L,
            initialPlaying = true
        )
        injectController(harness.mock)

        // Skip next to second song in shuffle cycle
        playbackController.skipNext()
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo(secondSongId)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo(secondSongId)

        // Skip previous when position > 3000ms restarts current song (secondSongId) at 0ms
        harness.positionMs = 5_000L
        playbackController.skipPrevious()
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo(secondSongId)
        assertThat(harness.positionMs).isEqualTo(0L)

        // Skip previous when position <= 3000ms returns cleanly to previous song A
        harness.positionMs = 1_200L
        playbackController.skipPrevious()
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("A")
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("A")
    }

    @Test
    fun mediaItemTransitionEvent_updatesQueueBeforePublishingState() {
        val songs = listOf(createSong("A"), createSong("B"), createSong("C"))
        queueManager.setQueue(songs, startIndex = 0, shuffleEnabled = false) // currently A

        val harness = StatefulControllerHarness(
            initialItems = songs,
            initialIndex = 2, // Player already transitioned to C
            initialPositionMs = 120L,
            initialPlaying = true
        )
        injectController(harness.mock)

        val events = Mockito.mock(Player.Events::class.java)
        whenever(events.contains(any<Int>())).thenAnswer { inv ->
            inv.getArgument<Int>(0) == Player.EVENT_MEDIA_ITEM_TRANSITION
        }

        playerListener().onEvents(harness.mock, events)

        assertThat(queueManager.currentIndex).isEqualTo(2)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("C")
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(120L)
    }

    @Test
    fun updateResolvedSongsInPlace_preservesShuffleOrderAndCurrentIndex() {
        val unresolved = listOf(
            createSong("1").copy(uri = Uri.EMPTY),
            createSong("2").copy(uri = Uri.EMPTY),
            createSong("3").copy(uri = Uri.EMPTY),
            createSong("4").copy(uri = Uri.EMPTY)
        )
        queueManager.setQueue(unresolved, startIndex = 1, shuffleEnabled = true)
        val initialOrder = queueManager.queue.map { it.id.value }
        val initialIdx = queueManager.currentIndex

        val resolved = unresolved.map {
            it.copy(uri = Uri.parse("https://example.com/${it.id.value}.mp3"))
        }
        queueManager.updateResolvedSongsInPlace(resolved)

        assertThat(queueManager.queue.map { it.id.value }).isEqualTo(initialOrder)
        assertThat(queueManager.currentIndex).isEqualTo(initialIdx)
        assertThat(queueManager.queue.all { it.uri != Uri.EMPTY }).isTrue()
    }

    @Test
    fun skipNextAndPrevious_sequentialMode_updatePlaybackStateImmediatelyAndRespectThreshold() {
        val songs = listOf(createSong("A"), createSong("B"), createSong("C"))
        queueManager.setQueue(songs, startIndex = 0, shuffleEnabled = false)

        val harness = StatefulControllerHarness(
            initialItems = songs,
            initialIndex = 0,
            initialPositionMs = 45_000L,
            initialPlaying = true
        )
        whenever(harness.mock.seekToNextMediaItem()).thenAnswer {
            if (harness.currentIndex + 1 < harness.items.size) {
                harness.currentIndex++
                harness.positionMs = 0L
            }
            Unit
        }
        whenever(harness.mock.seekToPreviousMediaItem()).thenAnswer {
            if (harness.currentIndex > 0) {
                harness.currentIndex--
                harness.positionMs = 0L
            }
            Unit
        }
        injectController(harness.mock)

        // Sequential skipNext advances authoritative queue + currentSong immediately
        playbackController.skipNext()
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("B")
        assertThat(queueManager.currentIndex).isEqualTo(1)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("B")
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(0L)

        // Sequential skipPrevious > 3000ms restarts current track B
        harness.positionMs = 8_000L
        playbackController.skipPrevious()
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("B")
        assertThat(harness.positionMs).isEqualTo(0L)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("B")

        // Sequential skipPrevious <= 3000ms returns cleanly to track A
        harness.positionMs = 1_500L
        playbackController.skipPrevious()
        assertThat(harness.items[harness.currentIndex].mediaId).isEqualTo("A")
        assertThat(queueManager.currentIndex).isEqualTo(0)
        assertThat(playbackController.playbackState.value.currentSong?.id?.value).isEqualTo("A")
    }

    @Test
    fun seekTo_rejectsStalePreSeekUpdatesAndReconcilesOnConvergence() {
        var virtualClockMs = 1_000L
        val reconciler = SeekPositionReconciler(clockMs = { virtualClockMs }, staleHoldTimeoutMs = 1_200L)
        playbackController.seekReconciler = reconciler

        val songs = listOf(createSong("A"), createSong("B"))
        queueManager.setQueue(songs, startIndex = 0, shuffleEnabled = false)

        val harness = StatefulControllerHarness(
            initialItems = songs,
            initialIndex = 0,
            initialPositionMs = 20_000L,
            initialPlaying = true
        )
        // Simulate asynchronous ExoPlayer Binder IPC where controller.seekTo does not update
        // cached controller.currentPosition immediately.
        var asyncAckPositionMs = 20_000L
        whenever(harness.mock.currentPosition).thenAnswer { asyncAckPositionMs }
        whenever(harness.mock.seekTo(any<Long>())).then { Unit }
        injectController(harness.mock)

        // Trigger initial player sync so currentSong = A at 20s
        val syncEvents = Mockito.mock(Player.Events::class.java)
        whenever(syncEvents.contains(any<Int>())).thenReturn(false)
        playerListener().onEvents(harness.mock, syncEvents)
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(20_000L)

        // Manual forward seek +10s (20s -> 30s)
        playbackController.seekTo(30_000L)
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(30_000L)

        // Stale intermediate tick arrives 40ms later with pre-seek cached position (20_040ms)
        virtualClockMs += 40L
        asyncAckPositionMs = 20_040L
        playerListener().onEvents(harness.mock, syncEvents)
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(30_000L)

        // Media3 seek completes and reports 30_120ms -> reconciles cleanly
        virtualClockMs += 60L
        asyncAckPositionMs = 30_120L
        playerListener().onPositionDiscontinuity(
            Mockito.mock(Player.PositionInfo::class.java),
            Mockito.mock(Player.PositionInfo::class.java),
            Player.DISCONTINUITY_REASON_SEEK
        )
        val discEvents = Mockito.mock(Player.Events::class.java)
        whenever(discEvents.contains(any<Int>())).thenAnswer { inv ->
            inv.getArgument<Int>(0) == Player.EVENT_POSITION_DISCONTINUITY
        }
        playerListener().onEvents(harness.mock, discEvents)
        assertThat(playbackController.playbackState.value.currentPositionMs).isEqualTo(30_120L)
        assertThat(reconciler.hasPendingSeek).isFalse()
    }

    @Test
    fun seekReconciler_handlesRapidSeeksBackwardSeeksBoundariesAndBoundedTimeout() {
        var nowMs = 5_000L
        val reconciler = SeekPositionReconciler(clockMs = { nowMs }, staleHoldTimeoutMs = 1_200L)

        // Rapid consecutive seeks: 10s -> 25s -> 45s
        reconciler.beginSeek(targetMs = 25_000L, preSeekPosMs = 10_000L, songId = "A")
        nowMs += 30L
        reconciler.beginSeek(targetMs = 45_000L, preSeekPosMs = 25_000L, songId = "A")

        // Delayed ACK for earlier seek (25s) must be rejected; latest target (45s) holds
        nowMs += 40L
        assertThat(reconciler.resolvePosition(25_000L, "A", isSeekDiscontinuity = true)).isEqualTo(45_000L)
        assertThat(reconciler.hasPendingSeek).isTrue()

        // Final target converges at 44_900ms
        assertThat(reconciler.resolvePosition(44_900L, "A", isSeekDiscontinuity = true)).isEqualTo(44_900L)
        assertThat(reconciler.hasPendingSeek).isFalse()

        // Backward seek 80s -> 15s ignores stale 80.1s ticks
        reconciler.beginSeek(targetMs = 15_000L, preSeekPosMs = 80_000L, songId = "A")
        nowMs += 50L
        assertThat(reconciler.resolvePosition(80_100L, "A")).isEqualTo(15_000L)

        // Track boundary change clears pending seek immediately
        assertThat(reconciler.resolvePosition(0L, "B")).isEqualTo(0L)
        assertThat(reconciler.hasPendingSeek).isFalse()

        // Stalled/failed seek is strictly bounded by timeout so UI never lies indefinitely
        reconciler.beginSeek(targetMs = 120_000L, preSeekPosMs = 10_000L, songId = "B")
        nowMs += 1_250L
        assertThat(reconciler.resolvePosition(10_500L, "B")).isEqualTo(10_500L)
        assertThat(reconciler.hasPendingSeek).isFalse()
    }
}
