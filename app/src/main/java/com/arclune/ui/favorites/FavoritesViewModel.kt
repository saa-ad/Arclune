package com.arclune.ui.favorites

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.usecase.GetFavoriteSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class FavoritesUiState(
    val isLoading: Boolean = true,
    val songs: List<Song> = emptyList(),
    val error: String? = null
)

@HiltViewModel
class FavoritesViewModel @Inject constructor(
    private val getFavoriteSongsUseCase: GetFavoriteSongsUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val playSongUseCase: PlaySongUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(FavoritesUiState())
    val uiState: StateFlow<FavoritesUiState> = _uiState.asStateFlow()

    init {
        observeFavorites()
    }

    private fun observeFavorites() {
        viewModelScope.launch {
            getFavoriteSongsUseCase()
                .catch { e -> _uiState.update { it.copy(isLoading = false, error = e.message) } }
                .collect { songs ->
                    _uiState.update { it.copy(isLoading = false, songs = songs, error = null) }
                }
        }
    }

    fun toggleFavorite(song: Song) {
        viewModelScope.launch {
            try { toggleFavoriteUseCase(song.id) } catch (_: Exception) {}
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
