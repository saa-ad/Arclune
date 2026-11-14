package com.arclune.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import com.arclune.ui.components.HomeScreenSkeleton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Album
import com.arclune.domain.model.Song
import com.arclune.ui.branding.ArcluneBrandVariant
import com.arclune.ui.branding.ArcluneSymbol
import com.arclune.ui.branding.ArcluneWordmark
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.CrimsonCard
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.PlaylistItemRow
import com.arclune.ui.components.PlaylistRowVariant
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.AtmosphericMeshBackground
import com.arclune.ui.theme.VignetteOverlay

/**
 * Phase 3 — Authoritative Editorial Home Screen (P3-001).
 *
 * Implements a cohesive Apple Music / iOS-inspired editorial hierarchy
 * utilizing the unified Premium Crimson design system:
 * - Wordmark brand header with quick Search and Settings actions.
 * - Hero "Continue Listening" card featuring rich artwork and playback controls.
 * - Horizontal editorial carousels:
 *   - Recently Played (116dp artwork cards)
 *   - Made for You / Recommendations (derived from active listening metadata)
 *   - Favorites (with dedicated "See All" entry)
 *   - Albums (with title, artist, and track counts)
 *   - Artists (circular avatars with song counts)
 *   - Playlists (dynamic artwork collages)
 * - Recently Added track list with reusable [SongItemRow] components.
 * - Responsive empty, loading, and permission states.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToSettings: () -> Unit = {},
    onNavigateToLibrary: () -> Unit = {},
    onNavigateToFavorites: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    onHomeReady: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val mostInteracted by viewModel.mostInteractedPlaylists.collectAsStateWithLifecycle()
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
        viewModel.loadHomeData()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = Color.Transparent,
        topBar = {
            HomeHeader(
                onNavigateToSearch = onNavigateToSearch,
                onNavigateToSettings = onNavigateToSettings
            )
        }
    ) { innerPadding ->
        val adaptiveLayout = ArcluneTheme.adaptiveLayout
        val contentModifier = Modifier
            .fillMaxWidth()
            .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            HomeAtmosphere(modifier = Modifier.fillMaxSize())

            if (uiState.isLoading) {
                HomeScreenSkeleton(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 16.dp)
                )
            } else if (!uiState.hasPermission) {
                Column(modifier = Modifier.fillMaxSize()) {
                    ArcluneEmptyState(
                        icon = Icons.Outlined.LibraryMusic,
                        title = "Offline Music Library",
                        description = "Grant audio storage permissions in the Library tab to scan and play your device tracks.",
                        actionLabel = "Open Library",
                        onAction = onNavigateToLibrary
                    )
                }
            } else if (uiState.totalSongs == 0) {
                Column(modifier = Modifier.fillMaxSize()) {
                    ArcluneEmptyState(
                        icon = Icons.Outlined.MusicNote,
                        title = "No local music found",
                        description = "Add audio files to your device storage to view and play them in Arclune.",
                        actionLabel = "Open Library",
                        onAction = onNavigateToLibrary
                    )
                }
            } else {
                LazyColumn(
                    modifier = contentModifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    // 1. Hero: Continue Listening
                    val continueSong = uiState.recentlyPlayed.firstOrNull() ?: uiState.recentlyAddedSongs.firstOrNull()
                    if (continueSong != null) {
                        item(key = "hero_continue_listening") {
                            Column {
                                HomeSectionTitle(title = "Continue Listening")
                                CrimsonCard(
                                    onClick = { viewModel.playSong(continueSong) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                                    ) {
                                        ArcluneArtwork(
                                            artworkUri = continueSong.artworkUri,
                                            contentDescription = continueSong.title,
                                            modifier = Modifier.size(56.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            variant = ArtworkVariant.STANDARD
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = continueSong.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = ArcluneTheme.colors.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = continueSong.artist,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = ArcluneTheme.colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        val isCurrentPlaying = isPlaying && currentPlayingSongId == continueSong.id.value
                                        CrimsonIconButton(
                                            onClick = { viewModel.playSong(continueSong) },
                                            icon = if (isCurrentPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                            contentDescription = if (isCurrentPlaying) "Pause" else "Play",
                                            size = 44.dp,
                                            iconSize = 22.dp
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 2. Recently Played Horizontal Carousel
                    if (uiState.recentlyPlayed.isNotEmpty()) {
                        val displayedRecent = uiState.recentlyPlayed.distinctBy { it.id.value }.take(10)
                        item(key = "recently_played_shelf") {
                            Column {
                                HomeSectionTitle(title = "Recently Played")
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(
                                        items = displayedRecent,
                                        key = { "recent_${it.id.value}" }
                                    ) { song ->
                                        Column(
                                            modifier = Modifier
                                                .width(116.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { viewModel.playSong(song) }
                                        ) {
                                            ArcluneArtwork(
                                                artworkUri = song.artworkUri,
                                                contentDescription = song.title,
                                                modifier = Modifier.size(116.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                variant = ArtworkVariant.CAROUSEL
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = song.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                                color = ArcluneTheme.colors.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = song.artist,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ArcluneTheme.colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 3. Made for You / Recommendations
                    if (uiState.recommendations.isNotEmpty()) {
                        item(key = "made_for_you_shelf") {
                            Column {
                                HomeSectionTitle(
                                    title = "Made for You",
                                    subtitle = "Based on your favorite music"
                                )
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(
                                        items = uiState.recommendations,
                                        key = { "rec_${it.id.value}" }
                                    ) { song ->
                                        Column(
                                            modifier = Modifier
                                                .width(116.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { viewModel.playSong(song) }
                                        ) {
                                            ArcluneArtwork(
                                                artworkUri = song.artworkUri,
                                                contentDescription = song.title,
                                                modifier = Modifier.size(116.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                variant = ArtworkVariant.CAROUSEL
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = song.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                                color = ArcluneTheme.colors.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = song.artist,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ArcluneTheme.colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 4. Favorites Shelf
                    if (uiState.favoriteSongs.isNotEmpty()) {
                        item(key = "favorites_shelf") {
                            Column {
                                HomeSectionTitle(
                                    title = "Favorites",
                                    onSeeAll = onNavigateToFavorites
                                )
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(
                                        items = uiState.favoriteSongs,
                                        key = { "fav_${it.id.value}" }
                                    ) { song ->
                                        Column(
                                            modifier = Modifier
                                                .width(116.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { viewModel.playSong(song) }
                                        ) {
                                            ArcluneArtwork(
                                                artworkUri = song.artworkUri,
                                                contentDescription = song.title,
                                                modifier = Modifier.size(116.dp),
                                                shape = RoundedCornerShape(14.dp),
                                                variant = ArtworkVariant.CAROUSEL
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = song.title,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                                color = ArcluneTheme.colors.textPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = song.artist,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ArcluneTheme.colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 5. Albums Shelf
                    if (uiState.albums.isNotEmpty()) {
                        item(key = "albums_shelf") {
                            Column {
                                HomeSectionTitle(
                                    title = "Albums",
                                    onSeeAll = onNavigateToLibrary
                                )
                                AlbumsRow(
                                    albums = uiState.albums,
                                    onAlbumClick = onNavigateToLibrary
                                )
                            }
                        }
                    }

                    // 6. Artists Shelf
                    if (uiState.artists.isNotEmpty()) {
                        item(key = "artists_shelf") {
                            Column {
                                HomeSectionTitle(
                                    title = "Artists",
                                    onSeeAll = onNavigateToLibrary
                                )
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(
                                        items = uiState.artists,
                                        key = { it.id.value }
                                    ) { artist ->
                                        Column(
                                            modifier = Modifier
                                                .width(84.dp)
                                                .clickable(onClick = onNavigateToLibrary),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(76.dp)
                                                    .clip(CircleShape)
                                                    .background(ArcluneTheme.colors.elevatedSurface)
                                                    .border(1.dp, ArcluneTheme.colors.frostedBorder, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Person,
                                                    contentDescription = artist.name,
                                                    tint = ArcluneTheme.colors.accent,
                                                    modifier = Modifier.size(34.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = artist.name,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                                color = ArcluneTheme.colors.textPrimary,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                            Text(
                                                text = "${artist.songCount} songs",
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = ArcluneTheme.colors.textSecondary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 7. Playlists Shelf
                    val displayedPlaylists = mostInteracted.map { it.playlist }.ifEmpty { playlists.take(4) }
                    if (displayedPlaylists.isNotEmpty()) {
                        item(key = "playlists_shelf") {
                            Column {
                                HomeSectionTitle(
                                    title = "Playlists",
                                    onSeeAll = onNavigateToPlaylists
                                )
                                LazyRow(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    items(
                                        items = displayedPlaylists,
                                        key = { it.id }
                                    ) { playlist ->
                                        PlaylistItemRow(
                                            playlist = playlist,
                                            onClick = { onPlaylistClick(playlist.id) },
                                            variant = PlaylistRowVariant.CAROUSEL,
                                            collageArtworks = playlistCovers[playlist.id].orEmpty()
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 8. Recently Added List
                    if (uiState.recentlyAddedSongs.isNotEmpty()) {
                        item(key = "recently_added_header") {
                            HomeSectionTitle(title = "Recently Added")
                        }
                        items(
                            items = uiState.recentlyAddedSongs,
                            key = { "added_${it.id.value}" }
                        ) { song ->
                            val isCurrent = currentPlayingSongId == song.id.value
                            SongItemRow(
                                song = song,
                                onClick = { viewModel.playSong(song) },
                                onLongClick = { contextMenuSong = song },
                                showFavorite = true,
                                isFavorite = song.id in favoriteSongIds,
                                onFavoriteToggle = { viewModel.toggleFavorite(song.id) },
                                isPlaying = isPlaying && isCurrent,
                                isSelected = isCurrent
                            )
                        }
                    }
                }
            }
        }
    }

    // Context menu dialog
    contextMenuSong?.let { song ->
        val downloadState = viewModel.downloadMenuState(song)
        SongContextMenuDialog(
            song = song,
            isFavorite = song.id in favoriteSongIds,
            downloadMenuState = downloadState,
            onDismiss = { contextMenuSong = null },
            onPlay = { viewModel.playSong(song) },
            onToggleFavorite = { viewModel.toggleFavorite(song.id) },
            onAddToPlaylist = { songForPlaylistPicker = song },
            onDownloadClick = { viewModel.downloadSong(song) },
            onViewData = { dataDialogSong = song }
        )
    }

    // Playlist picker dialog
    songForPlaylistPicker?.let { song ->
        AddToPlaylistDialog(
            playlists = playlists,
            onPickFavorites = {
                viewModel.toggleFavorite(song.id)
                songForPlaylistPicker = null
            },
            onPickPlaylist = { playlistId ->
                viewModel.addSongToPlaylist(playlistId, song.id)
                songForPlaylistPicker = null
            },
            onCreatePlaylist = { name ->
                viewModel.createPlaylistAndAddSong(name, song.id)
                songForPlaylistPicker = null
            },
            onDismiss = { songForPlaylistPicker = null }
        )
    }

    // Song data / metadata dialog
    dataDialogSong?.let { song ->
        SongDataDialog(
            song = song,
            onDismiss = { dataDialogSong = null }
        )
    }
}

/**
 * Editorial top header: Arclune brand symbol & wordmark, Search & Settings actions.
 */
@Composable
private fun HomeHeader(
    onNavigateToSearch: () -> Unit,
    onNavigateToSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            ArcluneSymbol(
                size = 28.dp,
                variant = ArcluneBrandVariant.CRIMSON
            )
            Spacer(modifier = Modifier.width(10.dp))
            ArcluneWordmark(
                fontSize = 20.sp,
                letterSpacing = 3.sp,
                color = ArcluneTheme.colors.textPrimary,
                fontWeight = FontWeight.Bold
            )
        }
        CrimsonIconButton(
            onClick = onNavigateToSearch,
            icon = Icons.Outlined.Search,
            contentDescription = "Search",
            size = 40.dp,
            iconSize = 20.dp
        )
        Spacer(modifier = Modifier.width(8.dp))
        CrimsonIconButton(
            onClick = onNavigateToSettings,
            icon = Icons.Outlined.Settings,
            contentDescription = "Settings",
            size = 40.dp,
            iconSize = 20.dp
        )
    }
}

/**
 * Crimson atmospheric mesh background behind Home content.
 */
@Composable
private fun HomeAtmosphere(modifier: Modifier = Modifier) {
    Box(modifier = modifier) {
        AtmosphericMeshBackground(
            modifier = Modifier.fillMaxSize(),
            colors = listOf(
                ArcluneTheme.colors.primaryBg.copy(alpha = 0.85f),
                ArcluneTheme.colors.deep.copy(alpha = 0.35f),
                Color.Transparent
            ),
            centerOffset = androidx.compose.ui.geometry.Offset(0.15f, 0.05f),
            radiusFraction = 0.95f
        )
        VignetteOverlay(
            modifier = Modifier.fillMaxSize(),
            startAlpha = 0f,
            midAlpha = 0.15f,
            endAlpha = 0.60f
        )
    }
}

/**
 * Editorial section header with optional subtitle and See All button.
 */
@Composable
private fun HomeSectionTitle(
    title: String,
    subtitle: String? = null,
    onSeeAll: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f, fill = false)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ArcluneTheme.colors.textPrimary
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.textSecondary
                )
            }
        }
        if (onSeeAll != null) {
            Text(
                text = "See All",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}

/**
 * Horizontal albums carousel with rounded artwork, album title, and artist subtitle.
 */
@Composable
private fun AlbumsRow(
    albums: List<Album>,
    onAlbumClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        contentPadding = PaddingValues(vertical = 4.dp)
    ) {
        items(
            items = albums,
            key = { it.id.value }
        ) { album ->
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onAlbumClick)
            ) {
                ArcluneArtwork(
                    artworkUri = album.artworkUri,
                    contentDescription = album.title,
                    modifier = Modifier.size(120.dp),
                    shape = RoundedCornerShape(14.dp),
                    variant = ArtworkVariant.CAROUSEL
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = ArcluneTheme.colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = album.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
