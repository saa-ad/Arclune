package com.arclune.ui.components

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SongRowStateTest {

    @Test
    fun resolve_missing_isHighestPrecedence() {
        assertThat(resolveSongRowState(
            isMissing = true,
            isPlaying = true,
            isSelected = true,
            isDownloaded = true
        )).isEqualTo(SongRowState.MISSING)
    }

    @Test
    fun resolve_playing_beatsSelectedAndDownloaded() {
        assertThat(resolveSongRowState(
            isMissing = false,
            isPlaying = true,
            isSelected = true,
            isDownloaded = true
        )).isEqualTo(SongRowState.PLAYING)
    }

    @Test
    fun resolve_selected_beatsDownloaded() {
        assertThat(resolveSongRowState(
            isMissing = false,
            isPlaying = false,
            isSelected = true,
            isDownloaded = true
        )).isEqualTo(SongRowState.SELECTED)
    }

    @Test
    fun resolve_downloaded_whenOnlyDownloaded() {
        assertThat(resolveSongRowState(
            isMissing = false,
            isPlaying = false,
            isSelected = false,
            isDownloaded = true
        )).isEqualTo(SongRowState.DOWNLOADED)
    }

    @Test
    fun resolve_normal_whenNoFlags() {
        assertThat(resolveSongRowState(
            isMissing = false,
            isPlaying = false,
            isSelected = false,
            isDownloaded = false
        )).isEqualTo(SongRowState.NORMAL)
    }
}