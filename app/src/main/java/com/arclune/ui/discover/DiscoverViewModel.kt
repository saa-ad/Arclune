package com.arclune.ui.discover

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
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
    val previewingId: String? = null
) {
    val isInitial: Boolean get() = !hasSearched && !isLoading && errorMessage == null
    val isEmpty: Boolean get() = hasSearched && !isLoading && items.isEmpty() && errorMessage == null
    val isSuccess: Boolean get() = hasSearched && !isLoading && items.isNotEmpty() && errorMessage == null
}

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val searchDiscoveryUseCase: SearchDiscoveryUseCase,
    private val getDownloadCapabilityUseCase: GetDownloadCapabilityUseCase,
    private val enqueueDownloadUseCase: EnqueueDownloadUseCase,
    private val playbackController: PlaybackController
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
                        for (item in items) {
                            try {
                                val cap = getDownloadCapabilityUseCase(item)
                                if (cap is DownloadCapability.Downloadable) {
                                    downloadable.add(item.providerItemId)
                                }
                            } catch (_: Exception) {}
                        }
                        _uiState.update { it.copy(downloadableIds = downloadable) }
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
