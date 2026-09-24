package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [LrcParser].
 *
 * All inputs are pure String → the parser has no Android or external dependencies,
 * so these run as plain JVM tests without any framework setup.
 */
class LrcParserTest {

    private lateinit var parser: LrcParser

    @Before
    fun setUp() {
        parser = LrcParser()
    }

    // ── Empty / null input ────────────────────────────────────────────────────

    @Test
    fun parse_nullInput_returnsEmpty() {
        assertThat(parser.parse(null)).isEmpty()
    }

    @Test
    fun parse_emptyString_returnsEmpty() {
        assertThat(parser.parse("")).isEmpty()
    }

    @Test
    fun parse_blankWhitespaceOnly_returnsEmpty() {
        assertThat(parser.parse("   \n\n\t  ")).isEmpty()
    }

    // ── Timestamp precision ───────────────────────────────────────────────────

    @Test
    fun parse_centisecondPrecision_xx_isCorrect() {
        // [mm:ss.xx] where xx = centiseconds (1/100 s). "45" → 450 ms
        val result = parser.parse("[01:23.45]Hello World")
        assertThat(result).hasSize(1)
        // 1*60000 + 23*1000 + 45*10 = 83_450
        assertThat(result[0].timestampMs).isEqualTo(83_450L)
        assertThat(result[0].text).isEqualTo("Hello World")
    }

    @Test
    fun parse_centisecondPrecision_50_mapsto500ms() {
        val result = parser.parse("[00:00.50]Test")
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(500L)
    }

    @Test
    fun parse_millisecondPrecision_xxx_isCorrect() {
        // [mm:ss.xxx] where xxx = milliseconds
        val result = parser.parse("[00:01.500]Test")
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(1_500L)
    }

    @Test
    fun parse_singleDigitFraction_isCorrect() {
        // [00:01.5] → fraction "5" of length 1 → 5 * 100 = 500 ms → total 1500ms
        val result = parser.parse("[00:01.5]Test")
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(1_500L)
    }

    @Test
    fun parse_noFraction_isCorrect() {
        // [00:30] with no fraction group → 30_000 ms
        val result = parser.parse("[00:30]Test")
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(30_000L)
    }

    // ── Multiple timestamps per line ──────────────────────────────────────────

    @Test
    fun parse_multipleTimestampsOnOneLine_generatesMultipleEntries() {
        val result = parser.parse("[00:10.00][00:20.00]Repeated lyric")
        assertThat(result).hasSize(2)
        assertThat(result[0].timestampMs).isEqualTo(10_000L)
        assertThat(result[1].timestampMs).isEqualTo(20_000L)
        assertThat(result[0].text).isEqualTo("Repeated lyric")
        assertThat(result[1].text).isEqualTo("Repeated lyric")
    }

    // ── Sorting ───────────────────────────────────────────────────────────────

    @Test
    fun parse_outputIsSortedByTimestampAscending() {
        val lrc = """
            [00:30.00]Third
            [00:10.00]First
            [00:20.00]Second
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(3)
        assertThat(result.map { it.text }).containsExactly("First", "Second", "Third").inOrder()
        assertThat(result[0].timestampMs).isEqualTo(10_000L)
        assertThat(result[1].timestampMs).isEqualTo(20_000L)
        assertThat(result[2].timestampMs).isEqualTo(30_000L)
    }

    // ── Blank lines ───────────────────────────────────────────────────────────

    @Test
    fun parse_blankLinesBetweenEntries_areIgnored() {
        val lrc = "\n\n[00:01.00]Line A\n\n[00:02.00]Line B\n\n"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(2)
        assertThat(result[0].text).isEqualTo("Line A")
        assertThat(result[1].text).isEqualTo("Line B")
    }

    // ── Metadata lines ────────────────────────────────────────────────────────

    @Test
    fun parse_standardMetadataTagsAreIgnored() {
        val lrc = """
            [ar:Artist Name]
            [ti:Song Title]
            [al:Album Name]
            [by:Creator]
            [00:01.00]Actual lyric
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Actual lyric")
    }

    // ── Offset tag ────────────────────────────────────────────────────────────

    @Test
    fun parse_positiveOffsetTag_shiftsTimestampsForward() {
        val lrc = "[offset:+500]\n[00:01.00]Line"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(1_500L)  // 1000 + 500
    }

    @Test
    fun parse_negativeOffsetTag_clampsToZero() {
        // offset -5000 makes [00:01.00] → -4000 ms → clamped to 0
        val lrc = "[offset:-5000]\n[00:01.00]Line"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].timestampMs).isEqualTo(0L)
    }

    // ── Malformed lines ───────────────────────────────────────────────────────

    @Test
    fun parse_malformedTimestampWithLetters_isIgnored() {
        val lrc = "[ab:cd.ef]Bad timestamp\n[00:01.00]Good"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Good")
    }

    @Test
    fun parse_plainTextLineWithNoTimestamp_doesNotCrash_andIsIgnored() {
        val lrc = """
            This line has no timestamp
            [00:01.00]Valid line
            !!!@#${'$'}%^
            [00:02.00]Another valid
        """.trimIndent()
        val result = parser.parse(lrc)
        assertThat(result).hasSize(2)
        assertThat(result[0].text).isEqualTo("Valid line")
        assertThat(result[1].text).isEqualTo("Another valid")
    }

    @Test
    fun parse_timestampWithNoFollowingText_isIgnored() {
        // A timestamp with no lyric text produces nothing
        val lrc = "[00:01.00]\n[00:02.00]Valid"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Valid")
    }

    // ── Surrounding whitespace ────────────────────────────────────────────────

    @Test
    fun parse_surroundingWhitespaceOnLine_isHandled() {
        val lrc = "  [00:01.00]  Text with spaces  "
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("Text with spaces")
    }

    // ── Unicode ───────────────────────────────────────────────────────────────

    @Test
    fun parse_unicodeText_isPreservedCorrectly() {
        val lrc = "[00:01.00]こんにちは世界 🎵 Héllo café"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)
        assertThat(result[0].text).isEqualTo("こんにちは世界 🎵 Héllo café")
    }

    // ── Enhanced LRC (Word-level timestamps) ───────────────────────────────────

    @Test
    fun parse_enhancedLrc_extractsWordsAndTimestamps() {
        val lrc = "[00:18.06]<00:18.06>Oh<00:18.84> <00:18.84>Jaana<00:19.38>"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)

        val line = result[0]
        assertThat(line.timestampMs).isEqualTo(18_060L)
        assertThat(line.text).isEqualTo("Oh Jaana")
        assertThat(line.endTimestampMs).isEqualTo(19_380L)

        assertThat(line.words).hasSize(2)
        assertThat(line.words[0].text).isEqualTo("Oh")
        assertThat(line.words[0].startMs).isEqualTo(18_060L)
        assertThat(line.words[0].endMs).isEqualTo(18_840L)

        assertThat(line.words[1].text).isEqualTo("Jaana")
        assertThat(line.words[1].startMs).isEqualTo(18_840L)
        assertThat(line.words[1].endMs).isEqualTo(19_380L)
    }

    @Test
    fun parse_enhancedLrc_withPauseBetweenWords() {
        val lrc = "[00:18.06]<00:18.06>Oh<00:18.50> <00:19.00>Jaana<00:19.50>"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)

        val line = result[0]
        assertThat(line.words).hasSize(2)
        assertThat(line.words[0].text).isEqualTo("Oh")
        assertThat(line.words[0].startMs).isEqualTo(18_060L)
        assertThat(line.words[0].endMs).isEqualTo(18_500L)

        assertThat(line.words[1].text).isEqualTo("Jaana")
        assertThat(line.words[1].startMs).isEqualTo(19_000L)
        assertThat(line.words[1].endMs).isEqualTo(19_500L)
    }

    @Test
    fun parse_enhancedLrc_appliesGlobalOffsetToWords() {
        val lrc = "[offset:500]\n[00:18.06]<00:18.06>Oh<00:18.84>"
        val result = parser.parse(lrc)
        assertThat(result).hasSize(1)

        val line = result[0]
        assertThat(line.timestampMs).isEqualTo(18_560L)
        assertThat(line.words).hasSize(1)
        assertThat(line.words[0].startMs).isEqualTo(18_560L)
        assertThat(line.words[0].endMs).isEqualTo(19_340L)
    }
}
