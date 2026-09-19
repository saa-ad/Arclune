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
        smoothing: Float = DEFAULT_SMOOTHING
    ): FloatArray {
        val mags = extractMagnitudes(fft)
        if (mags.isEmpty()) {
            // Silence / no data → decay toward zero
            if (previous == null) return FloatArray(bandCount) { 0f }
            return FloatArray(previous.size) { i -> (previous[i] * 0.88f).coerceIn(0f, 1f) }
        }
        val norm = normalize(mags)
        val bands = groupBands(norm, bandCount)
        return smooth(previous, bands, smoothing)
    }

    /**
     * Validate stable output range [0..1] for any input.
     */
    fun isStable(bands: FloatArray): Boolean = bands.all { it in 0f..1f }
}
