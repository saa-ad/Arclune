package com.arclune.data.visualizer

import com.arclune.domain.visualizer.VisualizerState
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FftProcessorV2Test {

    @Test
    fun computeEnergies_splitsBassMidTreble() {
        // Bass-heavy spectrum
        val bands = FloatArray(24) { 0f }
        for (i in 0..4) bands[i] = 0.9f
        for (i in 5..13) bands[i] = 0.2f
        for (i in 14..23) bands[i] = 0.1f
        val e = FftProcessor.computeEnergies(bands)
        assertThat(e).hasLength(4)
        assertThat(e[0]).isWithin(0.01f).of(0.9f) // bass
        assertThat(e[1]).isWithin(0.01f).of(0.2f) // mid
        assertThat(e[2]).isWithin(0.01f).of(0.1f) // treble
        assertThat(e[3]).isGreaterThan(e[2]) // overall weighted toward bass
        assertThat(e.all { it in 0f..1f }).isTrue()
    }

    @Test
    fun computeEnergies_silenceIsZero() {
        val e = FftProcessor.computeEnergies(FloatArray(24) { 0f })
        assertThat(e.toList()).containsExactly(0f, 0f, 0f, 0f)
    }

    @Test
    fun computeEnergies_wrongSizeReturnsZeros() {
        assertThat(FftProcessor.computeEnergies(FloatArray(8) { 0.9f }).toList())
            .containsExactly(0f, 0f, 0f, 0f)
    }

    @Test
    fun decimateWaveform_preservesTemporalOrderAndBounds() {
        val ring = FloatArray(FftProcessor.PCM_RING_SIZE) { 0f }
        // Fill ring with a ramp so order is verifiable: oldest=-1, newest=+1
        for (i in ring.indices) {
            ring[i] = (i.toFloat() / (ring.size - 1) * 2f - 1f)
        }
        val out = FloatArray(VisualizerState.WAVEFORM_SIZE)
        // writePos=0 means most-recent sample is ring[size-1] (the +1 end)
        FftProcessor.decimateWaveform(ring, 0, out)
        assertThat(out).hasLength(VisualizerState.WAVEFORM_SIZE)
        assertThat(out.all { it in -1f..1f }).isTrue()
        // Newest samples are near +1 → last output should exceed first
        assertThat(out.last()).isGreaterThan(out.first())
    }

    @Test
    fun decimateWaveform_silenceStaysSilent() {
        val out = FloatArray(128) { 0.5f }
        FftProcessor.decimateWaveform(FloatArray(FftProcessor.PCM_RING_SIZE) { 0f }, 0, out)
        assertThat(out.all { it == 0f }).isTrue()
    }

    @Test
    fun decimateWaveform_clampsOutOfRange() {
        val ring = FloatArray(FftProcessor.PCM_RING_SIZE) { 5f }
        val out = FloatArray(16)
        FftProcessor.decimateWaveform(ring, 123, out)
        assertThat(out.all { it in -1f..1f }).isTrue()
    }

    @Test
    fun spectralHistory_isBounded() {
        val history = FftProcessor.SpectralHistory(maxColumns = 8)
        repeat(50) { i ->
            history.push(FloatArray(24) { (i % 10) / 10f })
        }
        assertThat(history.size).isEqualTo(8)
        assertThat(history.isBounded()).isTrue()
        assertThat(history.snapshot()).hasSize(8)
    }

    @Test
    fun spectralHistory_oldestScrollsOut() {
        val history = FftProcessor.SpectralHistory(maxColumns = 4)
        for (v in 1..6) history.push(FloatArray(24) { v.toFloat() })
        val snap = history.snapshot()
        assertThat(snap).hasSize(4)
        // Oldest retained should be v=3 (1,2 scrolled out)
        assertThat(snap.first()[0]).isWithin(0.001f).of(3f)
        assertThat(snap.last()[0]).isWithin(0.001f).of(6f)
    }

    @Test
    fun spectralHistory_clearDiscardsSeekHistory() {
        val history = FftProcessor.SpectralHistory()
        repeat(10) { history.push(FloatArray(24) { 0.5f }) }
        assertThat(history.size).isGreaterThan(0)
        history.clear()
        assertThat(history.size).isEqualTo(0)
        assertThat(history.snapshot()).isEmpty()
    }

    @Test
    fun spectralHistory_rejectsWrongBandCount() {
        val history = FftProcessor.SpectralHistory()
        history.push(FloatArray(8) { 0.5f })
        assertThat(history.size).isEqualTo(0)
    }

    @Test
    fun updateTransient_firesOnOnsetThenDecays() {
        var boost = 0f
        boost = FftProcessor.updateTransient(overall = 0.8f, previousOverall = 0.2f, previousBoost = boost)
        assertThat(boost).isWithin(0.001f).of(1f) // jump 0.6 > threshold
        val decayed = FftProcessor.updateTransient(overall = 0.8f, previousOverall = 0.8f, previousBoost = boost)
        assertThat(decayed).isLessThan(1f)
        assertThat(decayed).isGreaterThan(0f)
    }

    @Test
    fun updateTransient_staticAudioStaysLow() {
        val boost = FftProcessor.updateTransient(overall = 0.3f, previousOverall = 0.3f, previousBoost = 0f)
        assertThat(boost).isWithin(0.001f).of(0f)
    }

    @Test
    fun latencyBudget_windowAndHopAreSmall() {
        // 512-pt window @44.1k ≈ 11.6 ms — the dominant DSP latency term.
        val windowMs = FftProcessor.PCM_WINDOW_SIZE / 44100f * 1000f
        assertThat(windowMs).isLessThan(20f)
        // Ring retains only ~46 ms, never seconds.
        val ringMs = FftProcessor.PCM_RING_SIZE / 44100f * 1000f
        assertThat(ringMs).isLessThan(100f)
        // Spectrogram history bounded (64 cols), never unbounded.
        assertThat(FftProcessor.SPECTROGRAM_MAX_COLUMNS).isLessThan(128)
        // Fast smoothing is more responsive than legacy default.
        assertThat(FftProcessor.FAST_SMOOTHING).isGreaterThan(FftProcessor.DEFAULT_SMOOTHING)
        // Analysis cadence ≤32 ms keeps end-to-end well under 100 ms.
        assertThat(FftProcessor.ANALYSIS_INTERVAL_NS).isAtMost(32_000_000L)
    }

    @Test
    fun pcmFft_sineProducesLocalizedPeak() {
        // 440 Hz sine @44.1k, 512 window → peak near bin 5 (86 Hz/bin).
        val real = FloatArray(FftProcessor.PCM_WINDOW_SIZE)
        val imag = FloatArray(FftProcessor.PCM_WINDOW_SIZE)
        val mags = FloatArray(FftProcessor.PCM_BIN_COUNT)
        for (i in real.indices) {
            val angle = 2.0 * Math.PI * 440.0 * i / 44100.0
            real[i] = Math.sin(angle).toFloat() * FftProcessor.HANN_WINDOW[i]
        }
        FftProcessor.computePcmFft(real, imag, mags)
        val peak = mags.indices.maxByOrNull { mags[it] } ?: -1
        // Peak should sit in low-mid bins, not smeared across spectrum.
        assertThat(peak).isIn(listOf(3, 4, 5, 6, 7))
        assertThat(mags[peak]).isGreaterThan(0.3f)
    }
}
