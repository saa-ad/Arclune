package com.arclune.ui.playlists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme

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
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = { Text("Playlist", color = ArcluneTheme.colors.textPrimary, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Text("‹", color = ArcluneTheme.colors.textPrimary) }
                },
                actions = {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = "Add song", tint = ArcluneTheme.colors.accent)
                    }
                    if (uiState.songs.isNotEmpty()) {
                        IconButton(onClick = viewModel::playAll) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = "Play all", tint = ArcluneTheme.colors.accent)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ArcluneTheme.colors.primaryBg)
            )
        }
    ) { innerPadding ->
        val adaptiveLayout = ArcluneTheme.adaptiveLayout
        val contentModifier = Modifier
            .fillMaxWidth()
            .let { if (adaptiveLayout.contentMaxWidth != Dp.Unspecified) it.widthIn(max = adaptiveLayout.contentMaxWidth) else it }

        when {
            uiState.isLoading -> {
                Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = ArcluneTheme.colors.accent, strokeWidth = 2.dp)
                }
            }
            uiState.songs.isEmpty() -> {
                Box(Modifier.fillMaxSize().padding(innerPadding)) {
                    EmptyState(
                        icon = Icons.Outlined.MusicNote,
                        title = "Empty playlist",
                        description = "Add songs from your library. Playlist order is preserved."
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = contentModifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = adaptiveLayout.horizontalPadding),
                    contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
                ) {
                    items(items = uiState.songs, key = { it.id.value }) { song ->
                        SongItemRow(
                            song = song,
                            onClick = { viewModel.playSong(song) },
                            showRemove = true,
                            onRemove = { viewModel.removeSong(song.id) },
                            isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                            isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD
                        )
                    }
                }
            }
        }
        if (showAdd) {
            AlertDialog(
                onDismissRequest = { showAdd = false },
                title = { Text("Add songs") },
                text = {
                    val available = allSongs.filter { s -> uiState.songs.none { it.id == s.id } }
                    if (available.isEmpty()) {
                        Text("All songs already in playlist", color = ArcluneTheme.colors.textMuted)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            items(available, key = { it.id.value }) { song ->
                                SongItemRow(
                                    song = song,
                                    onClick = { viewModel.addSong(song.id); },
                                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                    isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD
                                )
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showAdd = false }) { Text("Done") } },
                dismissButton = null
            )
        }
    }
}
