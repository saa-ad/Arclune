package com.arclune.data.visualizer

import android.media.audiofx.Visualizer
import com.arclune.domain.visualizer.VisualizerState
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidVisualizerControllerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var controller: AndroidVisualizerController
    private lateinit var mockVisualizer: Visualizer

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockVisualizer = Mockito.mock(Visualizer::class.java)
        controller = AndroidVisualizerController(testDispatcher, testDispatcher)
        // Inject factory that returns mock, avoid real Visualizer creation
        controller.visualizerFactory = { mockVisualizer }
        controller.captureSizeProvider = { 128 }
        controller.maxCaptureRateProvider = { 20000 }
    }

    @After
    fun tearDown() {
        controller.release()
        Dispatchers.resetMain()
    }

    // 11. lifecycle/release behavior through mocks/fakes

    @Test
    fun attach_validSession_createsVisualizerAndActive() {
        controller.attach(123)
        controller.setPlaying(true)
        assertThat(controller.visualizerState.value.isActive).isTrue()
    }

    @Test
    fun attach_sameSession_doesNotRecreate() {
        var createCount = 0
        controller.visualizerFactory = {
            createCount++
            mockVisualizer
        }
        controller.attach(10)
        controller.setPlaying(true)
        val first = createCount
        controller.attach(10)
        assertThat(createCount).isEqualTo(first)
    }

    @Test
    fun attach_differentSession_releasesOldAndCreatesNew() {
        var releaseCalled = false
        val first = Mockito.mock(Visualizer::class.java)
        Mockito.doAnswer { releaseCalled = true; null }.`when`(first).release()
        val second = Mockito.mock(Visualizer::class.java)
        var call = 0
        controller.visualizerFactory = {
            call++
            if (call == 1) first else second
        }
        controller.attach(1)
        controller.setPlaying(true)
        controller.attach(2)
        assertThat(releaseCalled).isTrue()
        // After attach(2) with isPlaying true, should be active (second created)
        assertThat(controller.visualizerState.value.isActive).isTrue()
    }

    @Test
    fun release_cleansUpAndResetsState() {
        controller.attach(42)
        controller.setPlaying(true)
        controller.release()
        assertThat(controller.visualizerState.value.isActive).isFalse()
        assertThat(controller.visualizerState.value.bands.all { it == 0f }).isTrue()
    }

    @Test
    fun release_multipleTimes_safe() {
        controller.release()
        controller.release()
        assertThat(controller.visualizerState.value.isActive).isFalse()
    }

    // 12. unavailable visualizer behavior

    @Test
    fun attach_factoryThrows_gracefulFallbackInactive() {
        controller.visualizerFactory = { throw RuntimeException("unsupported") }
        controller.attach(123)
        controller.setPlaying(true)
        assertThat(controller.visualizerState.value.isActive).isFalse()
        assertThat(controller.visualizerState.value.bands.all { it == 0f }).isTrue()
    }

    @Test
    fun attach_captureSizeThrows_fallback() {
        controller.captureSizeProvider = { throw RuntimeException("capture fail") }
        controller.visualizerFactory = { mockVisualizer }
        controller.attach(99)
        controller.setPlaying(true)
        assertThat(controller.visualizerState.value.isActive).isFalse()
    }

    // 13. no-audio-session behavior

    @Test
    fun attach_zeroSession_inactiveAndNoVisualizer() {
        var created = false
        controller.visualizerFactory = { created = true; mockVisualizer }
        controller.attach(0)
        controller.setPlaying(true)
        assertThat(controller.visualizerState.value.isActive).isFalse()
        assertThat(created).isFalse()
    }

    @Test
    fun attach_errorSession_inactive() {
        controller.attach(android.media.AudioManager.ERROR) // -1
        controller.setPlaying(true)
        assertThat(controller.visualizerState.value.isActive).isFalse()
    }

    // 10. state updates + 11. pause/resume

    @Test
    fun setPlaying_false_decaysToInactive() = runTest(testDispatcher) {
        // Need to use testScope with controller's dispatcher being testDispatcher
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.attach(5)
        ctrl.setPlaying(true)
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.setPlaying(false)
        // Allow decay job to run a few steps
        advanceTimeBy(300)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(ctrl.visualizerState.value.isActive).isFalse()
        ctrl.release()
    }

    @Test
    fun setPlaying_true_afterPause_reattaches() {
        controller.attach(77)
        controller.setPlaying(false)
        assertThat(controller.visualizerState.value.isActive).isFalse()
        controller.setPlaying(true)
        assertThat(controller.visualizerState.value.isActive).isTrue()
    }

    @Test
    fun attach_pausedSession_remainsInactiveUntilPlaying() {
        controller.attach(55)
        // isPlaying default false
        assertThat(controller.visualizerState.value.isActive).isFalse()
        controller.setPlaying(true)
        assertThat(controller.visualizerState.value.isActive).isTrue()
    }

    // Additional: no leak on release after attach
    @Test
    fun lifecycle_songChange_releasesOld() {
        val vis1 = Mockito.mock(Visualizer::class.java)
        val vis2 = Mockito.mock(Visualizer::class.java)
        var idx = 0
        controller.visualizerFactory = { if (idx++ == 0) vis1 else vis2 }
        controller.attach(1)
        controller.setPlaying(true)
        controller.attach(2)
        Mockito.verify(vis1).release()
    }

    // Stale FFT guards

    @Test
    fun staleFft_afterRelease_isIgnored() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.attach(10)
        ctrl.setPlaying(true)
        val gen = ctrl.getGenerationForTest()
        val sess = ctrl.getSessionForTest()
        val fft = ByteArray(64) { 100 }
        // Release invalidates generation
        ctrl.release()
        ctrl.processAndEmit(fft, gen, sess)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(ctrl.visualizerState.value.isActive).isFalse()
        assertThat(ctrl.visualizerState.value.bands.all { it == 0f }).isTrue()
    }

    @Test
    fun staleFft_afterSessionChange_isIgnored() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.attach(1)
        ctrl.setPlaying(true)
        val gen1 = ctrl.getGenerationForTest()
        val sess1 = ctrl.getSessionForTest()
        val fft = ByteArray(64) { 100 }
        // Change session — generation increments
        ctrl.attach(2)
        ctrl.setPlaying(true)
        // Old callback with old gen/sess must be ignored
        ctrl.processAndEmit(fft, gen1, sess1)
        testDispatcher.scheduler.advanceUntilIdle()
        // State should remain from new session (initial zeros, isActive true, not stale bands)
        // Stale bands would be smoothed from previous, but should stay active with new session's initial state
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        // The stale process should not have overwritten with old bands; we verify by checking that bands are still initial zeros (since new session hasn't processed)
        // After stale ignored, bands remain as initial 0s, not the processed stale value
        assertThat(ctrl.visualizerState.value.bands.all { it == 0f }).isTrue()
        ctrl.release()
    }

    @Test
    fun currentSessionFft_stillWorks() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.attach(5)
        ctrl.setPlaying(true)
        val gen = ctrl.getGenerationForTest()
        val sess = ctrl.getSessionForTest()
        val fft = ByteArray(64) { 100 }
        ctrl.processAndEmit(fft, gen, sess)
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        assertThat(ctrl.visualizerState.value.bands.any { it > 0f }).isTrue()
        ctrl.release()
    }
}
