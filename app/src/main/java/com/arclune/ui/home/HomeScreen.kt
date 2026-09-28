package com.arclune.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Album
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Album
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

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
    var expanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadHomeData()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "ARCLUNE",
                        style = MaterialTheme.typography.displayLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Light
                    )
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
                    containerColor = ArcluneTheme.colors.primaryBg
                )
            )
        }
    ) { innerPadding ->
        val adaptiveLayout = ArcluneTheme.adaptiveLayout
        val contentModifier = Modifier
            .fillMaxWidth()
            .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

        if (uiState.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = ArcluneTheme.colors.accent,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(36.dp)
                )
            }
        } else if (!uiState.hasPermission) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                EmptyState(
                    icon = Icons.Outlined.LibraryMusic,
                    title = "Offline Music Library",
                    description = "Grant audio storage permissions in the Library tab to scan and play your device tracks.",
                    actionLabel = "Open Library",
                    onAction = onNavigateToLibrary
                )
            }
        } else if (uiState.totalSongs == 0) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                EmptyState(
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
                    .padding(innerPadding)
                    .padding(horizontal = adaptiveLayout.horizontalPadding),
                contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
            ) {
                item {
                    LibrarySummaryCard(
                        totalSongs = uiState.totalSongs,
                        totalAlbums = uiState.totalAlbums,
                        totalArtists = uiState.totalArtists,
                        onClick = onNavigateToLibrary,
                        modifier = Modifier.padding(
                            horizontal = adaptiveLayout.horizontalPadding,
                            vertical = ArcluneTheme.spacing.small
                        )
                    )
                }

                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = adaptiveLayout.horizontalPadding, vertical = ArcluneTheme.spacing.small),
                        horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
                    ) {
                        androidx.compose.material3.Card(
                            modifier = Modifier.weight(1f).clickable(onClick = onNavigateToFavorites),
                            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ArcluneTheme.colors.secondaryBg)
                        ) {
                            Column(Modifier.padding(ArcluneTheme.spacing.medium)) {
                                Icon(Icons.Outlined.FavoriteBorder, contentDescription = null, tint = ArcluneTheme.colors.accent, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.height(ArcluneTheme.spacing.extraSmall))
                                Text("Favorites", style = MaterialTheme.typography.titleSmall, color = ArcluneTheme.colors.textPrimary)
                                Text("Your loved tracks", style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
                            }
                        }
                        androidx.compose.material3.Card(
                            modifier = Modifier.weight(1f).clickable(onClick = onNavigateToPlaylists),
                            colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ArcluneTheme.colors.secondaryBg)
                        ) {
                            Column(Modifier.padding(ArcluneTheme.spacing.medium)) {
                                Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.height(ArcluneTheme.spacing.extraSmall))
                                Text("Playlists", style = MaterialTheme.typography.titleSmall, color = ArcluneTheme.colors.textPrimary)
                                Text("Personal mixes", style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
                            }
                        }
                    }
                }

                if (uiState.albums.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
                        Text(
                            text = "Albums",
                            style = MaterialTheme.typography.titleLarge,
                            color = ArcluneTheme.colors.textPrimary,
                            modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding)
                        )
                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                        AlbumsHorizontalRow(
                            albums = uiState.albums,
                            onAlbumClick = onNavigateToLibrary
                        )
                    }
                }

                if (uiState.recentlyAddedSongs.isNotEmpty()) {
                    item {
                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.small))
                                .clickable { expanded = !expanded }
                                .padding(horizontal = adaptiveLayout.horizontalPadding, vertical = ArcluneTheme.spacing.small),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Available Songs (${uiState.recentlyAddedSongs.size})",
                                style = MaterialTheme.typography.titleLarge,
                                color = ArcluneTheme.colors.textPrimary
                            )
                            Icon(
                                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (expanded) "Collapse" else "Expand",
                                tint = ArcluneTheme.colors.textSecondary
                            )
                        }
                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                    }

                    item {
                        AnimatedVisibility(visible = expanded) {
                            Column {
                                uiState.recentlyAddedSongs.forEach { song ->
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

                if (uiState.recentlyPlayed.isNotEmpty()) {
                    val displayedRecent = uiState.recentlyPlayed.take(10)
                    item {
                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
                        Text(
                            text = "Recently Played",
                            style = MaterialTheme.typography.titleLarge,
                            color = ArcluneTheme.colors.textPrimary,
                            modifier = Modifier.padding(horizontal = adaptiveLayout.horizontalPadding)
                        )
                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    }
                    items(
                        items = displayedRecent,
                        key = { "history_${it.id.value}" }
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

@Composable
private fun LibrarySummaryCard(
    totalSongs: Int,
    totalAlbums: Int,
    totalArtists: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.medium))
            .background(ArcluneTheme.colors.secondaryBg)
            .border(
                width = 1.dp,
                color = ArcluneTheme.colors.border,
                shape = RoundedCornerShape(ArcluneTheme.cornerRadius.medium)
            )
            .clickable(onClick = onClick)
            .padding(ArcluneTheme.spacing.medium)
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Local Library",
                    style = MaterialTheme.typography.titleMedium,
                    color = ArcluneTheme.colors.textPrimary
                )
                Text(
                    text = "View all",
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.accent
                )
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
            tint = ArcluneTheme.colors.deepTwilight,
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
private fun AlbumsHorizontalRow(
    albums: List<Album>,
    onAlbumClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = ArcluneTheme.spacing.medium),
        horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.medium)
    ) {
        albums.forEach { album ->
            Column(
                modifier = Modifier
                    .width(120.dp)
                    .clickable(onClick = onAlbumClick)
            ) {
                ArcluneArtwork(
                    artworkUri = album.artworkUri,
                    contentDescription = album.title,
                    modifier = Modifier.size(120.dp)
                )
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.bodyMedium,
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
