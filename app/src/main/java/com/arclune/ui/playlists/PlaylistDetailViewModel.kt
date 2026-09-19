package com.arclune.ui.playlists

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistDetailUiState(
    val isLoading: Boolean = true,
    val songs: List<Song> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
    private val playSongUseCase: PlaySongUseCase,
    private val getSongsUseCase: GetSongsUseCase
) : ViewModel() {

    private val playlistId: Long = savedStateHandle.get<Long>("playlistId") ?: 0L

    private val _uiState = MutableStateFlow(PlaylistDetailUiState())
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()

    init {
        observeSongs()
        loadAllSongs()
    }

    private fun loadAllSongs() {
        viewModelScope.launch {
            try {
                val songs = getSongsUseCase().first()
                _allSongs.value = songs
            } catch (_: Exception) {}
        }
    }

    private fun observeSongs() {
        viewModelScope.launch {
            getPlaylistSongsUseCase(playlistId)
                .catch { e -> _uiState.update { it.copy(isLoading = false, error = e.message) } }
                .collect { songs ->
                    _uiState.update { it.copy(isLoading = false, songs = songs, error = null) }
                }
        }
    }

    fun addSong(songId: MediaId) {
        viewModelScope.launch {
            try { addSongToPlaylistUseCase(playlistId, songId) } catch (_: Exception) {}
        }
    }

    fun removeSong(songId: MediaId) {
        viewModelScope.launch {
            try { removeSongFromPlaylistUseCase(playlistId, songId) } catch (_: Exception) {}
        }
    }

    fun playSong(song: Song) {
        viewModelScope.launch {
            val list = _uiState.value.songs
            try { playSongUseCase(song, list) } catch (_: Exception) {}
        }
    }

    fun playAll() {
        val songs = _uiState.value.songs
        if (songs.isNotEmpty()) playSong(songs.first())
    }
}
