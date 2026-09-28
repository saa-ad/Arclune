package com.arclune.data.lyrics

import com.arclune.domain.model.SyncedLine

/**
 * Canonical serializer formatting the in-memory domain model ([SyncedLine], [LyricWord])
 * into valid Enhanced LRC text with line `[mm:ss.xx]` and syllable `<mm:ss.xx>` stamps.
 */
object EnhancedLrcSerializer {

    fun serialize(lines: List<SyncedLine>): String {
        if (lines.isEmpty()) return ""

        val sb = StringBuilder()
        for (i in lines.indices) {
            val line = lines[i]
            val lineTimeStr = formatTime(line.timeMs)

            if (line.words.isNotEmpty()) {
                sb.append("[$lineTimeStr]")
                for (word in line.words) {
                    val wordTimeStr = formatTime(word.startOffsetMs)
                    sb.append(" <$wordTimeStr> ${word.text}")
                }
                // Append trailing tag to preserve exact final word duration
                val lastWord = line.words.last()
                val lastWordEndMs = lastWord.startOffsetMs + lastWord.durationMs
                sb.append(" <${formatTime(lastWordEndMs)}>")
            } else {
                sb.append("[$lineTimeStr] ${line.text}")
            }

            if (i < lines.lastIndex) {
                sb.append("\n")
            }
        }

        return sb.toString()
    }

    fun formatTime(timeMs: Long): String {
        val nonNegative = maxOf(0L, timeMs)
        val totalSeconds = nonNegative / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        val hundredths = (nonNegative % 1000L) / 10L
        return "%02d:%02d.%02d".format(minutes, seconds, hundredths)
    }
}
