package com.arclune.ui.library

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.core.util.TimeUtils
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Download
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.ArtistFollowTarget
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogEnrichmentStatus
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.CollectionLibraryRepository
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.arclune.ui.navigation.Screen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

sealed interface ArtistSectionState {
    data object Loaded : ArtistSectionState
    data object Loading : ArtistSectionState
    data object Empty : ArtistSectionState
    data object Unsupported : ArtistSectionState
    data class Failed(val message: String) : ArtistSectionState
}

sealed interface ArtistDetailContentState {
    data object Loading : ArtistDetailContentState
    data object PermissionRequired : ArtistDetailContentState
    data object Empty : ArtistDetailContentState
    data class Loaded(
        val artist: Artist,
        val artworkUri: Uri?,
        val albums: List<Album>,
        val songs: List<Song>,
        val totalDurationMs: Long,
        val tracks: List<AlbumDetailTrackEntry> = songs.map { song ->
            AlbumDetailTrackEntry(
                song = song,
                key = song.id.value,
                title = song.title,
                artist = song.artist,
                trackNumber = song.trackNumber,
                discNumber = song.discNumber,
                durationMs = song.durationMs,
                isPlayable = true,
                isPreviewOnly = song.isPreviewOnly
            )
        },
        val albumsSectionState: ArtistSectionState = if (albums.isEmpty()) ArtistSectionState.Empty else ArtistSectionState.Loaded,
        val tracksSectionState: ArtistSectionState = if (songs.isEmpty()) ArtistSectionState.Empty else ArtistSectionState.Loaded,
        val navigableAlbumIds: Set<String> = albums.mapNotNull { it.id.value.takeIf(String::isNotBlank) }.toSet(),
        val isRemoteCatalog: Boolean = false,
        val albumsHasMore: Boolean = false,
        val albumsNextCursor: CatalogCursor? = null,
        val isLoadingMoreAlbums: Boolean = false,
        val albumsLoadMoreError: String? = null,
        val tracksHasMore: Boolean = false,
        val tracksNextCursor: CatalogCursor? = null,
        val isLoadingMoreTracks: Boolean = false,
        val tracksLoadMoreError: String? = null,
        val releaseCategories: ArtistDiscographyCategories = CollectionDetailSupport.categorizeArtistReleases(albums),
        val popularTracks: List<AlbumDetailTrackEntry> = CollectionDetailSupport.rankPopularTracks(tracks),
        val bio: String? = null,
        val isVerified: Boolean = false,
        val genres: List<String> = emptyList(),
        val providerLabel: String? = null,
        val relatedArtists: List<CatalogArtist> = emptyList(),
        val isFollowed: Boolean = false,
        val isFollowUpdating: Boolean = false,
        val followError: String? = null,
        val followSupported: Boolean = false
    ) : ArtistDetailContentState
    data class Error(val message: String) : ArtistDetailContentState
}

data class ArtistDetailUiState(
    val artistId: String = "",
    val contentState: ArtistDetailContentState = ArtistDetailContentState.Loading
) {
    val artist: Artist?
        get() = (contentState as? ArtistDetailContentState.Loaded)?.artist

    val artworkUri: Uri?
        get() = (contentState as? ArtistDetailContentState.Loaded)?.artworkUri

    val albums: List<Album>
        get() = (contentState as? ArtistDetailContentState.Loaded)?.albums.orEmpty()

    val songs: List<Song>
        get() = (contentState as? ArtistDetailContentState.Loaded)?.songs.orEmpty()

    val tracks: List<AlbumDetailTrackEntry>
        get() = (contentState as? ArtistDetailContentState.Loaded)?.tracks.orEmpty()

    val totalDurationMs: Long
        get() = (contentState as? ArtistDetailContentState.Loaded)?.totalDurationMs ?: 0L

    val isLoading: Boolean
        get() = contentState is ArtistDetailContentState.Loading
}

@HiltViewModel
class ArtistDetailViewModel private constructor(
    savedStateHandle: SavedStateHandle,
    private val getSongsUseCase: GetSongsUseCase,
    val permissionManager: PermissionManager,
    private val playSongUseCase: PlaySongUseCase,
    @Dispatcher(ArcluneDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher,
    actionDependencies: CollectionDetailSongActionDependencies,
    private val catalogRepository: CatalogRepository?,
    private val collectionLibraryRepository: CollectionLibraryRepository?,
    private val resolutionCoordinator: PlaybackResolutionCoordinator?,
    private val playbackController: PlaybackController?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ViewModel(), CollectionDetailSongActionHost {

    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        getSongsUseCase: GetSongsUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher,
        actionDependencies: CollectionDetailSongActionDependencies,
        catalogRepository: CatalogRepository,
        collectionLibraryRepository: CollectionLibraryRepository,
        resolutionCoordinator: PlaybackResolutionCoordinator,
        playbackController: PlaybackController
    ) : this(
        savedStateHandle = savedStateHandle,
        getSongsUseCase = getSongsUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        defaultDispatcher = defaultDispatcher,
        actionDependencies = actionDependencies,
        catalogRepository = catalogRepository,
        collectionLibraryRepository = collectionLibraryRepository,
        resolutionCoordinator = resolutionCoordinator,
        playbackController = playbackController,
        marker = Unit
    )

    constructor(
        savedStateHandle: SavedStateHandle,
        getSongsUseCase: GetSongsUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher,
        actionDependencies: CollectionDetailSongActionDependencies,
        catalogRepository: CatalogRepository,
        collectionLibraryRepository: CollectionLibraryRepository
    ) : this(
        savedStateHandle = savedStateHandle,
        getSongsUseCase = getSongsUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        defaultDispatcher = defaultDispatcher,
        actionDependencies = actionDependencies,
        catalogRepository = catalogRepository,
        collectionLibraryRepository = collectionLibraryRepository,
        resolutionCoordinator = null,
        playbackController = null,
        marker = Unit
    )

    // Backward-compatible constructor for tests passing CatalogRepository without CollectionLibraryRepository
    constructor(
        savedStateHandle: SavedStateHandle,
        getSongsUseCase: GetSongsUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        defaultDispatcher: CoroutineDispatcher,
        actionDependencies: CollectionDetailSongActionDependencies,
        catalogRepository: CatalogRepository
    ) : this(
        savedStateHandle = savedStateHandle,
        getSongsUseCase = getSongsUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        defaultDispatcher = defaultDispatcher,
        actionDependencies = actionDependencies,
        catalogRepository = catalogRepository,
        collectionLibraryRepository = null,
        resolutionCoordinator = null,
        playbackController = null,
        marker = Unit
    )

    // Backward-compatible constructor for existing ArtistDetailScreenUiTest / integration tests
    constructor(
        savedStateHandle: SavedStateHandle,
        getSongsUseCase: GetSongsUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        defaultDispatcher: CoroutineDispatcher,
        actionDependencies: CollectionDetailSongActionDependencies
    ) : this(
        savedStateHandle = savedStateHandle,
        getSongsUseCase = getSongsUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        defaultDispatcher = defaultDispatcher,
        actionDependencies = actionDependencies,
        catalogRepository = null,
        collectionLibraryRepository = null,
        resolutionCoordinator = null,
        playbackController = null,
        marker = Unit
    )

    // Backward-compatible constructor for D1 tests
    constructor(
        savedStateHandle: SavedStateHandle,
        getSongsUseCase: GetSongsUseCase,
        permissionManager: PermissionManager,
        playSongUseCase: PlaySongUseCase,
        defaultDispatcher: CoroutineDispatcher
    ) : this(
        savedStateHandle = savedStateHandle,
        getSongsUseCase = getSongsUseCase,
        permissionManager = permissionManager,
        playSongUseCase = playSongUseCase,
        defaultDispatcher = defaultDispatcher,
        actionDependencies = CollectionDetailSongActionDependencies.Empty,
        catalogRepository = null,
        collectionLibraryRepository = null,
        resolutionCoordinator = null,
        playbackController = null,
        marker = Unit
    )

    private val songActions = CollectionDetailSongActionHandler(
        scope = viewModelScope,
        dependencies = actionDependencies,
        onAfterDelete = ::refresh
    )

    override val favoriteSongIds: StateFlow<Set<MediaId>> = songActions.favoriteSongIds
    override val playlists: StateFlow<List<Playlist>> = songActions.playlists
    override val songDownloads: StateFlow<List<Download>> = songActions.songDownloads

    private val artistId: String = CollectionDetailSupport.decodeRouteArg(
        savedStateHandle.get<String>(Screen.ArtistDetail.ARG_ARTIST_ID)
    )

    private val routeTarget: CatalogCollectionTarget = CatalogCollectionRoute.parseArtistTarget(
        rawId = artistId,
        isSupported = { providerId ->
            catalogRepository?.supportsArtistDetail(providerId)
                ?: CatalogCollectionRoute.isKnownArtistDetailSupported(providerId)
        }
    )

    private val _uiState = MutableStateFlow(
        ArtistDetailUiState(
            artistId = artistId,
            contentState = when (routeTarget) {
                is CatalogCollectionTarget.Blank -> ArtistDetailContentState.Empty
                is CatalogCollectionTarget.Invalid -> ArtistDetailContentState.Error(routeTarget.reason)
                else -> ArtistDetailContentState.Loading
            }
        )
    )
    val uiState: StateFlow<ArtistDetailUiState> = _uiState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _fallbackResolutionState = MutableStateFlow<PlaybackResolutionState>(PlaybackResolutionState.Waiting())
    val playbackResolutionState: StateFlow<PlaybackResolutionState>
        get() = resolutionCoordinator?.resolutionState ?: _fallbackResolutionState.asStateFlow()

    private var observeJob: Job? = null
    private var followObserveJob: Job? = null
    private var followToggleJob: Job? = null
    private var retryAlbumsJob: Job? = null
    private var retryTracksJob: Job? = null
    private var loadMoreAlbumsJob: Job? = null
    private var loadMoreTracksJob: Job? = null
    private var localRemoteLookupJob: Job? = null
    private var albumsGeneration: Long = 0L
    private var tracksGeneration: Long = 0L
    private var loadedAlbumKeys: Set<String> = emptySet()
    private var loadedTrackKeys: Set<String> = emptySet()
    private var catalogTracksByKey: Map<String, CatalogTrack> = emptyMap()
    private var activeRemoteArtistPair: Pair<String, String>? = null
    private var albumCollectionTypesById: Map<String, String?> = emptyMap()
    private var localAppearances: List<Album> = emptyList()
    private var consecutiveEmptyFilteredAlbumPages: Int = 0
    private var currentIsFollowed: Boolean = false
    private var activeFollowKey: String? = null

    init {
        when (routeTarget) {
            is CatalogCollectionTarget.Local,
            is CatalogCollectionTarget.RemoteArtist,
            is CatalogCollectionTarget.CanonicalArtist -> observeArtist()
            else -> Unit
        }
    }

    fun refresh() {
        when (routeTarget) {
            is CatalogCollectionTarget.Blank -> _uiState.update { it.copy(contentState = ArtistDetailContentState.Empty) }
            is CatalogCollectionTarget.Invalid -> _uiState.update { it.copy(contentState = ArtistDetailContentState.Error(routeTarget.reason)) }
            else -> {
                if (_isRefreshing.value) return
                _isRefreshing.value = true
                observeArtist()
            }
        }
    }

    fun retryAlbumsSection() {
        val (providerId, providerArtistId) = routeTarget.remoteArtistPairOrNull() ?: return
        val repo = catalogRepository ?: return
        retryAlbumsJob?.cancel()
        loadMoreAlbumsJob?.cancel()
        val generation = ++albumsGeneration
        consecutiveEmptyFilteredAlbumPages = 0
        retryAlbumsJob = viewModelScope.launch {
            _uiState.update { current ->
                val loaded = current.contentState as? ArtistDetailContentState.Loaded ?: return@update current
                current.copy(
                    contentState = loaded.copy(
                        albumsSectionState = ArtistSectionState.Loading,
                        isLoadingMoreAlbums = false,
                        albumsLoadMoreError = null
                    )
                )
            }
            try {
                when (val res = repo.getArtistAlbumsPage(providerId, providerArtistId, REMOTE_PAGE_LIMIT, null)) {
                    is CatalogResult.Success -> {
                        val page = res.data
                        val (mappedAlbums, navigableIds) = withContext(defaultDispatcher) {
                            mapRemoteArtistAlbums(page.items, repo)
                        }
                        loadedAlbumKeys = page.items.mapTo(linkedSetOf(), ::albumIdentityKey)
                        val nextSection = if (mappedAlbums.isEmpty()) ArtistSectionState.Empty else ArtistSectionState.Loaded
                        val canLoadMore = page.hasMore && page.nextCursor != null
                        _uiState.update { current ->
                            if (albumsGeneration != generation) return@update current
                            val loaded = current.contentState as? ArtistDetailContentState.Loaded ?: return@update current
                            val categories = CollectionDetailSupport.categorizeArtistReleases(
                                releases = mappedAlbums,
                                appearances = localAppearances,
                                collectionTypesById = albumCollectionTypesById
                            )
                            current.copy(
                                contentState = loaded.copy(
                                    albums = mappedAlbums,
                                    artist = loaded.artist.copy(albumCount = mappedAlbums.size),
                                    releaseCategories = categories,
                                    navigableAlbumIds = navigableIds,
                                    albumsSectionState = nextSection,
                                    albumsHasMore = canLoadMore,
                                    albumsNextCursor = if (canLoadMore) page.nextCursor else null,
                                    isLoadingMoreAlbums = false,
                                    albumsLoadMoreError = null
                                )
                            )
                        }
                    }
                    is CatalogResult.NotFound -> {
                        if (albumsGeneration != generation) return@launch
                        updateSectionState {
                            it.copy(
                                albumsSectionState = ArtistSectionState.Empty,
                                albumsHasMore = false,
                                albumsNextCursor = null,
                                isLoadingMoreAlbums = false
                            )
                        }
                    }
                    is CatalogResult.Unsupported -> {
                        if (albumsGeneration != generation) return@launch
                        updateSectionState {
                            it.copy(
                                albumsSectionState = ArtistSectionState.Unsupported,
                                albumsHasMore = false,
                                albumsNextCursor = null,
                                isLoadingMoreAlbums = false
                            )
                        }
                    }
                    is CatalogResult.Error -> {
                        if (albumsGeneration != generation) return@launch
                        updateSectionState {
                            it.copy(
                                albumsSectionState = ArtistSectionState.Failed(res.message.ifBlank { "Unable to load albums" }),
                                isLoadingMoreAlbums = false
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (albumsGeneration != generation) return@launch
                updateSectionState {
                    it.copy(
                        albumsSectionState = ArtistSectionState.Failed(e.localizedMessage ?: "Unable to load albums"),
                        isLoadingMoreAlbums = false
                    )
                }
            }
        }
    }

    fun loadMoreAlbums() {
        val (providerId, providerArtistId) = routeTarget.remoteArtistPairOrNull() ?: activeRemoteArtistPair ?: return
        val repo = catalogRepository ?: return
        val loaded = _uiState.value.contentState as? ArtistDetailContentState.Loaded ?: return
        if (!loaded.albumsHasMore || loaded.isLoadingMoreAlbums) return
        val cursor = loaded.albumsNextCursor ?: return
        val generation = albumsGeneration

        loadMoreAlbumsJob?.cancel()
        loadMoreAlbumsJob = viewModelScope.launch {
            updateSectionState { it.copy(isLoadingMoreAlbums = true, albumsLoadMoreError = null) }
            try {
                when (val res = repo.getArtistAlbumsPage(providerId, providerArtistId, REMOTE_PAGE_LIMIT, cursor)) {
                    is CatalogResult.Success -> {
                        if (albumsGeneration != generation) return@launch
                        val page = res.data
                        val newCatalogAlbums = page.items.filter { albumIdentityKey(it) !in loadedAlbumKeys }
                        val madeForwardProgress = newCatalogAlbums.isNotEmpty()
                        val stopRepeatedEmpty = (page.items.isNotEmpty() && !madeForwardProgress) ||
                            (page.items.isEmpty() && (!page.hasMore || ++consecutiveEmptyFilteredAlbumPages >= MAX_EMPTY_FILTERED_PAGES))
                        if (madeForwardProgress) {
                            consecutiveEmptyFilteredAlbumPages = 0
                            loadedAlbumKeys = loadedAlbumKeys + newCatalogAlbums.map(::albumIdentityKey)
                        }
                        val nextCursor = if (!stopRepeatedEmpty && page.hasMore && page.nextCursor != null) {
                            page.nextCursor
                        } else {
                            null
                        }
                        val nextHasMore = nextCursor != null
                        val (mappedNewAlbums, newNavigableIds) = withContext(defaultDispatcher) {
                            mapRemoteArtistAlbums(newCatalogAlbums, repo, startIndex = loaded.albums.size)
                        }
                        _uiState.update { current ->
                            if (albumsGeneration != generation) return@update current
                            val curLoaded = current.contentState as? ArtistDetailContentState.Loaded ?: return@update current
                            val existingIds = curLoaded.albums.mapTo(HashSet()) { it.id.value }
                            val mergedAlbums = CollectionDetailSupport.sortArtistAlbums(
                                curLoaded.albums + mappedNewAlbums.filter { it.id.value !in existingIds }
                            )
                            val mergedNavigable = curLoaded.navigableAlbumIds + newNavigableIds
                            val nextSection = if (mergedAlbums.isEmpty()) ArtistSectionState.Empty else ArtistSectionState.Loaded
                            val mergedCategories = CollectionDetailSupport.categorizeArtistReleases(
                                releases = mergedAlbums,
                                appearances = localAppearances,
                                collectionTypesById = albumCollectionTypesById
                            )
                            current.copy(
                                contentState = curLoaded.copy(
                                    albums = mergedAlbums,
                                    artist = curLoaded.artist.copy(albumCount = mergedAlbums.size),
                                    releaseCategories = mergedCategories,
                                    navigableAlbumIds = mergedNavigable,
                                    albumsSectionState = nextSection,
                                    albumsHasMore = nextHasMore,
                                    albumsNextCursor = nextCursor,
                                    isLoadingMoreAlbums = false,
                                    albumsLoadMoreError = null
                                )
                            )
                        }
                    }
                    is CatalogResult.NotFound -> updateSectionState {
                        it.copy(albumsHasMore = false, albumsNextCursor = null, isLoadingMoreAlbums = false)
                    }
                    is CatalogResult.Unsupported -> updateSectionState {
                        it.copy(albumsHasMore = false, albumsNextCursor = null, isLoadingMoreAlbums = false)
                    }
                    is CatalogResult.Error -> updateSectionState {
                        it.copy(
                            isLoadingMoreAlbums = false,
                            albumsLoadMoreError = res.message.ifBlank { "Unable to load more albums" }
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateSectionState {
                    it.copy(
                        isLoadingMoreAlbums = false,
                        albumsLoadMoreError = e.localizedMessage ?: "Unable to load more albums"
                    )
                }
            }
        }
    }

    fun retryTracksSection() {
        val (providerId, providerArtistId) = routeTarget.remoteArtistPairOrNull() ?: return
        val repo = catalogRepository ?: return
        retryTracksJob?.cancel()
        loadMoreTracksJob?.cancel()
        val generation = ++tracksGeneration
        retryTracksJob = viewModelScope.launch {
            _uiState.update { current ->
                val loaded = current.contentState as? ArtistDetailContentState.Loaded ?: return@update current
                current.copy(
                    contentState = loaded.copy(
                        tracksSectionState = ArtistSectionState.Loading,
                        isLoadingMoreTracks = false,
                        tracksLoadMoreError = null
                    )
                )
            }
            try {
                when (val res = repo.getArtistTracksPage(providerId, providerArtistId, REMOTE_TRACK_LIMIT, null)) {
                    is CatalogResult.Success -> {
                        val page = res.data
                        val mappedTracks = withContext(defaultDispatcher) {
                            page.items.mapIndexed { index, track ->
                                CollectionDetailSupport.toDetailTrackEntry(track, index, providerId)
                            }
                        }
                        catalogTracksByKey = mappedTracks.indices.associate { idx -> mappedTracks[idx].key to page.items[idx] }
                        loadedTrackKeys = page.items.mapTo(linkedSetOf(), ::trackIdentityKey)
                        val playableSongs = mappedTracks.mapNotNull { it.song }
                        val durationMs = TimeUtils.sumKnownDurationsMs(mappedTracks.map { it.durationMs })
                        val nextSection = if (mappedTracks.isEmpty()) ArtistSectionState.Empty else ArtistSectionState.Loaded
                        val canLoadMore = page.hasMore && page.nextCursor != null
                        _uiState.update { current ->
                            if (tracksGeneration != generation) return@update current
                            val loaded = current.contentState as? ArtistDetailContentState.Loaded ?: return@update current
                            current.copy(
                                contentState = loaded.copy(
                                    songs = playableSongs,
                                    tracks = mappedTracks,
                                    popularTracks = CollectionDetailSupport.rankPopularTracks(mappedTracks, catalogTracksByKey),
                                    artist = loaded.artist.copy(songCount = mappedTracks.size),
                                    totalDurationMs = durationMs,
                                    tracksSectionState = nextSection,
                                    tracksHasMore = canLoadMore,
                                    tracksNextCursor = if (canLoadMore) page.nextCursor else null,
                                    isLoadingMoreTracks = false,
                                    tracksLoadMoreError = null
                                )
                            )
                        }
                    }
                    is CatalogResult.NotFound -> {
                        if (tracksGeneration != generation) return@launch
                        updateSectionState {
                            it.copy(
                                tracksSectionState = ArtistSectionState.Empty,
                                tracksHasMore = false,
                                tracksNextCursor = null,
                                isLoadingMoreTracks = false
                            )
                        }
                    }
                    is CatalogResult.Unsupported -> {
                        if (tracksGeneration != generation) return@launch
                        updateSectionState {
                            it.copy(
                                tracksSectionState = ArtistSectionState.Unsupported,
                                tracksHasMore = false,
                                tracksNextCursor = null,
                                isLoadingMoreTracks = false
                            )
                        }
                    }
                    is CatalogResult.Error -> {
                        if (tracksGeneration != generation) return@launch
                        updateSectionState {
                            it.copy(
                                tracksSectionState = ArtistSectionState.Failed(res.message.ifBlank { "Unable to load tracks" }),
                                isLoadingMoreTracks = false
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (tracksGeneration != generation) return@launch
                updateSectionState {
                    it.copy(
                        tracksSectionState = ArtistSectionState.Failed(e.localizedMessage ?: "Unable to load tracks"),
                        isLoadingMoreTracks = false
                    )
                }
            }
        }
    }

    fun loadMoreTracks() {
        val (providerId, providerArtistId) = routeTarget.remoteArtistPairOrNull() ?: activeRemoteArtistPair ?: return
        val repo = catalogRepository ?: return
        val loaded = _uiState.value.contentState as? ArtistDetailContentState.Loaded ?: return
        if (!loaded.tracksHasMore || loaded.isLoadingMoreTracks) return
        val cursor = loaded.tracksNextCursor ?: return
        val generation = tracksGeneration

        loadMoreTracksJob?.cancel()
        loadMoreTracksJob = viewModelScope.launch {
            updateSectionState { it.copy(isLoadingMoreTracks = true, tracksLoadMoreError = null) }
            try {
                when (val res = repo.getArtistTracksPage(providerId, providerArtistId, REMOTE_TRACK_LIMIT, cursor)) {
                    is CatalogResult.Success -> {
                        if (tracksGeneration != generation) return@launch
                        val page = res.data
                        val newCatalogTracks = page.items.filter { trackIdentityKey(it) !in loadedTrackKeys }
                        val madeForwardProgress = newCatalogTracks.isNotEmpty()
                        val nextCursor = if (madeForwardProgress && page.hasMore && page.nextCursor != null) {
                            page.nextCursor
                        } else {
                            null
                        }
                        if (madeForwardProgress) {
                            loadedTrackKeys = loadedTrackKeys + newCatalogTracks.map(::trackIdentityKey)
                        }
                        _uiState.update { current ->
                            if (tracksGeneration != generation) return@update current
                            val curLoaded = current.contentState as? ArtistDetailContentState.Loaded ?: return@update current
                            val baseIndex = curLoaded.tracks.size
                            val mappedNew = newCatalogTracks.mapIndexed { offsetIdx, track ->
                                CollectionDetailSupport.toDetailTrackEntry(track, baseIndex + offsetIdx, providerId)
                            }
                            catalogTracksByKey = catalogTracksByKey + mappedNew.indices.associate { idx ->
                                mappedNew[idx].key to newCatalogTracks[idx]
                            }
                            val existingKeys = curLoaded.tracks.mapTo(HashSet()) { it.key }
                            val mergedTracks = curLoaded.tracks + mappedNew.filter { it.key !in existingKeys }
                            val mergedSongs = mergedTracks.mapNotNull { it.song }
                            val totalDurationMs = TimeUtils.sumKnownDurationsMs(mergedTracks.map { it.durationMs })
                            val nextSection = if (mergedTracks.isEmpty()) ArtistSectionState.Empty else ArtistSectionState.Loaded
                            current.copy(
                                contentState = curLoaded.copy(
                                    songs = mergedSongs,
                                    tracks = mergedTracks,
                                    popularTracks = CollectionDetailSupport.rankPopularTracks(mergedTracks, catalogTracksByKey),
                                    artist = curLoaded.artist.copy(songCount = mergedTracks.size),
                                    totalDurationMs = totalDurationMs,
                                    tracksSectionState = nextSection,
                                    tracksHasMore = nextCursor != null,
                                    tracksNextCursor = nextCursor,
                                    isLoadingMoreTracks = false,
                                    tracksLoadMoreError = null
                                )
                            )
                        }
                    }
                    is CatalogResult.NotFound -> updateSectionState {
                        it.copy(tracksHasMore = false, tracksNextCursor = null, isLoadingMoreTracks = false)
                    }
                    is CatalogResult.Unsupported -> updateSectionState {
                        it.copy(tracksHasMore = false, tracksNextCursor = null, isLoadingMoreTracks = false)
                    }
                    is CatalogResult.Error -> updateSectionState {
                        it.copy(
                            isLoadingMoreTracks = false,
                            tracksLoadMoreError = res.message.ifBlank { "Unable to load more tracks" }
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateSectionState {
                    it.copy(
                        isLoadingMoreTracks = false,
                        tracksLoadMoreError = e.localizedMessage ?: "Unable to load more tracks"
                    )
                }
            }
        }
    }

    private fun updateSectionState(transform: (ArtistDetailContentState.Loaded) -> ArtistDetailContentState.Loaded) {
        _uiState.update { current ->
            val loaded = current.contentState as? ArtistDetailContentState.Loaded ?: return@update current
            current.copy(contentState = transform(loaded))
        }
    }

    private fun observeArtist() {
        observeJob?.cancel()
        retryAlbumsJob?.cancel()
        retryTracksJob?.cancel()
        loadMoreAlbumsJob?.cancel()
        loadMoreTracksJob?.cancel()
        localRemoteLookupJob?.cancel()
        val refreshGen = ++albumsGeneration
        tracksGeneration++
        observeJob = viewModelScope.launch {
            try {
                if (_uiState.value.contentState !is ArtistDetailContentState.Loaded) {
                    _uiState.update { it.copy(contentState = ArtistDetailContentState.Loading) }
                }
            when (val target = routeTarget) {
                is CatalogCollectionTarget.RemoteArtist -> loadRemoteArtist(target.providerId, target.providerArtistId)
                is CatalogCollectionTarget.Local -> observeLocalArtist(target.localId)
                is CatalogCollectionTarget.CanonicalArtist -> {
                    val pid = target.providerId
                    val paid = target.providerArtistId
                    if (!pid.isNullOrBlank() && !paid.isNullOrBlank() && catalogRepository != null) {
                        loadRemoteArtist(pid, paid, fallbackLocalId = target.localId)
                    } else if (!target.localId.isNullOrBlank()) {
                        observeLocalArtist(target.localId)
                    } else {
                        _uiState.update { it.copy(contentState = ArtistDetailContentState.Error("Unresolvable canonical artist")) }
                    }
                }
                is CatalogCollectionTarget.Blank -> _uiState.update { it.copy(contentState = ArtistDetailContentState.Empty) }
                is CatalogCollectionTarget.Invalid -> _uiState.update { it.copy(contentState = ArtistDetailContentState.Error(target.reason)) }
                is CatalogCollectionTarget.RemoteAlbum,
                is CatalogCollectionTarget.CanonicalAlbum -> _uiState.update {
                    it.copy(contentState = ArtistDetailContentState.Error("Invalid artist route target"))
                }
            }
            } finally {
                _isRefreshing.value = false
            }
        }
    }

    private suspend fun loadRemoteArtist(
        providerId: String,
        providerArtistId: String,
        fallbackLocalId: String? = null
    ) {
        val repo = catalogRepository
        if (repo == null) {
            if (!fallbackLocalId.isNullOrBlank()) {
                observeLocalArtist(fallbackLocalId)
                return
            }
            _uiState.update { it.copy(contentState = ArtistDetailContentState.Error("Catalogue service unavailable")) }
            return
        }
        try {
            if (repo.supportsProgressiveArtistLoading) {
                when (val coreRes = repo.getArtistCore(providerId, providerArtistId)) {
                    is CatalogResult.Success -> {
                        val coreArtist = coreRes.data
                        val canonicalPid = ProviderFormatter.canonicalProviderId(coreArtist.providerId)
                        val needsAlbums = coreArtist.albums.isEmpty() &&
                            canonicalPid != "itunes" &&
                            repo.supportsArtistAlbums(canonicalPid)
                        val needsTracks = coreArtist.topTracks.isEmpty() &&
                            repo.supportsArtistTracks(canonicalPid)
                        val initialResolution = CatalogArtistResolution(
                            artist = coreArtist,
                            albumsStatus = when {
                                coreArtist.albums.isNotEmpty() -> CatalogEnrichmentStatus.Loaded(isEmpty = false)
                                canonicalPid == "itunes" -> CatalogEnrichmentStatus.Loaded(isEmpty = true)
                                needsAlbums -> CatalogEnrichmentStatus.Loaded(isEmpty = true)
                                else -> CatalogEnrichmentStatus.Unsupported
                            },
                            tracksStatus = when {
                                coreArtist.topTracks.isNotEmpty() -> CatalogEnrichmentStatus.Loaded(isEmpty = false)
                                needsTracks -> CatalogEnrichmentStatus.Loaded(isEmpty = true)
                                else -> CatalogEnrichmentStatus.Unsupported
                            },
                            albumsPage = if (coreArtist.albums.isNotEmpty()) {
                                val nextCursor = if (canonicalPid == "itunes" && coreArtist.albums.size >= 50) {
                                    CatalogCursor.Offset(coreArtist.albums.size)
                                } else {
                                    null
                                }
                                CatalogPage(coreArtist.albums, nextCursor = nextCursor, hasMore = nextCursor != null)
                            } else null,
                            tracksPage = if (coreArtist.topTracks.isNotEmpty()) {
                                CatalogPage(coreArtist.topTracks, nextCursor = null, hasMore = false)
                            } else null
                        )
                        val loadedState = withContext(defaultDispatcher) {
                            mapRemoteArtistToLoadedState(initialResolution, repo).copy(
                                albumsSectionState = if (needsAlbums) ArtistSectionState.Loading else if (coreArtist.albums.isNotEmpty()) ArtistSectionState.Loaded else if (canonicalPid == "itunes") ArtistSectionState.Empty else ArtistSectionState.Unsupported,
                                tracksSectionState = if (needsTracks) ArtistSectionState.Loading else if (coreArtist.topTracks.isNotEmpty()) ArtistSectionState.Loaded else ArtistSectionState.Unsupported
                            )
                        }
                        _uiState.update { it.copy(contentState = loadedState) }
                        ensureFollowObservation(loadedState)
                        if (needsAlbums) retryAlbumsSection()
                        if (needsTracks) retryTracksSection()
                        return
                    }
                    is CatalogResult.NotFound -> {
                        if (!fallbackLocalId.isNullOrBlank()) observeLocalArtist(fallbackLocalId)
                        else _uiState.update { it.copy(contentState = ArtistDetailContentState.Empty) }
                        return
                    }
                    is CatalogResult.Unsupported -> {
                        if (!fallbackLocalId.isNullOrBlank()) observeLocalArtist(fallbackLocalId)
                        else _uiState.update {
                            it.copy(
                                contentState = ArtistDetailContentState.Error(
                                    "Artist details are not available for this catalog entry"
                                )
                            )
                        }
                        return
                    }
                    is CatalogResult.Error -> {
                        if (!fallbackLocalId.isNullOrBlank()) {
                            observeLocalArtist(fallbackLocalId)
                        } else {
                            _uiState.update { current ->
                                if (current.contentState is ArtistDetailContentState.Loaded) current
                                else current.copy(contentState = ArtistDetailContentState.Error(coreRes.message))
                            }
                        }
                        return
                    }
                }
            }

            when (val result = repo.getArtist(providerId, providerArtistId)) {
                is CatalogResult.Success -> {
                    val loadedState = withContext(defaultDispatcher) {
                        mapRemoteArtistToLoadedState(result.data, repo)
                    }
                    _uiState.update { it.copy(contentState = loadedState) }
                    ensureFollowObservation(loadedState)
                }
                is CatalogResult.NotFound -> {
                    if (!fallbackLocalId.isNullOrBlank()) {
                        observeLocalArtist(fallbackLocalId)
                    } else {
                        _uiState.update { it.copy(contentState = ArtistDetailContentState.Empty) }
                    }
                }
                is CatalogResult.Unsupported -> {
                    if (!fallbackLocalId.isNullOrBlank()) {
                        observeLocalArtist(fallbackLocalId)
                    } else {
                        _uiState.update {
                            it.copy(
                                contentState = ArtistDetailContentState.Error(
                                    "Artist details are not available for this catalog entry"
                                )
                            )
                        }
                    }
                }
                is CatalogResult.Error -> {
                    if (!fallbackLocalId.isNullOrBlank()) {
                        observeLocalArtist(fallbackLocalId)
                    } else {
                        _uiState.update { current ->
                            if (current.contentState is ArtistDetailContentState.Loaded) {
                                current
                            } else {
                                current.copy(
                                    contentState = ArtistDetailContentState.Error(
                                        result.message.ifBlank { "Unable to load artist" }
                                    )
                                )
                            }
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!fallbackLocalId.isNullOrBlank()) {
                observeLocalArtist(fallbackLocalId)
            } else {
                _uiState.update { current ->
                    if (current.contentState is ArtistDetailContentState.Loaded) {
                        current
                    } else {
                        current.copy(
                            contentState = ArtistDetailContentState.Error(
                                e.localizedMessage ?: "Unable to load artist"
                            )
                        )
                    }
                }
            }
        }
    }

    private fun mapRemoteArtistToLoadedState(
        resolution: CatalogArtistResolution,
        repo: CatalogRepository
    ): ArtistDetailContentState.Loaded {
        val remoteArtist: CatalogArtist = resolution.artist
        loadedAlbumKeys = remoteArtist.albums.mapTo(linkedSetOf(), ::albumIdentityKey)
        loadedTrackKeys = remoteArtist.topTracks.mapTo(linkedSetOf(), ::trackIdentityKey)
        consecutiveEmptyFilteredAlbumPages = 0
        val (mappedAlbums, navigableAlbumIds) = mapRemoteArtistAlbums(remoteArtist.albums, repo)
        val mappedTracks = remoteArtist.topTracks.mapIndexed { index, track ->
            CollectionDetailSupport.toDetailTrackEntry(track, index, remoteArtist.providerId)
        }
        catalogTracksByKey = mappedTracks.indices.associate { idx -> mappedTracks[idx].key to remoteArtist.topTracks[idx] }
        val playableSongs = mappedTracks.mapNotNull { it.song }

        val albumsSectionState = when (val status = resolution.albumsStatus) {
            is CatalogEnrichmentStatus.Loaded -> if (mappedAlbums.isEmpty() && status.isEmpty) ArtistSectionState.Empty else ArtistSectionState.Loaded
            is CatalogEnrichmentStatus.Unsupported -> ArtistSectionState.Unsupported
            is CatalogEnrichmentStatus.Failed -> ArtistSectionState.Failed(status.failure.message.ifBlank { "Unable to load albums" })
        }
        val tracksSectionState = when (val status = resolution.tracksStatus) {
            is CatalogEnrichmentStatus.Loaded -> if (mappedTracks.isEmpty() && status.isEmpty) ArtistSectionState.Empty else ArtistSectionState.Loaded
            is CatalogEnrichmentStatus.Unsupported -> ArtistSectionState.Unsupported
            is CatalogEnrichmentStatus.Failed -> ArtistSectionState.Failed(status.failure.message.ifBlank { "Unable to load tracks" })
        }

        val heroArtwork = CollectionDetailSupport.parseUriOrNull(remoteArtist.artworkUrl)
            ?: mappedAlbums.firstNotNullOfOrNull { it.artworkUri }
            ?: playableSongs.firstNotNullOfOrNull { it.artworkUri }

        val domainArtist = Artist(
            id = MediaId(artistId),
            name = remoteArtist.name,
            songCount = mappedTracks.size,
            albumCount = mappedAlbums.size
        )

        val albumsPage = resolution.albumsPage
        val tracksPage = resolution.tracksPage
        val albumsHasMore = albumsSectionState == ArtistSectionState.Loaded &&
            albumsPage?.hasMore == true &&
            albumsPage.nextCursor != null
        val tracksHasMore = tracksSectionState == ArtistSectionState.Loaded &&
            tracksPage?.hasMore == true &&
            tracksPage.nextCursor != null

        val releaseCategories = CollectionDetailSupport.categorizeArtistReleases(
            releases = mappedAlbums,
            appearances = emptyList(),
            collectionTypesById = albumCollectionTypesById
        )
        val mergedGenres = (remoteArtist.genres + remoteArtist.albums.flatMap { it.genres } + remoteArtist.topTracks.flatMap { it.genres })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

        return ArtistDetailContentState.Loaded(
            artist = domainArtist,
            artworkUri = heroArtwork,
            albums = mappedAlbums,
            songs = playableSongs,
            totalDurationMs = TimeUtils.sumKnownDurationsMs(mappedTracks.map { it.durationMs }),
            tracks = mappedTracks,
            albumsSectionState = albumsSectionState,
            tracksSectionState = tracksSectionState,
            navigableAlbumIds = navigableAlbumIds,
            isRemoteCatalog = true,
            albumsHasMore = albumsHasMore,
            albumsNextCursor = if (albumsHasMore) albumsPage?.nextCursor else null,
            tracksHasMore = tracksHasMore,
            tracksNextCursor = if (tracksHasMore) tracksPage?.nextCursor else null,
            releaseCategories = releaseCategories,
            popularTracks = CollectionDetailSupport.rankPopularTracks(mappedTracks, catalogTracksByKey),
            bio = remoteArtist.bio?.trim()?.takeIf { it.isNotBlank() },
            isVerified = remoteArtist.isVerified,
            genres = mergedGenres,
            providerLabel = ProviderFormatter.format(remoteArtist.providerId),
            relatedArtists = emptyList(),
            isFollowed = currentIsFollowed,
            followSupported = collectionLibraryRepository != null
        )
    }

    private fun mapRemoteArtistAlbums(
        catalogAlbums: List<CatalogAlbum>,
        repo: CatalogRepository,
        startIndex: Int = 0
    ): Pair<List<Album>, Set<String>> {
        val navigableIds = linkedSetOf<String>()
        val typeMap = linkedMapOf<String, String?>()
        val mapped = catalogAlbums.mapIndexed { index, ca ->
            val routeId = CatalogCollectionRoute.albumRouteIdOrNull(ca, repo::supportsAlbumDetail)
            if (routeId != null) {
                navigableIds.add(routeId)
            }
            val resolvedId = routeId ?: "unnavigable:${ca.providerId}:${ca.providerAlbumId}:${startIndex + index}"
            typeMap[resolvedId] = ca.collectionType
            Album(
                id = MediaId(resolvedId),
                title = ca.title,
                artist = ca.artist,
                songCount = ca.trackCount.takeIf { it > 0 } ?: ca.tracks.size,
                artworkUri = CollectionDetailSupport.parseUriOrNull(ca.artworkUrl),
                year = ca.year
            )
        }
        albumCollectionTypesById = albumCollectionTypesById + typeMap
        return CollectionDetailSupport.sortArtistAlbums(mapped) to navigableIds
    }

    private fun albumIdentityKey(album: CatalogAlbum): String =
        "${ProviderFormatter.canonicalProviderId(album.providerId)}:${album.providerAlbumId}"

    private fun trackIdentityKey(track: CatalogTrack): String =
        "${ProviderFormatter.canonicalProviderId(track.providerId)}:${track.providerTrackId}"

    private suspend fun observeLocalArtist(localArtistId: String) {
        try {
            getSongsUseCase().collect { songs ->
                val snapshot = withContext(defaultDispatcher) {
                    CollectionDetailSupport.deriveArtistDetailSnapshot(songs, localArtistId)
                }
                val nextState = when {
                    snapshot != null -> {
                        localAppearances = snapshot.appearances
                        val categories = CollectionDetailSupport.categorizeArtistReleases(
                            releases = snapshot.albums,
                            appearances = snapshot.appearances
                        )
                        ArtistDetailContentState.Loaded(
                            artist = snapshot.artist,
                            artworkUri = snapshot.artworkUri,
                            albums = snapshot.albums,
                            songs = snapshot.songs,
                            totalDurationMs = snapshot.totalDurationMs,
                            releaseCategories = categories,
                            popularTracks = CollectionDetailSupport.rankPopularTracks(
                                snapshot.songs.map { song ->
                                    AlbumDetailTrackEntry(
                                        song = song,
                                        key = song.id.value,
                                        title = song.title,
                                        artist = song.artist,
                                        trackNumber = song.trackNumber,
                                        discNumber = song.discNumber,
                                        durationMs = song.durationMs,
                                        isPlayable = true,
                                        isPreviewOnly = song.isPreviewOnly
                                    )
                                }
                            ),
                            genres = snapshot.genres,
                            providerLabel = "On This Device",
                            isFollowed = currentIsFollowed,
                            followSupported = collectionLibraryRepository != null
                        )
                    }
                    !permissionManager.hasAudioPermission() -> ArtistDetailContentState.PermissionRequired
                    else -> ArtistDetailContentState.Empty
                }
                _uiState.update { it.copy(contentState = nextState) }
                _isRefreshing.value = false
                if (nextState is ArtistDetailContentState.Loaded) {
                    ensureFollowObservation(nextState)
                    scheduleRemoteArtistEnrichment(nextState)
                }
            }
        } catch (e: SecurityException) {
            _isRefreshing.value = false
            _uiState.update { it.copy(contentState = ArtistDetailContentState.PermissionRequired) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _isRefreshing.value = false
            _uiState.update { current ->
                if (current.contentState is ArtistDetailContentState.Loaded) {
                    current
                } else {
                    current.copy(
                        contentState = ArtistDetailContentState.Error(
                            com.arclune.ui.components.UserFriendlyErrorFormatter.format(
                                e,
                                "Unable to load artist"
                            )
                        )
                    )
                }
            }
        }
    }

    fun toggleFollowArtist() {
        val repo = collectionLibraryRepository ?: return
        val loaded = _uiState.value.contentState as? ArtistDetailContentState.Loaded ?: return
        if (loaded.isFollowUpdating) return
        val target = buildFollowTarget(loaded)
        followToggleJob?.cancel()
        followToggleJob = viewModelScope.launch {
            updateSectionState { it.copy(isFollowUpdating = true, followError = null) }
            try {
                val persistedState = repo.toggleFollowArtist(target)
                currentIsFollowed = persistedState
                updateSectionState {
                    it.copy(
                        isFollowed = persistedState,
                        isFollowUpdating = false,
                        followError = null
                    )
                }
                if (persistedState) {
                    com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                        message = "Artist added to Bookmarks",
                        actionLabel = "View",
                        destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                    )
                } else {
                    com.arclune.ui.components.ArcluneFeedbackHub.info("Artist removed from Bookmarks")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateSectionState {
                    it.copy(
                        isFollowUpdating = false,
                        followError = e.localizedMessage ?: "Unable to update follow status"
                    )
                }
            }
        }
    }

    private fun ensureFollowObservation(loaded: ArtistDetailContentState.Loaded) {
        val repo = collectionLibraryRepository ?: return
        val target = buildFollowTarget(loaded)
        if (activeFollowKey == target.stableKey && followObserveJob?.isActive == true) return
        activeFollowKey = target.stableKey
        followObserveJob?.cancel()
        followObserveJob = viewModelScope.launch {
            repo.observeIsArtistFollowed(target).collect { followed ->
                currentIsFollowed = followed
                updateSectionState { it.copy(isFollowed = followed) }
            }
        }
    }

    private fun buildFollowTarget(loaded: ArtistDetailContentState.Loaded): ArtistFollowTarget {
        val remotePair = routeTarget.remoteArtistPairOrNull()
        val canonTarget = routeTarget as? CatalogCollectionTarget.CanonicalArtist
        val localId = (routeTarget as? CatalogCollectionTarget.Local)?.localId
            ?: canonTarget?.localId
        return ArtistFollowTarget(
            canonicalArtistId = canonTarget?.canonicalId?.value,
            localArtistId = localId,
            providerId = remotePair?.first,
            providerArtistId = remotePair?.second,
            routeToken = artistId.ifBlank { loaded.artist.id.value },
            name = loaded.artist.name,
            artworkUrl = loaded.artworkUri?.toString()
        )
    }

    private fun scheduleRemoteArtistEnrichment(localLoaded: ArtistDetailContentState.Loaded) {
        val repo = catalogRepository ?: return
        if (localLoaded.isRemoteCatalog || routeTarget !is CatalogCollectionTarget.Local) return
        val localName = localLoaded.artist.name.trim()
        if (localName.isBlank() || localName.equals("Unknown Artist", ignoreCase = true)) return

        localRemoteLookupJob?.cancel()
        localRemoteLookupJob = viewModelScope.launch {
            try {
                val searchBatch = repo.searchArtists(localName, limitPerProvider = 10)
                if (searchBatch.items.isEmpty()) return@launch
                val normLocalName = SearchQueryNormalizer.normalizeString(localName)
                val matchingArtists = searchBatch.items.filter { candidate ->
                    val candNorm = SearchQueryNormalizer.normalizeString(candidate.name)
                    candNorm == normLocalName ||
                        (candNorm.isNotBlank() && (candNorm.contains(normLocalName) || normLocalName.contains(candNorm)))
                }
                val matchedArtist = matchingArtists
                    .sortedWith(
                        compareBy<CatalogArtist> {
                            if (SearchQueryNormalizer.normalizeString(it.name) == normLocalName) 0 else 1
                        }.thenBy {
                            if (ProviderFormatter.canonicalProviderId(it.providerId) == "itunes") 1 else 0
                        }
                    )
                    .firstOrNull() ?: return@launch

                val artistRes = repo.getArtist(matchedArtist.providerId, matchedArtist.providerArtistId)
                if (artistRes !is CatalogResult.Success) return@launch

                activeRemoteArtistPair = matchedArtist.providerId to matchedArtist.providerArtistId
                val remoteLoaded = withContext(defaultDispatcher) {
                    mapRemoteArtistToLoadedState(artistRes.data, repo)
                }
                // Preserve local-only tracks that are not present in remote topTracks
                val remoteTitleKeys = remoteLoaded.tracks.mapTo(mutableSetOf()) {
                    SearchQueryNormalizer.normalizeString(it.title)
                }
                val extraLocalEntries = localLoaded.tracks.filter { entry ->
                    SearchQueryNormalizer.normalizeString(entry.title) !in remoteTitleKeys
                }
                val extraLocalSongs = extraLocalEntries.mapNotNull { it.song }
                val mergedTracks = remoteLoaded.tracks + extraLocalEntries
                val mergedSongs = remoteLoaded.songs + extraLocalSongs
                val mergedCategories = CollectionDetailSupport.categorizeArtistReleases(
                    releases = remoteLoaded.albums,
                    appearances = localAppearances,
                    collectionTypesById = albumCollectionTypesById
                )
                val mergedState = remoteLoaded.copy(
                    tracks = mergedTracks,
                    songs = mergedSongs,
                    releaseCategories = mergedCategories
                )
                _uiState.update { it.copy(contentState = mergedState) }
                ensureFollowObservation(mergedState)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep local snapshot gracefully when offline
            }
        }
    }

    override fun playSong(song: Song) {
        val matchingTrack = catalogTracksByKey.values.firstOrNull { ct ->
            ct.providerTrackId == song.providerTrackId && ct.providerId == song.providerId
        }
        val context = com.arclune.domain.model.PlaybackContext.artist(
            artistId = artistId.ifBlank { _uiState.value.artist?.id?.value },
            title = _uiState.value.artist?.name
        )
        CollectionDetailSupport.launchCollectionSongPlay(
            scope = viewModelScope,
            playSongUseCase = playSongUseCase,
            song = song,
            collectionSongs = _uiState.value.songs,
            resolutionCoordinator = resolutionCoordinator,
            explicitIdentity = matchingTrack?.toRecordingIdentity(),
            context = context
        )
    }

    fun playAll() {
        val context = com.arclune.domain.model.PlaybackContext.artist(
            artistId = artistId.ifBlank { _uiState.value.artist?.id?.value },
            title = _uiState.value.artist?.name
        )
        CollectionDetailSupport.launchCollectionPlayAll(
            scope = viewModelScope,
            playSongUseCase = playSongUseCase,
            collectionSongs = _uiState.value.songs,
            resolutionCoordinator = resolutionCoordinator,
            catalogTracks = catalogTracksByKey,
            context = context
        )
    }

    fun shuffleAll() {
        val context = com.arclune.domain.model.PlaybackContext.artist(
            artistId = artistId.ifBlank { _uiState.value.artist?.id?.value },
            title = _uiState.value.artist?.name
        )
        CollectionDetailSupport.launchCollectionShuffle(
            scope = viewModelScope,
            playSongUseCase = playSongUseCase,
            collectionSongs = _uiState.value.songs,
            resolutionCoordinator = resolutionCoordinator,
            catalogTracks = catalogTracksByKey,
            context = context
        )
    }

    fun playResolvedFullSong() {
        val controller = playbackController
        val coordinator = resolutionCoordinator
        if (controller != null && coordinator != null) {
            coordinator.playResolved(controller, viewModelScope, _uiState.value.songs)
        } else {
            val found = playbackResolutionState.value as? PlaybackResolutionState.FullVersionFound ?: return
            viewModelScope.launch { playSongUseCase(found.resolvedSong, _uiState.value.songs) }
        }
    }

    fun retryFullSongResolution() {
        resolutionCoordinator?.retry(viewModelScope, playbackController)
    }

    fun dismissResolutionBanner() {
        resolutionCoordinator?.dismiss()
    }

    override fun observeIsFavorite(songId: MediaId): Flow<Boolean> =
        songActions.observeIsFavorite(songId)

    override fun downloadMenuState(song: Song): SongDownloadMenuState =
        songActions.downloadMenuState(song)

    override fun toggleFavorite(songId: MediaId) =
        songActions.toggleFavorite(songId)

    override fun toggleFavorite(song: Song) =
        songActions.toggleFavorite(song)

    override fun addSongToPlaylist(playlistId: Long, songId: MediaId) =
        songActions.addSongToPlaylist(playlistId, songId)

    override fun addSongToPlaylist(playlistId: Long, song: Song) =
        songActions.addSongToPlaylist(playlistId, song)

    override fun createPlaylistAndAddSong(name: String, songId: MediaId) =
        songActions.createPlaylistAndAddSong(name, songId)

    override fun createPlaylistAndAddSong(name: String, song: Song) =
        songActions.createPlaylistAndAddSong(name, song)

    override fun downloadSong(song: Song) =
        songActions.downloadSong(song)

    override fun deleteLocalSong(song: Song) =
        songActions.deleteLocalSong(song)

    private companion object {
        const val REMOTE_PAGE_LIMIT = 20
        const val REMOTE_TRACK_LIMIT = 30
        const val MAX_EMPTY_FILTERED_PAGES = 3
    }
}
