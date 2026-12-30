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
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.model.Album
import com.arclune.domain.model.Download
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.catalog.canonical.CatalogCanonicalFactory
import com.arclune.domain.catalog.canonical.ReleaseType
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.repository.AlbumSaveTarget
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

data class AlbumDetailTrackEntry(
    val song: Song? = null,
    val catalogTrack: CatalogTrack? = null,
    val key: String,
    val title: String,
    val artist: String,
    val trackNumber: Int,
    val discNumber: Int,
    val durationMs: Long,
    val isPlayable: Boolean,
    val isPreviewOnly: Boolean = false,
    val availabilityLabel: String? = null
)

sealed interface AlbumDetailContentState {
    data object Loading : AlbumDetailContentState
    data object PermissionRequired : AlbumDetailContentState
    data object Empty : AlbumDetailContentState
    data class Loaded(
        val album: Album,
        val songs: List<Song>,
        val totalDurationMs: Long,
        val artistId: String?,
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
        val reportedTrackCount: Int = album.songCount.coerceAtLeast(tracks.size),
        val isRemoteCatalog: Boolean = false,
        val incompleteTracklistNote: String? = null,
        val providerLabel: String? = null,
        val hasMoreTracks: Boolean = false,
        val nextTracksCursor: CatalogCursor? = null,
        val isLoadingMoreTracks: Boolean = false,
        val tracksLoadMoreError: String? = null,
        val releaseTypeLabel: String = "Album",
        val editionTag: String? = null,
        val releaseDate: String? = null,
        val genres: List<String> = emptyList(),
        val contributorCredits: List<String> = emptyList(),
        val licenseUrl: String? = null,
        val downloadedCount: Int = songs.count { it.isDownloaded },
        val alternateEditions: List<Album> = emptyList(),
        val isSaved: Boolean = false,
        val isSaveUpdating: Boolean = false,
        val saveError: String? = null,
        val saveSupported: Boolean = false
    ) : AlbumDetailContentState
    data class Error(val message: String) : AlbumDetailContentState
}

data class AlbumDetailUiState(
    val albumId: String = "",
    val contentState: AlbumDetailContentState = AlbumDetailContentState.Loading
) {
    val album: Album?
        get() = (contentState as? AlbumDetailContentState.Loaded)?.album

    val songs: List<Song>
        get() = (contentState as? AlbumDetailContentState.Loaded)?.songs.orEmpty()

    val tracks: List<AlbumDetailTrackEntry>
        get() = (contentState as? AlbumDetailContentState.Loaded)?.tracks.orEmpty()

    val totalDurationMs: Long
        get() = (contentState as? AlbumDetailContentState.Loaded)?.totalDurationMs ?: 0L

    val artistId: String?
        get() = (contentState as? AlbumDetailContentState.Loaded)?.artistId

    val isLoading: Boolean
        get() = contentState is AlbumDetailContentState.Loading
}

@HiltViewModel
class AlbumDetailViewModel private constructor(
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

    // Backward-compatible constructor for existing AlbumDetailScreenUiTest / integration tests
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

    private val albumId: String = CollectionDetailSupport.decodeRouteArg(
        savedStateHandle.get<String>(Screen.AlbumDetail.ARG_ALBUM_ID)
    )

    private val routeTarget: CatalogCollectionTarget = CatalogCollectionRoute.parseAlbumTarget(
        rawId = albumId,
        isSupported = { providerId ->
            catalogRepository?.supportsAlbumDetail(providerId)
                ?: CatalogCollectionRoute.isKnownAlbumDetailSupported(providerId)
        }
    )

    private val _uiState = MutableStateFlow(
        AlbumDetailUiState(
            albumId = albumId,
            contentState = when (routeTarget) {
                is CatalogCollectionTarget.Blank -> AlbumDetailContentState.Empty
                is CatalogCollectionTarget.Invalid -> AlbumDetailContentState.Error(routeTarget.reason)
                else -> AlbumDetailContentState.Loading
            }
        )
    )
    val uiState: StateFlow<AlbumDetailUiState> = _uiState.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _fallbackResolutionState = MutableStateFlow<PlaybackResolutionState>(PlaybackResolutionState.Waiting())
    val playbackResolutionState: StateFlow<PlaybackResolutionState>
        get() = resolutionCoordinator?.resolutionState ?: _fallbackResolutionState.asStateFlow()

    private var observeJob: Job? = null
    private var saveObserveJob: Job? = null
    private var saveToggleJob: Job? = null
    private var loadMoreTracksJob: Job? = null
    private var localRemoteLookupJob: Job? = null
    private var loadGeneration: Long = 0L
    private var loadedTrackKeys: Set<String> = emptySet()
    private var catalogTracksByKey: Map<String, CatalogTrack> = emptyMap()
    private var activeRemoteAlbumPair: Pair<String, String>? = null
    private var currentIsSaved: Boolean = false
    private var activeSaveKey: String? = null

    init {
        when (routeTarget) {
            is CatalogCollectionTarget.Local,
            is CatalogCollectionTarget.RemoteAlbum,
            is CatalogCollectionTarget.CanonicalAlbum -> observeAlbum()
            else -> Unit
        }
    }

    fun refresh() {
        when (routeTarget) {
            is CatalogCollectionTarget.Blank -> _uiState.update { it.copy(contentState = AlbumDetailContentState.Empty) }
            is CatalogCollectionTarget.Invalid -> _uiState.update { it.copy(contentState = AlbumDetailContentState.Error(routeTarget.reason)) }
            else -> {
                if (_isRefreshing.value) return
                _isRefreshing.value = true
                observeAlbum()
            }
        }
    }

    private fun observeAlbum() {
        observeJob?.cancel()
        loadMoreTracksJob?.cancel()
        localRemoteLookupJob?.cancel()
        val generation = ++loadGeneration
        observeJob = viewModelScope.launch {
            try {
                if (_uiState.value.contentState !is AlbumDetailContentState.Loaded) {
                    _uiState.update { it.copy(contentState = AlbumDetailContentState.Loading) }
                }
                when (val target = routeTarget) {
                    is CatalogCollectionTarget.RemoteAlbum -> loadRemoteAlbum(target.providerId, target.providerAlbumId, generation)
                    is CatalogCollectionTarget.Local -> observeLocalAlbum(target.localId)
                    is CatalogCollectionTarget.CanonicalAlbum -> {
                        val pid = target.providerId
                        val paid = target.providerAlbumId
                        if (!pid.isNullOrBlank() && !paid.isNullOrBlank() && catalogRepository != null) {
                            loadRemoteAlbum(pid, paid, generation, fallbackLocalId = target.localId)
                        } else if (!target.localId.isNullOrBlank()) {
                            observeLocalAlbum(target.localId)
                        } else {
                            _uiState.update { it.copy(contentState = AlbumDetailContentState.Error("Unresolvable canonical album")) }
                        }
                    }
                    is CatalogCollectionTarget.Blank -> _uiState.update { it.copy(contentState = AlbumDetailContentState.Empty) }
                    is CatalogCollectionTarget.Invalid -> _uiState.update { it.copy(contentState = AlbumDetailContentState.Error(target.reason)) }
                    is CatalogCollectionTarget.RemoteArtist,
                    is CatalogCollectionTarget.CanonicalArtist -> _uiState.update {
                        it.copy(contentState = AlbumDetailContentState.Error("Invalid album route target"))
                    }
                }
            } finally {
                if (loadGeneration == generation) {
                    _isRefreshing.value = false
                }
            }
        }
    }

    private suspend fun loadRemoteAlbum(
        providerId: String,
        providerAlbumId: String,
        generation: Long,
        fallbackLocalId: String? = null
    ) {
        val repo = catalogRepository
        if (repo == null) {
            if (!fallbackLocalId.isNullOrBlank()) {
                observeLocalAlbum(fallbackLocalId)
                return
            }
            _uiState.update { it.copy(contentState = AlbumDetailContentState.Error("Catalogue service unavailable")) }
            return
        }
        try {
            when (val result = repo.getAlbum(providerId, providerAlbumId)) {
                is CatalogResult.Success -> {
                    if (loadGeneration != generation) return
                    loadedTrackKeys = result.data.tracks.mapTo(linkedSetOf()) {
                        "${ProviderFormatter.canonicalProviderId(it.providerId)}:${it.providerTrackId}"
                    }
                    val loadedState = withContext(defaultDispatcher) {
                        mapRemoteAlbumToLoadedState(result.data, repo)
                    }
                    _uiState.update {
                        if (loadGeneration != generation) it else it.copy(contentState = loadedState)
                    }
                    if (loadGeneration == generation) {
                        ensureSaveObservation(loadedState)
                    }
                }
                is CatalogResult.NotFound -> {
                    if (loadGeneration != generation) return
                    if (!fallbackLocalId.isNullOrBlank()) {
                        observeLocalAlbum(fallbackLocalId)
                    } else {
                        _uiState.update { it.copy(contentState = AlbumDetailContentState.Empty) }
                    }
                }
                is CatalogResult.Unsupported -> {
                    if (loadGeneration != generation) return
                    if (!fallbackLocalId.isNullOrBlank()) {
                        observeLocalAlbum(fallbackLocalId)
                    } else {
                        _uiState.update {
                            it.copy(
                                contentState = AlbumDetailContentState.Error(
                                    "Album details are not available for this catalog entry"
                                )
                            )
                        }
                    }
                }
                is CatalogResult.Error -> {
                    if (loadGeneration != generation) return
                    if (!fallbackLocalId.isNullOrBlank()) {
                        observeLocalAlbum(fallbackLocalId)
                    } else {
                        _uiState.update { current ->
                            if (current.contentState is AlbumDetailContentState.Loaded) {
                                current
                            } else {
                                current.copy(
                                    contentState = AlbumDetailContentState.Error(
                                        result.message.ifBlank { "Unable to load album" }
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
            if (loadGeneration != generation) return
            if (!fallbackLocalId.isNullOrBlank()) {
                observeLocalAlbum(fallbackLocalId)
            } else {
                _uiState.update { current ->
                    if (current.contentState is AlbumDetailContentState.Loaded) {
                        current
                    } else {
                        current.copy(
                            contentState = AlbumDetailContentState.Error(
                                e.localizedMessage ?: "Unable to load album"
                            )
                        )
                    }
                }
            }
        }
    }

    private fun mapRemoteAlbumToLoadedState(
        catalogAlbum: CatalogAlbum,
        repo: CatalogRepository
    ): AlbumDetailContentState.Loaded {
        val sortedTracks = CollectionDetailSupport.sortCatalogTracksForAlbum(catalogAlbum.tracks)
        val trackEntries = sortedTracks.mapIndexed { index, track ->
            CollectionDetailSupport.toDetailTrackEntry(track, index, catalogAlbum.providerId)
        }
        catalogTracksByKey = trackEntries.indices.associate { idx -> trackEntries[idx].key to sortedTracks[idx] }
        val playableSongs = trackEntries.mapNotNull { it.song }
        val reportedCount = catalogAlbum.trackCount.takeIf { it > 0 }?.coerceAtLeast(trackEntries.size)
            ?: trackEntries.size
        val incompleteNote = when {
            trackEntries.isEmpty() -> "Tracklist unavailable right now"
            catalogAlbum.trackCount > trackEntries.size ->
                "Showing ${trackEntries.size} of ${catalogAlbum.trackCount} tracks"
            else -> null
        }

        val parsedArtwork = catalogAlbum.artworkUrl?.trim()?.takeIf { it.isNotBlank() }?.let { raw ->
            try {
                Uri.parse(raw)
            } catch (_: Throwable) {
                null
            }
        }

        val candidateArtistId = catalogAlbum.providerArtistId?.takeIf { it.isNotBlank() }
            ?: sortedTracks.firstNotNullOfOrNull { it.providerArtistId?.takeIf { id -> id.isNotBlank() } }

        val navigableArtistId = CatalogCollectionRoute.artistRouteIdOrNull(
            providerId = catalogAlbum.providerId,
            providerArtistId = candidateArtistId,
            isSupported = repo::supportsArtistDetail
        )

        val edition = CatalogCanonicalFactory.classifyReleaseEdition(
            title = catalogAlbum.title,
            collectionType = catalogAlbum.collectionType
        )
        val releaseTypeLabel = when (edition.releaseType) {
            ReleaseType.SINGLE -> "Single"
            ReleaseType.EP -> "EP"
            ReleaseType.COMPILATION -> "Compilation"
            ReleaseType.ALBUM, ReleaseType.UNKNOWN -> edition.editionTag ?: "Album"
        }
        val genres = (catalogAlbum.genres + sortedTracks.flatMap { it.genres })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
        val contributors = trackEntries
            .map { it.artist.trim() }
            .filter { it.isNotBlank() && !it.equals(catalogAlbum.artist, ignoreCase = true) }
            .distinct()

        val album = Album(
            id = MediaId(albumId),
            title = catalogAlbum.title,
            artist = catalogAlbum.artist,
            songCount = reportedCount,
            artworkUri = parsedArtwork,
            year = catalogAlbum.year
        )
        val totalDurationMs = TimeUtils.sumKnownDurationsMs(trackEntries.map { it.durationMs })
        val canonicalPid = ProviderFormatter.canonicalProviderId(catalogAlbum.providerId)
        val nextCursor = catalogAlbum.tracksNextCursor ?: if (
            canonicalPid == "audius" &&
            repo.supportsAlbumDetail(canonicalPid) &&
            trackEntries.isNotEmpty() &&
            catalogAlbum.trackCount > trackEntries.size
        ) {
            CatalogCursor.Offset(trackEntries.size)
        } else {
            null
        }
        val initialHasMore = nextCursor != null

        return AlbumDetailContentState.Loaded(
            album = album,
            songs = playableSongs,
            totalDurationMs = totalDurationMs,
            artistId = navigableArtistId,
            tracks = trackEntries,
            reportedTrackCount = reportedCount,
            isRemoteCatalog = true,
            incompleteTracklistNote = incompleteNote,
            providerLabel = ProviderFormatter.format(catalogAlbum.providerId),
            hasMoreTracks = initialHasMore,
            nextTracksCursor = nextCursor,
            releaseTypeLabel = releaseTypeLabel,
            editionTag = edition.editionTag,
            releaseDate = catalogAlbum.releaseDate?.trim()?.takeIf { it.isNotBlank() },
            genres = genres,
            contributorCredits = contributors,
            isSaved = currentIsSaved,
            saveSupported = collectionLibraryRepository != null
        )
    }

    fun loadMoreTracks() {
        val (providerId, providerAlbumId) = routeTarget.remoteAlbumPairOrNull() ?: activeRemoteAlbumPair ?: return
        val repo = catalogRepository ?: return
        val loaded = _uiState.value.contentState as? AlbumDetailContentState.Loaded ?: return
        if (!loaded.hasMoreTracks || loaded.isLoadingMoreTracks) return
        val cursor = loaded.nextTracksCursor ?: return
        val generation = loadGeneration

        loadMoreTracksJob?.cancel()
        loadMoreTracksJob = viewModelScope.launch {
            _uiState.update { current ->
                val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                current.copy(contentState = cur.copy(isLoadingMoreTracks = true, tracksLoadMoreError = null))
            }
            try {
                when (val res = repo.getAlbumTracksPage(providerId, providerAlbumId, REMOTE_TRACK_PAGE_LIMIT, cursor)) {
                    is CatalogResult.Success -> {
                        if (loadGeneration != generation) return@launch
                        val page = res.data
                        val newCatalogTracks = page.items.filter { track ->
                            "${ProviderFormatter.canonicalProviderId(track.providerId)}:${track.providerTrackId}" !in loadedTrackKeys
                        }
                        val madeProgress = newCatalogTracks.isNotEmpty()
                        if (madeProgress) {
                            loadedTrackKeys = loadedTrackKeys + newCatalogTracks.map {
                                "${ProviderFormatter.canonicalProviderId(it.providerId)}:${it.providerTrackId}"
                            }
                        }
                        val nextCursor = if (madeProgress && page.hasMore && page.nextCursor != null) page.nextCursor else null
                        _uiState.update { current ->
                            if (loadGeneration != generation) return@update current
                            val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                            val baseIdx = cur.tracks.size
                            val mappedNew = newCatalogTracks.mapIndexed { idx, track ->
                                CollectionDetailSupport.toDetailTrackEntry(track, baseIdx + idx, providerId)
                            }
                            val existingKeys = cur.tracks.mapTo(HashSet()) { it.key }
                            val mergedTracks = cur.tracks + mappedNew.filter { it.key !in existingKeys }
                            val mergedSongs = mergedTracks.mapNotNull { it.song }
                            val totalDurationMs = TimeUtils.sumKnownDurationsMs(mergedTracks.map { it.durationMs })
                            val reported = cur.reportedTrackCount.coerceAtLeast(mergedTracks.size)
                            val updatedNote = if (reported > mergedTracks.size) {
                                "Showing ${mergedTracks.size} of $reported tracks"
                            } else {
                                null
                            }
                            current.copy(
                                contentState = cur.copy(
                                    songs = mergedSongs,
                                    tracks = mergedTracks,
                                    totalDurationMs = totalDurationMs,
                                    reportedTrackCount = reported,
                                    incompleteTracklistNote = updatedNote,
                                    hasMoreTracks = nextCursor != null,
                                    nextTracksCursor = nextCursor,
                                    isLoadingMoreTracks = false,
                                    tracksLoadMoreError = null
                                )
                            )
                        }
                    }
                    is CatalogResult.NotFound, is CatalogResult.Unsupported -> _uiState.update { current ->
                        if (loadGeneration != generation) return@update current
                        val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                        current.copy(contentState = cur.copy(hasMoreTracks = false, nextTracksCursor = null, isLoadingMoreTracks = false))
                    }
                    is CatalogResult.Error -> _uiState.update { current ->
                        if (loadGeneration != generation) return@update current
                        val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                        current.copy(
                            contentState = cur.copy(
                                isLoadingMoreTracks = false,
                                tracksLoadMoreError = res.message.ifBlank { "Unable to load more tracks" }
                            )
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { current ->
                    if (loadGeneration != generation) return@update current
                    val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                    current.copy(
                        contentState = cur.copy(
                            isLoadingMoreTracks = false,
                            tracksLoadMoreError = e.localizedMessage ?: "Unable to load more tracks"
                        )
                    )
                }
            }
        }
    }

    private suspend fun observeLocalAlbum(localAlbumId: String) {
        try {
            getSongsUseCase().collect { songs ->
                val snapshot = withContext(defaultDispatcher) {
                    CollectionDetailSupport.deriveAlbumDetailSnapshot(songs, localAlbumId)
                }
                val nextState = when {
                    snapshot != null -> {
                        val edition = CatalogCanonicalFactory.classifyReleaseEdition(snapshot.album.title, null)
                        val releaseTypeLabel = when (edition.releaseType) {
                            ReleaseType.SINGLE -> "Single"
                            ReleaseType.EP -> "EP"
                            ReleaseType.COMPILATION -> "Compilation"
                            ReleaseType.ALBUM, ReleaseType.UNKNOWN -> when {
                                edition.editionTag != null -> "${edition.editionTag} Edition"
                                snapshot.album.songCount == 1 -> "Single"
                                else -> "Album"
                            }
                        }
                        val genres = snapshot.songs.flatMap { it.genres.ifEmpty { listOfNotNull(it.genre) } }
                            .map { it.trim() }
                            .filter { it.isNotBlank() }
                            .distinct()
                        val contributors = snapshot.songs
                            .map { it.artist.trim() }
                            .filter { it.isNotBlank() && !it.equals(snapshot.album.artist, ignoreCase = true) }
                            .distinct()
                        val alternates = withContext(defaultDispatcher) {
                            CollectionDetailSupport.findLocalAlternateEditions(songs, snapshot.album)
                        }
                        AlbumDetailContentState.Loaded(
                            album = snapshot.album,
                            songs = snapshot.songs,
                            totalDurationMs = snapshot.totalDurationMs,
                            artistId = snapshot.navigableArtistId,
                            releaseTypeLabel = releaseTypeLabel,
                            editionTag = edition.editionTag,
                            genres = genres,
                            contributorCredits = contributors,
                            downloadedCount = snapshot.songs.count { it.isDownloaded },
                            providerLabel = "On This Device",
                            alternateEditions = alternates,
                            isSaved = currentIsSaved,
                            saveSupported = collectionLibraryRepository != null
                        )
                    }
                    !permissionManager.hasAudioPermission() -> AlbumDetailContentState.PermissionRequired
                    else -> AlbumDetailContentState.Empty
                }
                _uiState.update { it.copy(contentState = nextState) }
                _isRefreshing.value = false
                if (nextState is AlbumDetailContentState.Loaded) {
                    ensureSaveObservation(nextState)
                    scheduleRemoteAlbumEnrichment(nextState, generation = loadGeneration)
                }
            }
        } catch (e: SecurityException) {
            _isRefreshing.value = false
            _uiState.update { it.copy(contentState = AlbumDetailContentState.PermissionRequired) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _isRefreshing.value = false
            _uiState.update { current ->
                if (current.contentState is AlbumDetailContentState.Loaded) {
                    current
                } else {
                    current.copy(
                        contentState = AlbumDetailContentState.Error(
                            com.arclune.ui.components.UserFriendlyErrorFormatter.format(
                                e,
                                "Unable to load album"
                            )
                        )
                    )
                }
            }
        }
    }

    fun toggleSaveAlbum() {
        val repo = collectionLibraryRepository ?: return
        val loaded = _uiState.value.contentState as? AlbumDetailContentState.Loaded ?: return
        if (loaded.isSaveUpdating) return
        val target = buildSaveTarget(loaded)
        saveToggleJob?.cancel()
        saveToggleJob = viewModelScope.launch {
            _uiState.update { current ->
                val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                current.copy(contentState = cur.copy(isSaveUpdating = true, saveError = null))
            }
            try {
                val persisted = repo.toggleSaveAlbum(target)
                currentIsSaved = persisted
                _uiState.update { current ->
                    val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                    current.copy(
                        contentState = cur.copy(
                            isSaved = persisted,
                            isSaveUpdating = false,
                            saveError = null
                        )
                    )
                }
                if (persisted) {
                    com.arclune.ui.components.ArcluneFeedbackHub.bookmark(
                        message = "Album added to Bookmarks",
                        actionLabel = "View",
                        destinationRoute = com.arclune.ui.navigation.Screen.Bookmarks.route
                    )
                } else {
                    com.arclune.ui.components.ArcluneFeedbackHub.info("Album removed from Bookmarks")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { current ->
                    val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                    current.copy(
                        contentState = cur.copy(
                            isSaveUpdating = false,
                            saveError = e.localizedMessage ?: "Unable to update saved album"
                        )
                    )
                }
            }
        }
    }

    private fun ensureSaveObservation(loaded: AlbumDetailContentState.Loaded) {
        val repo = collectionLibraryRepository ?: return
        val target = buildSaveTarget(loaded)
        if (activeSaveKey == target.stableKey && saveObserveJob?.isActive == true) return
        activeSaveKey = target.stableKey
        saveObserveJob?.cancel()
        saveObserveJob = viewModelScope.launch {
            repo.observeIsAlbumSaved(target).collect { saved ->
                currentIsSaved = saved
                _uiState.update { current ->
                    val cur = current.contentState as? AlbumDetailContentState.Loaded ?: return@update current
                    current.copy(contentState = cur.copy(isSaved = saved))
                }
            }
        }
    }

    private fun buildSaveTarget(loaded: AlbumDetailContentState.Loaded): AlbumSaveTarget {
        val remotePair = routeTarget.remoteAlbumPairOrNull()
        val canonTarget = routeTarget as? CatalogCollectionTarget.CanonicalAlbum
        val localId = (routeTarget as? CatalogCollectionTarget.Local)?.localId
            ?: canonTarget?.localId
        return AlbumSaveTarget(
            canonicalReleaseId = canonTarget?.canonicalId?.value,
            localAlbumId = localId,
            providerId = remotePair?.first,
            providerAlbumId = remotePair?.second,
            routeToken = albumId.ifBlank { loaded.album.id.value },
            title = loaded.album.title,
            artistName = loaded.album.artist,
            artworkUrl = loaded.album.artworkUri?.toString(),
            year = loaded.album.year,
            trackCount = loaded.reportedTrackCount,
            editionTag = loaded.editionTag,
            releaseType = loaded.releaseTypeLabel
        )
    }

    private fun scheduleRemoteAlbumEnrichment(
        localLoaded: AlbumDetailContentState.Loaded,
        generation: Long
    ) {
        val repo = catalogRepository ?: return
        if (localLoaded.isRemoteCatalog || routeTarget !is CatalogCollectionTarget.Local) return
        val localTitle = localLoaded.album.title.trim()
        val localArtist = localLoaded.album.artist.trim()
        if (localTitle.isBlank() || localTitle.equals("Unknown Album", ignoreCase = true)) return

        localRemoteLookupJob?.cancel()
        localRemoteLookupJob = viewModelScope.launch {
            try {
                val query = listOf(localTitle, localArtist.takeIf { it.isNotBlank() && !it.equals("Unknown Artist", ignoreCase = true) })
                    .filterNotNull()
                    .joinToString(" ")
                val searchBatch = repo.searchAlbums(query, limitPerProvider = 10)
                if (loadGeneration != generation || searchBatch.items.isEmpty()) return@launch

                val normLocalBase = SearchQueryNormalizer.normalizeString(CollectionDetailSupport.normalizeBaseReleaseTitle(localTitle))
                val localEdition = CatalogCanonicalFactory.classifyReleaseEdition(localTitle, null)
                val normLocalArtist = SearchQueryNormalizer.normalizeString(localArtist)

                val matchedCandidate = searchBatch.items
                    .filter { candidate ->
                        val normCandBase = SearchQueryNormalizer.normalizeString(CollectionDetailSupport.normalizeBaseReleaseTitle(candidate.title))
                        val candEdition = CatalogCanonicalFactory.classifyReleaseEdition(candidate.title, candidate.collectionType)
                        val normCandArtist = SearchQueryNormalizer.normalizeString(candidate.artist)
                        val sameBase = normCandBase == normLocalBase
                        val sameEdition = localEdition.editionTag == candEdition.editionTag &&
                            localEdition.isAlternateEdition == candEdition.isAlternateEdition &&
                            localEdition.releaseType == candEdition.releaseType
                        val artistAligned = normLocalArtist.isBlank() || normCandArtist == normLocalArtist ||
                            normCandArtist.contains(normLocalArtist) || normLocalArtist.contains(normCandArtist)
                        sameBase && sameEdition && artistAligned
                    }
                    .sortedBy {
                        if (ProviderFormatter.canonicalProviderId(it.providerId) == "itunes") 1 else 0
                    }
                    .firstOrNull() ?: return@launch

                val fullAlbumRes = repo.getAlbum(matchedCandidate.providerId, matchedCandidate.providerAlbumId)
                if (loadGeneration != generation || fullAlbumRes !is CatalogResult.Success) return@launch

                val remoteAlbum = fullAlbumRes.data
                activeRemoteAlbumPair = matchedCandidate.providerId to matchedCandidate.providerAlbumId
                val sortedRemoteTracks = withContext(defaultDispatcher) {
                    CollectionDetailSupport.sortCatalogTracksForAlbum(remoteAlbum.tracks)
                }
                val localByTitle = localLoaded.songs.associateBy {
                    SearchQueryNormalizer.normalizeString(it.title)
                }
                val mergedEntries = sortedRemoteTracks.mapIndexed { idx, track ->
                    val baseEntry = CollectionDetailSupport.toDetailTrackEntry(track, idx, remoteAlbum.providerId)
                    val localMatch = localByTitle[SearchQueryNormalizer.normalizeString(track.title)]
                    if (localMatch != null && (baseEntry.song == null || baseEntry.isPreviewOnly)) {
                        baseEntry.copy(
                            song = localMatch,
                            isPlayable = true,
                            isPreviewOnly = false,
                            availabilityLabel = "On Device"
                        )
                    } else {
                        baseEntry
                    }
                }
                catalogTracksByKey = mergedEntries.indices.associate { idx -> mergedEntries[idx].key to sortedRemoteTracks[idx] }
                loadedTrackKeys = sortedRemoteTracks.mapTo(linkedSetOf()) {
                    "${ProviderFormatter.canonicalProviderId(it.providerId)}:${it.providerTrackId}"
                }

                val remoteLoaded = withContext(defaultDispatcher) {
                    mapRemoteAlbumToLoadedState(remoteAlbum, repo).copy(
                        songs = mergedEntries.mapNotNull { it.song },
                        tracks = mergedEntries,
                        downloadedCount = localLoaded.downloadedCount,
                        alternateEditions = localLoaded.alternateEditions
                    )
                }
                if (loadGeneration != generation) return@launch
                _uiState.update { it.copy(contentState = remoteLoaded) }
                ensureSaveObservation(remoteLoaded)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Keep local snapshot cleanly on network failure
            }
        }
    }

    override fun playSong(song: Song) {
        val matchingTrack = catalogTracksByKey.values.firstOrNull { ct ->
            ct.providerTrackId == song.providerTrackId && ct.providerId == song.providerId
        }
        val context = com.arclune.domain.model.PlaybackContext.album(
            albumId = albumId.ifBlank { _uiState.value.album?.id?.value },
            title = _uiState.value.album?.title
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
        val context = com.arclune.domain.model.PlaybackContext.album(
            albumId = albumId.ifBlank { _uiState.value.album?.id?.value },
            title = _uiState.value.album?.title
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
        val context = com.arclune.domain.model.PlaybackContext.album(
            albumId = albumId.ifBlank { _uiState.value.album?.id?.value },
            title = _uiState.value.album?.title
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
        const val REMOTE_TRACK_PAGE_LIMIT = 50
    }
}
