package com.arclune.data.discovery.html

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HtmlDurationParserTest {

    @Test
    fun parseToMs_mmSs_returnsCorrectMilliseconds() {
        assertThat(HtmlDurationParser.parseToMs("03:23")).isEqualTo(203_000L)
        assertThat(HtmlDurationParser.parseToMs("1:02")).isEqualTo(62_000L)
        assertThat(HtmlDurationParser.parseToMs("00:45")).isEqualTo(45_000L)
    }

    @Test
    fun parseToMs_hhMmSs_returnsCorrectMilliseconds() {
        assertThat(HtmlDurationParser.parseToMs("01:02:33")).isEqualTo(3_753_000L)
        assertThat(HtmlDurationParser.parseToMs("2:00:00")).isEqualTo(7_200_000L)
    }

    @Test
    fun parseToMs_fractionalSeconds_handledCorrectly() {
        assertThat(HtmlDurationParser.parseToMs("03:23.5")).isEqualTo(203_500L)
    }

    @Test
    fun parseToMs_whitespacePadding_trimmedAndParsed() {
        assertThat(HtmlDurationParser.parseToMs("  03:23  \n")).isEqualTo(203_000L)
    }

    @Test
    fun parseToMs_nullOrBlank_returnsNull() {
        assertThat(HtmlDurationParser.parseToMs(null)).isNull()
        assertThat(HtmlDurationParser.parseToMs("")).isNull()
        assertThat(HtmlDurationParser.parseToMs("   ")).isNull()
    }

    @Test
    fun parseToMs_invalidFormat_returnsNull() {
        assertThat(HtmlDurationParser.parseToMs("invalid")).isNull()
        assertThat(HtmlDurationParser.parseToMs("::")).isNull()
        assertThat(HtmlDurationParser.parseToMs("1:2:3:4")).isNull()
        assertThat(HtmlDurationParser.parseToMs("-01:20")).isNull()
        assertThat(HtmlDurationParser.parseToMs("01:65")).isNull() // seconds >= 60
    }
}
