package com.arclune.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneDropdownMenu
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.CrimsonQueueCard
import com.arclune.ui.components.CrimsonSeekBar
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.MiniPlayer
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.visualizer.VisualizerCanvas
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import kotlin.math.roundToInt


/**
 * Full-screen atmospheric ARCLUNE Main Player screen.
 * Follows the ARCLUNE Master Design Sheet (Section 6. Core App UI - D. Player).
 */
@Composable
fun PlayerScreen(
    viewModel: MainPlayerViewModel,
    onNavigateBack: () -> Unit = {},
    onVisualizerModeChange: (VisualizerMode) -> Unit = { mode -> viewModel.setVisualizerMode(mode) },
    onOpenVisualizerSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val playbackState by viewModel.playbackController.playbackState.collectAsStateWithLifecycle()
    val lyricsUiState by viewModel.lyricsUiState.collectAsStateWithLifecycle()
    val visualizerMode by viewModel.visualizerMode.collectAsStateWithLifecycle()
    val isVisualizerEnabled by viewModel.isVisualizerEnabled.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isCurrentFavorite.collectAsStateWithLifecycle()
    val syncOffsetMs by viewModel.syncOffsetMs.collectAsStateWithLifecycle()
    val queueInfo = viewModel.getQueuePositionInfo()

    PlayerContent(
        playbackState = playbackState,
        lyricsUiState = lyricsUiState,
        visualizerStateProvider = { viewModel.visualizerState.value },
        visualizerMode = visualizerMode,
        isVisualizerEnabled = isVisualizerEnabled,
        isFavorite = isFavorite,
        queueInfo = queueInfo,
        syncOffsetMs = syncOffsetMs,
        onSyncOffsetChange = viewModel::setSyncOffsetMs,
        onToggleFavorite = viewModel::toggleFavorite,
        onRefreshLyrics = { viewModel.refreshLyrics() },
        onPlayPause = {
            if (playbackState.isPlaying) {
                viewModel.playbackController.pause()
            } else {
                viewModel.playbackController.resume()
            }
        },
        onSkipNext = viewModel.playbackController::skipNext,
        onSkipPrevious = viewModel.playbackController::skipPrevious,
        onSeekTo = viewModel.playbackController::seekTo,
        onToggleShuffle = viewModel.playbackController::toggleShuffle,
        onCycleRepeat = viewModel.playbackController::cycleRepeatMode,
        onNavigateBack = onNavigateBack,
        onVisualizerModeChange = onVisualizerModeChange,
        onOpenVisualizerSettings = onOpenVisualizerSettings,
        modifier = modifier
    )
}


@Composable
fun PlayerContent(
    playbackState: PlaybackState,
    lyricsUiState: LyricsUiState = LyricsUiState.Empty,
    visualizerState: VisualizerState = VisualizerState(),
    visualizerStateProvider: () -> VisualizerState = { visualizerState },
    visualizerMode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    isVisualizerEnabled: Boolean = true,
    isFavorite: Boolean = false,
    queueInfo: String? = null,
    syncOffsetMs: Long = 0L,
    onSyncOffsetChange: (Long) -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onRefreshLyrics: () -> Unit = {},
    onPlayPause: () -> Unit = {},
    onSkipNext: () -> Unit = {},
    onSkipPrevious: () -> Unit = {},
    onSeekTo: (Long) -> Unit = {},
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onNavigateBack: () -> Unit = {},
    onVisualizerModeChange: (VisualizerMode) -> Unit = {},
    onOpenVisualizerSettings: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val song = playbackState.currentSong
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val artworkWidthFraction = adaptiveLayout.artworkWidthFraction

    // Maximized lyrics state — overlay over entire player
    var lyricsMaximized by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ArcluneTheme.colors.primaryBg)
    ) {
        if (song == null) {
            // Empty state when nothing is currently loaded/playing
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                PlayerTopBar(
                    queueInfo = null,
                    onNavigateBack = onNavigateBack
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(ArcluneTheme.spacing.large),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Outlined.GraphicEq,
                        title = "No Track Playing",
                        description = "Select a track from your library to start listening."
                    )
                }
            }
        } else {
            // 1. Atmospheric Ambient Background Treatment
            AtmosphericBackground(artworkUri = song.artworkUri)

            // 2. Main Player — fixed top bar + scrollable content + fixed controls
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Bar — always fixed at top, never scrolls
                PlayerTopBar(
                    queueInfo = queueInfo,
                    onRefreshLyrics = onRefreshLyrics,
                    onNavigateBack = onNavigateBack,
                    syncOffsetMs = syncOffsetMs,
                    onSyncOffsetChange = onSyncOffsetChange,
                    horizontalPadding = adaptiveLayout.horizontalPadding
                )

                // Scrollable player content area:
                // artwork → metadata → seek → visualizer → lyrics
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(scrollState),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Large Artwork with dynamic scale and swipe gesture
                    ArtworkPresentation(
                        song = song,
                        isPlaying = playbackState.isPlaying,
                        onSwipeNext = onSkipNext,
                        onSwipePrevious = onSkipPrevious,
                        modifier = Modifier
                            .fillMaxWidth(artworkWidthFraction)
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    // Track Title, Artist, Album & Format Pill
                    TrackMetadataSection(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        isPreview = song.source == com.arclune.domain.model.SongSource.PREVIEW
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    // Compact lyrics context — moved up into the space freed
                    // by the removed word box; word emphasis lives inside
                    // the active line (same sync state as Full Lyrics).
                    LyricsPanel(
                        lyricsUiState = lyricsUiState,
                        songId = song.id.value,
                        onMaximize = { lyricsMaximized = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = adaptiveLayout.horizontalPadding)
                            .height(120.dp)
                    )

                    Spacer(modifier = Modifier.height(4.dp))

                    // Real-time FFT visualizer — compact strip (halted when visualizer disabled)
                    if (isVisualizerEnabled) {
                        VisualizerCanvas(
                            visualizerStateProvider = visualizerStateProvider,
                            isPlaying = playbackState.isPlaying,
                            mode = visualizerMode,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .padding(horizontal = adaptiveLayout.horizontalPadding)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }

                // Fixed bottom cluster: transport → seek → utility row → queue card
                PlaybackControlsRow(
                    isPlaying = playbackState.isPlaying,
                    shuffleState = playbackState.shuffleState,
                    repeatMode = playbackState.repeatMode,
                    onPlayPause = onPlayPause,
                    onSkipPrevious = onSkipPrevious,
                    onSkipNext = onSkipNext,
                    onToggleShuffle = onToggleShuffle,
                    onCycleRepeat = onCycleRepeat,
                    horizontalPadding = adaptiveLayout.horizontalPadding
                )

                // Progress Slider & Timestamps
                SeekScrubber(
                    currentPositionMs = playbackState.currentPositionMs,
                    durationMs = playbackState.durationMs,
                    onSeekTo = onSeekTo
                )

                PlayerUtilityRow(
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onOpenVisualizerSettings = onOpenVisualizerSettings,
                    horizontalPadding = adaptiveLayout.horizontalPadding
                )

                CrimsonQueueCard(
                    queueInfo = queueInfo,
                    title = song.title,
                    artist = song.artist,
                    modifier = Modifier.padding(
                        horizontal = adaptiveLayout.horizontalPadding,
                        vertical = 8.dp
                    )
                )
            }

            // 3. Maximized lyrics overlay — slides in over the player
            AnimatedVisibility(
                visible = lyricsMaximized,
                enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
            ) {
                MaximizedLyricsView(
                    lyricsUiState = lyricsUiState,
                    songTitle = song.title,
                    artist = song.artist,
                    album = song.album,
                    artworkUri = song.artworkUri,
                    isPlaying = playbackState.isPlaying,
                    onPlayPause = onPlayPause,
                    onSkipNext = onSkipNext,
                    onDismiss = { lyricsMaximized = false }
                )
            }
        }
    }
}

/**
 * Top bar: collapse chevron, centered "FULL PLAYER" header with queue
 * indicator, and the song-options menu (reload lyrics, lyric sync).
 * Visualizer entry lives on the dedicated Visualizer button below transport.
 */
@Composable
private fun PlayerTopBar(
    queueInfo: String?,
    onRefreshLyrics: () -> Unit = {},
    onNavigateBack: () -> Unit,
    syncOffsetMs: Long = 0L,
    onSyncOffsetChange: (Long) -> Unit = {},
    horizontalPadding: Dp = ArcluneTheme.spacing.medium,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        CrimsonIconButton(
            onClick = onNavigateBack,
            icon = Icons.Outlined.KeyboardArrowDown,
            contentDescription = "Collapse player",
            size = 36.dp,
            iconSize = 20.dp
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "FULL PLAYER",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 14.sp,
                    letterSpacing = 1.2.sp
                ),
                color = ArcluneTheme.colors.textPrimary,
                fontWeight = FontWeight.SemiBold
            )

            if (!queueInfo.isNullOrBlank()) {
                Text(
                    text = queueInfo,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = ArcluneTheme.colors.accent,
                    letterSpacing = 1.0.sp
                )
            }
        }

        // Song options button anchored in a Box so the popup has a valid anchor.
        Box {
            CrimsonIconButton(
                onClick = { expanded = !expanded },
                icon = Icons.Outlined.MoreVert,
                contentDescription = "Song options",
                tint = ArcluneTheme.colors.textSecondary,
                size = 36.dp,
                iconSize = 18.dp
            )
            var showSyncPanel by remember { mutableStateOf(false) }
            ArcluneDropdownMenu(
                expanded = expanded,
                onDismissRequest = {
                    expanded = false
                    showSyncPanel = false
                },
                widthMin = 232.dp,
                widthMax = 280.dp
            ) {
                // Song options header (non-interactive label)
                DropdownMenuItem(
                    text = {
                        Text(
                            "Song options",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 1.0.sp
                            ),
                            color = ArcluneTheme.colors.textMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    onClick = { /* no-op, header */ },
                    enabled = false
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            "Reload lyrics",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = {
                        onRefreshLyrics()
                        expanded = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Reload lyrics",
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            "Adjust lyric sync",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = { showSyncPanel = !showSyncPanel },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Adjust lyric sync",
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = if (showSyncPanel) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                androidx.compose.animation.AnimatedVisibility(visible = showSyncPanel) {
                    LyricSyncPanel(
                        offsetMs = syncOffsetMs,
                        onOffsetCommit = onSyncOffsetChange,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

/**
 * Inline lyric-sync adjustment panel inside the song-options menu.
 *
 * Operates on the existing per-song sync offset
 * ([MainPlayerViewModel.syncOffsetMs] / [MainPlayerViewModel.setSyncOffsetMs],
 * persisted via LyricsRepository/Room, range ±5000ms). Commits on release,
 * not on every drag tick. No second sync system.
 */
@Composable
private fun LyricSyncPanel(
    offsetMs: Long,
    onOffsetCommit: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val restFraction = ((offsetMs + 5000L).toFloat() / 10000f).coerceIn(0f, 1f)
    val displayFraction = if (dragging) dragFraction else restFraction
    val displayOffsetMs = (-5000L + displayFraction * 10000f).toLong()
    val offsetLabel = when {
        displayOffsetMs == 0L -> "In sync"
        displayOffsetMs > 0L -> "+${displayOffsetMs} ms"
        else -> "${displayOffsetMs} ms"
    }

    Column(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Lyrics sync",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                color = ArcluneTheme.colors.textPrimary,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = offsetLabel,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.accent,
                fontWeight = FontWeight.SemiBold
            )
        }
        CrimsonSeekBar(
            fraction = displayFraction,
            onSeekStart = {
                dragging = true
                dragFraction = restFraction
            },
            onSeek = { dragFraction = it },
            onSeekEnd = {
                dragging = false
                onOffsetCommit((-5000L + it * 10000f).toLong().coerceIn(-5000L, 5000L))
            },
            contentDescriptionText = "Lyrics sync offset"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Earlier",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ArcluneTheme.colors.textMuted
            )
            if (offsetMs != 0L && !dragging) {
                Text(
                    text = "Reset",
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = ArcluneTheme.colors.accent,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(onClick = { onOffsetCommit(0L) })
                )
            }
            Text(
                text = "Later",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = ArcluneTheme.colors.textMuted
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

/**
 * Atmospheric background that renders a blurred artwork glow layered with
 * a deep twilight radial glow and a vertical darkening vignette for contrast.
 */
@Composable
private fun AtmosphericBackground(
    artworkUri: android.net.Uri?,
    modifier: Modifier = Modifier
) {
    val primaryBg = ArcluneTheme.colors.primaryBg
    val deepTwilight = ArcluneTheme.colors.deepTwilight
    val accent = ArcluneTheme.colors.accent

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle blurred artwork in the background
        if (artworkUri != null) {
            SubcomposeAsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(artworkUri)
                    .crossfade(300)
                    .build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .alpha(0.18f)
                    .blur(radius = 70.dp)
            )
        }

        // Deep twilight and accent radial gradient centered behind artwork
        androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        deepTwilight.copy(alpha = 0.35f),
                        accent.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = Offset(size.width / 2f, size.height * 0.35f),
                    radius = size.width * 0.90f
                )
            )
        }

        // Vertical gradient overlay ensuring WCAG AAA contrast for text and controls
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.45f to primaryBg.copy(alpha = 0.45f),
                        0.80f to primaryBg.copy(alpha = 0.92f),
                        1.0f to primaryBg
                    )
                )
        )
    }
}

/**
 * Large Album Artwork presentation with:
 * - Rounded corners & subtle border stroke
 * - Playback-state scale animation (1.0f when playing, 0.93f when paused)
 * - Horizontal swipe gestures for skip next / previous
 * - Respects reduced-motion accessibility preference
 */
@Composable
private fun ArtworkPresentation(
    song: com.arclune.domain.model.Song,
    isPlaying: Boolean,
    onSwipeNext: () -> Unit,
    onSwipePrevious: () -> Unit,
    modifier: Modifier = Modifier
) {
    var dragOffsetX by remember { mutableFloatStateOf(0f) }
    val animatedDragOffset by animateFloatAsState(
        targetValue = dragOffsetX,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "artworkDragOffset"
    )

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val artworkScaleAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> = if (isReducedMotion) {
        // No animation when reduced motion is enabled
        androidx.compose.animation.core.tween(0)
    } else {
        spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        )
    }

    val artworkScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.93f,
        animationSpec = artworkScaleAnimationSpec,
        label = "artworkScale"
    )

    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 72.dp.toPx() }

    Box(
        modifier = modifier
            .padding(horizontal = ArcluneTheme.spacing.large),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .aspectRatio(1f)
                .graphicsLayer {
                    translationX = animatedDragOffset
                    scaleX = artworkScale
                    scaleY = artworkScale
                    shadowElevation = 24.dp.toPx()
                    shape = RoundedCornerShape(20.dp)
                    clip = true
                }
                .border(
                    BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f)),
                    shape = RoundedCornerShape(20.dp)
                )
                .pointerInput(song.id) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            if (dragOffsetX < -swipeThresholdPx) {
                                onSwipeNext()
                            } else if (dragOffsetX > swipeThresholdPx) {
                                onSwipePrevious()
                            }
                            dragOffsetX = 0f
                        },
                        onDragCancel = {
                            dragOffsetX = 0f
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            dragOffsetX = (dragOffsetX + dragAmount).coerceIn(-180f, 180f)
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            ArcluneArtwork(
                artworkUri = song.artworkUri,
                contentDescription = "${song.title} artwork",
                shape = RoundedCornerShape(20.dp),
                iconSize = 72.dp,
                targetSize = 1024,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Track metadata section: title, artist, album, and local audio format badge.
 */
@Composable
private fun TrackMetadataSection(
    title: String,
    artist: String,
    album: String,
    isPreview: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.large)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.3.sp
            ),
            color = ArcluneTheme.colors.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))

        Text(
            text = artist,
            style = MaterialTheme.typography.titleMedium.copy(
                fontSize = 14.sp,
                fontWeight = FontWeight.Normal
            ),
            color = ArcluneTheme.colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )

        if (album.isNotBlank() && album != "Unknown Album") {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = album,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Light
                ),
                color = ArcluneTheme.colors.textMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

        // Subtle format tag
        Surface(
            shape = RoundedCornerShape(ArcluneTheme.cornerRadius.pill),
            color = if (isPreview) ArcluneTheme.colors.accent.copy(alpha = 0.15f) else ArcluneTheme.colors.secondaryBg.copy(alpha = 0.7f),
            border = BorderStroke(0.5.dp, if (isPreview) ArcluneTheme.colors.accent.copy(alpha = 0.4f) else ArcluneTheme.colors.border)
        ) {
            Text(
                text = if (isPreview) "CATALOG PREVIEW • 30S" else "LOCAL AUDIO • LOSSLESS",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = if (isPreview) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                letterSpacing = 1.0.sp,
                fontWeight = if (isPreview) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
    }
}


/**
 * Interactive Seek Scrubber: thin crimson track with non-jumping drag
 * tracking, tap-to-seek, and duration formatting.
 */
@Composable
private fun SeekScrubber(
    currentPositionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val duration = if (durationMs > 0) durationMs else 1L
    val restFraction = currentPositionMs.toFloat() / duration.toFloat()
    val displayFraction = if (isDragging) dragFraction else restFraction.coerceIn(0f, 1f)
    val displayPosition = (displayFraction * duration).toLong().coerceIn(0L, duration)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.large)
    ) {
        CrimsonSeekBar(
            fraction = displayFraction,
            onSeekStart = {
                isDragging = true
                dragFraction = restFraction.coerceIn(0f, 1f)
            },
            onSeek = { fraction ->
                dragFraction = fraction
            },
            onSeekEnd = { fraction ->
                onSeekTo((fraction * duration).toLong().coerceIn(0L, duration))
                isDragging = false
            },
            contentDescriptionText = "Playback position, ${TimeUtils.formatDuration(displayPosition)} of ${TimeUtils.formatDuration(duration)}"
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = TimeUtils.formatDuration(displayPosition),
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textMuted
            )
            Text(
                text = TimeUtils.formatDuration(duration),
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textMuted
            )
        }
    }
}

/**
 * Playback controls row: Shuffle, Previous, Hero Play/Pause, Next, Repeat.
 * Compact centered transport per the design sheet.
 */
@Composable
private fun PlaybackControlsRow(
    isPlaying: Boolean,
    shuffleState: ShuffleState,
    repeatMode: RepeatMode,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    horizontalPadding: Dp = ArcluneTheme.spacing.large,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Shuffle Button
        val isShuffleOn = shuffleState == ShuffleState.ON
        IconButton(
            onClick = onToggleShuffle,
            modifier = Modifier
                .size(40.dp)
                .semantics {
                    contentDescription = if (isShuffleOn) "Shuffle enabled" else "Shuffle disabled"
                }
        ) {
            Icon(
                imageVector = Icons.Outlined.Shuffle,
                contentDescription = null,
                tint = if (isShuffleOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }

        // Previous Button
        IconButton(
            onClick = onSkipPrevious,
            modifier = Modifier
                .size(48.dp)
                .semantics {
                    contentDescription = "Previous track"
                }
        ) {
            Icon(
                imageVector = Icons.Outlined.SkipPrevious,
                contentDescription = null,
                tint = ArcluneTheme.colors.textPrimary,
                modifier = Modifier.size(30.dp)
            )
        }

        // Hero Play/Pause Button
        // Read reduced-motion state in composable scope for AnimatedContent transitionSpec
        val isReducedMotion = ArcluneTheme.isReducedMotion
        val playPauseTransitionSpec = if (isReducedMotion) {
            fadeIn(animationSpec = tween(0)) togetherWith fadeOut(animationSpec = tween(0))
        } else {
            fadeIn(animationSpec = tween(150)) togetherWith fadeOut(animationSpec = tween(150))
        }

        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(CircleShape)
                .background(ArcluneTheme.colors.accent)
                .clickable(
                    onClick = onPlayPause,
                    role = Role.Button
                )
                .semantics {
                    contentDescription = if (isPlaying) "Pause" else "Play"
                },
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = { playPauseTransitionSpec },
                label = "playPauseHeroIcon"
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = Color.Black,
                    modifier = Modifier.size(34.dp)
                )
            }
        }

        // Next Button
        IconButton(
            onClick = onSkipNext,
            modifier = Modifier
                .size(48.dp)
                .semantics {
                    contentDescription = "Next track"
                }
        ) {
            Icon(
                imageVector = Icons.Outlined.SkipNext,
                contentDescription = null,
                tint = ArcluneTheme.colors.textPrimary,
                modifier = Modifier.size(30.dp)
            )
        }

        // Repeat Button
        val isRepeatOn = repeatMode != RepeatMode.OFF
        val repeatIcon = if (repeatMode == RepeatMode.REPEAT_ONE) {
            Icons.Outlined.RepeatOne
        } else {
            Icons.Outlined.Repeat
        }
        val repeatDesc = when (repeatMode) {
            RepeatMode.OFF -> "Repeat off"
            RepeatMode.REPEAT_ALL -> "Repeat all"
            RepeatMode.REPEAT_ONE -> "Repeat one"
        }

        IconButton(
            onClick = onCycleRepeat,
            modifier = Modifier
                .size(40.dp)
                .semantics {
                    contentDescription = repeatDesc
                }
        ) {
            Icon(
                imageVector = repeatIcon,
                contentDescription = null,
                tint = if (isRepeatOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * Utility row below transport (design-sheet lower player controls):
 * favorite toggle + Visualizer entry pill (opens visualizer settings).
 */
@Composable
private fun PlayerUtilityRow(
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenVisualizerSettings: () -> Unit,
    horizontalPadding: Dp = ArcluneTheme.spacing.large,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        CrimsonIconButton(
            onClick = onToggleFavorite,
            icon = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            contentDescription = if (isFavorite) "Unfavorite" else "Favorite",
            tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
            size = 36.dp,
            iconSize = 18.dp
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(ArcluneTheme.colors.accent)
                .clickable(onClick = onOpenVisualizerSettings)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.GraphicEq,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Visualizer",
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                color = Color.Black,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

// ── Lyrics Composables ────────────────────────────────────────────────────────

/**
 * Dispatches between the four [LyricsUiState] variants.
 *
 * Called only when [lyricsUiState] is NOT [LyricsUiState.Empty], so the
 * panel never occupies vertical space when no lyrics are available.
 *
 * Includes a maximize chevron button that the caller can use to expand lyrics
 * into the full-screen [MaximizedLyricsView].
 */
@Composable
private fun LyricsPanel(
    lyricsUiState: LyricsUiState,
    songId: String,
    onMaximize: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        when (lyricsUiState) {
            is LyricsUiState.Loading -> {
                Text(
                    text = "Loading lyrics…",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted,
                    textAlign = TextAlign.Center
                )
            }

            is LyricsUiState.Error -> {
                Text(
                    text = "Lyrics unavailable",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted,
                    textAlign = TextAlign.Center
                )
            }

            is LyricsUiState.Loaded -> {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Compact lyrics context: scroll list + maximize entry.
                    // Word-level emphasis lives inside the active line
                    // (Full Lyrics Mode), not in a dedicated word box.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(
                            onClick = onMaximize,
                            modifier = Modifier
                                .size(32.dp)
                                .semantics { contentDescription = "Open full lyrics" }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowUp,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    LyricsScrollView(
                        songId = songId,
                        lines = lyricsUiState.lines,
                        activeIndex = lyricsUiState.activeIndex,
                        activeWordIndex = lyricsUiState.activeWordIndex,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
            }

            is LyricsUiState.Empty -> {
                Text(
                    text = "No lyrics available",
                    style = MaterialTheme.typography.bodySmall,
                    color = ArcluneTheme.colors.textMuted,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Full-screen maximized lyrics overlay — the dedicated Lyrics Mode
 * presentation (design-sheet phone 4).
 *
 * Compact header, vertically centered synchronized lyrics with a strongly
 * emphasized active line, persistent current-word display, and the mini
 * player at the bottom. Uses the existing sync logic and activeIndex;
 * no new playback timer or lyrics engine.
 */
@Composable
private fun MaximizedLyricsView(
    lyricsUiState: LyricsUiState,
    songTitle: String,
    artist: String,
    album: String,
    artworkUri: android.net.Uri?,
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ArcluneTheme.colors.primaryBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Compact header: dismiss + LYRICS MODE + song context
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = "Close lyrics" }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "LYRICS MODE",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            letterSpacing = 1.2.sp
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Text(
                        text = "$songTitle • $artist",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = ArcluneTheme.colors.textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }

                // Balance spacer matching the dismiss button
                Spacer(modifier = Modifier.size(36.dp))
            }

            // The lyrics — full height scrollable, active line emphasized
            // with in-line word highlighting (existing sync state).
            when (lyricsUiState) {
                is LyricsUiState.Loaded -> {
                    LyricsScrollView(
                        songId = songTitle, // use title as key since we're in maximized mode for same song
                        lines = lyricsUiState.lines,
                        activeIndex = lyricsUiState.activeIndex,
                        activeWordIndex = lyricsUiState.activeWordIndex,
                        isMaximized = true,
                        centerActive = true,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    )
                }
                is LyricsUiState.Loading -> {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Loading lyrics…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                else -> {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No lyrics available",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textMuted,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Mini player anchored at the bottom (design-sheet phone 4)
            MiniPlayer(
                title = songTitle,
                artist = artist,
                artworkUri = artworkUri,
                isPlaying = isPlaying,
                onPlayPauseClick = onPlayPause,
                onSkipNextClick = onSkipNext,
                onClick = onDismiss
            )
        }
    }
}

/**
 * Scrollable lyrics list that keeps the active lyric line visible.
 *
 * Default (inline panel) behaviour:
 * - Auto-scrolls when [activeIndex] transitions.
 * - Targets [activeIndex] - 1 so the active line sits with context.
 * - Seeking / large index jumps instantly snap via scrollToItem.
 * - [LaunchedEffect(songId)] scrolls to top on track changes.
 * - Free manual scrolling by user is supported.
 *
 * Centered (Full Lyrics Mode) behaviour ([centerActive] = true):
 * - The active line is the visual anchor: top/bottom spacers of half the
 *   measured viewport let the first and last lines reach the center, and
 *   every scroll correction is computed from the active item's MEASURED
 *   offset/size in LazyListState.layoutInfo (no assumed line heights).
 * - Lines fade/scale with distance from the active line (cinematic viewport).
 * - The center is derived from the actual measured viewport (the weighted
 *   list area between the header and the mini player).
 */
@Composable
private fun LyricsScrollView(
    songId: String,
    lines: List<LyricsLine>,
    activeIndex: Int,
    activeWordIndex: Int? = null,
    isMaximized: Boolean = false,
    centerActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val isReducedMotion = ArcluneTheme.isReducedMotion

    if (!centerActive) {
        // Reset to top when song changes
        LaunchedEffect(songId) {
            listState.scrollToItem(0)
        }

        // Scroll to active line when active index transitions
        LaunchedEffect(activeIndex) {
            if (activeIndex >= 0 && activeIndex < lines.size) {
                val targetIndex = maxOf(0, activeIndex - 1)
                val currentFirst = listState.firstVisibleItemIndex
                if (isReducedMotion || kotlin.math.abs(targetIndex - currentFirst) > 4) {
                    listState.scrollToItem(targetIndex)
                } else {
                    listState.animateScrollToItem(targetIndex)
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(
                horizontal = ArcluneTheme.spacing.large,
                vertical = ArcluneTheme.spacing.extraSmall
            )
        ) {
            itemsIndexed(lines) { index, line ->
                LyricLineItem(
                    text = line.text,
                    isActive = index == activeIndex,
                    isMaximized = isMaximized,
                    words = line.words,
                    activeWordIndex = if (index == activeIndex) activeWordIndex else null
                )
            }
        }
    } else {
        androidx.compose.foundation.layout.BoxWithConstraints(
            modifier = modifier
        ) {
            val viewportHeight = maxHeight
            val density = LocalDensity.current
            val viewportCenterPx = with(density) { viewportHeight.toPx() } / 2f

            // Scroll model: the active lyric is the anchor, positioned from
            // MEASURED geometry — never from assumed line heights.
            //
            // Root cause of the previous drift: the old code placed each
            // item's TOP at (viewportCenter − fixedEstimate), so the real
            // item center landed at (viewportCenter − estimate + h/2),
            // varying with every line's actual height (taller active lines
            // and two-line wraps drifted most). Each transition then jumped
            // from that wrong position, accumulating error until the active
            // line left the viewport.
            //
            // Correct model: read LazyListState.layoutInfo for the NEW
            // active item (offset + size are real rendered pixels), compute
            // delta = itemCenter − viewportCenter, and shift the viewport by
            // exactly that delta from the current anchor. Every correction
            // is absolute, so drift cannot accumulate. Keyed on song +
            // lines + index + viewport so the first active lyric snaps to
            // center on initial composition.
            var lastCenteredIndex by remember(songId) { mutableStateOf(Int.MIN_VALUE) }
            LaunchedEffect(songId, lines, activeIndex, viewportHeight) {
                if (lines.isEmpty() || viewportHeight <= 0.dp) return@LaunchedEffect
                // Before the first timestamp (-1) the opening line is the anchor.
                val target = activeIndex.coerceIn(0, lines.lastIndex)
                // Composed-list position of line k (leading spacer is position 0).
                fun infoFor(lineIndex: Int) =
                    listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == lineIndex + 1 }

                suspend fun exactShift(smooth: Boolean): Boolean {
                    val info = infoFor(target) ?: return false
                    val delta = (info.offset + info.size / 2f) - viewportCenterPx
                    if (kotlin.math.abs(delta) <= 0.5f) return true
                    val anchor = listState.firstVisibleItemIndex
                    val anchorOffset = listState.firstVisibleItemScrollOffset + delta.roundToInt()
                    return try {
                        if (smooth) {
                            listState.animateScrollToItem(anchor, anchorOffset)
                        } else {
                            listState.scrollToItem(anchor, anchorOffset)
                        }
                        true
                    } catch (_: Exception) {
                        false
                    }
                }

                suspend fun snapToCenter() {
                    // Coarse placement first (no offset guess), then one
                    // measured correction after layout settles.
                    try {
                        listState.scrollToItem(target + 1)
                    } catch (_: Exception) {
                        return
                    }
                    withFrameNanos { }
                    if (!exactShift(smooth = false)) {
                        // Target still not laid out (should not happen after
                        // the coarse scroll); retry once next frame.
                        withFrameNanos { }
                        exactShift(smooth = false)
                    }
                }

                val firstRun = lastCenteredIndex == Int.MIN_VALUE
                val stepped = !firstRun && kotlin.math.abs(target - lastCenteredIndex) <= 1
                lastCenteredIndex = target
                if (firstRun || !stepped || isReducedMotion) {
                    snapToCenter()
                } else {
                    // Small step: the new line is adjacent and almost
                    // certainly laid out — shift exactly onto center.
                    if (!exactShift(smooth = true)) snapToCenter()
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(horizontal = 24.dp)
            ) {
                // Top spacer: lets the first lyric reach the viewport center
                item(key = "lyrics-top-spacer") {
                    Spacer(modifier = Modifier.height(viewportHeight / 2))
                }
                itemsIndexed(lines, key = { index, line -> "lyric-$index-${line.text.hashCode()}" }) { index, line ->
                    val distance = kotlin.math.abs(index - activeIndex)
                    LyricLineItem(
                        text = line.text,
                        isActive = index == activeIndex,
                        isMaximized = true,
                        distance = distance,
                        words = line.words,
                        activeWordIndex = if (index == activeIndex) activeWordIndex else null
                    )
                }
                // Bottom spacer: lets the final lyric reach the viewport center
                item(key = "lyrics-bottom-spacer") {
                    Spacer(modifier = Modifier.height(viewportHeight / 2))
                }
            }
        }
    }
}

/**
 * A single lyric line: the active line is substantially more visible than
 * the surrounding faded lines (design-sheet Lyrics Mode). In centered mode
 * the emphasis follows [distance] from the active line (0 = current line at
 * full opacity, strongest type, crimson glow; farther lines progressively
 * fade). Uses existing ARCLUNE typography and color tokens throughout.
 *
 * In maximized mode, uses larger typography for better legibility.
 */
@Composable
private fun LyricLineItem(
    text: String,
    isActive: Boolean,
    isMaximized: Boolean = false,
    distance: Int = 0,
    words: List<com.arclune.domain.model.LyricWord> = emptyList(),
    activeWordIndex: Int? = null,
    modifier: Modifier = Modifier
) {
    val activeShadow = Shadow(
        color = ArcluneTheme.colors.accent.copy(alpha = 0.45f),
        blurRadius = 12f
    )
    // Cinematic distance fading for the centered viewport.
    val distanceAlpha = when {
        !isMaximized -> 1f
        distance <= 0 -> 1f
        distance == 1 -> 0.75f
        distance == 2 -> 0.5f
        distance == 3 -> 0.32f
        else -> 0.2f
    }
    val fontSize = when {
        !isMaximized && isActive -> 14.sp
        !isMaximized -> 12.sp
        distance <= 0 -> 20.sp
        distance == 1 -> 16.sp
        distance == 2 -> 14.sp
        else -> 13.sp
    }
    val fontWeight = when {
        isActive -> FontWeight.SemiBold
        isMaximized && distance == 1 -> FontWeight.Medium
        else -> FontWeight.Normal
    }
    val baseStyle = if (isMaximized) {
        MaterialTheme.typography.bodyMedium.copy(
            fontWeight = fontWeight,
            fontSize = fontSize,
            shadow = if (isActive) activeShadow else null
        )
    } else {
        if (isActive) {
            MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp
            )
        } else {
            MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp
            )
        }
    }
    val upcomingColor = if (isMaximized) {
        ArcluneTheme.colors.textMuted.copy(alpha = distanceAlpha)
    } else {
        ArcluneTheme.colors.textMuted
    }
    val sungColor = ArcluneTheme.colors.textPrimary
    val currentWordColor = ArcluneTheme.colors.accent
    // Word-level highlight inside the active line, driven by the existing
    // sync state (activeWordIndex over words with real timestamps).
    // Previous words read as sung, the current word gets Crimson emphasis,
    // upcoming words stay muted. Falls back to the plain line text when
    // no word timing exists.
    val annotated = remember(text, words, activeWordIndex, isActive, upcomingColor, sungColor, currentWordColor) {
        if (isActive && words.isNotEmpty() && activeWordIndex != null) {
            androidx.compose.ui.text.buildAnnotatedString {
                words.forEachIndexed { wi, word ->
                    val span = when {
                        wi < activeWordIndex -> androidx.compose.ui.text.SpanStyle(
                            color = sungColor,
                            fontWeight = FontWeight.SemiBold
                        )
                        wi == activeWordIndex -> androidx.compose.ui.text.SpanStyle(
                            color = currentWordColor,
                            fontWeight = FontWeight.Bold
                        )
                        else -> androidx.compose.ui.text.SpanStyle(color = upcomingColor)
                    }
                    withStyle(span) { append(word.text) }
                    if (wi < words.lastIndex) append(" ")
                }
            }
        } else {
            null
        }
    }
    val itemModifier = modifier
        .fillMaxWidth()
        .padding(vertical = if (isMaximized) 8.dp else 3.dp)
        .semantics {
            if (isActive) {
                contentDescription = "Current lyric: $text"
            }
        }
    if (annotated != null) {
        Text(
            text = annotated,
            style = baseStyle,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = itemModifier
        )
    } else {
        Text(
            text = text,
            style = baseStyle,
            color = if (isActive) ArcluneTheme.colors.textPrimary else upcomingColor,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = itemModifier
        )
    }
}
