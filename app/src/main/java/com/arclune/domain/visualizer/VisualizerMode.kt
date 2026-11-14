package com.arclune.domain.visualizer

/**
 * Visualizer V2 rendering modes.
 *
 * Final set (exactly five):
 * 1. Spectrum Bars — frequency distribution bars
 * 2. Waveform — genuine recent PCM shape
 * 3. Spectrogram — scrolling time/frequency energy history
 * 4. Frequency Landscape — continuous spectral terrain
 * 5. Audio Halo — radial spectrum surrounding album artwork
 *
 * Each mode renders the same shared [VisualizerState] analysis data differently.
 * Mode selection is deterministic and persisted via SettingsRepository.
 *
 * Removed V1 modes (CIRCULAR_SPECTRUM, ARC_SPECTRUM, MINIMAL_PARTICLES) are
 * intentionally absent. See [migrateLegacyIndex] for DataStore migration.
 */
enum class VisualizerMode(val index: Int, val displayName: String) {
    SPECTRUM_BARS(0, "Spectrum Bars"),
    WAVEFORM(1, "Waveform"),
    SPECTROGRAM(2, "Spectrogram"),
    FREQUENCY_LANDSCAPE(3, "Frequency Landscape"),
    AUDIO_HALO(4, "Audio Halo");

    companion object {
        private val byIndex = values().associateBy { it.index }

        /** Resolve a persisted new-schema index; invalid values fall back to spectrum. */
        fun fromIndex(index: Int): VisualizerMode =
            byIndex[index] ?: SPECTRUM_BARS

        /**
         * Migrate a V1 persisted index to its V2 equivalent.
         *
         * V1 layout: 0=SPECTRUM_BARS, 1=CIRCULAR(obsolete), 2=ARC(obsolete),
         * 3=WAVEFORM, 4=PARTICLES(obsolete).
         * V2 layout: 0=SPECTRUM_BARS, 1=WAVEFORM, 2=SPECTROGRAM,
         * 3=FREQUENCY_LANDSCAPE, 4=AUDIO_HALO.
         *
         * Kept modes preserve intent (0→SPECTRUM, 3→WAVEFORM);
         * obsolete modes collapse to SPECTRUM_BARS (never invalid).
         */
        fun migrateLegacyIndex(legacyIndex: Int): VisualizerMode = when (legacyIndex) {
            0 -> SPECTRUM_BARS
            3 -> WAVEFORM
            // New-schema values that coincide with legacy obsolete slots are
            // only reachable post-migration; treat unknown/out-of-range as default.
            1 -> SPECTRUM_BARS
            2 -> SPECTRUM_BARS
            4 -> SPECTRUM_BARS
            else -> SPECTRUM_BARS
        }

        /** Schema version for one-time DataStore migration (1=V1, 2=V2). */
        const val SCHEMA_VERSION_V2 = 2
    }
}