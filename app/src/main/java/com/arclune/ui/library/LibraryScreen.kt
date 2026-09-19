package com.arclune.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.ui.components.AlbumItemRow
import com.arclune.ui.components.ArtistItemRow
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToFavorites: () -> Unit = {},
    onNavigateToPlaylists: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onPermissionResult(isGranted)
    }

    LaunchedEffect(Unit) {
        viewModel.checkPermissionAndLoad()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Library",
                        style = MaterialTheme.typography.displayLarge,
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.Light
                    )
                },
                actions = {
                    IconButton(onClick = onNavigateToSearch) {
                        Icon(
                            imageVector = Icons.Outlined.Search,
                            contentDescription = "Search Library",
                            tint = ArcluneTheme.colors.textSecondary
                        )
                    }
                    IconButton(onClick = viewModel::refresh) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh Library",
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
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Personal library entry points — additive, not replacing tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
                horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
            ) {
                androidx.compose.material3.Card(
                    modifier = Modifier.weight(1f).clickable(onClick = onNavigateToFavorites),
                    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ArcluneTheme.colors.secondaryBg)
                ) {
                    Column(Modifier.padding(ArcluneTheme.spacing.small)) {
                        Icon(Icons.Outlined.Favorite, contentDescription = null, tint = ArcluneTheme.colors.accent, modifier = Modifier.size(16.dp))
                        Text("Favorites", style = MaterialTheme.typography.labelMedium, color = ArcluneTheme.colors.textPrimary)
                    }
                }
                androidx.compose.material3.Card(
                    modifier = Modifier.weight(1f).clickable(onClick = onNavigateToPlaylists),
                    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ArcluneTheme.colors.secondaryBg)
                ) {
                    Column(Modifier.padding(ArcluneTheme.spacing.small)) {
                        Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(16.dp))
                        Text("Playlists", style = MaterialTheme.typography.labelMedium, color = ArcluneTheme.colors.textPrimary)
                    }
                }
            }
            TabRow(
                selectedTabIndex = uiState.selectedTab.ordinal,
                containerColor = ArcluneTheme.colors.primaryBg,
                contentColor = ArcluneTheme.colors.accent,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[uiState.selectedTab.ordinal]),
                        color = ArcluneTheme.colors.accent
                    )
                }
            ) {
                LibraryTab.entries.forEach { tab ->
                    Tab(
                        selected = uiState.selectedTab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        text = {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = if (uiState.selectedTab == tab) {
                                    ArcluneTheme.colors.accent
                                } else {
                                    ArcluneTheme.colors.textSecondary
                                }
                            )
                        }
                    )
                }
            }

            when (val state = uiState.contentState) {
                is LibraryContentState.Loading -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(ArcluneTheme.spacing.large),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            color = ArcluneTheme.colors.accent,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                }

                is LibraryContentState.PermissionRequired -> {
                    EmptyState(
                        icon = Icons.Outlined.Folder,
                        title = "Audio Permission Required",
                        description = "ARCLUNE is an offline music player. Permission to read audio on your device is needed to build your local library.",
                        actionLabel = "Grant Access",
                        onAction = {
                            val permission = viewModel.permissionManager.getRequiredAudioPermission()
                            permissionLauncher.launch(permission)
                        }
                    )
                }

                is LibraryContentState.PermissionDenied -> {
                    EmptyState(
                        icon = Icons.Outlined.Lock,
                        title = "Permission Denied",
                        description = "Storage access was denied. ARCLUNE requires audio permission to display your local songs.",
                        actionLabel = "Try Again",
                        onAction = {
                            val permission = viewModel.permissionManager.getRequiredAudioPermission()
                            permissionLauncher.launch(permission)
                        }
                    )
                }

                is LibraryContentState.Empty -> {
                    EmptyState(
                        icon = Icons.Outlined.MusicNote,
                        title = "No music found on device",
                        description = "Add audio files to your device storage to view and manage them in ARCLUNE.",
                        actionLabel = "Scan Again",
                        onAction = viewModel::refresh
                    )
                }

                is LibraryContentState.Error -> {
                    EmptyState(
                        icon = Icons.Outlined.MusicNote,
                        title = "Unable to load library",
                        description = state.message,
                        actionLabel = "Retry",
                        onAction = viewModel::refresh
                    )
                }

                is LibraryContentState.Loaded -> {
                    when (uiState.selectedTab) {
                        LibraryTab.SONGS -> {
                            SongsTabContent(
                                songs = state.songs,
                                currentSort = uiState.sortOption,
                                onSortSelected = viewModel::setSortOption,
                                onSongClick = viewModel::playSong
                            )
                        }

                        LibraryTab.ALBUMS -> {
                            AlbumsTabContent(
                                albums = state.albums
                            )
                        }

                        LibraryTab.ARTISTS -> {
                            ArtistsTabContent(
                                artists = state.artists
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SongsTabContent(
    songs: List<com.arclune.domain.model.Song>,
    currentSort: SongSortOption,
    onSortSelected: (SongSortOption) -> Unit,
    onSongClick: (com.arclune.domain.model.Song) -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(
                    horizontal = ArcluneTheme.spacing.medium,
                    vertical = ArcluneTheme.spacing.small
                ),
            horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small)
        ) {
            SongSortOption.entries.forEach { option ->
                val isSelected = currentSort == option
                FilterChip(
                    selected = isSelected,
                    onClick = { onSortSelected(option) },
                    label = {
                        Text(
                            text = option.displayName,
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = ArcluneTheme.colors.secondaryBg,
                        labelColor = ArcluneTheme.colors.textSecondary,
                        selectedContainerColor = ArcluneTheme.colors.elevatedSurface,
                        selectedLabelColor = ArcluneTheme.colors.accent
                    ),
                    border = FilterChipDefaults.filterChipBorder(
                        enabled = true,
                        selected = isSelected,
                        borderColor = if (isSelected) ArcluneTheme.colors.accent else ArcluneTheme.colors.border,
                        selectedBorderColor = ArcluneTheme.colors.accent
                    )
                )
            }
        }

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
        ) {
            items(
                items = songs,
                key = { it.id.value }
            ) { song ->
                SongItemRow(
                    song = song,
                    onClick = { onSongClick(song) }
                )
            }
        }
    }
}

@Composable
private fun AlbumsTabContent(
    albums: List<com.arclune.domain.model.Album>
) {
    if (albums.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.MusicNote,
            title = "No albums found",
            description = "Album metadata will be grouped from your tracks automatically."
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
        ) {
            items(
                items = albums,
                key = { it.id.value }
            ) { album ->
                AlbumItemRow(album = album)
            }
        }
    }
}

@Composable
private fun ArtistsTabContent(
    artists: List<com.arclune.domain.model.Artist>
) {
    if (artists.isEmpty()) {
        EmptyState(
            icon = Icons.Outlined.MusicNote,
            title = "No artists found",
            description = "Artist metadata will be organized from your tracks automatically."
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
        ) {
            items(
                items = artists,
                key = { it.id.value }
            ) { artist ->
                ArtistItemRow(artist = artist)
            }
        }
    }
}
