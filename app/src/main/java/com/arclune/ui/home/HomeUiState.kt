package com.arclune.ui.home

import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song

data class HomeUiState(
    val isLoading: Boolean = false,
    val hasPermission: Boolean = false,
    val totalSongs: Int = 0,
    val totalAlbums: Int = 0,
    val totalArtists: Int = 0,
    val recentlyAddedSongs: List<Song> = emptyList(),
    val recentlyPlayed: List<Song> = emptyList(),
    val favoriteSongs: List<Song> = emptyList(),
    val recommendations: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList()
)
