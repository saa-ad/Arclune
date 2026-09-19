package com.arclune.domain.visualizer

/**
 * Immutable UI state for the real-time FFT visualizer.
 *
 * @property bands normalized amplitudes in [0..1], size = bandCount (default 24)
 * @property isActive true when visualizer is attached and capturing real audio
 */
data class VisualizerState(
    val bands: FloatArray = FloatArray(DEFAULT_BANDS) { 0f },
    val isActive: Boolean = false
) {
    companion object {
        const val DEFAULT_BANDS = 24
        const val IDLE_BANDS = 24
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as VisualizerState
        if (!bands.contentEquals(other.bands)) return false
        if (isActive != other.isActive) return false
        return true
    }

    override fun hashCode(): Int {
        var result = bands.contentHashCode()
        result = 31 * result + isActive.hashCode()
        return result
    }
}
