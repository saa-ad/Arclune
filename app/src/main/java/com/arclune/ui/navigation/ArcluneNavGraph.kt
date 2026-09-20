package com.arclune.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.arclune.domain.model.Song
import com.arclune.ui.discover.DiscoverScreen
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.downloads.DownloadsScreen
import com.arclune.ui.downloads.DownloadsViewModel
import com.arclune.ui.favorites.FavoritesScreen
import com.arclune.ui.home.HomeScreen
import com.arclune.ui.home.HomeViewModel
import com.arclune.ui.library.LibraryScreen
import com.arclune.ui.library.LibraryViewModel
import com.arclune.ui.player.PlayerScreen
import com.arclune.ui.playlists.PlaylistDetailScreen
import com.arclune.ui.playlists.PlaylistsScreen
import com.arclune.ui.search.SearchScreen
import com.arclune.ui.search.SearchViewModel
import com.arclune.ui.settings.SettingsScreen
import com.arclune.ui.settings.SettingsViewModel
import com.arclune.ui.settings.AboutScreen
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun ArcluneNavGraph(
    navController: NavHostController = rememberNavController()
) {
    val playerViewModel: com.arclune.ui.player.MainPlayerViewModel = hiltViewModel()
    val playbackState by playerViewModel.playbackController.playbackState.collectAsStateWithLifecycle()

    // Current playing song ID for SongItemRow state wiring across all surfaces
    val currentPlayingSongId = playbackState.currentSong?.id?.value
    val isPlaying = playbackState.isPlaying

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val showBottomBar = currentRoute in Screen.bottomNavItems.map { it.route }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        bottomBar = {
            Column {
                if (playbackState.currentSong != null && currentRoute != Screen.Player.route) {
                    com.arclune.ui.components.MiniPlayer(
                        title = playbackState.currentSong?.title,
                        artist = playbackState.currentSong?.artist,
                        artworkUri = playbackState.currentSong?.artworkUri,
                        isPlaying = playbackState.isPlaying,
                        onPlayPauseClick = {
                            if (playbackState.isPlaying) {
                                playerViewModel.playbackController.pause()
                            } else {
                                playerViewModel.playbackController.resume()
                            }
                        },
                        onSkipNextClick = {
                            playerViewModel.playbackController.skipNext()
                        },
                        onClick = {
                            navController.navigate(Screen.Player.route)
                        }
                    )
                }

                if (showBottomBar) {
                    NavigationBar(
                        containerColor = ArcluneTheme.colors.secondaryBg,
                        tonalElevation = 0.dp,
                        modifier = Modifier.height(ArcluneTheme.dimensions.bottomBarHeight)
                    ) {
                        Screen.bottomNavItems.forEach { screen ->
                            val selected = currentRoute == screen.route
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    navController.navigate(screen.route) {
                                        popUpTo(navController.graph.findStartDestination().id) {
                                            saveState = true
                                        }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                },
                                icon = {
                                    screen.icon?.let { icon ->
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = screen.title
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = screen.title,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ArcluneTheme.colors.accent,
                                    unselectedIconColor = ArcluneTheme.colors.textMuted,
                                    selectedTextColor = ArcluneTheme.colors.accent,
                                    unselectedTextColor = ArcluneTheme.colors.textMuted,
                                    indicatorColor = Color.Transparent
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Home.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(Screen.Home.route) {
                val viewModel: HomeViewModel = hiltViewModel()
                HomeScreen(
                    viewModel = viewModel,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateToSearch = { navController.navigate(Screen.Search.route) },
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                    onNavigateToLibrary = { navController.navigate(Screen.Library.route) },
                    onNavigateToFavorites = { navController.navigate(Screen.Favorites.route) },
                    onNavigateToPlaylists = { navController.navigate(Screen.Playlists.route) }
                )
            }
            composable(Screen.Library.route) {
                val viewModel: LibraryViewModel = hiltViewModel()
                LibraryScreen(
                    viewModel = viewModel,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateToSearch = { navController.navigate(Screen.Search.route) },
                    onNavigateToFavorites = { navController.navigate(Screen.Favorites.route) },
                    onPlaylistClick = { id -> navController.navigate(Screen.PlaylistDetail.routeFor(id)) }
                )
            }
            composable(Screen.Discover.route) {
                val viewModel: DiscoverViewModel = hiltViewModel()
                DiscoverScreen(viewModel = viewModel)
            }
            composable(Screen.Downloads.route) {
                val viewModel: DownloadsViewModel = hiltViewModel()
                DownloadsScreen(viewModel = viewModel)
            }
            composable(
                route = Screen.Player.route,
                enterTransition = { fadeIn(animationSpec = tween(300)) },
                exitTransition = { fadeOut(animationSpec = tween(200)) },
                popEnterTransition = { fadeIn(animationSpec = tween(300)) },
                popExitTransition = { fadeOut(animationSpec = tween(200)) }
            ) {
                PlayerScreen(
                    viewModel = playerViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Search.route) {
                val viewModel: SearchViewModel = hiltViewModel()
                SearchScreen(
                    viewModel = viewModel,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Settings.route) {
                val viewModel: SettingsViewModel = hiltViewModel()
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToAbout = { navController.navigate(Screen.About.route) }
                )
            }
            composable(Screen.About.route) {
                AboutScreen(
                    viewModel = hiltViewModel(),
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Favorites.route) {
                val vm: com.arclune.ui.favorites.FavoritesViewModel = hiltViewModel()
                FavoritesScreen(
                    viewModel = vm,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(Screen.Playlists.route) {
                val vm: com.arclune.ui.playlists.PlaylistsViewModel = hiltViewModel()
                PlaylistsScreen(viewModel = vm, onPlaylistClick = { id -> navController.navigate(Screen.PlaylistDetail.routeFor(id)) })
            }
            composable(
                route = Screen.PlaylistDetail.route,
                arguments = listOf(androidx.navigation.navArgument("playlistId") { type = androidx.navigation.NavType.LongType })
            ) { backStackEntry ->
                val vm: com.arclune.ui.playlists.PlaylistDetailViewModel = hiltViewModel()
                PlaylistDetailScreen(
                    viewModel = vm,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onBack = { navController.popBackStack() }
                )
            }
        }
    }
}
