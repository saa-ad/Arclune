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

    data class LyricsSyncResult(
        val activeLineIndex: Int,
        val activeWordIndex: Int?,
        val activeWordText: String?,
        val isInstrumentalGap: Boolean
    )

    /**
     * Resolves the complete synchronization state including active line index,
     * active word index, active word text, and whether playback is currently in an
     * instrumental gap.
     */
    fun resolveSyncState(lyrics: List<LyricsLine>, playbackPositionMs: Long): LyricsSyncResult {
        val lineIndex = getActiveLineIndex(lyrics, playbackPositionMs)
        if (lineIndex < 0 || lineIndex >= lyrics.size) {
            return LyricsSyncResult(
                activeLineIndex = -1,
                activeWordIndex = null,
                activeWordText = null,
                isInstrumentalGap = lyrics.isNotEmpty()
            )
        }

        val line = lyrics[lineIndex]
        val lineEnd = line.endTimestampMs

        // If current position exceeds explicit line endMs and next line has not started yet -> instrumental gap
        if (lineEnd != null && playbackPositionMs > lineEnd) {
            val nextLine = lyrics.getOrNull(lineIndex + 1)
            if (nextLine == null || playbackPositionMs < nextLine.timestampMs) {
                return LyricsSyncResult(
                    activeLineIndex = lineIndex,
                    activeWordIndex = null,
                    activeWordText = null,
                    isInstrumentalGap = true
                )
            }
        }

        if (line.words.isEmpty()) {
            return LyricsSyncResult(
                activeLineIndex = lineIndex,
                activeWordIndex = null,
                activeWordText = null,
                isInstrumentalGap = false
            )
        }

        // Before first word in the line
        if (playbackPositionMs < line.words.first().startMs) {
            return LyricsSyncResult(
                activeLineIndex = lineIndex,
                activeWordIndex = null,
                activeWordText = null,
                isInstrumentalGap = true
            )
        }

        // Check each word
        for (i in line.words.indices) {
            val w = line.words[i]
            if (playbackPositionMs in w.startMs..w.endMs) {
                return LyricsSyncResult(
                    activeLineIndex = lineIndex,
                    activeWordIndex = i,
                    activeWordText = w.text,
                    isInstrumentalGap = false
                )
            }
            // Micro-gap between word i and word i+1
            if (i + 1 < line.words.size) {
                val nextW = line.words[i + 1]
                if (playbackPositionMs > w.endMs && playbackPositionMs < nextW.startMs) {
                    return if (nextW.startMs - w.endMs <= 200) {
                        LyricsSyncResult(
                            activeLineIndex = lineIndex,
                            activeWordIndex = i,
                            activeWordText = w.text,
                            isInstrumentalGap = false
                        )
                    } else {
                        LyricsSyncResult(
                            activeLineIndex = lineIndex,
                            activeWordIndex = null,
                            activeWordText = null,
                            isInstrumentalGap = true
                        )
                    }
                }
            }
        }

        // Past the last word in this line
        val lastWord = line.words.last()
        if (playbackPositionMs > lastWord.endMs) {
            return LyricsSyncResult(
                activeLineIndex = lineIndex,
                activeWordIndex = null,
                activeWordText = null,
                isInstrumentalGap = true
            )
        }

        return LyricsSyncResult(
            activeLineIndex = lineIndex,
            activeWordIndex = null,
            activeWordText = null,
            isInstrumentalGap = false
        )
    }
}
