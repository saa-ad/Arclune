package com.arclune.data.visualizer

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

    /**
     * Map 256 normalized FFT bins into 24 logarithmic bands, applying sensitivity,
     * noise floor clamping, and EMA temporal smoothing with [previousBands].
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
            var bandVal = (sum / count) * sensitivity
            // Noise floor suppression
            if (bandVal < 0.015f) bandVal = 0f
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
}
