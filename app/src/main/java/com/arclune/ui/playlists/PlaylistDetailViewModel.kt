package com.arclune.ui.playlists

import android.content.Context
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.playback.PlaybackController
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject

data class PlaylistDetailUiState(
    val isLoading: Boolean = true,
    val playlist: Playlist? = null,
    val songs: List<Song> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class PlaylistDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext private val context: Context,
    private val getPlaylistSongsUseCase: GetPlaylistSongsUseCase,
    private val addSongToPlaylistUseCase: AddSongToPlaylistUseCase,
    private val removeSongFromPlaylistUseCase: RemoveSongFromPlaylistUseCase,
    private val playSongUseCase: PlaySongUseCase,
    private val getSongsUseCase: GetSongsUseCase,
    private val playbackController: PlaybackController,
    private val musicRepository: MusicRepository
) : ViewModel() {

    private val playlistId: Long = savedStateHandle.get<Long>("playlistId") ?: 0L

    private val _uiState = MutableStateFlow(PlaylistDetailUiState())
    val uiState: StateFlow<PlaylistDetailUiState> = _uiState.asStateFlow()

    private val _allSongs = MutableStateFlow<List<Song>>(emptyList())
    val allSongs: StateFlow<List<Song>> = _allSongs.asStateFlow()

    init {
        observePlaylist()
        observeSongs()
        loadAllSongs()
    }

    private fun observePlaylist() {
        viewModelScope.launch {
            musicRepository.getPlaylists()
                .catch { }
                .collect { playlists ->
                    val pl = playlists.find { it.id == playlistId }
                    _uiState.update { it.copy(playlist = pl) }
                }
        }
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

    fun shufflePlay() {
        val songs = _uiState.value.songs
        if (songs.isEmpty()) return
        viewModelScope.launch {
            try {
                playbackController.setShuffleModeEnabled(true)
                val randomStart = songs.indices.random()
                playSongUseCase(songs[randomStart], songs)
            } catch (_: Exception) {}
        }
    }

    fun setCustomCover(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val coversDir = File(context.filesDir, "playlist_covers")
                if (!coversDir.exists()) {
                    coversDir.mkdirs()
                }
                val targetFile = File(coversDir, "playlist_${playlistId}_cover.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    targetFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
                musicRepository.updatePlaylistCover(playlistId, targetFile.absolutePath)
            } catch (_: Exception) {}
        }
    }
}
