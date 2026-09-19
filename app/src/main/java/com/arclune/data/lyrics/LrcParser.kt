package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsLine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Robust local LRC parser supporting standard LRC timestamp formats:
 * - [mm:ss.xx]
 * - [mm:ss.xxx]
 * - Multiple timestamps per line (e.g. [00:10.00][00:20.00]Repeated lyric)
 * - Offset metadata tag ([offset:+/-ms])
 * - Graceful tolerance of malformed lines, metadata, whitespace, and Unicode text
 */
@Singleton
class LrcParser @Inject constructor() {

    private val timestampRegex = Regex("""\[(\d+):(\d{2})(?:\.(\d+))?\]""")
    private val offsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
    private val metadataRegex = Regex("""^\[[a-zA-Z]+:.*\]$""")

    fun parse(lrcContent: String?): List<LyricsLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()

        // Extract global offset first so it applies regardless of where the tag appears.
        // LRC spec defines [offset:] as global; earlier implementation applied only to
        // subsequent lines. Take the last offset declaration if multiple exist.
        var globalOffsetMs = 0L
        offsetRegex.findAll(lrcContent).forEach { m ->
            m.groupValues[1].toLongOrNull()?.let { globalOffsetMs = it }
        }

        val lines = lrcContent.lineSequence()
        val parsedLines = mutableListOf<LyricsLine>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // 1. Skip offset lines entirely — already extracted globally above
            if (offsetRegex.containsMatchIn(line)) {
                continue
            }

            // 2. Ignore non-timestamp metadata tags safely: [ar:Artist], [ti:Title], etc.
            if (metadataRegex.matches(line)) {
                continue
            }

            // 3. Find all timestamps on this line
            val timestampMatches = timestampRegex.findAll(line).toList()
            if (timestampMatches.isEmpty()) {
                // Line has no valid timestamps, skip safely without crashing
                continue
            }

            // 4. Extract lyric text by removing all timestamp brackets
            val text = line.replace(timestampRegex, "").trim()
            if (text.isEmpty()) {
                // Blank lyric text (e.g. [00:30.00] with nothing else)
                continue
            }

            // 5. Generate a LyricLine for each timestamp found on this line
            for (match in timestampMatches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: continue
                val seconds = match.groupValues[2].toLongOrNull() ?: continue
                val fractionMs = parseFraction(match.groups[3]?.value)

                val calculatedMs = minutes * 60_000L + seconds * 1_000L + fractionMs + globalOffsetMs
                val timestampMs = calculatedMs.coerceAtLeast(0L)

                parsedLines.add(LyricsLine(timestampMs = timestampMs, text = text))
            }
        }

        // Sort resulting lyric lines chronologically by timestamp (stable sort)
        return parsedLines.sortedWith(compareBy { it.timestampMs })
    }

    private fun parseFraction(fractionStr: String?): Long {
        if (fractionStr.isNullOrEmpty()) return 0L
        return when (fractionStr.length) {
            1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
            3 -> fractionStr.toLongOrNull() ?: 0L
            else -> fractionStr.take(3).toLongOrNull() ?: 0L
        }
    }
}
