package com.arclune.ui.home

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
import androidx.compose.material.icons.outlined.ChevronRight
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import com.arclune.ui.components.ArcluneSectionHeader
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.CardVariant
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.components.TornPaperArtwork
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.AtmosphericMeshBackground
import com.arclune.ui.theme.PaperTextureOverlay
import com.arclune.ui.theme.TapeStrip
import com.arclune.ui.theme.VignetteOverlay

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
    var tracksExpanded by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        viewModel.loadHomeData()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = {
                    HomeWordmark()
                },
                actions = {
                    IconButton(onClick = onNavigateToSearch) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search",
                            tint = ArcluneTheme.colors.textSecondary
                        )
                    }
                    IconButton(onClick = onNavigateToSettings) {
                        Icon(
                            imageVector = Icons.Outlined.Settings,
                            contentDescription = "Settings",
                            tint = ArcluneTheme.colors.textSecondary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent
                )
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
                        modifier = Modifier.size(36.dp)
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
                LazyColumn(
                    modifier = contentModifier
                        .fillMaxSize()
                        .padding(horizontal = adaptiveLayout.horizontalPadding),
                    contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
                ) {
                    item {
                        CollectionHeroCard(
                            totalSongs = uiState.totalSongs,
                            totalAlbums = uiState.totalAlbums,
                            totalArtists = uiState.totalArtists,
                            onClick = onNavigateToLibrary,
                            modifier = Modifier.padding(
                                vertical = ArcluneTheme.spacing.small
                            )
                        )
                    }

                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = ArcluneTheme.spacing.small),
                            horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
                        ) {
                            Box(Modifier.weight(1f)) {
                                QuickActionCard(
                                    icon = Icons.Outlined.FavoriteBorder,
                                    title = "Favorites",
                                    subtitle = "Your loved tracks",
                                    iconTint = ArcluneTheme.colors.accent,
                                    onClick = onNavigateToFavorites
                                )
                            }
                            Box(Modifier.weight(1f)) {
                                QuickActionCard(
                                    icon = Icons.Outlined.QueueMusic,
                                    title = "Playlists",
                                    subtitle = "Personal mixes",
                                    iconTint = ArcluneTheme.colors.accent,
                                    onClick = onNavigateToPlaylists
                                )
                            }
                        }
                    }

                    if (uiState.recentlyPlayed.isNotEmpty()) {
                        item {
                            ArcluneSectionHeader(
                                title = "Recently played",
                                actionText = "See all",
                                onAction = onNavigateToLibrary,
                                modifier = Modifier.padding(
                                    top = ArcluneTheme.spacing.medium,
                                    bottom = ArcluneTheme.spacing.small
                                )
                            )
                        }
                        item {
                            RecentlyPlayedRail(
                                songs = uiState.recentlyPlayed,
                                currentPlayingSongId = currentPlayingSongId,
                                isPlaying = isPlaying,
                                onSongClick = viewModel::playSong
                            )
                        }
                    }

                    if (uiState.albums.isNotEmpty()) {
                        item {
                            ArcluneSectionHeader(
                                title = "Albums",
                                actionText = "See all",
                                onAction = onNavigateToLibrary,
                                modifier = Modifier.padding(
                                    top = ArcluneTheme.spacing.medium,
                                    bottom = ArcluneTheme.spacing.small
                                )
                            )
                        }
                        item {
                            AlbumsRail(
                                albums = uiState.albums,
                                currentPlayingSongId = currentPlayingSongId,
                                isPlaying = isPlaying,
                                onAlbumClick = onNavigateToLibrary
                            )
                        }
                    }

                    if (uiState.recentlyAddedSongs.isNotEmpty()) {
                        item {
                            ArcluneSectionHeader(
                                title = "Available Songs (${uiState.recentlyAddedSongs.size})",
                                actionText = if (tracksExpanded) "Hide" else "Show",
                                onAction = { tracksExpanded = !tracksExpanded },
                                modifier = Modifier.padding(
                                    top = ArcluneTheme.spacing.medium,
                                    bottom = ArcluneTheme.spacing.small
                                )
                            )
                        }
                        if (tracksExpanded) {
                            items(
                                items = uiState.recentlyAddedSongs,
                                key = { it.id.value }
                            ) { song ->
                                SongItemRow(
                                    song = song,
                                    onClick = { viewModel.playSong(song) },
                                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                    isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD
                                )
                            }
                        }
                    }
                }
            }
        }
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
private fun HomeWordmark() {
    if (ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH) {
        Text(
            text = "Arclune",
            style = ArcluneTheme.typography.handwrittenLarge,
            color = ArcluneTheme.colors.textPrimary
        )
    } else {
        Text(
            text = "Arclune",
            style = MaterialTheme.typography.titleLarge,
            color = ArcluneTheme.colors.textPrimary,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.4.sp
        )
    }
}

/**
 * Collection hero: totals + entry into Library.
 * Dark themes: elevated atmospheric card. Sketch: layered paper card with tape.
 */
@Composable
private fun CollectionHeroCard(
    totalSongs: Int,
    totalAlbums: Int,
    totalArtists: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    ArcluneCard(
        variant = if (isSketch) CardVariant.PAPER else CardVariant.ELEVATED,
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ArcluneTheme.spacing.medium)
        ) {
            if (isSketch) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    TapeStrip(width = 64.dp, angle = -4f)
                }
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = if (isSketch) "My collection" else "Local Library",
                    style = if (isSketch) ArcluneTheme.typography.handwrittenMedium
                    else MaterialTheme.typography.titleMedium,
                    color = ArcluneTheme.colors.textPrimary
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "View all",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.accent
                    )
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(ArcluneTheme.dimensions.iconSmall)
                    )
                }
            }

            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.large)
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
        horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.extraSmall)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent,
            modifier = Modifier.size(ArcluneTheme.dimensions.iconSmall)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textSecondary
        )
    }
}

@Composable
private fun QuickActionCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    iconTint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    ArcluneCard(
        variant = if (isSketch) CardVariant.PAPER else CardVariant.OUTLINE,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(ArcluneTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(24.dp))
                Column {
                    Text(
                        title,
                        style = if (isSketch) ArcluneTheme.typography.handwrittenSmall
                        else MaterialTheme.typography.titleSmall,
                        color = ArcluneTheme.colors.textPrimary
                    )
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(ArcluneTheme.dimensions.iconSmall)
            )
        }
    }
}

/**
 * Recently-played artwork rail (design-sheet Home pattern).
 * Sketch uses torn-paper frames; dark themes use carousel artwork + accent ring.
 */
@Composable
private fun RecentlyPlayedRail(
    songs: List<Song>,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onSongClick: (Song) -> Unit
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = ArcluneTheme.spacing.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.medium)
    ) {
        items(
            items = songs,
            key = { it.id.value }
        ) { song ->
            val active = isPlaying && currentPlayingSongId == song.id.value
            Column(
                modifier = Modifier
                    .width(128.dp)
                    .clickable(onClick = { onSongClick(song) })
            ) {
                if (isSketch) {
                    TornPaperArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = song.title,
                        modifier = Modifier.size(128.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(128.dp)
                            .then(
                                if (active) Modifier.border(
                                    width = 1.5.dp,
                                    color = ArcluneTheme.colors.accent,
                                    shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium)
                                ) else Modifier
                            )
                    ) {
                        ArcluneArtwork(
                            artworkUri = song.artworkUri,
                            contentDescription = song.title,
                            modifier = Modifier.fillMaxSize(),
                            variant = ArtworkVariant.CAROUSEL
                        )
                    }
                }
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (active) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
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

@Composable
private fun AlbumsRail(
    albums: List<Album>,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onAlbumClick: () -> Unit
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(vertical = ArcluneTheme.spacing.extraSmall),
        horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.medium)
    ) {
        items(
            items = albums,
            key = { "${it.title}::${it.artist}" }
        ) { album ->
            Column(
                modifier = Modifier
                    .width(140.dp)
                    .clickable(onClick = onAlbumClick)
            ) {
                if (isSketch) {
                    TornPaperArtwork(
                        artworkUri = album.artworkUri,
                        contentDescription = album.title,
                        modifier = Modifier.size(140.dp)
                    )
                } else {
                    ArcluneArtwork(
                        artworkUri = album.artworkUri,
                        contentDescription = album.title,
                        modifier = Modifier.size(140.dp),
                        variant = ArtworkVariant.CAROUSEL
                    )
                }
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = album.artist,
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}
