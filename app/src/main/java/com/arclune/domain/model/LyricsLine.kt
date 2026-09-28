package com.arclune.domain.model

/**
 * In-memory syllable/word-level timing node.
 * Single source of truth for synchronized lyrics across all parsers, engines, and renderers.
 *
 * @param text The syllable or word text.
 * @param startOffsetMs Milliseconds offset where this syllable begins.
 * @param durationMs Duration of this syllable in milliseconds.
 */
data class LyricWord(
    val text: String,
    val startOffsetMs: Long,
    val durationMs: Long,
    val confidence: Double? = null
) {
    // Backwards-compatible convenience properties
    val startMs: Long get() = startOffsetMs
    val endMs: Long get() = startOffsetMs + durationMs

    companion object {
        fun fromStartEnd(text: String, startMs: Long, endMs: Long, confidence: Double? = null): LyricWord {
            return LyricWord(
                text = text,
                startOffsetMs = startMs,
                durationMs = maxOf(0L, endMs - startMs),
                confidence = confidence
            )
        }
    }
}

/**
 * Typealias for seamless backwards compatibility with earlier codebase references.
 */
typealias LyricsWord = LyricWord

data class LyricsLine(
    val timestampMs: Long,
    val text: String,
    val endTimestampMs: Long? = null,
    val words: List<LyricWord> = emptyList()
)
