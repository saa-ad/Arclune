package com.arclune.domain.model

class VisualizerFrame(
    val magnitudes: FloatArray,
    val timestamp: Long = System.currentTimeMillis()
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as VisualizerFrame
        return magnitudes.contentEquals(other.magnitudes)
    }

    override fun hashCode(): Int = magnitudes.contentHashCode()
}
