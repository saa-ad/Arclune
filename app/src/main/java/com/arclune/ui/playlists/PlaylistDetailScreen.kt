package com.arclune.ui.playlists

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import com.arclune.ui.components.arclunePress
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
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DragHandle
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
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
import com.arclune.ui.components.ArcluneHaptics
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
    val favoriteSongIds by viewModel.favoriteSongIds.collectAsStateWithLifecycle()
    val metrics = rememberCollectionDetailLayoutMetrics()
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    val songCountRef by rememberUpdatedState(uiState.songs.size)
    val dragDropState = remember(listState, isReducedMotion) {
        PlaylistDragDropState(
            lazyListState = listState,
            scope = coroutineScope,
            edgeThresholdPx = with(density) { 72.dp.toPx() },
            maxScrollSpeedPx = with(density) { 14.dp.toPx() },
            onMove = { from, to -> viewModel.previewReorderInMemory(from, to) },
            onDrop = { viewModel.commitCurrentOrder() }
        )
    }

    // Reuse the exact scroll-linked collapse physics from AlbumDetailScreen & ArtistDetailScreen.
    // Read collapseMotion ONLY inside drawBehind/graphicsLayer lambdas so scrolling never recomposes the screen.
    val collapseRangePx = with(density) { if (metrics.compactButtons) 150.dp.toPx() else 240.dp.toPx() }
    val collapseMotionState = remember(listState, collapseRangePx, isReducedMotion, motion.stickyBarRevealThreshold) {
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
    val showStickyBar by remember(collapseMotionState) {
        derivedStateOf { collapseMotionState.value.showStickyBar }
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
                    ArcluneTheme.colors.deep.copy(alpha = 0.48f)
                },
                accentColor = if (paletteArtworkUri != null) {
                    playlistPalette.dominantColor
                } else {
                    ArcluneTheme.colors.accent
                },
                height = if (metrics.compactButtons) 230.dp else 380.dp,
                artworkUri = paletteArtworkUri,
                blendIntoParentBackdrop = true,
                collapseMotionProvider = { collapseMotionState.value },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
            topBar = {
                CollectionDetailTopBar(
                    title = playlist?.name ?: "Playlist",
                    showTitle = showStickyBar,
                    collapseMotionProvider = { collapseMotionState.value },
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
                                    if (isCurated) {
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
            val topOverlayInset = innerPadding.calculateTopPadding()
            CollectionDetailCenteredBox(
                paddingValues = innerPadding,
                maxWidth = metrics.effectiveMaxWidth,
                applyTopPadding = false
            ) {
                when {
                    uiState.isLoading -> {
                        Box(modifier = Modifier.fillMaxSize().padding(top = topOverlayInset)) {
                            PlaylistDetailSkeleton()
                        }
                    }
                    else -> {
                        val favoriteLookupLower = remember(favoriteSongIds) {
                            favoriteSongIds.mapTo(HashSet(favoriteSongIds.size)) { it.value.lowercase() }
                        }
                        val playlistRowKeys = remember(uiState.songs) {
                            buildPlaylistTrackKeys(uiState.songs)
                        }
                        val recommendationRowKeys = remember(uiState.recommendations) {
                            buildRecommendationKeys(uiState.recommendations.map { it.song })
                        }
                        val isAnyReorderActive = uiState.isReorderMode || dragDropState.draggingKey != null
                        ArclunePullToRefreshBox(
                            isRefreshing = uiState.isUserRefreshing,
                            onRefresh = viewModel::refreshFromUser,
                            indicatorTopPadding = topOverlayInset,
                            modifier = Modifier.fillMaxSize()
                        ) {
                            LazyColumn(
                                state = listState,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = metrics.horizontalPadding),
                                contentPadding = PaddingValues(
                                    top = topOverlayInset,
                                    bottom = ArcluneTheme.spacing.large
                                )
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
                                        collapseMotionProvider = { collapseMotionState.value },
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
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 14.dp, bottom = 6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(bottom = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                modifier = Modifier.weight(1f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = "Tracks",
                                                    style = MaterialTheme.typography.titleMedium.copy(
                                                        fontWeight = FontWeight.Bold,
                                                        letterSpacing = 0.2.sp
                                                    ),
                                                    color = ArcluneTheme.colors.textPrimary,
                                                    maxLines = 1
                                                )
                                                Text(
                                                    text = if (uiState.isReorderMode) "Reordering" else countText,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = ArcluneTheme.colors.textMuted,
                                                    maxLines = 1
                                                )
                                            }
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
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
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
                                        com.arclune.ui.components.CrimsonHairline(
                                            color = ArcluneTheme.colors.border.copy(alpha = 0.55f)
                                        )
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
                                    val canReorder = !isCurated && uiState.songs.size > 1
                                    itemsIndexed(
                                        items = uiState.songs,
                                        key = { index, song -> playlistRowKeys.getOrElse(index) { "pl_song:${song.id.value}#$index" } },
                                        contentType = { _, _ -> if (uiState.isReorderMode) "reorder_row" else "song_row" }
                                    ) { index, song ->
                                        val rowKey = playlistRowKeys.getOrElse(index) { "pl_song:${song.id.value}#$index" }
                                        val isDraggingThisRow = dragDropState.draggingKey == rowKey
                                        val isCurrent = isPlaying && currentPlayingSongId == song.id.value
                                        val isBookmarkedSong = remember(favoriteSongIds, favoriteLookupLower, song) {
                                            isPlaylistSongBookmarked(song, favoriteSongIds, favoriteLookupLower)
                                        }
                                        val dragContainerModifier = Modifier
                                            .zIndex(if (isDraggingThisRow) 2f else 0f)
                                            .then(
                                                if (isAnyReorderActive && !isDraggingThisRow && !isReducedMotion) {
                                                    Modifier.animateItem()
                                                } else {
                                                    Modifier
                                                }
                                            )
                                            .graphicsLayer {
                                                if (isDraggingThisRow) {
                                                    translationY = dragDropState.draggingOffsetY
                                                    scaleX = if (isReducedMotion) 1f else 1.018f
                                                    scaleY = if (isReducedMotion) 1f else 1.018f
                                                    shadowElevation = if (isReducedMotion) 0f else 14f
                                                }
                                            }
                                        val handleModifier = if (canReorder) {
                                            Modifier
                                                .sizeIn(minWidth = 40.dp, minHeight = 48.dp)
                                                .semantics {
                                                    contentDescription = "Reorder ${song.title}. Hold and drag to move."
                                                    customActions = buildList {
                                                        if (index > 0) {
                                                            add(
                                                                CustomAccessibilityAction("Move up") {
                                                                    viewModel.moveSongUp(song.id)
                                                                    true
                                                                }
                                                            )
                                                        }
                                                        if (index < songCountRef - 1) {
                                                            add(
                                                                CustomAccessibilityAction("Move down") {
                                                                    viewModel.moveSongDown(song.id)
                                                                    true
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                                .pointerInput(rowKey, canReorder) {
                                                    detectDragGesturesAfterLongPress(
                                                        onDragStart = {
                                                            ArcluneHaptics.tick(haptic)
                                                            dragDropState.onDragStart(rowKey)
                                                        },
                                                        onDrag = { change, dragAmount ->
                                                            change.consume()
                                                            dragDropState.onDrag(dragAmount.y)
                                                        },
                                                        onDragEnd = { dragDropState.onDragEnd() },
                                                        onDragCancel = { dragDropState.onDragCancel() }
                                                    )
                                                }
                                        } else {
                                            Modifier
                                        }
                                        if (uiState.isReorderMode) {
                                            ReorderablePlaylistTrackRow(
                                                index = index,
                                                song = song,
                                                isDragging = isDraggingThisRow,
                                                handleModifier = handleModifier,
                                                onRemove = { viewModel.removeSong(song.id) },
                                                modifier = dragContainerModifier
                                            )
                                        } else {
                                            Row(
                                                modifier = dragContainerModifier
                                                    .fillMaxWidth()
                                                    .then(
                                                        if (isDraggingThisRow) {
                                                            Modifier
                                                                .clip(RoundedCornerShape(12.dp))
                                                                .background(ArcluneTheme.colors.cardSurface.copy(alpha = 0.94f))
                                                                .border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                                        } else {
                                                            Modifier
                                                        }
                                                    ),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                SongItemRow(
                                                    song = song,
                                                    onClick = { viewModel.playSong(song, selectedIndex = index) },
                                                    onLongClick = { contextMenuSong = song },
                                                    showFavorite = true,
                                                    isFavorite = isBookmarkedSong,
                                                    onFavoriteToggle = { viewModel.toggleFavorite(song.id) },
                                                    showRemove = !isCurated,
                                                    onRemove = { viewModel.removeSong(song.id) },
                                                    isPlaying = isCurrent,
                                                    isSelected = isCurrent,
                                                    isDownloaded = song.isDownloaded,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (canReorder) {
                                                    Box(
                                                        modifier = handleModifier,
                                                        contentAlignment = Alignment.Center
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.DragHandle,
                                                            contentDescription = null,
                                                            tint = if (isDraggingThisRow) {
                                                                ArcluneTheme.colors.accent
                                                            } else {
                                                                ArcluneTheme.colors.textMuted.copy(alpha = 0.72f)
                                                            },
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            }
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

                                    itemsIndexed(
                                        items = uiState.recommendations,
                                        key = { index, rec -> recommendationRowKeys.getOrElse(index) { "rec-${rec.song.id.value}#$index" } },
                                        contentType = { _, _ -> "recommendation_row" }
                                    ) { _, recommendation ->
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
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        val allSongs by viewModel.allSongs.collectAsStateWithLifecycle()
        com.arclune.ui.components.CrimsonDialogShell(
            onDismissRequest = { showAdd = false },
            title = "Add songs",
            onDismissLabel = "Done",
            onDismiss = { showAdd = false }
        ) {
            val playlistSongs = uiState.songs
            val available = remember(allSongs, playlistSongs) {
                val existingIds = playlistSongs.mapTo(HashSet(playlistSongs.size)) { it.id }
                allSongs.filter { it.id !in existingIds }
            }
            if (available.isEmpty()) {
                Text(
                    "All library songs are already in this playlist.",
                    color = ArcluneTheme.colors.textMuted,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                ) {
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
        }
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
        val userPlaylists by viewModel.userPlaylists.collectAsStateWithLifecycle()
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
        var total = 0L
        for (s in songs) {
            if (s.durationMs > 0L) total += s.durationMs
        }
        total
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
                elevation = 14.dp,
                shape = shape,
                ambientColor = ambientColor.copy(alpha = 0.28f),
                spotColor = ambientColor.copy(alpha = 0.36f)
            )
            .clip(shape)
            .background(ArcluneTheme.colors.primaryBg.copy(alpha = 0.24f), shape)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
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
    val chipShape = RoundedCornerShape(10.dp)
    val chipInteraction = androidx.compose.runtime.remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    Surface(
        onClick = onClick,
        interactionSource = chipInteraction,
        shape = chipShape,
        color = bg,
        border = androidx.compose.foundation.BorderStroke(1.dp, border),
        modifier = modifier
            .arclunePress(interactionSource = chipInteraction, pressedScale = 0.96f)
            .sizeIn(minWidth = 48.dp, minHeight = 36.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
    song: Song,
    isDragging: Boolean,
    handleModifier: Modifier,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (isDragging) {
        ArcluneTheme.colors.cardSurface.copy(alpha = 0.96f)
    } else {
        ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.62f)
    }
    val borderColor = if (isDragging) {
        ArcluneTheme.colors.accent.copy(alpha = 0.6f)
    } else {
        ArcluneTheme.colors.border.copy(alpha = 0.35f)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(bgColor)
            .border(1.dp, borderColor, RoundedCornerShape(12.dp))
            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "${index + 1}",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (isDragging) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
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
            onClick = onRemove,
            modifier = Modifier.sizeIn(minWidth = 44.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Remove ${song.title}",
                tint = ArcluneTheme.colors.error,
                modifier = Modifier.size(18.dp)
            )
        }
        Box(
            modifier = handleModifier,
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.DragHandle,
                contentDescription = null,
                tint = if (isDragging) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

/**
 * Lightweight LazyColumn drag-and-drop coordinator restricted strictly to playlist track keys
 * (`pl_song:<id>`). Drives smooth edge auto-scrolling and commits persisted order once on drop.
 */
private class PlaylistDragDropState(
    private val lazyListState: androidx.compose.foundation.lazy.LazyListState,
    private val scope: kotlinx.coroutines.CoroutineScope,
    private val edgeThresholdPx: Float,
    private val maxScrollSpeedPx: Float,
    private val onMove: (fromSongIndex: Int, toSongIndex: Int) -> Unit,
    private val onDrop: () -> Unit
) {
    var draggingKey by mutableStateOf<String?>(null)
        private set
    var draggingOffsetY by mutableFloatStateOf(0f)
        private set

    private var currentItemOffsetY: Int = 0
    private var currentItemSizePx: Int = 0
    private var autoScrollJob: kotlinx.coroutines.Job? = null
    private var currentAutoScrollDelta: Float = 0f
    private var movedDuringDrag: Boolean = false

    fun onDragStart(itemKey: String) {
        val info = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == itemKey } ?: return
        draggingKey = itemKey
        draggingOffsetY = 0f
        currentItemOffsetY = info.offset
        currentItemSizePx = info.size
        movedDuringDrag = false
    }

    fun onDrag(dragDeltaY: Float) {
        val activeKey = draggingKey ?: return
        draggingOffsetY += dragDeltaY

        checkAndSwapNeighbors(activeKey)
        updateAutoScroll()
    }

    fun onDragEnd() {
        val shouldCommit = movedDuringDrag
        clearDragState()
        if (shouldCommit) {
            onDrop()
        }
    }

    fun onDragCancel() {
        val shouldCommit = movedDuringDrag
        clearDragState()
        if (shouldCommit) {
            onDrop()
        }
    }

    private fun clearDragState() {
        autoScrollJob?.cancel()
        autoScrollJob = null
        currentAutoScrollDelta = 0f
        draggingKey = null
        draggingOffsetY = 0f
        movedDuringDrag = false
    }

    private fun checkAndSwapNeighbors(activeKey: String) {
        val songItems = lazyListState.layoutInfo.visibleItemsInfo
            .filter { (it.key as? String)?.startsWith("pl_song:") == true }
        val activeInfo = songItems.firstOrNull { it.key == activeKey } ?: return

        val startOffset = currentItemOffsetY + draggingOffsetY
        val endOffset = startOffset + currentItemSizePx
        val middleOffset = (startOffset + endOffset) / 2f

        val targetInfo = songItems.firstOrNull { candidate ->
            if (candidate.key == activeKey) return@firstOrNull false
            val candStart = candidate.offset.toFloat()
            val candEnd = candStart + candidate.size.toFloat()
            if (middleOffset > activeInfo.offset + activeInfo.size / 2f) {
                middleOffset >= (candStart + candEnd) / 2f && candidate.index > activeInfo.index
            } else {
                middleOffset <= (candStart + candEnd) / 2f && candidate.index < activeInfo.index
            }
        } ?: return

        val fromIndex = (activeInfo.index - PLAYLIST_SONG_LIST_HEADER_OFFSET).coerceAtLeast(0)
        val toIndex = (targetInfo.index - PLAYLIST_SONG_LIST_HEADER_OFFSET).coerceAtLeast(0)
        if (fromIndex == toIndex) return
        val offsetDiff = targetInfo.offset - activeInfo.offset
        onMove(fromIndex, toIndex)
        currentItemOffsetY = targetInfo.offset
        draggingOffsetY -= offsetDiff
        movedDuringDrag = true
    }

    private fun updateAutoScroll() {
        val layoutInfo = lazyListState.layoutInfo
        val topPx = currentItemOffsetY + draggingOffsetY
        val bottomPx = topPx + currentItemSizePx
        val viewportStart = layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = layoutInfo.viewportEndOffset.toFloat()

        val delta = when {
            topPx < viewportStart + edgeThresholdPx -> {
                val ratio = ((viewportStart + edgeThresholdPx - topPx) / edgeThresholdPx).coerceIn(0f, 1f)
                -maxScrollSpeedPx * ratio
            }
            bottomPx > viewportEnd - edgeThresholdPx -> {
                val ratio = ((bottomPx - (viewportEnd - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0f, 1f)
                maxScrollSpeedPx * ratio
            }
            else -> 0f
        }
        currentAutoScrollDelta = delta
        if (delta == 0f) {
            autoScrollJob?.cancel()
            autoScrollJob = null
        } else if (autoScrollJob?.isActive != true) {
            autoScrollJob = scope.launch {
                while (draggingKey != null && currentAutoScrollDelta != 0f) {
                    val scrolled = lazyListState.scrollBy(currentAutoScrollDelta)
                    if (scrolled == 0f) break
                    draggingOffsetY += scrolled
                    draggingKey?.let { checkAndSwapNeighbors(it) }
                    delay(16L)
                }
            }
        }
    }

    private companion object {
        // Items before the playlist tracks: "playlist_hero" (0), "playlist_tracks_header" (1).
        const val PLAYLIST_SONG_LIST_HEADER_OFFSET = 2
    }
}

/**
 * Generates stable, guaranteed-unique LazyColumn keys for playlist tracks.
 * Keeps `pl_song:<id>` for the first occurrence (preserving drag-reorder matching)
 * and disambiguates any duplicate IDs with `#<occurrence>` so LazyColumn never throws.
 */
internal fun buildPlaylistTrackKeys(songs: List<Song>): List<String> {
    if (songs.isEmpty()) return emptyList()
    val counts = HashMap<String, Int>(songs.size)
    return songs.map { song ->
        val raw = song.id.value
        val occ = counts.getOrDefault(raw, 0)
        counts[raw] = occ + 1
        if (occ == 0) "pl_song:$raw" else "pl_song:$raw#$occ"
    }
}

/**
 * Generates stable, guaranteed-unique LazyColumn keys for recommendation rows.
 */
internal fun buildRecommendationKeys(songs: List<Song>): List<String> {
    if (songs.isEmpty()) return emptyList()
    val counts = HashMap<String, Int>(songs.size)
    return songs.map { song ->
        val raw = song.id.value
        val occ = counts.getOrDefault(raw, 0)
        counts[raw] = occ + 1
        if (occ == 0) "rec-$raw" else "rec-$raw#$occ"
    }
}

internal fun isPlaylistSongBookmarked(
    song: Song,
    favoriteSongIds: Set<com.arclune.core.model.MediaId>,
    favoriteLookupLower: Set<String>
): Boolean {
    if (song.id in favoriteSongIds) return true
    val pid = song.providerId ?: return false
    val ptid = song.providerTrackId ?: return false
    return "$pid:$ptid".lowercase() in favoriteLookupLower || ptid.lowercase() in favoriteLookupLower
}
