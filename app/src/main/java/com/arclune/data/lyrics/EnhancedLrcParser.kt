package com.arclune.data.lyrics

import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.SyncedLine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Model-first parser for Enhanced LRC files supporting:
 * - Line timestamps: [mm:ss.xx] or [mm:ss.xxx]
 * - Inline syllable timestamps: <mm:ss.xx> or <mm:ss.xxx>
 * - Clean line-level fallback when inline tags are absent
 * - Bounded duration calculation for final words
 * - Global [offset:+/-ms] tag
 * - NetEase YRC syntax: [start,dur](wStart,wDur)text
 */
@Singleton
class EnhancedLrcParser @Inject constructor() {

    companion object {
        private val TIMESTAMP_REGEX = Regex("""\[(\d+):(\d{2})(?:\.(\d+))?\]""")
        private val WORD_TAG_REGEX = Regex("""<(\d+):(\d{2})(?:\.(\d+))?>""")
        private val OFFSET_TAG_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
        private val METADATA_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*\]$""")

        private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)\](.*)$""")
        private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+)(?:,\d+)?\)([^\(\[\r\n]*)""")

        const val MIN_FINAL_WORD_DURATION_MS = 500L
        const val MAX_FINAL_WORD_DURATION_MS = 1500L
        const val DEFAULT_FINAL_WORD_DURATION_MS = 1000L
    }

    private data class ParsedToken(
        val text: String,
        val startOffsetMs: Long,
        val explicitEndOffsetMs: Long? = null
    )

    private data class IntermediateLine(
        val timestamps: List<Long>,
        val cleanText: String,
        val tokens: List<ParsedToken>,
        val isYrc: Boolean = false,
        val yrcWords: List<LyricWord> = emptyList()
    )

    fun parse(lrcContent: String?): List<SyncedLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()

        var globalOffsetMs = 0L
        OFFSET_TAG_REGEX.findAll(lrcContent).forEach { match ->
            match.groupValues[1].toLongOrNull()?.let { globalOffsetMs = it }
        }

        val lines = lrcContent.lineSequence()
        val intermediateLines = mutableListOf<IntermediateLine>()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (OFFSET_TAG_REGEX.containsMatchIn(line)) continue
            if (METADATA_TAG_REGEX.matches(line)) continue

            // 1. Check for YRC format line: [lineStartMs,lineDurationMs]...
            val yrcMatch = YRC_LINE_REGEX.matchEntire(line)
            if (yrcMatch != null) {
                val lineStartMs = (yrcMatch.groupValues[1].toLongOrNull() ?: continue) + globalOffsetMs
                val lineBody = yrcMatch.groupValues[3].trim()
                if (lineBody.isEmpty()) continue

                val wordMatches = YRC_WORD_REGEX.findAll(lineBody).toList()
                if (wordMatches.isNotEmpty()) {
                    val words = mutableListOf<LyricWord>()
                    val textBuilder = StringBuilder()

                    for (wMatch in wordMatches) {
                        val wStart = (wMatch.groupValues[1].toLongOrNull() ?: continue) + globalOffsetMs
                        val wDuration = wMatch.groupValues[2].toLongOrNull() ?: 0L
                        val cleanWord = wMatch.groupValues[3].trim()

                        if (cleanWord.isNotEmpty()) {
                            words.add(LyricWord(text = cleanWord, startOffsetMs = maxOf(0L, wStart), durationMs = maxOf(0L, wDuration)))
                            if (textBuilder.isNotEmpty()) textBuilder.append(" ")
                            textBuilder.append(cleanWord)
                        }
                    }

                    val fullText = textBuilder.toString().ifEmpty { lineBody.replace(YRC_WORD_REGEX, "").trim() }
                    if (fullText.isNotEmpty()) {
                        intermediateLines.add(
                            IntermediateLine(
                                timestamps = listOf(maxOf(0L, lineStartMs)),
                                cleanText = fullText,
                                tokens = emptyList(),
                                isYrc = true,
                                yrcWords = words
                            )
                        )
                    }
                } else {
                    val cleanText = lineBody.trim()
                    if (cleanText.isNotEmpty()) {
                        intermediateLines.add(
                            IntermediateLine(
                                timestamps = listOf(maxOf(0L, lineStartMs)),
                                cleanText = cleanText,
                                tokens = emptyList(),
                                isYrc = true,
                                yrcWords = emptyList()
                            )
                        )
                    }
                }
                continue
            }

            // 2. Standard / Enhanced LRC lines: [mm:ss.xx]
            val timestampMatches = TIMESTAMP_REGEX.findAll(line).toList()
            if (timestampMatches.isEmpty()) continue

            val lineTimestamps = timestampMatches.mapNotNull { parseTimestampToMs(it, globalOffsetMs) }
            if (lineTimestamps.isEmpty()) continue

            val remainder = line.replace(TIMESTAMP_REGEX, "").trim()
            if (remainder.isEmpty()) continue

            val (cleanText, tokens) = parseEnhancedTokens(remainder, globalOffsetMs)
            if (cleanText.isEmpty()) continue

            intermediateLines.add(
                IntermediateLine(
                    timestamps = lineTimestamps,
                    cleanText = cleanText,
                    tokens = tokens
                )
            )
        }

        // Flatten intermediate lines by timestamp and sort chronologically
        val flatList = mutableListOf<Pair<Long, IntermediateLine>>()
        for (item in intermediateLines) {
            for (ts in item.timestamps) {
                flatList.add(Pair(ts, item))
            }
        }
        flatList.sortBy { it.first }

        val result = mutableListOf<SyncedLine>()
        for (i in flatList.indices) {
            val (currentLineTime, intermediate) = flatList[i]
            val nextLineTime = flatList.getOrNull(i + 1)?.first

            if (intermediate.isYrc) {
                result.add(
                    SyncedLine(
                        timeMs = currentLineTime,
                        text = intermediate.cleanText,
                        words = intermediate.yrcWords
                    )
                )
            } else if (intermediate.tokens.isEmpty()) {
                // Line-level fallback
                result.add(
                    SyncedLine(
                        timeMs = currentLineTime,
                        text = intermediate.cleanText,
                        words = emptyList()
                    )
                )
            } else {
                // Build LyricWord instances with durations
                val words = mutableListOf<LyricWord>()
                val tokens = intermediate.tokens

                for (wIdx in tokens.indices) {
                    val currentToken = tokens[wIdx]
                    val nextToken = tokens.getOrNull(wIdx + 1)

                    val durationMs = when {
                        currentToken.explicitEndOffsetMs != null -> {
                            maxOf(0L, currentToken.explicitEndOffsetMs - currentToken.startOffsetMs)
                        }
                        nextToken != null -> {
                            maxOf(0L, nextToken.startOffsetMs - currentToken.startOffsetMs)
                        }
                        nextLineTime != null && nextLineTime > currentToken.startOffsetMs -> {
                            (nextLineTime - currentToken.startOffsetMs).coerceIn(
                                MIN_FINAL_WORD_DURATION_MS,
                                MAX_FINAL_WORD_DURATION_MS
                            )
                        }
                        else -> DEFAULT_FINAL_WORD_DURATION_MS
                    }

                    words.add(
                        LyricWord(
                            text = currentToken.text,
                            startOffsetMs = currentToken.startOffsetMs,
                            durationMs = durationMs
                        )
                    )
                }

                result.add(
                    SyncedLine(
                        timeMs = currentLineTime,
                        text = intermediate.cleanText,
                        words = words
                    )
                )
            }
        }

        return result
    }

    private fun parseEnhancedTokens(
        content: String,
        globalOffsetMs: Long
    ): Pair<String, List<ParsedToken>> {
        val matches = WORD_TAG_REGEX.findAll(content).toList()
        if (matches.isEmpty()) {
            val clean = content.replace(Regex("""\s+"""), " ").trim()
            return Pair(clean, emptyList())
        }

        val cleanText = content.replace(WORD_TAG_REGEX, "").replace(Regex("""\s+"""), " ").trim()
        val tokens = mutableListOf<ParsedToken>()

        for (i in matches.indices) {
            val currentMatch = matches[i]
            val nextMatch = matches.getOrNull(i + 1)
            val segmentEnd = nextMatch?.range?.first ?: content.length
            val segmentText = content.substring(currentMatch.range.last + 1, segmentEnd).trim()

            if (segmentText.isNotEmpty()) {
                val startMs = parseTimestampToMs(currentMatch, globalOffsetMs) ?: continue
                val explicitEndMs = if (nextMatch != null) {
                    // Check if there is another tag after nextMatch, but segmentText between nextMatch and nextMatch+1 is empty (trailing tag)
                    val afterNextStart = nextMatch.range.last + 1
                    val afterNextEnd = matches.getOrNull(i + 2)?.range?.first ?: content.length
                    val textAfterNext = content.substring(afterNextStart, afterNextEnd).trim()
                    if (textAfterNext.isEmpty()) {
                        parseTimestampToMs(nextMatch, globalOffsetMs)
                    } else null
                } else null

                tokens.add(
                    ParsedToken(
                        text = segmentText,
                        startOffsetMs = startMs,
                        explicitEndOffsetMs = explicitEndMs
                    )
                )
            }
        }

        return Pair(cleanText, tokens)
    }

    private fun parseTimestampToMs(match: MatchResult, globalOffsetMs: Long): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        val fractionStr = match.groups[3]?.value
        val fractionMs = parseFractionToMs(fractionStr)

        val totalMs = minutes * 60_000L + seconds * 1_000L + fractionMs + globalOffsetMs
        return totalMs.coerceAtLeast(0L)
    }

    private fun parseFractionToMs(fractionStr: String?): Long {
        if (fractionStr.isNullOrEmpty()) return 0L
        return when (fractionStr.length) {
            1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
            3 -> fractionStr.toLongOrNull() ?: 0L
            else -> fractionStr.take(3).toLongOrNull() ?: 0L
        }
    }
}
