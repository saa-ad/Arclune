package com.arclune.ui.discover

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.data.sources.SavedProviderTrackDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

enum class DiscoverCategoryFilter(val label: String) {
    ALL("All"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

/**
 * Discover shows one unified music discovery and integrated catalog search experience.
 * Supports Songs, Albums, Artists, Playlists, online catalog providers + local library results.
 */
data class DiscoverUiState(
    val query: String = "",
    /** Full composite search result across all aggregated providers. */
    val items: List<DiscoveryItem> = emptyList(),
    val localSongs: List<Song> = emptyList(),
    val localAlbums: List<Album> = emptyList(),
    val localArtists: List<Artist> = emptyList(),
    val localPlaylists: List<Playlist> = emptyList(),
    val selectedCategory: DiscoverCategoryFilter = DiscoverCategoryFilter.ALL,
    val isLoading: Boolean = false,
    /**
     * Contextual micro-copy for the active search. Chosen once when the
     * search starts and held stable until it completes — never re-picked
     * per recomposition.
     */
    val loadingMessage: String? = null,
    val errorMessage: String? = null,
    val isOffline: Boolean = false,
    val hasSearched: Boolean = false,
    val downloadableIds: Set<String> = emptySet(),
    val enqueuedIds: Set<String> = emptySet(),
    /** Composite identity ("provider:providerItemId") of the item currently being previewed. */
    val previewingId: String? = null,
    /** Composite identities of items that support full playback (not just preview). */
    val fullPlaybackIds: Set<String> = emptySet(),
    /** Composite identities of items that support preview playback. */
    val previewPlaybackIds: Set<String> = emptySet(),
    /** Composite identities of items that can be persisted as library entries (provider is registered). */
    val saveableIds: Set<String> = emptySet(),
    /** Composite identities of items that are saved to the Arclune library. */
    val savedIds: Set<String> = emptySet(),
) {
    /** Results filtered by category. */
    val visibleItems: List<DiscoveryItem>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.SONGS -> items
            else -> emptyList()
        }

    val visibleLocalSongs: List<Song>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.SONGS -> localSongs
            else -> emptyList()
        }

    val visibleAlbums: List<Album>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.ALBUMS -> localAlbums
            else -> emptyList()
        }

    val visibleArtists: List<Artist>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.ARTISTS -> localArtists
            else -> emptyList()
        }

    val visiblePlaylists: List<Playlist>
        get() = when (selectedCategory) {
            DiscoverCategoryFilter.ALL,
            DiscoverCategoryFilter.PLAYLISTS -> localPlaylists
            else -> emptyList()
        }

    val isInitial: Boolean get() = !hasSearched && !isLoading && errorMessage == null
    val isEmpty: Boolean get() = hasSearched && !isLoading &&
        visibleItems.isEmpty() && visibleLocalSongs.isEmpty() && visibleAlbums.isEmpty() &&
        visibleArtists.isEmpty() && visiblePlaylists.isEmpty() && errorMessage == null
    val isSuccess: Boolean get() = hasSearched && !isLoading &&
        (visibleItems.isNotEmpty() || visibleLocalSongs.isNotEmpty() || visibleAlbums.isNotEmpty() ||
         visibleArtists.isNotEmpty() || visiblePlaylists.isNotEmpty()) && errorMessage == null
}

/** Stable composite identity, mirroring [com.arclune.domain.provider.ProviderTrack.stableId]. */
internal val DiscoveryItem.identityKey: String get() = "$provider:$providerItemId"

private object NoOpMusicRepository : com.arclune.domain.repository.MusicRepository {
    override fun getSongs() = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override fun getAlbums() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Album>())
    override fun getArtists() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Artist>())
    override fun getPlaylists() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Playlist>())
    override fun getPlaylistsWithCounts() = kotlinx.coroutines.flow.flowOf(emptyList<com.arclune.domain.model.Playlist>())
    override fun getFavoriteSongIds() = kotlinx.coroutines.flow.flowOf(emptySet<MediaId>())
    override fun getRecentlyPlayedSongs() = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override fun searchSongs(query: String) = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override fun getPlaylistSongs(playlistId: Long) = kotlinx.coroutines.flow.flowOf(emptyList<Song>())
    override suspend fun isFavorite(songId: MediaId) = false
    override fun observeIsFavorite(songId: MediaId) = kotlinx.coroutines.flow.flowOf(false)
    override suspend fun toggleFavorite(songId: MediaId) = false
    override suspend fun createPlaylist(name: String) = 0L
    override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
    override suspend fun deletePlaylist(playlistId: Long) {}
    override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
    override suspend fun recordRecentlyPlayed(songId: MediaId) {}
    override suspend fun clearHistory() {}
}

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val searchDiscoveryUseCase: SearchDiscoveryUseCase,
    private val getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
    private val getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
    private val enqueueDownloadUseCase: EnqueueDownloadUseCase,
    private val playbackController: PlaybackController,
    private val savedTrackDataSource: SavedProviderTrackDataSource,
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase,
    private val favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase,
    private val musicRepository: MusicRepository,
    private val playSongUseCase: PlaySongUseCase
) : ViewModel() {

    // Backward-compatible secondary constructor for existing tests
    constructor(
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        playbackController: PlaybackController,
        savedTrackDataSource: SavedProviderTrackDataSource,
        providers: List<MusicProvider>,
        addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
        getPlaylistsUseCase: GetPlaylistsUseCase,
        createPlaylistUseCase: CreatePlaylistUseCase,
        addProviderTrackToPlaylistUseCase: AddProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase: FavoriteProviderTrackUseCase
    ) : this(
        searchDiscoveryUseCase,
        getDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase,
        enqueueDownloadUseCase,
        playbackController,
        savedTrackDataSource,
        providers,
        addSongToPlaylistUseCase,
        removeSongFromPlaylistUseCase,
        getPlaylistsUseCase,
        createPlaylistUseCase,
        addProviderTrackToPlaylistUseCase,
        favoriteProviderTrackUseCase,
        NoOpMusicRepository,
        PlaySongUseCase(playbackController)
    )

    constructor(
        searchDiscoveryUseCase: SearchDiscoveryUseCase,
        getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
        enqueueDownloadUseCase: EnqueueDownloadUseCase,
        playbackController: PlaybackController,
        savedTrackDataSource: SavedProviderTrackDataSource,
        providers: List<MusicProvider>
    ) : this(
        searchDiscoveryUseCase,
        getDownloadCapabilityUseCase,
        getPlaybackCapabilityUseCase,
        enqueueDownloadUseCase,
        playbackController,
        savedTrackDataSource,
        providers,
        AddSongToPlaylistUseCase(NoOpMusicRepository),
        RemoveSongFromPlaylistUseCase(NoOpMusicRepository),
        GetPlaylistsUseCase(NoOpMusicRepository),
        CreatePlaylistUseCase(NoOpMusicRepository),
        AddProviderTrackToPlaylistUseCase(savedTrackDataSource, NoOpMusicRepository),
        FavoriteProviderTrackUseCase(savedTrackDataSource, NoOpMusicRepository),
        NoOpMusicRepository,
        PlaySongUseCase(playbackController)
    )

    // Test hook for URI parsing in JVM unit tests where android.net.Uri is mocked
    internal var uriParser: (String) -> Uri = { Uri.parse(it) }

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    /**
     * User playlists for the shared Add-to-Playlist chooser. Favorites is always
     * offered by the chooser as the permanent system entry (backed by the
     * Favorites store, not a playlist row — single source of truth), so it is
     * available even when no custom playlist exists yet.
     */
    val playlists: StateFlow<List<Playlist>> = getPlaylistsUseCase()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private var searchJob: Job? = null
    private var playbackJob: Job? = null
    private var playbackRequestId: Long = 0L
    private var currentQuery: String = ""

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, errorMessage = null, isOffline = false) }
        // Do not auto-search on every keystroke; UI will call search() on IME action
    }

    fun search(query: String = _uiState.value.query) {
        val trimmed = query.trim()
        currentQuery = trimmed

        // Cancel obsolete search
        searchJob?.cancel()

        if (trimmed.isBlank()) {
            _uiState.update {
                it.copy(
                    query = query,
                    isLoading = false,
                    loadingMessage = null,
                    items = emptyList(),
                    errorMessage = null,
                    isOffline = false,
                    hasSearched = false
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    query = query,
                    isLoading = true,
                    // Picked once per search; stable until completion.
                    loadingMessage = SearchLoadingMessages.pick(),
                    errorMessage = null,
                    isOffline = false,
                    hasSearched = true
                )
            }

            val localSongsDeferred = async {
                try {
                    musicRepository.searchSongs(trimmed).first()
                } catch (_: Exception) {
                    emptyList<Song>()
                }
            }
            val localAlbumsDeferred = async {
                try {
                    musicRepository.getAlbums().first().filter {
                        it.title.contains(trimmed, ignoreCase = true) || it.artist.contains(trimmed, ignoreCase = true)
                    }
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val localArtistsDeferred = async {
                try {
                    musicRepository.getArtists().first().filter {
                        it.name.contains(trimmed, ignoreCase = true)
                    }
                } catch (_: Exception) {
                    emptyList()
                }
            }
            val localPlaylistsDeferred = async {
                try {
                    musicRepository.getPlaylists().first().filter {
                        it.name.contains(trimmed, ignoreCase = true)
                    }
                } catch (_: Exception) {
                    emptyList()
                }
            }

            val result = try {
                searchDiscoveryUseCase(trimmed)
            } catch (e: CancellationException) {
                // Superseded by a newer search: stay silent, preserve cancellation.
                throw e
            } catch (e: Exception) {
                Result.Error(e)
            }

            val localSongs = localSongsDeferred.await()
            val localAlbums = localAlbumsDeferred.await()
            val localArtists = localArtistsDeferred.await()
            val localPlaylists = localPlaylistsDeferred.await()

            // Prevent stale result overwrite: only apply if query still matches current
            if (trimmed != currentQuery) return@launch

            when (result) {
                is Result.Success -> {
                    val items = result.data.distinctBy { "${it.provider.lowercase()}:${it.providerItemId}" }

                    // Eagerly pre-populate capabilities to prevent UI flicker.
                    val initial = initialCapabilityIds(items)

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadingMessage = null,
                            items = items,
                            localSongs = localSongs,
                            localAlbums = localAlbums,
                            localArtists = localArtists,
                            localPlaylists = localPlaylists,
                            errorMessage = null,
                            isOffline = false,
                            fullPlaybackIds = initial.fullPlayback,
                            previewPlaybackIds = initial.previewPlayback,
                            downloadableIds = initial.downloadable
                        )
                    }
                    // Compute download capabilities for each item (authorized vs not).
                    // Search owns these sets: a new search replaces them.
                    val expectedQuery = trimmed
                    launch {
                        enrichItems(items, initial.fullPlayback, initial.downloadable, initial.previewPlayback, expectedQuery)
                    }
                }
                is Result.Error -> {
                    val isOffline = result.exception is IOException
                    val hasLocalResults = localSongs.isNotEmpty() || localAlbums.isNotEmpty() ||
                        localArtists.isNotEmpty() || localPlaylists.isNotEmpty()
                    val msg = when {
                        isOffline && hasLocalResults -> null
                        isOffline -> "No internet connection. Local library remains available."
                        result.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please try again."
                        result.exception.message?.isNotBlank() == true -> result.exception.message
                        else -> "Something went wrong. Please try again."
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            loadingMessage = null,
                            items = emptyList(),
                            localSongs = localSongs,
                            localAlbums = localAlbums,
                            localArtists = localArtists,
                            localPlaylists = localPlaylists,
                            errorMessage = msg,
                            isOffline = isOffline
                        )
                    }
                }
                is Result.Loading -> Unit // not used
            }
        }
    }

    fun selectCategory(category: DiscoverCategoryFilter) {
        _uiState.update { it.copy(selectedCategory = category) }
    }

    fun playLocalSong(song: Song) {
        val currentLocal = _uiState.value.localSongs
        viewModelScope.launch {
            playSongUseCase(song, if (currentLocal.isNotEmpty()) currentLocal else listOf(song))
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        currentQuery = ""
        stopPreview()
        // Fresh search state; the landing prompt needs no preserved content.
        _uiState.update { DiscoverUiState(query = "") }
    }

    fun retry() {
        search(currentQuery)
    }

    /** Eager capability hints for search results. */
    private data class InitialCapabilities(
        val fullPlayback: Set<String>,
        val downloadable: Set<String>,
        val previewPlayback: Set<String>
    )

    /**
     * Computes eager capability hints in a single pass over [items].
     * Predicates are identical to the previous three-pass implementation:
     * full playback = authorized stream present, STREAM capability, or a
     * full-stream provider; downloadable = STREAM capability or a
     * full-stream provider; preview = iTunes item with a preview URL.
     */
    private fun initialCapabilityIds(items: List<DiscoveryItem>): InitialCapabilities {
        val fullPlayback = mutableSetOf<String>()
        val downloadable = mutableSetOf<String>()
        val previewPlayback = mutableSetOf<String>()
        for (item in items) {
            val key = item.identityKey
            val caps = item.extra["capabilities"]?.split(",")?.map { it.trim().uppercase() } ?: emptyList()
            val hasStream = !(
                item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]
                ).isNullOrBlank()
            val provider = item.provider

            val isNeteaseVip = provider.equals("netease", ignoreCase = true) &&
                item.extra["fee"] != null && item.extra["fee"] != "0"

            val hasFullStream = !isNeteaseVip && (hasStream || caps.contains("STREAM"))
            if (hasFullStream) {
                fullPlayback.add(key)
                downloadable.add(key)
            }
            if (item.previewUrl != null) {
                previewPlayback.add(key)
            }
        }
        return InitialCapabilities(fullPlayback, downloadable, previewPlayback)
    }

    /**
     * Resolves download/playback/save capabilities per item.
     * Search owns these sets: a new search replaces them.
     * Phase 1.5: [expectedQuery] guards the final publish — a stale search's
     * late enrichment must never overwrite a newer search's capability sets.
     */
    private suspend fun enrichItems(
        items: List<DiscoveryItem>,
        initialFullPlayback: Set<String>,
        initialDownloadable: Set<String>,
        initialPreviewPlayback: Set<String>,
        expectedQuery: String
    ) {
        val downloadable = initialDownloadable.toMutableSet()
        val fullPlayback = initialFullPlayback.toMutableSet()
        val previewPlayback = initialPreviewPlayback.toMutableSet()
        val saveable = mutableSetOf<String>()
        val saved = mutableSetOf<String>()
        for (item in items) {
            val key = item.identityKey
            // All valid discovery catalog tracks can be saved/bookmarked to the library
            saveable.add(key)

            try {
                val cap = getDownloadCapabilityUseCase(item)
                if (cap is DownloadCapability.Downloadable) {
                    downloadable.add(key)
                } else if (cap is DownloadCapability.NotDownloadable) {
                    downloadable.remove(key)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
            try {
                val playbackCap = getPlaybackCapabilityUseCase(item)
                when (playbackCap) {
                    is PlaybackCapability.FullPlayback -> {
                        fullPlayback.add(key)
                        previewPlayback.remove(key)
                    }
                    is PlaybackCapability.PreviewOnly -> {
                        fullPlayback.remove(key)
                        previewPlayback.add(key)
                    }
                    is PlaybackCapability.NotPlayable -> {
                        // Track genuinely cannot be played: remove from fullPlayback so UI and actions reflect reality
                        fullPlayback.remove(key)
                        previewPlayback.remove(key)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
            try {
                val isSaved = savedTrackDataSource.isSaved(item.provider, item.providerItemId)
                if (isSaved) saved.add(key)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }
        // Stale enrichment must never overwrite a newer search's sets.
        if (expectedQuery != currentQuery) return
        _uiState.update {
            it.copy(
                downloadableIds = downloadable,
                fullPlaybackIds = fullPlayback,
                previewPlaybackIds = previewPlayback,
                saveableIds = saveable,
                savedIds = saved
            )
        }
    }

    fun isDownloadable(item: DiscoveryItem): Boolean =
        _uiState.value.downloadableIds.contains(item.identityKey)

    fun isEnqueued(item: DiscoveryItem): Boolean =
        _uiState.value.enqueuedIds.contains(item.identityKey)

    fun hasFullPlayback(item: DiscoveryItem): Boolean =
        _uiState.value.fullPlaybackIds.contains(item.identityKey)

    fun hasPreviewPlayback(item: DiscoveryItem): Boolean =
        _uiState.value.previewPlaybackIds.contains(item.identityKey)

    fun isSaved(item: DiscoveryItem): Boolean =
        _uiState.value.savedIds.contains(item.identityKey) || _uiState.value.savedIds.contains(item.providerItemId)

    fun canSave(item: DiscoveryItem): Boolean =
        _uiState.value.saveableIds.contains(item.identityKey)

    fun enqueue(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val capability = getDownloadCapabilityUseCase(item)
                if (capability is DownloadCapability.NotDownloadable) return@launch
                enqueueDownloadUseCase(item)
                _uiState.update { it.copy(enqueuedIds = it.enqueuedIds + item.identityKey) }
            } catch (_: Exception) {}
        }
    }

    /**
     * Saves a discovered track to the Arclune library and adds it to the "Bookmarks" playlist.
     * Persists provider identity and metadata for later playback resolution.
     *
     * This is the library-save path (bookmark semantics), distinct from playlist
     * membership: use [addToPlaylist]/[favoriteTrack] for real playlist/Favorites
     * membership without requiring a download.
     */
    fun saveTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val providerTrack = resolveProviderTrack(item)
                val savedEntityId = savedTrackDataSource.saveTrack(providerTrack)
                val songMediaId = MediaId("saved_$savedEntityId")

                // Find or create "Bookmarks" playlist
                val playlists = try { getPlaylistsUseCase().first() } catch (_: Exception) { emptyList() }
                val bookmarksPlaylist = playlists.find { it.name.equals("Bookmarks", ignoreCase = true) }
                val bookmarksPlaylistId = bookmarksPlaylist?.id ?: createPlaylistUseCase("Bookmarks")

                // Add to playlist via UseCase -> Repository -> PlaylistSongDao
                addSongToPlaylistUseCase(bookmarksPlaylistId, songMediaId)

                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /**
     * Adds a discovered track directly to any user playlist without downloading.
     * The track is persisted (stable `provider + providerTrackId` identity) and the
     * stable `saved_<id>` reference is inserted; duplicates are ignored per the
     * existing playlist semantics.
     */
    fun addToPlaylist(playlistId: Long, item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val providerTrack = resolveProviderTrack(item)
                addProviderTrackToPlaylistUseCase(playlistId, providerTrack)
                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /**
     * Favorites a discovered track without downloading. The track appears in
     * Favorites (streaming-resolvable) regardless of download state.
     */
    fun favoriteTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val providerTrack = resolveProviderTrack(item)
                favoriteProviderTrackUseCase(providerTrack)
                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /**
     * Creates a new playlist and adds the discovered track to it without downloading.
     */
    fun createPlaylistAndAdd(name: String, item: DiscoveryItem) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = createPlaylistUseCase(trimmed)
                val providerTrack = resolveProviderTrack(item)
                addProviderTrackToPlaylistUseCase(newId, providerTrack)
                markSaved(item)
            } catch (_: Exception) {}
        }
    }

    /** Resolves a [DiscoveryItem] to a full [ProviderTrack], preferring the live provider. */
    private suspend fun resolveProviderTrack(item: DiscoveryItem): ProviderTrack {
        val provider = providers.find { it.providerId.equals(item.provider, ignoreCase = true) }
        return if (provider != null) {
            val trackResult = try { provider.getTrack(item.providerItemId) } catch (_: Exception) { null }
            (trackResult as? Result.Success)?.data ?: buildFallbackProviderTrack(item)
        } else {
            buildFallbackProviderTrack(item)
        }
    }

    private fun markSaved(item: DiscoveryItem) {
        _uiState.update { it.copy(savedIds = it.savedIds + item.identityKey + item.providerItemId) }
    }

    /**
     * Removes a saved track from the Arclune library and "Bookmarks" playlist.
     */
    fun removeSavedTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val entity = savedTrackDataSource.getSavedEntity(item.provider, item.providerItemId)
                val playlists = try { getPlaylistsUseCase().first() } catch (_: Exception) { emptyList() }
                val bookmarksPlaylist = playlists.find { it.name.equals("Bookmarks", ignoreCase = true) }
                if (bookmarksPlaylist != null) {
                    if (entity != null) {
                        removeSongFromPlaylistUseCase(bookmarksPlaylist.id, MediaId("saved_${entity.id}"))
                    }
                    removeSongFromPlaylistUseCase(bookmarksPlaylist.id, MediaId(item.identityKey))
                    removeSongFromPlaylistUseCase(bookmarksPlaylist.id, MediaId(item.providerItemId))
                }
                savedTrackDataSource.removeTrack(item.provider, item.providerItemId)
                _uiState.update { it.copy(savedIds = it.savedIds - item.identityKey - item.providerItemId) }
            } catch (_: Exception) {}
        }
    }

    private fun buildFallbackProviderTrack(item: DiscoveryItem): ProviderTrack =
        ProviderTrack(
            providerId = item.provider,
            providerTrackId = item.providerItemId,
            title = item.title,
            artist = item.artist,
            album = item.album,
            artworkUrl = item.artworkUrl,
            durationMs = item.durationMs,
            previewUrl = item.previewUrl,
            licenseUrl = item.licenseUrl,
            extra = item.extra,
            streamUri = item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"] ?: item.previewUrl
        )

    /**
     * Toggles preview playback for [item].
     *
     * - If [item] is already previewing → stops playback and clears preview state.
     * - Otherwise → creates a transient [Song] from the 30-second iTunes preview URL
     *   and plays it through the existing [PlaybackController].
     *
     * The preview Song uses [SongSource.PREVIEW] and is NEVER inserted into MediaStore,
     * Room, or the user's personal library. It plays transiently as a catalog preview.
     */
    fun togglePreview(item: DiscoveryItem) {
        val previewUrl = item.previewUrl ?: return
        val key = item.identityKey
        val currentlyPreviewing = _uiState.value.previewingId

        if (currentlyPreviewing == key) {
            stopPreview()
            return
        }

        playbackRequestId++
        val requestId = playbackRequestId
        playbackJob?.cancel()

        // Build a transient preview Song using the iTunes 30s preview URL
        val previewSong = Song(
            id = MediaId("preview:${item.provider.lowercase()}:${item.providerItemId}"),
            title = item.title,
            artist = item.artist,
            album = item.album ?: "",
            durationMs = item.durationMs.takeIf { it > 0 } ?: 30_000L,
            source = SongSource.PREVIEW,
            uri = uriParser(previewUrl),
            artworkUri = item.artworkUrl?.let { uriParser(it) }
        )

        _uiState.update { it.copy(previewingId = key) }

        playbackJob = viewModelScope.launch {
            try {
                if (requestId != playbackRequestId) return@launch
                playbackController.play(previewSong)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (requestId == playbackRequestId) {
                    _uiState.update { it.copy(previewingId = null) }
                }
            }
        }
    }

    /**
     * Plays full playback for [item] if [PlaybackCapability.FullPlayback] is available.
     * Uses the authorized full-track stream URL from the capability.
     */
    fun playFull(item: DiscoveryItem) {
        playbackRequestId++
        val requestId = playbackRequestId
        playbackJob?.cancel()

        playbackJob = viewModelScope.launch {
            try {
                val capability = getPlaybackCapabilityUseCase(item)
                if (requestId != playbackRequestId) return@launch

                if (capability is PlaybackCapability.FullPlayback) {
                    val fullSong = Song(
                        id = MediaId("full:${item.provider.lowercase()}:${item.providerItemId}"),
                        title = item.title,
                        artist = item.artist,
                        album = item.album ?: "",
                        durationMs = item.durationMs.takeIf { it > 0 } ?: 0L,
                        source = SongSource.ARCLUNE_DOWNLOAD,
                        uri = uriParser(capability.streamUrl),
                        artworkUri = item.artworkUrl?.let { uriParser(it) },
                        providerId = item.provider,
                        providerTrackId = item.providerItemId
                    )

                    playbackController.play(fullSong)
                    _uiState.update { it.copy(errorMessage = null, previewingId = null) }
                } else if (capability is PlaybackCapability.PreviewOnly || item.previewUrl != null) {
                    togglePreview(item)
                } else {
                    // Track is not playable: never silently play a neighboring song!
                    _uiState.update {
                        it.copy(errorMessage = "Track \"${item.title}\" is currently unavailable for playback.")
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (requestId == playbackRequestId) {
                    _uiState.update {
                        it.copy(errorMessage = "Unable to resolve stream for \"${item.title}\".")
                    }
                }
            }
        }
    }

    /**
     * Stops any active preview. Safe to call even when no preview is active.
     * Should be called when leaving the Discover screen to avoid leaving a
     * stale preview in the playback queue.
     */
    fun stopPreview() {
        playbackJob?.cancel()
        if (_uiState.value.previewingId != null) {
            playbackController.pause()
            _uiState.update { it.copy(previewingId = null) }
        }
    }

    override fun onCleared() {
        stopPreview()
        super.onCleared()
    }
}
