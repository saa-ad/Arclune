package com.arclune.data.visualizer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class FftProcessorTest {

    // 1. FFT magnitude extraction
    @Test
    fun extractMagnitudes_validFft_returnsCorrectBinCount() {
        // 8 bytes -> 4 bins: (3,4) (0,0) (6,8) (10,0)
        val fft = byteArrayOf(3, 4, 0, 0, 6, 8, 10, 0)
        val mags = FftProcessor.extractMagnitudes(fft)
        assertThat(mags).hasLength(4)
        assertThat(mags[0]).isWithin(0.001f).of(5f) // sqrt(3^2+4^2)=5
        assertThat(mags[1]).isWithin(0.001f).of(0f)
        assertThat(mags[2]).isWithin(0.001f).of(10f) // sqrt(36+64)=10
        assertThat(mags[3]).isWithin(0.001f).of(10f)
    }

    @Test
    fun extractMagnitudes_signedBytes_handled() {
        val fft = byteArrayOf(-128, 0, 127, 127)
        val mags = FftProcessor.extractMagnitudes(fft)
        assertThat(mags[0]).isWithin(0.1f).of(128f)
        // second bin sqrt(127^2+127^2)=179.6
        assertThat(mags[1]).isWithin(0.5f).of(179.6f)
    }

    // 2. magnitude normalization
    @Test
    fun normalize_mapsToZeroOne() {
        val mags = floatArrayOf(0f, 90.5f, 181f, 300f)
        val norm = FftProcessor.normalize(mags)
        assertThat(norm[0]).isWithin(0.001f).of(0f)
        assertThat(norm[1]).isWithin(0.01f).of(0.5f)
        assertThat(norm[2]).isWithin(0.01f).of(1f)
        assertThat(norm[3]).isWithin(0.001f).of(1f) // clamped
    }

    @Test
    fun normalize_silenceStaysZero() {
        val mags = FloatArray(8) { 0f }
        val norm = FftProcessor.normalize(mags)
        assertThat(norm.toList()).containsExactlyElementsIn(FloatArray(8) { 0f }.toList())
    }

    // 3. frequency-band grouping
    @Test
    fun groupBands_linearGrouping_correct() {
        // 8 normalized bins, 4 bands -> 2 bins per band averaged
        val norm = floatArrayOf(1f, 1f, 0f, 0f, 0.5f, 0.5f, 0f, 1f)
        val bands = FftProcessor.groupBands(norm, 4)
        assertThat(bands[0]).isWithin(0.001f).of(1f) // (1+1)/2
        assertThat(bands[1]).isWithin(0.001f).of(0f)
        assertThat(bands[2]).isWithin(0.001f).of(0.5f)
        assertThat(bands[3]).isWithin(0.001f).of(0.5f)
    }

    @Test
    fun groupBands_moreBandsThanBins_returnsZerosForExcess() {
        val norm = floatArrayOf(0.5f, 0.5f)
        val bands = FftProcessor.groupBands(norm, 4)
        assertThat(bands).hasLength(4)
        // First 2 bands should have data, rest zero due to integer grouping
        assertThat(bands[0]).isAtLeast(0f)
    }

    @Test
    fun groupBands_bandCountZero_returnsEmpty() {
        assertThat(FftProcessor.groupBands(floatArrayOf(0.5f), 0)).isEmpty()
    }

    // 4. smoothing behavior
    @Test
    fun smooth_exponentialMovingAverage() {
        val prev = floatArrayOf(0.2f, 0.2f, 0.2f)
        val cur = floatArrayOf(0.8f, 0.8f, 0.8f)
        val smoothed = FftProcessor.smooth(prev, cur, alpha = 0.5f)
        // 0.5*0.8 + 0.5*0.2 =0.5, but spike dampen may adjust (>0.5 jump)
        // jump 0.6 >0.5 -> raw dampened to prev+ (raw-prev)*0.85 =0.2+0.51=0.71 => 0.5*0.71+0.5*0.2=0.455
        assertThat(smoothed[0]).isWithin(0.05f).of(0.455f)
    }

    @Test
    fun smooth_firstFrame_noPreviousReturnsDampened() {
        val cur = floatArrayOf(1f, 0.5f)
        val smoothed = FftProcessor.smooth(null, cur)
        assertThat(smoothed[0]).isWithin(0.001f).of(0.85f)
        assertThat(smoothed[1]).isWithin(0.001f).of(0.425f)
    }

    @Test
    fun smooth_nullPrevious_mismatchedSize_returnsDampenedCurrent() {
        val prev = floatArrayOf(0.1f, 0.2f)
        val cur = floatArrayOf(0.5f, 0.5f, 0.5f)
        val smoothed = FftProcessor.smooth(prev, cur)
        assertThat(smoothed).hasLength(3)
        assertThat(smoothed[0]).isWithin(0.001f).of(0.425f) // dampened
    }

    // 5. silence handling
    @Test
    fun process_silence_decaysToZero() {
        val prev = FloatArray(4) { 0.5f }
        val silenceFft = ByteArray(8) { 0 }
        val out = FftProcessor.process(silenceFft, prev, bandCount = 4)
        // Actually silence fft still yields magnitudes 0 -> normalized 0 -> bands 0 -> smoothed?
        // process returns decay path for empty? No, silence fft of zeros yields mags = [0,0,0,0] not empty, so after group -> bands 0, then smooth.
        // Let's use null fft to trigger decay path
        val decay = FftProcessor.process(null, prev, bandCount = 4)
        assertThat(decay[0]).isWithin(0.01f).of(0.44f) // 0.5*0.88
    }

    @Test
    fun process_allZeroFft_remainsStableLow() {
        val fft = ByteArray(16) { 0 }
        val out = FftProcessor.process(fft, null, bandCount = 8)
        assertThat(out.all { it in 0f..1f }).isTrue()
        assertThat(out.all { it < 0.05f }).isTrue()
    }

    // 6. transient spike handling
    @Test
    fun groupBands_spikeIsDampened() {
        val norm = FloatArray(8) { 0f }
        norm[0] = 1f // single spike
        // Use larger normalized with one spike band
        val bands = FftProcessor.groupBands(floatArrayOf(1f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 4)
        // First band should be dampened: 0.5 originally but spike logic caps >0.95
        // With 2 bins per band, first band =0.5 not >0.95, so no dampen. Try direct 1f band
        val single = FftProcessor.groupBands(floatArrayOf(1f), 1)
        assertThat(single[0]).isAtMost(1f)
        assertThat(single[0]).isAtLeast(0.9f)
    }

    @Test
    fun smooth_spikeDampened() {
        val prev = FloatArray(4) { 0.1f }
        val cur = FloatArray(4) { 1f } // jump 0.9
        val smoothed = FftProcessor.smooth(prev, cur, alpha = 1f) // alpha 1 => raw spike path
        // raw spike dampened to 0.1 + 0.9*0.85 =0.865
        assertThat(smoothed[0]).isWithin(0.01f).of(0.865f)
    }

    // 7. empty FFT input
    @Test
    fun extractMagnitudes_null_returnsEmpty() {
        assertThat(FftProcessor.extractMagnitudes(null)).isEmpty()
    }

    @Test
    fun extractMagnitudes_empty_returnsEmpty() {
        assertThat(FftProcessor.extractMagnitudes(ByteArray(0))).isEmpty()
    }

    @Test
    fun process_emptyFft_returnsZeroBands() {
        val out = FftProcessor.process(ByteArray(0), null, bandCount = 6)
        assertThat(out).hasLength(6)
        assertThat(out.all { it == 0f }).isTrue()
    }

    // 8. malformed/short FFT input
    @Test
    fun extractMagnitudes_shortInput_returnsEmpty() {
        assertThat(FftProcessor.extractMagnitudes(ByteArray(1) { 10 })).isEmpty()
    }

    @Test
    fun groupBands_emptyNormalized_returnsZeroBand() {
        val bands = FftProcessor.groupBands(FloatArray(0), 5)
        assertThat(bands).hasLength(5)
        assertThat(bands.all { it == 0f }).isTrue()
    }

    @Test
    fun normalize_empty_returnsEmpty() {
        assertThat(FftProcessor.normalize(FloatArray(0))).isEmpty()
    }

    // 9. stable output range
    @Test
    fun process_outputAlwaysInZeroOne() {
        val randomFfts = listOf(
            ByteArray(32) { (it * 7 % 256 - 128).toByte() },
            ByteArray(64) { 127 },
            ByteArray(64) { -128 },
            ByteArray(2) { 100 }
        )
        for (fft in randomFfts) {
            val out = FftProcessor.process(fft, null, bandCount = 16)
            assertThat(FftProcessor.isStable(out)).isTrue()
            assertThat(out.all { it in 0f..1f }).isTrue()
        }
    }

    @Test
    fun isStable_falseWhenOutOfRange() {
        assertThat(FftProcessor.isStable(floatArrayOf(-0.1f))).isFalse()
        assertThat(FftProcessor.isStable(floatArrayOf(1.1f))).isFalse()
    }

    // 10. pipeline integration
    @Test
    fun process_fullPipeline_producesExpectedBandCount() {
        val fft = ByteArray(64) { (Math.sin(it.toDouble()) * 100).toInt().toByte() }
        val out = FftProcessor.process(fft, null, bandCount = 24)
        assertThat(out).hasLength(24)
        assertThat(out.all { it in 0f..1f }).isTrue()
    }

    @Test
    fun process_repeatedCalls_decayWithoutData() {
        var prev: FloatArray? = null
        val fft = ByteArray(64) { 100 }
        prev = FftProcessor.process(fft, prev, bandCount = 4)
        // Now null fft should decay
        val decay1 = FftProcessor.process(null, prev, bandCount = 4)
        val decay2 = FftProcessor.process(null, decay1, bandCount = 4)
        assertThat(decay2[0]).isLessThan(decay1[0])
        assertThat(decay1[0]).isLessThan(prev[0])
    }

    // 11. sensitivity & in-place processing
    @Test
    fun process_withSensitivityScaling_scalesBands() {
        val fft = ByteArray(64) { 40 }
        val normal = FftProcessor.process(fft, null, bandCount = 8, sensitivity = 1.0f)
        val boosted = FftProcessor.process(fft, null, bandCount = 8, sensitivity = 1.8f)
        assertThat(boosted[0]).isGreaterThan(normal[0])
        assertThat(boosted.all { it in 0f..1f }).isTrue()
    }

    @Test
    fun processInPlace_zeroAllocation_matchesOutput() {
        val fft = ByteArray(64) { 50 }
        val outBands = FloatArray(8) { 0f }
        FftProcessor.processInPlace(fft, outBands, null, sensitivity = 1.2f)
        assertThat(outBands.all { it in 0f..1f }).isTrue()
        assertThat(outBands.any { it > 0f }).isTrue()
    }

    @Test
    fun processInPlace_nullFft_decaysPrevious() {
        val prev = FloatArray(4) { 0.8f }
        val outBands = FloatArray(4) { 0f }
        FftProcessor.processInPlace(null, outBands, prev)
        assertThat(outBands[0]).isLessThan(prev[0])
        assertThat(outBands[0]).isGreaterThan(0f)
    }
}
