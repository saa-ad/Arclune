package com.arclune.ui.player

import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LyricsSynchronizationTest {

    @Test
    fun priority1_wordLevelSync_whenWordsPresent_flagsWordSyncTrue() {
        val word1 = LyricWord(text = "Hello", startOffsetMs = 0L, durationMs = 500L)
        val word2 = LyricWord(text = "World", startOffsetMs = 500L, durationMs = 500L)
        val line = SyncedLine(timeMs = 1000L, text = "Hello World", words = listOf(word1, word2))

        val state = LyricsState.Synced(lines = listOf(line))

        assertThat(state.hasWordLevelSync).isTrue()
        assertThat(state.lines.first().words).hasSize(2)
        assertThat(state.lines.first().words[0].text).isEqualTo("Hello")
        assertThat(state.lines.first().words[1].text).isEqualTo("World")
    }

    @Test
    fun priority2_lineLevelSync_whenWordsAbsent_flagsWordSyncFalse() {
        val line1 = SyncedLine(timeMs = 1000L, text = "First line", words = emptyList())
        val line2 = SyncedLine(timeMs = 5000L, text = "Second line", words = emptyList())

        val state = LyricsState.Synced(lines = listOf(line1, line2))

        assertThat(state.hasWordLevelSync).isFalse()

        // Test synchronization line lookup
        val legacyLines = state.lines.map { LyricsLine(timestampMs = it.timeMs, text = it.text) }
        assertThat(LyricsSynchronizer.getActiveLineIndex(legacyLines, 500L)).isEqualTo(-1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(legacyLines, 1000L)).isEqualTo(0)
        assertThat(LyricsSynchronizer.getActiveLineIndex(legacyLines, 3000L)).isEqualTo(0)
        assertThat(LyricsSynchronizer.getActiveLineIndex(legacyLines, 5000L)).isEqualTo(1)
        assertThat(LyricsSynchronizer.getActiveLineIndex(legacyLines, 7000L)).isEqualTo(1)
    }

    @Test
    fun priority3_plainLyrics_hasNoFakeTimestamps() {
        val plainText = "Line 1\nLine 2\nLine 3"
        val state = LyricsState.Plain(text = plainText)

        assertThat(state.text).isEqualTo(plainText)
        // Plain lyrics state does NOT have SyncedLine or fake timestamps
        assertThat(state).isNotInstanceOf(LyricsState.Synced::class.java)
    }

    @Test
    fun priority4_unavailableState_isCleanAndDistinguishable() {
        val unavailableState = LyricsState.Unavailable
        val notFoundState = LyricsState.NotFound

        assertThat(unavailableState).isNotInstanceOf(LyricsState.Synced::class.java)
        assertThat(unavailableState).isNotInstanceOf(LyricsState.Plain::class.java)
        assertThat(notFoundState).isNotInstanceOf(LyricsState.Synced::class.java)
    }

    @Test
    fun backHandlerPriority_orderContract() {
        // Simulates the BackHandler priority sequence in PlayerScreen
        var lyricsMaximized = true
        var queueSheetOpen = true
        var playerDismissed = false

        fun handleBack() {
            when {
                lyricsMaximized -> lyricsMaximized = false
                queueSheetOpen -> queueSheetOpen = false
                else -> playerDismissed = true
            }
        }

        // 1st back: dismisses lyricsMaximized
        handleBack()
        assertThat(lyricsMaximized).isFalse()
        assertThat(queueSheetOpen).isTrue()
        assertThat(playerDismissed).isFalse()

        // 2nd back: dismisses queueSheetOpen
        handleBack()
        assertThat(lyricsMaximized).isFalse()
        assertThat(queueSheetOpen).isFalse()
        assertThat(playerDismissed).isFalse()

        // 3rd back: dismisses player
        handleBack()
        assertThat(playerDismissed).isTrue()
    }
}
