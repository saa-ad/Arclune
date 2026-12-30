package com.arclune.ui.home

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Download
import com.arclune.domain.model.InteractedPlaylist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetHomeCatalogDiscoveryUseCase
import com.arclune.domain.usecase.GetHomeRecommendationsUseCase
import com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoteSongLibraryActions
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.components.selectPlaylistCollageArtworks
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.LibraryViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class HomeViewModel private constructor(
    private val getSongsUseCase: GetSongsUseCase,
    private val getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
    private val permissionManager: PermissionManager,
    private val playSongUseCase: PlaySongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val getMostInteractedPlaylistsUseCase: GetMostInteractedPlaylistsUseCase,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
    private val songDownloadHelper: SongDownloadHelper,
    private val musicRepository: MusicRepository,
    private val getHomeRecommendationsUseCase: GetHomeRecommendationsUseCase,
    private val playbackController: PlaybackController?,
    @Dispatcher(ArcluneDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher,
    private val catalogRepository: CatalogRepository?,
    private val homeCatalogDiscoveryUseCase: GetHomeCatalogDiscoveryUseCase?,
    private val favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase?,
    private val addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ViewModel() {

    @Inject
    constructor(
        getSongsUseCase: GetSongsUseCase,
        getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase: GetMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        getHomeRecommendationsUseCase: GetHomeRecommendationsUseCase,
        playbackController: PlaybackController,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher,
        catalogRepository: CatalogRepository,
        homeCatalogDiscoveryUseCase: GetHomeCatalogDiscoveryUseCase,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase
    ) : this(
        getSongsUseCase = getSongsUseCase,
        getRecentlyPlayedUseCase = getRecentlyPlayedUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase = getMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        getHomeRecommendationsUseCase = getHomeRecommendationsUseCase,
        playbackController = playbackController as PlaybackController?,
        defaultDispatcher = defaultDispatcher,
        catalogRepository = catalogRepository,
        homeCatalogDiscoveryUseCase = homeCatalogDiscoveryUseCase,
        favoriteProviderTrackUseCase = favoriteProviderTrackUseCase,
        addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase,
        marker = Unit
    )

    // Backward-compatible 12-arg constructor for existing unit tests
    constructor(
        getSongsUseCase: GetSongsUseCase,
        getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase: GetMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository
    ) : this(
        getSongsUseCase = getSongsUseCase,
        getRecentlyPlayedUseCase = getRecentlyPlayedUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase = getMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        getHomeRecommendationsUseCase = GetHomeRecommendationsUseCase(musicRepository),
        playbackController = null,
        defaultDispatcher = Dispatchers.Default,
        catalogRepository = null,
        homeCatalogDiscoveryUseCase = null,
        favoriteProviderTrackUseCase = null,
        addProviderTrackToPlaylistUseCase = null,
        marker = Unit
    )

    // Test constructor with distinct JVM signature allowing optional PlaybackController & custom dispatcher
    internal constructor(
        getSongsUseCase: GetSongsUseCase,
        getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase: GetMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        playbackController: PlaybackController?,
        defaultDispatcher: CoroutineDispatcher,
        @Suppress("UNUSED_PARAMETER") recommendationEngine: PlaylistRecommendationEngine = PlaylistRecommendationEngine(),
        getHomeRecommendationsUseCase: GetHomeRecommendationsUseCase = GetHomeRecommendationsUseCase(musicRepository)
    ) : this(
        getSongsUseCase = getSongsUseCase,
        getRecentlyPlayedUseCase = getRecentlyPlayedUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase = getMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        getHomeRecommendationsUseCase = getHomeRecommendationsUseCase,
        playbackController = playbackController,
        defaultDispatcher = defaultDispatcher,
        catalogRepository = null,
        homeCatalogDiscoveryUseCase = null,
        favoriteProviderTrackUseCase = null,
        addProviderTrackToPlaylistUseCase = null,
        marker = Unit
    )

    // Extended test constructor allowing fake CatalogRepository and remote action use cases
    internal constructor(
        getSongsUseCase: GetSongsUseCase,
        getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        toggleFavoriteUseCase: ToggleFavoriteUseCase,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase: GetMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
        songDownloadHelper: SongDownloadHelper,
        musicRepository: MusicRepository,
        playbackController: PlaybackController?,
        defaultDispatcher: CoroutineDispatcher,
        catalogRepository: CatalogRepository?,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase? = null,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase? = null,
        @Suppress("UNUSED_PARAMETER") recommendationEngine: PlaylistRecommendationEngine = PlaylistRecommendationEngine(),
        getHomeRecommendationsUseCase: GetHomeRecommendationsUseCase = GetHomeRecommendationsUseCase(musicRepository)
    ) : this(
        getSongsUseCase = getSongsUseCase,
        getRecentlyPlayedUseCase = getRecentlyPlayedUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        toggleFavoriteUseCase = toggleFavoriteUseCase,
        addSongToPlaylistUseCase = addSongToPlaylistUseCase,
        createPlaylistUseCase = createPlaylistUseCase,
        getPlaylistsUseCase = getPlaylistsUseCase,
        getMostInteractedPlaylistsUseCase = getMostInteractedPlaylistsUseCase,
        getPlaylistSongsUseCase = getPlaylistSongsUseCase,
        songDownloadHelper = songDownloadHelper,
        musicRepository = musicRepository,
        getHomeRecommendationsUseCase = getHomeRecommendationsUseCase,
        playbackController = playbackController,
        defaultDispatcher = defaultDispatcher,
        catalogRepository = catalogRepository,
        homeCatalogDiscoveryUseCase = catalogRepository?.let(::GetHomeCatalogDiscoveryUseCase),
        favoriteProviderTrackUseCase = favoriteProviderTrackUseCase,
        addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase,
        marker = Unit
    )

    private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private data class RemoteCatalogSlice(
        val state: RemoteHomeCatalogState = RemoteHomeCatalogState.Idle,
        val albums: List<HomeRemoteAlbumItem> = emptyList(),
        val artists: List<HomeRemoteArtistItem> = emptyList(),
        val tracks: List<HomeRemoteTrackItem> = emptyList()
    )

    private val _hasPermissionFlow = MutableStateFlow(permissionManager.hasAudioPermission())
    private val _remoteSliceFlow = MutableStateFlow(RemoteCatalogSlice())
    private val remoteSeedMutex = Mutex()

    private var loadJob: Job? = null
    private var remoteDiscoveryJob: Job? = null
    @Volatile
    private var latestLibrarySongs: List<Song> = emptyList()
    @Volatile
    private var latestFavoriteSongs: List<Song> = emptyList()
    @Volatile
    private var latestRecentlyPlayed: List<Song> = emptyList()
    @Volatile
    private var latestCuratedPlaylistIds: List<Long> = emptyList()
    @Volatile
    private var lastRemoteSeedSignature: String? = null
    private var lastLoadedSeeds: List<String> = emptyList()

    val favoriteSongIds: StateFlow<Set<MediaId>> = musicRepository.getFavoriteSongIds()
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val playlists: StateFlow<List<Playlist>> = getPlaylistsUseCase()
        .map { orderPlaylistsForHome(it) }
        .distinctUntilChanged()
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Most interacted playlists (local playback history only, top 3).
     * Empty until the user actually plays playlist tracks.
     */
    val mostInteractedPlaylists: StateFlow<List<InteractedPlaylist>> =
        getMostInteractedPlaylistsUseCase()
            .distinctUntilChanged()
            .catch { emit(emptyList()) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Cover collage per displayed playlist, scoped to the Home playlist rail and
     * spotlight candidates so every playlist without a custom cover gets artwork.
     */
    val playlistCovers: StateFlow<Map<Long, List<Uri>>> =
        combine(playlists, mostInteractedPlaylists) { orderedPlaylists, interacted ->
            (orderedPlaylists.take(MAX_HOME_PLAYLISTS) + interacted.map { it.playlist })
                .distinctBy { it.id }
        }
            .distinctUntilChanged()
            .flatMapLatest { targetPlaylists ->
                val needsCollage = targetPlaylists.filter { it.coverPath.isNullOrBlank() }
                if (needsCollage.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(
                        needsCollage.map { playlist ->
                            getPlaylistSongsUseCase(playlist.id)
                                .map { songs ->
                                    playlist.id to selectPlaylistCollageArtworks(songs)
                                }
                                .distinctUntilChanged()
                                .catch { emit(playlist.id to emptyList()) }
                        }
                    ) { pairs -> pairs.toMap() }
                }
            }
            .flowOn(defaultDispatcher)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun observeIsFavorite(songId: MediaId): Flow<Boolean> =
        musicRepository.observeIsFavorite(songId).catch { emit(false) }

    fun downloadSong(song: Song) {
        viewModelScope.launch { songDownloadHelper.download(song) }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try {
                toggleFavoriteUseCase(songId)
                com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                    message = "Updated Bookmarks",
                    actionLabel = "View",
                    destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't update Bookmark")
            }
        }
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            try {
                val wasFav = song.matchesFavoriteIds(favoriteSongIds.value)
                RemoteSongLibraryActions.toggleFavorite(
                    song = song,
                    musicRepository = musicRepository,
                    toggleFavoriteUseCase = toggleFavoriteUseCase,
                    favoriteProviderTrackUseCase = favoriteProviderTrackUseCase,
                    knownFavoriteIds = favoriteSongIds.value
                )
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

    fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        viewModelScope.launch {
            try {
                addSongToPlaylistUseCase(playlistId, songId)
                val plName = _uiState.value.displayedPlaylists.firstOrNull { it.id == playlistId }?.name ?: "Playlist"
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $plName",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.PlaylistDetail.routeFor(playlistId)
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't add song to playlist")
            }
        }
    }

    fun addSongToPlaylist(playlistId: Long, song: Song) {
        viewModelScope.launch {
            try {
                RemoteSongLibraryActions.addSongToPlaylist(
                    playlistId = playlistId,
                    song = song,
                    addSongToPlaylistUseCase = addSongToPlaylistUseCase,
                    addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase
                )
                val plName = _uiState.value.displayedPlaylists.firstOrNull { it.id == playlistId }?.name ?: "Playlist"
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $plName",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.PlaylistDetail.routeFor(playlistId)
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't add song to playlist")
            }
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: MediaId) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = createPlaylistUseCase(trimmed)
                addSongToPlaylistUseCase(newId, songId)
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $trimmed",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.PlaylistDetail.routeFor(newId)
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't create playlist")
            }
        }
    }

    fun createPlaylistAndAddSong(name: String, song: Song) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                RemoteSongLibraryActions.createPlaylistAndAddSong(
                    name = trimmed,
                    song = song,
                    createPlaylistUseCase = createPlaylistUseCase,
                    addSongToPlaylistUseCase = addSongToPlaylistUseCase,
                    addProviderTrackToPlaylistUseCase = addProviderTrackToPlaylistUseCase
                )
                com.arclune.ui.components.ArcluneFeedbackHub.success(
                    message = "Song added to $trimmed",
                    actionLabel = "Open",
                    destinationRoute = com.arclune.ui.navigation.Screen.Playlists.route
                )
            } catch (_: Exception) {
                com.arclune.ui.components.ArcluneFeedbackHub.error("Couldn't create playlist")
            }
        }
    }

    /**
     * Plays [song] using its originating Home section [queue] as contextual queue.
     * If [song] is already the active track in [PlaybackController], toggles play/pause
     * cleanly instead of restarting playback from the beginning.
     */
    fun playSong(song: Song, queue: List<Song> = emptyList()) {
        val activeState = playbackController?.playbackState?.value
        if (isSameSongIdentity(activeState?.currentSong, song)) {
            if (activeState?.isPlaying == true) {
                playbackController.pause()
            } else {
                playbackController?.resume()
            }
            return
        }

        val contextualQueue = resolveContextualQueue(song, queue)
        viewModelScope.launch {
            playSongUseCase(song, contextualQueue)
        }
    }

    /**
     * Plays or pauses the current [FeaturedSpotlight] collection using the same
     * contextual resolution path as PlaylistDetail / AlbumDetail.
     */
    fun playFeaturedSpotlight() {
        val spotlight = _uiState.value.featuredSpotlight ?: return
        viewModelScope.launch {
            when (spotlight) {
                is FeaturedSpotlight.PlaylistSpotlight -> {
                    val tracks = try {
                        getPlaylistSongsUseCase(spotlight.playlist.id).first()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                    if (tracks.isEmpty()) return@launch

                    val activeState = playbackController?.playbackState?.value
                    val activeId = activeState?.currentSong?.id?.value
                    if (activeId != null && tracks.any { it.id.value == activeId }) {
                        if (activeState.isPlaying) playbackController.pause() else playbackController.resume()
                    } else {
                        playSongUseCase(tracks.first(), tracks, spotlight.playlist.id)
                    }
                }
                is FeaturedSpotlight.AlbumSpotlight -> {
                    val remoteProviderId = spotlight.remoteProviderId
                    val remoteAlbumId = spotlight.remoteAlbumId
                    val albumTracks = if (!remoteProviderId.isNullOrBlank() && !remoteAlbumId.isNullOrBlank()) {
                        when (val res = catalogRepository?.getAlbum(remoteProviderId, remoteAlbumId)) {
                            is CatalogResult.Success -> res.data.tracks.mapNotNull { it.toPlayableSongOrNull() }
                            else -> emptyList()
                        }
                    } else {
                        LocalMusicSource
                            .groupSongsByAlbumId(latestLibrarySongs)[spotlight.album.id.value]
                            .orEmpty()
                    }
                    if (albumTracks.isEmpty()) return@launch

                    val activeState = playbackController?.playbackState?.value
                    val activeId = activeState?.currentSong?.id?.value
                    if (activeId != null && albumTracks.any { it.id.value == activeId }) {
                        if (activeState.isPlaying) playbackController.pause() else playbackController.resume()
                    } else {
                        playSongUseCase(albumTracks.first(), albumTracks)
                    }
                }
            }
        }
    }

    /**
     * Checks permission on screen re-entry without canceling or restarting an
     * already-active collection when permission state has not changed.
     */
    fun syncPermissionAndObserveIfNeeded() {
        val hasAudio = permissionManager.hasAudioPermission()
        val previouslyPermitted = _hasPermissionFlow.value
        _hasPermissionFlow.value = hasAudio
        if (loadJob?.isActive != true || (!previouslyPermitted && hasAudio)) {
            loadHomeData(force = !previouslyPermitted && hasAudio)
        }
    }

    fun refreshFromUser() {
        if (_uiState.value.isUserRefreshing) return
        _uiState.update { it.copy(isUserRefreshing = true) }
        loadHomeData(force = false)
        val discoveryUseCase = homeCatalogDiscoveryUseCase
        if (discoveryUseCase == null) {
            _uiState.update { it.copy(isUserRefreshing = false) }
            return
        }
        viewModelScope.launch(defaultDispatcher) {
            try {
                remoteSeedMutex.withLock {
                    lastRemoteSeedSignature = null
                    val seeds = resolveCurrentDiscoverySeeds(discoveryUseCase)
                    launchRemoteDiscovery(discoveryUseCase, seeds, discoveryUseCase.seedSignature(seeds), force = true)
                }
                remoteDiscoveryJob?.join()
            } finally {
                _uiState.update { it.copy(isUserRefreshing = false) }
            }
        }
    }

    fun retryRemoteCatalog() {
        val discoveryUseCase = homeCatalogDiscoveryUseCase ?: return
        viewModelScope.launch(defaultDispatcher) {
            remoteSeedMutex.withLock {
                lastRemoteSeedSignature = null
                val seeds = resolveCurrentDiscoverySeeds(discoveryUseCase)
                launchRemoteDiscovery(discoveryUseCase, seeds, discoveryUseCase.seedSignature(seeds), force = true)
            }
        }
    }

    init {
        loadHomeData()
    }

    fun loadHomeData(force: Boolean = false) {
        val hasAudio = permissionManager.hasAudioPermission()
        _hasPermissionFlow.value = hasAudio

        val hasExistingData = _uiState.value.totalSongs > 0 ||
            _uiState.value.recentlyAddedSongs.isNotEmpty() ||
            _uiState.value.displayedPlaylists.isNotEmpty()
        if (!hasExistingData || force) {
            _uiState.update { it.copy(isLoading = !hasExistingData || force, hasPermission = hasAudio) }
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                // Stage 1: Heavy library derivation runs only when unified songs emit.
                val librarySnapshotFlow: Flow<LibrarySnapshot> = getSongsUseCase()
                    .catch { e ->
                        if (e is CancellationException) throw e
                        emit(emptyList())
                    }
                    .distinctUntilChanged()
                    .map { songs ->
                        val allAlbums = LocalMusicSource.deriveAlbums(songs)
                        val allArtists = LocalMusicSource.deriveArtists(songs)
                        val artistArtworkMap = deriveArtistArtworks(songs)
                        val recentlyAdded = songs.sortedByDescending { it.dateAdded }.take(MAX_RECENTLY_ADDED)
                        val latestAlbum = selectLatestAlbum(allAlbums, songs)
                        val latestAlbumTrackIds = if (latestAlbum != null) {
                            LocalMusicSource.groupSongsByAlbumId(songs)[latestAlbum.id.value]
                                .orEmpty()
                                .map { it.id.value }
                                .toSet()
                        } else {
                            emptySet()
                        }
                        LibrarySnapshot(
                            songs = songs,
                            totalSongs = songs.size,
                            totalAlbums = allAlbums.size,
                            totalArtists = allArtists.size,
                            albums = allAlbums.take(MAX_HOME_ALBUMS),
                            artists = allArtists.take(MAX_HOME_ARTISTS),
                            artistArtworks = artistArtworkMap,
                            recentlyAddedSongs = recentlyAdded,
                            latestAlbum = latestAlbum,
                            latestAlbumTrackIds = latestAlbumTrackIds
                        )
                    }
                    .flowOn(defaultDispatcher)

                val fullRecentFlow = getRecentlyPlayedUseCase()
                    .map { list -> list.distinctBy { it.id.value } }
                    .distinctUntilChanged()
                    .catch { e ->
                        if (e is CancellationException) throw e
                        emit(emptyList())
                    }

                val favMediaIdsFlow = musicRepository.getFavoriteSongIds()
                    .distinctUntilChanged()
                    .catch { e ->
                        if (e is CancellationException) throw e
                        emit(emptySet())
                    }

                val recSignalsFlow = getHomeRecommendationsUseCase.observeSignals()
                    .distinctUntilChanged()

                // Recompute recommendations ONLY when library songs, history, favorites, or
                // listening/membership signals change — never on playlist renames or cover edits.
                val recommendationSliceFlow = combine(
                    librarySnapshotFlow.map { it.songs }.distinctUntilChanged(),
                    fullRecentFlow,
                    favMediaIdsFlow,
                    recSignalsFlow
                ) { librarySongs, fullRecent, favMediaIds, signals ->
                    val result = getHomeRecommendationsUseCase.generate(
                        librarySongs = librarySongs,
                        recentlyPlayed = fullRecent,
                        favoriteIds = favMediaIds,
                        signals = signals,
                        limit = MAX_RECOMMENDATIONS
                    )
                    RecommendationSlice(
                        recommendations = result.songs,
                        favoriteSongs = result.resolvedFavorites.take(MAX_FAVORITE_SEEDS),
                        recentlyPlayed = fullRecent.take(MAX_RECENTLY_PLAYED),
                        isColdStart = result.isColdStart
                    )
                }
                    .distinctUntilChanged()
                    .flowOn(defaultDispatcher)

                val orderedPlaylistsFlow = getPlaylistsUseCase()
                    .map { orderPlaylistsForHome(it) }
                    .distinctUntilChanged()
                    .catch { e ->
                        if (e is CancellationException) throw e
                        emit(emptyList())
                    }

                val interactedFlow = getMostInteractedPlaylistsUseCase()
                    .distinctUntilChanged()
                    .catch { e ->
                        if (e is CancellationException) throw e
                        emit(emptyList())
                    }

                val homeDynamicFlow = combine(
                    librarySnapshotFlow,
                    recommendationSliceFlow,
                    orderedPlaylistsFlow,
                    interactedFlow
                ) { lib, recSlice, orderedPlaylists, interacted ->
                    latestLibrarySongs = lib.songs
                    latestFavoriteSongs = recSlice.favoriteSongs
                    latestRecentlyPlayed = recSlice.recentlyPlayed
                    latestCuratedPlaylistIds = orderedPlaylists.filter { it.isCurated }.map { it.id }

                    val displayedPlaylists = orderedPlaylists.take(MAX_HOME_PLAYLISTS)
                    val covers = playlistCovers.value
                    val spotlight = selectFeaturedSpotlight(
                        mostInteracted = interacted,
                        allPlaylists = orderedPlaylists,
                        latestAlbum = lib.latestAlbum,
                        playlistCovers = covers,
                        latestAlbumTrackIds = lib.latestAlbumTrackIds
                    )

                    HomeUiState(
                        isLoading = false,
                        hasPermission = _hasPermissionFlow.value,
                        totalSongs = lib.totalSongs,
                        totalAlbums = lib.totalAlbums,
                        totalArtists = lib.totalArtists,
                        recentlyAddedSongs = lib.recentlyAddedSongs,
                        recentlyPlayed = recSlice.recentlyPlayed,
                        favoriteSongs = recSlice.favoriteSongs,
                        recommendations = recSlice.recommendations,
                        isColdStartRecommendations = recSlice.isColdStart,
                        albums = lib.albums,
                        artists = lib.artists,
                        artistArtworks = lib.artistArtworks,
                        displayedPlaylists = displayedPlaylists,
                        featuredSpotlight = spotlight
                    )
                }.flowOn(defaultDispatcher)

                combine(homeDynamicFlow, playlistCovers, _remoteSliceFlow, _hasPermissionFlow) { state, covers, remote, hasPerm ->
                    val hydratedSpotlight = when (val current = state.featuredSpotlight) {
                        is FeaturedSpotlight.PlaylistSpotlight -> {
                            val playlistCollage = covers[current.playlist.id].orEmpty()
                            val fallbackArt = current.artworkUri ?: playlistCollage.firstOrNull()
                            current.copy(
                                artworkUri = fallbackArt,
                                collageArtworks = playlistCollage
                            )
                        }
                        else -> current
                    }
                    val finalSpotlight = hydratedSpotlight
                        ?: selectRemoteFallbackSpotlight(remote.albums)

                    state.copy(
                        hasPermission = hasPerm,
                        featuredSpotlight = finalSpotlight,
                        remoteCatalogState = remote.state,
                        remoteAlbums = remote.albums,
                        remoteArtists = remote.artists,
                        remoteTracks = remote.tracks
                    )
                }
                    .distinctUntilChanged()
                    .collect { nextState ->
                        _uiState.value = nextState
                        maybeTriggerRemoteDiscovery()
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }

    private fun maybeTriggerRemoteDiscovery() {
        val discoveryUseCase = homeCatalogDiscoveryUseCase ?: return
        viewModelScope.launch(defaultDispatcher) {
            remoteSeedMutex.withLock {
                val seeds = resolveCurrentDiscoverySeeds(discoveryUseCase)
                val signature = discoveryUseCase.seedSignature(seeds)
                if (signature == lastRemoteSeedSignature) return@launch
                launchRemoteDiscovery(discoveryUseCase, seeds, signature, force = false)
            }
        }
    }

    private suspend fun resolveCurrentDiscoverySeeds(
        discoveryUseCase: GetHomeCatalogDiscoveryUseCase
    ): List<String> {
        val personalFirst = discoveryUseCase.deriveSeeds(
            favoriteSongs = latestFavoriteSongs,
            recentlyPlayed = latestRecentlyPlayed,
            curatedPlaylistSongs = emptyList(),
            librarySongs = latestLibrarySongs
        )
        // Skip curated playlist DB reads when personal history/favorites already yield bounded seeds
        val personalOnly = (latestFavoriteSongs + latestRecentlyPlayed).isNotEmpty()
        val curatedSongs = if (personalFirst.size < GetHomeCatalogDiscoveryUseCase.DEFAULT_MAX_SEEDS && latestCuratedPlaylistIds.isNotEmpty()) {
            val targetId = latestCuratedPlaylistIds.first()
            try {
                getPlaylistSongsUseCase(targetId).first()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        } else {
            emptyList()
        }
        return if (personalOnly || curatedSongs.isNotEmpty() || latestLibrarySongs.isNotEmpty()) {
            discoveryUseCase.deriveSeeds(
                favoriteSongs = latestFavoriteSongs,
                recentlyPlayed = latestRecentlyPlayed,
                curatedPlaylistSongs = curatedSongs,
                librarySongs = latestLibrarySongs
            )
        } else {
            personalFirst
        }
    }

    private fun launchRemoteDiscovery(
        discoveryUseCase: GetHomeCatalogDiscoveryUseCase,
        seeds: List<String>,
        signature: String,
        force: Boolean
    ) {
        if (!force && signature == lastRemoteSeedSignature && remoteDiscoveryJob?.isActive == true) {
            return
        }
        lastRemoteSeedSignature = signature
        lastLoadedSeeds = seeds
        remoteDiscoveryJob?.cancel()
        remoteDiscoveryJob = viewModelScope.launch {
            _remoteSliceFlow.update { it.copy(state = RemoteHomeCatalogState.Loading) }
            try {
                val result = discoveryUseCase.discover(seeds)
                val mappedAlbums = result.albums.map {
                    HomeRemoteAlbumItem(it.album, it.routeId, it.providerLabel)
                }
                val mappedArtists = result.artists.map {
                    HomeRemoteArtistItem(it.artist, it.routeId, it.providerLabel)
                }
                val mappedTracks = result.tracks.map {
                    HomeRemoteTrackItem(it.track, it.song, it.isPreviewOnly, it.providerLabel)
                }
                val mappedStatus = when (val st = result.status) {
                    is GetHomeCatalogDiscoveryUseCase.Status.Loaded -> RemoteHomeCatalogState.Loaded
                    is GetHomeCatalogDiscoveryUseCase.Status.PartialFailure -> RemoteHomeCatalogState.PartialFailure(st.failedProviders)
                    is GetHomeCatalogDiscoveryUseCase.Status.AllFailed -> RemoteHomeCatalogState.AllFailed(st.message)
                }
                _remoteSliceFlow.value = RemoteCatalogSlice(
                    state = mappedStatus,
                    albums = mappedAlbums,
                    artists = mappedArtists,
                    tracks = mappedTracks
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _remoteSliceFlow.update { current ->
                    val message = e.localizedMessage ?: "Remote discovery failed"
                    val status = if (current.albums.isNotEmpty() || current.artists.isNotEmpty() || current.tracks.isNotEmpty()) {
                        RemoteHomeCatalogState.PartialFailure(
                            mapOf(
                                "discovery" to com.arclune.domain.repository.CatalogProviderFailure(
                                    providerId = "discovery",
                                    message = message,
                                    cause = e
                                )
                            )
                        )
                    } else {
                        RemoteHomeCatalogState.AllFailed(message)
                    }
                    current.copy(state = status)
                }
            }
        }
    }

    private fun selectRemoteFallbackSpotlight(
        remoteAlbums: List<HomeRemoteAlbumItem>
    ): FeaturedSpotlight.AlbumSpotlight? {
        val candidate = remoteAlbums.firstOrNull { it.routeId != null && !it.album.artworkUrl.isNullOrBlank() }
            ?: remoteAlbums.firstOrNull { it.routeId != null }
            ?: return null
        val catalogAlbum = candidate.album
        val routeId = candidate.routeId ?: return null
        val trackCount = catalogAlbum.trackCount.takeIf { it > 0 } ?: catalogAlbum.tracks.size
        val metaParts = buildList {
            add(catalogAlbum.artist)
            if (catalogAlbum.year > 0) add("${catalogAlbum.year}")
            if (trackCount > 0) add(if (trackCount == 1) "1 track" else "$trackCount tracks")
        }
        return FeaturedSpotlight.AlbumSpotlight(
            album = Album(
                id = MediaId(routeId),
                title = catalogAlbum.title,
                artist = catalogAlbum.artist,
                songCount = trackCount,
                artworkUri = parseUriOrNull(catalogAlbum.artworkUrl),
                year = catalogAlbum.year
            ),
            title = catalogAlbum.title,
            kicker = "DISCOVER ALBUM",
            description = metaParts.joinToString(" • "),
            artworkUri = parseUriOrNull(catalogAlbum.artworkUrl),
            remoteRouteId = routeId,
            remoteProviderId = catalogAlbum.providerId,
            remoteAlbumId = catalogAlbum.providerAlbumId
        )
    }

    private data class RecommendationSlice(
        val recommendations: List<Song>,
        val favoriteSongs: List<Song>,
        val recentlyPlayed: List<Song>,
        val isColdStart: Boolean
    )

    private data class LibrarySnapshot(
        val songs: List<Song>,
        val totalSongs: Int,
        val totalAlbums: Int,
        val totalArtists: Int,
        val albums: List<Album>,
        val artists: List<Artist>,
        val artistArtworks: Map<String, Uri>,
        val recentlyAddedSongs: List<Song>,
        val latestAlbum: Album?,
        val latestAlbumTrackIds: Set<String> = emptySet()
    )

    companion object {
        internal const val MAX_RECENTLY_PLAYED = 10
        internal const val MAX_FAVORITE_SEEDS = 10
        internal const val MAX_RECOMMENDATIONS = 8
        internal const val MAX_HOME_ALBUMS = 4
        internal const val MAX_HOME_ARTISTS = 8
        internal const val MAX_HOME_PLAYLISTS = 8
        internal const val MAX_RECENTLY_ADDED = 5

        private fun isSameSongIdentity(active: Song?, target: Song): Boolean {
            if (active == null) return false
            if (active.id.value == target.id.value) return true
            val ap = active.providerId?.takeIf { it.isNotBlank() }
            val at = active.providerTrackId?.takeIf { it.isNotBlank() }
            val tp = target.providerId?.takeIf { it.isNotBlank() }
            val tt = target.providerTrackId?.takeIf { it.isNotBlank() }
            return ap != null && at != null && ap.equals(tp, ignoreCase = true) && at == tt
        }

        private fun parseUriOrNull(raw: String?): Uri? {
            val trimmed = raw?.trim()?.takeIf { it.isNotBlank() } ?: return null
            return try {
                Uri.parse(trimmed)
            } catch (_: Throwable) {
                null
            }
        }

        /**
         * Resolves the contextual playback queue for a song tapped on Home:
         * uses [sectionQueue] whenever [song] is present in it; falls back to
         * a single-track list of [song] so an unrelated section is never queued.
         */
        fun resolveContextualQueue(song: Song, sectionQueue: List<Song>): List<Song> {
            return if (sectionQueue.any { it.id == song.id }) sectionQueue else listOf(song)
        }

        /**
         * Orders playlists so user-created playlists (`!isCurated`) strictly precede
         * curated playlists (`isCurated`), preserving internal order within each group.
         */
        fun orderPlaylistsForHome(playlists: List<Playlist>): List<Playlist> =
            LibraryViewModel.prioritizeUserPlaylists(playlists)

        /**
         * Maps each canonical artist ID to the first non-null artwork URI among its songs.
         */
        fun deriveArtistArtworks(songs: List<Song>): Map<String, Uri> {
            if (songs.isEmpty()) return emptyMap()
            return buildMap {
                for (song in songs) {
                    val artwork = song.artworkUri ?: continue
                    val artistId = LocalMusicSource.canonicalArtistId(song.artist).value
                    putIfAbsent(artistId, artwork)
                }
            }
        }

        /**
         * Picks the latest available album deterministically: prefers newest release year,
         * breaking ties (or zero-year tags) by most recent song `dateAdded`.
         */
        fun selectLatestAlbum(albums: List<Album>, songs: List<Song>): Album? {
            if (albums.isEmpty()) return null
            val latestDateByAlbum = HashMap<String, Long>(albums.size)
            for (song in songs) {
                val albumId = LocalMusicSource.canonicalAlbumId(song).value
                val prev = latestDateByAlbum[albumId]
                if (prev == null || song.dateAdded > prev) {
                    latestDateByAlbum[albumId] = song.dateAdded
                }
            }
            return albums.maxWithOrNull(
                compareBy<Album> { it.year }
                    .thenBy { latestDateByAlbum[it.id.value] ?: 0L }
                    .thenByDescending { it.songCount }
            )
        }

        /**
         * Strips developer-facing wording (e.g. "A gift from the developer.") from
         * curated playlist copy without inventing promotional text.
         */
        fun sanitizePlaylistDescription(rawDescription: String?, rawSubtitle: String?): String? {
            val cleanedSentences = rawDescription
                ?.split(Regex("(?<=[.!?])\\s+"))
                ?.map { it.trim() }
                ?.filter { it.isNotBlank() && !it.contains("developer", ignoreCase = true) }
                ?.joinToString(" ")
                ?.takeIf { it.isNotBlank() }

            if (cleanedSentences != null) return cleanedSentences

            return rawSubtitle
                ?.trim()
                ?.takeIf { it.isNotBlank() && !it.contains("developer", ignoreCase = true) }
        }

        /**
         * Deterministic Featured Spotlight selection:
         * 1. Most-interacted playlist (when valid in [allPlaylists] and non-empty).
         * 2. First curated playlist from `CuratedPlaylistDataSource`.
         * 3. Latest available album.
         */
        fun selectFeaturedSpotlight(
            mostInteracted: List<InteractedPlaylist>,
            allPlaylists: List<Playlist>,
            latestAlbum: Album?,
            playlistCovers: Map<Long, List<Uri>> = emptyMap(),
            latestAlbumTrackIds: Set<String> = emptySet()
        ): FeaturedSpotlight? {
            val playlistById = allPlaylists.associateBy { it.id }

            val topInteracted = mostInteracted
                .firstNotNullOfOrNull { entry ->
                    val hydrated = playlistById[entry.playlist.id] ?: entry.playlist
                    hydrated.takeIf { it.songCount > 0 || playlistById.containsKey(it.id) }
                }
            if (topInteracted != null) {
                val collage = playlistCovers[topInteracted.id].orEmpty()
                return FeaturedSpotlight.PlaylistSpotlight(
                    playlist = topInteracted,
                    title = topInteracted.name,
                    kicker = "IN HEAVY ROTATION",
                    description = sanitizePlaylistDescription(topInteracted.description, topInteracted.subtitle),
                    artworkUri = parseUriOrNull(topInteracted.coverPath) ?: collage.firstOrNull(),
                    collageArtworks = collage,
                    trackCount = topInteracted.songCount
                )
            }

            val curated = allPlaylists.firstOrNull { it.isCurated }
            if (curated != null) {
                val collage = playlistCovers[curated.id].orEmpty()
                return FeaturedSpotlight.PlaylistSpotlight(
                    playlist = curated,
                    title = curated.name,
                    kicker = "CURATED COLLECTION",
                    description = sanitizePlaylistDescription(curated.description, curated.subtitle),
                    artworkUri = parseUriOrNull(curated.coverPath) ?: collage.firstOrNull(),
                    collageArtworks = collage,
                    trackCount = curated.songCount
                )
            }

            if (latestAlbum != null) {
                val tracksLabel = if (latestAlbum.songCount == 1) "1 track" else "${latestAlbum.songCount} tracks"
                val metaParts = buildList {
                    add(latestAlbum.artist)
                    if (latestAlbum.year > 0) add("${latestAlbum.year}")
                    add(tracksLabel)
                }
                return FeaturedSpotlight.AlbumSpotlight(
                    album = latestAlbum,
                    title = latestAlbum.title,
                    kicker = "LATEST ALBUM",
                    description = metaParts.joinToString(" • "),
                    artworkUri = latestAlbum.artworkUri,
                    trackIds = latestAlbumTrackIds
                )
            }

            return null
        }
    }
}
