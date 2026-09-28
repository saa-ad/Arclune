package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class EnhancedLrcParserTest {

    private val parser = EnhancedLrcParser()

    @Test
    fun parse_nullOrBlank_returnsEmptyList() {
        assertThat(parser.parse(null)).isEmpty()
        assertThat(parser.parse("")).isEmpty()
        assertThat(parser.parse("   \n\t  ")).isEmpty()
    }

    @Test
    fun parse_standardLineLrc_fallbackToEmptyWords() {
        val lrc = """
            [00:10.00] First line
            [00:20.50] Second line
        """.trimIndent()

        val lines = parser.parse(lrc)
        assertThat(lines).hasSize(2)

        assertThat(lines[0].timeMs).isEqualTo(10000L)
        assertThat(lines[0].text).isEqualTo("First line")
        assertThat(lines[0].words).isEmpty()

        assertThat(lines[1].timeMs).isEqualTo(20500L)
        assertThat(lines[1].text).isEqualTo("Second line")
        assertThat(lines[1].words).isEmpty()
    }

    @Test
    fun parse_enhancedLrc_parsesInlineWordTags() {
        val lrc = """
            [00:15.30] <00:15.30> Just <00:15.60> a <00:15.80> small <00:16.00> town <00:16.40> girl
            [00:20.00] Next line
        """.trimIndent()

        val lines = parser.parse(lrc)
        assertThat(lines).hasSize(2)

        val line1 = lines[0]
        assertThat(line1.timeMs).isEqualTo(15300L)
        assertThat(line1.text).isEqualTo("Just a small town girl")
        assertThat(line1.words).hasSize(5)

        // Word 1: Just (15300 to 15600 -> dur 300)
        assertThat(line1.words[0].text).isEqualTo("Just")
        assertThat(line1.words[0].startOffsetMs).isEqualTo(15300L)
        assertThat(line1.words[0].durationMs).isEqualTo(300L)

        // Word 2: a (15600 to 15800 -> dur 200)
        assertThat(line1.words[1].text).isEqualTo("a")
        assertThat(line1.words[1].startOffsetMs).isEqualTo(15600L)
        assertThat(line1.words[1].durationMs).isEqualTo(200L)

        // Word 3: small (15800 to 16000 -> dur 200)
        assertThat(line1.words[2].text).isEqualTo("small")
        assertThat(line1.words[2].startOffsetMs).isEqualTo(15800L)
        assertThat(line1.words[2].durationMs).isEqualTo(200L)

        // Word 4: town (16000 to 16400 -> dur 400)
        assertThat(line1.words[3].text).isEqualTo("town")
        assertThat(line1.words[3].startOffsetMs).isEqualTo(16000L)
        assertThat(line1.words[3].durationMs).isEqualTo(400L)

        // Word 5: girl (final word bounded, next line is at 20000ms -> gap is 3600ms, clamped to MAX 1500ms)
        assertThat(line1.words[4].text).isEqualTo("girl")
        assertThat(line1.words[4].startOffsetMs).isEqualTo(16400L)
        assertThat(line1.words[4].durationMs).isEqualTo(1500L)
    }

    @Test
    fun parse_enhancedLrc_trailingTagGivesExactFinalWordDuration() {
        val lrc = """
            [00:01.00] <00:01.00> Hello <00:02.00> world <00:02.80>
        """.trimIndent()

        val lines = parser.parse(lrc)
        assertThat(lines).hasSize(1)

        val words = lines[0].words
        assertThat(words).hasSize(2)
        assertThat(words[0].text).isEqualTo("Hello")
        assertThat(words[0].durationMs).isEqualTo(1000L)

        assertThat(words[1].text).isEqualTo("world")
        assertThat(words[1].startOffsetMs).isEqualTo(2000L)
        assertThat(words[1].durationMs).isEqualTo(800L) // Exact 2800 - 2000
    }

    @Test
    fun parse_yrcFormat_extractsWordTimings() {
        val yrc = """
            [14250,3120](14250,500,0)Hello (14750,800,0)world
        """.trimIndent()

        val lines = parser.parse(yrc)
        assertThat(lines).hasSize(1)

        val line = lines[0]
        assertThat(line.timeMs).isEqualTo(14250L)
        assertThat(line.text).isEqualTo("Hello world")
        assertThat(line.words).hasSize(2)

        assertThat(line.words[0].text).isEqualTo("Hello")
        assertThat(line.words[0].startOffsetMs).isEqualTo(14250L)
        assertThat(line.words[0].durationMs).isEqualTo(500L)

        assertThat(line.words[1].text).isEqualTo("world")
        assertThat(line.words[1].startOffsetMs).isEqualTo(14750L)
        assertThat(line.words[1].durationMs).isEqualTo(800L)
    }

    @Test
    fun parse_globalOffsetApplied() {
        val lrc = """
            [offset:500]
            [00:01.00] Offset line
        """.trimIndent()

        val lines = parser.parse(lrc)
        assertThat(lines).hasSize(1)
        assertThat(lines[0].timeMs).isEqualTo(1500L)
    }
}
