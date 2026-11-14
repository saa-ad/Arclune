package com.arclune.data.visualizer

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.TeeAudioProcessor
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.domain.repository.SettingsRepository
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Visualizer V2 shared low-latency analysis pipeline.
 *
 * Media3 PCM → bounded mono ring → 512-pt Hann FFT → 24 log bands →
 * energies/transient/waveform → immutable [VisualizerState] snapshot.
 * All five renderers consume the same snapshot; no per-visualizer FFT.
 *
 * Latency design (see final report):
 * - 512-sample window ≈ 11.6 ms @44.1 kHz; no multi-frame accumulation.
 * - Analysis publish cadence ≤16 ms via monotonic nanoTime throttle (no
 *   wall-clock jitter, no Channel/Flow buffering, no debounce).
 * - Single fast EMA (0.68) in the controller; renderers interpolate per-frame
 *   without adding a second slow smoothing stage.
 * - Bounded ring (2048 mono ≈ 46 ms) preserves waveform continuity without
 *   retaining seconds of stale audio.
 * - Never blocks playback: zero-alloc hot path, pre-allocated buffers,
 *   try/catch around all DSP, early return when paused/disabled.
 */
@UnstableApi
@Singleton
class PcmVisualizerController @Inject constructor(
    @Dispatcher(ArcluneDispatchers.Main) private val mainDispatcher: CoroutineDispatcher,
    @Dispatcher(ArcluneDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher,
    private val settingsRepository: SettingsRepository? = null
) : VisualizerController, TeeAudioProcessor.AudioBufferSink {

    override val audioBufferSink: TeeAudioProcessor.AudioBufferSink get() = this

    private val scope = CoroutineScope(SupervisorJob() + defaultDispatcher)

    private val _visualizerState = MutableStateFlow(VisualizerState())
    override val visualizerState: StateFlow<VisualizerState> = _visualizerState.asStateFlow()

    private val lock = Any()
    @Volatile private var isPlaying: Boolean = false
    @Volatile private var isVisualizerEnabled: Boolean = true
    @Volatile private var sensitivity: Float = 1.0f

    init {
        settingsRepository?.let { repo ->
            scope.launch {
                repo.isVisualizerEnabled.collect { enabled ->
                    isVisualizerEnabled = enabled
                    if (!enabled) {
                        synchronized(lock) {
                            currentBands.fill(0f)
                            previousBands?.fill(0f)
                            pcmRing.fill(0f)
                            waveformOut.fill(0f)
                            transientBoost = 0f
                            previousOverall = 0f
                        }
                        _visualizerState.value = VisualizerState(
                            bands = FloatArray(FftProcessor.DEFAULT_BAND_COUNT),
                            waveform = FloatArray(VisualizerState.WAVEFORM_SIZE),
                            isActive = false,
                            frameSeq = 0L
                        )
                    }
                }
            }
        }
    }

    private var sampleRateHz: Int = 44100
    private var channelCount: Int = 2
    private var encoding: Int = C.ENCODING_PCM_16BIT

    // Monotonic throttle — nanoTime is immune to wall-clock jumps.
    private var lastFrameTimeNs: Long = 0L

    // Pre-allocated buffers for zero-allocation DSP on the audio thread.
    private val realBuffer = FloatArray(FftProcessor.PCM_WINDOW_SIZE)
    private val imagBuffer = FloatArray(FftProcessor.PCM_WINDOW_SIZE)
    private val magnitudes = FloatArray(FftProcessor.PCM_BIN_COUNT)
    private val currentBands = FloatArray(FftProcessor.DEFAULT_BAND_COUNT)
    private var previousBands: FloatArray? = null

    // Bounded mono ring for genuine waveform continuity (~46 ms, never seconds).
    private val pcmRing = FloatArray(FftProcessor.PCM_RING_SIZE)
    private var ringWritePos: Int = 0
    private val waveformOut = FloatArray(VisualizerState.WAVEFORM_SIZE)

    private var frameSeq: Long = 0L
    private var previousOverall: Float = 0f
    private var transientBoost: Float = 0f

    private var decayJob: Job? = null

    // ── TeeAudioProcessor.AudioBufferSink implementation ─────────────────────

    override fun flush(sampleRateHz: Int, channelCount: Int, encoding: Int) {
        synchronized(lock) {
            this.sampleRateHz = if (sampleRateHz > 0) sampleRateHz else 44100
            this.channelCount = if (channelCount > 0) channelCount else 2
            this.encoding = encoding
            realBuffer.fill(0f)
            imagBuffer.fill(0f)
            magnitudes.fill(0f)
        }
    }

    override fun handleBuffer(buffer: ByteBuffer) {
        if (!isPlaying || !isVisualizerEnabled) return
        val nowNs = System.nanoTime()
        // First frame always passes; afterwards cap at ~60 fps publish rate.
        if (lastFrameTimeNs != 0L && nowNs - lastFrameTimeNs < FftProcessor.ANALYSIS_INTERVAL_NS) {
            return
        }
        lastFrameTimeNs = nowNs

        try {
            synchronized(lock) {
                processAudioBuffer(buffer)
            }
        } catch (_: Throwable) {
            // Visualizer processing must NEVER crash or interrupt audio playback
        }
    }

    private fun processAudioBuffer(buffer: ByteBuffer) {
        val remaining = buffer.remaining()
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_FLOAT -> 4
            else -> 2 // 16-bit PCM
        }
        val bytesPerFrame = bytesPerSample * channelCount
        if (bytesPerFrame <= 0 || remaining < bytesPerFrame) return

        val totalFrames = remaining / bytesPerFrame
        // Consume only the most recent window — never accumulate seconds of PCM.
        val framesToRead = minOf(totalFrames, FftProcessor.PCM_WINDOW_SIZE)
        val startFrame = totalFrames - framesToRead

        // Read-only little-endian view without disturbing the original position.
        val view = buffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
        view.position(view.position() + startFrame * bytesPerFrame)

        var i = 0
        if (encoding == C.ENCODING_PCM_FLOAT) {
            while (i < framesToRead && view.remaining() >= bytesPerFrame) {
                val left = view.float
                val mono = if (channelCount >= 2) {
                    val right = view.float
                    (left + right) * 0.5f
                } else {
                    left
                }
                for (c in 2 until channelCount) view.float
                val clamped = mono.coerceIn(-1.0f, 1.0f)
                appendRing(clamped)
                realBuffer[i] = clamped * FftProcessor.HANN_WINDOW[i]
                imagBuffer[i] = 0f
                i++
            }
        } else {
            // 16-bit signed PCM
            while (i < framesToRead && view.remaining() >= bytesPerFrame) {
                val left = view.short.toFloat()
                val mono = if (channelCount >= 2) {
                    val right = view.short.toFloat()
                    (left + right) * 0.5f
                } else {
                    left
                }
                for (c in 2 until channelCount) view.short
                val normalized = (mono / 32768.0f).coerceIn(-1.0f, 1.0f)
                appendRing(normalized)
                realBuffer[i] = normalized * FftProcessor.HANN_WINDOW[i]
                imagBuffer[i] = 0f
                i++
            }
        }

        // Zero pad remainder if fewer than 512 frames
        while (i < FftProcessor.PCM_WINDOW_SIZE) {
            realBuffer[i] = 0f
            imagBuffer[i] = 0f
            i++
        }

        // 512-point FFT ≈ 11.6 ms window — the dominant analysis latency term.
        FftProcessor.computePcmFft(realBuffer, imagBuffer, magnitudes)

        // Fast single-stage smoothing: responsive without visible trail.
        FftProcessor.groupAndSmoothPcmBands(
            magnitudes = magnitudes,
            outBands = currentBands,
            previousBands = previousBands,
            smoothing = FftProcessor.FAST_SMOOTHING,
            sensitivity = sensitivity
        )

        if (previousBands == null) {
            previousBands = FloatArray(FftProcessor.DEFAULT_BAND_COUNT)
        }
        System.arraycopy(currentBands, 0, previousBands!!, 0, FftProcessor.DEFAULT_BAND_COUNT)

        // Genuine waveform: decimate recent ring (oldest→newest).
        FftProcessor.decimateWaveform(pcmRing, ringWritePos, waveformOut)

        // Derived energies + onset transient (for landscape/halo).
        val energies = FftProcessor.computeEnergies(currentBands)
        val overall = energies[3]
        transientBoost = FftProcessor.updateTransient(overall, previousOverall, transientBoost)
        previousOverall = overall

        frameSeq += 1

        // Publish immutable snapshot; StateFlow conflates (no queue build-up).
        _visualizerState.value = VisualizerState(
            bands = currentBands.clone(),
            waveform = waveformOut.clone(),
            bassEnergy = energies[0],
            midEnergy = energies[1],
            trebleEnergy = energies[2],
            overallEnergy = overall,
            transientBoost = transientBoost,
            frameSeq = frameSeq,
            isActive = true
        )
    }

    private fun appendRing(sample: Float) {
        pcmRing[ringWritePos] = sample
        ringWritePos += 1
        if (ringWritePos >= FftProcessor.PCM_RING_SIZE) ringWritePos = 0
    }

    // ── VisualizerController implementation ──────────────────────────────────

    override fun attach(sessionId: Int) {
        // No-op: PCM visualizer derives audio directly from ExoPlayer's decoded stream.
    }

    override fun setPlaying(isPlaying: Boolean) {
        this.isPlaying = isPlaying
        decayJob?.cancel()

        if (!isPlaying) {
            _visualizerState.value = _visualizerState.value.copy(isActive = false)
            // Fast settling decay (≈250 ms) — no lingering energy, no stale trail.
            decayJob = scope.launch {
                val decayBands = synchronized(lock) { currentBands.clone() }
                val decayWave = synchronized(lock) { waveformOut.clone() }
                while (isActive) {
                    var allZero = true
                    for (idx in decayBands.indices) {
                        decayBands[idx] = decayBands[idx] * 0.78f
                        if (decayBands[idx] < 0.008f) {
                            decayBands[idx] = 0f
                        } else {
                            allZero = false
                        }
                    }
                    for (idx in decayWave.indices) {
                        decayWave[idx] = decayWave[idx] * 0.78f
                        if (kotlin.math.abs(decayWave[idx]) < 0.004f) decayWave[idx] = 0f
                        else allZero = false
                    }
                    _visualizerState.value = VisualizerState(
                        bands = decayBands.clone(),
                        waveform = decayWave.clone(),
                        bassEnergy = 0f,
                        midEnergy = 0f,
                        trebleEnergy = 0f,
                        overallEnergy = 0f,
                        transientBoost = 0f,
                        frameSeq = frameSeq,
                        isActive = false
                    )
                    if (allZero) break
                    delay(16L)
                }
                synchronized(lock) {
                    currentBands.fill(0f)
                    previousBands?.fill(0f)
                    pcmRing.fill(0f)
                    waveformOut.fill(0f)
                    transientBoost = 0f
                    previousOverall = 0f
                }
            }
        } else {
            // Resume: reset throttle so the first audible buffer renders immediately.
            lastFrameTimeNs = 0L
        }
    }

    override fun onTrackChanged() {
        clearAnalysisState()
    }

    override fun onSeek() {
        clearAnalysisState()
    }

    private fun clearAnalysisState() {
        decayJob?.cancel()
        synchronized(lock) {
            currentBands.fill(0f)
            previousBands?.fill(0f)
            realBuffer.fill(0f)
            imagBuffer.fill(0f)
            magnitudes.fill(0f)
            pcmRing.fill(0f)
            ringWritePos = 0
            waveformOut.fill(0f)
            transientBoost = 0f
            previousOverall = 0f
            frameSeq = 0L
            lastFrameTimeNs = 0L
        }
        _visualizerState.value = VisualizerState(
            bands = FloatArray(FftProcessor.DEFAULT_BAND_COUNT),
            waveform = FloatArray(VisualizerState.WAVEFORM_SIZE),
            isActive = isPlaying,
            frameSeq = 0L
        )
    }

    override fun setSensitivity(sensitivity: Float) {
        this.sensitivity = sensitivity.coerceIn(0.1f, 5.0f)
    }

    override fun release() {
        decayJob?.cancel()
        isPlaying = false
        synchronized(lock) {
            currentBands.fill(0f)
            previousBands?.fill(0f)
            realBuffer.fill(0f)
            imagBuffer.fill(0f)
            magnitudes.fill(0f)
            pcmRing.fill(0f)
            ringWritePos = 0
            waveformOut.fill(0f)
            transientBoost = 0f
            previousOverall = 0f
            frameSeq = 0L
        }
        _visualizerState.value = VisualizerState(
            bands = FloatArray(FftProcessor.DEFAULT_BAND_COUNT),
            waveform = FloatArray(VisualizerState.WAVEFORM_SIZE),
            isActive = false,
            frameSeq = 0L
        )
    }
}
