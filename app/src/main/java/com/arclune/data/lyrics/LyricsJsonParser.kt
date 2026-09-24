package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsWord
import com.google.gson.JsonParser
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parses word-level lyrics JSON files conforming to the Arclune Lyrics schema:
 * {
 *   "title": "...",
 *   "artist": "...",
 *   "durationMs": 147725,
 *   "lines": [
 *     {
 *       "text": "...",
 *       "startMs": 18070,
 *       "endMs": 23020,
 *       "words": [
 *         { "text": "...", "startMs": 18070, "endMs": 18840, "confidence": 0.95 }
 *       ]
 *     }
 *   ]
 * }
 */
@Singleton
class LyricsJsonParser @Inject constructor() {

    fun parse(content: String?): List<LyricsLine> {
        if (content.isNullOrBlank()) return emptyList()

        return try {
            val root = JsonParser.parseString(content).asJsonObject
            val linesArray = root.getAsJsonArray("lines") ?: return emptyList()
            val result = mutableListOf<LyricsLine>()

            for (lineElem in linesArray) {
                if (!lineElem.isJsonObject) continue
                val lineObj = lineElem.asJsonObject
                val text = lineObj.get("text")?.asString?.trim().orEmpty()
                if (text.isEmpty()) continue

                val startMs = lineObj.get("startMs")?.asLong ?: 0L
                val endMs = if (lineObj.has("endMs") && !lineObj.get("endMs").isJsonNull) {
                    lineObj.get("endMs").asLong
                } else null

                val wordsList = mutableListOf<LyricsWord>()
                val wordsArray = lineObj.getAsJsonArray("words")
                if (wordsArray != null) {
                    for (wordElem in wordsArray) {
                        if (!wordElem.isJsonObject) continue
                        val wordObj = wordElem.asJsonObject
                        val wText = wordObj.get("text")?.asString?.trim().orEmpty()
                        if (wText.isEmpty()) continue
                        val wStart = wordObj.get("startMs")?.asLong ?: startMs
                        val wEnd = wordObj.get("endMs")?.asLong ?: wStart
                        val conf = if (wordObj.has("confidence") && !wordObj.get("confidence").isJsonNull) {
                            wordObj.get("confidence").asDouble
                        } else null

                        wordsList.add(
                            LyricsWord(
                                text = wText,
                                startMs = wStart,
                                endMs = wEnd,
                                confidence = conf
                            )
                        )
                    }
                }

                result.add(
                    LyricsLine(
                        timestampMs = startMs,
                        text = text,
                        endTimestampMs = endMs,
                        words = wordsList
                    )
                )
            }
            result.sortedBy { it.timestampMs }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
