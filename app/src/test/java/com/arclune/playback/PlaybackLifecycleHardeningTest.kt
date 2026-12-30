package com.arclune.playback

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.queue.QueueManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

/**
 * Phase 1.2 (Playback & MediaSession lifecycle hardening) regression tests.
 *
 * Each test pins a user-visible reliability property of the controller's
 * lifecycle handling — never implementation trivia:
 *  - a poison queue cannot loop error recovery forever (battery/log drain);
 *  - commands on a dead controller never crash and release the stale
 *    reference so the next command reconnects;
 *  - a play tap during a service outage never crashes the process;
 *  - repeat mode survives service recreation like shuffle does.
 */
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackLifecycleHardeningTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var mockContext: Context
    private lateinit var queueManager: QueueManager
    private lateinit var broadcaster: AudioSessionBroadcaster
    private lateinit var controller: PlaybackControllerImpl

    private fun song(id: String) = Song(
        id = MediaId(id),
        title = "Title $id",
        artist = "Artist",
        album = "Album",
        durationMs = 180000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    @Before
    fun setUp() {
        mockContext = Mockito.mock(Context::class.java)
        queueManager = QueueManager()
        broadcaster = AudioSessionBroadcaster()
        controller = PlaybackControllerImpl(
            mockContext,
            queueManager,
            broadcaster,
            emptyList(),
            testDispatcher,
            testDispatcher
        )
    }

    private fun controllerField(): java.lang.reflect.Field =
        PlaybackControllerImpl::class.java.getDeclaredField("mediaController")
            .apply { isAccessible = true }

    private fun injectController(mock: MediaController) {
        controllerField().set(controller, mock)
    }

    private fun playerListener(): Player.Listener {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        return field.get(controller) as Player.Listener
    }

    private fun playbackError(): PlaybackException =
        PlaybackException(
            "source error",
            null,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED
        )

    @Test
    fun errorRecovery_stopsAutoAdvanceAfterConsecutiveErrors() {
        val mockController = Mockito.mock(MediaController::class.java)
        whenever(mockController.hasNextMediaItem()).thenReturn(true)
        injectController(mockController)

        repeat(5) { playerListener().onPlayerError(playbackError()) }

        // Bounded: exactly MAX skips, then the loop gives up instead of
        // driving seek/prepare/play at error rate forever.
        Mockito.verify(mockController, Mockito.times(3)).seekToNextMediaItem()
        // Playback state settles stopped rather than flapping.
        assertThat(controller.playbackState.value.isPlaying).isFalse()
    }

    @Test
    fun errorRecovery_resetsBudgetOnSuccessfulTransition() {
        val mockController = Mockito.mock(MediaController::class.java)
        whenever(mockController.hasNextMediaItem()).thenReturn(true)
        whenever(mockController.playbackState).thenReturn(Player.STATE_READY)
        injectController(mockController)
        val listener = playerListener()

        repeat(2) { listener.onPlayerError(playbackError()) }
        // A transition that reaches STATE_READY ends the error streak…
        val readyEvents = Player.Events(
            androidx.media3.common.FlagSet.Builder()
                .add(Player.EVENT_MEDIA_ITEM_TRANSITION)
                .add(Player.EVENT_PLAYBACK_STATE_CHANGED)
                .build()
        )
        listener.onEvents(mockController, readyEvents)
        repeat(2) { listener.onPlayerError(playbackError()) }

        // …so 2 + 2 errors stay within budget: 4 recoveries, no give-up.
        Mockito.verify(mockController, Mockito.times(4)).seekToNextMediaItem()
    }

    @Test
    fun errorRecovery_bareTransitionWithoutReady_doesNotResetBudget() {
        val mockController = Mockito.mock(MediaController::class.java)
        whenever(mockController.hasNextMediaItem()).thenReturn(true)
        injectController(mockController)
        val listener = playerListener()

        repeat(2) { listener.onPlayerError(playbackError()) }
        // Bare EVENT_MEDIA_ITEM_TRANSITION before reaching STATE_READY must NOT reset budget.
        listener.onEvents(mockController, transitionEvents())
        repeat(3) { listener.onPlayerError(playbackError()) }

        Mockito.verify(mockController, Mockito.times(3)).seekToNextMediaItem()
    }

    @Test
    fun staleController_commandsNeverCrashAndInvalidate() {
        val dead = Mockito.mock(MediaController::class.java)
        Mockito.doThrow(RuntimeException("dead binder")).`when`(dead).pause()
        injectController(dead)

        // Must not throw (previously crashed the process from a
        // SupervisorJob fire-and-forget launch).
        controller.pause()

        // Stale reference dropped so the next command reconnects cleanly.
        assertThat(controllerField().get(controller)).isNull()
    }

    @Test
    fun sessionDisconnect_invalidatesCachedController() {
        val mockController = Mockito.mock(MediaController::class.java)
        injectController(mockController)

        val field = PlaybackControllerImpl::class.java
            .getDeclaredField("controllerListener")
        field.isAccessible = true
        val listener = field.get(controller) as MediaController.Listener
        listener.onDisconnected(mockController)

        assertThat(controllerField().get(controller)).isNull()
    }

    @Test
    fun shouldRestorePlaybackQueue_matchesServiceRecreationShape() {
        // Empty process: nothing to restore.
        assertThat(controller.shouldRestorePlaybackQueue(0)).isFalse()

        queueManager.setQueue(listOf(song("a"), song("b")), 0)
        // Fresh empty player + surviving queue: restore.
        assertThat(controller.shouldRestorePlaybackQueue(0)).isTrue()
        // Player already populated: leave it alone.
        assertThat(controller.shouldRestorePlaybackQueue(2)).isFalse()
    }

    @Test
    fun playRequestFailure_neverThrowsToCallers() = runTest {
        val failing = object : PlaybackController {
            override val playbackState =
                kotlinx.coroutines.flow.MutableStateFlow(com.arclune.domain.model.PlaybackState())
            override suspend fun play(song: Song): Unit =
                throw RuntimeException("service unavailable")

            override suspend fun playQueue(songs: List<Song>, startIndex: Int): Unit =
                throw RuntimeException("service unavailable")

            override fun pause() {}
            override fun resume() {}
            override fun seekTo(positionMs: Long) {}
            override fun skipNext() {}
            override fun skipPrevious() {}
            override fun toggleShuffle() {}
            override fun cycleRepeatMode() {}
        }

        // Previously crashed viewModelScope callers on a routine tap during
        // a service outage; now logged and swallowed at this boundary.
        PlaySongUseCase(failing)(song("x"), listOf(song("x")))
    }

    @Test
    fun repeatMode_persistedWhenCycled() {
        val prefs = Mockito.mock(SharedPreferences::class.java)
        val editor = Mockito.mock(SharedPreferences.Editor::class.java)
        whenever(mockContext.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.edit()).thenReturn(editor)
        whenever(editor.putInt(any(), any())).thenReturn(editor)
        // Rebuild: the controller under test was constructed before stubbing.
        controller = PlaybackControllerImpl(
            mockContext,
            queueManager,
            broadcaster,
            emptyList(),
            testDispatcher,
            testDispatcher
        )

        val mockController = Mockito.mock(MediaController::class.java)
        whenever(mockController.repeatMode).thenReturn(Player.REPEAT_MODE_OFF)
        injectController(mockController)

        controller.cycleRepeatMode()

        Mockito.verify(mockController).repeatMode = Player.REPEAT_MODE_ALL
        Mockito.verify(editor).putInt("repeat_mode", Player.REPEAT_MODE_ALL)
    }

    private fun transitionEvents(): Player.Events {
        val events = Mockito.mock(Player.Events::class.java)
        whenever(events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)).thenReturn(true)
        return events
    }
}
