package com.arclune.domain.visualizer

/**
 * Visualizer rendering modes as specified in the ARCLUNE Design Sheet.
 *
 * Each mode renders the same [VisualizerState] bands data differently.
 * Mode selection is deterministic and persisted via SettingsRepository.
 */
enum class VisualizerMode(val index: Int, val displayName: String) {
    SPECTRUM_BARS(0, "Spectrum Bars"),
    CIRCULAR_SPECTRUM(1, "Circular Spectrum"),
    ARC_SPECTRUM(2, "Arc Spectrum"),
    WAVEFORM(3, "Waveform"),
    MINIMAL_PARTICLES(4, "Minimal Particles");

    companion object {
        private val byIndex = values().associateBy { it.index }

        fun fromIndex(index: Int): VisualizerMode = byIndex.getOrDefault(index.coerceIn(0, values().lastIndex), SPECTRUM_BARS)
    }
}