package com.arclune.data.lyrics

import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.SyncedLine
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EnhancedLrcSerializerTest {

    private val parser = EnhancedLrcParser()

    @Test
    fun serialize_emptyList_returnsEmptyString() {
        assertThat(EnhancedLrcSerializer.serialize(emptyList())).isEmpty()
    }

    @Test
    fun serialize_lineLevelOnly_formatsStandardLrc() {
        val lines = listOf(
            SyncedLine(timeMs = 12000L, text = "Line one"),
            SyncedLine(timeMs = 24500L, text = "Line two")
        )

        val lrc = EnhancedLrcSerializer.serialize(lines)
        val expected = "[00:12.00] Line one\n[00:24.50] Line two"
        assertThat(lrc).isEqualTo(expected)

        // Parse back
        val parsed = parser.parse(lrc)
        assertThat(parsed).hasSize(2)
        assertThat(parsed[0].timeMs).isEqualTo(12000L)
        assertThat(parsed[0].text).isEqualTo("Line one")
        assertThat(parsed[0].words).isEmpty()

        assertThat(parsed[1].timeMs).isEqualTo(24500L)
        assertThat(parsed[1].text).isEqualTo("Line two")
        assertThat(parsed[1].words).isEmpty()
    }

    @Test
    fun serialize_withWords_roundTripFidelity() {
        val original = listOf(
            SyncedLine(
                timeMs = 10000L,
                text = "Oh Jaana",
                words = listOf(
                    LyricWord(text = "Oh", startOffsetMs = 10000L, durationMs = 800L),
                    LyricWord(text = "Jaana", startOffsetMs = 10800L, durationMs = 1200L)
                )
            ),
            SyncedLine(
                timeMs = 15000L,
                text = "Rehta Hoon",
                words = listOf(
                    LyricWord(text = "Rehta", startOffsetMs = 15000L, durationMs = 900L),
                    LyricWord(text = "Hoon", startOffsetMs = 15900L, durationMs = 1100L)
                )
            )
        )

        val serialized = EnhancedLrcSerializer.serialize(original)
        val deserialized = parser.parse(serialized)

        assertThat(deserialized).hasSize(2)

        for (i in original.indices) {
            val origLine = original[i]
            val deserLine = deserialized[i]

            assertThat(deserLine.timeMs).isEqualTo(origLine.timeMs)
            assertThat(deserLine.text).isEqualTo(origLine.text)
            assertThat(deserLine.words).hasSize(origLine.words.size)

            for (w in origLine.words.indices) {
                val origWord = origLine.words[w]
                val deserWord = deserLine.words[w]

                assertThat(deserWord.text).isEqualTo(origWord.text)
                assertThat(deserWord.startOffsetMs).isEqualTo(origWord.startOffsetMs)
                assertThat(deserWord.durationMs).isEqualTo(origWord.durationMs)
            }
        }
    }
}
