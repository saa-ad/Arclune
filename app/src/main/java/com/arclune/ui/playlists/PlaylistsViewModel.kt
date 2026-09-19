package com.arclune.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaylistsUiState(
    val isLoading: Boolean = true,
    val playlists: List<Playlist> = emptyList(),
    val error: String? = null,
    val isCreating: Boolean = false
)

@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    private val getPlaylistsUseCase: GetPlaylistsUseCase,
    private val createPlaylistUseCase: CreatePlaylistUseCase,
    private val renamePlaylistUseCase: RenamePlaylistUseCase,
    private val deletePlaylistUseCase: DeletePlaylistUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(PlaylistsUiState())
    val uiState: StateFlow<PlaylistsUiState> = _uiState.asStateFlow()

    init {
        observePlaylists()
    }

    private fun observePlaylists() {
        viewModelScope.launch {
            getPlaylistsUseCase()
                .catch { e -> _uiState.update { it.copy(isLoading = false, error = e.message) } }
                .collect { list ->
                    _uiState.update { it.copy(isLoading = false, playlists = list, error = null) }
                }
        }
    }

    fun createPlaylist(name: String, onCreated: (Long) -> Unit = {}) {
        if (name.isBlank()) return
        viewModelScope.launch {
            try {
                val id = createPlaylistUseCase(name.trim())
                onCreated(id)
            } catch (_: Exception) {}
        }
    }

    fun renamePlaylist(id: Long, newName: String) {
        if (newName.isBlank()) return
        viewModelScope.launch {
            try { renamePlaylistUseCase(id, newName.trim()) } catch (_: Exception) {}
        }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            try { deletePlaylistUseCase(id) } catch (_: Exception) {}
        }
    }
}
