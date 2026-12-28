package com.arclune.ui.playlists

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArclunePullToRefreshBox
import com.arclune.ui.components.CrimsonDeletePlaylistDialog
import com.arclune.ui.components.CrimsonRenamePlaylistDialog
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistCoverArt
import com.arclune.ui.components.PlaylistDetailSkeleton
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.components.TopEdgeFadeScrim
import com.arclune.ui.components.selectPlaylistCollageArtworks
import com.arclune.ui.library.CollectionActionGroup
import com.arclune.ui.library.CollectionAtmosphericBackdrop
import com.arclune.ui.library.CollectionDetailCenteredBox
import com.arclune.ui.library.CollectionDetailLayoutMetrics
import com.arclune.ui.library.CollectionDetailSectionHeader
import com.arclune.ui.library.CollectionDetailTopBar
import com.arclune.ui.library.rememberCollectionDetailLayoutMetrics
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.ReducedMotionPolicy
import com.arclune.ui.theme.SketchAlbumHeroFrame
import com.arclune.ui.theme.SketchTapeStrip
import com.arclune.ui.theme.rememberArtworkPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistDetailScreen(
    viewModel: PlaylistDetailViewModel,
    currentPlayingSongId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val allSongs by viewModel.allSongs.collectAsStateWithLifecycle()
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
    val metrics = rememberCollectionDetailLayoutMetrics()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion

    // Reuse the exact scroll-linked collapse physics from AlbumDetailScreen & ArtistDetailScreen
    val collapseRangePx = with(density) { if (metrics.compactButtons) 150.dp.toPx() else 240.dp.toPx() }
    val collapseMotion by remember(listState, collapseRangePx, isReducedMotion) {
        derivedStateOf {
            ReducedMotionPolicy.resolveHeroCollapseMotion(
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffsetPx = listState.firstVisibleItemScrollOffset.toFloat(),
                collapseRangePx = collapseRangePx,
                isReducedMotion = isReducedMotion,
                stickyRevealThreshold = motion.stickyBarRevealThreshold
            )
        }
    }

    var showAdd by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }
    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var dataDialogSong by remember { mutableStateOf<Song?>(null) }

    LaunchedEffect(uiState.isDeleted) {
        if (uiState.isDeleted) {
            onBack()
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setCustomCover(uri)
        }
    }

    val playlist = uiState.playlist
    val isCurated = playlist?.isCurated == true
    val collageArtworks = remember(uiState.songs) {
        selectPlaylistCollageArtworks(uiState.songs)
    }
    val paletteArtworkUri = remember(playlist?.coverPath, collageArtworks) {
        playlist?.coverPath?.takeIf { it.isNotBlank() }?.let { raw ->
            try {
                Uri.parse(raw)
            } catch (_: Throwable) {
                null
            }
        } ?: collageArtworks.firstOrNull()
    }
    val playlistPalette = rememberArtworkPalette(paletteArtworkUri)

    Box(modifier = modifier.fillMaxSize()) {
        if (!uiState.isLoading) {
            CollectionAtmosphericBackdrop(
                topColor = if (paletteArtworkUri != null) {
                    playlistPalette.gradientTop
                } else {
                    ArcluneTheme.colors.deep.copy(alpha = 0.72f)
                },
                accentColor = if (paletteArtworkUri != null) {
                    playlistPalette.dominantColor
                } else {
                    ArcluneTheme.colors.accent
                },
                height = if (metrics.compactButtons) 250.dp else 440.dp,
                artworkUri = paletteArtworkUri,
                collapseMotionProvider = { collapseMotion },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            topBar = {
                CollectionDetailTopBar(
                    title = playlist?.name ?: "Playlist",
                    showTitle = collapseMotion.showStickyBar,
                    onBack = onBack,
                    actions = {
                        if (!uiState.isLoading && playlist != null) {
                            Box {
                                IconButton(
                                    onClick = { overflowExpanded = true },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .semantics { contentDescription = "More playlist options" }
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.MoreVert,
                                        contentDescription = null,
                                        tint = ArcluneTheme.colors.textPrimary
                                    )
                                }
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false },
                                    containerColor = ArcluneTheme.colors.cardSurface
                                ) {
                                    if (viewModel.bookmarkSupported) {
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = if (uiState.isBookmarked) {
                                                        Icons.Filled.Bookmark
                                                    } else {
                                                        Icons.Outlined.BookmarkBorder
                                                    },
                                                    contentDescription = null,
                                                    tint = ArcluneTheme.colors.accent
                                                )
                                            },
                                            text = {
                                                Text(
                                                    text = if (uiState.isBookmarked) "Remove Bookmark" else "Bookmark Playlist",
                                                    color = ArcluneTheme.colors.textPrimary
                                                )
                                            },
                                            onClick = {
                                                overflowExpanded = false
                                                viewModel.toggleBookmarkPlaylist()
                                            }
                                        )
                                    }
                                    if (!isCurated) {
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Add,
                                                    contentDescription = null,
                                                    tint = ArcluneTheme.colors.textPrimary
                                                )
                                            },
                                            text = { Text("Add songs", color = ArcluneTheme.colors.textPrimary) },
                                            onClick = {
                                                overflowExpanded = false
                                                showAdd = true
                                            }
                                        )
                                        if (uiState.songs.size > 1) {
                                            DropdownMenuItem(
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = if (uiState.isReorderMode) {
                                                            Icons.Outlined.Check
                                                        } else {
                                                            Icons.Outlined.SwapVert
                                                        },
                                                        contentDescription = null,
                                                        tint = ArcluneTheme.colors.textPrimary
                                                    )
                                                },
                                                text = {
                                                    Text(
                                                        text = if (uiState.isReorderMode) "Done reordering" else "Reorder tracks",
                                                        color = ArcluneTheme.colors.textPrimary
                                                    )
                                                },
                                                onClick = {
                                                    overflowExpanded = false
                                                    viewModel.toggleReorderMode()
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.Edit,
                                                    contentDescription = null,
                                                    tint = ArcluneTheme.colors.textPrimary
                                                )
                                            },
                                            text = { Text("Rename playlist", color = ArcluneTheme.colors.textPrimary) },
                                            onClick = {
                                                overflowExpanded = false
                                                renameText = playlist.name
                                                showRename = true
                                            }
                                        )
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                                                    contentDescription = null,
                                                    tint = ArcluneTheme.colors.textPrimary
                                                )
                                            },
                                            text = { Text("Change cover", color = ArcluneTheme.colors.textPrimary) },
                                            onClick = {
                                                overflowExpanded = false
                                                photoPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                        )
                                        DropdownMenuItem(
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = null,
                                                    tint = ArcluneTheme.colors.error
                                                )
                                            },
                                            text = { Text("Delete playlist", color = ArcluneTheme.colors.error) },
                                            onClick = {
                                                overflowExpanded = false
                                                showDeleteConfirm = true
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Outlined.Refresh,
                                                contentDescription = null,
                                                tint = ArcluneTheme.colors.textSecondary
                                            )
                                        },
                                        text = { Text("Refresh suggestions", color = ArcluneTheme.colors.textPrimary) },
                                        onClick = {
                                            overflowExpanded = false
                                            viewModel.refreshRecommendations()
                                        }
                                    )
                                }
                            }
                        }
                    }
                )
            }
        ) { innerPadding ->
            CollectionDetailCenteredBox(
                paddingValues = innerPadding,
                maxWidth = metrics.effectiveMaxWidth
            ) {
                when {
                    uiState.isLoading -> {
                        PlaylistDetailSkeleton()
                    }
                    else -> {
                        ArclunePullToRefreshBox(
                            isRefreshing = uiState.isRecommendationsLoading,
                            onRefresh = viewModel::refreshRecommendations,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = metrics.horizontalPadding),
                                contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
                            ) {
                                item(key = "playlist_hero") {
                                    PlaylistHeroSection(
                                        playlist = playlist,
                                        songs = uiState.songs,
                                        collageArtworks = collageArtworks,
                                        isBookmarked = uiState.isBookmarked,
                                        isBookmarkUpdating = uiState.isBookmarkUpdating,
                                        bookmarkSupported = viewModel.bookmarkSupported,
                                        metrics = metrics,
                                        ambientColor = playlistPalette.dominantColor,
                                        collapseMotionProvider = { collapseMotion },
                                        onCoverClick = {
                                            if (!isCurated) {
                                                photoPicker.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            }
                                        },
                                        onPlayAll = viewModel::playAll,
                                        onShufflePlay = viewModel::shufflePlay,
                                        onToggleBookmark = viewModel::toggleBookmarkPlaylist
                                    )
                                }

                                item(key = "playlist_tracks_header") {
                                    val countText = if (uiState.songs.size == 1) "1 track" else "${uiState.songs.size} tracks"
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp, bottom = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        CollectionDetailSectionHeader(
                                            title = "Tracks",
                                            trailing = if (uiState.isReorderMode) "Reordering" else countText,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (!isCurated) {
                                            Spacer(modifier = Modifier.width(8.dp))
                                            if (uiState.isReorderMode) {
                                                PlaylistToolbarChip(
                                                    label = "Done",
                                                    icon = Icons.Outlined.Check,
                                                    accent = true,
                                                    onClick = viewModel::exitReorderMode
                                                )
                                            } else {
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (uiState.songs.size > 1) {
                                                        PlaylistToolbarChip(
                                                            label = "Order",
                                                            icon = Icons.Outlined.SwapVert,
                                                            accent = false,
                                                            onClick = viewModel::toggleReorderMode
                                                        )
                                                    }
                                                    PlaylistToolbarChip(
                                                        label = "Add",
                                                        icon = Icons.Outlined.Add,
                                                        accent = true,
                                                        onClick = { showAdd = true }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (uiState.songs.isEmpty()) {
                                    item(key = "playlist_empty") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = ArcluneTheme.spacing.large)
                                        ) {
                                            EmptyState(
                                                icon = Icons.Outlined.MusicNote,
                                                title = "Empty playlist",
                                                description = if (isCurated) {
                                                    "No tracks are available in this collection right now."
                                                } else {
                                                    "Add tracks from your library to build this playlist. Track order is preserved."
                                                },
                                                actionLabel = if (!isCurated) "Add songs" else null,
                                                onAction = if (!isCurated) { { showAdd = true } } else null
                                            )
                                        }
                                    }
                                } else {
                                    itemsIndexed(
                                        items = uiState.songs,
                                        key = { _, song -> song.id.value }
                                    ) { index, song ->
                                        val isCurrent = isPlaying && currentPlayingSongId == song.id.value
                                        val isBookmarkedSong = remember(favoriteSongIds, song) {
                                            song.id in favoriteSongIds ||
                                                (song.providerId != null && song.providerTrackId != null &&
                                                    favoriteSongIds.any {
                                                        it.value.equals("${song.providerId}:${song.providerTrackId}", ignoreCase = true) ||
                                                            it.value.equals(song.providerTrackId, ignoreCase = true)
                                                    })
                                        }
                                        if (uiState.isReorderMode) {
                                            ReorderablePlaylistTrackRow(
                                                index = index,
                                                total = uiState.songs.size,
                                                song = song,
                                                onMoveUp = { viewModel.moveSongUp(song.id) },
                                                onMoveDown = { viewModel.moveSongDown(song.id) },
                                                onRemove = { viewModel.removeSong(song.id) }
                                            )
                                        } else {
                                            SongItemRow(
                                                song = song,
                                                onClick = { viewModel.playSong(song) },
                                                onLongClick = { contextMenuSong = song },
                                                showFavorite = true,
                                                isFavorite = isBookmarkedSong,
                                                onFavoriteToggle = { viewModel.toggleFavorite(song.id) },
                                                showRemove = !isCurated,
                                                onRemove = { viewModel.removeSong(song.id) },
                                                isPlaying = isCurrent,
                                                isSelected = isCurrent,
                                                isDownloaded = song.isDownloaded
                                            )
                                        }
                                    }
                                }

                                if (uiState.recommendations.isNotEmpty()) {
                                    item(key = "playlist_recommendations_header") {
                                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = ArcluneTheme.spacing.extraSmall),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Recommended Songs",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = ArcluneTheme.colors.textPrimary
                                                )
                                                Text(
                                                    text = "Based on playlist mood, genre & artists",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = ArcluneTheme.colors.textMuted
                                                )
                                            }
                                            IconButton(
                                                onClick = viewModel::refreshRecommendations,
                                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Refresh,
                                                    contentDescription = "Refresh recommendations",
                                                    tint = ArcluneTheme.colors.accent
                                                )
                                            }
                                        }
                                    }

                                    items(
                                        items = uiState.recommendations,
                                        key = { "rec-${it.song.id.value}" }
                                    ) { recommendation ->
                                        val song = recommendation.song
                                        SongItemRow(
                                            song = song,
                                            onClick = { viewModel.playSong(song) },
                                            showAdd = !isCurated,
                                            onAdd = { viewModel.addRecommendedSong(song) },
                                            isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                            isDownloaded = song.isDownloaded,
                                            recommendationBadge = recommendation.confidence.name,
                                            recommendationReason = recommendation.reason
                                        )
                                    }
                                }
                            }
                            TopEdgeFadeScrim(
                                modifier = Modifier.align(Alignment.TopCenter),
                                height = 16.dp
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AlertDialog(
            onDismissRequest = { showAdd = false },
            containerColor = ArcluneTheme.colors.secondaryBg,
            title = { Text("Add songs", color = ArcluneTheme.colors.textPrimary) },
            text = {
                val playlistSongs = uiState.songs
                val available = remember(allSongs, playlistSongs) {
                    val existingIds = playlistSongs.mapTo(HashSet(playlistSongs.size)) { it.id }
                    allSongs.filter { it.id !in existingIds }
                }
                if (available.isEmpty()) {
                    Text("All library songs are already in this playlist.", color = ArcluneTheme.colors.textMuted)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        items(available, key = { it.id.value }) { song ->
                            SongItemRow(
                                song = song,
                                onClick = { viewModel.addSong(song.id) },
                                isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                isDownloaded = song.isDownloaded
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAdd = false }) {
                    Text("Done", color = ArcluneTheme.colors.accent)
                }
            },
            dismissButton = null
        )
    }

    if (showRename && playlist != null) {
        CrimsonRenamePlaylistDialog(
            currentName = playlist.name,
            name = renameText,
            onNameChange = { renameText = it },
            onConfirm = { viewModel.renamePlaylist(renameText) },
            onDismiss = { showRename = false }
        )
    }

    if (showDeleteConfirm && playlist != null) {
        CrimsonDeletePlaylistDialog(
            playlistName = playlist.name,
            onConfirm = { viewModel.deletePlaylist() },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    contextMenuSong?.let { song ->
        val songDownloads by viewModel.songDownloads.collectAsStateWithLifecycle()
        val downloadState = remember(song, songDownloads) {
            viewModel.downloadMenuState(song)
        }
        val isSavedSong = song.id in favoriteSongIds ||
            (song.providerId != null && song.providerTrackId != null &&
                favoriteSongIds.any {
                    it.value.equals("${song.providerId}:${song.providerTrackId}", ignoreCase = true) ||
                        it.value.equals(song.providerTrackId, ignoreCase = true)
                })
        SongContextMenuDialog(
            song = song,
            isFavorite = isSavedSong,
            downloadMenuState = downloadState,
            onDismiss = { contextMenuSong = null },
            onPlay = { viewModel.playSong(song) },
            onToggleFavorite = { viewModel.toggleFavorite(song.id) },
            onAddToPlaylist = {
                songForPlaylistPicker = song
                contextMenuSong = null
            },
            onDownloadClick = { viewModel.downloadSong(song) },
            onViewData = {
                dataDialogSong = song
                contextMenuSong = null
            }
        )
    }

    songForPlaylistPicker?.let { song ->
        AddToPlaylistDialog(
            playlists = userPlaylists,
            onPickFavorites = {
                viewModel.toggleFavorite(song.id)
                songForPlaylistPicker = null
            },
            onPickPlaylist = { targetPlaylistId ->
                viewModel.addSongToPlaylist(targetPlaylistId, song.id)
                songForPlaylistPicker = null
            },
            onCreatePlaylist = { name ->
                viewModel.createPlaylistAndAddSong(name, song.id)
                songForPlaylistPicker = null
            },
            onDismiss = { songForPlaylistPicker = null }
        )
    }

    dataDialogSong?.let { song ->
        SongDataDialog(
            song = song,
            onDismiss = { dataDialogSong = null }
        )
    }
}

@Composable
private fun PlaylistHeroSection(
    playlist: Playlist?,
    songs: List<Song>,
    collageArtworks: List<Uri>,
    isBookmarked: Boolean,
    isBookmarkUpdating: Boolean,
    bookmarkSupported: Boolean,
    metrics: CollectionDetailLayoutMetrics,
    ambientColor: Color,
    collapseMotionProvider: () -> ReducedMotionPolicy.HeroCollapseMotionState,
    onCoverClick: () -> Unit,
    onPlayAll: () -> Unit,
    onShufflePlay: () -> Unit,
    onToggleBookmark: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isCurated = playlist?.isCurated == true
    val trackCount = songs.size
    val totalDurationMs = remember(songs) {
        TimeUtils.sumKnownDurationsMs(songs.map { it.durationMs })
    }
    val totalDurationLabel = remember(totalDurationMs) {
        TimeUtils.formatTotalDuration(totalDurationMs)
    }
    val countLabel = if (trackCount == 1) "1 track" else "$trackCount tracks"
    val metadataLine = if (totalDurationLabel.isNotBlank()) "$countLabel • $totalDurationLabel" else countLabel
    val eyebrow = if (isCurated) "FEATURED COLLECTION" else "PLAYLIST"

    val heroParallaxModifier = if (metrics.useHorizontalHero) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            val m = collapseMotionProvider()
            translationY = m.artworkTranslationPx
            scaleX = m.artworkScale
            scaleY = m.artworkScale
            alpha = m.artworkAlpha
        }
    }
    val titleFadeModifier = if (metrics.useHorizontalHero) {
        Modifier
    } else {
        Modifier.graphicsLayer {
            alpha = collapseMotionProvider().heroTitleAlpha
        }
    }

    if (metrics.useHorizontalHero) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = if (metrics.compactButtons) 4.dp else ArcluneTheme.spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(if (metrics.compactButtons) 16.dp else 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PlaylistHeroArtwork(
                playlist = playlist,
                collageArtworks = collageArtworks,
                size = metrics.albumArtworkSize,
                ambientColor = ambientColor,
                editable = !isCurated,
                onCoverClick = onCoverClick,
                modifier = heroParallaxModifier
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(if (metrics.compactButtons) 4.dp else 6.dp)
            ) {
                if (!metrics.compactButtons) {
                    Text(
                        text = eyebrow,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            letterSpacing = 2.2.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ArcluneTheme.colors.accent
                    )
                }
                Text(
                    text = playlist?.name ?: "Playlist",
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontSize = if (metrics.compactButtons) 20.sp else 26.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleFadeModifier
                )
                if (!playlist?.subtitle.isNullOrBlank()) {
                    Text(
                        text = playlist!!.subtitle!!,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = metadataLine,
                    style = MaterialTheme.typography.labelMedium,
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1
                )
                Spacer(modifier = Modifier.height(if (metrics.compactButtons) 2.dp else 6.dp))
                CollectionActionGroup(
                    enabled = trackCount > 0,
                    compact = metrics.compactButtons,
                    centered = false,
                    onPlayAll = onPlayAll,
                    onShuffleAll = onShufflePlay,
                    saveFollowState = if (bookmarkSupported && playlist != null) isBookmarked else null,
                    isSaveFollowBusy = isBookmarkUpdating,
                    onToggleSaveFollow = if (bookmarkSupported && playlist != null) onToggleBookmark else null,
                    saveFollowActiveIcon = Icons.Filled.Bookmark,
                    saveFollowInactiveIcon = Icons.Outlined.BookmarkBorder,
                    saveFollowActiveLabel = "Bookmarked ${playlist?.name ?: "playlist"}",
                    saveFollowInactiveLabel = "Bookmark ${playlist?.name ?: "playlist"}"
                )
            }
        }
    } else {
        val coverSize = (metrics.albumArtworkSize + 16.dp).coerceAtLeast(240.dp)
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(top = ArcluneTheme.spacing.small, bottom = ArcluneTheme.spacing.medium),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            PlaylistHeroArtwork(
                playlist = playlist,
                collageArtworks = collageArtworks,
                size = coverSize,
                ambientColor = ambientColor,
                editable = !isCurated,
                onCoverClick = onCoverClick,
                modifier = heroParallaxModifier
            )
            Spacer(modifier = Modifier.height(20.dp))
            Text(
                text = eyebrow,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    letterSpacing = 2.4.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = ArcluneTheme.colors.accent
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = playlist?.name ?: "Playlist",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontSize = 27.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = ArcluneTheme.colors.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = titleFadeModifier
            )
            if (!playlist?.subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = playlist!!.subtitle!!,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = ArcluneTheme.colors.textSecondary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (!playlist?.description.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = playlist!!.description!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArcluneTheme.spacing.medium)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = metadataLine,
                style = MaterialTheme.typography.labelMedium,
                color = ArcluneTheme.colors.textSecondary,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(18.dp))
            CollectionActionGroup(
                enabled = trackCount > 0,
                compact = false,
                centered = true,
                onPlayAll = onPlayAll,
                onShuffleAll = onShufflePlay,
                saveFollowState = if (bookmarkSupported && playlist != null) isBookmarked else null,
                isSaveFollowBusy = isBookmarkUpdating,
                onToggleSaveFollow = if (bookmarkSupported && playlist != null) onToggleBookmark else null,
                saveFollowActiveIcon = Icons.Filled.Bookmark,
                saveFollowInactiveIcon = Icons.Outlined.BookmarkBorder,
                saveFollowActiveLabel = "Bookmarked ${playlist?.name ?: "playlist"}",
                saveFollowInactiveLabel = "Bookmark ${playlist?.name ?: "playlist"}"
            )
        }
    }
}

@Composable
private fun PlaylistHeroArtwork(
    playlist: Playlist?,
    collageArtworks: List<Uri>,
    size: Dp,
    ambientColor: Color,
    editable: Boolean,
    onCoverClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSketchCover = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier = modifier
            .size(size)
            .shadow(
                elevation = 20.dp,
                shape = shape,
                ambientColor = ambientColor.copy(alpha = 0.45f),
                spotColor = ambientColor.copy(alpha = 0.55f)
            )
            .clip(shape)
            .background(ArcluneTheme.colors.secondaryBg, shape)
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape)
            .then(
                if (editable) {
                    Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = "Change playlist cover",
                        onClick = onCoverClick
                    )
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (isSketchCover) {
            SketchAlbumHeroFrame(modifier = Modifier.fillMaxSize()) {
                PlaylistHeroCoverContent(playlist, collageArtworks)
            }
            SketchTapeStrip(
                modifier = Modifier.align(Alignment.TopCenter),
                width = 58.dp,
                angleDeg = -4f
            )
        } else {
            PlaylistHeroCoverContent(playlist, collageArtworks)
        }

        if (editable) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(10.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(ArcluneTheme.colors.primaryBg.copy(alpha = 0.78f))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Change cover",
                    tint = ArcluneTheme.colors.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun PlaylistHeroCoverContent(
    playlist: Playlist?,
    collageArtworks: List<Uri>
) {
    PlaylistCoverArt(
        coverPath = playlist?.coverPath,
        collageArtworks = collageArtworks,
        contentDescription = "${playlist?.name ?: "Playlist"} cover",
        modifier = Modifier.fillMaxSize(),
        fallback = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(64.dp)
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (playlist?.isCurated == true) "Collection" else "Tap to add cover",
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.textMuted
                )
            }
        }
    )
}

@Composable
private fun PlaylistToolbarChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg = if (accent) {
        ArcluneTheme.colors.accent.copy(alpha = 0.18f)
    } else {
        ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.72f)
    }
    val border = if (accent) {
        ArcluneTheme.colors.accent.copy(alpha = 0.45f)
    } else {
        ArcluneTheme.colors.border.copy(alpha = 0.48f)
    }
    val contentTint = if (accent) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        color = bg,
        modifier = modifier
            .sizeIn(minWidth = 48.dp, minHeight = 40.dp)
            .border(1.dp, border, RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = contentTint,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ReorderablePlaylistTrackRow(
    index: Int,
    total: Int,
    song: Song,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.62f))
            .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = ArcluneTheme.colors.textMuted,
            modifier = Modifier.width(24.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onMoveUp,
            enabled = index > 0,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.ArrowUpward,
                contentDescription = "Move ${song.title} up",
                tint = if (index > 0) ArcluneTheme.colors.textPrimary else ArcluneTheme.colors.textMuted.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = onMoveDown,
            enabled = index < total - 1,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.ArrowDownward,
                contentDescription = "Move ${song.title} down",
                tint = if (index < total - 1) ArcluneTheme.colors.textPrimary else ArcluneTheme.colors.textMuted.copy(alpha = 0.35f),
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(
            onClick = onRemove,
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Remove ${song.title}",
                tint = ArcluneTheme.colors.error,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
