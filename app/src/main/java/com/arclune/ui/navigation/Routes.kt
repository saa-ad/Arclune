package com.arclune.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String, val title: String, val icon: ImageVector? = null) {
    data object Home : Screen("home", "Home", Icons.Outlined.Home)
    data object Library : Screen("library", "Library", Icons.Outlined.LibraryMusic)
    data object Discover : Screen("discover", "Discover", Icons.Outlined.Explore) {
        const val ARG_QUERY = "query"
        const val ROUTE_PATTERN = "discover?query={$ARG_QUERY}"
        fun routeFor(query: String = ""): String =
            if (query.isBlank()) route else "discover?query=${encodeRouteSegment(query.trim())}"
    }
    data object Activity : Screen("activity", "Activity", Icons.Outlined.BarChart)
    data object Search : Screen("search", "Search", Icons.Outlined.Search)
    data object Downloads : Screen("downloads", "Downloads", Icons.Outlined.CloudDownload)
    data object Player : Screen("player", "Player")
    data object Settings : Screen("settings", "Settings")
    data object About : Screen("about", "About")
    data object HelpCenter : Screen("help_center", "Learn ARCLUNE")
    data object SourcesAndDiagnostics : Screen("sources_diagnostics", "Sources & Diagnostics")
    data object ImportPlaylist : Screen("import_playlist", "Import Playlist")
    data object Bookmarks : Screen("bookmarks", "Bookmarks")
    data object Favorites : Screen("favorites", "Bookmarks")
    data object Playlists : Screen("playlists", "Playlists")
    data object PlaylistDetail : Screen("playlist_detail/{playlistId}", "Playlist") {
        fun routeFor(id: Long) = "playlist_detail/$id"
    }
    data object AlbumDetail : Screen("album_detail/{albumId}", "Album") {
        const val ARG_ALBUM_ID = "albumId"
        fun routeFor(albumId: String): String {
            val trimmed = albumId.trim()
            return if (trimmed.isBlank()) route else "album_detail/${encodeRouteSegment(trimmed)}"
        }
    }
    data object ArtistDetail : Screen("artist_detail/{artistId}", "Artist") {
        const val ARG_ARTIST_ID = "artistId"
        fun routeFor(artistId: String): String {
            val trimmed = artistId.trim()
            return if (trimmed.isBlank()) route else "artist_detail/${encodeRouteSegment(trimmed)}"
        }
    }

    companion object {
        // Primary top-level destinations supporting the 4-destination navigation architecture (Phase 6.5):
        // 1. Home, 2. Discover, 3. Library, 4. Activity.
        // Lazy avoids circular sealed-class <clinit> ordering between Screen.Companion and subclasses.
        val bottomNavItems: List<Screen> by lazy { listOf(Home, Discover, Library, Activity) }
        val bottomNavRoutes: Set<String> = setOf("home", "discover", "library", "activity")

        private fun encodeRouteSegment(value: String): String =
            java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    }
}
