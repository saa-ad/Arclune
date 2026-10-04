package com.arclune.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.data.db.LyricsEntity
import com.arclune.domain.model.Song
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.LyricsRepository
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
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
    private val settingsRepository: SettingsRepository,
    val lyricsRepository: LyricsRepository
) : ViewModel() {

    // Backward-compatible secondary constructor for existing tests
    constructor(
        playbackController: PlaybackController,
        queueManager: QueueManager,
        getLyricsUseCase: GetLyricsUseCase,
        visualizerController: VisualizerController,
        recordHistoryUseCase: RecordPlaybackHistoryUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        observeIsFavoriteUseCase: ObserveIsFavoriteUseCase,
        settingsRepository: SettingsRepository
    ) : this(
        playbackController = playbackController,
        queueManager = queueManager,
        getLyricsUseCase = getLyricsUseCase,
        visualizerController = visualizerController,
        recordHistoryUseCase = recordHistoryUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        observeIsFavoriteUseCase = observeIsFavoriteUseCase,
        settingsRepository = settingsRepository,
        lyricsRepository = object : LyricsRepository {
            override suspend fun getLyrics(song: Song) = emptyList<com.arclune.domain.model.LyricsLine>()
            override suspend fun getLyricsOffsetMs(songId: String) = 0L
            override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
        }
    )

    // ── Resolved Lyrics state (Task 1) ─────────────────────────────────────────

    val lyricsState: StateFlow<LyricsState> = lyricsRepository.lyricsState.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LyricsState.Unavailable
    )

    val currentPlaybackPositionMs: StateFlow<Long> = playbackController.playbackState
        .map { it.currentPositionMs }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = 0L
        )

    // ── Lyrics sync offset state (Task 2) ───────────────────────────────────────
    private val _syncOffsetMs = MutableStateFlow(0L)
    val syncOffsetMs: StateFlow<Long> = _syncOffsetMs.asStateFlow()
    // Phase 1.1: the sync slider emits onValueChange per drag tick (~60Hz) and
    // each tick used to fire its own Room write. The UI state still updates
    // synchronously; only the persistence is debounced so a drag persists one
    // final write instead of N concurrent ones.
    private var syncOffsetPersistJob: Job? = null

    fun setSyncOffsetMs(offsetMs: Long) {
        val clamped = offsetMs.coerceIn(-5000L, 5000L)
        _syncOffsetMs.value = clamped
        val currentSong = playbackController.playbackState.value.currentSong ?: return
        val deterministicKey = LyricsEntity.getDeterministicId(
            currentSong.providerTrackId,
            currentSong.title,
            currentSong.artist
        )
        syncOffsetPersistJob?.cancel()
        syncOffsetPersistJob = viewModelScope.launch {
            delay(300L)
            try {
                // Phase 1.4: persist the snapshot from drag time, not the live
                // value. A track change inside the debounce window must not
                // write the new track's offset under the old track's key.
                lyricsRepository.setLyricsOffsetMs(deterministicKey, clamped)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
    }

    // ── Lyrics state (Local sidecar legacy UI state) ───────────────────────────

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
    val isVisualizerEnabled: StateFlow<Boolean> = settingsRepository.isVisualizerEnabled.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = true
    )

    // ── Favorite state (Phase 7) ──────────────────────────────────────────────
    private val _isCurrentFavorite = MutableStateFlow(false)
    val isCurrentFavorite: StateFlow<Boolean> = _isCurrentFavorite.asStateFlow()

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

    @OptIn(ExperimentalCoroutinesApi::class)
    private fun observeCurrentFavorite() {
        viewModelScope.launch {
            playbackController.playbackState
                .map { it.currentSong }
                .distinctUntilChanged { old, new -> old?.id == new?.id && old?.source == new?.source }
                .flatMapLatest { song ->
                    if (song == null || song.source == com.arclune.domain.model.SongSource.PREVIEW) {
                        flowOf(false)
                    } else {
                        observeIsFavoriteUseCase(song.id)
                    }
                }
                .collect { fav ->
                    _isCurrentFavorite.value = fav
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
                    if (song != null) {
                        val trackId = song.providerTrackId ?: ""
                        val title = song.title
                        val artist = song.artist
                        val durationMs = song.durationMs
                        val deterministicKey = LyricsEntity.getDeterministicId(trackId, title, artist)
                        val loadSongId = songId
                        launch {
                            try {
                                val savedOffset = lyricsRepository.getLyricsOffsetMs(deterministicKey)
                                // Phase 1.4: a late offset load for track A must
                                // not overwrite track B's already-loaded offset.
                                if (lastSongId == loadSongId) {
                                    _syncOffsetMs.value = savedOffset
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {}
                        }
                        loadLyricsForSong(song)
                        launch {
                            try {
                                lyricsRepository.resolveLyrics(
                                    trackId = trackId,
                                    title = title,
                                    artist = artist,
                                    durationMs = durationMs
                                )
                            } catch (_: Exception) {}
                        }
                    } else {
                        _syncOffsetMs.value = 0L
                        loadLyricsForSong(null)
                    }
                }

                // 2. Position tick → update active line, active word, and instrumental gap state
                val loaded = _lyricsUiState.value as? LyricsUiState.Loaded ?: return@collect
                if (currentLyrics.isEmpty()) return@collect
                val effectivePositionMs = state.currentPositionMs + _syncOffsetMs.value
                val syncResult = LyricsSynchronizer.resolveSyncState(
                    currentLyrics,
                    effectivePositionMs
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
            val loadSongId = song.id.value
            try {
                val lyrics = getLyricsUseCase(song)
                // Phase 1.4: a superseded load past its last suspension point
                // (cancellation can no longer retract it) must not overwrite
                // the newly selected track's state.
                if (!isCurrentSong(loadSongId)) return@launch
                currentLyrics = lyrics
                _lyricsUiState.value = if (lyrics.isEmpty()) {
                    LyricsUiState.Empty
                } else {
                    val position = playbackController.playbackState.value.currentPositionMs + _syncOffsetMs.value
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

    /**
     * Force-refreshes lyrics for the currently playing or given [song], bypassing cache,
     * wiping stale payload from Room and disk, and querying the network waterfall immediately.
     */
    fun refreshLyrics(song: Song? = playbackController.playbackState.value.currentSong) {
        if (song == null) return
        lyricsLoadJob?.cancel()
        _lyricsUiState.value = LyricsUiState.Loading

        lyricsLoadJob = viewModelScope.launch {
            try {
                val state = lyricsRepository.forceRefreshLyrics(song)
                val converted: List<LyricsLine> = when (state) {
                    is LyricsState.Synced -> state.lines.map {
                        LyricsLine(
                            timestampMs = it.timeMs,
                            text = it.text,
                            endTimestampMs = it.words.lastOrNull()?.endMs,
                            words = it.words
                        )
                    }
                    is LyricsState.Plain -> {
                        state.text.lines()
                            .filter { it.isNotBlank() }
                            .mapIndexed { idx, line ->
                                LyricsLine(timestampMs = idx * 3000L, text = line)
                            }
                    }
                    is LyricsState.Unavailable,
                    is LyricsState.NotFound -> emptyList()
                }

                // Phase 1.4: same superseded-load guard as loadLyricsForSong.
                if (!isCurrentSong(song.id.value)) return@launch
                currentLyrics = converted
                _lyricsUiState.value = if (converted.isEmpty()) {
                    LyricsUiState.Empty
                } else {
                    val position = playbackController.playbackState.value.currentPositionMs + _syncOffsetMs.value
                    val syncResult = LyricsSynchronizer.resolveSyncState(converted, position)
                    LyricsUiState.Loaded(
                        lines = converted,
                        activeIndex = syncResult.activeLineIndex,
                        activeWordIndex = syncResult.activeWordIndex,
                        activeWordText = syncResult.activeWordText,
                        isInstrumentalGap = syncResult.isInstrumentalGap
                    )
                }
            } catch (_: Exception) {
                _lyricsUiState.value = LyricsUiState.Error
            }
        }
    }

    /**
     * Phase 1.4 publish-guard predicate, unit-tested: a superseded load that
     * already passed its last suspension point (cancellation can no longer
     * retract it) must not overwrite the newly selected track's state.
     */
    internal fun isCurrentSong(songId: String?): Boolean =
        songId == null ||
            playbackController.playbackState.value.currentSong?.id?.value == songId

    // ── Existing API (unchanged) ──────────────────────────────────────────────

    fun getQueuePositionInfo(): String? {
        val current = playbackController.playbackState.value.currentSong ?: return null
        val total = queueManager.size
        if (total <= 0) return null
        val index = queueManager.findSongIndexById(current.id.value)
        return if (index >= 0) "TRACK ${index + 1} OF $total" else null
    }
}
