package com.arclune.data.lyrics

import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.SyncedLine
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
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

                        // Phase 1.4: never invent word timings. A word without
                        // an explicit startMs carries no timing evidence — keep
                        // the line (as line-only if no timed words remain)
                        // rather than fabricating a 0-duration word that would
                        // flip the line to fake word-sync downstream.
                        val wStart = wordObj.get("startMs")?.asLong ?: continue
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
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }
}
