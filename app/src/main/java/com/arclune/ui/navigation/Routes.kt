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
    data object Discover : Screen("discover", "Discover", Icons.Outlined.Explore)
    data object Activity : Screen("activity", "Activity", Icons.Outlined.BarChart)
    data object Downloads : Screen("downloads", "Downloads", Icons.Outlined.CloudDownload)
    data object Player : Screen("player", "Player")
    data object Settings : Screen("settings", "Settings")
    data object About : Screen("about", "About")
    data object Search : Screen("search", "Search", Icons.Outlined.Search)
    data object Favorites : Screen("favorites", "Favorites")
    data object Playlists : Screen("playlists", "Playlists")
    data object PlaylistDetail : Screen("playlist_detail/{playlistId}", "Playlist") {
        fun routeFor(id: Long) = "playlist_detail/$id"
    }

    companion object {
        // Primary top-level destinations supporting the 4-destination navigation architecture (Phase 6.5):
        // 1. Home, 2. Discover, 3. Library, 4. Activity.
        val bottomNavItems: List<Screen>
            get() = listOf(Home, Discover, Library, Activity)
    }
}
