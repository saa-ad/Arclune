package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test

/**
 * Regression tests for LRC Parser supporting:
 * - standard timestamp
 * - multiple timestamps
 * - out-of-order timestamps
 * - Unicode (Hindi, Urdu, English, Japanese, etc.)
 * - empty lines
 * - metadata tags
 * - malformed timestamps
 * - missing timestamp
 * - duplicate timestamps
 * - zero timestamp
 */
class LrcParserRegressionTest {

    private lateinit var parser: LrcParser

    @Before
    fun setUp() {
        parser = LrcParser()
    }

    @Test
    fun parse_standardTimestamp_isCorrect() {
        val lrc = "[00:12.34]Standard lyric line"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(12_340L)
        assertThat(result[0].text).isEqualTo("Standard lyric line")
    }

    @Test
    fun parse_zeroTimestamp_isCorrect() {
        val lrc = "[00:00.00]Opening intro"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(0L)
        assertThat(result[0].text).isEqualTo("Opening intro")
    }

    @Test
    fun parse_multipleTimestamps_splitsCorrectly() {
        val lrc = "[00:12.34][00:15.20]Chorus repeat"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(2)
        assertThat(result[0].timestampMs).isEqualTo(12_340L)
        assertThat(result[1].timestampMs).isEqualTo(15_200L)
        assertThat(result[0].text).isEqualTo("Chorus repeat")
        assertThat(result[1].text).isEqualTo("Chorus repeat")
    }

    @Test
    fun parse_outOfOrderTimestamps_areSortedChronologically() {
        val lrc = """
            [01:00.00]Third line
            [00:10.00]First line
            [00:30.00]Second line
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(3)
        assertThat(result.map { it.text }).containsExactly("First line", "Second line", "Third line").inOrder()
        assertThat(result.map { it.timestampMs }).containsExactly(10_000L, 30_000L, 60_000L).inOrder()
    }

    @Test
    fun parse_unicodeLanguages_preservedCorrectly() {
        val lrc = """
            [00:01.00]नमस्ते दुनिया (Hindi)
            [00:02.00]آواز کی لہریں (Urdu)
            [00:03.00]Hello world (English)
            [00:04.00]こんにちは世界 (Japanese)
            [00:05.00]Café au lait & naïve (French)
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(5)
        assertThat(result[0].text).isEqualTo("नमस्ते दुनिया (Hindi)")
        assertThat(result[1].text).isEqualTo("آواز کی لہریں (Urdu)")
        assertThat(result[2].text).isEqualTo("Hello world (English)")
        assertThat(result[3].text).isEqualTo("こんにちは世界 (Japanese)")
        assertThat(result[4].text).isEqualTo("Café au lait & naïve (French)")
    }

    @Test
    fun parse_emptyLinesAndWhitespace_ignoredSafely() {
        val lrc = """

            [00:01.00]Line 1
            
            
            [00:02.00]Line 2

        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(2)
        assertThat(result[0].text).isEqualTo("Line 1")
        assertThat(result[1].text).isEqualTo("Line 2")
    }

    @Test
    fun parse_metadataTags_ignoredSafely() {
        val lrc = """
            [ti:Song Title]
            [ar:Artist Name]
            [al:Album Name]
            [by:Author]
            [offset:+200]
            [00:01.00]First verse
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        // Offset +200 applied to 1000ms = 1200ms
        assertThat(result[0].timestampMs).isEqualTo(1200L)
        assertThat(result[0].text).isEqualTo("First verse")
    }

    @Test
    fun parse_malformedTimestamps_ignoredWithoutCrash() {
        val lrc = """
            [invalid:time]Not a timestamp
            [9999]Missing parts
            [00:xx.yy]Letters in time
            [00:01.00]Valid line
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Valid line")
    }

    @Test
    fun parse_missingTimestamp_ignoredWithoutCrash() {
        val lrc = """
            This line has no timestamp at all
            Just random text
            [00:05.00]Valid lyric
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Valid lyric")
    }

    @Test
    fun parse_duplicateTimestamps_preservedInOrder() {
        val lrc = """
            [00:05.00]Voice 1
            [00:05.00]Voice 2 (Harmony)
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(2)
        assertThat(result[0].timestampMs).isEqualTo(5000L)
        assertThat(result[1].timestampMs).isEqualTo(5000L)
        assertThat(result[0].text).isEqualTo("Voice 1")
        assertThat(result[1].text).isEqualTo("Voice 2 (Harmony)")
    }
}
