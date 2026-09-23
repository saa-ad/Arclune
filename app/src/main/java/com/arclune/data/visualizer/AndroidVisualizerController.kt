package com.arclune.data.visualizer

import android.media.audiofx.Visualizer
import android.util.Log
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Android implementation of [VisualizerController] using `android.media.audiofx.Visualizer`.
 *
 * - Attaches to the active ExoPlayer audio session (not microphone).
 * - Consumes FFT via `OnDataCaptureListener` (or fallback polling if listener unsupported).
 * - Converts via [FftProcessor] with smoothing/normalization, avoids allocations where possible.
 * - Lifecycle: one instance per session, released on session 0, pause, or [release].
 * - No RECORD_AUDIO required for session != 0; graceful fallback on failure/unsupported devices.
 */
private const val TAG = "AndroidVisualizer"

// Retry configuration for Visualizer constructor failures (ERROR_INVALID_OPERATION = -3)
private const val MAX_VISUALIZER_CONSTRUCTOR_RETRIES = 6
private const val INITIAL_RETRY_DELAY_MS = 50L
private const val MAX_RETRY_DELAY_MS = 800L

// Visualizer.ERROR_INVALID_OPERATION is -3 on Android devices, but android.jar stubs may differ.
// Use explicit constant to ensure consistency across test and production.
private const val VISUALIZER_ERROR_INVALID_OPERATION = -3

@Singleton
class AndroidVisualizerController @Inject constructor(
    @Dispatcher(ArcluneDispatchers.Main) private val mainDispatcher: CoroutineDispatcher,
    @Dispatcher(ArcluneDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher
) : VisualizerController {

    private val scope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val _visualizerState = MutableStateFlow(VisualizerState())
    override val visualizerState: StateFlow<VisualizerState> = _visualizerState.asStateFlow()

    private var visualizer: Visualizer? = null
    private var currentSessionId: Int = 0
    private var isPlaying: Boolean = false
    private var decayJob: Job? = null
    private var previousBands: FloatArray? = null
    private var visualizerGeneration: Int = 0

    // Test hooks — override in JVM tests to avoid real Visualizer
    internal var visualizerFactory: (Int) -> Visualizer = { sessionId -> Visualizer(sessionId) }
    internal var captureSizeProvider: (Visualizer) -> Int = { vis ->
        try {
            val range = Visualizer.getCaptureSizeRange()
            // Use MINIMUM capture size for maximum device compatibility (fixes ERROR_INVALID_OPERATION on Samsung)
            range[0]
        } catch (_: Exception) {
            128
        }
    }
    internal var maxCaptureRateProvider: () -> Int = {
        try {
            Visualizer.getMaxCaptureRate()
        } catch (_: Exception) {
            20000 // 20 Hz fallback
        }
    }
    // Retry configuration for constructor failures (test hook)
    internal var visualizerConstructorRetryConfig: VisualizerConstructorRetryConfig = VisualizerConstructorRetryConfig()
    // Test hook to control whether visualizerFactory runs synchronously or uses retry logic
    internal var useSyncVisualizerFactory: Boolean = false
    // Test hook to override delay for testing retry logic
    internal var visualizerRetryDelayOverride: ((Long) -> Unit)? = null

    /**
     * Extracts the Visualizer error code from a RuntimeException message.
     * Handles various message formats like:
     * - "Cannot initialize Visualizer engine, error: -3"
     * - "Cannot initialize Visualizer engine, error: -3)"
     * - "error: -3"
     * Returns Int.MIN_VALUE if parsing fails.
     */
    internal fun extractVisualizerErrorCode(e: RuntimeException): Int {
        val msg = e.message ?: ""
        // Find the last occurrence of "error:" and extract the number after it
        val errorIndex = msg.lastIndexOf("error:")
        if (errorIndex == -1) return Int.MIN_VALUE
        val afterError = msg.substring(errorIndex + 6).trim() // "error:" is 6 chars
        // Extract leading integer (handles "-3", "-3)", " -3", etc.)
        val match = Regex("^-?\\d+").find(afterError)
        return match?.value?.toIntOrNull() ?: Int.MIN_VALUE
    }

    private val fftListener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
            // Not used — FFT only
            Log.v(TAG, "onWaveFormDataCapture called (ignored)")
        }

        override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
            Log.v(TAG, "onFftDataCapture called: isPlaying=$isPlaying, fftSize=${fft?.size}, samplingRate=$samplingRate, generation=$visualizerGeneration, session=$currentSessionId")
            if (!isPlaying) {
                Log.v(TAG, "onFftDataCapture: not playing, ignoring")
                return
            }
            if (fft == null) {
                Log.v(TAG, "onFftDataCapture: fft is null, ignoring")
                return
            }
            // Native Visualizer buffer is ephemeral and only valid during callback; copy before coroutine dispatch
            val fftCopy = fft.copyOf()
            val capturedGeneration = visualizerGeneration
            val capturedSession = currentSessionId
            // Offload DSP to Default to avoid UI jank
            scope.launch(defaultDispatcher) {
                processAndEmit(fftCopy, capturedGeneration, capturedSession)
            }
        }
    }

    internal suspend fun processAndEmit(
        fft: ByteArray,
        capturedGeneration: Int = visualizerGeneration,
        capturedSession: Int = currentSessionId
    ) = withContext(defaultDispatcher) {
        // Guard: stale callback after release/session change must not emit
        if (capturedGeneration != visualizerGeneration) {
            Log.v(TAG, "processAndEmit: stale generation (captured=$capturedGeneration, current=$visualizerGeneration), ignoring")
            return@withContext
        }
        if (capturedSession != currentSessionId) {
            Log.v(TAG, "processAndEmit: stale session (captured=$capturedSession, current=$currentSessionId), ignoring")
            return@withContext
        }
        if (!isPlaying) {
            Log.v(TAG, "processAndEmit: not playing, ignoring")
            return@withContext
        }
        Log.v(TAG, "processAndEmit: processing FFT (size=${fft.size})")
        val smoothed = FftProcessor.process(fft, previousBands, VisualizerState.DEFAULT_BANDS)
        // Double-check after processing in case session changed during DSP
        if (capturedGeneration != visualizerGeneration) {
            Log.v(TAG, "processAndEmit: stale generation after DSP, ignoring")
            return@withContext
        }
        if (capturedSession != currentSessionId) {
            Log.v(TAG, "processAndEmit: stale session after DSP, ignoring")
            return@withContext
        }
        previousBands = smoothed
        _visualizerState.value = VisualizerState(bands = smoothed, isActive = true)
        Log.v(TAG, "processAndEmit: state updated, bands[0]=${smoothed[0]}, active=true")
    }

    // Test hook to simulate stale FFT after release/session change
    internal fun getGenerationForTest(): Int = visualizerGeneration
    internal fun getSessionForTest(): Int = currentSessionId

    /**
     * Configuration for Visualizer constructor retry behavior.
     * Used to make retry logic testable.
     */
    internal data class VisualizerConstructorRetryConfig(
        val maxRetries: Int = MAX_VISUALIZER_CONSTRUCTOR_RETRIES,
        val initialDelayMs: Long = INITIAL_RETRY_DELAY_MS,
        val maxDelayMs: Long = MAX_RETRY_DELAY_MS
    )

    /**
     * Attempts to create a Visualizer with retry-on-constructor-failure logic.
     * Retries on ERROR_INVALID_OPERATION (-3) which typically means the AudioTrack
     * for the session is not yet active. Uses exponential backoff.
     */
    private suspend fun createVisualizerWithRetry(
        sessionId: Int,
        retryConfig: VisualizerConstructorRetryConfig,
        capturedGeneration: Int
    ): Visualizer? {
        var attempt = 0
        var delayMs = retryConfig.initialDelayMs
        var lastException: Exception? = null

        while (attempt < retryConfig.maxRetries) {
            attempt++
            Log.d(TAG, "Visualizer creation attempt $attempt/${retryConfig.maxRetries} for session $sessionId")

            // Check for cancellation (session change, release, etc.) before each attempt
            if (capturedGeneration != visualizerGeneration) {
                Log.d(TAG, "Visualizer creation cancelled: generation changed (captured=$capturedGeneration, current=$visualizerGeneration)")
                return null
            }
            if (currentSessionId != sessionId) {
                Log.d(TAG, "Visualizer creation cancelled: session changed (expected=$sessionId, current=$currentSessionId)")
                return null
            }
            if (!isPlaying) {
                Log.d(TAG, "Visualizer creation cancelled: no longer playing")
                return null
            }
            if (!scope.isActive) {
                Log.d(TAG, "Visualizer creation cancelled: scope not active")
                return null
            }

            try {
                val vis = visualizerFactory(sessionId)
                Log.d(TAG, "Visualizer constructor succeeded for session $sessionId on attempt $attempt")
                return vis
            } catch (e: Exception) {
                lastException = e
                val errorCode = when (e) {
                    is RuntimeException -> extractVisualizerErrorCode(e)
                    else -> Int.MIN_VALUE
                }

                // Only retry on ERROR_INVALID_OPERATION (-3) which indicates AudioTrack not ready
                if (errorCode != VISUALIZER_ERROR_INVALID_OPERATION) {
                    Log.w(TAG, "Visualizer constructor failed with non-retryable error (code=$errorCode): ${e.message}", e)
                    // Non-retryable error: return null to signal failure without throwing
                    return null
                }

                Log.w(TAG, "Visualizer constructor failed with ERROR_INVALID_OPERATION (-3); AudioTrack may not be active yet; retrying in ${delayMs}ms (attempt $attempt/${retryConfig.maxRetries})", e)

                if (attempt < retryConfig.maxRetries) {
                    try {
                        // Test hook: allow overriding delay for synchronous testing
                        visualizerRetryDelayOverride?.invoke(delayMs)
                            ?: delay(delayMs)
                    } catch (_: Exception) {
                        // Delay cancelled, exit retry loop
                        return null
                    }
                    // Exponential backoff, capped at maxDelayMs
                    delayMs = (delayMs * 2).coerceAtMost(retryConfig.maxDelayMs)
                }
            }
        }

        // All retries exhausted - return null instead of throwing to avoid crashing
        Log.e(TAG, "Visualizer creation failed after ${retryConfig.maxRetries} attempts for session $sessionId", lastException)
        return null
    }

    override fun attach(sessionId: Int) {
        Log.d(TAG, "attach START sessionId=$sessionId, currentSessionId=$currentSessionId, isPlaying=$isPlaying, hasVisualizer=${visualizer != null}, generation=$visualizerGeneration")
        if (sessionId == currentSessionId) {
            // Same session — just ensure playing state applied
            Log.d(TAG, "attach: same session, applying playing state")
            applyPlayingState()
            Log.d(TAG, "attach END (same session)")
            return
        }
        Log.d(TAG, "attach: different session, releasing old visualizer")
        releaseVisualizer()
        currentSessionId = sessionId
        if (sessionId == 0 || sessionId == android.media.AudioManager.ERROR) {
            // No active session — neutral state
            Log.d(TAG, "attach: sessionId is 0/ERROR, setting inactive")
            previousBands = null
            _visualizerState.value = VisualizerState(isActive = false)
            Log.d(TAG, "attach END (no session)")
            return
        }
        if (!isPlaying) {
            // Session ready but paused — don't enable yet, show idle
            Log.d(TAG, "attach: session valid but not playing, setting idle")
            _visualizerState.value = VisualizerState(isActive = false)
            Log.d(TAG, "attach END (not playing)")
            return
        }
        Log.d(TAG, "attach: session valid and playing, creating visualizer")
        tryCreateVisualizer(sessionId)
        Log.d(TAG, "attach END (visualizer created)")
    }

    override fun setPlaying(isPlaying: Boolean) {
        Log.d(TAG, "setPlaying START isPlaying=$isPlaying, currentSessionId=$currentSessionId, hasVisualizer=${visualizer != null}, currentIsPlaying=${this.isPlaying}, generation=$visualizerGeneration")
        if (this.isPlaying == isPlaying) {
            Log.d(TAG, "setPlaying: no change, returning early")
            return
        }
        this.isPlaying = isPlaying
        if (isPlaying) {
            Log.d(TAG, "setPlaying: transitioning to PLAYING")
            decayJob?.cancel()
            decayJob = null
            if (currentSessionId != 0 && currentSessionId != android.media.AudioManager.ERROR && visualizer == null) {
                Log.d(TAG, "setPlaying: no visualizer yet, creating one")
                tryCreateVisualizer(currentSessionId)
            } else {
                Log.d(TAG, "setPlaying: visualizer exists, applying playing state")
                applyPlayingState()
            }
        } else {
            Log.d(TAG, "setPlaying: transitioning to PAUSED")
            // Pause → disable capture and decay to zero
            applyPlayingState()
            startDecay()
        }
        Log.d(TAG, "setPlaying END")
    }

    private fun tryCreateVisualizer(sessionId: Int) {
        Log.d(TAG, "tryCreateVisualizer START for sessionId: $sessionId")

        // Test hook: allow synchronous factory for tests that don't want to deal with coroutines
        if (useSyncVisualizerFactory) {
            var vis: Visualizer? = null
            try {
                // Step 1: Create Visualizer instance with retry for ERROR_INVALID_OPERATION (-3)
                var attempt = 0
                var delayMs = visualizerConstructorRetryConfig.initialDelayMs
                var lastException: Exception? = null

                while (attempt < visualizerConstructorRetryConfig.maxRetries) {
                    attempt++
                    Log.d(TAG, "Visualizer creation attempt $attempt/${visualizerConstructorRetryConfig.maxRetries} for session $sessionId [sync test mode]")

                    try {
                        Log.d(TAG, "Step 1: Creating Visualizer(sessionId=$sessionId)")
                        vis = visualizerFactory(sessionId)
                        Log.d(TAG, "Step 1 OK: Visualizer created")
                        break // Success, exit retry loop
                    } catch (e: Exception) {
                        lastException = e
                        val errorCode = when (e) {
                            is RuntimeException -> extractVisualizerErrorCode(e)
                            else -> Int.MIN_VALUE
                        }

                        // Only retry on ERROR_INVALID_OPERATION (-3)
                        if (errorCode != VISUALIZER_ERROR_INVALID_OPERATION) {
                            Log.w(TAG, "Visualizer constructor failed with non-retryable error (code=$errorCode): ${e.message}", e)
                            throw e
                        }

                        Log.w(TAG, "Visualizer constructor failed with ERROR_INVALID_OPERATION (-3); AudioTrack may not be active yet; retrying in ${delayMs}ms (attempt $attempt/${visualizerConstructorRetryConfig.maxRetries})", e)

                        if (attempt < visualizerConstructorRetryConfig.maxRetries) {
                            try {
                                // Test hook: allow overriding delay for synchronous testing
                                visualizerRetryDelayOverride?.invoke(delayMs)
                            } catch (_: Exception) {
                                // Delay cancelled, exit retry loop
                                visualizer = null
                                _visualizerState.value = VisualizerState(isActive = false)
                                return
                            }
                            delayMs = (delayMs * 2).coerceAtMost(visualizerConstructorRetryConfig.maxDelayMs)
                        }
                    }
                }

                if (vis == null) {
                    // All retries exhausted
                    Log.e(TAG, "Visualizer creation failed after ${visualizerConstructorRetryConfig.maxRetries} attempts for session $sessionId", lastException)
                    visualizer = null
                    _visualizerState.value = VisualizerState(isActive = false)
                    return
                }

                // Step 2: Get and set capture size using provider (testable, conservative default)
                Log.d(TAG, "Step 2: Getting capture size via provider")
                val captureSize = captureSizeProvider(vis)
                Log.d(TAG, "Step 2 OK: captureSize = $captureSize (using minimum for compatibility)")
                vis.captureSize = captureSize
                val actualCaptureSize = vis.captureSize
                Log.d(TAG, "Step 2 OK: captureSize set, actual = $actualCaptureSize")

                // Step 3: Get max capture rate using provider
                Log.d(TAG, "Step 3: Getting max capture rate via provider")
                val maxRate = maxCaptureRateProvider()
                Log.d(TAG, "Step 3 OK: maxCaptureRate = $maxRate")
                // Use conservative rate: 10Hz minimum, but don't exceed max
                val rate = maxRate.coerceAtMost(20000).coerceAtLeast(10000)
                Log.d(TAG, "Step 3: Using capture rate = $rate")

                // Step 4: Set data capture listener BEFORE enabling (required order)
                Log.d(TAG, "Step 4: Setting data capture listener (waveform=false, fft=true)")
                val listenerStatus = vis.setDataCaptureListener(fftListener, rate, false, true)
                Log.d(TAG, "Step 4 OK: setDataCaptureListener returned status = $listenerStatus")
                if (listenerStatus != Visualizer.SUCCESS) {
                    Log.w(TAG, "setDataCaptureListener returned non-SUCCESS: $listenerStatus")
                }

                // Step 5: Enable visualizer
                Log.d(TAG, "Step 5: Enabling visualizer (enabled = true)")
                vis.enabled = true
                Log.d(TAG, "Step 5 OK: visualizer.enabled = ${vis.enabled}")

                // All steps succeeded
                visualizer = vis
                previousBands = null
                _visualizerState.value = VisualizerState(bands = FloatArray(VisualizerState.DEFAULT_BANDS) { 0f }, isActive = true)
                Log.d(TAG, "Visualizer successfully created & enabled for session $sessionId")
            } catch (e: Exception) {
                Log.e(TAG, "tryCreateVisualizer FAILED for session $sessionId: ${e.message}", e)
                // Cleanup on failure
                try {
                    vis?.enabled = false
                } catch (_: Exception) {}
                try {
                    vis?.release()
                } catch (_: Exception) {}
                visualizer = null
                _visualizerState.value = VisualizerState(isActive = false)
            }
            return
        }

        // Production path: async with retry
        val capturedGeneration = visualizerGeneration
        scope.launch(defaultDispatcher) {
            val createdVis = createVisualizerWithRetry(sessionId, visualizerConstructorRetryConfig, capturedGeneration)
            if (createdVis == null) {
                // Cancelled during retry or all retries exhausted
                withContext(mainDispatcher) {
                    visualizer = null
                    _visualizerState.value = VisualizerState(isActive = false)
                }
                return@launch
            }
            try {
                // Step 2: Get and set capture size using provider (testable, conservative default)
                Log.d(TAG, "Step 2: Getting capture size via provider")
                val captureSize = captureSizeProvider(createdVis)
                Log.d(TAG, "Step 2 OK: captureSize = $captureSize (using minimum for compatibility)")
                createdVis.captureSize = captureSize
                val actualCaptureSize = createdVis.captureSize
                Log.d(TAG, "Step 2 OK: captureSize set, actual = $actualCaptureSize")

                // Step 3: Get max capture rate using provider
                Log.d(TAG, "Step 3: Getting max capture rate via provider")
                val maxRate = maxCaptureRateProvider()
                Log.d(TAG, "Step 3 OK: maxCaptureRate = $maxRate")
                // Use conservative rate: 10Hz minimum, but don't exceed max
                val rate = maxRate.coerceAtMost(20000).coerceAtLeast(10000)
                Log.d(TAG, "Step 3: Using capture rate = $rate")

                // Step 4: Set data capture listener BEFORE enabling (required order)
                Log.d(TAG, "Step 4: Setting data capture listener (waveform=false, fft=true)")
                val listenerStatus = createdVis.setDataCaptureListener(fftListener, rate, false, true)
                Log.d(TAG, "Step 4 OK: setDataCaptureListener returned status = $listenerStatus")
                if (listenerStatus != Visualizer.SUCCESS) {
                    Log.w(TAG, "setDataCaptureListener returned non-SUCCESS: $listenerStatus")
                }

                // Step 5: Enable visualizer
                Log.d(TAG, "Step 5: Enabling visualizer (enabled = true)")
                createdVis.enabled = true
                Log.d(TAG, "Step 5 OK: visualizer.enabled = ${createdVis.enabled}")

                // All steps succeeded - update state on main dispatcher
                withContext(mainDispatcher) {
                    // Double-check generation hasn't changed during init
                    if (capturedGeneration != visualizerGeneration) {
                        Log.d(TAG, "Visualizer init cancelled: generation changed during init")
                        try { createdVis.release() } catch (_: Exception) {}
                        return@withContext
                    }
                    if (currentSessionId != sessionId) {
                        Log.d(TAG, "Visualizer init cancelled: session changed during init")
                        try { createdVis.release() } catch (_: Exception) {}
                        return@withContext
                    }
                    if (!isPlaying) {
                        Log.d(TAG, "Visualizer init cancelled: no longer playing during init")
                        try { createdVis.release() } catch (_: Exception) {}
                        return@withContext
                    }

                    visualizer = createdVis
                    previousBands = null
                    _visualizerState.value = VisualizerState(bands = FloatArray(VisualizerState.DEFAULT_BANDS) { 0f }, isActive = true)
                    Log.d(TAG, "Visualizer successfully created & enabled for session $sessionId")
                }
            } catch (e: Exception) {
                Log.e(TAG, "Visualizer init FAILED after constructor for session $sessionId: ${e.message}", e)
                try {
                    createdVis?.enabled = false
                } catch (_: Exception) {}
                try {
                    createdVis?.release()
                } catch (_: Exception) {}
                withContext(mainDispatcher) {
                    visualizer = null
                    _visualizerState.value = VisualizerState(isActive = false)
                }
            }
        }
    }

    private fun applyPlayingState() {
        val vis = visualizer
        if (vis != null) {
            try {
                Log.d(TAG, "applyPlayingState: setting enabled = $isPlaying (currently ${vis.enabled})")
                vis.enabled = isPlaying
                Log.d(TAG, "applyPlayingState: enabled set successfully, now = ${vis.enabled}")
            } catch (e: Exception) {
                Log.w(TAG, "Error toggling visualizer enabled state: ${e.message}, recreating", e)
                releaseVisualizer()
                if (isPlaying && currentSessionId != 0 && currentSessionId != android.media.AudioManager.ERROR) {
                    tryCreateVisualizer(currentSessionId)
                    return
                }
            }
        }
        if (!isPlaying && visualizer != null) {
            // Keep state isActive false so UI shows calm
            _visualizerState.value = _visualizerState.value.copy(isActive = false)
        } else if (isPlaying && visualizer != null) {
            _visualizerState.value = _visualizerState.value.copy(isActive = true)
        }
    }

    private fun startDecay() {
        decayJob?.cancel()
        decayJob = scope.launch {
            // Gracefully decay bands to zero over ~400ms instead of abrupt cut
            var current = previousBands ?: _visualizerState.value.bands
            repeat(20) {
                if (!isActive) return@launch // cancelled
                if (isPlaying) return@launch // resumed
                current = FloatArray(current.size) { i -> (current[i] * 0.82f).coerceIn(0f, 1f) }
                previousBands = current
                _visualizerState.value = VisualizerState(bands = current, isActive = false)
                delay(20L)
                if (current.all { it < 0.01f }) {
                    _visualizerState.value = VisualizerState(isActive = false)
                    return@launch
                }
            }
        }
    }

    private fun releaseVisualizer() {
        Log.d(TAG, "releaseVisualizer START, generation=$visualizerGeneration, hasVisualizer=${visualizer != null}")
        // Invalidate any in-flight FFT callbacks
        visualizerGeneration++
        decayJob?.cancel()
        decayJob = null
        try {
            visualizer?.enabled = false
            Log.d(TAG, "releaseVisualizer: visualizer disabled")
        } catch (e: Exception) {
            Log.w(TAG, "releaseVisualizer: error disabling visualizer: ${e.message}")
        }
        try {
            visualizer?.release()
            Log.d(TAG, "releaseVisualizer: visualizer released")
        } catch (e: Exception) {
            Log.w(TAG, "releaseVisualizer: error releasing visualizer: ${e.message}")
        }
        visualizer = null
        Log.d(TAG, "releaseVisualizer END, new generation=$visualizerGeneration")
    }

    override fun release() {
        releaseVisualizer()
        currentSessionId = 0
        isPlaying = false
        previousBands = null
        _visualizerState.value = VisualizerState(isActive = false)
    }
}
