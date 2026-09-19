package com.arclune.ui.library

import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song

enum class LibraryTab(val title: String) {
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.SONGS,
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val isLoading: Boolean = false,
    val hasPermission: Boolean = false
)
