package com.arclune.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Download
import com.arclune.domain.model.InteractedPlaylist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.ui.components.selectPlaylistCollageArtworks
import com.arclune.ui.downloads.SongDownloadHelper
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import android.net.Uri

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val getSongsUseCase: GetSongsUseCase,
    private val getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
    private val permissionManager: PermissionManager,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val getMostInteractedPlaylistsUseCase: GetMostInteractedPlaylistsUseCase,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
    private val songDownloadHelper: SongDownloadHelper,
    private val musicRepository: MusicRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState(isLoading = true))
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    private var loadJob: kotlinx.coroutines.Job? = null

    val favoriteSongIds: StateFlow<Set<MediaId>> = musicRepository.getFavoriteSongIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val playlists: StateFlow<List<Playlist>> = getPlaylistsUseCase()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Most interacted playlists (local playback history only, top 3).
     * Empty until the user actually plays playlist tracks — the Home
     * section stays hidden rather than showing fake content.
     */
    val mostInteractedPlaylists: StateFlow<List<InteractedPlaylist>> =
        getMostInteractedPlaylistsUseCase()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    /**
     * Cover collage per featured playlist, scoped to the shelf contents so
     * Home never fans out over the whole playlist library.
     * Phase 1.5: one failing playlist flow must not kill every cover — each
     * inner flow falls back to an empty song list in isolation.
     */
    val playlistCovers: StateFlow<Map<Long, List<Uri>>> =
        mostInteractedPlaylists
            .flatMapLatest { featured ->
                if (featured.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(
                        featured.map { entry ->
                            getPlaylistSongsUseCase(entry.playlist.id)
                                .map { songs ->
                                    entry.playlist.id to selectPlaylistCollageArtworks(songs)
                                }
                                .catch { emit(entry.playlist.id to emptyList()) }
                        }
                    ) { pairs -> pairs.toMap() }
                }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    /**
     * Canonical download records for the context-menu download affordance.
     */
    val songDownloads: StateFlow<List<Download>> = songDownloadHelper.observeDownloads()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun downloadMenuState(song: Song): SongDownloadMenuState =
        songDownloadHelper.menuState(song, songDownloads.value)

    fun downloadSong(song: Song) {
        viewModelScope.launch { songDownloadHelper.download(song) }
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

    fun playSong(song: Song) {
        viewModelScope.launch {
            playSongUseCase(song, _uiState.value.recentlyAddedSongs)
        }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try {
                toggleFavoriteUseCase(songId)
            } catch (_: Exception) {}
        }
    }

    init {
        loadHomeData()
    }

    fun loadHomeData(force: Boolean = false) {
        val hasAudio = permissionManager.hasAudioPermission()
        if (!hasAudio) {
            _uiState.update { it.copy(hasPermission = false, isLoading = false) }
            return
        }

        val hasExistingData = _uiState.value.totalSongs > 0 || _uiState.value.recentlyAddedSongs.isNotEmpty()
        if (!hasExistingData || force) {
            _uiState.update { it.copy(isLoading = true, hasPermission = true) }
        }

        loadJob?.cancel()
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val songs = getSongsUseCase().first()
                val albums = LocalMusicSource.deriveAlbums(songs)
                val artists = LocalMusicSource.deriveArtists(songs)
                val recentlyPlayed = try {
                    getRecentlyPlayedUseCase().first().distinctBy { it.id.value }.take(10)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    emptyList()
                }

                val favIdSet = try {
                    musicRepository.getFavoriteSongIds().first().map { it.value }.toSet()
                } catch (_: Exception) {
                    emptySet()
                }
                val favoriteSongs = songs.filter { it.id.value in favIdSet }.take(10)

                // Made for you: tracks from favorite or recently listened artists not yet in recent history
                val preferredArtists = (favoriteSongs.map { it.artist } + recentlyPlayed.map { it.artist })
                    .filter { it.isNotBlank() && it != "Unknown Artist" }
                    .toSet()
                val recommendations = if (preferredArtists.isNotEmpty()) {
                    val recentIds = recentlyPlayed.map { it.id.value }.toSet()
                    songs.filter { it.artist in preferredArtists && it.id.value !in recentIds }.take(8)
                } else {
                    emptyList()
                }

                val recentlyAdded = songs.sortedByDescending { it.dateAdded }.take(5)
                // Albums stay intentionally compact on Home; the full
                // collection lives one tap away in Library.
                val topAlbums = albums.take(4)
                val topArtists = artists.take(6)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasPermission = true,
                        totalSongs = songs.size,
                        totalAlbums = albums.size,
                        totalArtists = artists.size,
                        recentlyAddedSongs = recentlyAdded,
                        recentlyPlayed = recentlyPlayed,
                        favoriteSongs = favoriteSongs,
                        recommendations = recommendations,
                        albums = topAlbums,
                        artists = topArtists
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }
}
