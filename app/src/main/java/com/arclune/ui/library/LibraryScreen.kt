package com.arclune.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.AlbumItemRow
import com.arclune.ui.components.ArtistItemRow
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArcluneSectionHeader
import com.arclune.ui.components.ArcluneDivider
import com.arclune.ui.components.PlaylistItemRow
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onNavigateToSearch: () -> Unit = {},
    onNavigateToFavorites: () -> Unit = {},
    onPlaylistClick: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()

    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var songForDataDialog by remember { mutableStateOf<Song?>(null) }
    var songToDeleteConfirm by remember { mutableStateOf<Song?>(null) }
    var showCreatePlaylistForSong by remember { mutableStateOf<Song?>(null) }
    var newPlaylistName by remember { mutableStateOf("") }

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
        val adaptiveLayout = ArcluneTheme.adaptiveLayout
        val contentModifier = Modifier
            .fillMaxWidth()
            .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

        Column(
            modifier = contentModifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = adaptiveLayout.horizontalPadding)
        ) {
            // Favorites entry card
            QuickEntryCard(
                icon = Icons.Outlined.Favorite,
                title = "Favorites",
                subtitle = "Your loved tracks",
                iconTint = ArcluneTheme.colors.accent,
                onClick = onNavigateToFavorites
            )

            // Tab row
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

            // Divider
            ArcluneDivider(modifier = Modifier.padding(horizontal = ArcluneTheme.spacing.medium))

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
                    ArcluneEmptyState(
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
                    ArcluneEmptyState(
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
                    ArcluneEmptyState(
                        icon = Icons.Outlined.MusicNote,
                        title = "No music found on device",
                        description = "Add audio files to your device storage to view and manage them in ARCLUNE.",
                        actionLabel = "Scan Again",
                        onAction = viewModel::refresh
                    )
                }

                is LibraryContentState.Error -> {
                    ArcluneEmptyState(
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
                                onSongClick = viewModel::playSong,
                                onSongLongClick = { song -> contextMenuSong = song },
                                currentPlayingSongId = currentPlayingSongId,
                                isPlaying = isPlaying
                            )
                        }

                        LibraryTab.ALBUMS -> {
                            AlbumsTabContent(
                                albums = state.albums,
                                songs = state.songs,
                                onSongClick = viewModel::playSong,
                                onSongLongClick = { song -> contextMenuSong = song },
                                currentPlayingSongId = currentPlayingSongId,
                                isPlaying = isPlaying
                            )
                        }

                        LibraryTab.ARTISTS -> {
                            ArtistsTabContent(
                                artists = state.artists,
                                songs = state.songs,
                                onSongClick = viewModel::playSong,
                                onSongLongClick = { song -> contextMenuSong = song },
                                currentPlayingSongId = currentPlayingSongId,
                                isPlaying = isPlaying
                            )
                        }

                        LibraryTab.PLAYLISTS -> {
                            PlaylistsTabContent(
                                playlists = state.playlists,
                                onPlaylistClick = onPlaylistClick
                            )
                        }
                    }
                }
            }
        }

        // ── 1. Song Long-Click Context Menu Dialog ──────────────────────────
        if (contextMenuSong != null) {
            val song = contextMenuSong!!
            val isFav = favoriteSongIds.contains(song.id)
            val isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD || song.id.value.startsWith("download_")
            AlertDialog(
                onDismissRequest = { contextMenuSong = null },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = {
                    Column {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = ArcluneTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Add to Playlist
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    songForPlaylistPicker = song
                                    contextMenuSong = null
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.QueueMusic,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = "Add to Playlist",
                                style = MaterialTheme.typography.bodyLarge,
                                color = ArcluneTheme.colors.textPrimary
                            )
                        }

                        // Favorite / Unfavorite
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.toggleFavorite(song.id)
                                    contextMenuSong = null
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isFav) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = null,
                                tint = if (isFav) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = if (isFav) "Remove from Favorites" else "Add to Favorites",
                                style = MaterialTheme.typography.bodyLarge,
                                color = ArcluneTheme.colors.textPrimary
                            )
                        }

                        // Delete Song (for locally downloaded or device audio files)
                        val isLocalFile = isDownloaded || song.source == SongSource.DEVICE || song.uri.scheme == "file"
                        if (isLocalFile) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        songToDeleteConfirm = song
                                        contextMenuSong = null
                                    }
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Delete,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.error,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "Delete Song",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ArcluneTheme.colors.error
                                )
                            }
                        }

                        // View Data
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    songForDataDialog = song
                                    contextMenuSong = null
                                }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.textSecondary,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(16.dp))
                            Text(
                                text = "View Data",
                                style = MaterialTheme.typography.bodyLarge,
                                color = ArcluneTheme.colors.textPrimary
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { contextMenuSong = null }) {
                        Text("Cancel", color = ArcluneTheme.colors.accent)
                    }
                }
            )
        }

        // ── 2. Add to Playlist Picker Dialog ────────────────────────────────
        if (songForPlaylistPicker != null) {
            val song = songForPlaylistPicker!!
            val playlists = (uiState.contentState as? LibraryContentState.Loaded)?.playlists ?: emptyList()
            AlertDialog(
                onDismissRequest = { songForPlaylistPicker = null },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = { Text("Add to Playlist", color = ArcluneTheme.colors.textPrimary) },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        // Create New Playlist option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showCreatePlaylistForSong = song
                                    songForPlaylistPicker = null
                                }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "New Playlist…",
                                style = MaterialTheme.typography.bodyLarge,
                                color = ArcluneTheme.colors.accent,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        if (playlists.isNotEmpty()) {
                            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp)) {
                                items(playlists, key = { it.id }) { pl ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                viewModel.addSongToPlaylist(pl.id, song.id)
                                                songForPlaylistPicker = null
                                            }
                                            .padding(vertical = 8.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.QueueMusic,
                                            contentDescription = null,
                                            tint = ArcluneTheme.colors.textMuted,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(
                                                text = pl.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = ArcluneTheme.colors.textPrimary
                                            )
                                            Text(
                                                text = "${pl.songCount} tracks",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = ArcluneTheme.colors.textMuted
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { songForPlaylistPicker = null }) {
                        Text("Cancel", color = ArcluneTheme.colors.accent)
                    }
                }
            )
        }

        // ── 3. Create Playlist Dialog ───────────────────────────────────────
        if (showCreatePlaylistForSong != null) {
            val song = showCreatePlaylistForSong!!
            AlertDialog(
                onDismissRequest = { showCreatePlaylistForSong = null; newPlaylistName = "" },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = { Text("New Playlist", color = ArcluneTheme.colors.textPrimary) },
                text = {
                    OutlinedTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        label = { Text("Playlist Name") },
                        singleLine = true
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.createPlaylistAndAddSong(newPlaylistName, song.id)
                        showCreatePlaylistForSong = null
                        newPlaylistName = ""
                    }) {
                        Text("Create & Add", color = ArcluneTheme.colors.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreatePlaylistForSong = null; newPlaylistName = "" }) {
                        Text("Cancel", color = ArcluneTheme.colors.textMuted)
                    }
                }
            )
        }

        // ── 4. Delete Confirmation Dialog ───────────────────────────────────
        if (songToDeleteConfirm != null) {
            val song = songToDeleteConfirm!!
            AlertDialog(
                onDismissRequest = { songToDeleteConfirm = null },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = { Text("Delete Song", color = ArcluneTheme.colors.textPrimary) },
                text = {
                    Text(
                        text = "Are you sure you want to delete \"${song.title}\"? The physical audio file and its metadata will be permanently deleted from your device.",
                        color = ArcluneTheme.colors.textSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.deleteLocalSong(song)
                        songToDeleteConfirm = null
                    }) {
                        Text("Delete", color = ArcluneTheme.colors.error)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { songToDeleteConfirm = null }) {
                        Text("Cancel", color = ArcluneTheme.colors.textMuted)
                    }
                }
            )
        }

        // ── 5. View Data Dialog ─────────────────────────────────────────────
        if (songForDataDialog != null) {
            val song = songForDataDialog!!
            val sourceLabel = when {
                song.providerId != null -> "${song.source.name} (${song.providerId})"
                song.source == SongSource.DEVICE -> "Device Storage (Local)"
                song.source == SongSource.ARCLUNE_DOWNLOAD -> "Arclune Download (Local)"
                else -> song.source.name
            }
            AlertDialog(
                onDismissRequest = { songForDataDialog = null },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = { Text("Song Metadata", color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleLarge) },
                text = {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DataFieldRow(label = "Title", value = song.title)
                        DataFieldRow(label = "Artist", value = song.artist)
                        DataFieldRow(label = "Album", value = song.album.ifBlank { "Unknown Album" })
                        DataFieldRow(label = "Source / Provider", value = sourceLabel)
                        DataFieldRow(label = "File Path / URI", value = song.uri.toString().ifBlank { song.id.value })
                        DataFieldRow(label = "Duration", value = TimeUtils.formatDuration(song.durationMs))
                        if (song.sizeBytes > 0) {
                            DataFieldRow(
                                label = "File Size",
                                value = String.format(java.util.Locale.US, "%.2f MB", song.sizeBytes / (1024.0 * 1024.0))
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { songForDataDialog = null }) {
                        Text("Close", color = ArcluneTheme.colors.accent)
                    }
                }
            )
        }
    }
}

@Composable
private fun QuickEntryCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    iconTint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit
) {
    androidx.compose.material3.Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small)
            .clickable(onClick = onClick),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = ArcluneTheme.colors.secondaryBg)
    ) {
        Row(
            modifier = Modifier.padding(ArcluneTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))
            Text(title, style = MaterialTheme.typography.labelLarge, color = ArcluneTheme.colors.textPrimary)
        }
    }
}

// SongsTabContent, AlbumsTabContent, ArtistsTabContent, PlaylistsTabContent
// and all dialog implementations remain the same as the original
// They already use the redesigned SongItemRow, AlbumItemRow, ArtistItemRow, PlaylistItemRow

@Composable
private fun SongsTabContent(
    songs: List<com.arclune.domain.model.Song>,
    currentSort: SongSortOption,
    onSortSelected: (SongSortOption) -> Unit,
    onSongClick: (com.arclune.domain.model.Song) -> Unit = {},
    onSongLongClick: (com.arclune.domain.model.Song) -> Unit = {},
    currentPlayingSongId: String?,
    isPlaying: Boolean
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
                    onClick = { onSongClick(song) },
                    onLongClick = { onSongLongClick(song) },
                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                    isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD
                )
            }
        }
    }
}

@Composable
private fun AlbumsTabContent(
    albums: List<com.arclune.domain.model.Album>,
    songs: List<com.arclune.domain.model.Song>,
    onSongClick: (com.arclune.domain.model.Song) -> Unit,
    onSongLongClick: (com.arclune.domain.model.Song) -> Unit = {},
    currentPlayingSongId: String?,
    isPlaying: Boolean
) {
    if (albums.isEmpty()) {
        ArcluneEmptyState(
            icon = Icons.Outlined.MusicNote,
            title = "No albums found",
            description = "Album metadata will be grouped from your tracks automatically."
        )
    } else {
        var expandedAlbumId by remember { mutableStateOf<String?>(null) }
        val songsByAlbum = remember(songs) {
            songs.groupBy { it.album.trim().lowercase() }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
        ) {
            items(
                items = albums,
                key = { it.id.value }
            ) { album ->
                val isExpanded = expandedAlbumId == album.id.value
                val albumSongs = remember(album.title, songsByAlbum) {
                    songsByAlbum[album.title.trim().lowercase()].orEmpty()
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    AlbumItemRow(
                        album = album,
                        onClick = {
                            expandedAlbumId = if (isExpanded) null else album.id.value
                        }
                    )
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ArcluneTheme.colors.secondaryBg.copy(alpha = 0.35f))
                                .padding(start = ArcluneTheme.spacing.medium)
                        ) {
                            if (albumSongs.isEmpty()) {
                                Text(
                                    text = "No tracks available",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.padding(ArcluneTheme.spacing.medium)
                                )
                            } else {
                                albumSongs.forEach { song ->
                                    val isCurrentSong = currentPlayingSongId == song.id.value
                                    SongItemRow(
                                        song = song,
                                        isSelected = isCurrentSong,
                                        isPlaying = isCurrentSong && isPlaying,
                                        onClick = { onSongClick(song) },
                                        onLongClick = { onSongLongClick(song) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ArtistsTabContent(
    artists: List<com.arclune.domain.model.Artist>,
    songs: List<com.arclune.domain.model.Song>,
    onSongClick: (com.arclune.domain.model.Song) -> Unit,
    onSongLongClick: (com.arclune.domain.model.Song) -> Unit = {},
    currentPlayingSongId: String?,
    isPlaying: Boolean
) {
    if (artists.isEmpty()) {
        ArcluneEmptyState(
            icon = Icons.Outlined.MusicNote,
            title = "No artists found",
            description = "Artist metadata will be organized from your tracks automatically."
        )
    } else {
        var expandedArtistId by remember { mutableStateOf<String?>(null) }
        val songsByArtist = remember(songs) {
            songs.groupBy { it.artist.trim().lowercase() }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
        ) {
            items(
                items = artists,
                key = { it.id.value }
            ) { artist ->
                val isExpanded = expandedArtistId == artist.id.value
                val artistSongs = remember(artist.name, songsByArtist) {
                    songsByArtist[artist.name.trim().lowercase()].orEmpty()
                }

                Column(modifier = Modifier.fillMaxWidth()) {
                    ArtistItemRow(
                        artist = artist,
                        onClick = {
                            expandedArtistId = if (isExpanded) null else artist.id.value
                        }
                    )
                    AnimatedVisibility(
                        visible = isExpanded,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(ArcluneTheme.colors.secondaryBg.copy(alpha = 0.35f))
                                .padding(start = ArcluneTheme.spacing.medium)
                        ) {
                            if (artistSongs.isEmpty()) {
                                Text(
                                    text = "No tracks available",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.padding(ArcluneTheme.spacing.medium)
                                )
                            } else {
                                artistSongs.forEach { song ->
                                    val isCurrentSong = currentPlayingSongId == song.id.value
                                    SongItemRow(
                                        song = song,
                                        isSelected = isCurrentSong,
                                        isPlaying = isCurrentSong && isPlaying,
                                        onClick = { onSongClick(song) },
                                        onLongClick = { onSongLongClick(song) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaylistsTabContent(
    playlists: List<com.arclune.domain.model.Playlist>,
    onPlaylistClick: (Long) -> Unit = {}
) {
    if (playlists.isEmpty()) {
        ArcluneEmptyState(
            icon = Icons.Outlined.QueueMusic,
            title = "No playlists",
            description = "Create playlists from the Playlists screen to organize your tracks."
        )
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
        ) {
            items(
                items = playlists,
                key = { it.id }
            ) { playlist ->
                PlaylistItemRow(
                    playlist = playlist,
                    onClick = { onPlaylistClick(playlist.id) }
                )
            }
        }
    }
}

@Composable
private fun DataFieldRow(label: String, value: String) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = ArcluneTheme.colors.textMuted)
        Text(text = value, style = MaterialTheme.typography.bodyMedium, color = ArcluneTheme.colors.textPrimary)
    }
}

// All dialog implementations (context menu, add to playlist, create playlist, delete confirmation, view data)
// remain unchanged from the original - they use standard Material3 components
// For brevity, they are not duplicated here but would be included in the actual file