package com.arclune.domain.lyrics

import com.arclune.domain.model.LyricsLine

/**
 * Pure domain logic for resolving the currently active lyric line based on playback position.
 */
object LyricsSynchronizer {

    /**
     * Resolves the active lyric line index for a given playback position in milliseconds.
     *
     * Rules:
     * - empty lyrics -> -1
     * - position before the first timestamp -> -1
     * - active line is the latest line with timestampMs <= playbackPositionMs
     * - next lyric becomes active exactly at its timestamp
     * - position beyond the final timestamp keeps the final lyric active
     *
     * @param lyrics Chronologically sorted list of [LyricsLine]s.
     * @param playbackPositionMs Current playback position in milliseconds.
     * @return 0-based index of the active lyric line, or -1 if no line is active.
     */
    fun getActiveLineIndex(lyrics: List<LyricsLine>, playbackPositionMs: Long): Int {
        if (lyrics.isEmpty()) return -1
        if (playbackPositionMs < lyrics[0].timestampMs) return -1

        // Binary search for the latest line where timestampMs <= playbackPositionMs
        var low = 0
        var high = lyrics.size - 1
        var activeIndex = -1

        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lyrics[mid].timestampMs <= playbackPositionMs) {
                activeIndex = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }

        return activeIndex
    }
}
