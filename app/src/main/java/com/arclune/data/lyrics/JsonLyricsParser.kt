package com.arclune.data.lyrics

import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.SyncedLine
import com.google.gson.JsonParser
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Model-first parser for high-precision word-level JSON lyrics sidecars conforming
 * to the canonical Arclune / "Maikhana" schema.
 *
 * Direct deserialization into domain [SyncedLine] and [LyricWord].
 */
@Singleton
class JsonLyricsParser @Inject constructor() {

    fun parse(content: String?): List<SyncedLine> {
        if (content.isNullOrBlank()) return emptyList()

        return try {
            val root = JsonParser.parseString(content).asJsonObject
            val linesArray = root.getAsJsonArray("lines") ?: return emptyList()
            val result = mutableListOf<SyncedLine>()

            for (lineElem in linesArray) {
                if (!lineElem.isJsonObject) continue
                val lineObj = lineElem.asJsonObject
                val text = lineObj.get("text")?.asString?.trim().orEmpty()
                if (text.isEmpty()) continue

                val lineStartMs = lineObj.get("startMs")?.asLong ?: 0L
                val lineEndMs = lineObj.get("endMs")?.asLong
                val wordsList = mutableListOf<LyricWord>()
                val wordsArray = lineObj.getAsJsonArray("words")

                if (wordsArray != null) {
                    for (wordElem in wordsArray) {
                        if (!wordElem.isJsonObject) continue
                        val wordObj = wordElem.asJsonObject
                        val wText = wordObj.get("text")?.asString?.trim().orEmpty()
                        if (wText.isEmpty()) continue

                        val wStart = wordObj.get("startMs")?.asLong ?: lineStartMs
                        val wEnd = wordObj.get("endMs")?.asLong ?: wStart
                        val durationMs = maxOf(0L, wEnd - wStart)
                        val confidence = if (wordObj.has("confidence") && !wordObj.get("confidence").isJsonNull) {
                            wordObj.get("confidence").asDouble
                        } else null

                        wordsList.add(
                            LyricWord(
                                text = wText,
                                startOffsetMs = wStart,
                                durationMs = durationMs,
                                confidence = confidence
                            )
                        )
                    }
                }

                result.add(
                    SyncedLine(
                        timeMs = lineStartMs,
                        text = text,
                        words = wordsList,
                        endMs = lineEndMs
                    )
                )
            }
            result.sortedBy { it.timeMs }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
