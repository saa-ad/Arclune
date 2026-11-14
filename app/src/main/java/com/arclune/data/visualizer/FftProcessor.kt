package com.arclune.data.visualizer

import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Pure DSP logic for the visualizer.
 *
 * No Android dependencies — fully unit-testable JVM logic.
 * All functions are safe for null/empty/malformed input and return arrays
 * clamped to [0f..1f].
 *
 * FFT format: Android Visualizer.getFft() returns byte[] of length = captureSize
 * where bytes are signed interleaved real/imag pairs. DC is at [0], Nyquist at [1].
 * For simplicity we treat bytes as signed and compute magnitude = sqrt(re^2+im^2).
 */
object FftProcessor {

    const val MAX_BYTE_MAGNITUDE = 128f * 1.414214f // ~181 peak for (127,127)
    const val DEFAULT_SMOOTHING = 0.45f // EMA factor — higher = more responsive
    const val SPIKE_DAMPEN = 0.85f // transient clamp

    /**
     * Convert raw FFT byte[] into magnitudes per frequency bin.
     * Returns empty array for null/empty/short input (<2).
     */
    fun extractMagnitudes(fft: ByteArray?): FloatArray {
        if (fft == null || fft.size < 2) return FloatArray(0)
        // FFT is interleaved real/imag, size is captureSize. Number of bins = size/2
        val binCount = fft.size / 2
        if (binCount == 0) return FloatArray(0)
        val mags = FloatArray(binCount)
        for (i in 0 until binCount) {
            val re = fft[2 * i].toInt()
            val im = fft[2 * i + 1].toInt()
            // Android FFT bytes are signed -128..127. Use int conversion.
            val mag = sqrt((re * re + im * im).toFloat())
            mags[i] = mag
        }
        return mags
    }

    /**
     * Normalize magnitudes to [0f..1f] by dividing by MAX_BYTE_MAGNITUDE.
     * Silence (all zeros) stays zero.
     */
    fun normalize(magnitudes: FloatArray): FloatArray {
        if (magnitudes.isEmpty()) return FloatArray(0)
        val out = FloatArray(magnitudes.size)
        for (i in magnitudes.indices) {
            out[i] = (magnitudes[i] / MAX_BYTE_MAGNITUDE).coerceIn(0f, 1f)
        }
        return out
    }

    /**
     * Group normalized magnitudes into [bandCount] bands by averaging contiguous bins.
     * Uses linear grouping (equal bins per band) for stability and low cost.
     * Handles bandCount > mags.size by returning zeros for excess.
     */
    fun groupBands(normalized: FloatArray, bandCount: Int): FloatArray {
        if (bandCount <= 0) return FloatArray(0)
        if (normalized.isEmpty()) return FloatArray(bandCount) { 0f }
        val bands = FloatArray(bandCount) { 0f }
        val binsPerBand = normalized.size.toFloat() / bandCount
        for (b in 0 until bandCount) {
            val start = (b * binsPerBand).toInt().coerceIn(0, normalized.size)
            val end = ((b + 1) * binsPerBand).toInt().coerceIn(0, normalized.size)
            if (end <= start) {
                bands[b] = 0f
            } else {
                var sum = 0f
                for (j in start until end) sum += normalized[j]
                bands[b] = (sum / (end - start)).coerceIn(0f, 1f)
            }
        }
        // Gentle dampen extreme single-bin spikes: cap any band > 0.95 to 0.85 + 0.15*orig
        for (b in bands.indices) {
            if (bands[b] > 0.95f) bands[b] = (0.85f + 0.15f * bands[b]).coerceIn(0f, 1f)
        }
        return bands
    }

    /**
     * Exponential moving average smoothing: smoothed = alpha*current + (1-alpha)*previous.
     * Handles null previous, mismatched sizes, clamps output.
     */
    fun smooth(previous: FloatArray?, current: FloatArray, alpha: Float = DEFAULT_SMOOTHING): FloatArray {
        if (current.isEmpty()) return FloatArray(0)
        if (previous == null || previous.size != current.size) {
            // First frame — apply light dampen to avoid explosion
            return FloatArray(current.size) { i -> (current[i] * SPIKE_DAMPEN).coerceIn(0f, 1f) }
        }
        val out = FloatArray(current.size)
        val a = alpha.coerceIn(0f, 1f)
        val inv = 1f - a
        for (i in current.indices) {
            // Extra clamp for transient spikes: if current jumps > 0.5 over previous, dampen
            val raw = current[i]
            val prev = previous[i]
            val spike = if (raw - prev > 0.5f) (prev + (raw - prev) * SPIKE_DAMPEN) else raw
            out[i] = (a * spike + inv * prev).coerceIn(0f, 1f)
        }
        return out
    }

    /**
     * Full pipeline: extract → normalize → group → smooth.
     * Returns smoothed bands in [0..1].
     */
    fun process(
        fft: ByteArray?,
        previous: FloatArray?,
        bandCount: Int = 24,
        smoothing: Float = DEFAULT_SMOOTHING,
        sensitivity: Float = 1.0f
    ): FloatArray {
        val mags = extractMagnitudes(fft)
        if (mags.isEmpty()) {
            // Silence / no data → decay toward zero
            if (previous == null) return FloatArray(bandCount) { 0f }
            return FloatArray(previous.size) { i -> (previous[i] * 0.88f).coerceIn(0f, 1f) }
        }
        val norm = normalize(mags)
        val bands = groupBands(norm, bandCount)
        if (sensitivity != 1.0f) {
            for (i in bands.indices) {
                bands[i] = (bands[i] * sensitivity).coerceIn(0f, 1f)
            }
        }
        return smooth(previous, bands, smoothing)
    }

    /**
     * Allocation-free processing into pre-allocated destination buffer.
     * Extracts FFT, applies normalization, groups into bands with sensitivity scaling,
     * clamps noise floor, and applies exponential smoothing.
     */
    fun processInPlace(
        fft: ByteArray?,
        outBands: FloatArray,
        previousBands: FloatArray?,
        smoothing: Float = DEFAULT_SMOOTHING,
        sensitivity: Float = 1.0f
    ) {
        val bandCount = outBands.size
        if (bandCount == 0) return
        if (fft == null || fft.size < 2) {
            if (previousBands != null && previousBands.size == bandCount) {
                for (i in 0 until bandCount) {
                    outBands[i] = (previousBands[i] * 0.88f).coerceIn(0f, 1f)
                }
            } else {
                outBands.fill(0f)
            }
            return
        }

        val binCount = fft.size / 2
        if (binCount == 0) {
            outBands.fill(0f)
            return
        }

        val binsPerBand = binCount.toFloat() / bandCount
        for (b in 0 until bandCount) {
            val start = (b * binsPerBand).toInt().coerceIn(0, binCount)
            val end = ((b + 1) * binsPerBand).toInt().coerceIn(0, binCount)
            var sum = 0f
            if (end > start) {
                for (j in start until end) {
                    val re = fft[2 * j].toInt()
                    val im = fft[2 * j + 1].toInt()
                    val mag = sqrt((re * re + im * im).toFloat())
                    val norm = (mag / MAX_BYTE_MAGNITUDE).coerceIn(0f, 1f)
                    sum += norm
                }
                var bandVal = (sum / (end - start)) * sensitivity
                // Low noise floor clamp
                if (bandVal < 0.012f) bandVal = 0f
                if (bandVal > 0.95f) bandVal = 0.85f + 0.15f * bandVal
                outBands[b] = bandVal.coerceIn(0f, 1f)
            } else {
                outBands[b] = 0f
            }
        }

        // In-place smooth with previous
        val a = smoothing.coerceIn(0f, 1f)
        val inv = 1f - a
        if (previousBands == null || previousBands.size != bandCount) {
            for (i in 0 until bandCount) {
                outBands[i] = (outBands[i] * SPIKE_DAMPEN).coerceIn(0f, 1f)
            }
        } else {
            for (i in 0 until bandCount) {
                val raw = outBands[i]
                val prev = previousBands[i]
                val spike = if (raw - prev > 0.5f) (prev + (raw - prev) * SPIKE_DAMPEN) else raw
                outBands[i] = (a * spike + inv * prev).coerceIn(0f, 1f)
            }
        }
    }

    // ── Direct PCM FFT Analysis (Hardware/AudioFX independent) ────────────────

    const val PCM_WINDOW_SIZE = 512
    const val PCM_BIN_COUNT = 256
    const val DEFAULT_BAND_COUNT = 24
    private const val PEAK_WINDOWED_MAGNITUDE = 128.0f // N/4 for Hann windowed sine wave

    val HANN_WINDOW = FloatArray(PCM_WINDOW_SIZE) { i ->
        0.5f * (1.0f - kotlin.math.cos(2.0 * Math.PI * i / (PCM_WINDOW_SIZE - 1)).toFloat())
    }

    private val BIT_REVERSAL = IntArray(PCM_WINDOW_SIZE) { i ->
        var rev = 0
        var temp = i
        for (j in 0 until 9) { // 2^9 = 512
            rev = (rev shl 1) or (temp and 1)
            temp = temp shr 1
        }
        rev
    }

    // 24 logarithmic band boundaries: (startBin, endBin inclusive) across bins 1..255
    private val LOG_BAND_BOUNDS = arrayOf(
        1 to 1,
        2 to 2,
        3 to 3,
        4 to 4,
        5 to 5,
        6 to 7,
        8 to 9,
        10 to 11,
        12 to 14,
        15 to 17,
        18 to 21,
        22 to 26,
        27 to 32,
        33 to 39,
        40 to 48,
        49 to 59,
        60 to 73,
        74 to 90,
        91 to 110,
        111 to 135,
        136 to 165,
        166 to 200,
        201 to 235,
        236 to 255
    )

    /**
     * In-place Radix-2 Cooley-Tukey FFT on 512 real samples.
     * [realBuffer] must be size 512, initialized with the windowed real samples.
     * [imagBuffer] must be size 512 (reused, zeroed).
     * [magnitudesOut] must be size 256, receives bins 0..255 normalized magnitudes.
     */
    fun computePcmFft(
        realBuffer: FloatArray,
        imagBuffer: FloatArray,
        magnitudesOut: FloatArray
    ) {
        if (realBuffer.size < PCM_WINDOW_SIZE || imagBuffer.size < PCM_WINDOW_SIZE || magnitudesOut.size < PCM_BIN_COUNT) return

        // Bit-reversal permutation using precomputed table
        for (i in 0 until PCM_WINDOW_SIZE) {
            val j = BIT_REVERSAL[i]
            if (i < j) {
                val tempR = realBuffer[i]
                realBuffer[i] = realBuffer[j]
                realBuffer[j] = tempR
                val tempI = imagBuffer[i]
                imagBuffer[i] = imagBuffer[j]
                imagBuffer[j] = tempI
            }
        }

        // Cooley-Tukey butterfly stages
        var halfSize = 1
        while (halfSize < PCM_WINDOW_SIZE) {
            val step = halfSize * 2
            val angleStep = -Math.PI / halfSize
            var angle = 0.0
            for (j in 0 until halfSize) {
                val wr = kotlin.math.cos(angle).toFloat()
                val wi = kotlin.math.sin(angle).toFloat()
                angle += angleStep

                var i = 0
                while (i < PCM_WINDOW_SIZE) {
                    val k = i + j
                    val kHalf = k + halfSize
                    val tr = wr * realBuffer[kHalf] - wi * imagBuffer[kHalf]
                    val ti = wr * imagBuffer[kHalf] + wi * realBuffer[kHalf]

                    realBuffer[kHalf] = realBuffer[k] - tr
                    imagBuffer[kHalf] = imagBuffer[k] - ti
                    realBuffer[k] += tr
                    imagBuffer[k] += ti
                    i += step
                }
            }
            halfSize = step
        }

        // Compute magnitude for positive frequency bins 0..255
        for (k in 0 until PCM_BIN_COUNT) {
            val re = realBuffer[k]
            val im = imagBuffer[k]
            val mag = sqrt(re * re + im * im)
            magnitudesOut[k] = (mag / PEAK_WINDOWED_MAGNITUDE).coerceIn(0f, 1f)
        }
    }

    // ── Shared perceptual sensitivity stage (V2 tuning) ───────────────────
    //
    // Target ≈5× perceived expressiveness vs. the restrained baseline without
    // pegging everything at maximum:
    //   raw band → user sensitivity → compressive perceptual map → EMA.
    // Gamma < 1 expands quiet/mid content (vocals, small changes); the gain is
    // capped so strong beats stay pronounced but controlled; the floor keeps
    // silence at zero. Renderers add only a mild sqrt ease on top, so the total
    // curve stays dynamic rather than double-compressed.
    const val PERCEPTUAL_GAMMA = 0.6f
    const val PERCEPTUAL_GAIN = 1.15f
    const val PERCEPTUAL_NOISE_FLOOR = 0.008f

    /**
     * Shared perceptual map: linear energy → visual energy.
     * Quiet stays relatively quiet, mids lift clearly, loud compresses to headroom.
     * Pure function (no allocation) so renderers and tests share one curve.
     */
    fun applyPerceptualGain(x: Float): Float {
        if (x <= PERCEPTUAL_NOISE_FLOOR) return 0f
        // pow(x, gamma) * gain, clamped; gamma<1 lifts small values.
        val shaped = x.coerceIn(0f, 1f).toDouble().pow(PERCEPTUAL_GAMMA.toDouble()).toFloat() * PERCEPTUAL_GAIN
        return shaped.coerceIn(0f, 1f)
    }

    /**
     * Map 256 normalized FFT bins into 24 logarithmic bands, applying sensitivity,
     * shared perceptual gain, noise floor clamping, and EMA temporal smoothing
     * with [previousBands].
     */
    fun groupAndSmoothPcmBands(
        magnitudes: FloatArray,
        outBands: FloatArray,
        previousBands: FloatArray?,
        smoothing: Float = DEFAULT_SMOOTHING,
        sensitivity: Float = 1.0f
    ) {
        val bandCount = outBands.size
        if (bandCount != DEFAULT_BAND_COUNT || magnitudes.size < PCM_BIN_COUNT) return

        for (b in 0 until bandCount) {
            val (startBin, endBin) = LOG_BAND_BOUNDS[b]
            var sum = 0f
            val count = (endBin - startBin + 1)
            for (bin in startBin..endBin) {
                sum += magnitudes[bin]
            }
            val linear = (sum / count) * sensitivity
            // Shared perceptual stage (quiet→visible, loud→controlled).
            var bandVal = applyPerceptualGain(linear)
            if (bandVal > 0.95f) bandVal = 0.85f + 0.15f * bandVal
            outBands[b] = bandVal.coerceIn(0f, 1f)
        }

        // Temporal EMA smoothing
        val a = smoothing.coerceIn(0f, 1f)
        val inv = 1f - a
        if (previousBands == null || previousBands.size != bandCount) {
            for (i in 0 until bandCount) {
                outBands[i] = (outBands[i] * SPIKE_DAMPEN).coerceIn(0f, 1f)
            }
        } else {
            for (i in 0 until bandCount) {
                val raw = outBands[i]
                val prev = previousBands[i]
                val spike = if (raw - prev > 0.5f) (prev + (raw - prev) * SPIKE_DAMPEN) else raw
                outBands[i] = (a * spike + inv * prev).coerceIn(0f, 1f)
            }
        }
    }

    /**
     * Validate stable output range [0..1] for any input.
     */
    fun isStable(bands: FloatArray): Boolean = bands.all { it in 0f..1f }

    // ── Visualizer V2 shared-analysis helpers ─────────────────────────────

    /**
     * Fast attack smoothing for the low-latency pipeline.
     * Higher alpha than [DEFAULT_SMOOTHING] so transients surface within
     * 1–2 analysis frames (~16–32 ms) instead of lagging several frames.
     */
    const val FAST_SMOOTHING = 0.68f

    /** Analysis frame cadence target: 16 ms (~60 fps max publish rate). */
    const val ANALYSIS_INTERVAL_NS = 16_000_000L

    /** Bounded mono PCM ring for waveform continuity (2048 samples ≈ 46 ms @44.1k). */
    const val PCM_RING_SIZE = 2048

    /** Waveform snapshot size published in [com.arclune.domain.visualizer.VisualizerState]. */
    const val WAVEFORM_OUT_SIZE = 128

    /** Bounded spectrogram history: 64 columns × 24 bands. */
    const val SPECTROGRAM_MAX_COLUMNS = 64

    /**
     * Derived sub-band energies from 24 log bands.
     * Bass = bands 0..4 (kick/sub), mid = 5..13 (vocals), treble = 14..23 (air).
     * Returns FloatArray [bass, mid, treble, overall], all in [0..1].
     */
    fun computeEnergies(bands: FloatArray): FloatArray {
        if (bands.size != DEFAULT_BAND_COUNT) return FloatArray(4) { 0f }
        var bass = 0f
        for (i in 0..4) bass += bands[i]
        bass /= 5f
        var mid = 0f
        for (i in 5..13) mid += bands[i]
        mid /= 9f
        var treble = 0f
        for (i in 14..23) treble += bands[i]
        treble /= 10f
        val overall = (bass * 0.4f + mid * 0.35f + treble * 0.25f).coerceIn(0f, 1f)
        return floatArrayOf(
            bass.coerceIn(0f, 1f),
            mid.coerceIn(0f, 1f),
            treble.coerceIn(0f, 1f),
            overall
        )
    }

    /**
     * Decimate the most recent [WAVEFORM_OUT_SIZE] structure from a mono ring.
     *
     * [ring] is a circular buffer of size [PCM_RING_SIZE]; [writePos] is the index
     * where the NEXT sample will be written (i.e. most-recent sample is at
     * writePos-1). Output is oldest→newest for temporal continuity, in [-1..1].
     * Zero-allocation when [out] is pre-allocated.
     */
    fun decimateWaveform(ring: FloatArray, writePos: Int, out: FloatArray) {
        if (out.isEmpty()) return
        if (ring.size < PCM_RING_SIZE) {
            out.fill(0f)
            return
        }
        // Take the most recent 1024 samples (≈23 ms) and decimate to out.size.
        val windowSamples = 1024
        val step = windowSamples.toFloat() / out.size
        var pos = 0f
        for (i in out.indices) {
            val offset = (windowSamples - out.size + pos).toInt()
                .coerceIn(0, windowSamples - 1)
            // Index of sample: (writePos - windowSamples + offset) mod ringSize
            var idx = (writePos - windowSamples + offset) % PCM_RING_SIZE
            if (idx < 0) idx += PCM_RING_SIZE
            out[i] = ring[idx].coerceIn(-1f, 1f)
            pos += step
        }
    }

    /**
     * Bounded rolling spectral history for the spectrogram.
     * Pure-JVM, fully unit-testable; no Compose/Android dependency.
     * Each column is a 24-band snapshot; oldest columns scroll out.
     */
    class SpectralHistory(
        val maxColumns: Int = SPECTROGRAM_MAX_COLUMNS,
        val bandCount: Int = DEFAULT_BAND_COUNT
    ) {
        private val columns = ArrayDeque<FloatArray>(maxColumns + 1)

        val size: Int get() = columns.size

        /** Append a snapshot (copied); drops oldest beyond capacity. */
        fun push(bands: FloatArray) {
            if (bands.size != bandCount) return
            columns.addLast(bands.clone())
            while (columns.size > maxColumns) columns.removeFirst()
        }

        /** Snapshot oldest→newest; caller must not mutate. */
        fun snapshot(): List<FloatArray> = columns.toList()

        fun clear() = columns.clear()

        fun isBounded(): Boolean = columns.size <= maxColumns
    }

    /**
     * Onset/transient detector update.
     * If [overall] jumps above [previousOverall] + threshold, returns 1f (fresh hit);
     * otherwise decays [previousBoost] by [decay] per analysis frame.
     * Threshold 0.08 (was 0.12) so kicks/bass hits fire obviously at the new
     * perceptual gain without reacting to noise-floor shimmer.
     */
    fun updateTransient(
        overall: Float,
        previousOverall: Float,
        previousBoost: Float,
        threshold: Float = 0.08f,
        decay: Float = 0.82f
    ): Float {
        return if (overall - previousOverall > threshold) {
            1f
        } else {
            (previousBoost * decay).coerceIn(0f, 1f)
        }
    }
}
