package com.arclune.ui.library

import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song

enum class LibraryTab(val title: String) {
    DOWNLOADS("Downloads"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    SONGS("Songs")
}

enum class SongSortOption(val displayName: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    ALBUM("Album"),
    DURATION("Duration"),
    DATE_ADDED("Recently Added")
}

sealed interface LibraryContentState {
    data object Loading : LibraryContentState
    data object PermissionRequired : LibraryContentState
    data object PermissionDenied : LibraryContentState
    data object Empty : LibraryContentState
    data class Loaded(
        val songs: List<Song>,
        val albums: List<Album>,
        val artists: List<Artist>,
        val playlists: List<Playlist>
    ) : LibraryContentState
    data class Error(val message: String) : LibraryContentState
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.SONGS,
    val sortOption: SongSortOption = SongSortOption.TITLE,
    val contentState: LibraryContentState = LibraryContentState.Loading,
    val isRefreshing: Boolean = false
) {
    val songs: List<Song>
        get() = (contentState as? LibraryContentState.Loaded)?.songs.orEmpty()

    val albums: List<Album>
        get() = (contentState as? LibraryContentState.Loaded)?.albums.orEmpty()

    val artists: List<Artist>
        get() = (contentState as? LibraryContentState.Loaded)?.artists.orEmpty()

    val playlists: List<Playlist>
        get() = (contentState as? LibraryContentState.Loaded)?.playlists.orEmpty()
}
