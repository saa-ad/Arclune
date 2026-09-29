package com.arclune.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val getSongsUseCase: GetSongsUseCase,
    private val getRecentlyPlayedUseCase: GetRecentlyPlayedUseCase,
    private val permissionManager: PermissionManager,
    private val playSongUseCase: com.arclune.domain.usecase.PlaySongUseCase,
    private val toggleFavoriteUseCase: ToggleFavoriteUseCase,
    private val musicRepository: MusicRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    val favoriteSongIds: StateFlow<Set<MediaId>> = musicRepository.getFavoriteSongIds()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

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
                val albums = LocalMusicSource.deriveAlbums(songs)
                val artists = LocalMusicSource.deriveArtists(songs)
                val recentlyPlayed = try { getRecentlyPlayedUseCase().first().take(10) } catch (_: Exception) { emptyList() }

                val recentlyAdded = songs.sortedByDescending { it.dateAdded }.take(5)
                val topAlbums = albums.take(6)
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
                        albums = topAlbums,
                        artists = topArtists
                    )
                }
            } catch (_: Exception) {
                _uiState.update { it.copy(isLoading = false) }
            }
        }
    }
}
