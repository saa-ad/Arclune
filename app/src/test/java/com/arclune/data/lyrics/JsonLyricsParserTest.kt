package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class JsonLyricsParserTest {

    private val parser = JsonLyricsParser()

    @Test
    fun parse_nullOrBlank_returnsEmptyList() {
        assertThat(parser.parse(null)).isEmpty()
        assertThat(parser.parse("")).isEmpty()
        assertThat(parser.parse("   \n  ")).isEmpty()
    }

    @Test
    fun parse_malformedJson_returnsEmptyList() {
        assertThat(parser.parse("{ not valid json")).isEmpty()
        assertThat(parser.parse("[]")).isEmpty()
    }

    @Test
    fun parse_maikhanaSchema_extractsExactLineAndWordTimings() {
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
                },
                {
                  "text": "Khoya Rehta Hoon",
                  "startMs": 23500,
                  "endMs": 28000,
                  "words": [
                    { "text": "Khoya", "startMs": 23500, "endMs": 24200 },
                    { "text": "Rehta", "startMs": 24200, "endMs": 25000 },
                    { "text": "Hoon", "startMs": 25000, "endMs": 26100 }
                  ]
                }
              ]
            }
        """.trimIndent()

        val lines = parser.parse(json)
        assertThat(lines).hasSize(2)

        val line1 = lines[0]
        assertThat(line1.text).isEqualTo("Oh Jaana")
        assertThat(line1.timeMs).isEqualTo(18070L)
        assertThat(line1.endMs).isEqualTo(23020L)
        assertThat(line1.words).hasSize(2)

        val w1 = line1.words[0]
        assertThat(w1.text).isEqualTo("Oh")
        assertThat(w1.startOffsetMs).isEqualTo(18070L)
        assertThat(w1.durationMs).isEqualTo(770L)
        assertThat(w1.startMs).isEqualTo(18070L)
        assertThat(w1.endMs).isEqualTo(18840L)
        assertThat(w1.confidence).isEqualTo(0.95)

        val w2 = line1.words[1]
        assertThat(w2.text).isEqualTo("Jaana")
        assertThat(w2.startOffsetMs).isEqualTo(18840L)
        assertThat(w2.durationMs).isEqualTo(540L)
        assertThat(w2.startMs).isEqualTo(18840L)
        assertThat(w2.endMs).isEqualTo(19380L)
        assertThat(w2.confidence).isNull()

        val line2 = lines[1]
        assertThat(line2.text).isEqualTo("Khoya Rehta Hoon")
        assertThat(line2.timeMs).isEqualTo(23500L)
        assertThat(line2.words).hasSize(3)
    }

    @Test
    fun parse_linesSortedChronologically() {
        val json = """
            {
              "lines": [
                { "text": "Second line", "startMs": 10000 },
                { "text": "First line", "startMs": 2000 }
              ]
            }
        """.trimIndent()

        val lines = parser.parse(json)
        assertThat(lines).hasSize(2)
        assertThat(lines[0].text).isEqualTo("First line")
        assertThat(lines[1].text).isEqualTo("Second line")
    }
}
