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

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val getSongsUseCase: GetSongsUseCase,
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val localMusicSource: LocalMusicSource,
    val permissionManager: PermissionManager,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    fun playSong(song: Song) {
        viewModelScope.launch {
            val songs = (uiState.value.contentState as? LibraryContentState.Loaded)?.songs ?: listOf(song)
            playSongUseCase(song, songs)
        }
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

    fun loadMusic(forceRefresh: Boolean = false) {
        viewModelScope.launch {
            if (forceRefresh) {
                _uiState.update { it.copy(isRefreshing = true) }
                localMusicSource.clearCache()
            } else if (_uiState.value.contentState !is LibraryContentState.Loaded) {
                _uiState.update { it.copy(contentState = LibraryContentState.Loading) }
            }

            try {
                val songs = getSongsUseCase().first()
                val albums = LocalMusicSource.deriveAlbums(songs)
                val artists = LocalMusicSource.deriveArtists(songs)
                val playlists = getPlaylistsUseCase().first()

                if (songs.isEmpty()) {
                    _uiState.update {
                        it.copy(
                            contentState = LibraryContentState.Empty,
                            isRefreshing = false
                        )
                    }
                } else {
                    val sortedSongs = sortSongs(songs, _uiState.value.sortOption)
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
            } catch (e: SecurityException) {
                _uiState.update {
                    it.copy(
                        contentState = LibraryContentState.PermissionDenied,
                        isRefreshing = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        contentState = LibraryContentState.Error(
                            e.localizedMessage ?: "Failed to load audio library"
                        ),
                        isRefreshing = false
                    )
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
