package com.arclune.ui.library

import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource

enum class LibraryTab(val title: String) {
    DOWNLOADS("Downloads"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    SONGS("Songs");

    companion object {
        val displayOrder: List<LibraryTab> = listOf(SONGS, DOWNLOADS, ALBUMS, ARTISTS)
    }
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

data class LibraryFeedbackMessage(
    val id: Long,
    val message: String,
    val isError: Boolean = false
)

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.SONGS,
    val sortOption: SongSortOption = SongSortOption.TITLE,
    val contentState: LibraryContentState = LibraryContentState.Loading,
    val isRefreshing: Boolean = false,
    val feedbackMessage: LibraryFeedbackMessage? = null
) {
    val songs: List<Song>
        get() = (contentState as? LibraryContentState.Loaded)?.songs.orEmpty()

    val albums: List<Album>
        get() = (contentState as? LibraryContentState.Loaded)?.albums.orEmpty()

    val artists: List<Artist>
        get() = (contentState as? LibraryContentState.Loaded)?.artists.orEmpty()

    val playlists: List<Playlist>
        get() = (contentState as? LibraryContentState.Loaded)?.playlists.orEmpty()

    val downloadedCount: Int
        get() = songs.count {
            it.isDownloaded ||
                (it.id.value.startsWith("download_") && it.localAudioUri != null)
        }
}
