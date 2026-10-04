package com.arclune.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

import com.arclune.core.model.MediaId
import com.arclune.domain.model.Download
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.ui.downloads.SongDownloadHelper
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val getSongsUseCase: GetSongsUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val localMusicSource: LocalMusicSource,
    val permissionManager: PermissionManager,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeDownloadUseCase: RemoveDownloadUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val songDownloadHelper: SongDownloadHelper,
    private val musicRepository: MusicRepository
) : ViewModel() {

    val favoriteSongIds: StateFlow<Set<MediaId>> = musicRepository.getFavoriteSongIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    /**
     * Top interacted playlists (local playback history only). At most 3;
     * empty until the user actually plays playlist tracks.
     */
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

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    fun playSong(song: Song) {
        viewModelScope.launch {
            val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs ?: listOf(song)
            playSongUseCase(song, songs)
        }
    }

    fun toggleFavorite(songId: MediaId) {
        viewModelScope.launch {
            try {
                toggleFavoriteUseCase(songId)
            } catch (_: Exception) {}
        }
    }

    fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        viewModelScope.launch {
            try {
                addSongToPlaylistUseCase(playlistId, songId)
            } catch (_: Exception) {}
        }
    }

    fun createPlaylistAndAddSong(name: String, songId: MediaId) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                val newId = createPlaylistUseCase(trimmed)
                addSongToPlaylistUseCase(newId, songId)
                loadMusic(forceRefresh = false)
            } catch (_: Exception) {}
        }
    }

    /**
     * Standalone playlist creation (existing database path).
     * The playlist list refreshes through the existing load flow,
     * so counts and the detail destination update in real time.
     */
    fun createPlaylist(name: String) {
        val trimmed = name.trim()
        if (trimmed.isBlank()) return
        viewModelScope.launch {
            try {
                createPlaylistUseCase(trimmed)
                loadMusic(forceRefresh = false)
            } catch (_: Exception) {}
        }
    }

    fun deleteLocalSong(song: Song) {
        viewModelScope.launch {
            try {
                musicRepository.deleteLocalSong(song)
                refresh()
            } catch (e: Exception) {
                android.util.Log.e("LibraryViewModel", "Error deleting local song: ${song.title}", e)
            }
        }
    }

    fun deleteDownloadedSong(song: Song) {
        deleteLocalSong(song)
    }

    init {
        checkPermissionAndLoad()
    }

    fun checkPermissionAndLoad() {
        if (permissionManager.hasAudioPermission()) {
            loadMusic()
        } else {
            _uiState.update { it.copy(contentState = LibraryContentState.PermissionRequired) }
        }
    }

    fun onPermissionResult(granted: Boolean) {
        if (granted) {
            loadMusic(forceRefresh = true)
        } else {
            _uiState.update { it.copy(contentState = LibraryContentState.PermissionDenied) }
        }
    }

    private var libraryJob: kotlinx.coroutines.Job? = null

    fun loadMusic(forceRefresh: Boolean = false) {
        if (forceRefresh) {
            _uiState.update { it.copy(isRefreshing = true) }
            localMusicSource.clearCache()
        } else if (_uiState.value.contentState !is LibraryContentState.Loaded) {
            _uiState.update { it.copy(contentState = LibraryContentState.Loading) }
        }

        if (libraryJob?.isActive == true && !forceRefresh) {
            return
        }

        libraryJob?.cancel()
        libraryJob = viewModelScope.launch {
            try {
                kotlinx.coroutines.flow.combine(
                    getSongsUseCase(),
                    getPlaylistsUseCase()
                ) { songs, playlists ->
                    songs to playlists
                }.collect { (songs, playlists) ->
                    // Phase 1.1: groupBy + multi-sort over the full library per
                    // emission. CPU-bound (HomeViewModel already does this on
                    // IO); keep it off Main, publish the result back on Main.
                    val sortOption = _uiState.value.sortOption
                    val derived = withContext(Dispatchers.Default) {
                        Triple(
                            LocalMusicSource.deriveAlbums(songs),
                            LocalMusicSource.deriveArtists(songs),
                            sortSongs(songs, sortOption)
                        )
                    }
                    val (albums, artists, sortedSongs) = derived

                    if (songs.isEmpty() && playlists.isEmpty()) {
                        _uiState.update {
                            it.copy(
                                contentState = LibraryContentState.Empty,
                                isRefreshing = false
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(
                                contentState = LibraryContentState.Loaded(
                                    songs = sortedSongs,
                                    albums = albums,
                                    artists = artists,
                                    playlists = playlists
                                ),
                                isRefreshing = false
                            )
                        }
                    }
                }
            } catch (e: SecurityException) {
                _uiState.update {
                    it.copy(
                        contentState = LibraryContentState.PermissionDenied,
                        isRefreshing = false
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Superseded load (forceRefresh cancels the prior job): stay
                // silent so the stale job can never clear a newer load's state.
                throw e
            } catch (e: Exception) {
                // Phase 1.5: a failed refresh must not destroy previously valid
                // data. Keep the existing Loaded content and just end the
                // refresh; only surface Error when there is nothing to show.
                _uiState.update { current ->
                    if (current.contentState is LibraryContentState.Loaded) {
                        current.copy(isRefreshing = false)
                    } else {
                        current.copy(
                            contentState = LibraryContentState.Error(
                                e.localizedMessage ?: "Failed to load audio library"
                            ),
                            isRefreshing = false
                        )
                    }
                }
            }
        }
    }

    fun selectTab(tab: LibraryTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun setSortOption(option: SongSortOption) {
        val currentContent = _uiState.value.contentState
        if (currentContent is LibraryContentState.Loaded) {
            val sortedSongs = sortSongs(currentContent.songs, option)
            _uiState.update {
                it.copy(
                    sortOption = option,
                    contentState = currentContent.copy(songs = sortedSongs)
                )
            }
        } else {
            _uiState.update { it.copy(sortOption = option) }
        }
    }

    fun refresh() {
        loadMusic(forceRefresh = true)
    }

    companion object {
        fun sortSongs(songs: List<Song>, sortOption: SongSortOption): List<Song> {
            return when (sortOption) {
                SongSortOption.TITLE -> songs.sortedBy { it.title.lowercase() }
                SongSortOption.ARTIST -> songs.sortedWith(
                    compareBy({ it.artist.lowercase() }, { it.title.lowercase() })
                )
                SongSortOption.ALBUM -> songs.sortedWith(
                    compareBy({ it.album.lowercase() }, { it.trackNumber })
                )
                SongSortOption.DURATION -> songs.sortedByDescending { it.durationMs }
                SongSortOption.DATE_ADDED -> songs.sortedByDescending { it.dateAdded }
            }
        }
    }
}
