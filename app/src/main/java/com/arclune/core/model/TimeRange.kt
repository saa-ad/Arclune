package com.arclune.core.model

data class TimeRange(
    val startMs: Long,
    val endMs: Long
) {
    init {
        require(startMs >= 0) { "startMs must be non-negative" }
        require(endMs >= startMs) { "endMs must be >= startMs" }
    }

    val durationMs: Long get() = endMs - startMs

    operator fun contains(positionMs: Long): Boolean = positionMs in startMs..endMs
}
