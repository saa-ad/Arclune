package com.arclune.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog
import com.arclune.ui.components.SongListSkeleton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.AlbumItemRow
import com.arclune.ui.components.ArcluneDivider
import com.arclune.ui.components.ArcluneEmptyState
import com.arclune.ui.components.ArtistItemRow
import com.arclune.ui.components.CrimsonButton
import com.arclune.ui.components.CrimsonButtonVariant
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.PlaylistItemRow
import com.arclune.ui.components.SongDataDialog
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
    onNavigateToPlaylists: () -> Unit = {},
    onNavigateToDownloads: () -> Unit = {},
    onNavigateToPlaylistDetail: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()

    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var songForDataDialog by remember { mutableStateOf<Song?>(null) }
    var songToDeleteConfirm by remember { mutableStateOf<Song?>(null) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onPermissionResult(isGranted)
    }

    LaunchedEffect(Unit) {
        viewModel.checkPermissionAndLoad()
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding(),
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            // Compact Crimson Library header with 48dp minimum touch bounds
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 22.sp,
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
                    size = 48.dp,
                    iconSize = 22.dp
                )
                Spacer(modifier = Modifier.width(4.dp))
                CrimsonIconButton(
                    onClick = viewModel::refresh,
                    icon = Icons.Outlined.Refresh,
                    contentDescription = "Refresh Library",
                    size = 48.dp,
                    iconSize = 22.dp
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
            // Shortcuts shelf: Favorites & Playlists (Approved Phase 10A/10B Architecture)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 6.dp),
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
                    icon = Icons.AutoMirrored.Outlined.QueueMusic,
                    title = "Playlists",
                    subtitle = "Custom playlists",
                    onClick = onNavigateToPlaylists,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(modifier = Modifier.height(4.dp))

            // 4 First-Class Navigation Sections (Playlists, Albums, Artists, Songs)
            TabRow(
                selectedTabIndex = uiState.selectedTab.ordinal,
                containerColor = androidx.compose.ui.graphics.Color.Transparent,
                contentColor = ArcluneTheme.colors.accent,
                indicator = { tabPositions ->
                    TabRowDefaults.SecondaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(tabPositions[uiState.selectedTab.ordinal]),
                        color = ArcluneTheme.colors.accent,
                        height = 3.dp
                    )
                },
                divider = { ArcluneDivider() }
            ) {
                LibraryTab.entries.forEach { tab ->
                    Tab(
                        selected = uiState.selectedTab == tab,
                        onClick = { viewModel.selectTab(tab) },
                        modifier = Modifier.sizeIn(minHeight = 48.dp),
                        text = {
                            Text(
                                text = tab.title,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (uiState.selectedTab == tab) FontWeight.Bold else FontWeight.Medium
                                ),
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
                    SongListSkeleton(
                        count = 7,
                        modifier = Modifier.padding(top = 12.dp)
                    )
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
                        LibraryTab.DOWNLOADS -> {
                            DownloadsTabContent(
                                songs = state.songs.filter { it.isDownloaded || it.source == SongSource.ARCLUNE_DOWNLOAD || it.id.value.startsWith("download_") },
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

                        LibraryTab.SONGS -> {
                            SongsTabContent(
                                songs = state.songs,
                                onSongClick = viewModel::playSong,
                                onSongLongClick = { song -> contextMenuSong = song },
                                currentPlayingSongId = currentPlayingSongId,
                                isPlaying = isPlaying
                            )
                        }
                    }
                }
            }
        }

        // Context Menu Dialog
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
                                imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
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

                        when (viewModel.downloadMenuState(song)) {
                            com.arclune.domain.model.SongDownloadMenuState.Ready -> Row(
                                modifier = Modifier
                                .fillMaxWidth()
                                .clickable { viewModel.downloadSong(song) }
                                .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.accent,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "Download Song",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ArcluneTheme.colors.textPrimary
                                )
                            }
                            com.arclune.domain.model.SongDownloadMenuState.Busy -> Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDownload,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "Downloading…",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ArcluneTheme.colors.textSecondary
                                )
                            }
                            com.arclune.domain.model.SongDownloadMenuState.Done -> Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { contextMenuSong = null }
                                    .padding(vertical = 12.dp, horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(
                                    text = "Downloaded",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = ArcluneTheme.colors.textSecondary
                                )
                            }
                            com.arclune.domain.model.SongDownloadMenuState.Hidden -> Unit
                        }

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

        // Add to Playlist Picker Dialog
        if (songForPlaylistPicker != null) {
            val song = songForPlaylistPicker!!
            val playlists = (uiState.contentState as? LibraryContentState.Loaded)?.playlists ?: emptyList()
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

        // Delete Confirmation Dialog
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

        // View Data Dialog
        if (songForDataDialog != null) {
            SongDataDialog(
                song = songForDataDialog!!,
                onDismiss = { songForDataDialog = null }
            )
        }

        // Standalone Create Playlist Dialog
        if (showCreatePlaylistDialog) {
            var newPlaylistName by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showCreatePlaylistDialog = false },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = {
                    Text(
                        text = "New Playlist",
                        color = ArcluneTheme.colors.textPrimary,
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                text = {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = newPlaylistName,
                            onValueChange = { newPlaylistName = it },
                            placeholder = { Text("Playlist name", color = ArcluneTheme.colors.textMuted) },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = ArcluneTheme.colors.cardSurface,
                                unfocusedContainerColor = ArcluneTheme.colors.cardSurface,
                                focusedBorderColor = ArcluneTheme.colors.accent,
                                unfocusedBorderColor = ArcluneTheme.colors.border,
                                focusedTextColor = ArcluneTheme.colors.textPrimary,
                                unfocusedTextColor = ArcluneTheme.colors.textPrimary
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                viewModel.createPlaylist(newPlaylistName.trim())
                            }
                            showCreatePlaylistDialog = false
                        }
                    ) {
                        Text("Create", color = ArcluneTheme.colors.accent)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCreatePlaylistDialog = false }) {
                        Text("Cancel", color = ArcluneTheme.colors.textMuted)
                    }
                }
            )
        }
    }
}

@Composable
private fun LibraryHalfCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pressInteraction = remember { MutableInteractionSource() }
    val isPressed by pressInteraction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.98f else 1f,
        animationSpec = if (ArcluneTheme.isReducedMotion) tween(0)
        else ArcluneTheme.motion.fast,
        label = "libraryHalfCardPress"
    )
    Row(
        modifier = modifier
            .sizeIn(minHeight = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(ArcluneTheme.colors.cardSurface)
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clickable(
                interactionSource = pressInteraction,
                indication = LocalIndication.current,
                onClick = onClick
            )
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(ArcluneTheme.colors.accent.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(22.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DownloadsTabContent(
    songs: List<Song>,
    onSongClick: (Song) -> Unit = {},
    onSongLongClick: (Song) -> Unit = {},
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    if (songs.isEmpty()) {
        ArcluneEmptyState(
            icon = Icons.Outlined.CloudDownload,
            title = "No downloads yet",
            description = "Downloaded tracks will appear here for offline playback.",
            modifier = modifier
        )
    } else {
        Column(modifier = modifier.fillMaxSize()) {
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
                        isDownloaded = true
                    )
                }
            }
        }
    }
}

@Composable
private fun SongsTabContent(
    songs: List<Song>,
    onSongClick: (Song) -> Unit = {},
    onSongLongClick: (Song) -> Unit = {},
    currentPlayingSongId: String?,
    isPlaying: Boolean
) {
    Column(modifier = Modifier.fillMaxSize()) {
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
                    isDownloaded = song.isDownloaded
                )
            }
        }
    }
}

@Composable
private fun AlbumsTabContent(
    albums: List<com.arclune.domain.model.Album>,
    songs: List<Song>,
    onSongClick: (Song) -> Unit,
    onSongLongClick: (Song) -> Unit = {},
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
                        enter = if (ArcluneTheme.isReducedMotion) EnterTransition.None
                        else expandVertically(animationSpec = ArcluneTheme.motion.expandShort) +
                            fadeIn(animationSpec = ArcluneTheme.motion.medium),
                        exit = if (ArcluneTheme.isReducedMotion) ExitTransition.None
                        else shrinkVertically(animationSpec = ArcluneTheme.motion.expandShort) +
                            fadeOut(animationSpec = ArcluneTheme.motion.medium)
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
    songs: List<Song>,
    onSongClick: (Song) -> Unit,
    onSongLongClick: (Song) -> Unit = {},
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
                        enter = if (ArcluneTheme.isReducedMotion) EnterTransition.None
                        else expandVertically(animationSpec = ArcluneTheme.motion.expandShort) +
                            fadeIn(animationSpec = ArcluneTheme.motion.medium),
                        exit = if (ArcluneTheme.isReducedMotion) ExitTransition.None
                        else shrinkVertically(animationSpec = ArcluneTheme.motion.expandShort) +
                            fadeOut(animationSpec = ArcluneTheme.motion.medium)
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
