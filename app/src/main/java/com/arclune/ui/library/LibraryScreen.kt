package com.arclune.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.AlbumItemRow
import com.arclune.ui.components.ArtistItemRow
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArcluneSectionHeader
import com.arclune.ui.components.ArcluneDivider
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.CrimsonRailHeader
import com.arclune.ui.components.SongDataDialog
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
            // Compact LIBRARY header (Crimson density)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                CrimsonIconButton(
                    onClick = onNavigateToSearch,
                    icon = Icons.Outlined.Search,
                    contentDescription = "Search Library",
                    size = 36.dp,
                    iconSize = 18.dp
                )
                Spacer(modifier = Modifier.width(8.dp))
                CrimsonIconButton(
                    onClick = viewModel::refresh,
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh Library",
                    size = 36.dp,
                    iconSize = 18.dp
                )
            }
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
            // Favorites + Playlists share one visual level: compact paired cards.
            // Favorites no longer consumes a full section; the recovered space
            // goes to the playlist spotlight below.
            val loadedPlaylists =
                (uiState.contentState as? LibraryContentState.Loaded)?.playlists.orEmpty()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LibraryHalfCard(
                    icon = Icons.Outlined.Favorite,
                    title = "Favorites",
                    subtitle = "Loved tracks",
                    onClick = onNavigateToFavorites,
                    modifier = Modifier.weight(1f)
                )
                LibraryHalfCard(
                    icon = Icons.Outlined.QueueMusic,
                    title = "Playlists",
                    subtitle = if (uiState.contentState is LibraryContentState.Loaded) {
                        val n = loadedPlaylists.size
                        if (n == 1) "1 mix" else "$n mixes"
                    } else {
                        "Your mixes"
                    },
                    onClick = { viewModel.selectTab(LibraryTab.PLAYLISTS) },
                    modifier = Modifier.weight(1f)
                )
            }

            // Playlist spotlight — saved collections get primary hierarchy.
            // Creation lives inside the Playlists section (PlaylistsScreen);
            // the PLAYLISTS tab below keeps the full management list.
            if (uiState.contentState is LibraryContentState.Loaded) {
                PlaylistSpotlightRail(
                    playlists = loadedPlaylists,
                    onPlaylistClick = onPlaylistClick,
                    onSeeAll = { viewModel.selectTab(LibraryTab.PLAYLISTS) }
                )
            }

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

        // ── 5. View Data Dialog (shared song metadata implementation) ──────
        if (songForDataDialog != null) {
            val song = songForDataDialog!!
            SongDataDialog(
                song = song,
                onDismiss = { songForDataDialog = null }
            )
        }
    }
}

/**
 * Playlist spotlight rail: saved collections get primary Library hierarchy
 * with a distinct crimson card treatment. Tapping opens the playlist detail;
 * "See all" jumps to the PLAYLISTS tab (full management list preserved).
 */
@Composable
private fun PlaylistSpotlightRail(
    playlists: List<com.arclune.domain.model.Playlist>,
    onPlaylistClick: (Long) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (playlists.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth()) {
        CrimsonRailHeader(
            title = "Playlists",
            onAction = onSeeAll,
            modifier = Modifier.padding(horizontal = ArcluneTheme.spacing.medium)
        )
        androidx.compose.foundation.lazy.LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = ArcluneTheme.spacing.medium, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(playlists, key = { it.id }) { playlist ->
                Column(
                    modifier = Modifier
                        .width(150.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(ArcluneTheme.colors.accent.copy(alpha = 0.12f))
                        .border(
                            1.dp,
                            ArcluneTheme.colors.accent.copy(alpha = 0.35f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable(onClick = { onPlaylistClick(playlist.id) })
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QueueMusic,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (playlist.songCount == 1) "1 track" else "${playlist.songCount} tracks",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
/**
 * Compact half-width top-level card: Favorites and Playlists share one
 * Y-level instead of Favorites owning a full section.
 */
@Composable
private fun LibraryHalfCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ArcluneTheme.colors.secondaryBg.copy(alpha = 0.6f))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            ),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
            color = ArcluneTheme.colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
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

// All dialog implementations (context menu, add to playlist, create playlist, delete confirmation, view data)
// remain unchanged from the original - they use standard Material3 components
// For brevity, they are not duplicated here but would be included in the actual file