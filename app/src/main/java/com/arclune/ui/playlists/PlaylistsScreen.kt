package com.arclune.ui.playlists

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.ui.components.EmptyState
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalMaterial3Api::class)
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

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = { Text("Playlists", color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { showCreate = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Create playlist", tint = ArcluneTheme.colors.accent)
                    }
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
                LazyColumn(Modifier.fillMaxSize().padding(innerPadding)) {
                    items(items = uiState.playlists, key = { it.id }) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPlaylistClick(pl.id) }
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
                            IconButton(onClick = { viewModel.deletePlaylist(pl.id) }) {
                                Icon(Icons.Outlined.Delete, contentDescription = "Delete ${pl.name}", tint = ArcluneTheme.colors.textMuted)
                            }
                        }
                    }
                }
            }
        }
        if (showCreate) {
            AlertDialog(
                onDismissRequest = { showCreate = false },
                title = { Text("New playlist") },
                text = {
                    OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("Name") }, singleLine = true)
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.createPlaylist(newName); showCreate = false; newName = ""
                    }) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel") } }
            )
        }
        if (renameTarget != null) {
            AlertDialog(
                onDismissRequest = { renameTarget = null },
                title = { Text("Rename playlist") },
                text = {
                    OutlinedTextField(value = renameText, onValueChange = { renameText = it }, label = { Text("Name") }, singleLine = true)
                },
                confirmButton = {
                    TextButton(onClick = {
                        renameTarget?.let { viewModel.renamePlaylist(it, renameText) }
                        renameTarget = null
                    }) { Text("Rename") }
                },
                dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } }
            )
        }
    }
}
