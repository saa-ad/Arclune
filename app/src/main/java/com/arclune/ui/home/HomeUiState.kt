package com.arclune.ui.home

import android.net.Uri
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.repository.CatalogProviderFailure

sealed interface FeaturedSpotlight {
    val title: String
    val kicker: String
    val description: String?
    val artworkUri: Uri?
    val trackIds: Set<String>

    data class PlaylistSpotlight(
        val playlist: Playlist,
        override val title: String,
        override val kicker: String,
        override val description: String?,
        override val artworkUri: Uri?,
        val collageArtworks: List<Uri> = emptyList(),
        val trackCount: Int = playlist.songCount,
        override val trackIds: Set<String> = emptySet()
    ) : FeaturedSpotlight

    data class AlbumSpotlight(
        val album: Album,
        override val title: String,
        override val kicker: String,
        override val description: String?,
        override val artworkUri: Uri?,
        override val trackIds: Set<String> = emptySet(),
        val remoteRouteId: String? = null,
        val remoteProviderId: String? = null,
        val remoteAlbumId: String? = null
    ) : FeaturedSpotlight
}

sealed interface RemoteHomeCatalogState {
    data object Idle : RemoteHomeCatalogState
    data object Loading : RemoteHomeCatalogState
    data object Loaded : RemoteHomeCatalogState
    data class PartialFailure(
        val failedProviders: Map<String, CatalogProviderFailure>
    ) : RemoteHomeCatalogState
    data class AllFailed(val message: String) : RemoteHomeCatalogState
}

data class HomeRemoteAlbumItem(
    val album: CatalogAlbum,
    val routeId: String?,
    val providerLabel: String
)

data class HomeRemoteArtistItem(
    val artist: CatalogArtist,
    val routeId: String?,
    val providerLabel: String
)

data class HomeRemoteTrackItem(
    val track: CatalogTrack,
    val song: Song,
    val isPreviewOnly: Boolean,
    val providerLabel: String
)

data class HomeUiState(
    val isLoading: Boolean = false,
    val isUserRefreshing: Boolean = false,
    val hasPermission: Boolean = false,
    val totalSongs: Int = 0,
    val totalAlbums: Int = 0,
    val totalArtists: Int = 0,
    val recentlyAddedSongs: List<Song> = emptyList(),
    val recentlyPlayed: List<Song> = emptyList(),
    val favoriteSongs: List<Song> = emptyList(),
    val recommendations: List<Song> = emptyList(),
    val isColdStartRecommendations: Boolean = false,
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val artistArtworks: Map<String, Uri> = emptyMap(),
    val displayedPlaylists: List<Playlist> = emptyList(),
    val featuredSpotlight: FeaturedSpotlight? = null,
    val remoteCatalogState: RemoteHomeCatalogState = RemoteHomeCatalogState.Idle,
    val remoteAlbums: List<HomeRemoteAlbumItem> = emptyList(),
    val remoteArtists: List<HomeRemoteArtistItem> = emptyList(),
    val remoteTracks: List<HomeRemoteTrackItem> = emptyList()
)
