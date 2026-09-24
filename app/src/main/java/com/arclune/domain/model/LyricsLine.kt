package com.arclune.domain.model

data class LyricsWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val confidence: Double? = null
)

data class LyricsLine(
    val timestampMs: Long,
    val text: String,
    val endTimestampMs: Long? = null,
    val words: List<LyricsWord> = emptyList()
)
