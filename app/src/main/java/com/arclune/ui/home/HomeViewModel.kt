package com.arclune.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.platform.PermissionManager
import com.arclune.domain.model.Song
import com.arclune.domain.usecase.GetAlbumsUseCase
import com.arclune.domain.usecase.GetArtistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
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
class HomeViewModel @Inject constructor(
    private val getSongsUseCase: GetSongsUseCase,
    private val getAlbumsUseCase: GetAlbumsUseCase,
    private val getArtistsUseCase: GetArtistsUseCase,
    private val getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
    private val permissionManager: PermissionManager,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    fun playSong(song: Song) {
        viewModelScope.launch {
            playSongUseCase(song, _uiState.value.recentlyAddedSongs)
        }
    }

    init {
        loadHomeData()
    }

    fun loadHomeData() {
        val hasAudio = permissionManager.hasAudioPermission()
        if (!hasAudio) {
            _uiState.update { it.copy(hasPermission = false, isLoading = false) }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, hasPermission = true) }
            try {
                val songs = getSongsUseCase().first()
                val albums = getAlbumsUseCase().first()
                val artists = getArtistsUseCase().first()
                val recentlyPlayed = try { getRecentlyPlayedUseCase().first() } catch (_: Exception) { emptyList() }

                val recentlyAdded = songs.sortedByDescending { it.dateAdded }.take(5)
                val topAlbums = albums.take(6)

                _uiState.update {
                    it.copy(
                        isLoading = false,
                        hasPermission = true,
                        totalSongs = songs.size,
                        totalAlbums = albums.size,
                        totalArtists = artists.size,
                        recentlyAddedSongs = recentlyAdded,
                        recentlyPlayed = recentlyPlayed,
                        albums = topAlbums
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }
}
