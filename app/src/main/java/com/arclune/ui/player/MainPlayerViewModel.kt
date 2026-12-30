package com.arclune.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.data.db.LyricsEntity
import com.arclune.domain.model.Song
import com.arclune.domain.model.Download
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsSourceOption
import com.arclune.domain.model.LyricsState
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.recommendation.ScoredRecommendation
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.CollectionDetailSupport
import com.arclune.ui.library.PlayerCollectionTargets
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class MainPlayerViewModel internal constructor(
    val playbackController: PlaybackController,
    private val queueManager: QueueManager,
    private val getLyricsUseCase: GetLyricsUseCase,
    private val visualizerController: VisualizerController,
    private val persistStreamedSongUseCase: PersistStreamedSongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val observeIsFavoriteUseCase: ObserveIsFavoriteUseCase,
    private val settingsRepository: SettingsRepository,
    private val songDownloadHelper: SongDownloadHelper,
    val lyricsRepository: LyricsRepository,
    val musicRepository: MusicRepository? = null,
    val recommendationEngine: PlaylistRecommendationEngine? = null,
    private val resolutionCoordinator: PlaybackResolutionCoordinator? = null,
    @Suppress("UNUSED_PARAMETER") marker: Unit = Unit
) : ViewModel() {

    @Inject
    constructor(
        playbackController: PlaybackController,
        queueManager: QueueManager,
        getLyricsUseCase: GetLyricsUseCase,
        visualizerController: VisualizerController,
        persistStreamedSongUseCase: PersistStreamedSongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        observeIsFavoriteUseCase: ObserveIsFavoriteUseCase,
        settingsRepository: SettingsRepository,
        songDownloadHelper: SongDownloadHelper,
        lyricsRepository: LyricsRepository,
        musicRepository: MusicRepository,
        recommendationEngine: PlaylistRecommendationEngine,
        resolutionCoordinator: PlaybackResolutionCoordinator
    ) : this(
        playbackController = playbackController,
        queueManager = queueManager,
        getLyricsUseCase = getLyricsUseCase,
        visualizerController = visualizerController,
        persistStreamedSongUseCase = persistStreamedSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        observeIsFavoriteUseCase = observeIsFavoriteUseCase,
        settingsRepository = settingsRepository,
        songDownloadHelper = songDownloadHelper,
        lyricsRepository = lyricsRepository,
        musicRepository = musicRepository as MusicRepository?,
        recommendationEngine = recommendationEngine as PlaylistRecommendationEngine?,
        resolutionCoordinator = resolutionCoordinator as PlaybackResolutionCoordinator?,
        marker = Unit
    )

    // Backward-compatible constructor for tests passing 12 args
    constructor(
        playbackController: PlaybackController,
        queueManager: QueueManager,
        getLyricsUseCase: GetLyricsUseCase,
        visualizerController: VisualizerController,
        persistStreamedSongUseCase: PersistStreamedSongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        observeIsFavoriteUseCase: ObserveIsFavoriteUseCase,
        settingsRepository: SettingsRepository,
        songDownloadHelper: SongDownloadHelper,
        lyricsRepository: LyricsRepository,
        musicRepository: MusicRepository? = null,
        recommendationEngine: PlaylistRecommendationEngine? = null
    ) : this(
        playbackController = playbackController,
        queueManager = queueManager,
        getLyricsUseCase = getLyricsUseCase,
        visualizerController = visualizerController,
        persistStreamedSongUseCase = persistStreamedSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        observeIsFavoriteUseCase = observeIsFavoriteUseCase,
        settingsRepository = settingsRepository,
        songDownloadHelper = songDownloadHelper,
        lyricsRepository = lyricsRepository,
        musicRepository = musicRepository,
        recommendationEngine = recommendationEngine,
        resolutionCoordinator = null,
        marker = Unit
    )

    // Backward-compatible secondary constructor for existing tests
    constructor(
        playbackController: PlaybackController,
        queueManager: QueueManager,
        getLyricsUseCase: GetLyricsUseCase,
        visualizerController: VisualizerController,
        persistStreamedSongUseCase: PersistStreamedSongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        observeIsFavoriteUseCase: ObserveIsFavoriteUseCase,
        settingsRepository: SettingsRepository,
        songDownloadHelper: SongDownloadHelper
    ) : this(
        playbackController = playbackController,
        queueManager = queueManager,
        getLyricsUseCase = getLyricsUseCase,
        visualizerController = visualizerController,
        persistStreamedSongUseCase = persistStreamedSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        observeIsFavoriteUseCase = observeIsFavoriteUseCase,
        settingsRepository = settingsRepository,
        songDownloadHelper = songDownloadHelper,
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

    // ── Choose lyrics: validated usable sources + active source ──────────────
    // Eagerly shared: the upstream repository flows are already hot, and the
    // dropdown must reflect the latest resolution even if it subscribes late.
    val lyricsOptions: StateFlow<List<LyricsSourceOption>> = lyricsRepository.lyricsOptions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val activeLyricsProviderId: StateFlow<String?> = lyricsRepository.activeLyricsProviderId.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = null
    )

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

    // ── Contextual Library Content for Main Tab (Vertical Experience) ──────────
    private val librarySongsFlow = musicRepository
        ?.getSongs()
        ?.catch { emit(emptyList()) }
        ?.shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private val currentSongMetadataFlow = playbackController.playbackState
        .map { it.currentSong }
        .distinctUntilChanged { old, new ->
            old?.id == new?.id &&
                old?.album == new?.album &&
                old?.artist == new?.artist &&
                old?.albumArtist == new?.albumArtist &&
                old?.source == new?.source &&
                old?.providerId == new?.providerId &&
                old?.providerTrackId == new?.providerTrackId &&
                old?.providerAlbumId == new?.providerAlbumId &&
                old?.providerArtistId == new?.providerArtistId &&
                old?.metadataProviderId == new?.metadataProviderId &&
                old?.metadataTrackId == new?.metadataTrackId &&
                old?.metadataAlbumId == new?.metadataAlbumId &&
                old?.metadataArtistId == new?.metadataArtistId &&
                old?.metadataProvenance == new?.metadataProvenance
        }

    internal val collectionNavigationTargets: StateFlow<PlayerCollectionTargets> =
        if (librarySongsFlow == null) {
            currentSongMetadataFlow
                .map { song -> CollectionDetailSupport.resolvePlayerCollectionTargets(song, emptyList()) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerCollectionTargets())
        } else {
            combine(currentSongMetadataFlow, librarySongsFlow) { currentSong, librarySongs ->
                CollectionDetailSupport.resolvePlayerCollectionTargets(currentSong, librarySongs)
            }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PlayerCollectionTargets())
        }

    internal fun resolveAlbumDetailId(song: Song? = playbackController.playbackState.value.currentSong): String? {
        if (song == null) return null
        val librarySongs = librarySongsFlow?.replayCache?.lastOrNull().orEmpty()
        val resolved = CollectionDetailSupport.resolvePlayerCollectionTargets(song, librarySongs).albumId
        if (!resolved.isNullOrBlank()) return resolved
        val cached = collectionNavigationTargets.value
        return if (cached.songId == song.id) cached.albumId else null
    }

    internal fun resolveArtistDetailId(song: Song? = playbackController.playbackState.value.currentSong): String? {
        if (song == null) return null
        val librarySongs = librarySongsFlow?.replayCache?.lastOrNull().orEmpty()
        val resolved = CollectionDetailSupport.resolvePlayerCollectionTargets(song, librarySongs).artistId
        if (!resolved.isNullOrBlank()) return resolved
        val cached = collectionNavigationTargets.value
        return if (cached.songId == song.id) cached.artistId else null
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val similarSongs: StateFlow<List<ScoredRecommendation>> =
        combine(currentSongMetadataFlow, playbackController.queueFlow) { currentSong, queueSongs ->
            currentSong to queueSongs
        }.flatMapLatest { (currentSong, queueSongs) ->
            if (currentSong == null || librarySongsFlow == null || recommendationEngine == null) {
                flowOf(emptyList())
            } else {
                librarySongsFlow.map { allSongs ->
                    recommendationEngine.generateSimilarRecommendations(
                        currentSong = currentSong,
                        playlistContextSongs = queueSongs,
                        candidatePool = allSongs,
                        limit = 6
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val artistSongs: StateFlow<List<Song>> = playbackController.playbackState
        .map { it.currentSong }
        .distinctUntilChanged { old, new -> old?.artist == new?.artist }
        .flatMapLatest { currentSong ->
            val artist = currentSong?.artist
            if (artist.isNullOrBlank() || librarySongsFlow == null) {
                flowOf(emptyList())
            } else {
                librarySongsFlow.map { songs ->
                    songs.filter { it.artist.equals(artist, ignoreCase = true) }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val albumSongs: StateFlow<List<Song>> = playbackController.playbackState
        .map { it.currentSong }
        .distinctUntilChanged { old, new -> old?.album == new?.album }
        .flatMapLatest { currentSong ->
            val album = currentSong?.album
            if (album.isNullOrBlank() || librarySongsFlow == null) {
                flowOf(emptyList())
            } else {
                librarySongsFlow.map { songs ->
                    songs.filter { it.album.equals(album, ignoreCase = true) }
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _fallbackResolutionState = MutableStateFlow<PlaybackResolutionState>(
        PlaybackResolutionState.Waiting()
    )
    val playbackResolutionState: StateFlow<PlaybackResolutionState>
        get() = resolutionCoordinator?.resolutionState ?: _fallbackResolutionState.asStateFlow()

    private fun observePlaybackForFullVersionResolution() {
        val coordinator = resolutionCoordinator ?: return
        viewModelScope.launch {
            playbackController.playbackState
                .map { state -> state.currentSong to state.lifecycleState }
                .distinctUntilChanged { old, new ->
                    old.first?.id == new.first?.id &&
                        old.first?.source == new.first?.source &&
                        old.first?.uri == new.first?.uri &&
                        old.first?.providerId == new.first?.providerId &&
                        old.first?.providerTrackId == new.first?.providerTrackId &&
                        old.second == new.second
                }
                .collect { (song, lifecycleState) ->
                    val isControllerResolving =
                        lifecycleState == com.arclune.domain.model.PlaybackLifecycleState.RESOLVING ||
                            lifecycleState == com.arclune.domain.model.PlaybackLifecycleState.PREPARING
                    when {
                        song == null -> coordinator.dismiss()
                        song.isPreviewOnly -> {
                            coordinator.startResolution(
                                identity = song.toRecordingIdentity(),
                                forceRefresh = false
                            )
                        }
                        song.uri == android.net.Uri.EMPTY &&
                            !song.providerId.isNullOrBlank() &&
                            !song.providerTrackId.isNullOrBlank() &&
                            !isControllerResolving -> {
                            // Only start fallback lookup if the controller isn't already actively
                            // resolving this song via SongResolver (avoids duplicate network calls).
                            coordinator.startResolution(
                                identity = song.toRecordingIdentity(),
                                forceRefresh = false
                            )
                        }
                        song.uri != android.net.Uri.EMPTY && !song.isPreviewOnly -> {
                            val activeTarget = coordinator.resolutionState.value.target
                            if (activeTarget != null && !coordinator.matchesIdentity(song, activeTarget)) {
                                coordinator.dismiss()
                            } else if (activeTarget != null && coordinator.matchesIdentity(song, activeTarget)) {
                                // A playable non-preview version is already active — clear any
                                // lingering searching/ready/retry banner for this track.
                                coordinator.dismiss()
                            }
                        }
                    }
                }
        }
    }

    fun findFullVersionForCurrentSong() {
        val coordinator = resolutionCoordinator ?: return
        val song = playbackController.playbackState.value.currentSong ?: return
        if (!song.isPreviewOnly && song.source == com.arclune.domain.model.SongSource.DEVICE) return
        coordinator.startResolution(
            identity = song.toRecordingIdentity(),
            forceRefresh = true
        )
    }

    fun playResolvedFullSong() {
        resolutionCoordinator?.playResolved(
            playbackController = playbackController,
            scope = viewModelScope,
            queueContext = queueManager.queue
        )
    }

    fun retryFullSongResolution() {
        val coordinator = resolutionCoordinator ?: return
        val song = playbackController.playbackState.value.currentSong
        if (song != null && song.isPreviewOnly) {
            coordinator.startResolution(song.toRecordingIdentity(), forceRefresh = true)
        } else {
            coordinator.retry(scope = viewModelScope, playbackController = playbackController)
        }
    }

    fun dismissResolutionBanner() {
        resolutionCoordinator?.dismiss()
    }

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

        // Observe playback for lyrics, visualizer, history, favorites, and full-version lookup
        observePlaybackForLyrics()
        observeLyricsState()
        observeVisualizerSession()
        observePlaybackHistory()
        observeCurrentFavorite()
        observePlaybackForFullVersionResolution()
    }

    private fun observeLyricsState() {
        viewModelScope.launch {
            lyricsRepository.lyricsState.collect { state ->
                val song = playbackController.playbackState.value.currentSong
                when (state) {
                    is LyricsState.Synced -> {
                        publishLyricsStateAsLines(state, song?.id?.value)
                    }
                    is LyricsState.Plain -> {
                        publishLyricsStateAsLines(state, song?.id?.value)
                    }
                    is LyricsState.Searching -> {
                        if (currentLyrics.isEmpty()) {
                            _lyricsUiState.value = LyricsUiState.Searching(state.message)
                        }
                    }
                    is LyricsState.TryingAnotherSource -> {
                        if (currentLyrics.isEmpty()) {
                            _lyricsUiState.value = LyricsUiState.TryingAnotherSource(
                                providerName = "another source",
                                message = "Trying another lyrics source..."
                            )
                        }
                    }
                    is LyricsState.TemporarilyUnavailable -> {
                        if (currentLyrics.isEmpty()) {
                            _lyricsUiState.value = LyricsUiState.TemporarilyUnavailable(state.message)
                        }
                    }
                    is LyricsState.NotFound -> {
                        if (currentLyrics.isEmpty()) {
                            _lyricsUiState.value = LyricsUiState.Empty
                        }
                    }
                    is LyricsState.Unavailable -> {
                        if (currentLyrics.isEmpty()) {
                            _lyricsUiState.value = LyricsUiState.Empty
                        }
                    }
                }
            }
        }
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
            try {
                val wasFav = _isCurrentFavorite.value
                toggleFavoriteUseCase(song.id)
                if (wasFav) {
                    com.arclune.ui.components.ArcluneFeedbackHub.info("Song removed from Bookmarks")
                } else {
                    com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                        message = "Song added to Bookmarks",
                        actionLabel = "View",
                        destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                    )
                }
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't update Bookmark")
            }
        }
    }

    fun setVisualizerMode(mode: VisualizerMode) {
        viewModelScope.launch {
            settingsRepository.setVisualizerModeIndex(mode.index)
        }
    }

    /**
     * Notify the shared analysis pipeline of an explicit seek so stale PCM
     * history is discarded immediately. Called alongside [PlaybackController.seekTo].
     */
    fun notifySeek() {
        visualizerController.onSeek()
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
     * Streamed songs are persisted (metadata) and recorded under their stable
     * library identity via [PersistStreamedSongUseCase], so they enter the
     * same Recently Played / Artist / Album lifecycle as downloaded songs.
     */
    private fun observePlaybackHistory() {
        viewModelScope.launch {
            var lastRecordedId: String? = null
            playbackController.playbackState.collect { state ->
                val song = state.currentSong
                val id = song?.id?.value
                if (song != null && song.source != com.arclune.domain.model.SongSource.PREVIEW && state.isPlaying && id != null && id != lastRecordedId) {
                    lastRecordedId = id
                    // Fire-and-forget, never block playback. The use case does
                    // its database work on background dispatchers internally.
                    launch {
                        try { persistStreamedSongUseCase(song) } catch (_: Exception) {}
                    }
                }
                if (song == null) lastRecordedId = null
                // Also handle song change while paused: reset so next play records
                // We keep lastRecordedId; if same song is played again after different song, it will record.
            }
        }
    }

    // ── Song download (player song-options menu) ─────────────────────────────
    // Same shared wiring as Search/Home/Library: canonical state from the
    // downloads flow, enqueue through the existing download pipeline
    // (deduped per provider identity — a second tap retries, never duplicates).

    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun downloadSong(song: Song) {
        viewModelScope.launch { songDownloadHelper.download(song) }
    }

    override fun onCleared() {
        // Singleton VisualizerController lifecycle is owned by ArclunePlaybackService.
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
                    lyricsRepository.clearLyrics()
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
                                    durationMs = durationMs,
                                    // Phase 1.4: genuine provider identity for
                                    // exact-ID provider gating downstream.
                                    provider = song.providerId
                                )
                            } catch (e: CancellationException) {
                                // Superseded by a newer track: stay silent and
                                // rethrow so cancellation is never converted
                                // into a terminal lyrics state.
                                throw e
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
                publishLyricLines(lyrics, loadSongId)
            } catch (e: CancellationException) {
                // Superseded by a newer track/null-flap/refresh: stay silent so
                // the stale job can never overwrite newer UI state with Error.
                // Rethrow to preserve structured-concurrency cancellation.
                throw e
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
                if (state is LyricsState.Unavailable || state is LyricsState.NotFound) {
                    // A failed refresh must not wipe existing local lyrics from
                    // the panel: re-serve sidecar/Room/memory content when any
                    // is still available (physically observed: Reload with dead
                    // network replaced visible sidecar lyrics with Empty).
                    try {
                        val fallbackLines = getLyricsUseCase(song)
                        if (fallbackLines.isNotEmpty()) {
                            publishLyricLines(fallbackLines, song.id.value)
                            return@launch
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {}
                }
                publishLyricsStateAsLines(state, song.id.value)
            } catch (e: CancellationException) {
                // Superseded refresh (e.g. track changed mid-refresh): stay
                // silent and rethrow; never convert cancellation into Error.
                throw e
            } catch (_: Exception) {
                _lyricsUiState.value = LyricsUiState.Error
            }
        }
    }

    /**
     * Manual Choose-lyrics override: applies the validated candidate for
     * [providerId] immediately (persisting the per-track preference) and falls
     * back to automatic ranking when that provider is unusable right now.
     * Shares the cancellation/authority semantics of [refreshLyrics].
     */
    fun chooseLyricsProvider(providerId: String, song: Song? = playbackController.playbackState.value.currentSong) {
        if (song == null || providerId.isBlank()) return
        lyricsLoadJob?.cancel()
        _lyricsUiState.value = LyricsUiState.Loading

        lyricsLoadJob = viewModelScope.launch {
            try {
                val state = lyricsRepository.chooseLyricsProvider(
                    trackId = song.providerTrackId ?: song.id.value,
                    title = song.title,
                    artist = song.artist,
                    durationMs = song.durationMs,
                    providerId = providerId,
                    provider = song.providerId
                )
                publishLyricsStateAsLines(state, song.id.value)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _lyricsUiState.value = LyricsUiState.Error
            }
        }
    }

    /**
     * Converts a resolved [LyricsState] into lyric lines and publishes
     * [LyricsUiState], preserving the active-line/word sync contract.
     *
     * Phase 1.4: [expectedSongId] guards the publish — a superseded load that
     * already passed its last suspension point (cancellation can no longer
     * retract it) must not overwrite the newly selected track's state.
     */
    private fun publishLyricsStateAsLines(state: LyricsState, expectedSongId: String? = null) {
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
                // Unsynchronized plain text: emit lines with timestamp 0L without fake ticking timestamps
                state.text.lines()
                    .filter { it.isNotBlank() }
                    .map { line ->
                        LyricsLine(timestampMs = 0L, text = line)
                    }
            }
            is LyricsState.Unavailable,
            is LyricsState.NotFound,
            is LyricsState.Searching,
            is LyricsState.TryingAnotherSource,
            is LyricsState.TemporarilyUnavailable -> emptyList()
        }
        publishLyricLines(converted, expectedSongId)
    }

    /**
     * Publishes already-resolved [lines] (e.g. sidecar/Room re-read after a
     * failed refresh) with the same active-line/word sync contract.
     *
     * Phase 1.4: [expectedSongId] guard, see [publishLyricsStateAsLines].
     */
    private fun publishLyricLines(converted: List<LyricsLine>, expectedSongId: String? = null) {
        if (!isCurrentSong(expectedSongId)) return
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
    }

    // ── Existing API (unchanged) ──────────────────────────────────────────────

    /**
     * Phase 1.4 publish-guard predicate, unit-tested: a superseded load that
     * already passed its last suspension point (cancellation can no longer
     * retract it) must not overwrite the newly selected track's state.
     */
    internal fun isCurrentSong(songId: String?): Boolean =
        songId == null ||
            playbackController.playbackState.value.currentSong?.id?.value == songId

    fun getQueuePositionInfo(): String? {
        val current = playbackController.playbackState.value.currentSong ?: return null
        val total = queueManager.size
        if (total <= 0) return null
        val index = queueManager.findSongIndexById(current.id.value)
        return if (index >= 0) "TRACK ${index + 1} OF $total" else null
    }

    val queue: StateFlow<List<Song>> = playbackController.queueFlow

    fun playQueueIndex(index: Int) {
        playbackController.playQueueIndex(index)
    }

    fun removeQueueItem(index: Int) {
        playbackController.removeQueueItem(index)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        playbackController.moveQueueItem(fromIndex, toIndex)
    }

    fun clearQueue() {
        playbackController.clearQueue()
    }
}
