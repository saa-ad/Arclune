package com.arclune.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.domain.model.Song
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.RecordPlaybackHistoryUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainPlayerViewModel @Inject constructor(
    val playbackController: PlaybackController,
    private val queueManager: QueueManager,
    private val getLyricsUseCase: GetLyricsUseCase,
    private val visualizerController: VisualizerController,
    private val recordHistoryUseCase: RecordPlaybackHistoryUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val observeIsFavoriteUseCase: ObserveIsFavoriteUseCase,
    private val settingsRepository: SettingsRepository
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
    private val _visualizerMode = MutableStateFlow(VisualizerMode.SPECTRUM_BARS)
    val visualizerMode: StateFlow<VisualizerMode> = _visualizerMode

    // ── Favorite state (Phase 7) ──────────────────────────────────────────────
    private val _isCurrentFavorite = MutableStateFlow(false)
    val isCurrentFavorite: StateFlow<Boolean> = _isCurrentFavorite.asStateFlow()
    private var favoriteObserveJob: Job? = null

    init {
        // Observe visualizer mode from settings
        viewModelScope.launch {
            settingsRepository.visualizerModeIndex
                .map { VisualizerMode.fromIndex(it) }
                .collect { _visualizerMode.value = it }
        }

        // Observe visualizer sensitivity from settings
        viewModelScope.launch {
            settingsRepository.visualizerSensitivity
                .collect { sensitivity ->
                    visualizerController.setSensitivity(sensitivity)
                }
        }

        // Observe playback for lyrics, visualizer, history, and favorites
        observePlaybackForLyrics()
        observeVisualizerSession()
        observePlaybackHistory()
        observeCurrentFavorite()
    }

    private fun observeCurrentFavorite() {
        viewModelScope.launch {
            playbackController.playbackState.collect { state ->
                val song = state.currentSong
                favoriteObserveJob?.cancel()
                if (song == null || song.source == com.arclune.domain.model.SongSource.PREVIEW) {
                    _isCurrentFavorite.value = false
                } else {
                    favoriteObserveJob = launch {
                        try {
                            observeIsFavoriteUseCase(song.id).collect { fav ->
                                _isCurrentFavorite.value = fav
                            }
                        } catch (_: Exception) {
                            _isCurrentFavorite.value = false
                        }
                    }
                }
            }
        }
    }

    fun toggleFavorite() {
        val song = playbackController.playbackState.value.currentSong ?: return
        if (song.source == com.arclune.domain.model.SongSource.PREVIEW) return
        viewModelScope.launch {
            try { toggleFavoriteUseCase(song.id) } catch (_: Exception) {}
        }
    }

    fun setVisualizerMode(mode: VisualizerMode) {
        viewModelScope.launch {
            settingsRepository.setVisualizerModeIndex(mode.index)
        }
    }

    private fun observeVisualizerSession() {
        viewModelScope.launch {
            var lastSongId: String? = null
            playbackController.playbackState.collect { state ->
                val currentSongId = state.currentSong?.id?.value
                if (currentSongId != null && currentSongId != lastSongId) {
                    lastSongId = currentSongId
                    visualizerController.onTrackChanged()
                }
                visualizerController.attach(state.audioSessionId)
                visualizerController.setPlaying(state.isPlaying && state.audioSessionId != 0)
            }
        }
    }

    /**
     * Records listening history on meaningful playback: when a new song starts
     * playing. Not on every 500 ms ticker. `lastRecordedId` prevents duplicate
     * writes for the same song until a different song plays.
     * Transient preview songs are never recorded into history.
     */
    private fun observePlaybackHistory() {
        viewModelScope.launch {
            var lastRecordedId: String? = null
            playbackController.playbackState.collect { state ->
                val song = state.currentSong
                val id = song?.id?.value
                if (song != null && song.source != com.arclune.domain.model.SongSource.PREVIEW && state.isPlaying && id != null && id != lastRecordedId) {
                    lastRecordedId = id
                    // Fire-and-forget, never block playback
                    launch {
                        try { recordHistoryUseCase(MediaId(id)) } catch (_: Exception) {}
                    }
                }
                if (song == null) lastRecordedId = null
                // Also handle song change while paused: reset so next play records
                // We keep lastRecordedId; if same song is played again after different song, it will record.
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

                // 2. Position tick → update active line, active word, and instrumental gap state
                val loaded = _lyricsUiState.value as? LyricsUiState.Loaded ?: return@collect
                if (currentLyrics.isEmpty()) return@collect
                val syncResult = LyricsSynchronizer.resolveSyncState(
                    currentLyrics,
                    state.currentPositionMs
                )
                if (syncResult.activeLineIndex != loaded.activeIndex ||
                    syncResult.activeWordIndex != loaded.activeWordIndex ||
                    syncResult.isInstrumentalGap != loaded.isInstrumentalGap
                ) {
                    _lyricsUiState.value = loaded.copy(
                        activeIndex = syncResult.activeLineIndex,
                        activeWordIndex = syncResult.activeWordIndex,
                        activeWordText = syncResult.activeWordText,
                        isInstrumentalGap = syncResult.isInstrumentalGap
                    )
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
                    val syncResult = LyricsSynchronizer.resolveSyncState(lyrics, position)
                    LyricsUiState.Loaded(
                        lines = lyrics,
                        activeIndex = syncResult.activeLineIndex,
                        activeWordIndex = syncResult.activeWordIndex,
                        activeWordText = syncResult.activeWordText,
                        isInstrumentalGap = syncResult.isInstrumentalGap
                    )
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
