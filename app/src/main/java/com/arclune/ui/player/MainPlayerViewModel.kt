package com.arclune.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.domain.model.Song
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainPlayerViewModel @Inject constructor(
    val playbackController: PlaybackController,
    private val queueManager: QueueManager,
    private val getLyricsUseCase: GetLyricsUseCase,
    private val visualizerController: VisualizerController
) : ViewModel() {

    // ── Lyrics state ──────────────────────────────────────────────────────────

    private val _lyricsUiState = MutableStateFlow<LyricsUiState>(LyricsUiState.Empty)
    val lyricsUiState: StateFlow<LyricsUiState> = _lyricsUiState.asStateFlow()

    /**
     * In-memory cache of the currently loaded lyric lines for the active song.
     * Retained so active-index updates (on every 500ms position tick) never
     * re-read or re-parse the file.
     */
    private var currentLyrics: List<com.arclune.domain.model.LyricsLine> = emptyList()
    private var lyricsLoadJob: Job? = null

    // ── Visualizer state (Phase 6) ────────────────────────────────────────────
    val visualizerState: StateFlow<VisualizerState> = visualizerController.visualizerState

    init {
        observePlaybackForLyrics()
        observeVisualizerSession()
    }

    private fun observeVisualizerSession() {
        viewModelScope.launch {
            playbackController.playbackState.collect { state ->
                visualizerController.attach(state.audioSessionId)
                visualizerController.setPlaying(state.isPlaying && state.audioSessionId != 0)
            }
        }
    }

    override fun onCleared() {
        visualizerController.release()
        super.onCleared()
    }

    /**
     * Observes the existing [PlaybackController.playbackState] flow (the 500 ms
     * ticker established in Phase 3) for two distinct concerns:
     *
     * 1. Song identity changes → cancel any in-flight load, start a new one.
     * 2. Position changes → update [LyricsUiState.Loaded.activeIndex] only when
     *    the active lyric line actually transitions. Binary search via
     *    [LyricsSynchronizer]; no file I/O or re-parsing occurs on position ticks.
     *
     * No second timer, no new MediaController, no new ExoPlayer instance.
     */
    private fun observePlaybackForLyrics() {
        viewModelScope.launch {
            var lastSongId: String? = null
            playbackController.playbackState.collect { state ->
                val song = state.currentSong
                val songId = song?.id?.value

                // 1. Song changed → reload lyrics
                if (songId != lastSongId) {
                    lastSongId = songId
                    loadLyricsForSong(song)
                }

                // 2. Position tick → update active index when lyric line transitions
                val loaded = _lyricsUiState.value as? LyricsUiState.Loaded ?: return@collect
                if (currentLyrics.isEmpty()) return@collect
                val newIndex = LyricsSynchronizer.getActiveLineIndex(
                    currentLyrics,
                    state.currentPositionMs
                )
                if (newIndex != loaded.activeIndex) {
                    _lyricsUiState.value = loaded.copy(activeIndex = newIndex)
                }
            }
        }
    }

    /**
     * Loads lyrics for [song] asynchronously.
     *
     * - Clears stale lyrics immediately and emits [LyricsUiState.Loading].
     * - On success emits [LyricsUiState.Loaded] or [LyricsUiState.Empty].
     * - On I/O error emits [LyricsUiState.Error]. Playback is never affected.
     * - Cancels any in-flight load for the previous song before starting.
     */
    private fun loadLyricsForSong(song: Song?) {
        lyricsLoadJob?.cancel()
        currentLyrics = emptyList()

        if (song == null) {
            _lyricsUiState.value = LyricsUiState.Empty
            return
        }

        _lyricsUiState.value = LyricsUiState.Loading

        lyricsLoadJob = viewModelScope.launch {
            try {
                val lyrics = getLyricsUseCase(song)
                currentLyrics = lyrics
                _lyricsUiState.value = if (lyrics.isEmpty()) {
                    LyricsUiState.Empty
                } else {
                    val position = playbackController.playbackState.value.currentPositionMs
                    val activeIndex = LyricsSynchronizer.getActiveLineIndex(lyrics, position)
                    LyricsUiState.Loaded(lines = lyrics, activeIndex = activeIndex)
                }
            } catch (_: Exception) {
                // Lyrics failures must never affect playback
                _lyricsUiState.value = LyricsUiState.Error
            }
        }
    }

    // ── Existing API (unchanged) ──────────────────────────────────────────────

    fun getQueuePositionInfo(): String? {
        val current = playbackController.playbackState.value.currentSong ?: return null
        val total = queueManager.size
        if (total <= 0) return null
        val index = queueManager.findSongIndexById(current.id.value)
        return if (index >= 0) "TRACK ${index + 1} OF $total" else null
    }
}
