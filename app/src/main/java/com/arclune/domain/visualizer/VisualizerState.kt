package com.arclune.domain.visualizer

/**
 * Immutable UI snapshot for the Visualizer V2 shared analysis pipeline.
 *
 * Single producer ([com.arclune.domain.visualizer.VisualizerController] backed by
 * [com.arclune.data.visualizer.PcmVisualizerController]) publishes; all five
 * renderers consume the same snapshot — no per-visualizer FFT.
 *
 * @property bands 24 log-spaced normalized spectrum magnitudes in [0..1].
 * @property waveform recent mono PCM decimated to [WAVEFORM_SIZE] samples in [-1..1].
 *   Genuine signal shape for the Waveform renderer (not derived from bands).
 * @property bassEnergy mean of low bands (kick/bass) in [0..1].
 * @property midEnergy mean of mid bands (vocals) in [0..1].
 * @property trebleEnergy mean of high bands (cymbals/air) in [0..1].
 * @property overallEnergy mean of all bands in [0..1].
 * @property transientBoost decayed onset detector in [0..1]; 1 = fresh transient.
 * @property frameSeq monotonically increasing analysis frame sequence; renderers use
 *   it to append exactly one spectrogram column per new frame.
 * @property isActive true when publishing live audio analysis.
 */
data class VisualizerState(
    val bands: FloatArray = FloatArray(DEFAULT_BANDS) { 0f },
    val waveform: FloatArray = FloatArray(WAVEFORM_SIZE) { 0f },
    val bassEnergy: Float = 0f,
    val midEnergy: Float = 0f,
    val trebleEnergy: Float = 0f,
    val overallEnergy: Float = 0f,
    val transientBoost: Float = 0f,
    val frameSeq: Long = 0L,
    val isActive: Boolean = false
) {
    companion object {
        const val DEFAULT_BANDS = 24
        const val IDLE_BANDS = 24
        const val WAVEFORM_SIZE = 128
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as VisualizerState
        if (!bands.contentEquals(other.bands)) return false
        if (!waveform.contentEquals(other.waveform)) return false
        if (bassEnergy != other.bassEnergy) return false
        if (midEnergy != other.midEnergy) return false
        if (trebleEnergy != other.trebleEnergy) return false
        if (overallEnergy != other.overallEnergy) return false
        if (transientBoost != other.transientBoost) return false
        if (frameSeq != other.frameSeq) return false
        if (isActive != other.isActive) return false
        return true
    }

    override fun hashCode(): Int {
        var result = bands.contentHashCode()
        result = 31 * result + waveform.contentHashCode()
        result = 31 * result + bassEnergy.hashCode()
        result = 31 * result + midEnergy.hashCode()
        result = 31 * result + trebleEnergy.hashCode()
        result = 31 * result + overallEnergy.hashCode()
        result = 31 * result + transientBoost.hashCode()
        result = 31 * result + frameSeq.hashCode()
        result = 31 * result + isActive.hashCode()
        return result
    }
}
