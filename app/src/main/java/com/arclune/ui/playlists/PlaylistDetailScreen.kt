package com.arclune.ui.playlists

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Shuffle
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.theme.ArcluneTheme
import java.io.File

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

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setCustomCover(uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = ArcluneTheme.colors.primaryBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.playlist?.name ?: "Playlist",
                        color = ArcluneTheme.colors.textPrimary,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    CrimsonIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        size = 36.dp,
                        iconSize = 18.dp,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                },
                actions = {
                    CrimsonIconButton(
                        onClick = { showAdd = true },
                        icon = Icons.Outlined.Add,
                        contentDescription = "Add song",
                        tint = ArcluneTheme.colors.accent,
                        size = 36.dp,
                        iconSize = 18.dp
                    )
                    if (uiState.songs.isNotEmpty()) {
                        CrimsonIconButton(
                            onClick = viewModel::shufflePlay,
                            icon = Icons.Outlined.Shuffle,
                            contentDescription = "Shuffle",
                            tint = ArcluneTheme.colors.accent,
                            size = 36.dp,
                            iconSize = 18.dp
                        )
                        CrimsonIconButton(
                            onClick = viewModel::playAll,
                            icon = Icons.Outlined.PlayArrow,
                            contentDescription = "Play all",
                            tint = ArcluneTheme.colors.accent,
                            size = 36.dp,
                            iconSize = 18.dp,
                            modifier = Modifier.padding(end = 4.dp)
                        )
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
            else -> {
                LazyColumn(
                    modifier = contentModifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(horizontal = adaptiveLayout.horizontalPadding),
                    contentPadding = PaddingValues(bottom = ArcluneTheme.spacing.large)
                ) {
                    item {
                        PlaylistHeader(
                            playlist = uiState.playlist,
                            trackCount = uiState.songs.size,
                            onCoverClick = {
                                photoPicker.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onPlayAll = viewModel::playAll,
                            onShufflePlay = viewModel::shufflePlay,
                            onAddSong = { showAdd = true }
                        )
                    }

                    if (uiState.songs.isEmpty()) {
                        item {
                            Box(Modifier.fillMaxWidth().padding(vertical = ArcluneTheme.spacing.large)) {
                                EmptyState(
                                    icon = Icons.Outlined.MusicNote,
                                    title = "Empty playlist",
                                    description = "Add songs from your library. Playlist order is preserved."
                                )
                            }
                        }
                    } else {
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
        }

        if (showAdd) {
            AlertDialog(
                onDismissRequest = { showAdd = false },
                containerColor = ArcluneTheme.colors.secondaryBg,
                title = { Text("Add songs", color = ArcluneTheme.colors.textPrimary) },
                text = {
                    // Phase 1.1: the O(library × playlist) exclusion filter is a
                    // pure function of the two lists — memoize it so every
                    // recomposition while the dialog is open (progress ticks,
                    // playback ticks) doesn't re-run the scan on Main.
                    val playlistSongs = uiState.songs
                    val available = remember(allSongs, playlistSongs) {
                        allSongs.filter { s -> playlistSongs.none { it.id == s.id } }
                    }
                    if (available.isEmpty()) {
                        Text("All songs already in playlist", color = ArcluneTheme.colors.textMuted)
                    } else {
                        LazyColumn(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                            items(available, key = { it.id.value }) { song ->
                                SongItemRow(
                                    song = song,
                                    onClick = { viewModel.addSong(song.id) },
                                    isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                    isDownloaded = song.source == SongSource.ARCLUNE_DOWNLOAD
                                )
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showAdd = false }) { Text("Done", color = ArcluneTheme.colors.accent) } },
                dismissButton = null
            )
        }
    }
}

@Composable
private fun PlaylistHeader(
    playlist: Playlist?,
    trackCount: Int,
    onCoverClick: () -> Unit,
    onPlayAll: () -> Unit,
    onShufflePlay: () -> Unit,
    onAddSong: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ArcluneTheme.spacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Custom Cover Art
        Box(
            modifier = Modifier
                .size(150.dp)
                .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.medium))
                .background(ArcluneTheme.colors.secondaryBg)
                .clickable(onClick = onCoverClick),
            contentAlignment = Alignment.Center
        ) {
            val coverPath = playlist?.coverPath
            if (!coverPath.isNullOrBlank() && File(coverPath).exists()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(File(coverPath))
                        .crossfade(true)
                        .build(),
                    contentDescription = "Playlist cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Outlined.QueueMusic,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Set Cover",
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }

            // Edit badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(8.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.85f)),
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

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

        // Playlist Name
        Text(
            text = playlist?.name ?: "Playlist",
            style = MaterialTheme.typography.headlineSmall,
            color = ArcluneTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        // Track count
        Text(
            text = if (trackCount == 1) "1 track" else "$trackCount tracks",
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textSecondary
        )

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

        // Action Buttons Row (shared Arclune button system)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArcluneButton(
                text = "Play All",
                onClick = onPlayAll,
                variant = ButtonVariant.PRIMARY,
                size = ButtonSize.SMALL,
                icon = Icons.Outlined.PlayArrow,
                enabled = trackCount > 0
            )

            ArcluneButton(
                text = "Shuffle",
                onClick = onShufflePlay,
                variant = ButtonVariant.SECONDARY,
                size = ButtonSize.SMALL,
                icon = Icons.Outlined.Shuffle,
                enabled = trackCount > 0
            )

            ArcluneButton(
                text = "Add",
                onClick = onAddSong,
                variant = ButtonVariant.OUTLINE,
                size = ButtonSize.SMALL,
                icon = Icons.Outlined.Add
            )
        }
    }
}
