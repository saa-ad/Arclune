package com.arclune.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.arclune.ui.components.EmptyState
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.visualizer.VisualizerCanvas
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder


/**
 * Full-screen atmospheric ARCLUNE Main Player screen.
 * Follows the ARCLUNE Master Design Sheet (Section 6. Core App UI - D. Player).
 */
@Composable
fun PlayerScreen(
    viewModel: MainPlayerViewModel,
    onNavigateBack: () -> Unit = {},
    onVisualizerModeChange: (VisualizerMode) -> Unit = { mode -> viewModel.setVisualizerMode(mode) },
    modifier: Modifier = Modifier
) {
    val playbackState by viewModel.playbackController.playbackState.collectAsStateWithLifecycle()
    val lyricsUiState by viewModel.lyricsUiState.collectAsStateWithLifecycle()
    val visualizerMode by viewModel.visualizerMode.collectAsStateWithLifecycle()
    val isVisualizerEnabled by viewModel.isVisualizerEnabled.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isCurrentFavorite.collectAsStateWithLifecycle()
    val queueInfo = viewModel.getQueuePositionInfo()

    PlayerContent(
        playbackState = playbackState,
        lyricsUiState = lyricsUiState,
        visualizerStateProvider = { viewModel.visualizerState.value },
        visualizerMode = visualizerMode,
        isVisualizerEnabled = isVisualizerEnabled,
        isFavorite = isFavorite,
        queueInfo = queueInfo,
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
                    isFavorite = isFavorite,
                    onToggleFavorite = onToggleFavorite,
                    onRefreshLyrics = onRefreshLyrics,
                    onNavigateBack = onNavigateBack,
                    visualizerMode = visualizerMode,
                    onVisualizerModeChange = onVisualizerModeChange,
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

                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

                    // Track Title, Artist, Album & Format Pill
                    TrackMetadataSection(
                        title = song.title,
                        artist = song.artist,
                        album = song.album,
                        isPreview = song.source == com.arclune.domain.model.SongSource.PREVIEW
                    )

                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

                    // Progress Slider & Timestamps
                    SeekScrubber(
                        currentPositionMs = playbackState.currentPositionMs,
                        durationMs = playbackState.durationMs,
                        onSeekTo = onSeekTo
                    )

                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))

                    // Real-time FFT visualizer — 64dp for useful visual space (halted when visualizer disabled)
                    if (isVisualizerEnabled) {
                        VisualizerCanvas(
                            visualizerStateProvider = visualizerStateProvider,
                            isPlaying = playbackState.isPlaying,
                            mode = visualizerMode,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                                .padding(horizontal = adaptiveLayout.horizontalPadding)
                        )
                        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                    }

                    // Synchronized lyrics panel — displays active lyrics, loading, error, or explicit NoLyrics state
                    LyricsPanel(
                        lyricsUiState = lyricsUiState,
                        songId = song.id.value,
                        onMaximize = { lyricsMaximized = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = adaptiveLayout.horizontalPadding)
                            .height(120.dp)
                    )

                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
                }

                // Playback Control Buttons Row — always at the bottom, never scrolls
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
                    onDismiss = { lyricsMaximized = false }
                )
            }
        }
    }
}

/**
 * Top bar featuring a collapse downward chevron, "NOW PLAYING" header,
 * and optional queue indicator ("TRACK X OF Y").
 */
@Composable
private fun PlayerTopBar(
    queueInfo: String?,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onRefreshLyrics: () -> Unit = {},
    onNavigateBack: () -> Unit,
    visualizerMode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    onVisualizerModeChange: (VisualizerMode) -> Unit = {},
    horizontalPadding: Dp = ArcluneTheme.spacing.medium,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = ArcluneTheme.spacing.small),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        IconButton(
            onClick = onNavigateBack,
            modifier = Modifier.semantics { contentDescription = "Collapse player" }
        ) {
            Icon(
                imageVector = Icons.Outlined.KeyboardArrowDown,
                contentDescription = null,
                tint = ArcluneTheme.colors.textPrimary,
                modifier = Modifier.size(32.dp)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "NOW PLAYING",
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textMuted,
                letterSpacing = 1.8.sp,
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

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.semantics { contentDescription = if (isFavorite) "Unfavorite" else "Favorite" }
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
            // More options button anchored in a Box so DropdownMenu has a valid popup anchor.
            Box {
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.semantics { contentDescription = "More options" }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    modifier = Modifier.widthIn(min = 200.dp)
                ) {
                    // Visualizer Mode header (non-interactive label)
                    DropdownMenuItem(
                        text = { Text("Visualizer Mode", style = MaterialTheme.typography.labelMedium, color = ArcluneTheme.colors.textMuted) },
                        onClick = { /* no-op, header */ },
                        enabled = false
                    )
                    VisualizerMode.values().forEach { mode ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    mode.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (mode == visualizerMode) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                                    fontWeight = if (mode == visualizerMode) FontWeight.Medium else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onVisualizerModeChange(mode)
                                expanded = false
                            },
                            leadingIcon = {
                                if (mode == visualizerMode) {
                                    Icon(
                                        imageVector = Icons.Outlined.Check,
                                        contentDescription = "Selected",
                                        tint = ArcluneTheme.colors.accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(0.5.dp)
                            .background(ArcluneTheme.colors.border.copy(alpha = 0.4f))
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Refresh Lyrics",
                                style = MaterialTheme.typography.bodyMedium,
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
                                contentDescription = "Refresh Lyrics",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                }
            }
        }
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
                fontSize = 24.sp,
                fontWeight = FontWeight.Light,
                letterSpacing = 0.5.sp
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
                fontSize = 15.sp,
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
 * Interactive Seek Scrubber with non-jumping drag tracking and duration formatting.
 */
@Composable
private fun SeekScrubber(
    currentPositionMs: Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragPositionMs by remember { mutableFloatStateOf(0f) }

    val duration = if (durationMs > 0) durationMs else 1L
    val activePosition = if (isDragging) dragPositionMs.toLong() else currentPositionMs
    val safePosition = activePosition.coerceIn(0L, duration)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.large)
    ) {
        Slider(
            value = safePosition.toFloat(),
            onValueChange = { newPosition ->
                isDragging = true
                dragPositionMs = newPosition
            },
            onValueChangeFinished = {
                onSeekTo(dragPositionMs.toLong())
                isDragging = false
            },
            valueRange = 0f..duration.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = ArcluneTheme.colors.accent,
                activeTrackColor = ArcluneTheme.colors.accent,
                inactiveTrackColor = ArcluneTheme.colors.secondaryBg
            ),
            modifier = Modifier
                .fillMaxWidth()
                .semantics {
                    contentDescription = "Playback position, ${TimeUtils.formatDuration(safePosition)} of ${TimeUtils.formatDuration(duration)}"
                }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = TimeUtils.formatDuration(safePosition),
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
            .padding(
                start = horizontalPadding,
                end = horizontalPadding,
                bottom = ArcluneTheme.spacing.medium
            ),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Shuffle Button
        val isShuffleOn = shuffleState == ShuffleState.ON
        IconButton(
            onClick = onToggleShuffle,
            modifier = Modifier.semantics {
                contentDescription = if (isShuffleOn) "Shuffle enabled" else "Shuffle disabled"
            }
        ) {
            Icon(
                imageVector = Icons.Outlined.Shuffle,
                contentDescription = null,
                tint = if (isShuffleOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(24.dp)
            )
        }

        // Previous Button
        IconButton(
            onClick = onSkipPrevious,
            modifier = Modifier.semantics {
                contentDescription = "Previous track"
            }
        ) {
            Icon(
                imageVector = Icons.Outlined.SkipPrevious,
                contentDescription = null,
                tint = ArcluneTheme.colors.textPrimary,
                modifier = Modifier.size(34.dp)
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
                .size(68.dp)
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
                    modifier = Modifier.size(38.dp)
                )
            }
        }

        // Next Button
        IconButton(
            onClick = onSkipNext,
            modifier = Modifier.semantics {
                contentDescription = "Next track"
            }
        ) {
            Icon(
                imageVector = Icons.Outlined.SkipNext,
                contentDescription = null,
                tint = ArcluneTheme.colors.textPrimary,
                modifier = Modifier.size(34.dp)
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
            modifier = Modifier.semantics {
                contentDescription = repeatDesc
            }
        ) {
            Icon(
                imageVector = repeatIcon,
                contentDescription = null,
                tint = if (isRepeatOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(24.dp)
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
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = ArcluneTheme.spacing.medium),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Symmetrical spacer matching the 32dp maximize button width to guarantee exact horizontal centering
                        Spacer(modifier = Modifier.size(32.dp))
                        PersistentCurrentWordDisplay(
                            activeWord = lyricsUiState.activeWordText,
                            isInstrumentalGap = lyricsUiState.isInstrumentalGap,
                            compact = true,
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 8.dp)
                        )
                        IconButton(
                            onClick = onMaximize,
                            modifier = Modifier
                                .size(32.dp)
                                .semantics { contentDescription = "Maximize lyrics" }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowUp,
                                contentDescription = null,
                                tint = ArcluneTheme.colors.textMuted,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    LyricsScrollView(
                        songId = songId,
                        lines = lyricsUiState.lines,
                        activeIndex = lyricsUiState.activeIndex,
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
 * Full-screen maximized lyrics overlay.
 *
 * Shows: lyrics (scrollable, synchronized) + persistent current word display + artist name + album name.
 * Uses the existing LyricsScrollView — same sync logic, same activeIndex.
 * No new playback timer or lyrics engine.
 *
 * Follows ARCLUNE typography, spacing, and motion language.
 */
@Composable
private fun MaximizedLyricsView(
    lyricsUiState: LyricsUiState,
    songTitle: String,
    artist: String,
    album: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ArcluneTheme.colors.primaryBg.copy(alpha = 0.97f))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header bar: close button + song context
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ArcluneTheme.spacing.medium, vertical = ArcluneTheme.spacing.small),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.semantics { contentDescription = "Close lyrics" }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textPrimary,
                        modifier = Modifier.size(24.dp)
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    if (album.isNotBlank() && album != "Unknown Album") {
                        Text(
                            text = album,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = ArcluneTheme.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                // Spacer to balance the close button width
                Spacer(modifier = Modifier.size(48.dp))
            }

            // Divider
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(ArcluneTheme.colors.border.copy(alpha = 0.4f))
            )

            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))

            // Persistent Current-Word Display in maximized view
            if (lyricsUiState is LyricsUiState.Loaded) {
                PersistentCurrentWordDisplay(
                    activeWord = lyricsUiState.activeWordText,
                    isInstrumentalGap = lyricsUiState.isInstrumentalGap,
                    compact = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = ArcluneTheme.spacing.large)
                )
                Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
            }

            // The lyrics — full height scrollable
            when (lyricsUiState) {
                is LyricsUiState.Loaded -> {
                    LyricsScrollView(
                        songId = songTitle, // use title as key since we're in maximized mode for same song
                        lines = lyricsUiState.lines,
                        activeIndex = lyricsUiState.activeIndex,
                        isMaximized = true,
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
        }
    }
}

/**
 * Dedicated, permanently visible UI box for the currently vocalized word.
 *
 * Requirements:
 * - Exactly horizontally centered within its container.
 * - Distinct, prominent styling with atmospheric twilight glow when active.
 * - Smooth, subtle fade + scale word-change transition.
 * - Subtle continuous breathing glow when word is active.
 * - Zero layout shift / jitter with fixed height.
 * - Displays neutral symbol (♪   •   ♪) during instrumental gaps / breaks.
 */
@Composable
private fun PersistentCurrentWordDisplay(
    activeWord: String?,
    isInstrumentalGap: Boolean,
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    val hasActiveWord = !isInstrumentalGap && !activeWord.isNullOrBlank()
    val displayText = if (hasActiveWord) {
        activeWord.orEmpty().uppercase()
    } else {
        "♪   •   ♪"
    }

    // Subtle continuous breathing glow when a word is active
    val glowProgress = if (hasActiveWord) {
        val infiniteTransition = rememberInfiniteTransition(label = "WordGlowTransition")
        val animatedProgress by infiniteTransition.animateFloat(
            initialValue = 0.55f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
                repeatMode = androidx.compose.animation.core.RepeatMode.Reverse
            ),
            label = "GlowProgress"
        )
        animatedProgress
    } else {
        0f
    }

    val boxShape = RoundedCornerShape(10.dp)
    val accentColor = ArcluneTheme.colors.accent
    val borderColor = if (hasActiveWord) {
        accentColor.copy(alpha = 0.30f + 0.15f * glowProgress)
    } else {
        ArcluneTheme.colors.border.copy(alpha = 0.35f)
    }

    val backgroundModifier = if (hasActiveWord) {
        Modifier.background(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = 0.10f + 0.08f * glowProgress),
                    ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.45f)
                )
            ),
            shape = boxShape
        )
    } else {
        Modifier.background(
            color = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.45f),
            shape = boxShape
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) 34.dp else 46.dp)
            .then(backgroundModifier)
            .border(
                width = 1.dp,
                color = borderColor,
                shape = boxShape
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = displayText,
            transitionSpec = {
                (fadeIn(animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)) +
                 scaleIn(initialScale = 0.90f, animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)))
                    .togetherWith(
                        fadeOut(animationSpec = tween(durationMillis = 120, easing = FastOutLinearInEasing)) +
                        scaleOut(targetScale = 1.06f, animationSpec = tween(durationMillis = 120, easing = FastOutLinearInEasing))
                    )
            },
            contentAlignment = Alignment.Center,
            label = "CurrentWordTransition"
        ) { wordText ->
            val isNeutral = wordText == "♪   •   ♪"
            val textShadow = if (!isNeutral) {
                Shadow(
                    color = accentColor.copy(alpha = 0.45f + 0.35f * glowProgress),
                    blurRadius = 8f + 6f * glowProgress
                )
            } else null

            Text(
                text = wordText,
                style = if (compact) {
                    MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        letterSpacing = 1.sp,
                        shadow = textShadow
                    )
                } else {
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        letterSpacing = 1.5.sp,
                        shadow = textShadow
                    )
                },
                color = if (!isNeutral) {
                    accentColor
                } else {
                    ArcluneTheme.colors.textMuted.copy(alpha = 0.4f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Scrollable lyrics list that keeps the active lyric line visible.
 *
 * Scroll behaviour:
 * - Auto-scrolls when [activeIndex] transitions.
 * - Targets [activeIndex] - 1 so the active line sits roughly centred with context.
 * - Seeking / large index jumps instantly snap via scrollToItem to reconstruct viewport.
 * - [LaunchedEffect(songId)] scrolls to top on track changes.
 * - Free manual scrolling by user is supported.
 */
@Composable
private fun LyricsScrollView(
    songId: String,
    lines: List<LyricsLine>,
    activeIndex: Int,
    isMaximized: Boolean = false,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    // Reset to top when song changes
    LaunchedEffect(songId) {
        listState.scrollToItem(0)
    }

    // Scroll to active line when active index transitions
    LaunchedEffect(activeIndex) {
        if (activeIndex >= 0 && activeIndex < lines.size) {
            val targetIndex = maxOf(0, activeIndex - 1)
            val currentFirst = listState.firstVisibleItemIndex
            if (kotlin.math.abs(targetIndex - currentFirst) > 4) {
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
                isMaximized = isMaximized
            )
        }
    }
}

/**
 * A single lyric line rendered with full emphasis when [isActive] and muted
 * when inactive. Uses existing ARCLUNE typography and color tokens throughout.
 *
 * In maximized mode, uses larger typography for better legibility.
 */
@Composable
private fun LyricLineItem(
    text: String,
    isActive: Boolean,
    isMaximized: Boolean = false,
    modifier: Modifier = Modifier
) {
    Text(
        text = text,
        style = if (isActive) {
            MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontSize = if (isMaximized) 18.sp else 14.sp
            )
        } else {
            MaterialTheme.typography.bodySmall.copy(
                fontWeight = FontWeight.Normal,
                fontSize = if (isMaximized) 14.sp else 12.sp
            )
        },
        color = if (isActive) ArcluneTheme.colors.textPrimary else ArcluneTheme.colors.textMuted,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = if (isMaximized) 5.dp else 3.dp)
            .semantics {
                if (isActive) {
                    contentDescription = "Current lyric: $text"
                }
            }
    )
}
