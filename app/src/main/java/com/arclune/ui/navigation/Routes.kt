package com.arclune.ui.navigation

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.ui.graphics.vector.ImageVector

sealed class Screen(val route: String, val title: String, val icon: ImageVector? = null) {
    data object Home : Screen("home", "Home", Icons.Outlined.Home)
    data object Library : Screen("library", "Library", Icons.Outlined.LibraryMusic)
    data object Discover : Screen("discover", "Discover", Icons.Outlined.Explore)
    data object Downloads : Screen("downloads", "Downloads", Icons.Outlined.CloudDownload)
    data object Player : Screen("player", "Player")
    data object Settings : Screen("settings", "Settings")
    data object Search : Screen("search", "Search")

    companion object {
        val bottomNavItems = listOf(Home, Library, Discover, Downloads)
    }
}
