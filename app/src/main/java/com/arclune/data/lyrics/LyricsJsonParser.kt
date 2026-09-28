package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsLine
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Legacy adapter delegating to [JsonLyricsParser] to provide [LyricsLine] for older caller APIs.
 */
@Singleton
class LyricsJsonParser @Inject constructor(
    private val jsonLyricsParser: JsonLyricsParser
) {

    constructor() : this(JsonLyricsParser())

    fun parse(content: String?): List<LyricsLine> {
        val syncedLines = jsonLyricsParser.parse(content)
        return syncedLines.map { line ->
            LyricsLine(
                timestampMs = line.timeMs,
                text = line.text,
                endTimestampMs = line.endMs ?: line.words.lastOrNull()?.let { it.startOffsetMs + it.durationMs },
                words = line.words
            )
        }
    }
}
