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
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyInt
import org.mockito.ArgumentMatchers.anyBoolean

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidVisualizerControllerTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var controller: AndroidVisualizerController
    private lateinit var mockVisualizer: Visualizer

    private fun configureMockVisualizer(vis: Visualizer) {
        Mockito.`when`(vis.captureSize).thenReturn(128)
        Mockito.lenient().doAnswer { invocation -> null }.`when`(vis).captureSize = anyInt()
        Mockito.`when`(vis.setDataCaptureListener(any(), anyInt(), anyBoolean(), anyBoolean())).thenReturn(Visualizer.SUCCESS)
        Mockito.doNothing().`when`(vis).release()
        // Mock enabled property - use lenient stubbing to avoid issues
        Mockito.lenient().`when`(vis.enabled).thenReturn(true)
        Mockito.lenient().doAnswer { invocation -> null }.`when`(vis).enabled = anyBoolean()
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        mockVisualizer = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(mockVisualizer)
        controller = AndroidVisualizerController(testDispatcher, testDispatcher)
        // Enable sync factory for tests
        controller.useSyncVisualizerFactory = true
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
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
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
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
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
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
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
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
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

    @Test
    fun changingFft_producesChangingBands() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.attach(7)
        ctrl.setPlaying(true)
        val gen = ctrl.getGenerationForTest()
        val sess = ctrl.getSessionForTest()

        // First FFT input: high values in lower bins
        val fft1 = ByteArray(64) { if (it < 16) 120 else 5 }
        ctrl.processAndEmit(fft1, gen, sess)
        testDispatcher.scheduler.advanceUntilIdle()
        val bands1 = ctrl.visualizerState.value.bands.copyOf()

        // Second FFT input: high values in upper bins
        val fft2 = ByteArray(64) { if (it >= 32) 120 else 5 }
        ctrl.processAndEmit(fft2, gen, sess)
        testDispatcher.scheduler.advanceUntilIdle()
        val bands2 = ctrl.visualizerState.value.bands.copyOf()

        assertThat(bands1.contentEquals(bands2)).isFalse()
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }

    @Test
    fun delayedSessionAcquisition_attachesWhenSessionBecomesValid() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        var createdSession = -1
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = { s ->
            createdSession = s
            vis
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }

        // Start with playing true, but session 0 (delayed availability)
        ctrl.setPlaying(true)
        ctrl.attach(0)
        assertThat(ctrl.visualizerState.value.isActive).isFalse()
        assertThat(createdSession).isEqualTo(-1)

        // Delayed valid session arrives
        ctrl.attach(88)
        assertThat(createdSession).isEqualTo(88)
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }

    // === Visualizer Constructor Retry Tests ===

    @Test
    fun extractVisualizerErrorCode_parsesCorrectly() {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)

        // Test standard format from crash log
        var e: RuntimeException = RuntimeException("Cannot initialize Visualizer engine, error: -3")
        assertThat(ctrl.extractVisualizerErrorCode(e)).isEqualTo(-3)

        // Test with closing paren
        e = RuntimeException("Cannot initialize Visualizer engine, error: -3)")
        assertThat(ctrl.extractVisualizerErrorCode(e)).isEqualTo(-3)

        // Test minimal format
        e = RuntimeException("error: -3")
        assertThat(ctrl.extractVisualizerErrorCode(e)).isEqualTo(-3)

        // Test with spaces
        e = RuntimeException("error:  -3  ")
        assertThat(ctrl.extractVisualizerErrorCode(e)).isEqualTo(-3)

        // Test positive error code
        e = RuntimeException("error: 5")
        assertThat(ctrl.extractVisualizerErrorCode(e)).isEqualTo(5)

        // Test no error code
        e = RuntimeException("Some other error")
        assertThat(ctrl.extractVisualizerErrorCode(e)).isEqualTo(Int.MIN_VALUE)

        // Test null message
        val eNullMsg = RuntimeException()
        // Can't set message to null directly, use reflection or just test with empty message
        assertThat(ctrl.extractVisualizerErrorCode(RuntimeException(""))).isEqualTo(Int.MIN_VALUE)

        // Test multiple error: occurrences (should use last)
        e = RuntimeException("error: 1, error: -3")
        assertThat(ctrl.extractVisualizerErrorCode(e)).isEqualTo(-3)

        // Test exact exception from retry test
        val retryException = RuntimeException("Cannot initialize Visualizer engine, error: -3")
        assertThat(ctrl.extractVisualizerErrorCode(retryException)).isEqualTo(-3)
        // Verify it matches our constant (Visualizer.ERROR_INVALID_OPERATION may differ in test env)
        assertThat(ctrl.extractVisualizerErrorCode(retryException)).isEqualTo(-3) // VISUALIZER_ERROR_INVALID_OPERATION
    }

    @Test
    fun visualizerConstructor_succeedsOnFirstAttempt() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 3,
            initialDelayMs = 10L,
            maxDelayMs = 100L
        )

        ctrl.attach(123)
        ctrl.setPlaying(true)
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_retryConfigIsUsed() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        // Verify custom retry config is accepted
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 5,
            initialDelayMs = 100L,
            maxDelayMs = 2000L
        )

        ctrl.attach(123)
        ctrl.setPlaying(true)
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_delayOverrideWorks() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = { vis }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerRetryDelayOverride = { _ -> /* no-op */ }

        ctrl.attach(456)
        ctrl.setPlaying(true)
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_nonRetryableErrorPropagatesImmediately() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        var attemptCount = 0
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = {
            attemptCount++
            throw RuntimeException("Some other error")
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 3,
            initialDelayMs = 1L,
            maxDelayMs = 10L
        )
        ctrl.visualizerRetryDelayOverride = { _ -> /* no-op */ }

        ctrl.attach(111)
        ctrl.setPlaying(true)

        testDispatcher.scheduler.advanceUntilIdle()

        // Should fail immediately without retries
        assertThat(attemptCount).isEqualTo(1)
        assertThat(ctrl.visualizerState.value.isActive).isFalse()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_retriesOnErrorMinus3ThenSucceeds() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        var attemptCount = 0
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = {
            attemptCount++
            if (attemptCount == 1) {
                throw RuntimeException("Cannot initialize Visualizer engine, error: -3")
            }
            vis
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 3,
            initialDelayMs = 1L,
            maxDelayMs = 10L
        )
        ctrl.visualizerRetryDelayOverride = { _ -> /* no-op */ }

        ctrl.attach(222)
        ctrl.setPlaying(true)

        testDispatcher.scheduler.advanceUntilIdle()

        // Should retry once then succeed
        assertThat(attemptCount).isEqualTo(2)
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_exhaustsRetriesOnErrorMinus3_noCrash() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        var attemptCount = 0
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = {
            attemptCount++
            throw RuntimeException("Cannot initialize Visualizer engine, error: -3")
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 3,
            initialDelayMs = 1L,
            maxDelayMs = 10L
        )
        ctrl.visualizerRetryDelayOverride = { _ -> /* no-op */ }

        ctrl.attach(333)
        ctrl.setPlaying(true)

        testDispatcher.scheduler.advanceUntilIdle()

        // All retries exhausted, should not crash, state should be inactive
        assertThat(attemptCount).isEqualTo(3)
        assertThat(ctrl.visualizerState.value.isActive).isFalse()
        assertThat(ctrl.visualizerState.value.bands.all { it == 0f }).isTrue()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_unexpectedRuntimeExceptionNotTreatedAsMinus3() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        var attemptCount = 0
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = {
            attemptCount++
            throw RuntimeException("Unexpected error without error code")
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 3,
            initialDelayMs = 1L,
            maxDelayMs = 10L
        )
        ctrl.visualizerRetryDelayOverride = { _ -> /* no-op */ }

        ctrl.attach(444)
        ctrl.setPlaying(true)

        testDispatcher.scheduler.advanceUntilIdle()

        // Should fail immediately without retries (not treated as -3)
        assertThat(attemptCount).isEqualTo(1)
        assertThat(ctrl.visualizerState.value.isActive).isFalse()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_retryCancelledBySessionChange() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        var attemptCount = 0
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = {
            attemptCount++
            if (attemptCount <= 2) {
                throw RuntimeException("Cannot initialize Visualizer engine, error: -3")
            }
            vis
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 6,
            initialDelayMs = 100L,
            maxDelayMs = 800L
        )
        // Use real delays so we can change session during retry
        ctrl.visualizerRetryDelayOverride = null

        // Start with session 1, playing
        ctrl.attach(1)
        ctrl.setPlaying(true)

        // Immediately change session to 2 - this should cancel the retry for session 1
        ctrl.attach(2)
        ctrl.setPlaying(true)

        testDispatcher.scheduler.advanceUntilIdle()

        // Should not have completed all retries for session 1
        // Session 2 should succeed immediately
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }

    @Test
    fun visualizerConstructor_releaseAfterExhaustedRetries_resetsState() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        var attemptCount = 0
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = {
            attemptCount++
            throw RuntimeException("Cannot initialize Visualizer engine, error: -3")
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }
        ctrl.visualizerConstructorRetryConfig = AndroidVisualizerController.VisualizerConstructorRetryConfig(
            maxRetries = 6,
            initialDelayMs = 1L,
            maxDelayMs = 10L
        )
        ctrl.visualizerRetryDelayOverride = { _ -> /* no-op */ }

        ctrl.attach(555)
        ctrl.setPlaying(true)

        // After retries exhausted, state should be inactive
        testDispatcher.scheduler.advanceUntilIdle()
        assertThat(attemptCount).isEqualTo(6)
        assertThat(ctrl.visualizerState.value.isActive).isFalse()

        // Release should be safe and keep state inactive
        ctrl.release()
        assertThat(ctrl.visualizerState.value.isActive).isFalse()
    }

    @Test
    fun visualizerConstructor_noDuplicateInstancesCreated() = runTest(testDispatcher) {
        val ctrl = AndroidVisualizerController(testDispatcher, testDispatcher)
        val vis = Mockito.mock(Visualizer::class.java)
        configureMockVisualizer(vis)
        var createCount = 0
        ctrl.useSyncVisualizerFactory = true
        ctrl.visualizerFactory = {
            createCount++
            vis
        }
        ctrl.captureSizeProvider = { 128 }
        ctrl.maxCaptureRateProvider = { 20000 }

        ctrl.attach(666)
        ctrl.setPlaying(true)
        // Call attach again with same session - should not recreate
        ctrl.attach(666)
        ctrl.setPlaying(true)

        assertThat(createCount).isEqualTo(1)
        assertThat(ctrl.visualizerState.value.isActive).isTrue()
        ctrl.release()
    }
}
