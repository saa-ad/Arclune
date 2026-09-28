package com.arclune.data.lyrics

import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsWord
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Robust local LRC parser supporting standard and enhanced LRC timestamp formats:
 * - [mm:ss.xx]
 * - [mm:ss.xxx]
 * - Enhanced LRC inline word tags: <mm:ss.xx>word<mm:ss.xx> or <mm:ss.xx>word
 * - Multiple timestamps per line (e.g. [00:10.00][00:20.00]Repeated lyric)
 * - Offset metadata tag ([offset:+/-ms])
 * - Graceful tolerance of malformed lines, metadata, whitespace, and Unicode text
 */
@Singleton
class LrcParser @Inject constructor() {

    private val timestampRegex = Regex("""\[(\d+):(\d{2})(?:\.(\d+))?\]""")
    private val wordTagRegex = Regex("""<(\d+):(\d{2})(?:\.(\d+))?>""")
    private val offsetRegex = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
    private val metadataRegex = Regex("""^\[[a-zA-Z]+:.*\]$""")
    private val yrcLineRegex = Regex("""^\[(\d+),(\d+)\](.*)$""")
    private val yrcWordRegex = Regex("""\((\d+),(\d+)(?:,\d+)?\)([^\(\[\r\n]*)""")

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

            // 3. Support YRC format lines: [lineStartMs,lineDurationMs]...
            val yrcMatch = yrcLineRegex.matchEntire(line)
            if (yrcMatch != null) {
                val lineStartMs = (yrcMatch.groupValues[1].toLongOrNull() ?: continue) + globalOffsetMs
                val lineBody = yrcMatch.groupValues[3].trim()
                if (lineBody.isEmpty()) continue

                val wordMatches = yrcWordRegex.findAll(lineBody).toList()
                if (wordMatches.isNotEmpty()) {
                    val words = mutableListOf<LyricsWord>()
                    val textBuilder = StringBuilder()

                    for (wMatch in wordMatches) {
                        val wStart = (wMatch.groupValues[1].toLongOrNull() ?: continue) + globalOffsetMs
                        val wDuration = wMatch.groupValues[2].toLongOrNull() ?: 0L
                        val rawWord = wMatch.groupValues[3]
                        val cleanWord = rawWord.trim()

                        if (cleanWord.isNotEmpty()) {
                            words.add(LyricWord(text = cleanWord, startOffsetMs = maxOf(0L, wStart), durationMs = maxOf(0L, wDuration)))
                            if (textBuilder.isNotEmpty()) textBuilder.append(" ")
                            textBuilder.append(cleanWord)
                        }
                    }

                    val fullText = textBuilder.toString().ifEmpty { lineBody.replace(yrcWordRegex, "").trim() }
                    if (fullText.isNotEmpty()) {
                        parsedLines.add(
                            LyricsLine(
                                timestampMs = maxOf(0L, lineStartMs),
                                text = fullText,
                                endTimestampMs = words.lastOrNull()?.endMs,
                                words = words
                            )
                        )
                    }
                } else {
                    val cleanText = lineBody.trim()
                    if (cleanText.isNotEmpty()) {
                        parsedLines.add(
                            LyricsLine(
                                timestampMs = maxOf(0L, lineStartMs),
                                text = cleanText,
                                endTimestampMs = null,
                                words = emptyList()
                            )
                        )
                    }
                }
                continue
            }

            // 4. Find all line timestamps on this line
            val timestampMatches = timestampRegex.findAll(line).toList()
            if (timestampMatches.isEmpty()) {
                // Line has no valid timestamps, skip safely without crashing
                continue
            }

            // 4. Extract remainder after removing line timestamps
            val remainder = line.replace(timestampRegex, "").trim()
            if (remainder.isEmpty()) {
                // Blank lyric text (e.g. [00:30.00] with nothing else)
                continue
            }

            // 5. Parse words if enhanced LRC tags (<mm:ss.xx>) exist
            val (cleanText, words) = parseWordsFromEnhancedLine(remainder, globalOffsetMs)
            if (cleanText.isEmpty()) {
                continue
            }

            // 6. Generate a LyricLine for each line timestamp found on this line
            for (match in timestampMatches) {
                val timestampMs = parseTimestamp(match, globalOffsetMs) ?: continue
                val lineEndMs = words.lastOrNull()?.endMs

                parsedLines.add(
                    LyricsLine(
                        timestampMs = timestampMs,
                        text = cleanText,
                        endTimestampMs = lineEndMs,
                        words = words
                    )
                )
            }
        }

        // Sort resulting lyric lines chronologically by timestamp (stable sort)
        return parsedLines.sortedWith(compareBy { it.timestampMs })
    }

    private fun parseWordsFromEnhancedLine(
        content: String,
        globalOffsetMs: Long
    ): Pair<String, List<LyricsWord>> {
        val matches = wordTagRegex.findAll(content).toList()
        if (matches.isEmpty()) {
            val text = content.replace(Regex("""\s+"""), " ").trim()
            return Pair(text, emptyList())
        }

        val cleanText = content.replace(wordTagRegex, "").replace(Regex("""\s+"""), " ").trim()
        val words = mutableListOf<LyricsWord>()

        for (i in matches.indices) {
            val currentMatch = matches[i]
            val nextMatch = matches.getOrNull(i + 1)
            val segmentEnd = nextMatch?.range?.first ?: content.length
            val segmentText = content.substring(currentMatch.range.last + 1, segmentEnd)
            val wordText = segmentText.trim()

            if (wordText.isNotEmpty()) {
                val startMs = parseTimestamp(currentMatch, globalOffsetMs) ?: continue
                val endMs = if (nextMatch != null) {
                    parseTimestamp(nextMatch, globalOffsetMs) ?: (startMs + 300L)
                } else {
                    startMs + 300L
                }
                words.add(LyricWord(text = wordText, startOffsetMs = startMs, durationMs = maxOf(0L, endMs - startMs)))
            }
        }

        return Pair(cleanText, words)
    }

    private fun parseTimestamp(match: MatchResult, globalOffsetMs: Long): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        val fractionMs = parseFraction(match.groups[3]?.value)

        val calculatedMs = minutes * 60_000L + seconds * 1_000L + fractionMs + globalOffsetMs
        return calculatedMs.coerceAtLeast(0L)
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
