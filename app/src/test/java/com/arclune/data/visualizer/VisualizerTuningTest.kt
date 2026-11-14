package com.arclune.data.visualizer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VisualizerTuningTest {

    @Test
    fun perceptualGain_silenceStaysZero() {
        assertThat(FftProcessor.applyPerceptualGain(0f)).isWithin(0.0001f).of(0f)
        assertThat(FftProcessor.applyPerceptualGain(0.005f)).isWithin(0.0001f).of(0f)
        assertThat(FftProcessor.applyPerceptualGain(FftProcessor.PERCEPTUAL_NOISE_FLOOR)).isWithin(0.0001f).of(0f)
    }

    @Test
    fun perceptualGain_quietLiftsButStaysRestrained() {
        val quiet = FftProcessor.applyPerceptualGain(0.03f)
        // Clearly visible vs raw, but nowhere near maximum.
        assertThat(quiet).isGreaterThan(0.10f)
        assertThat(quiet).isLessThan(0.55f)
    }

    @Test
    fun perceptualGain_midContentClearlyVisible() {
        val mid = FftProcessor.applyPerceptualGain(0.15f)
        assertThat(mid).isGreaterThan(0.35f)
        assertThat(mid).isLessThan(0.95f)
        // Monotonic: louder in → louder out.
        assertThat(mid).isGreaterThan(FftProcessor.applyPerceptualGain(0.03f))
    }

    @Test
    fun perceptualGain_loudCompressesToHeadroom() {
        val loud = FftProcessor.applyPerceptualGain(0.8f)
        assertThat(loud).isAtMost(1f)
        assertThat(loud).isGreaterThan(0.85f)
        assertThat(FftProcessor.applyPerceptualGain(1f)).isWithin(0.0001f).of(1f)
    }

    @Test
    fun perceptualGain_expressiveButNotPegged() {
        // Sweep: no input pegs except true full-scale; dynamics preserved.
        var pegged = 0
        var prev = -1f
        for (i in 0..100) {
            val out = FftProcessor.applyPerceptualGain(i / 100f)
            assertThat(out).isWithin(0.0001f).of(out.coerceIn(0f, 1f))
            assertThat(out).isAtLeast(prev)
            prev = out
            if (out >= 1f && i < 100) pegged++
        }
        // Only the top of the range may clamp — mids keep dynamic range.
        assertThat(FftProcessor.applyPerceptualGain(0.5f)).isLessThan(1f)
        assertThat(pegged).isLessThan(30)
    }

    @Test
    fun pipelineConstants_latencyUnchanged() {
        assertThat(FftProcessor.PCM_WINDOW_SIZE).isEqualTo(512)
        assertThat(FftProcessor.PCM_RING_SIZE).isEqualTo(2048)
        assertThat(FftProcessor.WAVEFORM_OUT_SIZE).isEqualTo(128)
        assertThat(FftProcessor.SPECTROGRAM_MAX_COLUMNS).isEqualTo(64)
        assertThat(FftProcessor.ANALYSIS_INTERVAL_NS).isEqualTo(16_000_000L)
    }

    @Test
    fun transientThreshold_firesOnMusicalOnsets() {
        // Bass-hit sized jump fires.
        assertThat(FftProcessor.updateTransient(0.5f, 0.3f, 0f)).isWithin(0.0001f).of(1f)
        // Noise-floor shimmer does not.
        assertThat(FftProcessor.updateTransient(0.31f, 0.30f, 0f)).isLessThan(0.5f)
    }
}
