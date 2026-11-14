package com.arclune.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.ui.downloads.SongDownloadHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query: String = "",
    val results: List<Song> = emptyList(), // "On This Device" local tracks
    val onlineResults: List<DiscoveryItem> = emptyList(), // "Online Catalog" remote tracks
    val isSearching: Boolean = false,
    val isSearchingOnline: Boolean = false
)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val searchSongsUseCase: SearchSongsUseCase,
    private val searchDiscoveryUseCase: SearchDiscoveryUseCase,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val songDownloadHelper: SongDownloadHelper,
    private val musicRepository: MusicRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(SearchUiState())
    val uiState: StateFlow<SearchUiState> = _uiState.asStateFlow()

    val favoriteSongIds: StateFlow<Set<MediaId>> = musicRepository.getFavoriteSongIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    /**
     * User playlists for the shared Add-to-Playlist chooser. Favorites is always
     * offered by the chooser as the permanent system entry, so streamed-only and
     * downloaded results can be filed without creating a playlist first.
     */
    val playlists: StateFlow<List<Playlist>> = getPlaylistsUseCase()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Canonical download records for the context-menu download affordance.
     * The menu row flips Ready/Busy/Done reactively as downloads progress.
     */
    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun downloadSong(song: Song) {
        viewModelScope.launch { songDownloadHelper.download(song) }
    }

    fun playSong(song: Song) {
        viewModelScope.launch {
            playSongUseCase(song, _uiState.value.results)
        }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try { toggleFavoriteUseCase(songId) } catch (_: Exception) {}
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        viewModelScope.launch {
            try { addSongToPlaylistUseCase(playlistId, songId) } catch (_: Exception) {}
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: MediaId) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = createPlaylistUseCase(trimmed)
                addSongToPlaylistUseCase(newId, songId)
            } catch (_: Exception) {}
        }
    }

    private var searchJob: Job? = null
    private var searchGeneration = 0L

    fun updateQuery(newQuery: String) {
        _uiState.update { it.copy(query = newQuery) }

        searchGeneration += 1
        val generation = searchGeneration
        searchJob?.cancel()

        if (newQuery.isBlank()) {
            _uiState.update {
                it.copy(
                    results = emptyList(),
                    onlineResults = emptyList(),
                    isSearching = false,
                    isSearchingOnline = false
                )
            }
            return
        }

        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, isSearchingOnline = true) }
            delay(300L) // 300ms debounce
            if (generation != searchGeneration) return@launch

            // 1. Instant local search
            try {
                val local = searchSongsUseCase(newQuery).first()
                if (generation != searchGeneration) return@launch
                _uiState.update { it.copy(results = local, isSearching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation != searchGeneration) return@launch
                _uiState.update { it.copy(results = emptyList(), isSearching = false) }
            }

            // 2. Progressive online catalog search
            try {
                val onlineRes = searchDiscoveryUseCase(newQuery)
                if (generation != searchGeneration) return@launch
                val onlineItems = when (onlineRes) {
                    is com.arclune.core.common.Result.Success -> onlineRes.data
                    else -> emptyList()
                }
                _uiState.update { it.copy(onlineResults = onlineItems, isSearchingOnline = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (generation != searchGeneration) return@launch
                _uiState.update { it.copy(onlineResults = emptyList(), isSearchingOnline = false) }
            }
        }
    }

    fun playDiscoveryItem(item: DiscoveryItem) {
        viewModelScope.launch {
            val song = Song(
                id = MediaId("online:${item.provider.lowercase()}:${item.providerItemId}"),
                title = item.title,
                artist = item.artist,
                album = item.album.orEmpty(),
                durationMs = item.durationMs.coerceAtLeast(0L),
                source = SongSource.ARCLUNE_DOWNLOAD,
                uri = android.net.Uri.EMPTY,
                artworkUri = item.artworkUrl?.let { android.net.Uri.parse(it) },
                providerId = item.provider,
                providerTrackId = item.providerItemId
            )
            playSongUseCase(song, listOf(song))
        }
    }

    fun downloadDiscoveryItem(item: DiscoveryItem) {
        viewModelScope.launch {
            val song = Song(
                id = MediaId("online:${item.provider.lowercase()}:${item.providerItemId}"),
                title = item.title,
                artist = item.artist,
                album = item.album.orEmpty(),
                durationMs = item.durationMs.coerceAtLeast(0L),
                source = SongSource.ARCLUNE_DOWNLOAD,
                uri = android.net.Uri.EMPTY,
                artworkUri = item.artworkUrl?.let { android.net.Uri.parse(it) },
                providerId = item.provider,
                providerTrackId = item.providerItemId
            )
            songDownloadHelper.download(song)
        }
    }

    fun clearQuery() {
        updateQuery("")
    }
}
