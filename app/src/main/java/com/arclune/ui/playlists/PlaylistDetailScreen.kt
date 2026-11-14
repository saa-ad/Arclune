package com.arclune.ui.playlists

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.StartOffset
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material3.AlertDialog
import com.arclune.ui.components.PlaylistDetailSkeleton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.ui.components.AddToPlaylistDialog
import com.arclune.ui.components.ArcluneButton
import com.arclune.ui.components.ButtonSize
import com.arclune.ui.components.ButtonVariant
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.PlaylistCoverArt
import com.arclune.ui.components.SongContextMenuDialog
import com.arclune.ui.components.SongDataDialog
import com.arclune.ui.components.SongItemRow
import com.arclune.ui.components.selectPlaylistCollageArtworks
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchAlbumHeroFrame
import com.arclune.ui.theme.SketchTapeStrip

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
    var showAdd by remember { mutableStateOf(false) }
    var contextMenuSong by remember { mutableStateOf<Song?>(null) }
    var songForPlaylistPicker by remember { mutableStateOf<Song?>(null) }
    var dataDialogSong by remember { mutableStateOf<Song?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            viewModel.setCustomCover(uri)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Transparent: shared atmospheric background (NavGraph root) shows through.
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = uiState.playlist?.name ?: "Playlist",
                        color = ArcluneTheme.colors.textPrimary,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                navigationIcon = {
                    CrimsonIconButton(
                        onClick = onBack,
                        icon = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Back",
                        size = 48.dp,
                        iconSize = 22.dp,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                },
                actions = {
                    if (uiState.playlist?.isCurated != true) {
                        CrimsonIconButton(
                            onClick = { showAdd = true },
                            icon = Icons.Outlined.Add,
                            contentDescription = "Add song",
                            tint = ArcluneTheme.colors.accent,
                            size = 48.dp,
                            iconSize = 22.dp,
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
                PlaylistDetailSkeleton(
                    modifier = Modifier.padding(innerPadding)
                )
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
                        val songs = uiState.songs
                        val isPlaylistPlaying = isPlaying &&
                            currentPlayingSongId != null &&
                            songs.any { it.id.value == currentPlayingSongId }
                        PlaylistHeader(
                            playlist = uiState.playlist,
                            songs = songs,
                            collageArtworks = remember(songs) {
                                selectPlaylistCollageArtworks(songs)
                            },
                            isPlaylistPlaying = isPlaylistPlaying,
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
                            val isCurrent = isPlaying && currentPlayingSongId == song.id.value
                            val isFav = remember(favoriteSongIds, song) {
                                song.id in favoriteSongIds ||
                                (song.providerId != null && song.providerTrackId != null &&
                                    favoriteSongIds.any {
                                        it.value.equals("${song.providerId}:${song.providerTrackId}", ignoreCase = true) ||
                                        it.value.equals(song.providerTrackId, ignoreCase = true)
                                    })
                            }
                            SongItemRow(
                                song = song,
                                onClick = { viewModel.playSong(song) },
                                onLongClick = { contextMenuSong = song },
                                showFavorite = true,
                                isFavorite = isFav,
                                onFavoriteToggle = { viewModel.toggleFavorite(song.id) },
                                showRemove = uiState.playlist?.isCurated != true,
                                onRemove = { viewModel.removeSong(song.id) },
                                isPlaying = isCurrent,
                                isSelected = isCurrent,
                                isDownloaded = song.isDownloaded
                            )
                        }
                    }

                    if (uiState.recommendations.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.large))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = ArcluneTheme.spacing.small, vertical = ArcluneTheme.spacing.extraSmall),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Recommended Songs",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = ArcluneTheme.colors.textPrimary
                                    )
                                    Text(
                                        text = "Based on playlist genre, tempo & artists",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ArcluneTheme.colors.textMuted
                                    )
                                }
                                IconButton(onClick = viewModel::refreshRecommendations) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = "Refresh recommendations",
                                        tint = ArcluneTheme.colors.accent
                                    )
                                }
                            }
                        }

                        items(items = uiState.recommendations, key = { "rec-${it.id.value}" }) { song ->
                            SongItemRow(
                                song = song,
                                onClick = { viewModel.playSong(song) },
                                showAdd = true,
                                onAdd = { viewModel.addRecommendedSong(song) },
                                isPlaying = isPlaying && currentPlayingSongId == song.id.value,
                                isDownloaded = song.isDownloaded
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
                                    isDownloaded = song.isDownloaded
                                )
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showAdd = false }) { Text("Done", color = ArcluneTheme.colors.accent) } },
                dismissButton = null
            )
        }

        // Song Context Menu Dialog (Play, Add to Playlist, Favorite, Download, View Data)
        contextMenuSong?.let { song ->
            val downloadState = viewModel.downloadMenuState(song)
            val isFav = song.id in favoriteSongIds ||
                (song.providerId != null && song.providerTrackId != null &&
                    favoriteSongIds.any {
                        it.value.equals("${song.providerId}:${song.providerTrackId}", ignoreCase = true) ||
                        it.value.equals(song.providerTrackId, ignoreCase = true)
                    })
            SongContextMenuDialog(
                song = song,
                isFavorite = isFav,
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

        // Add to Playlist Dialog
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

        // Song Metadata Dialog
        dataDialogSong?.let { song ->
            SongDataDialog(
                song = song,
                onDismiss = { dataDialogSong = null }
            )
        }
    }
}

@Composable
private fun PlaylistHeader(
    playlist: Playlist?,
    songs: List<Song>,
    collageArtworks: List<Uri>,
    isPlaylistPlaying: Boolean,
    onCoverClick: () -> Unit,
    onPlayAll: () -> Unit,
    onShufflePlay: () -> Unit,
    onAddSong: () -> Unit,
    modifier: Modifier = Modifier
) {
    val trackCount = songs.size
    // Total duration from canonical hydrated metadata (downloaded, streamed-only,
    // and favorite tracks alike). Unknown durations are skipped gracefully.
    val totalDurationMs = remember(songs) {
        TimeUtils.sumKnownDurationsMs(songs.map { it.durationMs })
    }
    val totalDurationLabel = remember(totalDurationMs) {
        TimeUtils.formatTotalDuration(totalDurationMs)
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(ArcluneTheme.spacing.medium),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Custom Cover Art
        val isSketchCover = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
        val isCurated = playlist?.isCurated == true
        val coverClickModifier = if (!isCurated) {
            Modifier.clickable(onClick = onCoverClick)
        } else {
            Modifier
        }
        Box(
            modifier = Modifier
                .size(150.dp)
                .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.medium))
                .background(ArcluneTheme.colors.secondaryBg)
                .then(coverClickModifier),
            contentAlignment = Alignment.Center
        ) {
            if (isSketchCover) {
                // Scrapbook mount: collage/custom cover shows through the
                // transparent opening of the approved torn-paper raster, held
                // by a real tape asset. Dynamic cover logic untouched.
                SketchAlbumHeroFrame(
                    modifier = Modifier.fillMaxSize()
                ) {
                    PlaylistCoverArt(
                        coverPath = playlist?.coverPath,
                        collageArtworks = collageArtworks,
                        contentDescription = "Playlist cover",
                        modifier = Modifier.fillMaxSize(),
                        fallback = {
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
                    )
                }
                SketchTapeStrip(
                    modifier = Modifier.align(Alignment.TopCenter),
                    width = 52.dp,
                    angleDeg = -4f
                )
            } else {
                PlaylistCoverArt(
                    coverPath = playlist?.coverPath,
                    collageArtworks = collageArtworks,
                    contentDescription = "Playlist cover",
                    modifier = Modifier.fillMaxSize(),
                    fallback = {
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
                )
            }

            if (!isCurated) {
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
        }

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

        // Subtitle (e.g. "A gift from the developer.")
        if (!playlist?.subtitle.isNullOrBlank()) {
            Text(
                text = playlist!!.subtitle!!,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp
                ),
                color = ArcluneTheme.colors.accent,
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        // Playlist Name
        Text(
            text = playlist?.name ?: "Playlist",
            style = MaterialTheme.typography.headlineSmall,
            color = ArcluneTheme.colors.textPrimary,
            fontWeight = FontWeight.Bold
        )

        // Description (curated or custom description)
        if (!playlist?.description.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = playlist!!.description!!,
                style = MaterialTheme.typography.bodySmall,
                color = ArcluneTheme.colors.textMuted,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium)
            )
        }

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))

        // Track count + total duration
        val countText = if (trackCount == 1) "1 track" else "$trackCount tracks"
        Text(
            text = if (totalDurationLabel.isNotBlank()) "$countText • $totalDurationLabel"
                else countText,
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textSecondary
        )

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

        // PRIMARY: full-width hero Play All — the unmistakable primary action.
        PlaylistPlayAllButton(
            isPlaylistPlaying = isPlaylistPlaying,
            enabled = trackCount > 0,
            onClick = onPlayAll
        )

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

        // SECONDARY: Shuffle / Add Song
        if (isCurated) {
            ArcluneButton(
                text = "Shuffle",
                onClick = onShufflePlay,
                variant = ButtonVariant.SECONDARY,
                size = ButtonSize.LARGE,
                icon = Icons.Outlined.Shuffle,
                enabled = trackCount > 0,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ArcluneButton(
                    text = "Shuffle",
                    onClick = onShufflePlay,
                    variant = ButtonVariant.SECONDARY,
                    size = ButtonSize.LARGE,
                    icon = Icons.Outlined.Shuffle,
                    enabled = trackCount > 0,
                    modifier = Modifier.weight(1f)
                )

                ArcluneButton(
                    text = "Add Song",
                    onClick = onAddSong,
                    variant = ButtonVariant.OUTLINE,
                    size = ButtonSize.LARGE,
                    icon = Icons.Outlined.Add,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

/**
 * Full-width hero Play All. Same crimson/wine identity, shapes, and typography
 * tokens as [ArcluneButton] (PRIMARY/HERO treatment), with press-scale feedback
 * from the shared motion system and a compact playing indicator while this
 * playlist is the active playing queue. Pure UI state — no playback interference.
 * Fixed height throughout: activation/playing states never shift layout.
 */
@Composable
private fun PlaylistPlayAllButton(
    isPlaylistPlaying: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val pressSource = remember { MutableInteractionSource() }
    val isPressed by pressSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = if (ArcluneTheme.isReducedMotion) tween(0) else ArcluneTheme.motion.fast,
        label = "playAllPress"
    )
    val containerColor = ArcluneTheme.colors.accent
    val contentColor = Color.White
    val shape = if (isSketch) ArcluneTheme.shapes.organicMedium else ArcluneTheme.shapes.medium

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            },
        shape = shape,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.4f),
        shadowElevation = 2.dp,
        onClick = onClick,
        enabled = enabled,
        interactionSource = pressSource
    ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp, vertical = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (isPlaylistPlaying) {
                    PlayingBars(color = contentColor)
                } else {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = null,
                        tint = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                        modifier = Modifier.size(24.dp)
                    )
                }
                Text(
                    text = if (isPlaylistPlaying) "NOW PLAYING" else "PLAY ALL",
                    style = MaterialTheme.typography.headlineSmall,
                    color = contentColor.copy(alpha = if (enabled) 1f else 0.4f),
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
}

/**
 * Compact three-bar playing indicator. Gentle looped motion only; renders as
 * static bars under reduced motion. Fixed bounds — animates in place.
 */
@Composable
private fun PlayingBars(
    color: Color,
    modifier: Modifier = Modifier
) {
    if (ArcluneTheme.isReducedMotion) {
        Row(
            modifier = modifier.height(22.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            repeat(3) {
                Box(
                    modifier = Modifier
                        .width(4.dp)
                        .fillMaxHeight(0.6f)
                        .clip(RoundedCornerShape(2.dp))
                        .background(color)
                )
            }
        }
        return
    }
    val infinite = rememberInfiniteTransition(label = "playingBars")
    val durations = remember { listOf(450, 620, 520) }
    Row(
        modifier = modifier.height(22.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        durations.forEachIndexed { index, duration ->
            val fraction by infinite.animateFloat(
                initialValue = 0.3f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(duration, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse,
                    initialStartOffset = StartOffset(index * 140)
                ),
                label = "playingBar$index"
            )
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight(fraction)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}
