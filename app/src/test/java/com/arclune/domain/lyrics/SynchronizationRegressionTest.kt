package com.arclune.domain.lyrics

import com.arclune.domain.model.LyricsLine
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression tests for Lyrics Synchronization:
 * - position before first lyric
 * - position exactly at lyric timestamp
 * - position between lines
 * - position exactly at next timestamp
 * - position after final lyric
 * - seek backward
 * - seek forward
 * - pause
 * - resume
 */
class SynchronizationRegressionTest {

    private val sampleLyrics = listOf(
        LyricsLine(timestampMs = 5_000L, text = "Line 1 at 5s"),
        LyricsLine(timestampMs = 12_000L, text = "Line 2 at 12s"),
        LyricsLine(timestampMs = 20_000L, text = "Line 3 at 20s"),
        LyricsLine(timestampMs = 35_000L, text = "Line 4 at 35s")
    )

    @Test
    fun positionBeforeFirstLyric_returnsMinusOne() {
        val index = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 2_000L)
        assertThat(index).isEqualTo(-1)
    }

    @Test
    fun positionZero_beforeFirstLyric_returnsMinusOne() {
        val index = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 0L)
        assertThat(index).isEqualTo(-1)
    }

    @Test
    fun positionExactlyAtLyricTimestamp_returnsCorrectIndex() {
        val index1 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 5_000L)
        assertThat(index1).isEqualTo(0)

        val index2 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 12_000L)
        assertThat(index2).isEqualTo(1)

        val index3 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 20_000L)
        assertThat(index3).isEqualTo(2)

        val index4 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 35_000L)
        assertThat(index4).isEqualTo(3)
    }

    @Test
    fun positionBetweenLines_keepsActiveLine() {
        val indexBetween1And2 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 8_500L)
        assertThat(indexBetween1And2).isEqualTo(0)

        val indexBetween2And3 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 16_000L)
        assertThat(indexBetween2And3).isEqualTo(1)

        val indexBetween3And4 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 28_000L)
        assertThat(indexBetween3And4).isEqualTo(2)
    }

    @Test
    fun positionExactlyAtNextTimestamp_transitionsImmediately() {
        val justBefore = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 11_999L)
        assertThat(justBefore).isEqualTo(0)

        val exactlyAt = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 12_000L)
        assertThat(exactlyAt).isEqualTo(1)
    }

    @Test
    fun positionAfterFinalLyric_keepsFinalLineActive() {
        val afterFinal = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 50_000L)
        assertThat(afterFinal).isEqualTo(3)

        val wayAfter = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 300_000L)
        assertThat(wayAfter).isEqualTo(3)
    }

    @Test
    fun seekBackward_recalculatesActiveIndexCorrectly() {
        // Was at Line 3 (25s)
        val beforeSeek = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 25_000L)
        assertThat(beforeSeek).isEqualTo(2)

        // Seek backward to Line 1 (7s)
        val afterSeek = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 7_000L)
        assertThat(afterSeek).isEqualTo(0)

        // Seek backward to intro (1s)
        val introSeek = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 1_000L)
        assertThat(introSeek).isEqualTo(-1)
    }

    @Test
    fun seekForward_recalculatesActiveIndexCorrectly() {
        // Was at Line 1 (6s)
        val beforeSeek = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 6_000L)
        assertThat(beforeSeek).isEqualTo(0)

        // Seek forward to Line 4 (38s)
        val afterSeek = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 38_000L)
        assertThat(afterSeek).isEqualTo(3)
    }

    @Test
    fun pauseAndResume_preservesAndAdvancesSynchronization() {
        // While playing at 15s (Line 2 active)
        val activeWhilePlaying = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 15_000L)
        assertThat(activeWhilePlaying).isEqualTo(1)

        // Paused: position remains exactly 15s across ticks
        val pausedTick1 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 15_000L)
        val pausedTick2 = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 15_000L)
        assertThat(pausedTick1).isEqualTo(1)
        assertThat(pausedTick2).isEqualTo(1)

        // Resumed: position advances to 21s (Line 3 active)
        val resumed = LyricsSynchronizer.getActiveLineIndex(sampleLyrics, playbackPositionMs = 21_000L)
        assertThat(resumed).isEqualTo(2)
    }
}
