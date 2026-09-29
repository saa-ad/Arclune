package com.arclune.ui.home

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Album
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneCard
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.AtmosphericMeshBackground
import com.arclune.ui.theme.PaperTextureOverlay
import com.arclune.ui.theme.VignetteOverlay

/**
 * Hybrid Home screen: ORIGINAL Arclune geometry (bfc8015) composed with
 * NEW Crimson components.
 *
 * Restored original hierarchy: header → library summary card →
 * Favorites/Playlists pair → Albums horizontal row → Available Songs
 * (collapsed expander) → Recently Played vertical song list.
 * Rails dashboard removed. Long-press opens the shared song context menu;
 * short tap plays.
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
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var dataDialogSong by remember { mutableStateOf<Song?>(null) }

    LaunchedEffect(Unit) {
        viewModel.loadHomeData()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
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
            // Theme-driven atmosphere behind all Home content
            HomeAtmosphere(modifier = Modifier.fillMaxSize())

            if (uiState.isLoading) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = ArcluneTheme.colors.accent,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(32.dp)
                    )
                }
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
                        description = "Add audio files to your device storage to view them in ARCLUNE.",
                        actionLabel = "Open Library",
                        onAction = onNavigateToLibrary
                    )
                }
            } else {
                // Original default: Available Songs starts collapsed.
                var songsExpanded by remember { mutableStateOf(false) }
                LazyColumn(
                    modifier = contentModifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    // 1. Library summary card (original position).
                    item {
                        LibrarySummaryCard(
                            totalSongs = uiState.totalSongs,
                            totalAlbums = uiState.totalAlbums,
                            totalArtists = uiState.totalArtists,
                            onClick = onNavigateToLibrary,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }

                    // 2. Favorites / Playlists pair (original position).
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            HomeActionCard(
                                icon = Icons.Outlined.FavoriteBorder,
                                title = "Favorites",
                                subtitle = "Your loved tracks",
                                onClick = onNavigateToFavorites,
                                modifier = Modifier.weight(1f)
                            )
                            HomeActionCard(
                                icon = Icons.Outlined.QueueMusic,
                                title = "Playlists",
                                subtitle = "Personal mixes",
                                onClick = onNavigateToPlaylists,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // 3. Albums horizontal row (original position/geometry).
                    if (uiState.albums.isNotEmpty()) {
                        item {
                            HomeSectionTitle(title = "Albums")
                        }
                        item {
                            AlbumsRow(
                                albums = uiState.albums,
                                onAlbumClick = onNavigateToLibrary
                            )
                        }
                    }

                    // 4. Available Songs collapsed expander (original position).
                    if (uiState.recentlyAddedSongs.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { songsExpanded = !songsExpanded }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Available Songs (${uiState.recentlyAddedSongs.size})",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold
                                    ),
                                    color = ArcluneTheme.colors.textPrimary
                                )
                                Icon(
                                    imageVector = if (songsExpanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                    contentDescription = if (songsExpanded) "Collapse" else "Expand",
                                    tint = ArcluneTheme.colors.textSecondary
                                )
                            }
                        }
                        if (songsExpanded) {
                            items(
                                items = uiState.recentlyAddedSongs,
                                key = { it.id.value }
                            ) { song ->
                                SongItemRow(
                                    song = song,
                                    onClick = { viewModel.playSong(song) },
                                    onLongClick = { contextMenuSong = song },
                                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                    isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD
                                )
                            }
                        }
                    }

                    // 5. Recently Played vertical song list (original position).
                    if (uiState.recentlyPlayed.isNotEmpty()) {
                        val displayedRecent = uiState.recentlyPlayed.take(10)
                        item {
                            HomeSectionTitle(title = "Recently Played")
                        }
                        items(
                            items = displayedRecent,
                            key = { "history_${it.id.value}" }
                        ) { song ->
                            SongItemRow(
                                song = song,
                                onClick = { viewModel.playSong(song) },
                                onLongClick = { contextMenuSong = song },
                                isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD
                            )
                        }
                    }
                }
            }
        }

        // Long-press song context menu (shared implementation) + metadata.
        // Short tap still plays; long press opens the existing context UI.
        val menuSong = contextMenuSong
        if (menuSong != null) {
            SongContextMenuDialog(
                song = menuSong,
                isFavorite = favoriteSongIds.contains(menuSong.id),
                onDismiss = { contextMenuSong = null },
                onPlay = { viewModel.playSong(menuSong) },
                onToggleFavorite = { viewModel.toggleFavorite(menuSong.id) },
                onViewData = {
                    dataDialogSong = menuSong
                    contextMenuSong = null
                }
            )
        }
        val detailsSong = dataDialogSong
        if (detailsSong != null) {
            SongDataDialog(
                song = detailsSong,
                onDismiss = { dataDialogSong = null }
            )
        }
    }
}

/**
 * Compact Arclune header: wordmark + search + settings actions.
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
            .height(52.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HomeWordmark(modifier = Modifier.weight(1f))
        CrimsonIconButton(
            onClick = onNavigateToSearch,
            icon = Icons.Outlined.Search,
            contentDescription = "Search",
            size = 36.dp,
            iconSize = 18.dp
        )
        Spacer(modifier = Modifier.width(8.dp))
        CrimsonIconButton(
            onClick = onNavigateToSettings,
            icon = Icons.Outlined.Settings,
            contentDescription = "Settings",
            size = 36.dp,
            iconSize = 18.dp
        )
    }
}

/**
 * Theme-driven Home atmosphere. Same composition slot, three visual languages:
 * Crimson/Midnight get a restrained top glow + vignette; Sketch gets paper texture.
 */
@Composable
private fun HomeAtmosphere(modifier: Modifier = Modifier) {
    when (ArcluneTheme.config.variant) {
        ArcluneThemeVariant.CRIMSON -> {
            Box(modifier = modifier) {
                AtmosphericMeshBackground(
                    modifier = Modifier.fillMaxSize(),
                    colors = listOf(
                        ArcluneTheme.colors.deep.copy(alpha = 0.45f),
                        ArcluneTheme.colors.accent.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    centerOffset = androidx.compose.ui.geometry.Offset(0.5f, 0.10f),
                    radiusFraction = 1.0f
                )
                VignetteOverlay(
                    modifier = Modifier.fillMaxSize(),
                    startAlpha = 0f,
                    midAlpha = 0.35f,
                    endAlpha = 0.85f
                )
            }
        }
        ArcluneThemeVariant.MIDNIGHT -> {
            Box(modifier = modifier) {
                AtmosphericMeshBackground(
                    modifier = Modifier.fillMaxSize(),
                    colors = listOf(
                        ArcluneTheme.colors.deep.copy(alpha = 0.50f),
                        ArcluneTheme.colors.tealAccent.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    centerOffset = androidx.compose.ui.geometry.Offset(0.85f, 0.08f),
                    radiusFraction = 1.1f
                )
                VignetteOverlay(
                    modifier = Modifier.fillMaxSize(),
                    startAlpha = 0f,
                    midAlpha = 0.30f,
                    endAlpha = 0.80f
                )
            }
        }
        ArcluneThemeVariant.SKETCH -> {
            PaperTextureOverlay(
                modifier = modifier,
                intensity = 0.05f
            )
        }
    }
}

/**
 * Design-sheet wordmark: compact brand title. Sketch uses the handwritten voice.
 */
@Composable
private fun HomeWordmark(modifier: Modifier = Modifier) {
    if (ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH) {
        Text(
            text = "Arclune",
            style = ArcluneTheme.typography.handwrittenLarge,
            color = ArcluneTheme.colors.textPrimary,
            modifier = modifier
        )
    } else {
        Text(
            text = "ARCLUNE",
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            ),
            color = ArcluneTheme.colors.textPrimary,
            modifier = modifier
        )
    }
}

/**
 * Section title in the original hierarchy position, Crimson type treatment.
 */
@Composable
private fun HomeSectionTitle(
    title: String,
    modifier: Modifier = Modifier
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold
        ),
        color = ArcluneTheme.colors.textPrimary,
        modifier = modifier.padding(vertical = 8.dp)
    )
}

/**
 * Library summary card: original position/content, Crimson card treatment.
 */
@Composable
private fun LibrarySummaryCard(
    totalSongs: Int,
    totalAlbums: Int,
    totalArtists: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ArcluneCard(
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Local Library",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = ArcluneTheme.colors.textPrimary
                )
                Text(
                    text = "View all",
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.accent
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                StatItem(icon = Icons.Outlined.MusicNote, label = "$totalSongs Tracks")
                StatItem(icon = Icons.Outlined.Album, label = "$totalAlbums Albums")
                StatItem(icon = Icons.Outlined.Person, label = "$totalArtists Artists")
            }
        }
    }
}

@Composable
private fun StatItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
            color = ArcluneTheme.colors.textSecondary
        )
    }
}

/**
 * Favorites/Playlists pair card: original position, Crimson card treatment.
 */
@Composable
private fun HomeActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    ArcluneCard(
        onClick = onClick,
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textMuted
            )
        }
    }
}

/**
 * Albums horizontal row: original geometry (120dp artwork + left-aligned
 * title/artist), new Crimson rounded artwork treatment.
 */
@Composable
private fun AlbumsRow(
    albums: List<Album>,
    onAlbumClick: () -> Unit
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(
            items = albums,
            key = { "${it.title}::${it.artist}" }
        ) { album ->
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .clickable(onClick = onAlbumClick)
            ) {
                ArcluneArtwork(
                    artworkUri = album.artworkUri,
                    contentDescription = album.title,
                    modifier = Modifier.size(120.dp),
                    shape = RoundedCornerShape(12.dp),
                    variant = ArtworkVariant.CAROUSEL
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = ArcluneTheme.colors.textPrimary,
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
