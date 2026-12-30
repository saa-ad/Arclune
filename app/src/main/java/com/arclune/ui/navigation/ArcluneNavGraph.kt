package com.arclune.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import com.arclune.ui.components.ArcluneFeedbackHub
import com.arclune.ui.components.ArcluneFeedbackKind
import com.arclune.ui.components.ArcluneSnackbarHost
import com.arclune.ui.components.showArcluneFeedback
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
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
import com.arclune.ui.components.CrimsonFloatingNavBar
import com.arclune.ui.bookmarks.BookmarksScreen
import com.arclune.ui.bookmarks.BookmarksViewModel
import com.arclune.ui.discover.DiscoverScreen
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.downloads.DownloadsScreen
import com.arclune.ui.downloads.DownloadsViewModel
import com.arclune.ui.home.HomeScreen
import com.arclune.ui.home.HomeViewModel
import com.arclune.ui.library.AlbumDetailScreen
import com.arclune.ui.library.AlbumDetailViewModel
import com.arclune.ui.library.ArtistDetailScreen
import com.arclune.ui.library.ArtistDetailViewModel
import com.arclune.ui.library.LibraryScreen
import com.arclune.ui.library.LibraryViewModel
import com.arclune.ui.player.MainPlayerViewModel
import com.arclune.ui.player.PlayerScreen
import com.arclune.ui.player.UnifiedPlayerSheet
import com.arclune.ui.player.rememberPlayerSheetState
import com.arclune.ui.playlists.PlaylistDetailScreen
import com.arclune.ui.playlists.PlaylistsScreen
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

@OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    ExperimentalSharedTransitionApi::class
)
@Composable
fun ArcluneNavGraph(
    navController: NavHostController = rememberNavController()
) {
    val playerViewModel: com.arclune.ui.player.MainPlayerViewModel = hiltViewModel()
    val downloadActivityViewModel: com.arclune.ui.downloads.DownloadActivityViewModel = hiltViewModel()
    val downloadActivitySummary by downloadActivityViewModel.summary.collectAsStateWithLifecycle()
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
    val isLoading by playbackFlow
        .map { it.isLoading }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.isLoading)
    val playbackError by playbackFlow
        .map { it.error }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.error)
    val snackbarHostState = remember { androidx.compose.material3.SnackbarHostState() }
    var activeFeedbackKind by remember { mutableStateOf(ArcluneFeedbackKind.INFO) }
    var activeFeedbackRoute by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(playbackError) {
        val error = playbackError ?: return@LaunchedEffect
        activeFeedbackKind = ArcluneFeedbackKind.ERROR
        activeFeedbackRoute = null
        snackbarHostState.showSnackbar(error.userMessage)
    }

    // Current playing song ID for SongItemRow state wiring across all surfaces
    val currentPlayingSongId = currentSong?.id?.value

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val currentBaseRoute = currentRoute?.substringBefore('?')

    // P6-003: When software keyboard is visible, hide floating bottom nav
    // bar to maximize viewport for search suggestions and prevent collisions.
    val isImeVisible = WindowInsets.isImeVisible
    val showBottomBar = (currentBaseRoute in Screen.bottomNavRoutes) && !isImeVisible

    // Pass 6: capture the centralized reduced-motion boolean once in the
    // @Composable scope. NavHost transition lambdas below are NOT @Composable
    // and cannot read ArcluneTheme.isReducedMotion directly; the closure
    // capture re-evaluates on recomposition when the setting changes.
    // Normal mode keeps the peer fade (220 ms) and 300/200 ms Player
    // transitions; reduced motion snaps via ReducedMotionPolicy (tween 0).
    val reducedMotion = ArcluneTheme.isReducedMotion
    var isHomeReady by rememberSaveable { mutableStateOf(false) }
    val playerSheetState = rememberPlayerSheetState(isReducedMotion = reducedMotion)

    // Expand player sheet on external intent (system notification tap, home widget tap)
    androidx.compose.runtime.LaunchedEffect(playerSheetState) {
        com.arclune.ui.player.PlayerExpansionHub.expandEvents.collect {
            playerSheetState.expand()
        }
    }

    // Single primary-destination navigation path shared by bottom-bar taps
    // and horizontal swipes:
    // 1. Tapping destination while Full Player is expanded dismisses the sheet immediately.
    // 2. Reselecting current tab is a no-op (no duplicates pushed).
    // 3. Popping back to existing destination in backstack preserves single instance per tab.
    // 4. Back navigation returns to the previously visited tab.
    val navigateSingleTop: (String) -> Unit = { route ->
        if (route.isNotBlank()) {
            navController.navigate(route) {
                launchSingleTop = true
            }
        }
    }

    LaunchedEffect(Unit) {
        ArcluneFeedbackHub.messages.collect { feedback ->
            activeFeedbackKind = feedback.kind
            activeFeedbackRoute = feedback.destinationRoute
            snackbarHostState.showArcluneFeedback(feedback) { targetRoute ->
                if (!playerSheetState.isCollapsed) {
                    playerSheetState.collapse()
                }
                navigateSingleTop(targetRoute)
            }
        }
    }

    val navigatePrimary: (String) -> Unit = { route ->
        if (!playerSheetState.isCollapsed) {
            playerSheetState.collapse()
        }
        val targetBaseRoute = route.substringBefore('?')
        if (targetBaseRoute != currentBaseRoute) {
            navController.navigate(route) {
                popUpTo(navController.graph.findStartDestination().id) {
                    saveState = true
                }
                launchSingleTop = true
                restoreState = true
            }
        }
    }
    // Swipe chain is Home ↔ Discover ↔ Library ↔ Activity. Player,
    // Settings, and every other destination never install the detector.
    val swipeEnabled = currentBaseRoute in PrimarySwipePolicy.ORDERED_ROUTES

    // Readiness-gated launch scene -> continuous bottom-up planetary atmosphere handoff to Home
    ArcluneLaunchExperience(
        isReducedMotion = reducedMotion,
        isHomeReady = isHomeReady
    ) {
        // Shared atmospheric root: one wine-bloom background behind all surfaces.
        // Inner screens use transparent containers so this shows through.
        ArcluneAtmosphericBackground {
            SharedTransitionLayout {
                CompositionLocalProvider(
                    LocalSharedTransitionScope provides this,
                    LocalPlayerSheetState provides playerSheetState
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor = androidx.compose.ui.graphics.Color.Transparent,
                            contentWindowInsets = WindowInsets(0, 0, 0, 0),
                            snackbarHost = {
                                ArcluneSnackbarHost(
                                    hostState = snackbarHostState,
                                    kind = activeFeedbackKind,
                                    onBodyClick = activeFeedbackRoute?.let { route ->
                                        {
                                            if (!playerSheetState.isCollapsed) {
                                                playerSheetState.collapse()
                                            }
                                            navigateSingleTop(route)
                                        }
                                    }
                                )
                            },
                            bottomBar = {
                                val isPlayerRoute = currentRoute == Screen.Player.route
                                val density = LocalDensity.current
                                val maxOffsetPx = remember(density) { with(density) { 140.dp.toPx() } }

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .windowInsetsPadding(WindowInsets.navigationBars)
                                        .padding(bottom = if (isPlayerRoute) 0.dp else 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (!isImeVisible && currentBaseRoute != Screen.Downloads.route) {
                                        com.arclune.ui.downloads.DownloadActivityBanner(
                                            summary = downloadActivitySummary,
                                            onOpenDownloads = { navigateSingleTop(Screen.Downloads.route) },
                                            onCancelPrimary = downloadActivityViewModel::cancelDownload,
                                            modifier = Modifier.graphicsLayer {
                                                val p = playerSheetState.progress
                                                translationY = p * maxOffsetPx
                                                alpha = (1f - p * 3.5f).coerceIn(0f, 1f)
                                            }
                                        )
                                    }

                                    if (currentSong != null) {
                                        Spacer(modifier = Modifier.height(62.dp))
                                    }

                                    AnimatedVisibility(
                                        visible = showBottomBar,
                                        enter = if (reducedMotion) EnterTransition.None else fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)),
                                        exit = if (reducedMotion) ExitTransition.None else fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion))
                                    ) {
                                        CrimsonFloatingNavBar(
                                            currentRoute = currentRoute,
                                            onNavigate = navigatePrimary,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 20.dp)
                                                .graphicsLayer {
                                                    val p = playerSheetState.progress
                                                    translationY = p * maxOffsetPx
                                                    alpha = (1f - p * 3.5f).coerceIn(0f, 1f)
                                                }
                                        )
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
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                    val viewModel: HomeViewModel = hiltViewModel()
                    HomeScreen(
                        viewModel = viewModel,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        currentPlayingArtworkUri = currentSong?.artworkUri,
                        onNavigateToSearch = {
                            navigatePrimary(Screen.Discover.route)
                        },
                        onNavigateToSettings = { navigateSingleTop(Screen.Settings.route) },
                        onNavigateToLibrary = { navigatePrimary(Screen.Library.route) },
                        onNavigateToFavorites = { navigateSingleTop(Screen.Bookmarks.route) },
                        onNavigateToPlaylists = { navigateSingleTop(Screen.Playlists.route) },
                        onPlaylistClick = { id -> navigateSingleTop(Screen.PlaylistDetail.routeFor(id)) },
                        onAlbumClick = { albumId ->
                            if (albumId.isNotBlank()) {
                                navigateSingleTop(Screen.AlbumDetail.routeFor(albumId))
                            }
                        },
                        onArtistClick = { artistId ->
                            if (artistId.isNotBlank()) {
                                navigateSingleTop(Screen.ArtistDetail.routeFor(artistId))
                            }
                        },
                        onHomeReady = { isHomeReady = true }
                    )
                }
            }
            composable(Screen.Library.route) {
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                    val viewModel: LibraryViewModel = hiltViewModel()
                    LibraryScreen(
                        viewModel = viewModel,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        onNavigateToSearch = {
                            navigatePrimary(Screen.Discover.route)
                        },
                        onNavigateToFavorites = { navigateSingleTop(Screen.Bookmarks.route) },
                        onNavigateToPlaylists = { navigateSingleTop(Screen.Playlists.route) },
                        onNavigateToPlaylistDetail = { id -> navigateSingleTop(Screen.PlaylistDetail.routeFor(id)) },
                        onNavigateToAlbumDetail = { albumId ->
                            if (albumId.isNotBlank()) {
                                navigateSingleTop(Screen.AlbumDetail.routeFor(albumId))
                            }
                        },
                        onNavigateToArtistDetail = { artistId ->
                            if (artistId.isNotBlank()) {
                                navigateSingleTop(Screen.ArtistDetail.routeFor(artistId))
                            }
                        },
                        onNavigateToDownloads = { navigateSingleTop(Screen.Downloads.route) }
                    )
                }
            }
            composable(
                route = Screen.Discover.ROUTE_PATTERN,
                arguments = listOf(
                    androidx.navigation.navArgument(Screen.Discover.ARG_QUERY) {
                        type = androidx.navigation.NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { backStackEntry ->
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                    val encodedQuery = backStackEntry.arguments?.getString(Screen.Discover.ARG_QUERY).orEmpty()
                    val initialQuery = try {
                        if (encodedQuery.contains('%')) {
                            java.net.URLDecoder.decode(encodedQuery.replace("+", "%2B"), "UTF-8")
                        } else {
                            encodedQuery
                        }
                    } catch (_: Exception) {
                        encodedQuery
                    }
                    val viewModel: DiscoverViewModel = hiltViewModel()
                    LaunchedEffect(initialQuery) {
                        if (initialQuery.isNotBlank()) {
                            viewModel.search(initialQuery)
                        }
                    }
                    DiscoverScreen(
                        viewModel = viewModel,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        onNavigateToPlaylistDetail = { id -> navigateSingleTop(Screen.PlaylistDetail.routeFor(id)) },
                        onAlbumClick = { albumId ->
                            if (albumId.isNotBlank()) {
                                navigateSingleTop(Screen.AlbumDetail.routeFor(albumId))
                            }
                        },
                        onArtistClick = { artistId ->
                            if (artistId.isNotBlank()) {
                                navigateSingleTop(Screen.ArtistDetail.routeFor(artistId))
                            }
                        }
                    )
                }
            }
            composable(Screen.Activity.route) {
                val viewModel: com.arclune.ui.activity.ActivityViewModel = hiltViewModel()
                com.arclune.ui.activity.ActivityScreen(
                    viewModel = viewModel,
                    onNavigateToDiscover = { navigatePrimary(Screen.Discover.route) },
                    onNavigateToPlaylists = { navigateSingleTop(Screen.Playlists.route) },
                    onPlaylistClick = { id -> navigateSingleTop(Screen.PlaylistDetail.routeFor(id)) },
                    onArtistClick = { topArtist ->
                        val artistName = topArtist.artistName.trim()
                        if (artistName.isNotBlank()) {
                            val resolvedId = viewModel.resolveArtistDetailId(topArtist)
                            if (!resolvedId.isNullOrBlank()) {
                                navigateSingleTop(Screen.ArtistDetail.routeFor(resolvedId))
                            } else if (!com.arclune.domain.catalog.canonical.CatalogCanonicalFactory.isPlaceholderName(artistName)) {
                                navigateSingleTop(Screen.Discover.routeFor(artistName))
                            }
                        }
                    },
                    onAlbumClick = { topAlbum ->
                        val albumName = topAlbum.albumName.trim()
                        if (albumName.isNotBlank()) {
                            val resolvedId = viewModel.resolveAlbumDetailId(topAlbum)
                            if (!resolvedId.isNullOrBlank()) {
                                navigateSingleTop(Screen.AlbumDetail.routeFor(resolvedId))
                            } else if (!com.arclune.domain.catalog.canonical.CatalogCanonicalFactory.isPlaceholderName(albumName)) {
                                navigateSingleTop(Screen.Discover.routeFor(albumName))
                            }
                        }
                    }
                )
            }
            composable(
                route = Screen.Search.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                    val viewModel: DiscoverViewModel = hiltViewModel()
                    DiscoverScreen(
                        viewModel = viewModel,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        showBackButton = true,
                        onNavigateBack = { navController.popBackStack() },
                        onNavigateToPlaylistDetail = { id -> navigateSingleTop(Screen.PlaylistDetail.routeFor(id)) },
                        onAlbumClick = { albumId ->
                            if (albumId.isNotBlank()) {
                                navigateSingleTop(Screen.AlbumDetail.routeFor(albumId))
                            }
                        },
                        onArtistClick = { artistId ->
                            if (artistId.isNotBlank()) {
                                navigateSingleTop(Screen.ArtistDetail.routeFor(artistId))
                            }
                        }
                    )
                }
            }
            composable(
                route = Screen.Downloads.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                val viewModel: DownloadsViewModel = hiltViewModel()
                DownloadsScreen(
                    viewModel = viewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.Player.route
            ) {
                LaunchedEffect(Unit) {
                    playerSheetState.expand()
                    navController.popBackStack()
                }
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
                    onNavigateToAbout = { navigateSingleTop(Screen.About.route) },
                    onNavigateToDownloads = { navigateSingleTop(Screen.Downloads.route) },
                    onNavigateToHelpCenter = { navigateSingleTop(Screen.HelpCenter.route) },
                    onNavigateToImportPlaylist = { navigateSingleTop(Screen.ImportPlaylist.route) },
                    onNavigateToPlaylists = { navigateSingleTop(Screen.Playlists.route) },
                    onNavigateToBookmarks = { navigateSingleTop(Screen.Bookmarks.route) },
                    onNavigateToSources = { navigateSingleTop(Screen.SourcesAndDiagnostics.route) }
                )
            }
            composable(
                route = Screen.HelpCenter.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                com.arclune.ui.settings.HelpCenterScreen(
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.SourcesAndDiagnostics.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                com.arclune.ui.settings.SourcesAndDiagnosticsScreen(
                    viewModel = hiltViewModel(),
                    onNavigateBack = { navController.popBackStack() }
                )
            }
            composable(
                route = Screen.ImportPlaylist.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                com.arclune.ui.playlists.ImportPlaylistScreen(
                    viewModel = hiltViewModel(),
                    onNavigateBack = { navController.popBackStack() },
                    onOpenImportedPlaylist = { playlistId ->
                        navController.navigate(Screen.PlaylistDetail.routeFor(playlistId)) {
                            popUpTo(Screen.ImportPlaylist.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    }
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
                route = Screen.Bookmarks.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                val vm: BookmarksViewModel = hiltViewModel()
                BookmarksScreen(
                    viewModel = vm,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToDiscover = { navigatePrimary(Screen.Discover.route) },
                    onAlbumClick = { albumId ->
                        if (albumId.isNotBlank()) navigateSingleTop(Screen.AlbumDetail.routeFor(albumId))
                    },
                    onArtistClick = { artistId ->
                        if (artistId.isNotBlank()) navigateSingleTop(Screen.ArtistDetail.routeFor(artistId))
                    },
                    onPlaylistClick = { playlistId ->
                        navigateSingleTop(Screen.PlaylistDetail.routeFor(playlistId))
                    }
                )
            }
            composable(
                route = Screen.Favorites.route,
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                val vm: BookmarksViewModel = hiltViewModel()
                BookmarksScreen(
                    viewModel = vm,
                    currentPlayingSongId = currentPlayingSongId,
                    isPlaying = isPlaying,
                    onNavigateBack = { navController.popBackStack() },
                    onNavigateToDiscover = { navigatePrimary(Screen.Discover.route) },
                    onAlbumClick = { albumId ->
                        if (albumId.isNotBlank()) navigateSingleTop(Screen.AlbumDetail.routeFor(albumId))
                    },
                    onArtistClick = { artistId ->
                        if (artistId.isNotBlank()) navigateSingleTop(Screen.ArtistDetail.routeFor(artistId))
                    },
                    onPlaylistClick = { playlistId ->
                        navigateSingleTop(Screen.PlaylistDetail.routeFor(playlistId))
                    }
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
                PlaylistsScreen(
                    viewModel = vm,
                    onPlaylistClick = { id -> navigateSingleTop(Screen.PlaylistDetail.routeFor(id)) },
                    onImportClick = { navigateSingleTop(Screen.ImportPlaylist.route) }
                )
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
            composable(
                route = Screen.AlbumDetail.route,
                arguments = listOf(
                    androidx.navigation.navArgument(Screen.AlbumDetail.ARG_ALBUM_ID) {
                        type = androidx.navigation.NavType.StringType
                    }
                ),
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                    val vm: AlbumDetailViewModel = hiltViewModel()
                    AlbumDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        onBack = { navController.popBackStack() },
                        onArtistClick = { artistId ->
                            if (artistId.isNotBlank()) {
                                navigateSingleTop(Screen.ArtistDetail.routeFor(artistId))
                            }
                        },
                        onAlbumClick = { editionAlbumId ->
                            if (editionAlbumId.isNotBlank()) {
                                navigateSingleTop(Screen.AlbumDetail.routeFor(editionAlbumId))
                            }
                        }
                    )
                }
            }
            composable(
                route = Screen.ArtistDetail.route,
                arguments = listOf(
                    androidx.navigation.navArgument(Screen.ArtistDetail.ARG_ARTIST_ID) {
                        type = androidx.navigation.NavType.StringType
                    }
                ),
                enterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { (it * 0.25f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                exitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) },
                popEnterTransition = { slideInHorizontally(animationSpec = ReducedMotionPolicy.detailEnterSpec(reducedMotion), initialOffsetX = { -(it * 0.15f).toInt() }) + fadeIn(animationSpec = ReducedMotionPolicy.peerEnterSpec(reducedMotion)) },
                popExitTransition = { slideOutHorizontally(animationSpec = ReducedMotionPolicy.detailExitSpec(reducedMotion), targetOffsetX = { (it * 0.25f).toInt() }) + fadeOut(animationSpec = ReducedMotionPolicy.peerExitSpec(reducedMotion)) }
            ) {
                CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this) {
                    val vm: ArtistDetailViewModel = hiltViewModel()
                    ArtistDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = currentPlayingSongId,
                        isPlaying = isPlaying,
                        onBack = { navController.popBackStack() },
                        onAlbumClick = { albumId ->
                            if (albumId.isNotBlank()) {
                                navigateSingleTop(Screen.AlbumDetail.routeFor(albumId))
                            }
                        }
                    )
                }
            }
        }
        }
    }

    // Persistent Unified Player Surface (Mini-Player collapsed <-> Full Player expanded)
    if (currentSong != null) {
        val collectionTargets by playerViewModel.collectionNavigationTargets.collectAsStateWithLifecycle()
        UnifiedPlayerSheet(
            playerSheetState = playerSheetState,
            currentSong = currentSong,
            isPlaying = isPlaying,
            isLoading = isLoading,
            playbackController = playerViewModel.playbackController,
            viewModel = playerViewModel,
            onOpenVisualizerSettings = {
                playerSheetState.collapse()
                navigateSingleTop(Screen.Settings.route)
            },
            onArtistClick = { artist ->
                playerSheetState.collapse()
                val resolvedArtistId = playerViewModel.resolveArtistDetailId(currentSong)
                    ?: collectionTargets.takeIf { it.songId == currentSong?.id }?.artistId
                if (!resolvedArtistId.isNullOrBlank()) {
                    navigateSingleTop(Screen.ArtistDetail.routeFor(resolvedArtistId))
                } else if (!com.arclune.domain.catalog.canonical.CatalogCanonicalFactory.isPlaceholderName(artist)) {
                    navigateSingleTop(Screen.Discover.routeFor(artist))
                }
            },
            onAlbumClick = { album ->
                playerSheetState.collapse()
                val resolvedAlbumId = playerViewModel.resolveAlbumDetailId(currentSong)
                    ?: collectionTargets.takeIf { it.songId == currentSong?.id }?.albumId
                if (!resolvedAlbumId.isNullOrBlank()) {
                    navigateSingleTop(Screen.AlbumDetail.routeFor(resolvedAlbumId))
                } else if (!com.arclune.domain.catalog.canonical.CatalogCanonicalFactory.isPlaceholderName(album)) {
                    navigateSingleTop(Screen.Discover.routeFor(album))
                }
            },
            showBottomBar = showBottomBar
        )
    }
}
}
}
}
}
}
