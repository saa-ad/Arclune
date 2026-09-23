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
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.data.sources.SavedProviderTrackDataSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

data class DiscoverUiState(
    val query: String = "",
    val items: List<DiscoveryItem> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val isOffline: Boolean = false,
    val hasSearched: Boolean = false,
    val downloadableIds: Set<String> = emptySet(),
    val enqueuedIds: Set<String> = emptySet(),
    /** ID of the item currently being previewed, or null if none. */
    val previewingId: String? = null,
    /** IDs of items that support full playback (not just preview). */
    val fullPlaybackIds: Set<String> = emptySet(),
    /** IDs of items that support preview playback. */
    val previewPlaybackIds: Set<String> = emptySet(),
    /** IDs of items that can be persisted as library entries (provider is registered). */
    val saveableIds: Set<String> = emptySet(),
    /** IDs of items that are saved to the Arclune library. */
    val savedIds: Set<String> = emptySet(),
) {
    val isInitial: Boolean get() = !hasSearched && !isLoading && errorMessage == null
    val isEmpty: Boolean get() = hasSearched && !isLoading && items.isEmpty() && errorMessage == null
    val isSuccess: Boolean get() = hasSearched && !isLoading && items.isNotEmpty() && errorMessage == null
}

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val searchDiscoveryUseCase: SearchDiscoveryUseCase,
    private val getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
    private val getPlaybackCapabilityUseCase: GetPlaybackCapabilityUseCase,
    private val enqueueDownloadUseCase: EnqueueDownloadUseCase,
    private val playbackController: PlaybackController,
    private val savedTrackDataSource: SavedProviderTrackDataSource,
    private val providers: List<@JvmSuppressWildcards MusicProvider>
) : ViewModel() {

    // Test hook for URI parsing in JVM unit tests where android.net.Uri is mocked
    internal var uriParser: (String) -> Uri = { Uri.parse(it) }

    private val _uiState = MutableStateFlow(DiscoverUiState())
    val uiState: StateFlow<DiscoverUiState> = _uiState.asStateFlow()

    private var searchJob: Job? = null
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
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            items = items,
                            errorMessage = null,
                            isOffline = false
                        )
                    }
                    // Compute download capabilities for each item (authorized vs not)
                    launch {
                        val downloadable = mutableSetOf<String>()
                        val fullPlayback = mutableSetOf<String>()
                        val previewPlayback = mutableSetOf<String>()
                        val saveable = mutableSetOf<String>()
                        val saved = mutableSetOf<String>()
                        for (item in items) {
                            // Save is only offered when a registered provider can actually persist
                            // this item as a library track (see saveTrack).
                            if (providers.any { it.providerId == item.provider }) {
                                saveable.add(item.providerItemId)
                            }
                            try {
                                val cap = getDownloadCapabilityUseCase(item)
                                if (cap is DownloadCapability.Downloadable) {
                                    downloadable.add(item.providerItemId)
                                }
                            } catch (_: Exception) {}
                            try {
                                val playbackCap = getPlaybackCapabilityUseCase(item)
                                when (playbackCap) {
                                    is PlaybackCapability.FullPlayback -> fullPlayback.add(item.providerItemId)
                                    is PlaybackCapability.PreviewOnly -> previewPlayback.add(item.providerItemId)
                                    else -> Unit
                                }
                            } catch (_: Exception) {}
                            try {
                                val isSaved = savedTrackDataSource.isSaved(item.provider, item.providerItemId)
                                if (isSaved) saved.add(item.providerItemId)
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
        _uiState.update { DiscoverUiState(query = "") }
    }

    fun retry() {
        search(currentQuery)
    }

    fun isDownloadable(item: DiscoveryItem): Boolean =
        _uiState.value.downloadableIds.contains(item.providerItemId)

    fun isEnqueued(item: DiscoveryItem): Boolean =
        _uiState.value.enqueuedIds.contains(item.providerItemId)

    fun hasFullPlayback(item: DiscoveryItem): Boolean =
        _uiState.value.fullPlaybackIds.contains(item.providerItemId)

    fun hasPreviewPlayback(item: DiscoveryItem): Boolean =
        _uiState.value.previewPlaybackIds.contains(item.providerItemId)

    fun isSaved(item: DiscoveryItem): Boolean =
        _uiState.value.savedIds.contains(item.providerItemId)

    fun canSave(item: DiscoveryItem): Boolean =
        _uiState.value.saveableIds.contains(item.providerItemId)

    fun enqueue(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                val capability = getDownloadCapabilityUseCase(item)
                if (capability is DownloadCapability.NotDownloadable) return@launch
                enqueueDownloadUseCase(item)
                _uiState.update { it.copy(enqueuedIds = it.enqueuedIds + item.providerItemId) }
            } catch (_: Exception) {}
        }
    }

    /**
     * Saves a discovered track to the Arclune library.
     * Persists provider identity and metadata for later playback resolution.
     */
    fun saveTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                // Find the provider and get the full ProviderTrack
                val provider = providers.find { it.providerId == item.provider }
                provider?.let { provider ->
                    val trackResult = provider.getTrack(item.providerItemId)
                    when (trackResult) {
                        is Result.Success -> {
                            trackResult.data?.let { providerTrack ->
                                savedTrackDataSource.saveTrack(providerTrack)
                                _uiState.update { it.copy(savedIds = it.savedIds + item.providerItemId) }
                            }
                        }
                        is Result.Error -> Unit
                        is Result.Loading -> Unit
                    }
                }
            } catch (_: Exception) {}
        }
    }

    /**
     * Removes a saved track from the Arclune library.
     */
    fun removeSavedTrack(item: DiscoveryItem) {
        viewModelScope.launch {
            try {
                savedTrackDataSource.removeTrack(item.provider, item.providerItemId)
                _uiState.update { it.copy(savedIds = it.savedIds - item.providerItemId) }
            } catch (_: Exception) {}
        }
    }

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
        val currentlyPreviewing = _uiState.value.previewingId

        if (currentlyPreviewing == item.providerItemId) {
            stopPreview()
            return
        }

        // Build a transient preview Song using the iTunes 30s preview URL
        val previewSong = Song(
            id = MediaId("preview:${item.providerItemId}"),
            title = item.title,
            artist = item.artist,
            album = item.album ?: "",
            durationMs = item.durationMs.takeIf { it > 0 } ?: 30_000L,
            source = SongSource.PREVIEW,
            uri = uriParser(previewUrl),
            artworkUri = item.artworkUrl?.let { uriParser(it) }
        )

        _uiState.update { it.copy(previewingId = item.providerItemId) }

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
                    id = MediaId("full:${item.providerItemId}"),
                    title = item.title,
                    artist = item.artist,
                    album = item.album ?: "",
                    durationMs = item.durationMs.takeIf { it > 0 } ?: 0L,
                    source = SongSource.ARCLUNE_DOWNLOAD, // Treat as download-like for full playback
                    uri = uriParser(capability.streamUrl),
                    artworkUri = item.artworkUrl?.let { uriParser(it) }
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
