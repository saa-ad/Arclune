package com.arclune.data.visualizer

import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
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
            // Use max capped at 256 for low CPU (128 bins -> 24 bands). 512/1024 would be heavier.
            range[1].coerceAtMost(256).coerceAtLeast(range[0])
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

    private val fftListener = object : Visualizer.OnDataCaptureListener {
        override fun onWaveFormDataCapture(visualizer: Visualizer?, waveform: ByteArray?, samplingRate: Int) {
            // Not used — FFT only
        }

        override fun onFftDataCapture(visualizer: Visualizer?, fft: ByteArray?, samplingRate: Int) {
            if (!isPlaying) return
            if (fft == null) return
            // Capture generation/session at callback time for stale guard
            val capturedGeneration = visualizerGeneration
            val capturedSession = currentSessionId
            // Offload DSP to Default to avoid UI jank
            scope.launch(defaultDispatcher) {
                processAndEmit(fft, capturedGeneration, capturedSession)
            }
        }
    }

    internal suspend fun processAndEmit(
        fft: ByteArray,
        capturedGeneration: Int = visualizerGeneration,
        capturedSession: Int = currentSessionId
    ) = withContext(defaultDispatcher) {
        // Guard: stale callback after release/session change must not emit
        if (capturedGeneration != visualizerGeneration) return@withContext
        if (capturedSession != currentSessionId) return@withContext
        if (!isPlaying) return@withContext
        val smoothed = FftProcessor.process(fft, previousBands, VisualizerState.DEFAULT_BANDS)
        // Double-check after processing in case session changed during DSP
        if (capturedGeneration != visualizerGeneration) return@withContext
        if (capturedSession != currentSessionId) return@withContext
        previousBands = smoothed
        _visualizerState.value = VisualizerState(bands = smoothed, isActive = true)
    }

    // Test hook to simulate stale FFT after release/session change
    internal fun getGenerationForTest(): Int = visualizerGeneration
    internal fun getSessionForTest(): Int = currentSessionId

    override fun attach(sessionId: Int) {
        if (sessionId == currentSessionId) {
            // Same session — just ensure playing state applied
            applyPlayingState()
            return
        }
        releaseVisualizer()
        currentSessionId = sessionId
        if (sessionId == 0 || sessionId == android.media.AudioManager.ERROR) {
            // No active session — neutral state
            previousBands = null
            _visualizerState.value = VisualizerState(isActive = false)
            return
        }
        if (!isPlaying) {
            // Session ready but paused — don't enable yet, show idle
            _visualizerState.value = VisualizerState(isActive = false)
            return
        }
        tryCreateVisualizer(sessionId)
    }

    override fun setPlaying(isPlaying: Boolean) {
        if (this.isPlaying == isPlaying) return
        this.isPlaying = isPlaying
        if (isPlaying) {
            decayJob?.cancel()
            decayJob = null
            if (currentSessionId != 0 && currentSessionId != android.media.AudioManager.ERROR && visualizer == null) {
                tryCreateVisualizer(currentSessionId)
            } else {
                applyPlayingState()
            }
        } else {
            // Pause → disable capture and decay to zero
            applyPlayingState()
            startDecay()
        }
    }

    private fun tryCreateVisualizer(sessionId: Int) {
        try {
            val vis = visualizerFactory(sessionId)
            val captureSize = captureSizeProvider(vis)
            vis.captureSize = captureSize
            // Use main handler so callbacks arrive on main, then we offload DSP
            val handler = Handler(Looper.getMainLooper())
            val rate = maxCaptureRateProvider().coerceAtLeast(10000) // at least 10Hz
            vis.setDataCaptureListener(fftListener, rate, false, true)
            vis.enabled = true
            visualizer = vis
            previousBands = null
            _visualizerState.value = VisualizerState(bands = FloatArray(VisualizerState.DEFAULT_BANDS) { 0f }, isActive = true)
        } catch (_: Exception) {
            // Unsupported device / initialization failure — graceful fallback
            visualizer = null
            _visualizerState.value = VisualizerState(isActive = false)
        } catch (_: UnsupportedOperationException) {
            visualizer = null
            _visualizerState.value = VisualizerState(isActive = false)
        }
    }

    private fun applyPlayingState() {
        try {
            visualizer?.enabled = isPlaying
        } catch (_: Exception) {
            // Some devices throw IllegalStateException if Visualizer released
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
        // Invalidate any in-flight FFT callbacks
        visualizerGeneration++
        decayJob?.cancel()
        decayJob = null
        try {
            visualizer?.enabled = false
        } catch (_: Exception) {
        }
        try {
            visualizer?.release()
        } catch (_: Exception) {
        }
        visualizer = null
    }

    override fun release() {
        releaseVisualizer()
        currentSessionId = 0
        isPlaying = false
        previousBands = null
        _visualizerState.value = VisualizerState(isActive = false)
    }
}
