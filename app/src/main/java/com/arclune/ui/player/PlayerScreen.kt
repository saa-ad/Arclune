package com.arclune.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.QueueMusic
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.RepeatOne
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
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
import coil.size.Scale
import com.arclune.core.util.SeekPositionReconciler
import com.arclune.core.util.TimeUtils
import com.arclune.domain.catalog.canonical.CatalogCanonicalFactory
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.RecommendationConfidence
import com.arclune.domain.recommendation.ScoredRecommendation
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.visualizer.SpectrumRibbonDesign
import com.arclune.ui.visualizer.SpectrumRibbonDesign.drawDualSpectrumAroundTrack
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsSourceOption
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackError
import com.arclune.domain.model.PlaybackLifecycleState
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.ShuffleState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.visualizer.VisualizerMode
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArcluneDropdownMenu
import com.arclune.ui.components.ArcluneFavoriteButton
import com.arclune.ui.components.ArcluneHaptics
import com.arclune.ui.components.ArcluneIconButton
import com.arclune.ui.components.ArcluneSeekBar
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.EmptyState
import com.arclune.ui.components.IconButtonVariant
import com.arclune.ui.components.arclunePress
import com.arclune.ui.navigation.LocalPlayerSheetState
import com.arclune.ui.navigation.playerSharedArtwork
import com.arclune.ui.theme.AeroAqua
import com.arclune.ui.theme.AeroDeepSky
import com.arclune.ui.theme.ArcluneMotion
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.arclune.ui.player.roulette.ArtworkRoulette3D
import com.arclune.ui.player.roulette.ExpandedRouletteOverlay
import com.arclune.ui.player.roulette.QueueWindow
import com.arclune.ui.player.roulette.QueueWindowCalculator
import com.arclune.ui.player.roulette.RouletteState
import com.arclune.ui.player.roulette.rememberRouletteState
import com.arclune.ui.player.components.CinematicBackground
import com.arclune.ui.player.components.CinematicLyricsBackground
import com.arclune.ui.player.components.DirectionalMetadataHeader
import com.arclune.ui.player.components.TransitionDirection

/**
 * Full-screen atmospheric ARCLUNE Main Player screen.
 * Follows the reference-driven redesign benchmark:
 *
 * 1. Two top-level horizontal tabs: [PlayerMode.MAIN] and [PlayerMode.LYRICS].
 * 2. MAIN tab: vertically scrollable music experience containing:
 *    - Hero artwork (breathing scale on play/pause, swipe for track skip)
 *    - Track metadata (title, artist, like button, format pill)
 *    - Isolated 20 Hz draw-phase seek scrubber
 *    - Persistent 3-button playback row (Previous, Play/Pause, Next)
 *    - Secondary utility row (Shuffle, Audio Halo / Visualizer, Queue, Repeat)
 *    - Contextual lyrics preview card (tap opens LYRICS tab)
 *    - About the artist card
 *    - Album context card
 *    - Similar tracks / recommendations carousel (powered by PlaylistRecommendationEngine)
 *    - Track credits card
 *    - Dynamic sticky playback header that docks when hero artwork scrolls off-screen
 * 3. LYRICS tab: dedicated full-height synchronized lyrics experience with karaoke syllable glow
 * 4. Queue: accessible via dedicated utility button and top options menu (Queue modal sheet)
 */
@Composable
fun PlayerScreen(
    viewModel: MainPlayerViewModel,
    onNavigateBack: () -> Unit = {},
    onVisualizerModeChange: (VisualizerMode) -> Unit = { mode -> viewModel.setVisualizerMode(mode) },
    onOpenVisualizerSettings: () -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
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
    val lifecycleState by playbackFlow
        .map { it.lifecycleState }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.lifecycleState)
    val playbackError by playbackFlow
        .map { it.error }
        .distinctUntilChanged()
        .collectAsStateWithLifecycle(initialValue = playbackFlow.value.error)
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
    val songDownloads by viewModel.songDownloads.collectAsStateWithLifecycle()
    val downloadMenuState = song?.let { viewModel.downloadMenuState(it) } ?: SongDownloadMenuState.Hidden

    // Contextual Library data for MAIN tab
    val similarSongs by viewModel.similarSongs.collectAsStateWithLifecycle()
    val artistSongs by viewModel.artistSongs.collectAsStateWithLifecycle()
    val albumSongs by viewModel.albumSongs.collectAsStateWithLifecycle()
    val resolutionState by viewModel.playbackResolutionState.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()

    PlayerContent(
        song = song,
        isPlaying = playerIsPlaying,
        lifecycleState = lifecycleState,
        playbackError = playbackError,
        onDismissPlaybackError = viewModel.playbackController::clearError,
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
        similarSongs = similarSongs,
        artistSongs = artistSongs,
        albumSongs = albumSongs,
        resolutionState = resolutionState,
        onPlayResolvedFullSong = viewModel::playResolvedFullSong,
        onRetryFullSongResolution = viewModel::retryFullSongResolution,
        onDismissResolutionBanner = viewModel::dismissResolutionBanner,
        onFindFullVersion = viewModel::findFullVersionForCurrentSong,
        onPlaySong = { selectedSong ->
            scope.launch {
                viewModel.playbackController.play(
                    selectedSong,
                    com.arclune.domain.model.PlaybackContext.single(selectedSong.title)
                )
            }
        },
        onPlayQueueIndex = viewModel::playQueueIndex,
        onScheduleArtworkPreload = viewModel.playbackController::scheduleArtworkPreload,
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
            when {
                playerIsPlaying -> viewModel.playbackController.pause()
                lifecycleState == PlaybackLifecycleState.FAILED -> {
                    if (playbackError?.retryable != false) {
                        viewModel.playbackController.resume()
                    }
                }
                else -> viewModel.playbackController.resume()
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
        onArtistClick = onArtistClick,
        onAlbumClick = onAlbumClick,
        modifier = modifier
    )
}

/**
 * Resolves accent-aware container and icon tint colors for the Full Player Queue button,
 * aligning visually with the Previous/Next secondary control family while staying grounded
 * against bright, dark, saturated, or muted artwork backgrounds across all themes.
 */
internal fun resolveQueueButtonColors(
    accentColor: Color,
    themeAccent: Color,
    isDark: Boolean,
    surfaceBase: Color = if (isDark) Color(0xFF18171A) else Color(0xFFE9FAFF),
    textPrimary: Color = if (isDark) Color(0xFFF5F5F7) else Color(0xFF121113)
): Pair<Color, Color> {
    val resolvedAccent = if (accentColor != Color.Unspecified && accentColor.alpha > 0.1f) {
        accentColor
    } else {
        themeAccent
    }
    // Share the Previous/Next secondary control accent tint while staying grounded across bright,
    // dark, saturated, and muted artwork backdrops without falling back to flat graphite.
    val accentMix = if (isDark) 0.42f else 0.34f
    val container = lerp(surfaceBase, resolvedAccent, accentMix).copy(alpha = 0.88f)
    val containerLuminance = 0.299f * container.red +
        0.587f * container.green +
        0.114f * container.blue
    val textLuminance = 0.299f * textPrimary.red +
        0.587f * textPrimary.green +
        0.114f * textPrimary.blue
    val textContrast = kotlin.math.abs(textLuminance - containerLuminance)
    val whiteContrast = kotlin.math.abs(1.0f - containerLuminance)
    val inkContrast = kotlin.math.abs(containerLuminance - 0.068f)
    val iconTint = when {
        textContrast >= 0.50f -> textPrimary
        whiteContrast >= inkContrast -> Color.White
        else -> Color(0xFF121113)
    }
    return container to iconTint
}

/**
 * Computes coherent directional skip polarity between two songs in [queue], including wrap-around.
 */
internal fun computeTransitionDirection(
    previousSongId: String?,
    currentSongId: String?,
    queue: List<Song>
): TransitionDirection {
    if (previousSongId == null || currentSongId == null || previousSongId == currentSongId) {
        return TransitionDirection.NONE
    }
    val prevIndex = queue.indexOfFirst { it.id.value == previousSongId }
    val newIndex = queue.indexOfFirst { it.id.value == currentSongId }
    if (prevIndex < 0 || newIndex < 0) return TransitionDirection.NONE
    return when {
        queue.size > 2 && prevIndex == queue.lastIndex && newIndex == 0 -> TransitionDirection.FORWARD
        queue.size > 2 && prevIndex == 0 && newIndex == queue.lastIndex -> TransitionDirection.BACKWARD
        newIndex > prevIndex -> TransitionDirection.FORWARD
        newIndex < prevIndex -> TransitionDirection.BACKWARD
        else -> TransitionDirection.NONE
    }
}

/**
 * Computes the next mode when back navigation occurs.
 * If currently in LYRICS, returns [PlayerMode.MAIN].
 * If currently in MAIN, returns null indicating the player should be collapsed.
 */
internal fun calculateNextBackMode(currentMode: PlayerMode): PlayerMode? =
    if (currentMode != PlayerMode.MAIN) PlayerMode.MAIN else null

/**
 * Computes the content transform spec for mode switching between MAIN and LYRICS.
 */
internal fun playerModeTransitionSpec(
    isReducedMotion: Boolean,
    motion: ArcluneMotion
): AnimatedContentTransitionScope<PlayerMode>.() -> ContentTransform {
    val slideEnterSpec = motion.slideEnter
    val enterSpec = motion.enter
    val slideExitSpec = motion.slideExit
    val exitSpec = motion.exit

    return {
        if (isReducedMotion) {
            EnterTransition.None togetherWith ExitTransition.None
        } else {
            if (targetState == PlayerMode.LYRICS) {
                (slideInHorizontally(
                    initialOffsetX = { it / 3 },
                    animationSpec = slideEnterSpec
                ) + fadeIn(animationSpec = enterSpec)) togetherWith
                (slideOutHorizontally(
                    targetOffsetX = { -it / 3 },
                    animationSpec = slideExitSpec
                ) + fadeOut(animationSpec = exitSpec))
            } else {
                (slideInHorizontally(
                    initialOffsetX = { -it / 3 },
                    animationSpec = slideEnterSpec
                ) + fadeIn(animationSpec = enterSpec)) togetherWith
                (slideOutHorizontally(
                    targetOffsetX = { it / 3 },
                    animationSpec = slideExitSpec
                ) + fadeOut(animationSpec = exitSpec))
            }
        }
    }
}

@Composable
fun PlayerContent(
    song: Song?,
    isPlaying: Boolean,
    initialMode: PlayerMode = PlayerMode.MAIN,
    lifecycleState: PlaybackLifecycleState = if (isPlaying) PlaybackLifecycleState.PLAYING else PlaybackLifecycleState.IDLE,
    playbackError: PlaybackError? = null,
    onDismissPlaybackError: () -> Unit = {},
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
    similarSongs: List<ScoredRecommendation> = emptyList(),
    artistSongs: List<Song> = emptyList(),
    albumSongs: List<Song> = emptyList(),
    resolutionState: com.arclune.domain.playback.PlaybackResolutionState =
        com.arclune.domain.playback.PlaybackResolutionState.Waiting(),
    onPlayResolvedFullSong: () -> Unit = {},
    onRetryFullSongResolution: () -> Unit = {},
    onDismissResolutionBanner: () -> Unit = {},
    onFindFullVersion: () -> Unit = {},
    onPlaySong: (Song) -> Unit = {},
    onPlayQueueIndex: (Int) -> Unit = {},
    onScheduleArtworkPreload: (List<Song>, Int) -> Unit = { _, _ -> },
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
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val adaptiveLayout = ArcluneTheme.adaptiveLayout
    val artworkWidthFraction = adaptiveLayout.artworkWidthFraction

    // Connected Player Mode: MAIN | LYRICS
    var currentMode by rememberSaveable { mutableStateOf(initialMode) }
    var showQueueSheet by rememberSaveable { mutableStateOf(false) }

    // 3D Roulette & queue window: strictly anchored to the authoritative currently playing song
    val playingIndex = if (song != null) queue.indexOfFirst { it.id.value == song.id.value } else 0
    val rouletteState = rememberRouletteState(initialIndex = if (playingIndex >= 0) playingIndex else 0)
    val queueWindow = remember(queue, song, repeatMode) {
        val computed = QueueWindowCalculator.computeWindow(queue, song, repeatMode)
        if (computed.current == null && song != null) {
            QueueWindow(previous = null, current = song, next = null, currentIndex = 0)
        } else {
            computed
        }
    }

    LaunchedEffect(queue, playingIndex) {
        if (queue.isNotEmpty() && playingIndex in queue.indices) {
            onScheduleArtworkPreload(queue, playingIndex)
        }
    }

    // Synchronous Frame-0 directional transition tracking so Roulette and Metadata hand off together
    val currentSongId = song?.id?.value
    val directionTracker = remember {
        object {
            var lastSongId: String? = currentSongId
            var lastDirection: TransitionDirection = TransitionDirection.NONE
        }
    }
    val transitionDirection = when {
        currentSongId == null -> TransitionDirection.NONE
        directionTracker.lastSongId != null && currentSongId != directionTracker.lastSongId ->
            computeTransitionDirection(directionTracker.lastSongId, currentSongId, queue)
        else -> directionTracker.lastDirection
    }
    SideEffect {
        if (currentSongId != null && currentSongId != directionTracker.lastSongId) {
            directionTracker.lastDirection = transitionDirection
            directionTracker.lastSongId = currentSongId
        } else if (currentSongId != null && directionTracker.lastSongId == null) {
            directionTracker.lastSongId = currentSongId
        }
    }

    LaunchedEffect(currentSongId, queue) {
        val authoritativeIdx = if (currentSongId != null) queue.indexOfFirst { it.id.value == currentSongId } else -1
        if (authoritativeIdx >= 0) {
            rouletteState.syncAuthoritativeIndex(authoritativeIdx)
        }
    }

    // Hierarchical BackHandler:
    // 1. If Expanded Queue Carousel is open, collapse carousel.
    // 2. If Queue sheet is open, close queue sheet.
    // 3. If in LYRICS mode, return to MAIN mode.
    // 4. If in MAIN mode, call onNavigateBack to collapse sheet.
    BackHandler(enabled = rouletteState.isExpanded || currentMode != PlayerMode.MAIN || showQueueSheet) {
        if (rouletteState.isExpanded) {
            rouletteState.collapse()
        } else if (showQueueSheet) {
            showQueueSheet = false
        } else {
            calculateNextBackMode(currentMode)?.let { currentMode = it }
        }
    }

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val motion = ArcluneTheme.motion
    val modeTransitionSpec = remember(isReducedMotion, motion) {
        playerModeTransitionSpec(isReducedMotion, motion)
    }

    // Dynamic Artwork Palette
    val palette = rememberArtworkPalette(artworkUri = song?.artworkUri)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0D0D0F))
    ) {
        // ── LAYER 1: Cinematic atmospheric background ─────────
        CinematicBackground(
            artworkUri = song?.artworkUri,
            palette = palette
        )

        AnimatedVisibility(
            visible = currentMode == PlayerMode.LYRICS,
            enter = if (isReducedMotion) EnterTransition.None else fadeIn(animationSpec = tween(260)),
            exit = if (isReducedMotion) ExitTransition.None else fadeOut(animationSpec = tween(220)),
            label = "cinematicLyricsBackground"
        ) {
            CinematicLyricsBackground(
                artworkUri = song?.artworkUri,
                palette = palette
            )
        }

        if (song == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                PlayerTopBar(
                    currentMode = currentMode,
                    onModeSelect = { currentMode = it },
                    onNavigateBack = onNavigateBack,
                    onOpenQueue = { showQueueSheet = true }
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
            // Unified Full Player layout: scrolling content flows behind a single coordinated
            // top header band (no hard viewport clip, no abrupt Color.Black scrim, no floating pill gap).
            val density = LocalDensity.current
            var mainCollapseProgress by remember(song.id.value) { mutableFloatStateOf(0f) }
            var topBarHeightPx by remember { androidx.compose.runtime.mutableIntStateOf(0) }
            val topHeaderHeightDp = with(density) { topBarHeightPx.toDp() }.let { if (it > 0.dp) it else 44.dp }
            val headerTintBase = remember(palette.gradientTop) {
                lerp(Color(0xFF0D0D0F), palette.gradientTop, 0.28f)
            }
            val effectiveHeaderProgress = if (currentMode == PlayerMode.MAIN) mainCollapseProgress else 0f
            val showUnifiedTrackRow = currentMode == PlayerMode.MAIN && effectiveHeaderProgress > 0.65f
            val headerScrimAlpha = if (currentMode == PlayerMode.MAIN) {
                (effectiveHeaderProgress * 0.94f).coerceIn(0f, 0.94f)
            } else 0f

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding()
            ) {
                // Central Viewport: MAIN or LYRICS fills the entire screen behind the unified header
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    AnimatedContent(
                        targetState = currentMode,
                        transitionSpec = modeTransitionSpec,
                        label = "playerModeContent"
                    ) { mode ->
                        when (mode) {
                            PlayerMode.MAIN -> {
                                PlayerMainView(
                                    song = song,
                                    isPlaying = isPlaying,
                                    lifecycleState = lifecycleState,
                                    playbackError = playbackError,
                                    onDismissPlaybackError = onDismissPlaybackError,
                                    isVisualizerEnabled = isVisualizerEnabled,
                                    visualizerMode = visualizerMode,
                                    visualizerStateProvider = visualizerStateProvider,
                                    queueInfo = queueInfo,
                                    isFavorite = isFavorite,
                                    onToggleFavorite = onToggleFavorite,
                                    shuffleState = shuffleState,
                                    repeatMode = repeatMode,
                                    onToggleShuffle = onToggleShuffle,
                                    onCycleRepeat = onCycleRepeat,
                                    onOpenVisualizerSettings = onOpenVisualizerSettings,
                                    onOpenQueue = { showQueueSheet = true },
                                    onOpenLyrics = { currentMode = PlayerMode.LYRICS },
                                    lyricsUiState = lyricsUiState,
                                    lyricsState = lyricsState,
                                    currentPositionMsProvider = currentPositionMsProvider,
                                    durationMs = durationMs,
                                    onSeekTo = onSeekTo,
                                    onPlayPause = onPlayPause,
                                    onSkipNext = onSkipNext,
                                    onSkipPrevious = onSkipPrevious,
                                    similarSongs = similarSongs,
                                    artistSongs = artistSongs,
                                    albumSongs = albumSongs,
                                    onPlaySong = onPlaySong,
                                    onArtistClick = onArtistClick,
                                    onAlbumClick = onAlbumClick,
                                    horizontalPadding = adaptiveLayout.horizontalPadding,
                                    artworkWidthFraction = artworkWidthFraction,
                                    accentColor = palette.accentColor,
                                    queueWindow = queueWindow,
                                    rouletteState = rouletteState,
                                    transitionDirection = transitionDirection,
                                    onLongPressArtwork = { rouletteState.expand() },
                                    onPlayQueueIndex = onPlayQueueIndex,
                                    queueSize = queue.size,
                                    topContentPadding = topHeaderHeightDp,
                                    onCollapseProgressChange = { mainCollapseProgress = it }
                                )
                            }
                            PlayerMode.LYRICS -> {
                                PlayerCinematicLyricsScreen(
                                    song = song,
                                    isPlaying = isPlaying,
                                    lifecycleState = lifecycleState,
                                    playbackError = playbackError,
                                    onDismissPlaybackError = onDismissPlaybackError,
                                    lyricsState = lyricsState,
                                    currentPositionMsProvider = currentPositionMsProvider,
                                    durationMs = durationMs,
                                    syncOffsetMs = syncOffsetMs,
                                    onSyncOffsetChange = onSyncOffsetChange,
                                    onSeekTo = onSeekTo,
                                    onRefreshLyrics = onRefreshLyrics,
                                    onPlayPause = onPlayPause,
                                    onSkipPrevious = onSkipPrevious,
                                    onSkipNext = onSkipNext,
                                    visualizerStateProvider = visualizerStateProvider,
                                    accentColor = palette.accentColor,
                                    horizontalPadding = adaptiveLayout.horizontalPadding,
                                    onArtistClick = onArtistClick,
                                    modifier = Modifier.padding(top = topHeaderHeightDp)
                                )
                            }
                        }
                    }
                }

                // Single Unified Overlaid Top Header Band (PlayerTopBar + docked compact track strip when scrolled)
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .testTag("player_unified_header")
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    headerTintBase.copy(alpha = headerScrimAlpha),
                                    headerTintBase.copy(alpha = (headerScrimAlpha * 0.92f).coerceIn(0f, 0.94f)),
                                    headerTintBase.copy(alpha = (headerScrimAlpha * 0.45f).coerceIn(0f, 0.5f))
                                )
                            )
                        )
                        .statusBarsPadding()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { size ->
                                if (currentMode == PlayerMode.MAIN && !showUnifiedTrackRow) {
                                    topBarHeightPx = size.height
                                } else if (topBarHeightPx == 0) {
                                    topBarHeightPx = size.height
                                }
                            }
                    ) {
                        PlayerTopBar(
                            currentMode = currentMode,
                            onModeSelect = { currentMode = it },
                            onOpenQueue = { showQueueSheet = true },
                            isFavorite = isFavorite,
                            onToggleFavorite = onToggleFavorite,
                            onOpenVisualizerSettings = onOpenVisualizerSettings,
                            shuffleState = shuffleState,
                            repeatMode = repeatMode,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                            onRefreshLyrics = onRefreshLyrics,
                            onNavigateBack = onNavigateBack,
                            showFindFullVersion = song.isPreviewOnly,
                            onFindFullVersion = onFindFullVersion,
                            syncOffsetMs = syncOffsetMs,
                            onSyncOffsetChange = onSyncOffsetChange,
                            lyricsOptions = lyricsOptions,
                            activeLyricsProviderId = activeLyricsProviderId,
                            onChooseLyricsProvider = onChooseLyricsProvider,
                            downloadMenuState = downloadMenuState,
                            onDownloadClick = onDownloadClick,
                            horizontalPadding = adaptiveLayout.horizontalPadding
                        )

                        // Full-version resolution banner synced to active song lifecycle.
                        // Avoid a duplicate top loading indicator while the controller itself is loading an unresolved URI.
                        val isControllerLoading = lifecycleState == PlaybackLifecycleState.RESOLVING ||
                            lifecycleState == PlaybackLifecycleState.PREPARING ||
                            lifecycleState == PlaybackLifecycleState.BUFFERING
                        val isResolutionLookupState =
                            resolutionState is com.arclune.domain.playback.PlaybackResolutionState.Waiting ||
                                resolutionState is com.arclune.domain.playback.PlaybackResolutionState.Searching ||
                                resolutionState is com.arclune.domain.playback.PlaybackResolutionState.MatchingCandidate
                        val bannerVisibleForCurrentSong = remember(
                            resolutionState,
                            song.id.value,
                            song.title,
                            song.artist,
                            song.uri,
                            song.isPreviewOnly,
                            isControllerLoading
                        ) {
                            val target = resolutionState.target
                            val matchesCurrentSong = target != null &&
                                target.title.equals(song.title, ignoreCase = true) &&
                                target.mainArtist.equals(song.artist, ignoreCase = true)
                            val suppressedForControllerLoad =
                                song.uri == android.net.Uri.EMPTY && isControllerLoading && isResolutionLookupState
                            matchesCurrentSong &&
                                !suppressedForControllerLoad &&
                                (song.isPreviewOnly ||
                                    song.uri == android.net.Uri.EMPTY ||
                                    resolutionState is com.arclune.domain.playback.PlaybackResolutionState.FullVersionFound ||
                                    resolutionState is com.arclune.domain.playback.PlaybackResolutionState.Retry) &&
                                !(resolutionState is com.arclune.domain.playback.PlaybackResolutionState.FullVersionFound &&
                                    !song.isPreviewOnly && song.uri != android.net.Uri.EMPTY)
                        }
                        if (bannerVisibleForCurrentSong) {
                            com.arclune.ui.components.PlaybackResolutionBanner(
                                state = resolutionState,
                                onPlayFullSong = onPlayResolvedFullSong,
                                onRetry = onRetryFullSongResolution,
                                onDismiss = onDismissResolutionBanner
                            )
                        }
                    }

                    // Compact track header docked seamlessly inside the unified top band after hero scrolls away
                    AnimatedVisibility(
                        visible = showUnifiedTrackRow,
                        enter = if (isReducedMotion) fadeIn(tween(0)) else fadeIn(tween(150)) + expandVertically(tween(160)),
                        exit = if (isReducedMotion) fadeOut(tween(0)) else fadeOut(tween(120)) + shrinkVertically(tween(140))
                    ) {
                        StickyPlaybackHeader(
                            song = song,
                            isPlaying = isPlaying,
                            lifecycleState = lifecycleState,
                            isFavorite = isFavorite,
                            onToggleFavorite = onToggleFavorite,
                            onPlayPause = onPlayPause,
                            horizontalPadding = adaptiveLayout.horizontalPadding
                        )
                    }

                    if (headerScrimAlpha > 0.06f) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color.White.copy(alpha = 0.08f * headerScrimAlpha))
                        )
                    }
                }
            }

            // Queue Modal Sheet
            if (showQueueSheet) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0D0D0F).copy(alpha = 0.98f)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "PLAYBACK QUEUE",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.2.sp
                                ),
                                color = Color.White
                            )
                            IconButton(onClick = { showQueueSheet = false }) {
                                Icon(
                                    imageVector = Icons.Outlined.Close,
                                    contentDescription = "Close queue",
                                    tint = Color.White
                                )
                            }
                        }
                        PlayerQueueView(
                            queue = queue,
                            currentSong = song,
                            onPlayIndex = { index ->
                                onPlayQueueIndex(index)
                                showQueueSheet = false
                            },
                            onRemoveItem = onRemoveQueueItem,
                            onMoveItem = onMoveQueueItem,
                            onClearQueue = onClearQueue,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        // ── LAYER 3: Expanded Full-Queue Roulette Overlay ───────────────────
        ExpandedRouletteOverlay(
            visible = rouletteState.isExpanded,
            queue = queue,
            currentIndex = queueWindow.currentIndex,
            accentColor = palette.accentColor,
            onPlayQueueIndex = { index ->
                onPlayQueueIndex(index)
                rouletteState.collapse()
            },
            onDismiss = { rouletteState.collapse() },
            onScheduleArtworkPreload = onScheduleArtworkPreload
        )
    }
}

/**
 * Primary vertically scrollable music experience on the MAIN tab:
 * 1. Hero Artwork (breathing scale on play/pause, swipe for track skip)
 * 2. Track Metadata (title, artist, like button, format badge)
 * 3. Seek Scrubber (isolated 20 Hz draw-phase ticks)
 * 4. Persistent 3-Button Playback Controls Row (Previous, Play/Pause, Next)
 * 5. Secondary Utility Row (Shuffle, Audio Halo / Visualizer, Queue, Repeat)
 * 6. Contextual Lyrics Preview Card (tap opens LYRICS tab)
 * 7. About the Artist Card
 * 8. Album Context Card
 * 9. Similar Tracks / Recommendations Carousel (powered by PlaylistRecommendationEngine)
 * 10. Track Credits Card
 * 11. Sticky Playback Header (appears smoothly when hero artwork scrolls off-screen)
 */
@Composable
internal fun PlayerMainView(
    song: Song,
    isPlaying: Boolean,
    lifecycleState: PlaybackLifecycleState = if (isPlaying) PlaybackLifecycleState.PLAYING else PlaybackLifecycleState.IDLE,
    playbackError: PlaybackError? = null,
    onDismissPlaybackError: () -> Unit = {},
    isVisualizerEnabled: Boolean,
    visualizerMode: VisualizerMode,
    visualizerStateProvider: () -> VisualizerState,
    queueInfo: String?,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    shuffleState: ShuffleState,
    repeatMode: RepeatMode,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenVisualizerSettings: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenLyrics: () -> Unit,
    lyricsUiState: LyricsUiState,
    lyricsState: LyricsState,
    currentPositionMsProvider: () -> Long,
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    similarSongs: List<ScoredRecommendation>,
    artistSongs: List<Song>,
    albumSongs: List<Song>,
    onPlaySong: (Song) -> Unit,
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    horizontalPadding: Dp,
    artworkWidthFraction: Float,
    accentColor: Color = ArcluneTheme.colors.accent,
    queueWindow: QueueWindow = QueueWindow.Empty,
    rouletteState: RouletteState? = null,
    transitionDirection: TransitionDirection = TransitionDirection.NONE,
    onLongPressArtwork: () -> Unit = {},
    onPlayQueueIndex: (Int) -> Unit = {},
    queueSize: Int = 0,
    topContentPadding: Dp = 0.dp,
    onCollapseProgressChange: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val collapseStartPx = with(density) { 100.dp.toPx() }
    val collapseEndPx = with(density) { 260.dp.toPx() }
    val collapseProgress by remember {
        derivedStateOf {
            ((scrollState.value.toFloat() - collapseStartPx) / (collapseEndPx - collapseStartPx).coerceAtLeast(1f))
                .coerceIn(0f, 1f)
        }
    }
    LaunchedEffect(collapseProgress) {
        onCollapseProgressChange(collapseProgress)
    }
    DisposableEffect(Unit) {
        onDispose {
            onCollapseProgressChange(0f)
        }
    }

    // Connect top boundary scroll state to allowNestedDismiss in PlayerSheetState
    val playerSheetState = LocalPlayerSheetState.current
    val isAtTop by remember { derivedStateOf { scrollState.value == 0 } }
    LaunchedEffect(isAtTop) {
        playerSheetState?.allowNestedDismiss = isAtTop
    }
    DisposableEffect(Unit) {
        onDispose {
            playerSheetState?.allowNestedDismiss = false
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (topContentPadding > 0.dp) {
                Spacer(modifier = Modifier.height(topContentPadding))
            }
            // 1. 3D Artwork Roulette Section
            val activeRouletteState = rouletteState ?: rememberRouletteState()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                ArtworkRoulette3D(
                    queueWindow = queueWindow,
                    rouletteState = activeRouletteState,
                    isPlaying = isPlaying,
                    queueSize = queueSize,
                    transitionDirection = transitionDirection,
                    onCommitSelection = onPlayQueueIndex,
                    onSkipNext = onSkipNext,
                    onSkipPrevious = onSkipPrevious,
                    onLongPress = onLongPressArtwork,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Track Metadata Section (Sliding Title & Artist, Queue & Like Actions)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DirectionalMetadataHeader(
                    song = song,
                    direction = transitionDirection,
                    onArtistClick = onArtistClick,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val resolvedQueueAccent = if (accentColor != Color.Unspecified && accentColor.alpha > 0.1f) {
                        accentColor
                    } else {
                        ArcluneTheme.colors.accent
                    }
                    val (queueContainerColor, queueIconTint) = resolveQueueButtonColors(
                        accentColor = resolvedQueueAccent,
                        themeAccent = ArcluneTheme.colors.accent,
                        isDark = ArcluneTheme.config.darkTheme,
                        surfaceBase = ArcluneTheme.colors.secondaryBg,
                        textPrimary = ArcluneTheme.colors.textPrimary
                    )
                    val queueShape = RoundedCornerShape(12.dp)
                    val queueInteraction = remember { MutableInteractionSource() }
                    // Queue Action sharing Previous/Next control family treatment with 48dp touch target
                    Box(
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .arclunePress(interactionSource = queueInteraction, pressedScale = 0.94f)
                            .semantics(mergeDescendants = true) {
                                contentDescription = "Playback Queue"
                                role = Role.Button
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            onClick = onOpenQueue,
                            interactionSource = queueInteraction,
                            shape = queueShape,
                            color = queueContainerColor,
                            border = BorderStroke(1.dp, resolvedQueueAccent.copy(alpha = 0.35f)),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                                    contentDescription = null,
                                    tint = queueIconTint,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }

                    // Favorite / Save Button
                    ArcluneFavoriteButton(
                        isFavorite = isFavorite,
                        onToggle = onToggleFavorite,
                        modifier = Modifier.size(40.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 3. Playback Scrubber with Integrated Reactive Spectrum Visualizer
            SeekScrubber(
                currentPositionMsProvider = currentPositionMsProvider,
                durationMs = durationMs,
                onSeekTo = onSeekTo,
                visualizerStateProvider = visualizerStateProvider,
                isPlaying = isPlaying,
                isVisualizerEnabled = isVisualizerEnabled,
                songId = song.id.value,
                accentColor = accentColor
            )

            Spacer(modifier = Modifier.height(6.dp))

            // 4. Persistent 3-Button Controls Row: [Previous] (( Play/Pause )) [Next]
            CompactPlaybackControlsRow(
                isPlaying = isPlaying,
                lifecycleState = lifecycleState,
                isRetryable = playbackError?.retryable ?: true,
                onPlayPause = onPlayPause,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
                accentColor = accentColor,
                horizontalPadding = horizontalPadding
            )

            PlaybackErrorNotice(
                visible = lifecycleState == PlaybackLifecycleState.FAILED,
                error = playbackError,
                onRetry = onPlayPause,
                onDismiss = onDismissPlaybackError,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 4.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 5. Contextual Lyrics Preview Card
            ContextualLyricsPreviewCard(
                lyricsState = lyricsState,
                lyricsUiState = lyricsUiState,
                onOpenLyrics = onOpenLyrics,
                accentColor = accentColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 6. About the Artist Card
            AboutArtistCard(
                song = song,
                trackCount = artistSongs.size,
                onClick = { onArtistClick(song.artist) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 7. Album Context Card
            AlbumContextCard(
                song = song,
                onClick = { onAlbumClick(song.album) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            )

            // 8. Similar Tracks / Recommendations Carousel
            if (similarSongs.isNotEmpty()) {
                Spacer(modifier = Modifier.height(16.dp))
                SimilarTracksSection(
                    tracks = similarSongs,
                    onPlayTrack = onPlaySong,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // 9. Available Track Credits & Provenance Card
            TrackCreditsCard(
                song = song,
                onArtistClick = onArtistClick,
                onAlbumClick = onAlbumClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding)
            )

            Spacer(modifier = Modifier.height(40.dp))
        }
    }
}

/**
 * Compact docked track identity row rendered seamlessly inside the unified top header
 * band when the hero artwork scrolls away (no floating detached shadow pill).
 */
@Composable
private fun StickyPlaybackHeader(
    song: Song,
    isPlaying: Boolean,
    lifecycleState: PlaybackLifecycleState = if (isPlaying) PlaybackLifecycleState.PLAYING else PlaybackLifecycleState.IDLE,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onPlayPause: () -> Unit,
    horizontalPadding: Dp = 16.dp,
    modifier: Modifier = Modifier
) {
    val isLoading = lifecycleState == PlaybackLifecycleState.RESOLVING ||
        lifecycleState == PlaybackLifecycleState.PREPARING ||
        lifecycleState == PlaybackLifecycleState.BUFFERING
    Row(
        modifier = modifier
            .fillMaxWidth()
            .testTag("player_collapsed_header")
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ArcluneArtwork(
            artworkUri = song.artworkUri,
            contentDescription = null,
            modifier = Modifier.size(34.dp),
            shape = RoundedCornerShape(6.dp),
            variant = ArtworkVariant.STANDARD
        )

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                ),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = song.artist,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            IconButton(
                onClick = onToggleFavorite,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (isFavorite) "Remove bookmark" else "Bookmark",
                    tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                    modifier = Modifier.size(19.dp)
                )
            }
        }

        Box(
            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                onClick = onPlayPause,
                shape = CircleShape,
                color = Color.White,
                modifier = Modifier
                    .size(34.dp)
                    .semantics {
                        contentDescription = when {
                            isLoading -> "Loading"
                            isPlaying -> "Pause"
                            else -> "Play"
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = Color.Black
                        )
                    } else {
                        Icon(
                            imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                            contentDescription = null,
                            tint = Color.Black,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Theme-aware translucent surface system across Frutiger Aero, Legacy Crimson, and Editorial Modern.
 */
@Composable
private fun ContextualCardSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val variant = ArcluneTheme.config.variant
    val (bgColor, borderStroke) = when (variant) {
        ArcluneThemeVariant.AERO -> {
            val bg = Color.White.copy(alpha = 0.08f)
            val border = BorderStroke(
                1.dp,
                Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = 0.30f),
                        Color.White.copy(alpha = 0.08f)
                    )
                )
            )
            Pair(bg, border)
        }
        ArcluneThemeVariant.CRIMSON -> {
            val bg = Color(0xFF18171A).copy(alpha = 0.65f)
            val border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.45f))
            Pair(bg, border)
        }
        else -> {
            val bg = Color(0xFF121214).copy(alpha = 0.70f)
            val border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f))
            Pair(bg, border)
        }
    }

    val clickModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Surface(
        modifier = modifier
            .clip(shape)
            .then(clickModifier),
        shape = shape,
        color = bgColor,
        border = borderStroke
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (variant == ArcluneThemeVariant.AERO) {
                        Modifier.background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.White.copy(alpha = 0.08f),
                                    Color.Transparent
                                )
                            )
                        )
                    } else Modifier
                ),
            content = content
        )
    }
}

/**
 * Contextual Lyrics Preview Card on the MAIN tab.
 * Uses artwork-derived accent color and smooth crossfade line transitions.
 */
@Composable
private fun ContextualLyricsPreviewCard(
    lyricsState: LyricsState,
    lyricsUiState: LyricsUiState,
    onOpenLyrics: () -> Unit,
    accentColor: Color = ArcluneTheme.colors.accent,
    modifier: Modifier = Modifier
) {
    ContextualCardSurface(
        modifier = modifier,
        onClick = onOpenLyrics
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "LYRICS",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.0.sp
                    ),
                    color = Color.White
                )

                Text(
                    text = "OPEN",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = accentColor
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            when {
                lyricsUiState is LyricsUiState.Loaded && lyricsUiState.lines.isNotEmpty() -> {
                    val activeIdx = lyricsUiState.activeIndex.coerceAtLeast(0)
                    val activeLine = lyricsUiState.lines.getOrNull(activeIdx)?.text ?: ""
                    val nextLine = lyricsUiState.lines.getOrNull(activeIdx + 1)?.text ?: ""

                    AnimatedContent(
                        targetState = activeLine,
                        transitionSpec = {
                            fadeIn(animationSpec = tween(250)) togetherWith fadeOut(animationSpec = tween(250))
                        },
                        label = "lyricsPreviewActiveLine"
                    ) { lineText ->
                        Text(
                            text = if (lineText.isNotBlank()) lineText else "♪ Instrumental ♪",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = accentColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (nextLine.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = nextLine,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textMuted.copy(alpha = 0.70f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                lyricsState is LyricsState.Searching -> {
                    Text(
                        text = "Searching for lyrics...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
                else -> {
                    Text(
                        text = "Tap to open synchronized lyrics",
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }
        }
    }
}

/**
 * Canonical Artist bridge card linking smoothly into shared ArtistDetail without disrupting playback.
 */
@Composable
private fun AboutArtistCard(
    song: Song,
    trackCount: Int,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val artistName = song.artist
    val initial = remember(artistName) {
        artistName.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "A"
    }
    val contextSubtitle = when {
        trackCount > 0 && !song.isTransientRemote && !song.isPreviewOnly ->
            if (trackCount == 1) "1 track in your library" else "$trackCount tracks in your library"
        song.isPreviewOnly -> "Preview available • Explore discography"
        else -> "Explore discography & tracks"
    }
    val clickableArtist = !CatalogCanonicalFactory.isPlaceholderName(artistName)

    ContextualCardSurface(
        modifier = modifier,
        onClick = if (clickableArtist) onClick else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(ArcluneTheme.colors.deep.copy(alpha = 0.72f))
                    .border(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.55f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = ArcluneTheme.colors.textPrimary
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "About the artist",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp
                    ),
                    color = ArcluneTheme.colors.textMuted
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = artistName,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = contextSubtitle,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (clickableArtist) {
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accentBright,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Canonical Release / Album Context Card linking smoothly into shared AlbumDetail.
 */
@Composable
private fun AlbumContextCard(
    song: Song,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val clickableAlbum = !CatalogCanonicalFactory.isPlaceholderName(song.album)
    val metaSubtitle = buildList {
        if (song.year > 0) add(song.year.toString())
        when {
            song.isDownloaded -> add("Downloaded")
            song.source == SongSource.DEVICE -> add("On Device")
            song.isPreviewOnly -> add("Preview")
        }
    }.joinToString(" • ")

    ContextualCardSurface(
        modifier = modifier,
        onClick = if (clickableAlbum) onClick else null
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ArcluneArtwork(
                artworkUri = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(8.dp),
                targetSize = ARTWORK_THUMBNAIL_SIZE_PX,
                variant = ArtworkVariant.STANDARD
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "From the album",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = ArcluneTheme.colors.accentBright
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = song.album,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    ),
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (metaSubtitle.isNotBlank()) {
                    Text(
                        text = metaSubtitle,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (clickableAlbum) {
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accentBright,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

/**
 * Horizontal Similar Tracks Recommendation Carousel.
 */
@Composable
private fun SimilarTracksSection(
    tracks: List<ScoredRecommendation>,
    onPlayTrack: (Song) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = "Recommended Tracks",
            style = MaterialTheme.typography.titleSmall.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.8.sp
            ),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(tracks, key = { it.song.id.value }) { recommendation ->
                val track = recommendation.song
                val reasonText = recommendation.reason
                    ?.removePrefix("(")
                    ?.removeSuffix(")")
                    ?.trim()
                val isHighConfidence = recommendation.confidence == RecommendationConfidence.HIGH
                ContextualCardSurface(
                    onClick = { onPlayTrack(track) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.width(120.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        ArcluneArtwork(
                            artworkUri = track.artworkUri,
                            contentDescription = null,
                            modifier = Modifier
                                .size(94.dp)
                                .aspectRatio(1f),
                            shape = RoundedCornerShape(8.dp),
                            variant = ArtworkVariant.STANDARD
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = track.title,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            ),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = track.artist,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            color = ArcluneTheme.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = if (!reasonText.isNullOrBlank()) {
                                "${recommendation.confidence.name} • $reasonText"
                            } else {
                                recommendation.confidence.name
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 8.sp,
                                fontWeight = if (isHighConfidence) FontWeight.SemiBold else FontWeight.Normal
                            ),
                            color = if (isHighConfidence) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

/**
 * Available Track Credits & Provenance Card separating Metadata vs Playback Source per Phase A.
 */
@Composable
private fun TrackCreditsCard(
    song: Song,
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val canClickArtist = !CatalogCanonicalFactory.isPlaceholderName(song.artist)
    val canClickAlbum = !CatalogCanonicalFactory.isPlaceholderName(song.album)
    val playbackSource = when {
        song.isDownloaded -> "Offline Download"
        song.localAudioUri != null || song.source == SongSource.DEVICE -> "Local Audio File"
        song.isPreviewOnly -> "30s Preview"
        else -> "Online Stream"
    }

    ContextualCardSurface(
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Credits",
                style = MaterialTheme.typography.titleSmall.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = ArcluneTheme.colors.textMuted
            )

            CreditLineItem(
                role = "Main Artist",
                name = song.artist,
                onClick = if (canClickArtist) ({ onArtistClick(song.artist) }) else null
            )
            CreditLineItem(
                role = "Album",
                name = song.album,
                onClick = if (canClickAlbum) ({ onAlbumClick(song.album) }) else null
            )
            CreditLineItem(role = "Playback", name = playbackSource)
            if (song.year > 0) {
                CreditLineItem(role = "Release Year", name = "${song.year}")
            }
            val discTrackLabel = when {
                song.discNumber > 1 && song.trackNumber > 0 -> "Disc ${song.discNumber} • Track ${song.trackNumber}"
                song.trackNumber > 0 -> "Track ${song.trackNumber}"
                else -> null
            }
            discTrackLabel?.let { CreditLineItem(role = "Position", name = it) }
            if (song.durationMs > 0) {
                CreditLineItem(role = "Duration", name = TimeUtils.formatDuration(song.durationMs))
            }
        }
    }
}

@Composable
private fun CreditLineItem(
    role: String,
    name: String,
    onClick: (() -> Unit)? = null
) {
    val rowMod = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .sizeIn(minHeight = 48.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp)
    } else {
        Modifier.fillMaxWidth()
    }
    Row(
        modifier = rowMod,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = role,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
            color = ArcluneTheme.colors.textSecondary
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp
                ),
                color = if (onClick != null) ArcluneTheme.colors.accentBright else Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (onClick != null) {
                Icon(
                    imageVector = Icons.Outlined.ChevronRight,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accentBright,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * Top bar: collapse chevron, authoritative mode selector ([PlayerMode.MAIN],
 * [PlayerMode.LYRICS]), and the song-options menu.
 */
@Composable
private fun PlayerTopBar(
    currentMode: PlayerMode,
    onModeSelect: (PlayerMode) -> Unit,
    onOpenQueue: () -> Unit = {},
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onOpenVisualizerSettings: () -> Unit = {},
    shuffleState: ShuffleState = ShuffleState.OFF,
    repeatMode: RepeatMode = RepeatMode.OFF,
    onToggleShuffle: () -> Unit = {},
    onCycleRepeat: () -> Unit = {},
    onRefreshLyrics: () -> Unit = {},
    onNavigateBack: () -> Unit,
    showFindFullVersion: Boolean = false,
    onFindFullVersion: () -> Unit = {},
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
    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
    var expanded by remember { mutableStateOf(false) }

    // Dedicated sheet drag gesture on the top bar header:
    // Direct 1:1 finger tracking, threshold-based settling, and bounded spring physics.
    val playerSheetState = LocalPlayerSheetState.current
    val topBarDraggable = if (playerSheetState != null) {
        Modifier.draggable(
            state = rememberDraggableState { delta ->
                playerSheetState.dragBy(delta)
            },
            orientation = Orientation.Vertical,
            onDragStopped = { velocity ->
                playerSheetState.settle(velocity)
            }
        )
    } else Modifier

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(topBarDraggable)
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        ArcluneIconButton(
            onClick = onNavigateBack,
            icon = Icons.Outlined.KeyboardArrowDown,
            contentDescription = "Collapse player",
            customButtonSize = if (isAero) 38.dp else 36.dp,
            customIconSize = if (isAero) 22.dp else 20.dp
        )

        PlayerModeSelector(
            currentMode = currentMode,
            onModeSelect = onModeSelect
        )

        Box {
            ArcluneIconButton(
                onClick = { expanded = !expanded },
                icon = Icons.Outlined.MoreVert,
                contentDescription = "Song options",
                customButtonSize = if (isAero) 38.dp else 36.dp,
                customIconSize = if (isAero) 20.dp else 18.dp,
                tint = if (isAero) null else ArcluneTheme.colors.textSecondary
            )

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
                DropdownMenuItem(
                    text = {
                        Text(
                            "Playback options",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 1.0.sp
                            ),
                            color = ArcluneTheme.colors.textMuted,
                            fontWeight = FontWeight.SemiBold
                        )
                    },
                    onClick = { /* no-op header */ },
                    enabled = false
                )

                // Open Queue Action
                DropdownMenuItem(
                    text = {
                        Text(
                            "Playback Queue",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = {
                        expanded = false
                        onOpenQueue()
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.QueueMusic,
                            contentDescription = "Playback Queue",
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )

                // Favorite Toggle
                DropdownMenuItem(
                    text = {
                        Text(
                            if (isFavorite) "Favorited" else "Favorite",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = {
                        onToggleFavorite()
                        expanded = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = if (isFavorite) "Remove bookmark" else "Bookmark",
                            tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )

                // Visualizer Settings
                DropdownMenuItem(
                    text = {
                        Text(
                            "Visualizer settings",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = {
                        onOpenVisualizerSettings()
                        expanded = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.GraphicEq,
                            contentDescription = "Visualizer settings",
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )

                // Shuffle Option
                val isShuffleOn = shuffleState == ShuffleState.ON
                DropdownMenuItem(
                    text = {
                        Text(
                            if (isShuffleOn) "Shuffle: On" else "Shuffle: Off",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = {
                        onToggleShuffle()
                        expanded = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Shuffle,
                            contentDescription = if (isShuffleOn) "Shuffle enabled" else "Shuffle disabled",
                            tint = if (isShuffleOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )

                // Repeat Option
                val isRepeatOn = repeatMode != RepeatMode.OFF
                val repeatLabel = when (repeatMode) {
                    RepeatMode.OFF -> "Repeat: Off"
                    RepeatMode.REPEAT_ALL -> "Repeat: All"
                    RepeatMode.REPEAT_ONE -> "Repeat: One"
                }
                val repeatIcon = if (repeatMode == RepeatMode.REPEAT_ONE) Icons.Outlined.RepeatOne else Icons.Outlined.Repeat
                DropdownMenuItem(
                    text = {
                        Text(
                            repeatLabel,
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = {
                        onCycleRepeat()
                        expanded = false
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = repeatIcon,
                            contentDescription = repeatLabel,
                            tint = if (isRepeatOn) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                )

                if (showFindFullVersion) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                "Find full version",
                                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                color = ArcluneTheme.colors.textPrimary
                            )
                        },
                        onClick = {
                            onFindFullVersion()
                            expanded = false
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Find full version",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    )
                }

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
                                onClick = {},
                                enabled = false
                            )
                        } else {
                            lyricsOptions.forEach { option ->
                                val isActive = option.providerId == activeLyricsProviderId
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            option.displayName,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                            color = if (isActive) ArcluneTheme.colors.accent else ArcluneTheme.colors.textPrimary,
                                            fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    onClick = {
                                        onChooseLyricsProvider(option.providerId)
                                        expanded = false
                                        showChoosePanel = false
                                    },
                                    leadingIcon = {
                                        if (isActive) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = "Active source",
                                                tint = ArcluneTheme.colors.accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.size(18.dp))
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
                            "Adjust sync offset",
                            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                            color = ArcluneTheme.colors.textPrimary
                        )
                    },
                    onClick = { showSyncPanel = !showSyncPanel },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.MusicNote,
                            contentDescription = "Adjust sync offset",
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

                androidx.compose.animation.AnimatedVisibility(
                    visible = showSyncPanel,
                    enter = if (ArcluneTheme.isReducedMotion) EnterTransition.None
                    else fadeIn(animationSpec = ArcluneTheme.motion.medium),
                    exit = if (ArcluneTheme.isReducedMotion) ExitTransition.None
                    else fadeOut(animationSpec = ArcluneTheme.motion.medium)
                ) {
                    LyricSyncPanel(
                        syncOffsetMs = syncOffsetMs,
                        onSyncOffsetChange = onSyncOffsetChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                when (downloadMenuState) {
                    SongDownloadMenuState.Ready -> {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Download song",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                    color = ArcluneTheme.colors.textPrimary
                                )
                            },
                            onClick = {
                                onDownloadClick()
                                expanded = false
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Download,
                                    contentDescription = "Download song",
                                    tint = ArcluneTheme.colors.textMuted,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        )
                    }
                    SongDownloadMenuState.Busy -> {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Downloading...",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                    color = ArcluneTheme.colors.accent
                                )
                            },
                            onClick = {},
                            enabled = false,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.CloudDownload,
                                    contentDescription = "Downloading",
                                    tint = ArcluneTheme.colors.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        )
                    }
                    SongDownloadMenuState.Done -> {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    "Downloaded",
                                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                                    color = ArcluneTheme.colors.textMuted
                                )
                            },
                            onClick = {},
                            enabled = false,
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = "Downloaded",
                                    tint = ArcluneTheme.colors.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        )
                    }
                    SongDownloadMenuState.Hidden -> Unit
                }
            }
        }
    }
}

/**
 * Mode selector for the two authoritative player modes:
 * [PlayerMode.MAIN] and [PlayerMode.LYRICS].
 */
@Composable
internal fun PlayerModeSelector(
    currentMode: PlayerMode,
    onModeSelect: (PlayerMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    val containerShape = if (isSketch) RoundedCornerShape(4.dp) else RoundedCornerShape(20.dp)
    val containerBorder = if (isAero) {
        BorderStroke(1.dp, Color.White.copy(alpha = 0.5f))
    } else if (isSketch) {
        BorderStroke(1.dp, ArcluneTheme.colors.borderStrong)
    } else {
        BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.4f))
    }
    val containerColor = if (isAero) {
        Color.White.copy(alpha = 0.15f)
    } else if (isSketch) {
        ArcluneTheme.colors.secondaryBg
    } else {
        Color(0xFF1E1E24).copy(alpha = 0.85f)
    }

    Surface(
        modifier = modifier.height(36.dp),
        shape = containerShape,
        color = containerColor,
        border = containerBorder
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            PlayerMode.entries.forEach { mode ->
                val isSelected = currentMode == mode
                val tabShape = if (isSketch) RoundedCornerShape(2.dp) else RoundedCornerShape(18.dp)

                val tabBrush: Brush? = when {
                    !isSelected -> null
                    isAero -> Brush.verticalGradient(
                        colors = listOf(
                            AeroAqua.copy(alpha = 0.45f),
                            AeroDeepSky.copy(alpha = 0.3f)
                        )
                    )
                    isSketch -> SolidColor(ArcluneTheme.colors.primaryText)
                    else -> SolidColor(Color.White)
                }

                val textColor = when {
                    isSelected && !isAero -> Color.Black
                    isSelected -> Color.White
                    else -> ArcluneTheme.colors.textMuted
                }

                val label = mode.displayName

                Box(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(tabShape)
                        .then(if (tabBrush != null) Modifier.background(tabBrush) else Modifier)
                        .semantics {
                            role = Role.Tab
                            selected = isSelected
                            contentDescription = "$label mode"
                        }
                        .clickable { onModeSelect(mode) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            letterSpacing = 0.8.sp
                        ),
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Progress scrubber with integrated reactive spectrum visualizer:
 * 1. Horizontal scrubber baseline track cutting through center.
 * 2. Mirrored symmetrical vertical spectrum bars (upper bars extending up into -Y, lower bars mirroring into +Y).
 * 3. Reactive to audio bands from [visualizerStateProvider].
 * 4. Played portion tinted with accent/artwork color, unplayed portion muted semi-transparent white.
 * 5. Gentle resting sinusoidal wave when paused or audio idle.
 * 6. High-contrast draggable thumb with outer glowing feedback during scrub.
 * 7. 48dp touch target with direct 1:1 scrubbing and tap-to-seek.
 */
@Composable
private fun SeekScrubber(
    currentPositionMs: Long = 0L,
    currentPositionMsProvider: () -> Long = { currentPositionMs },
    durationMs: Long,
    onSeekTo: (Long) -> Unit,
    visualizerStateProvider: () -> VisualizerState = { VisualizerState() },
    isPlaying: Boolean = false,
    isVisualizerEnabled: Boolean = true,
    songId: String? = null,
    accentColor: Color = ArcluneTheme.colors.accent,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val uiSeekReconciler = remember { SeekPositionReconciler() }

    var localPositionMs by remember { mutableLongStateOf(currentPositionMsProvider()) }
    LaunchedEffect(songId) {
        uiSeekReconciler.clear()
        localPositionMs = currentPositionMsProvider()
    }
    LaunchedEffect(songId, isPlaying) {
        val syncNow = {
            val fresh = currentPositionMsProvider()
            val resolved = uiSeekReconciler.resolvePosition(fresh, songId)
            if (localPositionMs != resolved) {
                localPositionMs = resolved
            }
        }
        syncNow()
        if (!isPlaying) return@LaunchedEffect
        while (isActive) {
            delay(50L)
            syncNow()
        }
    }

    val isReducedMotion = ArcluneTheme.isReducedMotion
    val unplayedSpectrumColor = ArcluneTheme.colors.textMuted.copy(alpha = 0.22f)
    val maxBandCapacity = 44
    val renderBands = remember {
        FloatArray(maxBandCapacity) { idx -> SpectrumRibbonDesign.idleContour(idx, maxBandCapacity) }
    }
    val scratchTargets = remember { FloatArray(maxBandCapacity) }
    var activeBarCount by remember { androidx.compose.runtime.mutableIntStateOf(36) }
    var vizFrameTime by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying, isVisualizerEnabled, isReducedMotion, activeBarCount) {
        if (!isVisualizerEnabled) return@LaunchedEffect
        val count = activeBarCount.coerceIn(8, maxBandCapacity)
        if (isReducedMotion) {
            for (i in 0 until count) {
                renderBands[i] = SpectrumRibbonDesign.idleContour(i, count)
            }
            vizFrameTime += 1L
            return@LaunchedEffect
        }

        var lastFrameNanos = 0L
        var keepRunning = true
        while (isActive && keepRunning) {
            withFrameNanos { frameNanos ->
                val dt = if (lastFrameNanos == 0L) 16_000_000L
                else (frameNanos - lastFrameNanos).coerceIn(4_000_000L, 50_000_000L)
                lastFrameNanos = frameNanos

                keepRunning = SpectrumRibbonDesign.stepBands(
                    renderBands = renderBands,
                    scratchTargets = scratchTargets,
                    visualizerState = visualizerStateProvider(),
                    isPlaying = isPlaying,
                    dtSec = dt / 1_000_000_000f,
                    barCount = count
                )
                vizFrameTime = frameNanos
            }
        }
    }

    val duration = if (durationMs > 0) durationMs else 1L
    val restFraction = localPositionMs.toFloat() / duration.toFloat()
    val displayFraction = if (isDragging) dragFraction else restFraction.coerceIn(0f, 1f)
    val displayPosition = (displayFraction * duration).toLong().coerceIn(0L, duration)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val currentSongId by rememberUpdatedState(songId)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ArcluneTheme.spacing.large)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("full_player_seek_scrubber")
                .pointerInput(duration) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        down.consume()
                        val widthPx = size.width.toFloat().coerceAtLeast(1f)
                        var fraction = (down.position.x / widthPx).coerceIn(0f, 1f)
                        isDragging = true
                        dragFraction = fraction
                        ArcluneHaptics.tick(haptic)

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            change.consume()
                            fraction = (change.position.x / widthPx).coerceIn(0f, 1f)
                            dragFraction = fraction
                        }

                        val targetMs = (dragFraction * duration).toLong().coerceIn(0L, duration)
                        uiSeekReconciler.beginSeek(targetMs, localPositionMs, currentSongId)
                        localPositionMs = targetMs
                        isDragging = false
                        onSeekTo(targetMs)
                        ArcluneHaptics.click(haptic)
                    }
                }
                .semantics(mergeDescendants = true) {
                    contentDescription = "Playback position, ${TimeUtils.formatDuration(displayPosition)} of ${TimeUtils.formatDuration(duration)}"
                    progressBarRangeInfo = ProgressBarRangeInfo(current = displayFraction, range = 0f..1f)
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .then(if (isVisualizerEnabled) Modifier.testTag("full_player_spectrum_visualizer") else Modifier)
                    .onSizeChanged { sizePx ->
                        val widthDp = sizePx.width / with(density) { 1.dp.toPx() }
                        val barCount = SpectrumRibbonDesign.adaptiveFullPlayerBarCount(widthDp).coerceIn(8, maxBandCapacity)
                        if (activeBarCount != barCount) {
                            activeBarCount = barCount
                        }
                    }
            ) {
                val _tick = vizFrameTime
                val centerY = size.height / 2f
                val trackWidth = size.width
                val barCount = activeBarCount.coerceIn(8, maxBandCapacity)

                val fraction = displayFraction.coerceIn(0f, 1f)
                val thumbRadiusPx = if (isDragging) 8.dp.toPx() else 6.dp.toPx()
                val thumbX = (fraction * trackWidth).coerceIn(0f, trackWidth)

                // ── 1. Symmetrical Dual-Spectrum Ribbon Around Track ─────────────
                if (isVisualizerEnabled) {
                    val trackGapPx = 5.5.dp.toPx()
                    val maxWingHeightPx = (centerY - trackGapPx - 2.dp.toPx()).coerceAtLeast(8.dp.toPx())
                    drawDualSpectrumAroundTrack(
                        renderBands = renderBands,
                        barCount = barCount,
                        isReducedMotion = isReducedMotion,
                        thumbX = thumbX,
                        centerY = centerY,
                        accentColor = accentColor,
                        unplayedColor = unplayedSpectrumColor,
                        trackGapPx = trackGapPx,
                        maxWingHeightPx = maxWingHeightPx
                    )
                }

                // ── 2. Horizontal Scrubber Baseline Track ────────────────────────
                drawLine(
                    color = unplayedSpectrumColor,
                    start = Offset(0f, centerY),
                    end = Offset(trackWidth, centerY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )

                if (thumbX > 0f) {
                    drawLine(
                        color = accentColor,
                        start = Offset(0f, centerY),
                        end = Offset(thumbX, centerY),
                        strokeWidth = 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // ── 3. Scrubber Thumb ────────────────────────────────────────────
                if (isDragging) {
                    drawCircle(
                        color = accentColor.copy(alpha = 0.32f),
                        radius = thumbRadiusPx * 1.75f,
                        center = Offset(thumbX, centerY)
                    )
                }
                drawCircle(
                    color = Color.White,
                    radius = thumbRadiusPx,
                    center = Offset(thumbX, centerY)
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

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

internal enum class HeroPlaybackButtonState {
    PAUSED,
    LOADING,
    PLAYING,
    FAILED
}

internal fun resolveHeroPlaybackButtonState(
    isPlaying: Boolean,
    lifecycleState: PlaybackLifecycleState
): HeroPlaybackButtonState = when (lifecycleState) {
    PlaybackLifecycleState.FAILED -> HeroPlaybackButtonState.FAILED
    PlaybackLifecycleState.RESOLVING,
    PlaybackLifecycleState.PREPARING,
    PlaybackLifecycleState.BUFFERING -> HeroPlaybackButtonState.LOADING
    PlaybackLifecycleState.PLAYING -> HeroPlaybackButtonState.PLAYING
    PlaybackLifecycleState.READY,
    PlaybackLifecycleState.IDLE -> if (isPlaying) HeroPlaybackButtonState.PLAYING else HeroPlaybackButtonState.PAUSED
}

/**
 * Compact Playback Controls Row:
 * Persistent across modes.
 * Contains exactly: [Previous] (( Play/Pause )) [Next].
 * Clear visual priority on the center Play/Pause button.
 * Deliberate visible accent surfaces and fluid, non-blocking directional & state animations.
 */
@Composable
internal fun CompactPlaybackControlsRow(
    isPlaying: Boolean,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    lifecycleState: PlaybackLifecycleState = if (isPlaying) PlaybackLifecycleState.PLAYING else PlaybackLifecycleState.IDLE,
    isRetryable: Boolean = true,
    accentColor: Color = ArcluneTheme.colors.accent,
    horizontalPadding: Dp = ArcluneTheme.spacing.large,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val scope = rememberCoroutineScope()

    // Resolve active accent color: prefer valid non-transparent accent or theme accent
    val resolvedAccent = if (accentColor != Color.Unspecified && accentColor.alpha > 0.1f) {
        accentColor
    } else {
        ArcluneTheme.colors.accent
    }

    // Calculate luminance to guarantee strong contrast against the accent surface
    val accentLuminance = (0.299f * resolvedAccent.red + 0.587f * resolvedAccent.green + 0.114f * resolvedAccent.blue)
    val heroIconTint = if (accentLuminance > 0.55f) {
        Color(0xFF121113) // Dark inky tone for light/bright accents
    } else {
        Color(0xFFFFFFFF) // Crisp white for deep/crimson/dark accents
    }

    // Hero Play/Pause button styling
    val heroShape = RoundedCornerShape(18.dp)
    val heroScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.02f else 0.98f,
        animationSpec = if (isReducedMotion) tween(0) else tween(durationMillis = 180, easing = FastOutSlowInEasing),
        label = "heroActivationScale"
    )

    // Secondary buttons styling: frosted accent-tinted surface sharing visual DNA
    val secondaryShape = RoundedCornerShape(14.dp)
    val secondaryBorder = BorderStroke(1.dp, resolvedAccent.copy(alpha = 0.35f))
    val secondaryContainer = resolvedAccent.copy(alpha = 0.16f)
    val secondaryIconTint = ArcluneTheme.colors.textPrimary

    // Directional nudge animations for Previous and Next (roughly 140–220ms, non-blocking)
    val prevNudge = remember { Animatable(0f) }
    val nextNudge = remember { Animatable(0f) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Previous Button with subtle leftward directional feedback
        Surface(
            onClick = {
                onSkipPrevious()
                if (!isReducedMotion) {
                    scope.launch {
                        prevNudge.snapTo(-6f)
                        prevNudge.animateTo(0f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    }
                }
            },
            shape = secondaryShape,
            color = secondaryContainer,
            border = secondaryBorder,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "Previous track" }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Outlined.SkipPrevious,
                    contentDescription = null,
                    tint = secondaryIconTint,
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer { translationX = prevNudge.value }
                )
            }
        }

        // 2. Hero Play/Pause Button — Deliberate accent surface, fixed 64dp dimensions,
        //    compact loading indicator rendered strictly inside the button while genuinely loading/buffering.
        val buttonState = resolveHeroPlaybackButtonState(
            isPlaying = isPlaying,
            lifecycleState = lifecycleState
        )
        val heroControlDesc = when (buttonState) {
            HeroPlaybackButtonState.PLAYING -> "Pause"
            HeroPlaybackButtonState.LOADING -> if (lifecycleState == PlaybackLifecycleState.BUFFERING) "Buffering" else "Loading"
            HeroPlaybackButtonState.FAILED -> if (isRetryable) "Retry" else "Play"
            HeroPlaybackButtonState.PAUSED -> "Play"
        }
        Surface(
            onClick = onPlayPause,
            shape = heroShape,
            color = resolvedAccent,
            border = BorderStroke(
                1.dp,
                if (accentLuminance > 0.55f) Color(0x33121113) else Color(0x40FFFFFF)
            ),
            shadowElevation = if (buttonState == HeroPlaybackButtonState.PLAYING) 6.dp else 2.dp,
            modifier = Modifier
                .size(64.dp)
                .testTag("full_player_hero_play_button")
                .graphicsLayer {
                    scaleX = heroScale
                    scaleY = heroScale
                }
                .semantics { contentDescription = heroControlDesc }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                AnimatedContent(
                    targetState = buttonState to isRetryable,
                    transitionSpec = {
                        if (isReducedMotion) {
                            fadeIn(animationSpec = tween(0)) togetherWith fadeOut(animationSpec = tween(0))
                        } else {
                            (fadeIn(animationSpec = tween(160, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.78f, animationSpec = tween(160, easing = FastOutSlowInEasing)))
                                .togetherWith(
                                    fadeOut(animationSpec = tween(120, easing = FastOutSlowInEasing)) +
                                        scaleOut(targetScale = 0.78f, animationSpec = tween(120, easing = FastOutSlowInEasing))
                                )
                        }
                    },
                    label = "heroPlayPauseMorph"
                ) { (state, retryable) ->
                    when (state) {
                        HeroPlaybackButtonState.LOADING -> {
                            if (isReducedMotion) {
                                CircularProgressIndicator(
                                    progress = { 0.72f },
                                    modifier = Modifier
                                        .size(24.dp)
                                        .testTag("full_player_hero_loading_indicator"),
                                    strokeWidth = 2.5.dp,
                                    color = heroIconTint,
                                    trackColor = heroIconTint.copy(alpha = 0.24f)
                                )
                            } else {
                                CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .testTag("full_player_hero_loading_indicator"),
                                    strokeWidth = 2.5.dp,
                                    color = heroIconTint,
                                    trackColor = heroIconTint.copy(alpha = 0.20f)
                                )
                            }
                        }
                        HeroPlaybackButtonState.PLAYING -> {
                            Icon(
                                imageVector = Icons.Outlined.Pause,
                                contentDescription = null,
                                tint = heroIconTint,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        HeroPlaybackButtonState.FAILED -> {
                            Icon(
                                imageVector = if (retryable) Icons.Outlined.Refresh else Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                tint = heroIconTint,
                                modifier = Modifier.size(if (retryable) 30.dp else 34.dp)
                            )
                        }
                        HeroPlaybackButtonState.PAUSED -> {
                            Icon(
                                imageVector = Icons.Outlined.PlayArrow,
                                contentDescription = null,
                                tint = heroIconTint,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }
                }
            }
        }

        // 3. Next Button with subtle rightward directional feedback
        Surface(
            onClick = {
                onSkipNext()
                if (!isReducedMotion) {
                    scope.launch {
                        nextNudge.snapTo(6f)
                        nextNudge.animateTo(0f, tween(durationMillis = 180, easing = FastOutSlowInEasing))
                    }
                }
            },
            shape = secondaryShape,
            color = secondaryContainer,
            border = secondaryBorder,
            modifier = Modifier
                .size(48.dp)
                .semantics { contentDescription = "Next track" }
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    imageVector = Icons.Outlined.SkipNext,
                    contentDescription = null,
                    tint = secondaryIconTint,
                    modifier = Modifier
                        .size(26.dp)
                        .graphicsLayer { translationX = nextNudge.value }
                )
            }
        }
    }
}

@Composable
private fun PlaybackErrorNotice(
    visible: Boolean,
    error: PlaybackError?,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val retryable = error?.retryable ?: true
    val message = error?.userMessage?.takeIf { it.isNotBlank() }
        ?: "Couldn't play this track. Tap to retry."

    AnimatedVisibility(
        visible = visible,
        enter = if (isReducedMotion) {
            fadeIn(tween(0))
        } else {
            fadeIn(tween(150)) + expandVertically(tween(160))
        },
        exit = if (isReducedMotion) {
            fadeOut(tween(0))
        } else {
            fadeOut(tween(120)) + shrinkVertically(tween(140))
        },
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = ArcluneTheme.colors.error.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, ArcluneTheme.colors.error.copy(alpha = 0.32f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("full_player_playback_error")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.error,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                    color = Color.White.copy(alpha = 0.92f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (retryable) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "Retry",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = ArcluneTheme.colors.accentBright
                        )
                    }
                }
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "Dismiss playback error",
                        tint = Color.White.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

/**
 * Cinematic fullscreen synchronized lyrics experience (Right Reference-Driven Redesign).
 *
 * Balances an open upper showcase for the edge-to-edge album artwork background,
 * a subtle left-aligned song title & artist header subordinate to the active lyric,
 * the unboxed synchronized lyrics canvas, and persistent playback controls.
 */
@Composable
internal fun PlayerCinematicLyricsScreen(
    song: Song,
    isPlaying: Boolean,
    lifecycleState: PlaybackLifecycleState = if (isPlaying) PlaybackLifecycleState.PLAYING else PlaybackLifecycleState.IDLE,
    playbackError: PlaybackError? = null,
    onDismissPlaybackError: () -> Unit = {},
    lyricsState: LyricsState,
    currentPositionMsProvider: () -> Long,
    durationMs: Long,
    syncOffsetMs: Long,
    onSyncOffsetChange: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onRefreshLyrics: () -> Unit,
    onPlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    visualizerStateProvider: () -> VisualizerState,
    accentColor: Color,
    horizontalPadding: Dp,
    onArtistClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val headerHorizontalPadding = if (horizontalPadding > 24.dp) horizontalPadding else 24.dp

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isCompactHeight = maxHeight < 460.dp
        val artworkShowcaseHeight = if (isCompactHeight) {
            (maxHeight * 0.10f).coerceAtLeast(8.dp)
        } else {
            (maxHeight * 0.24f).coerceIn(88.dp, 200.dp)
        }

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.Start
        ) {
            // Open window allowing the top edge-to-edge artwork to breathe cleanly
            Spacer(modifier = Modifier.height(artworkShowcaseHeight))

            // Subordinate track title & artist strip anchored at the artwork transition zone
            AnimatedContent(
                targetState = song,
                transitionSpec = {
                    if (isReducedMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                    }
                },
                label = "cinematicLyricsSongHeader",
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = headerHorizontalPadding)
            ) { currentSong ->
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = currentSong.title,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.1).sp
                        ),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = currentSong.artist,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Normal
                        ),
                        color = Color.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onArtistClick(currentSong.artist) }
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            PlayerLyricsView(
                lyricsState = lyricsState,
                currentPositionMsProvider = currentPositionMsProvider,
                syncOffsetMs = syncOffsetMs,
                onSyncOffsetChange = onSyncOffsetChange,
                onSeekTo = onSeekTo,
                onRefreshLyrics = onRefreshLyrics,
                accentColor = accentColor,
                isPlaying = isPlaying,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )

            SeekScrubber(
                currentPositionMsProvider = currentPositionMsProvider,
                durationMs = durationMs,
                onSeekTo = onSeekTo,
                visualizerStateProvider = visualizerStateProvider,
                isPlaying = isPlaying,
                isVisualizerEnabled = false,
                accentColor = accentColor
            )

            CompactPlaybackControlsRow(
                isPlaying = isPlaying,
                lifecycleState = lifecycleState,
                isRetryable = playbackError?.retryable ?: true,
                onPlayPause = onPlayPause,
                onSkipPrevious = onSkipPrevious,
                onSkipNext = onSkipNext,
                accentColor = accentColor,
                horizontalPadding = horizontalPadding
            )

            PlaybackErrorNotice(
                visible = lifecycleState == PlaybackLifecycleState.FAILED,
                error = playbackError,
                onRetry = onPlayPause,
                onDismiss = onDismissPlaybackError,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPadding, vertical = 2.dp)
            )
        }
    }
}

/**
 * Dedicated full-height Synchronized Lyrics View on the LYRICS tab.
 */
@Composable
internal fun PlayerLyricsView(
    lyricsState: LyricsState,
    currentPositionMsProvider: () -> Long,
    syncOffsetMs: Long,
    onSyncOffsetChange: (Long) -> Unit,
    onSeekTo: (Long) -> Unit,
    onRefreshLyrics: () -> Unit,
    accentColor: Color = ArcluneTheme.colors.accent,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        LyricsComponent(
            lyricsState = lyricsState,
            currentPlaybackPositionMs = currentPositionMsProvider,
            syncOffsetMs = syncOffsetMs,
            onOffsetChange = onSyncOffsetChange,
            onLineClick = { line -> onSeekTo(line.timeMs) },
            onRefreshLyrics = onRefreshLyrics,
            isMaximized = true,
            accentColor = accentColor,
            isPlaying = isPlaying,
            modifier = Modifier.fillMaxSize()
        )
    }
}

/**
 * Full-height playback queue view in the queue modal sheet.
 */
@Composable
internal fun PlayerQueueView(
    queue: List<Song>,
    currentSong: Song?,
    onPlayIndex: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    text = "UP NEXT",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 12.sp,
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = Color.White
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
                    .weight(1f),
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
                    .weight(1f),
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
        ArcluneTheme.colors.accent.copy(alpha = 0.15f)
    } else {
        Color.Transparent
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick),
        color = rowBg,
        shape = RoundedCornerShape(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ArcluneArtwork(
                artworkUri = song.artworkUri,
                contentDescription = null,
                modifier = Modifier.size(38.dp),
                shape = RoundedCornerShape(6.dp),
                variant = ArtworkVariant.STANDARD
            )

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        fontSize = 13.sp
                    ),
                    color = if (isCurrent) ArcluneTheme.colors.accent else Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = song.artist,
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                    color = ArcluneTheme.colors.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (isCurrent) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Currently playing",
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(16.dp)
                )
            }

            if (canMoveUp) {
                IconButton(
                    onClick = {
                        ArcluneHaptics.tick(haptic)
                        onMoveUp()
                    },
                    modifier = Modifier.size(28.dp)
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
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "Move track down",
                        tint = ArcluneTheme.colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            IconButton(
                onClick = {
                    ArcluneHaptics.click(haptic)
                    onRemove()
                },
                modifier = Modifier.size(28.dp)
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
}

/**
 * Lyric sync manual calibration slider panel.
 */
@Composable
private fun LyricSyncPanel(
    syncOffsetMs: Long,
    onSyncOffsetChange: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = "Offset: ${if (syncOffsetMs >= 0) "+$syncOffsetMs" else "$syncOffsetMs"} ms",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White
        )
        ArcluneSeekBar(
            fraction = ((syncOffsetMs + 5000L).toFloat() / 10000f).coerceIn(0f, 1f),
            onSeekStart = {},
            onSeek = { fraction ->
                onSyncOffsetChange((fraction * 10000f - 5000f).toLong())
            },
            onSeekEnd = { fraction ->
                onSyncOffsetChange((fraction * 10000f - 5000f).toLong())
            },
            contentDescriptionText = "Lyric sync offset"
        )
    }
}
