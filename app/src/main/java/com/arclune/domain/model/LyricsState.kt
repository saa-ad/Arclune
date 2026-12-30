package com.arclune.domain.model

/**
 * Represents the resolved state of lyrics for the currently playing track.
 * Prioritizes synchronized (LRC/YRC/JSON) lyrics over plain text.
 */
sealed class LyricsState {
    data class Synced(
        val lines: List<SyncedLine>,
        val offsetMs: Long = 0L,
        val hasWordLevelSync: Boolean = lines.any { it.words.isNotEmpty() }
    ) : LyricsState()

    data class Plain(val text: String) : LyricsState()
    object Unavailable : LyricsState()
    object NotFound : LyricsState()

    // Rich retrieval states for transparent user feedback
    data class Searching(val message: String = "Searching for lyrics...") : LyricsState()
    data class TryingAnotherSource(val providerName: String, val message: String = "Trying another lyrics source...") : LyricsState()
    data class TemporarilyUnavailable(val message: String = "Lyrics temporarily unavailable") : LyricsState()
}

/**
 * A single timestamped line of synchronized lyrics, optionally containing syllable/word-level timings.
 * Single source of truth across all lyrics engines and renderers.
 *
 * @param timeMs The start time of this line in milliseconds.
 * @param text The lyric text for this line.
 * @param words Optional syllable/word-level breakdown for karaoke sync.
 */
data class SyncedLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val endMs: Long? = null
)
