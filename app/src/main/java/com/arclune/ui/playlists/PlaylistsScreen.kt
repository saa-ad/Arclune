package com.arclune.ui.playlists

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import java.io.File
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.QueueMusic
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Playlist
import com.arclune.ui.components.CrimsonDeletePlaylistDialog
import com.arclune.ui.components.CrimsonCreatePlaylistDialog
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.CrimsonRenamePlaylistDialog
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistContextMenuDialog
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlaylistsScreen(
    viewModel: PlaylistsViewModel,
    onPlaylistClick: (Long) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<Long?>(null) }
    var renameText by remember { mutableStateOf("") }
    var contextMenuPlaylist by remember { mutableStateOf<Playlist?>(null) }
    var deleteTarget by remember { mutableStateOf<Playlist?>(null) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = { Text("Playlists", color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleLarge) },
                actions = {
                    CrimsonIconButton(
                        onClick = { showCreate = true },
                        icon = Icons.Outlined.Add,
                        contentDescription = "Create playlist",
                        tint = ArcluneTheme.colors.accent,
                        size = 36.dp,
                        iconSize = 18.dp,
                        modifier = Modifier.padding(end = 4.dp)
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ArcluneTheme.colors.primaryBg)
            )
        }
    ) { innerPadding ->
        when {
            uiState.isLoading -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ArcluneTheme.colors.accent, strokeWidth = 2.dp)
                }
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
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Create Playlist owns the top of the Playlists section:
                    // pinned, always visible, existing creation dialog + path.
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
                    }
                    items(items = uiState.playlists, key = { it.id }) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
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
                                val coverPath = pl.coverPath
                                if (!coverPath.isNullOrBlank() && File(coverPath).exists()) {
                                    SubcomposeAsyncImage(
                                        model = ImageRequest.Builder(LocalContext.current)
                                            .data(File(coverPath))
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "${pl.name} cover",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                        error = {
                                            Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight)
                                        }
                                    )
                                } else {
                                    Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight)
                                }
                            }
                            Column(Modifier.weight(1f).padding(horizontal = ArcluneTheme.spacing.medium)) {
                                Text(pl.name, color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleMedium)
                                Text("${pl.songCount} tracks", color = ArcluneTheme.colors.textMuted, style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { renameTarget = pl.id; renameText = pl.name }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Rename ${pl.name}", tint = ArcluneTheme.colors.textSecondary)
                            }
                            IconButton(onClick = { deleteTarget = pl }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete ${pl.name}", tint = ArcluneTheme.colors.textMuted)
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
            PlaylistContextMenuDialog(
                playlist = menuPlaylist,
                onDismiss = { contextMenuPlaylist = null },
                onOpen = { onPlaylistClick(menuPlaylist.id) },
                onRename = {
                    renameTarget = menuPlaylist.id
                    renameText = menuPlaylist.name
                },
                onDelete = { deleteTarget = menuPlaylist }
            )
        }
        // Crimson delete confirmation over the existing deletion path.
        // Only the playlist is removed; library tracks are untouched.
        val pendingDelete = deleteTarget
        if (pendingDelete != null) {
            CrimsonDeletePlaylistDialog(
                playlistName = pendingDelete.name,
                onConfirm = {
                    viewModel.deletePlaylist(pendingDelete.id)
                    deleteTarget = null
                },
                onDismiss = { deleteTarget = null }
            )
        }
        if (showCreate) {
            CrimsonCreatePlaylistDialog(
                name = newName,
                onNameChange = { newName = it },
                onConfirm = {
                    viewModel.createPlaylist(newName)
                    showCreate = false
                    newName = ""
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
                onConfirm = {
                    renameTarget?.let { viewModel.renamePlaylist(it, renameText) }
                    renameTarget = null
                },
                onDismiss = { renameTarget = null }
            )
        }
    }
}
