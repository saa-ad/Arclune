package com.arclune.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material.icons.outlined.LibraryMusic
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.LyricsSourceOption
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.ArcluneDropdownMenu
import com.arclune.ui.components.CrimsonIconButton
import com.arclune.ui.components.CrimsonQueueCard
import com.arclune.ui.components.CrimsonSeekBar
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.MiniPlayer
import com.arclune.ui.components.AeroButton
import com.arclune.ui.components.AeroButtonVariant
import com.arclune.ui.components.AeroCard
import com.arclune.ui.components.AeroIconButton
import com.arclune.ui.components.AeroSeekBar
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalHapticFeedback
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.CrimsonFavoriteButton
import com.arclune.ui.components.crimsonPress
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.AeroFreshGreen
import com.arclune.ui.theme.AeroWater
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.isAero
import com.arclune.ui.theme.SketchPlayerHeroFrame
import com.arclune.ui.visualizer.AudioHaloBox
import com.arclune.ui.visualizer.VisualizerCanvas
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.QueueMusic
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
    // Narrow observation of the 20 Hz playback flow: position ticks are isolated
    // via lambda provider to SeekScrubber. Song/playing/shuffle/repeat/duration change
    // rarely; distinctUntilChanged keeps 50 ms ticks out of this composition
    // so the artwork, background, lyrics and visualizer wrappers —
    // all stable-parameter children — are skipped instead of re-executed.
    val playbackFlow = viewModel.playbackController.playbackState
    val song by playbackFlow
        .map { it.currentSong }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.currentSong)
    val playerIsPlaying by playbackFlow
        .map { it.isPlaying }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.isPlaying)
    val shuffleState by playbackFlow
        .map { it.shuffleState }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.shuffleState)
    val repeatMode by playbackFlow
        .map { it.repeatMode }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.repeatMode)
    val durationMs by playbackFlow
        .map { it.durationMs }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.durationMs)
    val lyricsUiState by viewModel.lyricsUiState.collectAsStateWithLifecycle()
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val visualizerMode by viewModel.visualizerMode.collectAsStateWithLifecycle()
    val isVisualizerEnabled by viewModel.isVisualizerEnabled.collectAsStateWithLifecycle()
    val isFavorite by viewModel.isCurrentFavorite.collectAsStateWithLifecycle()
    val syncOffsetMs by viewModel.syncOffsetMs.collectAsStateWithLifecycle()
    val queueInfo = viewModel.getQueuePositionInfo()
    val queue by viewModel.queue.collectAsStateWithLifecycle()
    val lyricsOptions by viewModel.lyricsOptions.collectAsStateWithLifecycle()
    val activeLyricsProviderId by viewModel.activeLyricsProviderId.collectAsStateWithLifecycle()
    // Download affordance for the song-options menu: same shared wiring as
    // Search/Home/Library (canonical downloads flow + existing pipeline).
    // Recomputed only when the song or the downloads snapshot changes.
    val songDownloads by viewModel.songDownloads.collectAsStateWithLifecycle()
    val downloadMenuState = song?.let { viewModel.downloadMenuState(it) }
        ?: SongDownloadMenuState.Hidden

    PlayerContent(
        song = song,
        isPlaying = playerIsPlaying,
        shuffleState = shuffleState,
        repeatMode = repeatMode,
        currentPositionMsProvider = { playbackFlow.value.currentPositionMs },
        durationMs = durationMs,
        lyricsUiState = lyricsUiState,
        lyricsState = lyricsState,
        visualizerStateProvider = { viewModel.visualizerState.value },
        visualizerMode = visualizerMode,
        isVisualizerEnabled = isVisualizerEnabled,
        isFavorite = isFavorite,
        queueInfo = queueInfo,
        queue = queue,
        onPlayQueueIndex = viewModel::playQueueIndex,
        onRemoveQueueItem = viewModel::removeQueueItem,
        onMoveQueueItem = viewModel::moveQueueItem,
        onClearQueue = viewModel::clearQueue,
        syncOffsetMs = syncOffsetMs,
        onSyncOffsetChange = viewModel::setSyncOffsetMs,
        onToggleFavorite = viewModel::toggleFavorite,
        onRefreshLyrics = { viewModel.refreshLyrics() },
        lyricsOptions = lyricsOptions,
        activeLyricsProviderId = activeLyricsProviderId,
        onChooseLyricsProvider = viewModel::chooseLyricsProvider,
        downloadMenuState = downloadMenuState,
        onDownloadClick = { song?.let { viewModel.downloadSong(it) } },
        onPlayPause = {
            if (playerIsPlaying) {
                viewModel.playbackController.pause()
            } else {
                viewModel.playbackController.resume()
            }
        },
        onSkipNext = viewModel.playbackController::skipNext,
        onSkipPrevious = viewModel.playbackController::skipPrevious,
        onSeekTo = { positionMs ->
            viewModel.playbackController.seekTo(positionMs)
            viewModel.notifySeek()
        },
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
    song: Song?,
    isPlaying: Boolean,
    shuffleState: ShuffleState = ShuffleState.OFF,
    repeatMode: RepeatMode = RepeatMode.OFF,
    currentPositionMs: Long? = null,
    currentPositionMsProvider: () -> Long = { currentPositionMs ?: 0L },
    durationMs: Long = 0L,
    lyricsUiState: LyricsUiState = LyricsUiState.Empty,
    lyricsState: LyricsState = LyricsState.Unavailable,
    visualizerState: VisualizerState = VisualizerState(),
    visualizerStateProvider: () -> VisualizerState = { visualizerState },
    visualizerMode: VisualizerMode = VisualizerMode.SPECTRUM_BARS,
    isVisualizerEnabled: Boolean = true,
    isFavorite: Boolean = false,
    queueInfo: String? = null,
    queue: List<Song> = emptyList(),
    onPlayQueueIndex: (Int) -> Unit = {},
    onRemoveQueueItem: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onClearQueue: () -> Unit = {},
    syncOffsetMs: Long = 0L,
    onSyncOffsetChange: (Long) -> Unit = {},
    onToggleFavorite: () -> Unit = {},
    onRefreshLyrics: () -> Unit = {},
    lyricsOptions: List<LyricsSourceOption> = emptyList(),
    activeLyricsProviderId: String? = null,
    onChooseLyricsProvider: (String) -> Unit = {},
    downloadMenuState: SongDownloadMenuState = SongDownloadMenuState.Hidden,
    onDownloadClick: () -> Unit = {},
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
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val artworkWidthFraction = adaptiveLayout.artworkWidthFraction

    // Maximized lyrics state — overlay over entire player
    var lyricsMaximized by remember { mutableStateOf(false) }

    // Queue bottom sheet state (P4-005)
    var showQueueSheet by remember { mutableStateOf(false) }

    // BackHandler priority (Phase 6.5):
    // 1. Dismiss full-screen lyrics (Full Player -> Full-Screen Lyrics -> Android Back -> Full Player)
    // 2. Dismiss open queue bottom sheet
    // 3. Exit player only when no player overlay is active
    BackHandler(enabled = lyricsMaximized || showQueueSheet) {
        if (lyricsMaximized) {
            lyricsMaximized = false
        } else if (showQueueSheet) {
            showQueueSheet = false
        }
    }

    // Swipe-down dismissal gesture tracking (P4-004 / Phase 5 reconciliation spring return)
    val dragAnim = remember { Animatable(0f) }
    val gestureScope = rememberCoroutineScope()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 100.dp.toPx() }

    val swipeDismissModifier = if (!lyricsMaximized && !showQueueSheet) {
        Modifier.pointerInput(Unit) {
            detectVerticalDragGestures(
                onDragEnd = {
                    if (dragAnim.value > dismissThresholdPx) {
                        onNavigateBack()
                    }
                    gestureScope.launch {
                        if (isReducedMotion) dragAnim.snapTo(0f)
                        else dragAnim.animateTo(0f, animationSpec = motion.springPress)
                    }
                },
                onDragCancel = {
                    gestureScope.launch {
                        if (isReducedMotion) dragAnim.snapTo(0f)
                        else dragAnim.animateTo(0f, animationSpec = motion.springPress)
                    }
                },
                onVerticalDrag = { _, dragAmount ->
                    gestureScope.launch {
                        val next = (dragAnim.value + dragAmount).coerceAtLeast(0f)
                        dragAnim.snapTo(next)
                    }
                }
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, dragAnim.value.roundToInt()) }
            .alpha((1f - (dragAnim.value / (dismissThresholdPx * 2.5f))).coerceIn(0.4f, 1f))
            .then(swipeDismissModifier)
            // Transparent: shared atmospheric background (NavGraph root) shows through.
            .background(androidx.compose.ui.graphics.Color.Transparent)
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
                    lyricsOptions = lyricsOptions,
                    activeLyricsProviderId = activeLyricsProviderId,
                    onChooseLyricsProvider = onChooseLyricsProvider,
                    downloadMenuState = downloadMenuState,
                    onDownloadClick = onDownloadClick,
                    horizontalPadding = adaptiveLayout.horizontalPadding
                )

                if (!adaptiveLayout.isLandscape) {
                    // Portrait: Fixed player presentation region (non-scrolling)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Large Artwork with dynamic scale and swipe gesture.
                        val isHaloMode = isVisualizerEnabled &&
                            visualizerMode == VisualizerMode.AUDIO_HALO
                        Box(
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .padding(vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isHaloMode) {
                                AudioHaloBox(
                                    visualizerStateProvider = visualizerStateProvider,
                                    isPlaying = isPlaying,
                                    modifier = Modifier
                                        .fillMaxWidth(artworkWidthFraction)
                                        .aspectRatio(1f)
                                ) {
                                    ArtworkPresentation(
                                        song = song,
                                        isPlaying = isPlaying,
                                        onSwipeNext = onSkipNext,
                                        onSwipePrevious = onSkipPrevious,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                                ArtworkPresentation(
                                    song = song,
                                    isPlaying = isPlaying,
                                    onSwipeNext = onSkipNext,
                                    onSwipePrevious = onSkipPrevious,
                                    modifier = Modifier
                                        .fillMaxWidth(artworkWidthFraction)
                                        .aspectRatio(1f)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // Track Title, Artist, Album & Format Pill (Fixed)
                        TrackMetadataSection(
                            title = song.title,
                            artist = song.artist,
                            album = song.album,
                            isPreview = song.source == com.arclune.domain.model.SongSource.PREVIEW
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        // Real-time visualizer strip (Fixed bounds: 44dp height, no overflow)
                        if (isVisualizerEnabled && visualizerMode != VisualizerMode.AUDIO_HALO) {
                            VisualizerCanvas(
                                visualizerStateProvider = visualizerStateProvider,
                                isPlaying = isPlaying,
                                mode = visualizerMode,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .padding(horizontal = adaptiveLayout.horizontalPadding)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                        }

                        // Compact lyrics context: independently scrollable embedded lyrics section only
                        LyricsPanel(
                            lyricsUiState = lyricsUiState,
                            lyricsState = lyricsState,
                            songId = song.id.value,
                            currentPositionMsProvider = currentPositionMsProvider,
                            onSeekTo = onSeekTo,
                            onRefreshLyrics = onRefreshLyrics,
                            onMaximize = { lyricsMaximized = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = adaptiveLayout.horizontalPadding)
                                .height(124.dp)
                        )
                    }

                    // Fixed bottom cluster: transport → seek → utility row → queue card
                    PlaybackControlsRow(
                        isPlaying = isPlaying,
                        shuffleState = shuffleState,
                        repeatMode = repeatMode,
                        onPlayPause = onPlayPause,
                        onSkipPrevious = onSkipPrevious,
                        onSkipNext = onSkipNext,
                        onToggleShuffle = onToggleShuffle,
                        onCycleRepeat = onCycleRepeat,
                        horizontalPadding = adaptiveLayout.horizontalPadding
                    )

                    // Progress Slider & Timestamps — isolated 20 Hz updates
                    SeekScrubber(
                        currentPositionMsProvider = currentPositionMsProvider,
                        durationMs = durationMs,
                        onSeekTo = onSeekTo
                    )

                    PlayerUtilityRow(
                        isFavorite = isFavorite,
                        onToggleFavorite = onToggleFavorite,
                        isLyricsActive = lyricsMaximized,
                        onToggleLyrics = { lyricsMaximized = !lyricsMaximized },
                        onOpenQueue = { showQueueSheet = true },
                        onOpenVisualizerSettings = onOpenVisualizerSettings,
                        horizontalPadding = adaptiveLayout.horizontalPadding
                    )

                    CrimsonQueueCard(
                        queueInfo = queueInfo,
                        title = song.title,
                        artist = song.artist,
                        onClick = { showQueueSheet = true },
                        modifier = Modifier.padding(
                            horizontal = adaptiveLayout.horizontalPadding,
                            vertical = 8.dp
                        )
                    )
                } else {
                    // Landscape adaptation: Left = Artwork + Metadata, Right = Controls + Lyrics + Queue
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = adaptiveLayout.horizontalPadding),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            val isHaloMode = isVisualizerEnabled && visualizerMode == VisualizerMode.AUDIO_HALO
                            if (isHaloMode) {
                                AudioHaloBox(
                                    visualizerStateProvider = visualizerStateProvider,
                                    isPlaying = isPlaying,
                                    modifier = Modifier
                                        .sizeIn(maxWidth = 180.dp, maxHeight = 180.dp)
                                        .aspectRatio(1f)
                                ) {
                                    ArtworkPresentation(
                                        song = song,
                                        isPlaying = isPlaying,
                                        onSwipeNext = onSkipNext,
                                        onSwipePrevious = onSkipPrevious,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } else {
                                ArtworkPresentation(
                                    song = song,
                                    isPlaying = isPlaying,
                                    onSwipeNext = onSkipNext,
                                    onSwipePrevious = onSkipPrevious,
                                    modifier = Modifier
                                        .sizeIn(maxWidth = 180.dp, maxHeight = 180.dp)
                                        .aspectRatio(1f)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            TrackMetadataSection(
                                title = song.title,
                                artist = song.artist,
                                album = song.album,
                                isPreview = song.source == com.arclune.domain.model.SongSource.PREVIEW
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1.2f)
                                .fillMaxHeight(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            LyricsPanel(
                                lyricsUiState = lyricsUiState,
                                lyricsState = lyricsState,
                                songId = song.id.value,
                                currentPositionMsProvider = currentPositionMsProvider,
                                onSeekTo = onSeekTo,
                                onRefreshLyrics = onRefreshLyrics,
                                onMaximize = { lyricsMaximized = true },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(104.dp)
                            )
                            SeekScrubber(
                                currentPositionMsProvider = currentPositionMsProvider,
                                durationMs = durationMs,
                                onSeekTo = onSeekTo
                            )
                            PlaybackControlsRow(
                                isPlaying = isPlaying,
                                shuffleState = shuffleState,
                                repeatMode = repeatMode,
                                onPlayPause = onPlayPause,
                                onSkipPrevious = onSkipPrevious,
                                onSkipNext = onSkipNext,
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                horizontalPadding = 8.dp
                            )
                            PlayerUtilityRow(
                                isFavorite = isFavorite,
                                onToggleFavorite = onToggleFavorite,
                                isLyricsActive = lyricsMaximized,
                                onToggleLyrics = { lyricsMaximized = !lyricsMaximized },
                                onOpenQueue = { showQueueSheet = true },
                                onOpenVisualizerSettings = onOpenVisualizerSettings,
                                horizontalPadding = 8.dp
                            )
                        }
                    }
                }
            }

            // 3. Maximized lyrics overlay — slides in over the player.
            // Pass 2: canonical timing (enter 300 / exit 200); slide
            // distance and structure unchanged.
            // Pass 6: reduced motion snaps (None) via the centralized
            // ArcluneTheme.isReducedMotion policy; overlay still opens.
            AnimatedVisibility(
                visible = lyricsMaximized,
                enter = if (ArcluneTheme.isReducedMotion) EnterTransition.None
                else slideInVertically(
                    initialOffsetY = { it },
                    animationSpec = ArcluneTheme.motion.slideEnter
                ) + fadeIn(animationSpec = ArcluneTheme.motion.enter),
                exit = if (ArcluneTheme.isReducedMotion) ExitTransition.None
                else slideOutVertically(
                    targetOffsetY = { it },
                    animationSpec = ArcluneTheme.motion.slideExit
                ) + fadeOut(animationSpec = ArcluneTheme.motion.exit)
            ) {
                MaximizedLyricsView(
                    lyricsState = lyricsState,
                    currentPositionMsProvider = currentPositionMsProvider,
                    durationMs = durationMs,
                    songTitle = song.title,
                    artist = song.artist,
                    album = song.album,
                    artworkUri = song.artworkUri,
                    isPlaying = isPlaying,
                    syncOffsetMs = syncOffsetMs,
                    onSyncOffsetChange = onSyncOffsetChange,
                    onPlayPause = onPlayPause,
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onSeekTo = onSeekTo,
                    onRefreshLyrics = onRefreshLyrics,
                    onDismiss = { lyricsMaximized = false }
                )
            }

            // 4. Draggable / interactive Queue Bottom Sheet (P4-005)
            if (showQueueSheet) {
                QueueBottomSheet(
                    queue = queue,
                    currentSong = song,
                    onDismiss = { showQueueSheet = false },
                    onPlayIndex = { index ->
                        onPlayQueueIndex(index)
                    },
                    onRemoveItem = onRemoveQueueItem,
                    onMoveItem = onMoveQueueItem,
                    onClearQueue = onClearQueue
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
    lyricsOptions: List<LyricsSourceOption> = emptyList(),
    activeLyricsProviderId: String? = null,
    onChooseLyricsProvider: (String) -> Unit = {},
    downloadMenuState: SongDownloadMenuState = SongDownloadMenuState.Hidden,
    onDownloadClick: () -> Unit = {},
    horizontalPadding: Dp = ArcluneTheme.spacing.medium,
    modifier: Modifier = Modifier
) {
    val isAero = ArcluneTheme.isAero()
    var expanded by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (isAero) {
            AeroIconButton(
                onClick = onNavigateBack,
                icon = Icons.Outlined.KeyboardArrowDown,
                contentDescription = "Collapse player",
                size = 38.dp,
                iconSize = 22.dp
            )
        } else {
            CrimsonIconButton(
                onClick = onNavigateBack,
                icon = Icons.Outlined.KeyboardArrowDown,
                contentDescription = "Collapse player",
                size = 36.dp,
                iconSize = 20.dp
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (isAero) "NOW PLAYING" else "FULL PLAYER",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 13.sp,
                    letterSpacing = 1.2.sp
                ),
                color = ArcluneTheme.colors.textPrimary,
                fontWeight = FontWeight.Bold
            )

            if (!queueInfo.isNullOrBlank()) {
                Text(
                    text = queueInfo,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = if (isAero) (if (ArcluneTheme.config.darkTheme) AeroAqua else AeroDeepSky) else ArcluneTheme.colors.accent,
                    letterSpacing = 1.0.sp
                )
            }
        }

        // Song options button anchored in a Box so the popup has a valid anchor.
        Box {
            if (isAero) {
                AeroIconButton(
                    onClick = { expanded = !expanded },
                    icon = Icons.Outlined.MoreVert,
                    contentDescription = "Song options",
                    size = 38.dp,
                    iconSize = 20.dp
                )
            } else {
                CrimsonIconButton(
                    onClick = { expanded = !expanded },
                    icon = Icons.Outlined.MoreVert,
                    contentDescription = "Song options",
                    tint = ArcluneTheme.colors.textSecondary,
                    size = 36.dp,
                    iconSize = 18.dp
                )
            }
            var showSyncPanel by remember { mutableStateOf(false) }
            var showChoosePanel by remember { mutableStateOf(false) }
            ArcluneDropdownMenu(
                expanded = expanded,
                onDismissRequest = {
                    expanded = false
                    showSyncPanel = false
                    showChoosePanel = false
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
                            "Choose lyrics",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = { showChoosePanel = !showChoosePanel },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.LibraryMusic,
                            contentDescription = "Choose lyrics",
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        Icon(
                            imageVector = if (showChoosePanel) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                // Choose-lyrics provider list: ONLY currently validated usable
                // sources (same set the ranker used). Empty = still resolving
                // or no alternatives — never the full registry.
                androidx.compose.animation.AnimatedVisibility(
                    visible = showChoosePanel,
                    enter = if (ArcluneTheme.isReducedMotion) EnterTransition.None
                    else fadeIn(animationSpec = ArcluneTheme.motion.medium),
                    exit = if (ArcluneTheme.isReducedMotion) ExitTransition.None
                    else fadeOut(animationSpec = ArcluneTheme.motion.medium)
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (lyricsOptions.isEmpty()) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "No other sources yet",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                        color = ArcluneTheme.colors.textMuted
                                    )
                                },
                                onClick = { /* no-op, informational */ },
                                enabled = false
                            )
                        } else {
                            lyricsOptions.forEach { option ->
                                val isActive = option.providerId == activeLyricsProviderId
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(
                                                option.displayName,
                                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                                color = ArcluneTheme.colors.textPrimary,
                                                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                                            )
                                            Text(
                                                option.secondaryLabel,
                                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                                color = ArcluneTheme.colors.textMuted
                                            )
                                        }
                                    },
                                    onClick = {
                                        onChooseLyricsProvider(option.providerId)
                                        expanded = false
                                        showChoosePanel = false
                                    },
                                    trailingIcon = {
                                        if (isActive) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = "Active lyrics source",
                                                tint = ArcluneTheme.colors.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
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
                // Pass 2: canonical Short fade (200ms), matching the lyrics
                // sync pill; disclosure structure unchanged.
                // Pass 6: reduced motion snaps (None); panel still expands.
                androidx.compose.animation.AnimatedVisibility(
                    visible = showSyncPanel,
                    enter = if (ArcluneTheme.isReducedMotion) EnterTransition.None
                    else fadeIn(animationSpec = ArcluneTheme.motion.medium),
                    exit = if (ArcluneTheme.isReducedMotion) ExitTransition.None
                    else fadeOut(animationSpec = ArcluneTheme.motion.medium)
                ) {
                    LyricSyncPanel(
                        offsetMs = syncOffsetMs,
                        onOffsetCommit = onSyncOffsetChange,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                // Download Song: same shared download system as every other
                // surface (SongDownloadHelper → EnqueueDownloadUseCase, deduped
                // per provider identity). Labels mirror the song context menu.
                // Ready keeps the menu open so the row flips to Downloading…;
                // Busy never starts a duplicate; Done reflects the local file.
                when (downloadMenuState) {
                    is SongDownloadMenuState.Ready -> DropdownMenuItem(
                        text = {
                            Text(
                                "Download Song",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                color = ArcluneTheme.colors.textPrimary
                            )
                        },
                        onClick = { onDownloadClick() },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Download,
                                contentDescription = "Download song",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                    is SongDownloadMenuState.Busy -> DropdownMenuItem(
                        text = {
                            Text(
                                "Downloading…",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                color = ArcluneTheme.colors.textMuted
                            )
                        },
                        onClick = { /* no-op: already queued, never duplicate */ },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.CloudDownload,
                                contentDescription = "Downloading",
                                tint = ArcluneTheme.colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                    is SongDownloadMenuState.Done -> DropdownMenuItem(
                        text = {
                            Text(
                                "Downloaded",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                color = ArcluneTheme.colors.textMuted
                            )
                        },
                        onClick = { expanded = false },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Check,
                                contentDescription = "Downloaded",
                                tint = ArcluneTheme.colors.textMuted,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                    is SongDownloadMenuState.Hidden -> Unit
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
 * P4-003: Atmospheric background that renders a multi-stop radial gradient backdrop
 * over Graphite (Decision 3). Replaces 70dp blur, eliminating frame drops and Mali GPU stalls.
 */
@Composable
private fun AtmosphericBackground(
    artworkUri: android.net.Uri?,
    modifier: Modifier = Modifier
) {
    val primaryBg = ArcluneTheme.colors.primaryBg
    val deepTwilight = ArcluneTheme.colors.deepTwilight
    val accent = ArcluneTheme.colors.accent
    val elevated = ArcluneTheme.colors.elevatedSurface

    Box(modifier = modifier.fillMaxSize()) {
        // Base dark graphite surface
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(primaryBg)
        )

        // Multi-stop radial atmospheric bloom centered behind artwork (Decision 3)
        // Inner wine/crimson glow -> deep twilight -> subtle elevated graphite -> transparent
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.32f),
                        deepTwilight.copy(alpha = 0.30f),
                        elevated.copy(alpha = 0.15f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.35f),
                    radius = size.width * 0.95f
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
    // Pass 0: canonical artwork spring (frozen MediumBouncy / StiffnessLow).
    val animatedDragOffset by animateFloatAsState(
        targetValue = dragOffsetX,
        animationSpec = ArcluneTheme.motion.springArtwork,
        label = "artworkDragOffset"
    )

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val artworkScaleAnimationSpec: androidx.compose.animation.core.AnimationSpec<Float> = if (isReducedMotion) {
        // No animation when reduced motion is enabled
        androidx.compose.animation.core.tween(0)
    } else {
        ArcluneTheme.motion.springArtwork
    }

    val artworkScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.93f,
        animationSpec = artworkScaleAnimationSpec,
        label = "artworkScale"
    )

    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 72.dp.toPx() }

    // Sketch Full Player: the approved MainPlayerTornPaper raster frames the
    // dynamic artwork (artwork shows through its transparent opening). Paper
    // carries its own torn edges — no blur shadow, no drawn border, no clip.
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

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
                    if (!isSketch) {
                        shadowElevation = 24.dp.toPx()
                        shape = RoundedCornerShape(20.dp)
                        clip = true
                    }
                }
                .then(
                    if (isSketch) Modifier
                    else Modifier.border(
                        BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(20.dp)
                    )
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
            if (isSketch) {
                SketchPlayerHeroFrame(modifier = Modifier.fillMaxSize()) {
                    ArcluneArtwork(
                        artworkUri = song.artworkUri,
                        contentDescription = "${song.title} artwork",
                        shape = RoundedCornerShape(20.dp),
                        iconSize = 72.dp,
                        targetSize = 1024,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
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
 *
 * P4-006: Isolates 20 Hz position updates strictly within SeekScrubber via
 * [currentPositionMsProvider] lambda so PlayerScreen and PlayerContent do not recompose.
 */
@Composable
private fun SeekScrubber(
    currentPositionMs: Long = 0L,
    currentPositionMsProvider: () -> Long = { currentPositionMs },
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAero = ArcluneTheme.isAero()
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    // P4-006: Local position observation isolated strictly to SeekScrubber
    var localPositionMs by remember { mutableLongStateOf(currentPositionMsProvider()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            val fresh = currentPositionMsProvider()
            if (localPositionMs != fresh) {
                localPositionMs = fresh
            }
            delay(50L)
        }
    }

    val duration = if (durationMs > 0) durationMs else 1L
    val restFraction = localPositionMs.toFloat() / duration.toFloat()
    val displayFraction = if (isDragging) dragFraction else restFraction.coerceIn(0f, 1f)
    val displayPosition = (displayFraction * duration).toLong().coerceIn(0L, duration)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.large)
    ) {
        if (isAero) {
            AeroSeekBar(
                fraction = displayFraction,
                onSeekStart = {
                    isDragging = true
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
        } else {
            CrimsonSeekBar(
                fraction = displayFraction,
                onSeekStart = {
                    isDragging = true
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
        }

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
    val isAero = ArcluneTheme.isAero()
    val isShuffleOn = shuffleState == ShuffleState.ON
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

    if (isAero) {
        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shuffle Button
            AeroIconButton(
                onClick = onToggleShuffle,
                icon = Icons.Outlined.Shuffle,
                contentDescription = if (isShuffleOn) "Shuffle enabled" else "Shuffle disabled",
                isPrimary = isShuffleOn,
                size = 42.dp,
                iconSize = 20.dp
            )

            // Previous Button
            AeroIconButton(
                onClick = onSkipPrevious,
                icon = Icons.Outlined.SkipPrevious,
                contentDescription = "Previous track",
                size = 48.dp,
                iconSize = 26.dp
            )

            // Hero Play/Pause Button
            AeroIconButton(
                onClick = onPlayPause,
                icon = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                isPrimary = true,
                size = 68.dp,
                iconSize = 34.dp
            )

            // Next Button
            AeroIconButton(
                onClick = onSkipNext,
                icon = Icons.Outlined.SkipNext,
                contentDescription = "Next track",
                size = 48.dp,
                iconSize = 26.dp
            )

            // Repeat Button
            AeroIconButton(
                onClick = onCycleRepeat,
                icon = repeatIcon,
                contentDescription = repeatDesc,
                isPrimary = isRepeatOn,
                size = 42.dp,
                iconSize = 20.dp
            )
        }
    } else {
        val haptic = LocalHapticFeedback.current
        val playPauseInteractionSource = remember { MutableInteractionSource() }

        Row(
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPadding),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Shuffle Button
            IconButton(
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onToggleShuffle()
                },
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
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
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onSkipPrevious()
                },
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

            // Hero Play/Pause Button with spring compression & haptic feedback
            val isReducedMotion = ArcluneTheme.isReducedMotion
            val playPauseTransitionSpec = if (isReducedMotion) {
                fadeIn(animationSpec = tween(0)) togetherWith fadeOut(animationSpec = tween(0))
            } else {
                fadeIn(animationSpec = ArcluneTheme.motion.fast) togetherWith fadeOut(
                    animationSpec = ArcluneTheme.motion.fast
                )
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .crimsonPress(interactionSource = playPauseInteractionSource, pressedScale = 0.92f)
                    .clip(CircleShape)
                    .background(ArcluneTheme.colors.accent)
                    .clickable(
                        interactionSource = playPauseInteractionSource,
                        indication = null,
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onPlayPause()
                        },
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
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onSkipNext()
                },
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
            IconButton(
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onCycleRepeat()
                },
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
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
}

/**
 * Utility row below transport (design-sheet lower player controls):
 * favorite toggle + Lyrics toggle + Queue sheet button + Visualizer entry pill.
 */
@Composable
private fun PlayerUtilityRow(
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    isLyricsActive: Boolean,
    onToggleLyrics: () -> Unit,
    onOpenQueue: () -> Unit = {},
    onOpenVisualizerSettings: () -> Unit,
    horizontalPadding: Dp = ArcluneTheme.spacing.large,
    modifier: Modifier = Modifier
) {
    val isAero = ArcluneTheme.isAero()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (isAero) {
            AeroIconButton(
                onClick = onToggleFavorite,
                icon = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (isFavorite) "Unfavorite" else "Favorite",
                isPrimary = isFavorite,
                tint = if (isFavorite) Color.White else null,
                size = 38.dp,
                iconSize = 20.dp
            )
            AeroButton(
                text = "Lyrics",
                icon = Icons.Outlined.Subtitles,
                onClick = onToggleLyrics,
                variant = if (isLyricsActive) AeroButtonVariant.ACCENT_GREEN else AeroButtonVariant.SECONDARY,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            )
            AeroIconButton(
                onClick = onOpenQueue,
                icon = Icons.Outlined.QueueMusic,
                contentDescription = "Queue",
                size = 38.dp,
                iconSize = 20.dp
            )
            AeroButton(
                text = "Visualizer",
                icon = Icons.Outlined.GraphicEq,
                onClick = onOpenVisualizerSettings,
                variant = AeroButtonVariant.PRIMARY,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
            )
        } else {
            CrimsonFavoriteButton(
                isFavorite = isFavorite,
                onToggle = onToggleFavorite,
                iconSize = 20.dp
            )
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (isLyricsActive) ArcluneTheme.colors.accent else ArcluneTheme.colors.secondaryBg)
                    .clickable(onClick = onToggleLyrics)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .semantics { contentDescription = "Lyrics" },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.Subtitles,
                    contentDescription = null,
                    tint = if (isLyricsActive) Color.White else ArcluneTheme.colors.textSecondary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Lyrics",
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                    color = if (isLyricsActive) Color.White else ArcluneTheme.colors.textSecondary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            CrimsonIconButton(
                onClick = onOpenQueue,
                icon = Icons.Outlined.QueueMusic,
                contentDescription = "Playback queue",
                tint = ArcluneTheme.colors.textSecondary,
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
}

/**
 * AeroQueueCard: Glassmorphic queue preview card per the Frutiger Aero design sheet.
 */
@Composable
private fun AeroQueueCard(
    queueInfo: String?,
    title: String?,
    artist: String?,
    modifier: Modifier = Modifier
) {
    val isDark = ArcluneTheme.config.darkTheme
    AeroCard(
        modifier = modifier.fillMaxWidth(),
        elevation = 3.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.QueueMusic,
                        contentDescription = null,
                        tint = if (isDark) AeroAqua else AeroDeepSky,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "UP NEXT",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 1.0.sp),
                        color = ArcluneTheme.colors.textMuted,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (!queueInfo.isNullOrBlank()) {
                    Text(
                        text = queueInfo,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = if (isDark) AeroAqua else AeroDeepSky,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title ?: "No track",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                color = ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!artist.isNullOrBlank()) {
                Text(
                    text = artist,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * P4-005: Interactive playback queue bottom sheet.
 * Exposes real playback queue, current track indicator, tap-to-play, reorder handles,
 * and track removal.
 */
@Composable
private fun QueueBottomSheet(
    queue: List<Song>,
    currentSong: Song?,
    onDismiss: () -> Unit,
    onPlayIndex: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = ArcluneTheme.colors.cardSurface,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .width(36.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(ArcluneTheme.colors.textMuted.copy(alpha = 0.4f))
            )
        },
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            // Header: Title + count + Clear action
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "PLAYBACK QUEUE",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp,
                            letterSpacing = 1.2.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = ArcluneTheme.colors.textPrimary
                    )
                    Text(
                        text = if (queue.isEmpty()) "Queue empty" else "${queue.size} tracks",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = ArcluneTheme.colors.textSecondary
                    )
                }

                if (queue.isNotEmpty()) {
                    TextButton(
                        onClick = onClearQueue,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                            color = ArcluneTheme.colors.accent
                        )
                    }
                }
            }

            if (queue.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No tracks in queue",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 440.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    itemsIndexed(
                        items = queue,
                        key = { index, song -> "${song.id.value}_$index" }
                    ) { index, item ->
                        val isCurrent = item.id.value == currentSong?.id?.value
                        QueueTrackRow(
                            song = item,
                            isCurrent = isCurrent,
                            index = index,
                            canMoveUp = index > 0,
                            canMoveDown = index < queue.lastIndex,
                            onClick = { onPlayIndex(index) },
                            onMoveUp = { onMoveItem(index, index - 1) },
                            onMoveDown = { onMoveItem(index, index + 1) },
                            onRemove = { onRemoveItem(index) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueTrackRow(
    song: Song,
    isCurrent: Boolean,
    index: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onClick: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val rowBg = if (isCurrent) {
        ArcluneTheme.colors.accent.copy(alpha = 0.12f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(rowBg)
            .clickable(onClick = {
                ArcluneHaptics.click(haptic)
                onClick()
            })
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Active indicator or index number
        if (isCurrent) {
            Icon(
                imageVector = Icons.Outlined.GraphicEq,
                contentDescription = "Currently playing",
                tint = ArcluneTheme.colors.accent,
                modifier = Modifier.size(18.dp)
            )
        } else {
            Text(
                text = "${index + 1}",
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.textMuted,
                modifier = Modifier.width(18.dp),
                textAlign = TextAlign.Center
            )
        }

        // Thumbnail artwork
        ArcluneArtwork(
            artworkUri = song.artworkUri,
            contentDescription = "${song.title} artwork",
            modifier = Modifier.size(38.dp),
            shape = RoundedCornerShape(6.dp),
            variant = ArtworkVariant.STANDARD
        )

        // Title and artist
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 13.sp,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                ),
                color = if (isCurrent) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!song.artist.isNullOrBlank()) {
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // Move Up / Move Down buttons (48dp touch bounds)
        if (canMoveUp) {
            IconButton(
                onClick = {
                    ArcluneHaptics.tick(haptic)
                    onMoveUp()
                },
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowUp,
                    contentDescription = "Move track up",
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (canMoveDown) {
            IconButton(
                onClick = {
                    ArcluneHaptics.tick(haptic)
                    onMoveDown()
                },
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = "Move track down",
                    tint = ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Remove button (48dp touch bounds)
        IconButton(
            onClick = {
                ArcluneHaptics.click(haptic)
                onRemove()
            },
            modifier = Modifier
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Remove track from queue",
                tint = ArcluneTheme.colors.textMuted,
                modifier = Modifier.size(18.dp)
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
    lyricsState: LyricsState = LyricsState.Unavailable,
    songId: String,
    currentPositionMsProvider: () -> Long = { 0L },
    onSeekTo: (Long) -> Unit = {},
    onRefreshLyrics: () -> Unit = {},
    onMaximize: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header Row: Status Badge + Expand Action (Clean, unboxed)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val (badgeText, badgeColor) = when {
                    lyricsUiState is LyricsUiState.Loaded && lyricsUiState.activeWordIndex != null ->
                        "✦ WORD-SYNCED" to ArcluneTheme.colors.accent
                    lyricsUiState is LyricsUiState.Loaded ->
                        "● SYNCHRONIZED" to ArcluneTheme.colors.accent
                    lyricsState is LyricsState.Plain ->
                        "⚠ UNSYNCHRONIZED" to Color(0xFFE5A93C)
                    lyricsState is LyricsState.Searching || lyricsUiState is LyricsUiState.Searching ->
                        "SEARCHING..." to ArcluneTheme.colors.textMuted
                    lyricsState is LyricsState.TryingAnotherSource || lyricsUiState is LyricsUiState.TryingAnotherSource ->
                        "TRYING SOURCE..." to ArcluneTheme.colors.textMuted
                    lyricsUiState is LyricsUiState.Loading ->
                        "SEARCHING..." to ArcluneTheme.colors.textMuted
                    else ->
                        "LYRICS" to ArcluneTheme.colors.textMuted
                }

                Text(
                    text = badgeText,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = badgeColor
                )

                IconButton(
                    onClick = onMaximize,
                    modifier = Modifier.size(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Subtitles,
                        contentDescription = "Expand lyrics",
                        tint = ArcluneTheme.colors.textMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // Unboxed, flowing lyrics content area with natural multiline wrapping and progressive karaoke
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clickable(onClick = onMaximize)
            ) {
                LyricsComponent(
                    lyricsState = lyricsState,
                    currentPlaybackPositionMs = currentPositionMsProvider,
                    onLineClick = { line -> onSeekTo(line.timeMs) },
                    onRefreshLyrics = onRefreshLyrics,
                    isMaximized = false,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

/**
 * Full-screen maximized lyrics overlay — the dedicated Lyrics Mode
 * presentation (design-sheet phone 4).
 *
 * P4-007: Consolidates duplicate lyrics renderers into the unified [LyricsComponent].
 */
@Composable
private fun MaximizedLyricsView(
    lyricsState: LyricsState,
    currentPositionMsProvider: () -> Long,
    durationMs: Long,
    songTitle: String,
    artist: String,
    album: String,
    artworkUri: android.net.Uri?,
    isPlaying: Boolean,
    syncOffsetMs: Long,
    onSyncOffsetChange: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onRefreshLyrics: () -> Unit = {},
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
                if (ArcluneTheme.isAero()) {
                    AeroIconButton(
                        onClick = onDismiss,
                        icon = Icons.Outlined.Close,
                        contentDescription = "Close lyrics",
                        size = 36.dp,
                        iconSize = 20.dp
                    )
                } else {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .semantics { contentDescription = "Close lyrics" }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textPrimary,
                            modifier = Modifier.size(24.dp)
                        )
                    }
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

            // P4-007: Unified lyrics renderer supporting TTML word sync and line fallback
            LyricsComponent(
                lyricsState = lyricsState,
                currentPlaybackPositionMs = currentPositionMsProvider,
                syncOffsetMs = syncOffsetMs,
                onOffsetChange = onSyncOffsetChange,
                onLineClick = { line -> onSeekTo(line.timeMs) },
                onRefreshLyrics = onRefreshLyrics,
                isMaximized = true,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            // Mini player anchored at the bottom (design-sheet phone 4)
            MiniPlayer(
                title = songTitle,
                artist = artist,
                artworkUri = artworkUri,
                isPlaying = isPlaying,
                progressProvider = {
                    val dur = if (durationMs > 0) durationMs.toFloat() else 1f
                    (currentPositionMsProvider().toFloat() / dur).coerceIn(0f, 1f)
                },
                onSkipPreviousClick = onSkipPrevious,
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
            itemsIndexed(lines, key = { index, line -> "lyric-$index-${line.text.hashCode()}" }) { index, line ->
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
