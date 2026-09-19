package com.arclune.domain.lyrics

import com.arclune.domain.model.LyricsLine
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Unit tests for [LyricsSynchronizer].
 *
 * All tests exercise the binary-search active-line resolution algorithm
 * with no external dependencies.
 */
class LyricsSynchronizerTest {

    // Helper to create test lines with less boilerplate
    private fun line(ms: Long, text: String = "Line $ms") = LyricsLine(ms, text)

    private val sampleLyrics = listOf(
        line(0L,      "Intro"),
        line(5_000L,  "Verse 1"),
        line(10_000L, "Verse 2"),
        line(20_000L, "Chorus"),
        line(30_000L, "Outro")
    )

    // ── Empty lyrics ──────────────────────────────────────────────────────────

    @Test
    fun getActiveLineIndex_emptyLyrics_returnsMinusOne() {
        assertThat(LyricsSynchronizer.getActiveLineIndex(emptyList(), 0L)).isEqualTo(-1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(emptyList(), 5_000L)).isEqualTo(-1)
    }

    // ── Before first timestamp ────────────────────────────────────────────────

    @Test
    fun getActiveLineIndex_beforeFirstTimestamp_returnsMinusOne() {
        val lyrics = listOf(line(5_000L, "First line"))
        // Any position strictly before 5000ms should return -1
        assertThat(LyricsSynchronizer.getActiveLineIndex(lyrics, 0L)).isEqualTo(-1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(lyrics, 4_999L)).isEqualTo(-1)
    }

    @Test
    fun getActiveLineIndex_positionZero_whenFirstTimestampIsZero_returnsIndex0() {
        // If first timestamp is 0, position 0 exactly matches it → index 0
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 0L)).isEqualTo(0)
    }

    // ── Exact timestamps ──────────────────────────────────────────────────────

    @Test
    fun getActiveLineIndex_exactFirstTimestamp_returnsZero() {
        val lyrics = listOf(line(3_000L, "Only"))
        assertThat(LyricsSynchronizer.getActiveLineIndex(lyrics, 3_000L)).isEqualTo(0)
    }

    @Test
    fun getActiveLineIndex_exactMiddleTimestamps_returnCorrectIndices() {
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 5_000L)).isEqualTo(1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 10_000L)).isEqualTo(2)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 20_000L)).isEqualTo(3)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 30_000L)).isEqualTo(4)
    }

    // ── Between timestamps ────────────────────────────────────────────────────

    @Test
    fun getActiveLineIndex_betweenTimestamps_returnsPreviousLine() {
        // 7500 is between index 1 (5000) and index 2 (10000) → index 1 remains active
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 7_500L)).isEqualTo(1)
        // 19999 is between index 2 (10000) and index 3 (20000) → index 2 remains
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 19_999L)).isEqualTo(2)
    }

    // ── Exact transition ──────────────────────────────────────────────────────

    @Test
    fun getActiveLineIndex_exactTransitionTimestamp_activatesNewLine() {
        // At exactly 10_000ms, index 2 must become active (not index 1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 9_999L)).isEqualTo(1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 10_000L)).isEqualTo(2)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 10_001L)).isEqualTo(2)
    }

    // ── After final timestamp ─────────────────────────────────────────────────

    @Test
    fun getActiveLineIndex_afterFinalTimestamp_returnsFinalIndex() {
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 30_000L)).isEqualTo(4)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, 99_999L)).isEqualTo(4)
        assertThat(LyricsSynchronizer.getActiveLineIndex(sampleLyrics, Long.MAX_VALUE)).isEqualTo(4)
    }

    // ── Single-line edge case ─────────────────────────────────────────────────

    @Test
    fun getActiveLineIndex_singleLine_correctInAllPositions() {
        val single = listOf(line(3_000L, "Only line"))
        assertThat(LyricsSynchronizer.getActiveLineIndex(single, 0L)).isEqualTo(-1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(single, 2_999L)).isEqualTo(-1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(single, 3_000L)).isEqualTo(0)
        assertThat(LyricsSynchronizer.getActiveLineIndex(single, 9_999L)).isEqualTo(0)
    }
}
