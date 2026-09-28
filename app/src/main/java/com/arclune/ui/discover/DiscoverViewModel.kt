package com.arclune.ui.discover

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.data.discovery.MP3_PM_ONLY_TEST_MODE
import com.arclune.data.sources.SavedProviderTrackDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

/**
 * Provider filter for the Discover catalog.
 *
 * The canonical provider IDs (`jamendo`, `itunes`, ...) remain the source of truth for
 * matching: [providerId] reuses those exact values. Items are matched
 * case-insensitively to tolerate legacy casing in stored items (e.g. "iTunes").
 *
 * The list of filters is built dynamically from the registered [MusicProvider]s plus
 * the legacy iTunes catalog (see [DiscoverViewModel.providerFilters]).
 */
data class DiscoverProviderFilter(
    val label: String,
    val providerId: String? = null
) {
    fun matches(item: DiscoveryItem): Boolean {
        if (providerId == null) return true
        if (item.provider.equals(providerId, ignoreCase = true)) return true
        val alternates = item.extra["alternateProviders"] ?: return false
        return alternates.split(",").any { it.trim().equals(providerId, ignoreCase = true) }
    }

    companion object {
        val ALL = DiscoverProviderFilter(label = "All Providers")
        val JAMENDO = DiscoverProviderFilter(label = "Jamendo", providerId = "jamendo")
        val ITUNES = DiscoverProviderFilter(label = "iTunes", providerId = "itunes")
    }
}

data class DiscoverUiState(
    val query: String = "",
    /** Full composite search result. The provider filter is applied for display. */
    val items: List<DiscoveryItem> = emptyList(),
    val selectedProvider: DiscoverProviderFilter = DiscoverProviderFilter.ALL,
    val isLoading: Boolean = false,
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
    /** Items after applying [selectedProvider]. */
    val visibleItems: List<DiscoveryItem>
        get() = if (selectedProvider.providerId == null) items
            else items.filter(selectedProvider::matches)

    val isInitial: Boolean get() = !hasSearched && !isLoading && errorMessage == null
    val isEmpty: Boolean get() = hasSearched && !isLoading && visibleItems.isEmpty() && errorMessage == null
    val isSuccess: Boolean get() = hasSearched && !isLoading && visibleItems.isNotEmpty() && errorMessage == null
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
    private val createPlaylistUseCase: CreatePlaylistUseCase
) : ViewModel() {

    // Backward-compatible secondary constructor for existing tests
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
        CreatePlaylistUseCase(NoOpMusicRepository)
    )

    // Test hook for URI parsing in JVM unit tests where android.net.Uri is mocked
    internal var uriParser: (String) -> Uri = { Uri.parse(it) }

    /**
     * Data-driven provider filters: "All Providers", one entry per registered
     * [MusicProvider], and the legacy iTunes catalog. Built once from the injected
     * provider list so the UI never hardcodes provider names.
     * When [MP3_PM_ONLY_TEST_MODE] is true, exposes exclusively MP3.pm.
     */
    val providerFilters: List<DiscoverProviderFilter> = buildList {
        if (!MP3_PM_ONLY_TEST_MODE) {
            add(DiscoverProviderFilter.ALL)
        }
        addAll(
            providers.map {
                DiscoverProviderFilter(
                    label = it.providerName ?: it.providerId,
                    providerId = it.providerId
                )
            }
        )
        if (!MP3_PM_ONLY_TEST_MODE) {
            add(DiscoverProviderFilter.ITUNES)
        }
    }.distinctBy { it.providerId }

    private val _uiState = MutableStateFlow(
        DiscoverUiState(
            selectedProvider = if (MP3_PM_ONLY_TEST_MODE) {
                providerFilters.firstOrNull() ?: DiscoverProviderFilter(label = "MP3.pm", providerId = "mp3pm")
            } else {
                DiscoverProviderFilter.ALL
            }
        )
    )
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
    private var currentQuery: String = ""

    fun onQueryChange(newQuery: String) {
        _uiState.update { it.copy(query = newQuery, errorMessage = null, isOffline = false) }
        // Do not auto-search on every keystroke; UI will call search() on IME action
    }

    /**
     * Changes the provider filter. No new network requests are made — the filter is
     * applied against the existing composite result set via [DiscoverUiState.visibleItems].
     */
    fun onProviderFilterChange(filter: DiscoverProviderFilter) {
        if (_uiState.value.selectedProvider != filter) {
            _uiState.update { it.copy(selectedProvider = filter) }
        }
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
                    errorMessage = null,
                    isOffline = false,
                    hasSearched = true
                )
            }

            val result = try {
                searchDiscoveryUseCase(trimmed)
            } catch (e: Exception) {
                // Should not happen as use case handles, but keep
                Result.Error(e)
            }

            // Prevent stale result overwrite: only apply if query still matches current
            if (trimmed != currentQuery) return@launch

            when (result) {
                is Result.Success -> {
                    val items = result.data

                    // Eagerly pre-populate capabilities to prevent UI flicker
                    val initialFullPlayback = items.filter { item ->
                        val stream = item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]
                        val caps = item.extra["capabilities"]?.split(",") ?: emptyList()
                        !stream.isNullOrBlank() ||
                                caps.contains("STREAM") ||
                                item.provider.equals("jiosaavn", ignoreCase = true) ||
                                item.provider.equals("jamendo", ignoreCase = true) ||
                                item.provider.equals("mp3pm", ignoreCase = true)
                    }.map { it.identityKey }.toSet()

                    val initialDownloadable = items.filter { item ->
                        val caps = item.extra["capabilities"]?.split(",") ?: emptyList()
                        caps.contains("STREAM") ||
                                item.provider.equals("jiosaavn", ignoreCase = true) ||
                                item.provider.equals("jamendo", ignoreCase = true) ||
                                item.provider.equals("mp3pm", ignoreCase = true)
                    }.map { it.identityKey }.toSet()

                    val initialPreviewPlayback = items.filter { item ->
                        item.provider.equals("itunes", ignoreCase = true) && item.previewUrl != null
                    }.map { it.identityKey }.toSet()

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            items = items,
                            errorMessage = null,
                            isOffline = false,
                            fullPlaybackIds = initialFullPlayback,
                            previewPlaybackIds = initialPreviewPlayback,
                            downloadableIds = initialDownloadable
                        )
                    }
                    // Compute download capabilities for each item (authorized vs not)
                    launch {
                        val downloadable = initialDownloadable.toMutableSet()
                        val fullPlayback = initialFullPlayback.toMutableSet()
                        val previewPlayback = initialPreviewPlayback.toMutableSet()
                        val saveable = mutableSetOf<String>()
                        val saved = mutableSetOf<String>()
                        for (item in items) {
                            val key = item.identityKey
                            // Save is only offered when a registered provider can actually persist
                            // this item as a library track (see saveTrack).
                            if (providers.any { it.providerId == item.provider }) {
                                saveable.add(key)
                            }
                            try {
                                val cap = getDownloadCapabilityUseCase(item)
                                if (cap is DownloadCapability.Downloadable) {
                                    downloadable.add(key)
                                }
                            } catch (_: Exception) {}
                            try {
                                val playbackCap = getPlaybackCapabilityUseCase(item)
                                when (playbackCap) {
                                    is PlaybackCapability.FullPlayback -> {
                                        fullPlayback.add(key)
                                        previewPlayback.remove(key)
                                    }
                                    is PlaybackCapability.PreviewOnly -> {
                                        if (!fullPlayback.contains(key)) {
                                            previewPlayback.add(key)
                                        }
                                    }
                                    else -> Unit
                                }
                            } catch (_: Exception) {}
                            try {
                                val isSaved = savedTrackDataSource.isSaved(item.provider, item.providerItemId)
                                if (isSaved) saved.add(key)
                            } catch (_: Exception) {}
                        }
                        _uiState.update { it.copy(
                            downloadableIds = downloadable,
                            fullPlaybackIds = fullPlayback,
                            previewPlaybackIds = previewPlayback,
                            saveableIds = saveable,
                            savedIds = saved
                        ) }
                    }
                }
                is Result.Error -> {
                    val isOffline = result.exception is IOException
                    val msg = when {
                        isOffline -> "No internet connection. Local library remains available."
                        result.message?.contains("timeout", ignoreCase = true) == true -> "Request timed out. Please try again."
                        result.exception.message?.isNotBlank() == true -> result.exception.message
                        else -> "Something went wrong. Please try again."
                    }
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            items = emptyList(),
                            errorMessage = msg,
                            isOffline = isOffline
                        )
                    }
                }
                is Result.Loading -> Unit // not used
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        currentQuery = ""
        stopPreview()
        _uiState.update {
            DiscoverUiState(query = "", selectedProvider = it.selectedProvider)
        }
    }

    fun retry() {
        search(currentQuery)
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
     */
    fun saveTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                // Find the provider and get the full ProviderTrack or build from item
                val provider = providers.find { it.providerId.equals(item.provider, ignoreCase = true) }
                val providerTrack = if (provider != null) {
                    val trackResult = try { provider.getTrack(item.providerItemId) } catch (_: Exception) { null }
                    (trackResult as? Result.Success)?.data ?: buildFallbackProviderTrack(item)
                } else {
                    buildFallbackProviderTrack(item)
                }

                val savedEntityId = savedTrackDataSource.saveTrack(providerTrack)
                val songMediaId = MediaId("saved_$savedEntityId")

                // Find or create "Bookmarks" playlist
                val playlists = try { getPlaylistsUseCase().first() } catch (_: Exception) { emptyList() }
                val bookmarksPlaylist = playlists.find { it.name.equals("Bookmarks", ignoreCase = true) }
                val bookmarksPlaylistId = bookmarksPlaylist?.id ?: createPlaylistUseCase("Bookmarks")

                // Add to playlist via UseCase -> Repository -> PlaylistSongDao
                addSongToPlaylistUseCase(bookmarksPlaylistId, songMediaId)

                _uiState.update { it.copy(savedIds = it.savedIds + item.identityKey + item.providerItemId) }
            } catch (_: Exception) {}
        }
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

        // Build a transient preview Song using the iTunes 30s preview URL
        val previewSong = Song(
            id = MediaId("preview:${item.provider}:${item.providerItemId}"),
            title = item.title,
            artist = item.artist,
            album = item.album ?: "",
            durationMs = item.durationMs.takeIf { it > 0 } ?: 30_000L,
            source = SongSource.PREVIEW,
            uri = uriParser(previewUrl),
            artworkUri = item.artworkUrl?.let { uriParser(it) }
        )

        _uiState.update { it.copy(previewingId = key) }

        viewModelScope.launch {
            try {
                playbackController.play(previewSong)
            } catch (_: Exception) {
                _uiState.update { it.copy(previewingId = null) }
            }
        }
    }

    /**
     * Plays full playback for [item] if [PlaybackCapability.FullPlayback] is available.
     * Uses the authorized full-track stream URL from the capability.
     */
    fun playFull(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val capability = getPlaybackCapabilityUseCase(item)
                if (capability !is PlaybackCapability.FullPlayback) return@launch

                val fullSong = Song(
                    id = MediaId("full:${item.provider}:${item.providerItemId}"),
                    title = item.title,
                    artist = item.artist,
                    album = item.album ?: "",
                    durationMs = item.durationMs.takeIf { it > 0 } ?: 0L,
                    source = SongSource.ARCLUNE_DOWNLOAD, // Treat as download-like for full playback
                    uri = uriParser(capability.streamUrl),
                    artworkUri = item.artworkUrl?.let { uriParser(it) },
                    providerId = item.provider,
                    providerTrackId = item.providerItemId
                )

                playbackController.play(fullSong)
            } catch (_: Exception) {}
        }
    }

    /**
     * Stops any active preview. Safe to call even when no preview is active.
     * Should be called when leaving the Discover screen to avoid leaving a
     * stale preview in the playback queue.
     */
    fun stopPreview() {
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
