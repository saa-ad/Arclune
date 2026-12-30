package com.arclune.ui.playlists

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.PlaylistAdd
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.QueueMusic
import com.arclune.ui.components.SongListSkeleton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Playlist
import com.arclune.ui.components.CrimsonDeletePlaylistDialog
import com.arclune.ui.components.CrimsonCreatePlaylistDialog
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.CrimsonRenamePlaylistDialog
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistContextMenuDialog
import com.arclune.ui.components.PlaylistCoverArt
import androidx.compose.foundation.shape.CircleShape
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchGraphiteDivider
import com.arclune.ui.theme.SketchPaperCard
import com.arclune.ui.theme.SketchPlaylistMount
import com.arclune.ui.theme.SketchTapeStrip

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlaylistsScreen(
    viewModel: PlaylistsViewModel,
    onPlaylistClick: (Long) -> Unit = {},
    onImportClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val coversByPlaylist by viewModel.covers.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Long?>(null) }
    var renameText by remember { mutableStateOf("") }
    var contextMenuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }
    var coverPickerTarget by remember { mutableStateOf<Long?>(null) }

    val coverPicker = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        val targetId = coverPickerTarget
        coverPickerTarget = null
        if (uri != null && targetId != null) {
            viewModel.setCustomCover(targetId, uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Transparent: shared atmospheric background (NavGraph root) shows through.
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = { Text("Playlists", color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)) },
                actions = {
                    CrimsonIconButton(
                        onClick = onImportClick,
                        icon = Icons.AutoMirrored.Outlined.PlaylistAdd,
                        contentDescription = "Import playlist",
                        tint = ArcluneTheme.colors.textSecondary,
                        size = 48.dp,
                        iconSize = 22.dp
                    )
                    CrimsonIconButton(
                        onClick = { showCreate = true },
                        icon = Icons.Outlined.Add,
                        contentDescription = "Create playlist",
                        tint = ArcluneTheme.colors.accent,
                        size = 48.dp,
                        iconSize = 22.dp,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ArcluneTheme.colors.primaryBg)
            )
        }
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                SongListSkeleton(
                    count = 5,
                    modifier = Modifier.padding(innerPadding).padding(top = 16.dp)
                )
            }
            uiState.playlists.isEmpty() -> {
                Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    EmptyState(
                        icon = Icons.Outlined.QueueMusic,
                        title = "No playlists",
                        description = "Create a playlist to organize your favorite tracks. Playlists are stored offline.",
                        actionLabel = "Create playlist",
                        onAction = { showCreate = true }
                    )
                }
            }
            else -> {
                val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Create Playlist owns the top of the Playlists section:
                    // pinned, always visible, existing creation dialog + path.
                    if (isSketch) {
                        // Handcrafted paper card (approved PaperCard raster) with
                        // a tape accent. Text stays real Compose UI; the whole
                        // card remains one accessible button. Other themes keep
                        // the existing banner below.
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = ArcluneTheme.spacing.medium,
                                    vertical = ArcluneTheme.spacing.small
                                )
                        ) {
                            SketchPaperCard(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(
                                        role = Role.Button,
                                        onClickLabel = "Create playlist",
                                        onClick = { showCreate = true }
                                    )
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(ArcluneTheme.spacing.small)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            imageVector = Icons.Outlined.Add,
                                            contentDescription = null,
                                            tint = ArcluneTheme.colors.accent,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(ArcluneTheme.spacing.small))
                                        Text(
                                            text = "Create Playlist",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = ArcluneTheme.colors.accent,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Text(
                                        text = "New mix, stored offline",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = ArcluneTheme.colors.textMuted
                                    )
                                }
                            }
                            SketchTapeStrip(
                                // Tape pins the card's top edge: the raster's
                                // visible strip sits mid-frame inside wide
                                // transparent margins, so the strip straddles
                                // the paper edge instead of floating on the
                                // card face. Drawn after the card: on top.
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .offset(y = (-20).dp),
                                angleDeg = -4f
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(
                                    horizontal = ArcluneTheme.spacing.medium,
                                    vertical = ArcluneTheme.spacing.small
                                )
                                .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.medium))
                                .background(ArcluneTheme.colors.accent.copy(alpha = 0.12f))
                                .border(
                                    1.dp,
                                    ArcluneTheme.colors.accent.copy(alpha = 0.35f),
                                    RoundedCornerShape(ArcluneTheme.cornerRadius.medium)
                                )
                                .clickable(onClick = { showCreate = true })
                                .padding(ArcluneTheme.spacing.medium)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = ArcluneTheme.colors.accent,
                                    modifier = Modifier.size(22.dp)
                                )
                                Spacer(modifier = Modifier.width(ArcluneTheme.spacing.small))
                                Text(
                                    text = "Create Playlist",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = ArcluneTheme.colors.accent,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Text(
                                text = "New mix, stored offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = ArcluneTheme.colors.textMuted,
                                modifier = Modifier.padding(start = 30.dp)
                            )
                        }
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .weight(1f)
                    ) {
                    item(key = "playlists-header") {
                        Text(
                            text = if (uiState.playlists.size == 1) "Your Playlists • 1" else "Your Playlists • ${uiState.playlists.size}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                letterSpacing = 0.8.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.padding(
                                horizontal = ArcluneTheme.spacing.medium,
                                vertical = ArcluneTheme.spacing.small
                            )
                        )
                        if (isSketch) {
                            SketchGraphiteDivider(
                                modifier = Modifier.padding(horizontal = ArcluneTheme.spacing.medium)
                            )
                        }
                    }
                    items(items = uiState.playlists, key = { it.id }) { pl ->
                        // Pass 1: subtle pressed feedback (1.0 → 0.98, Micro
                        // 120ms) confirming touch capture before the long-press
                        // menu appears. GPU-layer scale only; layout untouched.
                        // Default ripple preserved via LocalIndication.
                        val pressInteraction = remember(pl.id) { MutableInteractionSource() }
                        val isRowPressed by pressInteraction.collectIsPressedAsState()
                        val rowPressScale by animateFloatAsState(
                            targetValue = if (isRowPressed) 0.98f else 1f,
                            animationSpec = if (ArcluneTheme.isReducedMotion) tween(0)
                            else ArcluneTheme.motion.fast,
                            label = "playlistRowPress"
                        )
                        if (isSketch) {
                            // Handcrafted paper composition (approved mount +
                            // paperclip rasters): the dynamic collage/custom
                            // cover is mounted ON the paper mount, pinned by
                            // the paperclip. Title/metadata/actions stay real
                            // Compose UI. Open/rename/delete/long-press paths
                            // are unchanged.
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        scaleX = rowPressScale
                                        scaleY = rowPressScale
                                    }
                                    .combinedClickable(
                                        interactionSource = pressInteraction,
                                        indication = LocalIndication.current,
                                        onClickLabel = "Open ${pl.name}",
                                        onClick = { onPlaylistClick(pl.id) },
                                        onLongClickLabel = "More actions for ${pl.name}",
                                        onLongClick = { contextMenuPlaylist = pl }
                                    )
                                    .padding(
                                        horizontal = ArcluneTheme.spacing.medium,
                                        vertical = ArcluneTheme.spacing.small
                                    )
                            ) {
                                SketchPlaylistMount(
                                    coverContent = {
                                        PlaylistCoverArt(
                                            coverPath = pl.coverPath,
                                            collageArtworks = coversByPlaylist[pl.id].orEmpty(),
                                            contentDescription = "${pl.name} cover",
                                            modifier = Modifier.fillMaxSize(),
                                            fallback = {
                                                Icon(
                                                    Icons.Outlined.QueueMusic,
                                                    contentDescription = null,
                                                    tint = ArcluneTheme.colors.deepTwilight,
                                                    modifier = Modifier.size(32.dp)
                                                )
                                            }
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(
                                        Modifier
                                            .weight(1f)
                                            .padding(end = ArcluneTheme.spacing.small)
                                    ) {
                                        Text(
                                            pl.name,
                                            color = ArcluneTheme.colors.textPrimary,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val subtitlePrefix = if (!pl.subtitle.isNullOrBlank()) "${pl.subtitle} • " else if (pl.isCurated) "Curated playlist • " else ""
                                        Text(
                                            "$subtitlePrefix${pl.songCount} tracks",
                                            color = if (pl.isCurated) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!pl.isCurated) {
                                        IconButton(
                                            onClick = { renameTarget = pl.id; renameText = pl.name },
                                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        ) {
                                            Icon(Icons.Outlined.Edit, contentDescription = "Rename ${pl.name}", tint = ArcluneTheme.colors.textSecondary)
                                        }
                                    }
                                    IconButton(
                                        onClick = { deleteTarget = pl },
                                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    ) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Delete ${pl.name}", tint = ArcluneTheme.colors.textMuted)
                                    }
                                }
                            }
                        } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = rowPressScale
                                    scaleY = rowPressScale
                                }
                                .combinedClickable(
                                    interactionSource = pressInteraction,
                                    indication = androidx.compose.foundation.LocalIndication.current,
                                    onClick = { onPlaylistClick(pl.id) },
                                    onLongClick = { contextMenuPlaylist = pl }
                                )
                                .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.small))
                                    .background(ArcluneTheme.colors.secondaryBg),
                                contentAlignment = Alignment.Center
                            ) {
                                PlaylistCoverArt(
                                    coverPath = pl.coverPath,
                                    collageArtworks = coversByPlaylist[pl.id].orEmpty(),
                                    contentDescription = "${pl.name} cover",
                                    modifier = Modifier.fillMaxSize(),
                                    fallback = {
                                        Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight)
                                    }
                                )
                            }
                            Column(Modifier.weight(1f).padding(horizontal = ArcluneTheme.spacing.medium)) {
                                Text(pl.name, color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleMedium)
                                val subtitlePrefix = if (!pl.subtitle.isNullOrBlank()) "${pl.subtitle} • " else if (pl.isCurated) "Curated playlist • " else ""
                                Text(
                                    "$subtitlePrefix${pl.songCount} tracks",
                                    color = if (pl.isCurated) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            if (!pl.isCurated) {
                                IconButton(
                                    onClick = { renameTarget = pl.id; renameText = pl.name },
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Outlined.Edit, contentDescription = "Rename ${pl.name}", tint = ArcluneTheme.colors.textSecondary)
                                }
                            }
                            IconButton(
                                onClick = { deleteTarget = pl },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete ${pl.name}", tint = ArcluneTheme.colors.textMuted)
                            }
                        }
                        }
                    }
                    }
                }
            }
        }
        // Long-press playlist context menu (shared Crimson dialogs).
        val menuPlaylist = contextMenuPlaylist
        if (menuPlaylist != null) {
            val isPlaylistBookmarked by remember(menuPlaylist.id) {
                viewModel.observeIsPlaylistBookmarked(menuPlaylist.id)
            }.collectAsStateWithLifecycle(initialValue = false)
            PlaylistContextMenuDialog(
                playlist = menuPlaylist,
                onDismiss = { contextMenuPlaylist = null },
                onOpen = { onPlaylistClick(menuPlaylist.id) },
                onRename = {
                    renameTarget = menuPlaylist.id
                    renameText = menuPlaylist.name
                },
                onDelete = { deleteTarget = menuPlaylist },
                onChangeCover = {
                    coverPickerTarget = menuPlaylist.id
                    coverPicker.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                isBookmarked = isPlaylistBookmarked,
                onToggleBookmark = { viewModel.toggleBookmarkPlaylist(menuPlaylist) }
            )
        }
        // Crimson delete confirmation over the existing deletion path.
        // Only the playlist is removed; library tracks are untouched.
        val pendingDelete = deleteTarget
        if (pendingDelete != null) {
            CrimsonDeletePlaylistDialog(
                playlistName = pendingDelete.name,
                // Pass 1: state reset happens in onDismiss after the shell
                // exit completes; the ViewModel action fires immediately.
                onConfirm = {
                    viewModel.deletePlaylist(pendingDelete.id)
                },
                onDismiss = { deleteTarget = null }
            )
        }
        if (showCreate) {
            CrimsonCreatePlaylistDialog(
                name = newName,
                onNameChange = { newName = it },
                // Pass 1: state reset happens in onDismiss after the shell
                // exit completes; the ViewModel action fires immediately.
                onConfirm = {
                    viewModel.createPlaylist(newName)
                },
                onDismiss = {
                    showCreate = false
                    newName = ""
                }
            )
        }
        if (renameTarget != null) {
            CrimsonRenamePlaylistDialog(
                currentName = uiState.playlists.find { it.id == renameTarget }?.name.orEmpty(),
                name = renameText,
                onNameChange = { renameText = it },
                // Pass 1: state reset happens in onDismiss after the shell
                // exit completes; the ViewModel action fires immediately.
                onConfirm = {
                    renameTarget?.let { viewModel.renamePlaylist(it, renameText) }
                },
                onDismiss = { renameTarget = null }
            )
        }
    }
}
