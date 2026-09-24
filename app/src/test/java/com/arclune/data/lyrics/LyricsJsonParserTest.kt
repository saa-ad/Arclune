package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsJsonParserTest {

    private val parser = LyricsJsonParser()

    @Test
    fun parse_nullOrEmpty_returnsEmptyList() {
        assertThat(parser.parse(null)).isEmpty()
        assertThat(parser.parse("")).isEmpty()
        assertThat(parser.parse("   ")).isEmpty()
    }

    @Test
    fun parse_validJsonWithWords_parsesAllFields() {
        val json = """
            {
              "title": "Maikhana",
              "artist": "Aric",
              "durationMs": 147725,
              "lines": [
                {
                  "text": "Oh Jaana",
                  "startMs": 18070,
                  "endMs": 23020,
                  "words": [
                    { "text": "Oh", "startMs": 18070, "endMs": 18840, "confidence": 0.95 },
                    { "text": "Jaana", "startMs": 18840, "endMs": 19380 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val lines = parser.parse(json)
        assertThat(lines).hasSize(1)
        val l = lines[0]
        assertThat(l.text).isEqualTo("Oh Jaana")
        assertThat(l.timestampMs).isEqualTo(18070L)
        assertThat(l.endTimestampMs).isEqualTo(23020L)
        assertThat(l.words).hasSize(2)
        assertThat(l.words[0].text).isEqualTo("Oh")
        assertThat(l.words[0].startMs).isEqualTo(18070L)
        assertThat(l.words[0].endMs).isEqualTo(18840L)
        assertThat(l.words[0].confidence).isEqualTo(0.95)
        assertThat(l.words[1].text).isEqualTo("Jaana")
        assertThat(l.words[1].startMs).isEqualTo(18840L)
        assertThat(l.words[1].endMs).isEqualTo(19380L)
        assertThat(l.words[1].confidence).isNull()
    }

    @Test
    fun parse_malformedJson_returnsEmptyListGracefully() {
        assertThat(parser.parse("{ not valid json")).isEmpty()
    }
}
