package com.arclune.domain.visualizer

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VisualizerModeV2Test {

    @Test
    fun exactlyFiveModesExist() {
        val modes = VisualizerMode.values()
        assertThat(modes).hasLength(5)
    }

    @Test
    fun finalSet_containsExpectedModesInOrder() {
        val modes = VisualizerMode.values()
        assertThat(modes[0]).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(modes[1]).isEqualTo(VisualizerMode.WAVEFORM)
        assertThat(modes[2]).isEqualTo(VisualizerMode.SPECTROGRAM)
        assertThat(modes[3]).isEqualTo(VisualizerMode.FREQUENCY_LANDSCAPE)
        assertThat(modes[4]).isEqualTo(VisualizerMode.AUDIO_HALO)
    }

    @Test
    fun indices_areZeroThroughFour() {
        assertThat(VisualizerMode.SPECTRUM_BARS.index).isEqualTo(0)
        assertThat(VisualizerMode.WAVEFORM.index).isEqualTo(1)
        assertThat(VisualizerMode.SPECTROGRAM.index).isEqualTo(2)
        assertThat(VisualizerMode.FREQUENCY_LANDSCAPE.index).isEqualTo(3)
        assertThat(VisualizerMode.AUDIO_HALO.index).isEqualTo(4)
    }

    @Test
    fun displayNames_matchSpec() {
        assertThat(VisualizerMode.SPECTRUM_BARS.displayName).isEqualTo("Spectrum Bars")
        assertThat(VisualizerMode.WAVEFORM.displayName).isEqualTo("Waveform")
        assertThat(VisualizerMode.SPECTROGRAM.displayName).isEqualTo("Spectrogram")
        assertThat(VisualizerMode.FREQUENCY_LANDSCAPE.displayName).isEqualTo("Frequency Landscape")
        assertThat(VisualizerMode.AUDIO_HALO.displayName).isEqualTo("Audio Halo")
    }

    @Test
    fun fromIndex_resolvesAllValid() {
        assertThat(VisualizerMode.fromIndex(0)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(VisualizerMode.fromIndex(1)).isEqualTo(VisualizerMode.WAVEFORM)
        assertThat(VisualizerMode.fromIndex(2)).isEqualTo(VisualizerMode.SPECTROGRAM)
        assertThat(VisualizerMode.fromIndex(3)).isEqualTo(VisualizerMode.FREQUENCY_LANDSCAPE)
        assertThat(VisualizerMode.fromIndex(4)).isEqualTo(VisualizerMode.AUDIO_HALO)
    }

    @Test
    fun fromIndex_invalidFallsBackToSpectrum() {
        assertThat(VisualizerMode.fromIndex(-1)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(VisualizerMode.fromIndex(99)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(VisualizerMode.fromIndex(Int.MIN_VALUE)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(VisualizerMode.fromIndex(Int.MAX_VALUE)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
    }

    @Test
    fun obsoleteModes_areNotSelectable() {
        val names = VisualizerMode.values().map { it.name }
        assertThat(names).doesNotContain("CIRCULAR_SPECTRUM")
        assertThat(names).doesNotContain("ARC_SPECTRUM")
        assertThat(names).doesNotContain("MINIMAL_PARTICLES")
        val display = VisualizerMode.values().map { it.displayName }
        assertThat(display).doesNotContain("Circular Spectrum")
        assertThat(display).doesNotContain("Arc Spectrum")
        assertThat(display).doesNotContain("Minimal Particles")
    }

    @Test
    fun migrateLegacyIndex_keptModesPreserveIntent() {
        // V1 0=SPECTRUM → V2 SPECTRUM
        assertThat(VisualizerMode.migrateLegacyIndex(0)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        // V1 3=WAVEFORM → V2 WAVEFORM (index remapped 3→1)
        assertThat(VisualizerMode.migrateLegacyIndex(3)).isEqualTo(VisualizerMode.WAVEFORM)
    }

    @Test
    fun migrateLegacyIndex_obsoleteCollapsesToSpectrum() {
        // V1 1=CIRCULAR, 2=ARC, 4=PARTICLES → default
        assertThat(VisualizerMode.migrateLegacyIndex(1)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(VisualizerMode.migrateLegacyIndex(2)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(VisualizerMode.migrateLegacyIndex(4)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
    }

    @Test
    fun migrateLegacyIndex_outOfRangeNeverInvalid() {
        assertThat(VisualizerMode.migrateLegacyIndex(-5)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        assertThat(VisualizerMode.migrateLegacyIndex(42)).isEqualTo(VisualizerMode.SPECTRUM_BARS)
        // Migrated result is always resolvable via fromIndex
        for (legacy in -2..7) {
            val migrated = VisualizerMode.migrateLegacyIndex(legacy)
            assertThat(VisualizerMode.fromIndex(migrated.index)).isEqualTo(migrated)
        }
    }
}
