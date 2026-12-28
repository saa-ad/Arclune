package com.arclune.ui.home

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.HomeScreenSkeleton
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

/**
 * Arclune V3 — Cinematic + Editorial Hybrid Home Screen.
 *
 * Composition order:
 * A. Scroll-integrated Editorial Opening (branding, Search/Settings, time greeting)
 * B. Jump Back In (2-col resume grid for >= 4 tracks, horizontal strip for 1..3, hidden if empty)
 * C. Featured Spotlight (Most-interacted playlist -> Curated playlist -> Latest album)
 * D. Your Playlists (user-created playlists strictly ahead of curated playlists)
 * E. Albums (canonical navigation to AlbumDetail)
 * F. Artists (real artwork portraits with monogram fallback, navigation to ArtistDetail)
 * G. Picked for You (PlaylistRecommendationEngine over favorites/history, excluding recents)
 * H. Recently Added (dateAdded-ordered track rows with More menu & favorites)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    currentPlayingArtworkUri: Uri? = null,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToFavorites: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onAlbumClick: (String) -> Unit = { onNavigateToLibrary() },
    onArtistClick: (String) -> Unit = { onNavigateToLibrary() },
    onHomeReady: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val allPlaylists by viewModel.playlists.collectAsStateWithLifecycle()
    val playlistCovers by viewModel.playlistCovers.collectAsStateWithLifecycle()

    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var dataDialogSong by remember { mutableStateOf<Song?>(null) }

    val homeLoaded = !uiState.isLoading
    LaunchedEffect(homeLoaded) {
        if (homeLoaded) {
            onHomeReady()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.syncPermissionAndObserveIfNeeded()
    }

    val metrics = rememberHomeLayoutMetrics()
    val greeting = remember { resolveTimeGreeting() }
    val ambientArtworkUri = currentPlayingArtworkUri ?: uiState.featuredSpotlight?.artworkUri
    val listState = rememberLazyListState()
    val isScrolled by remember(listState) {
        derivedStateOf {
            listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 72
        }
    }
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val statusBarScrimAlpha by animateFloatAsState(
        targetValue = if (isScrolled) 0.88f else 0f,
        animationSpec = if (isReducedMotion) tween(0) else tween(200),
        label = "homeStatusBarScrim"
    )

    Box(modifier = modifier.fillMaxSize()) {
        HomeAtmosphere(
            ambientArtworkUri = ambientArtworkUri,
            backdropHeight = metrics.backdropHeight,
            modifier = Modifier.align(Alignment.TopCenter)
        )

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            val centeredModifier = Modifier
                .fillMaxWidth()
                .let {
                    if (metrics.effectiveMaxWidth != Dp.Unspecified) {
                        it.widthIn(max = metrics.effectiveMaxWidth)
                    } else {
                        it
                    }
                }
                .fillMaxSize()

            when {
                uiState.isLoading -> {
                    Column(
                        modifier = centeredModifier.verticalScroll(rememberScrollState())
                    ) {
                        HomeEditorialOpening(
                            greeting = greeting,
                            horizontalPadding = metrics.horizontalPadding,
                            onNavigateToSearch = onNavigateToSearch,
                            onNavigateToSettings = onNavigateToSettings
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        HomeScreenSkeleton(modifier = Modifier.fillMaxWidth())
                    }
                }

                else -> {
                    val isHomeRefreshing = uiState.remoteCatalogState is RemoteHomeCatalogState.Loading
                    com.arclune.ui.components.ArclunePullToRefreshBox(
                        isRefreshing = isHomeRefreshing,
                        onRefresh = {
                            viewModel.loadHomeData(force = true)
                            viewModel.retryRemoteCatalog()
                        },
                        modifier = centeredModifier
                    ) {
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                        // A. Scroll-integrated Editorial Opening
                        item(key = "editorial_opening") {
                            HomeEditorialOpening(
                                greeting = greeting,
                                horizontalPadding = metrics.horizontalPadding,
                                onNavigateToSearch = onNavigateToSearch,
                                onNavigateToSettings = onNavigateToSettings
                            )
                        }

                        // B. Jump Back In (Recent Playback History)
                        if (uiState.recentlyPlayed.isNotEmpty()) {
                            item(key = "jump_back_in_section") {
                                Column {
                                    HomeSectionHeader(
                                        title = "Jump Back In",
                                        horizontalPadding = metrics.horizontalPadding
                                    )
                                    if (uiState.recentlyPlayed.size >= 4) {
                                        val gridItems = uiState.recentlyPlayed.take(metrics.jumpBackInColumns * 2)
                                        val rows = gridItems.chunked(metrics.jumpBackInColumns)
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = metrics.horizontalPadding),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            rows.forEach { rowSongs ->
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                ) {
                                                    rowSongs.forEach { song ->
                                                        val isCurrent = currentPlayingSongId == song.id.value
                                                        JumpBackInTile(
                                                            song = song,
                                                            isCurrentSong = isCurrent,
                                                            isPlaying = isPlaying && isCurrent,
                                                            onClick = { viewModel.playSong(song, uiState.recentlyPlayed) },
                                                            onLongClick = { contextMenuSong = song },
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    }
                                                    repeat(metrics.jumpBackInColumns - rowSongs.size) {
                                                        Spacer(modifier = Modifier.weight(1f))
                                                    }
                                                }
                                            }
                                        }
                                    } else {
                                        val railState = rememberLazyListState()
                                        LazyRow(
                                            state = railState,
                                            flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                            modifier = Modifier.fillMaxWidth(),
                                            contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                                        ) {
                                            items(
                                                items = uiState.recentlyPlayed,
                                                key = { "recent_${it.id.value}" }
                                            ) { song ->
                                                val isCurrent = currentPlayingSongId == song.id.value
                                                EditorialTrackCard(
                                                    song = song,
                                                    cardSize = metrics.trackCardSize,
                                                    isCurrentSong = isCurrent,
                                                    isPlaying = isPlaying && isCurrent,
                                                    onClick = { viewModel.playSong(song, uiState.recentlyPlayed) },
                                                    onLongClick = { contextMenuSong = song }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // C. Featured Spotlight (Editorial Hero)
                        uiState.featuredSpotlight?.let { spotlight ->
                            item(key = "featured_spotlight") {
                                val isActiveSpotlight = isPlaying &&
                                    currentPlayingSongId != null &&
                                    currentPlayingSongId in spotlight.trackIds
                                FeaturedSpotlightHero(
                                    spotlight = spotlight,
                                    useSplitLayout = metrics.useSplitSpotlight,
                                    compactLandscape = metrics.compactLandscape,
                                    isActiveCollectionPlaying = isActiveSpotlight,
                                    onPlayClick = viewModel::playFeaturedSpotlight,
                                    onOpenClick = {
                                        when (spotlight) {
                                            is FeaturedSpotlight.PlaylistSpotlight ->
                                                onPlaylistClick(spotlight.playlist.id)
                                            is FeaturedSpotlight.AlbumSpotlight ->
                                                onAlbumClick(spotlight.remoteRouteId ?: spotlight.album.id.value)
                                        }
                                    },
                                    modifier = Modifier.padding(horizontal = metrics.horizontalPadding)
                                )
                            }
                        }

                        // D. Your Playlists (user playlists strictly before curated playlists)
                        if (uiState.displayedPlaylists.isNotEmpty()) {
                            item(key = "your_playlists_shelf") {
                                Column {
                                    HomeSectionHeader(
                                        title = "Your Playlists",
                                        horizontalPadding = metrics.horizontalPadding,
                                        actionText = "See All",
                                        onAction = onNavigateToPlaylists
                                    )
                                    val railState = rememberLazyListState()
                                    LazyRow(
                                        state = railState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        items(
                                            items = uiState.displayedPlaylists,
                                            key = { "playlist_${it.id}" }
                                        ) { playlist ->
                                            HomePlaylistCard(
                                                playlist = playlist,
                                                collageArtworks = playlistCovers[playlist.id].orEmpty(),
                                                cardSize = metrics.shelfCardSize,
                                                onClick = { onPlaylistClick(playlist.id) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // E. Albums (canonical navigation to AlbumDetail)
                        if (uiState.albums.isNotEmpty()) {
                            item(key = "albums_shelf") {
                                Column {
                                    HomeSectionHeader(
                                        title = "Albums",
                                        horizontalPadding = metrics.horizontalPadding,
                                        actionText = "See All",
                                        onAction = onNavigateToLibrary
                                    )
                                    val railState = rememberLazyListState()
                                    LazyRow(
                                        state = railState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        items(
                                            items = uiState.albums,
                                            key = { "album_${it.id.value}" }
                                        ) { album ->
                                            HomeAlbumCard(
                                                album = album,
                                                cardSize = metrics.shelfCardSize,
                                                onClick = { onAlbumClick(album.id.value) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // F. Artists (real artwork + monogram fallback -> ArtistDetail)
                        if (uiState.artists.isNotEmpty()) {
                            item(key = "artists_shelf") {
                                Column {
                                    HomeSectionHeader(
                                        title = "Artists",
                                        horizontalPadding = metrics.horizontalPadding,
                                        actionText = "See All",
                                        onAction = onNavigateToLibrary
                                    )
                                    val railState = rememberLazyListState()
                                    LazyRow(
                                        state = railState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        items(
                                            items = uiState.artists,
                                            key = { "artist_${it.id.value}" }
                                        ) { artist ->
                                            HomeArtistCard(
                                                artist = artist,
                                                artworkUri = uiState.artistArtworks[artist.id.value],
                                                avatarSize = metrics.artistAvatarSize,
                                                onClick = { onArtistClick(artist.id.value) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // G. Picked for You (derived via PlaylistRecommendationEngine from favorites + history)
                        if (uiState.recommendations.isNotEmpty()) {
                            item(key = "picked_for_you_shelf") {
                                Column {
                                    HomeSectionHeader(
                                        title = "Picked for You",
                                        subtitle = if (uiState.isColdStartRecommendations) {
                                            "From your library"
                                        } else {
                                            "From your library & recent listening"
                                        },
                                        horizontalPadding = metrics.horizontalPadding
                                    )
                                    val railState = rememberLazyListState()
                                    LazyRow(
                                        state = railState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        items(
                                            items = uiState.recommendations,
                                            key = { "picked_${it.id.value}" }
                                        ) { song ->
                                            val isCurrent = currentPlayingSongId == song.id.value
                                            EditorialTrackCard(
                                                song = song,
                                                cardSize = metrics.trackCardSize,
                                                isCurrentSong = isCurrent,
                                                isPlaying = isPlaying && isCurrent,
                                                onClick = { viewModel.playSong(song, uiState.recommendations) },
                                                onLongClick = { contextMenuSong = song }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // H. Recently Added (dateAdded descending, up to 5 tracks, visible More menu)
                        if (uiState.recentlyAddedSongs.isNotEmpty()) {
                            item(key = "recently_added_header") {
                                HomeSectionHeader(
                                    title = "Recently Added",
                                    horizontalPadding = metrics.horizontalPadding,
                                    actionText = "See All",
                                    onAction = onNavigateToLibrary
                                )
                            }
                            items(
                                items = uiState.recentlyAddedSongs,
                                key = { "added_${it.id.value}" }
                            ) { song ->
                                val isCurrent = currentPlayingSongId == song.id.value
                                val rowHorizontalInset = (metrics.horizontalPadding - ArcluneTheme.spacing.medium)
                                    .coerceAtLeast(0.dp)
                                SongItemRow(
                                    song = song,
                                    onClick = { viewModel.playSong(song, uiState.recentlyAddedSongs) },
                                    onLongClick = { contextMenuSong = song },
                                    onMoreClick = { contextMenuSong = song },
                                    showFavorite = !song.isPreviewOnly,
                                    isFavorite = song.matchesFavoriteIds(favoriteSongIds),
                                    onFavoriteToggle = { viewModel.toggleFavorite(song) },
                                    isPlaying = isPlaying && isCurrent,
                                    isSelected = isCurrent,
                                    isDownloaded = song.isDownloaded,
                                    modifier = Modifier.padding(horizontal = rowHorizontalInset)
                                )
                            }
                        }

                        // Inline local library prompt (non-blocking when audio permission missing or local library empty)
                        if (!uiState.hasPermission) {
                            item(key = "local_permission_notice") {
                                HomeLocalLibraryNoticeCard(
                                    icon = Icons.Outlined.LibraryMusic,
                                    title = "Offline Music Library",
                                    description = "Grant audio storage permission in Library to scan and play your device tracks.",
                                    actionLabel = "Open Library",
                                    onAction = onNavigateToLibrary,
                                    modifier = Modifier.padding(horizontal = metrics.horizontalPadding)
                                )
                            }
                        } else if (uiState.totalSongs == 0) {
                            item(key = "local_empty_notice") {
                                HomeLocalLibraryNoticeCard(
                                    icon = Icons.Outlined.MusicNote,
                                    title = "No local music found",
                                    description = "Add audio files on your device to play offline tracks alongside catalogue discovery.",
                                    actionLabel = "Open Library",
                                    onAction = onNavigateToLibrary,
                                    modifier = Modifier.padding(horizontal = metrics.horizontalPadding)
                                )
                            }
                        }

                        // I. Dedicated Remote Catalogue Discovery Shelves
                        if (uiState.remoteAlbums.isNotEmpty()) {
                            item(key = "discover_albums_shelf") {
                                Column {
                                    HomeSectionHeader(
                                        title = "Discover Albums",
                                        horizontalPadding = metrics.horizontalPadding
                                    )
                                    val railState = rememberLazyListState()
                                    LazyRow(
                                        state = railState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        items(
                                            items = uiState.remoteAlbums,
                                            key = { "remote_alb_${it.album.providerId}_${it.album.providerAlbumId}" }
                                        ) { item ->
                                            val displayAlbum = Album(
                                                id = MediaId(item.routeId ?: "${item.album.providerId}:${item.album.providerAlbumId}"),
                                                title = item.album.title,
                                                artist = item.album.artist,
                                                songCount = item.album.trackCount,
                                                artworkUri = item.album.artworkUrl?.takeIf { it.isNotBlank() }?.let {
                                                    try { Uri.parse(it) } catch (_: Throwable) { null }
                                                },
                                                year = item.album.year
                                            )
                                            HomeAlbumCard(
                                                album = displayAlbum,
                                                cardSize = metrics.shelfCardSize,
                                                enabled = item.routeId != null,
                                                subtitleOverride = "${item.album.artist} • ${item.providerLabel}",
                                                onClick = { item.routeId?.let(onAlbumClick) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (uiState.remoteArtists.isNotEmpty()) {
                            item(key = "discover_artists_shelf") {
                                Column {
                                    HomeSectionHeader(
                                        title = "Discover Artists",
                                        horizontalPadding = metrics.horizontalPadding
                                    )
                                    val railState = rememberLazyListState()
                                    LazyRow(
                                        state = railState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp)
                                    ) {
                                        items(
                                            items = uiState.remoteArtists,
                                            key = { "remote_art_${it.artist.providerId}_${it.artist.providerArtistId}" }
                                        ) { item ->
                                            val displayArtist = Artist(
                                                id = MediaId(item.routeId ?: "${item.artist.providerId}:${item.artist.providerArtistId}"),
                                                name = item.artist.name,
                                                songCount = item.artist.topTracks.size,
                                                albumCount = item.artist.albums.size
                                            )
                                            val artworkUri = item.artist.artworkUrl?.takeIf { it.isNotBlank() }?.let {
                                                try { Uri.parse(it) } catch (_: Throwable) { null }
                                            }
                                            HomeArtistCard(
                                                artist = displayArtist,
                                                artworkUri = artworkUri,
                                                avatarSize = metrics.artistAvatarSize,
                                                enabled = item.routeId != null,
                                                subtitleOverride = item.providerLabel,
                                                onClick = { item.routeId?.let(onArtistClick) }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (uiState.remoteTracks.isNotEmpty()) {
                            item(key = "fresh_tracks_shelf") {
                                val remoteQueue = uiState.remoteTracks.map { it.song }
                                Column {
                                    HomeSectionHeader(
                                        title = "Fresh Tracks",
                                        horizontalPadding = metrics.horizontalPadding
                                    )
                                    val railState = rememberLazyListState()
                                    LazyRow(
                                        state = railState,
                                        flingBehavior = rememberSnapFlingBehavior(lazyListState = railState),
                                        modifier = Modifier.fillMaxWidth(),
                                        contentPadding = PaddingValues(horizontal = metrics.horizontalPadding),
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        items(
                                            items = uiState.remoteTracks,
                                            key = { "remote_trk_${it.track.providerId}_${it.track.providerTrackId}" }
                                        ) { item ->
                                            val song = item.song
                                            val isCurrent = currentPlayingSongId == song.id.value
                                            val trackSubtitle = if (item.isPreviewOnly) {
                                                "${song.artist} • Preview"
                                            } else {
                                                "${song.artist} • ${item.providerLabel}"
                                            }
                                            EditorialTrackCard(
                                                song = song,
                                                cardSize = metrics.trackCardSize,
                                                isCurrentSong = isCurrent,
                                                isPlaying = isPlaying && isCurrent,
                                                subtitleText = trackSubtitle,
                                                onClick = { viewModel.playSong(song, remoteQueue) },
                                                onLongClick = { contextMenuSong = song }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        when (val remoteState = uiState.remoteCatalogState) {
                            is RemoteHomeCatalogState.Loading -> {
                                if (uiState.remoteAlbums.isEmpty() && uiState.remoteArtists.isEmpty() && uiState.remoteTracks.isEmpty()) {
                                    item(key = "remote_catalog_loading") {
                                        HomeRemoteStatusBanner(
                                            message = "Loading catalogue discovery…",
                                            modifier = Modifier.padding(horizontal = metrics.horizontalPadding)
                                        )
                                    }
                                }
                            }
                            is RemoteHomeCatalogState.PartialFailure -> {
                                item(key = "remote_catalog_partial") {
                                    HomeRemoteStatusBanner(
                                        message = "Some music providers could not be reached.",
                                        actionLabel = "Retry",
                                        onAction = viewModel::retryRemoteCatalog,
                                        modifier = Modifier.padding(horizontal = metrics.horizontalPadding)
                                    )
                                }
                            }
                            is RemoteHomeCatalogState.AllFailed -> {
                                item(key = "remote_catalog_failed") {
                                    HomeRemoteStatusBanner(
                                        message = remoteState.message,
                                        actionLabel = "Retry",
                                        onAction = viewModel::retryRemoteCatalog,
                                        modifier = Modifier.padding(horizontal = metrics.horizontalPadding)
                                    )
                                }
                            }
                            is RemoteHomeCatalogState.Idle,
                            is RemoteHomeCatalogState.Loaded -> Unit
                        }
                    }
                    }
                }
            }
        }

        // Scroll-triggered status bar contrast scrim + subtle soft bottom fade
        if (statusBarScrimAlpha > 0.01f) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsTopHeight(WindowInsets.statusBars)
                        .background(ArcluneTheme.colors.primaryBg.copy(alpha = statusBarScrimAlpha))
                )
                com.arclune.ui.components.TopEdgeFadeScrim(
                    height = 18.dp,
                    topAlpha = statusBarScrimAlpha
                )
            }
        }
    }

    // Song context menu dialog
    contextMenuSong?.let { song ->
        val songDownloads by viewModel.songDownloads.collectAsStateWithLifecycle()
        val observedFavorite by remember(song.id.value) {
            viewModel.observeIsFavorite(song.id)
        }.collectAsStateWithLifecycle(initialValue = false)
        val isFavorite = observedFavorite || song.matchesFavoriteIds(favoriteSongIds)
        val downloadState = remember(song, songDownloads) {
            viewModel.downloadMenuState(song)
        }
        val remoteSongs = uiState.remoteTracks.map { it.song }
        SongContextMenuDialog(
            song = song,
            isFavorite = isFavorite,
            downloadMenuState = downloadState,
            onDismiss = { contextMenuSong = null },
            onPlay = {
                val queue = when {
                    uiState.recentlyPlayed.any { it.id == song.id } -> uiState.recentlyPlayed
                    uiState.recommendations.any { it.id == song.id } -> uiState.recommendations
                    uiState.recentlyAddedSongs.any { it.id == song.id } -> uiState.recentlyAddedSongs
                    remoteSongs.any { it.id == song.id } -> remoteSongs
                    else -> listOf(song)
                }
                viewModel.playSong(song, queue)
            },
            onToggleFavorite = if (song.isPreviewOnly) null else {
                { viewModel.toggleFavorite(song) }
            },
            onAddToPlaylist = if (song.isPreviewOnly) null else {
                { songForPlaylistPicker = song }
            },
            onDownloadClick = { viewModel.downloadSong(song) },
            onViewData = { dataDialogSong = song }
        )
    }

    // Playlist picker dialog
    songForPlaylistPicker?.let { song ->
        AddToPlaylistDialog(
            playlists = allPlaylists,
            onPickFavorites = {
                viewModel.toggleFavorite(song)
                songForPlaylistPicker = null
            },
            onPickPlaylist = { playlistId ->
                viewModel.addSongToPlaylist(playlistId, song)
                songForPlaylistPicker = null
            },
            onCreatePlaylist = { name ->
                viewModel.createPlaylistAndAddSong(name, song)
                songForPlaylistPicker = null
            },
            onDismiss = { songForPlaylistPicker = null }
        )
    }

    // Song metadata dialog
    dataDialogSong?.let { song ->
        SongDataDialog(
            song = song,
            onDismiss = { dataDialogSong = null }
        )
    }
}
