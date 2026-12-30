package com.arclune.ui.player

import com.arclune.domain.model.LyricsLine

/**
 * UI state for the synchronized lyrics panel in [PlayerScreen].
 *
 * - [Loading]  — lyrics are being resolved/parsed for the current song.
 * - [Empty]    — no .lrc file was found for the current song (normal case).
 * - [Error]    — an unexpected I/O failure occurred; lyrics are unavailable.
 * - [Loaded]   — lyrics are available; [activeIndex] is the index of the
 *                currently active line (-1 = before the first timestamp).
 */
sealed class LyricsUiState {
    data object Loading : LyricsUiState()
    data class Searching(val message: String = "Searching for lyrics...") : LyricsUiState()
    data class TryingAnotherSource(val providerName: String, val message: String = "Trying another lyrics source...") : LyricsUiState()
    data class TemporarilyUnavailable(val message: String = "Lyrics temporarily unavailable") : LyricsUiState()
    data object Empty : LyricsUiState()
    data object Error : LyricsUiState()
    data class Loaded(
        val lines: List<LyricsLine>,
        val activeIndex: Int,      // -1 = no line active yet (before first timestamp)
        val activeWordIndex: Int? = null,
        val activeWordText: String? = null,
        val isInstrumentalGap: Boolean = false
    ) : LyricsUiState()
}
