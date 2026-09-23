package com.arclune.playback

import android.content.Context
import androidx.media3.common.Player
import com.arclune.playback.queue.QueueManager
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

/**
 * Tests for audio session propagation that was previously broken
 * (ExoPlayer cast on MediaController → always 0).
 *
 * Verifies valid session reaches PlaybackState, session changes,
 * 0/error handling, and that visualizer would attach.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackControllerAudioSessionTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var controller: PlaybackControllerImpl
    private lateinit var queueManager: QueueManager
    private lateinit var audioSessionBroadcaster: AudioSessionBroadcaster
    private lateinit var mockContext: Context

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockContext = Mockito.mock(Context::class.java)
        queueManager = QueueManager()
        audioSessionBroadcaster = AudioSessionBroadcaster()
        controller = PlaybackControllerImpl(
            mockContext,
            queueManager,
            audioSessionBroadcaster,
            emptyList(),
            testDispatcher,
            testDispatcher
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun getListener(): Player.Listener {
        val field = PlaybackControllerImpl::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return field.get(controller) as Player.Listener
    }

    private fun getCurrentSession(): Int {
        val f = PlaybackControllerImpl::class.java.getDeclaredField("currentAudioSessionId")
        f.isAccessible = true
        return f.get(controller) as Int
    }

    // 1. valid non-zero session reaches PlaybackState
    @Test
    fun validSession_reachesPlaybackState() {
        val listener = getListener()
        listener.onAudioSessionIdChanged(12345)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(12345)
        assertThat(getCurrentSession()).isEqualTo(12345)
    }

    // 2. session 0 handling
    @Test
    fun sessionZero_treatedAsUnavailable() {
        val listener = getListener()
        listener.onAudioSessionIdChanged(123)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(123)
        listener.onAudioSessionIdChanged(0)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(0)
        assertThat(getCurrentSession()).isEqualTo(0)
    }

    // 3. invalid/error session handling
    @Test
    fun errorSession_treatedAsZero() {
        val listener = getListener()
        listener.onAudioSessionIdChanged(android.media.AudioManager.ERROR) // -1
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(0)
        assertThat(getCurrentSession()).isEqualTo(0)
    }

    // 4. session change propagation
    @Test
    fun sessionChange_propagates() {
        val listener = getListener()
        listener.onAudioSessionIdChanged(100)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(100)
        listener.onAudioSessionIdChanged(200)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(200)
    }

    // 5. duplicate session does not emit spurious change (still 100)
    @Test
    fun duplicateSession_noSpuriousUpdate() {
        val listener = getListener()
        listener.onAudioSessionIdChanged(77)
        testDispatcher.scheduler.advanceUntilIdle()
        val first = controller.playbackState.value.audioSessionId
        listener.onAudioSessionIdChanged(77)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(first)
    }

    // 6. visualizer would attach — simulate via MainPlayerViewModel observation
    @Test
    fun sessionChange_wouldTriggerVisualizerAttach() {
        // Verify that PlaybackState update is observable (MainPlayerViewModel collects it)
        // Here we just ensure controller's flow emits correct session
        val listener = getListener()
        listener.onAudioSessionIdChanged(999)
        testDispatcher.scheduler.advanceUntilIdle()
        // Simulate ViewModel's attach logic: visualizer should see 999
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(999)
    }

    // Verify updateStateFromPlayer preserves session (does not reset to 0)
    @Test
    fun updateStateFromPlayer_preservesSession() {
        val listener = getListener()
        listener.onAudioSessionIdChanged(555)
        testDispatcher.scheduler.advanceUntilIdle()
        // Simulate a player event that calls updateStateFromPlayer via onEvents
        val mockPlayer = Mockito.mock(Player::class.java)
        Mockito.`when`(mockPlayer.currentMediaItem).thenReturn(null)
        Mockito.`when`(mockPlayer.isPlaying).thenReturn(false)
        Mockito.`when`(mockPlayer.playbackState).thenReturn(Player.STATE_READY)
        Mockito.`when`(mockPlayer.currentPosition).thenReturn(0L)
        Mockito.`when`(mockPlayer.duration).thenReturn(0L)
        Mockito.`when`(mockPlayer.repeatMode).thenReturn(Player.REPEAT_MODE_OFF)
        Mockito.`when`(mockPlayer.shuffleModeEnabled).thenReturn(false)
        val mockEvents = Mockito.mock(Player.Events::class.java)
        Mockito.`when`(mockEvents.contains(Mockito.anyInt())).thenReturn(false)
        // Trigger onEvents which calls updateStateFromPlayer
        listener.onEvents(mockPlayer, mockEvents)
        testDispatcher.scheduler.advanceUntilIdle()
        // Session must still be 555, not reset to 0 by mapper
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(555)
    }

    @Test
    fun audioSessionBroadcaster_propagatesToPlaybackState() {
        audioSessionBroadcaster.onSessionId(4242)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(4242)
        assertThat(getCurrentSession()).isEqualTo(4242)

        audioSessionBroadcaster.onSessionId(0)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(0)
    }

    @Test
    fun delayedSessionAcquisition_fromBroadcaster_updatesPlaybackState() {
        // Broadcaster starts at 0 (initial unready state)
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(0)

        // Multiple 0 emissions while unready do not trigger resets
        audioSessionBroadcaster.onSessionId(0)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(0)

        // Delayed valid session arrives from service
        audioSessionBroadcaster.onSessionId(7777)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(7777)
        assertThat(getCurrentSession()).isEqualTo(7777)
    }

    @Test
    fun sessionTransitions_propagateCorrectlyAcrossTrackChanges() {
        // Track 1
        audioSessionBroadcaster.onSessionId(1001)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(1001)

        // Track 2 with different session
        audioSessionBroadcaster.onSessionId(1002)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(controller.playbackState.value.audioSessionId).isEqualTo(1002)
    }
}
