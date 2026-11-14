package com.arclune.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.arclune.domain.model.Song
import com.arclune.ui.components.CrimsonBottomBar
import com.arclune.ui.components.CrimsonFloatingNavBar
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
import com.arclune.ui.branding.ArcluneLaunchExperience
import com.arclune.ui.theme.ArcluneAtmosphericBackground
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.isAero
import com.arclune.ui.theme.ReducedMotionPolicy
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ArcluneNavGraph(
    navController: NavHostController = rememberNavController()
) {
    val playerViewModel: com.arclune.ui.player.MainPlayerViewModel = hiltViewModel()
    // Narrow observation of the 20 Hz playback flow: this scope owns the
    // Scaffold/NavHost, so collecting the whole PlaybackState would schedule
    // a full-tree recomposition on every 50 ms position tick. Song and
    // playing state change rarely; position ticks are filtered upstream by
    // distinctUntilChanged and never reach this composition.
    val playbackFlow = playerViewModel.playbackController.playbackState
    val currentSong by playbackFlow
        .map { it.currentSong }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.currentSong)
    val isPlaying by playbackFlow
        .map { it.isPlaying }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.isPlaying)

    // Current playing song ID for SongItemRow state wiring across all surfaces
    val currentPlayingSongId = currentSong?.id?.value

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // P6-003: When software keyboard is visible, hide floating bottom nav
    // bar to maximize viewport for search suggestions and prevent collisions.
    val isImeVisible = WindowInsets.isImeVisible
    val showBottomBar = (currentRoute in Screen.bottomNavItems.map { it.route }) && !isImeVisible

    // Pass 6: capture the centralized reduced-motion boolean once in the
    // @Composable scope. NavHost transition lambdas below are NOT @Composable
    // and cannot read ArcluneTheme.isReducedMotion directly; the closure
    // capture re-evaluates on recomposition when the setting changes.
    // Normal mode keeps the locked 500 ms peer fade and 300/200 ms Player
    // fade exactly; reduced motion snaps via ReducedMotionPolicy (tween 0).
    val reducedMotion = ArcluneTheme.isReducedMotion
    var isHomeReady by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }

    // Single primary-destination navigation path shared by bottom-bar taps
    // and horizontal swipes: launchSingleTop + popUpTo(start) with
    // saveState/restoreState, so no duplicates and scroll state restores.
    // Swipe only resolves the adjacent route; everything else is identical.
    val navigatePrimary: (String) -> Unit = { route ->
        if (route == currentRoute) {
            // Already on this destination — no-op
        } else {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    // Swipe chain is Home ↔ Discover ↔ Library only. Player, Search,
    // Settings, and every other destination never install the detector.
    val swipeEnabled = currentRoute in PrimarySwipePolicy.ORDERED_ROUTES

    // Readiness-gated launch scene -> continuous bottom-up planetary atmosphere handoff to Home
    ArcluneLaunchExperience(
        isReducedMotion = reducedMotion,
        isHomeReady = isHomeReady
    ) {
        // Shared atmospheric root: one wine-bloom background behind all surfaces.
        // Inner screens use transparent containers so this shows through.
        ArcluneAtmosphericBackground {
        Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            val showMiniPlayer = currentSong != null && currentRoute != Screen.Player.route
            if (showMiniPlayer || showBottomBar) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (showMiniPlayer) {
                        com.arclune.ui.components.MiniPlayer(
                            title = currentSong?.title,
                            artist = currentSong?.artist,
                            artworkUri = currentSong?.artworkUri,
                            isPlaying = isPlaying,
                            progressProvider = { playerViewModel.playbackController.playbackState.value.progress },
                            onSkipPreviousClick = {
                                playerViewModel.playbackController.skipPrevious()
                            },
                            onPlayPauseClick = {
                                if (isPlaying) {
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
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                        )
                    }

                    if (showBottomBar) {
                        CrimsonFloatingNavBar(
                            currentRoute = currentRoute,
                            onNavigate = navigatePrimary,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        // Horizontal swipe is an INPUT mechanism for Home ↔ Discover ↔
        // Library: it resolves the adjacent destination and reuses
        // navigatePrimary above, triggering the existing locked 500 ms peer
        // fade (or the Pass 6 reduced-motion transition). No pager, no swipe
        // animation, no second navigation path. Layout is unchanged: the Box
        // carries the previous NavHost padding + fill, NavHost fills inside.
        PrimarySwipeContainer(
            enabled = swipeEnabled,
            onSwipe = { direction ->
                PrimarySwipePolicy.adjacentRoute(currentRoute, direction)
                    ?.let { navigatePrimary(it) }
            },
            modifier = Modifier
                .padding(bottom = innerPadding.calculateBottomPadding())
                .fillMaxSize()
        ) {
            NavHost(
                navController = navController,
                startDestination = Screen.Home.route,
                modifier = Modifier.fillMaxSize(),
            // Pass 5 peer fade (LOCKED 500 ms normal mode) + Pass 6
            // reduced-motion policy. NOT a design token — do not reuse
            // elsewhere. Player keeps enter 300 / exit 200 below.
            enterTransition = { fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
            exitTransition = { fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
            popEnterTransition = { fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
            popExitTransition = { fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
        ) {
            composable(Screen.Home.route) {
                val viewModel: HomeViewModel = hiltViewModel()
                HomeScreen(
                    viewModel = viewModel,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateToSearch = { navController.navigate(Screen.Search.route) },
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                    onNavigateToLibrary = { navigatePrimary(Screen.Library.route) },
                    onNavigateToFavorites = { navController.navigate(Screen.Favorites.route) },
                    onNavigateToPlaylists = { navController.navigate(Screen.Playlists.route) },
                    onPlaylistClick = { id -> navController.navigate(Screen.PlaylistDetail.routeFor(id)) },
                    onHomeReady = { isHomeReady = true }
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
                    onNavigateToPlaylists = { navController.navigate(Screen.Playlists.route) },
                    onNavigateToDownloads = { navController.navigate(Screen.Downloads.route) },
                    onNavigateToPlaylistDetail = { id -> navController.navigate(Screen.PlaylistDetail.routeFor(id)) }
                )
            }
            composable(Screen.Discover.route) {
                val viewModel: DiscoverViewModel = hiltViewModel()
                DiscoverScreen(
                    viewModel = viewModel,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateToPlaylistDetail = { id -> navController.navigate(Screen.PlaylistDetail.routeFor(id)) }
                )
            }
            composable(Screen.Activity.route) {
                val viewModel: com.arclune.ui.activity.ActivityViewModel = hiltViewModel()
                com.arclune.ui.activity.ActivityScreen(
                    viewModel = viewModel,
                    onNavigateToDiscover = { navigatePrimary(Screen.Discover.route) },
                    onNavigateToPlaylists = { navController.navigate(Screen.Playlists.route) },
                    onPlaylistClick = { id -> navController.navigate(Screen.PlaylistDetail.routeFor(id)) }
                )
            }
            composable(
                route = Screen.Downloads.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                val viewModel: DownloadsViewModel = hiltViewModel()
                DownloadsScreen(viewModel = viewModel)
            }
            composable(
                route = Screen.Player.route,
                // P5-002: Fluid expansion upward slide from mini-player + fade
                // Reduced motion: snaps via ReducedMotionPolicy (duration 0ms)
                enterTransition = {
                    slideInVertically(
                        animationSpec = ReducedMotionPolicy.playerSlideEnterSpec(reducedMotion),
                        initialOffsetY = { (it * 0.25f).toInt() }
                    ) + fadeIn(animationSpec = ReducedMotionPolicy.playerEnterSpec(reducedMotion))
                },
                exitTransition = {
                    slideOutVertically(
                        animationSpec = ReducedMotionPolicy.playerSlideExitSpec(reducedMotion),
                        targetOffsetY = { (it * 0.25f).toInt() }
                    ) + fadeOut(animationSpec = ReducedMotionPolicy.playerExitSpec(reducedMotion))
                },
                popEnterTransition = {
                    slideInVertically(
                        animationSpec = ReducedMotionPolicy.playerSlideEnterSpec(reducedMotion),
                        initialOffsetY = { (it * 0.25f).toInt() }
                    ) + fadeIn(animationSpec = ReducedMotionPolicy.playerEnterSpec(reducedMotion))
                },
                popExitTransition = {
                    slideOutVertically(
                        animationSpec = ReducedMotionPolicy.playerSlideExitSpec(reducedMotion),
                        targetOffsetY = { (it * 0.25f).toInt() }
                    ) + fadeOut(animationSpec = ReducedMotionPolicy.playerExitSpec(reducedMotion))
                }
            ) {
                PlayerScreen(
                    viewModel = playerViewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onOpenVisualizerSettings = { navController.navigate(Screen.Settings.route) }
                )
            }
            composable(Screen.Search.route) {
                val viewModel: SearchViewModel = hiltViewModel()
                SearchScreen(
                    viewModel = viewModel,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToPlaylist = { playlistId ->
                        navController.navigate(Screen.PlaylistDetail.routeFor(playlistId))
                    }
                )
            }
            composable(
                route = Screen.Settings.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                val viewModel: SettingsViewModel = hiltViewModel()
                SettingsScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToAbout = { navController.navigate(Screen.About.route) },
                    onNavigateToDownloads = { navigatePrimary(Screen.Downloads.route) }
                )
            }
            composable(
                route = Screen.About.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                AboutScreen(
                    viewModel = hiltViewModel(),
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.Favorites.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                val vm: com.arclune.ui.favorites.FavoritesViewModel = hiltViewModel()
                FavoritesScreen(
                    viewModel = vm,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.Playlists.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                val vm: com.arclune.ui.playlists.PlaylistsViewModel = hiltViewModel()
                PlaylistsScreen(viewModel = vm, onPlaylistClick = { id -> navController.navigate(Screen.PlaylistDetail.routeFor(id)) })
            }
            composable(
                route = Screen.PlaylistDetail.route,
                arguments = listOf(androidx.navigation.navArgument("playlistId") { type = androidx.navigation.NavType.LongType }),
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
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
    }
    }
}
