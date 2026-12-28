package com.arclune.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.model.Song
import com.arclune.playback.PlaybackController
import com.arclune.ui.components.MiniPlayer
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.rememberArtworkPalette
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Authoritative Unified Player Sheet.
 *
 * Implements a persistent, continuous expandable sheet that unifies the Mini-Player
 * and the Full Player into a single persistent composable tree.
 *
 * Invariants:
 * 1. Mini-Player and Full Player are two states of the SAME persistent surface.
 * 2. Driven by [PlayerSheetState.progress] (0.0f = collapsed/mini, 1.0f = expanded/full).
 * 3. Supports direct 1:1 finger tracking, velocity flings, and smooth spring settling.
 * 4. Eliminates route-navigation unmount races and floating detached shared elements.
 * 5. Intercepts system Back when expanded to collapse cleanly back to the mini-player.
 */
@Composable
fun UnifiedPlayerSheet(
    playerSheetState: PlayerSheetState,
    currentSong: Song?,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    playbackController: PlaybackController,
    viewModel: MainPlayerViewModel,
    onOpenVisualizerSettings: () -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    showBottomBar: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (currentSong == null) return

    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val isFavorite by viewModel.isCurrentFavorite.collectAsStateWithLifecycle()

    // Artwork-derived dynamic atmospheric color palette
    val palette = rememberArtworkPalette(artworkUri = currentSong.artworkUri)

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val screenHeightPx = constraints.maxHeight.toFloat()
        val miniPlayerHeightPx = with(density) { 62.dp.toPx() }
        val navBarsBottomPaddingPx = with(density) {
            WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding().toPx()
        }
        val bottomBarHeightPx = with(density) { if (showBottomBar) 64.dp.toPx() else 0.dp.toPx() }
        val bottomSpacingPx = with(density) { if (showBottomBar) 16.dp.toPx() else 8.dp.toPx() }

        // Total collapsed resting offset from top of screen:
        // Screen bottom minus mini-player height minus floating nav bar minus bottom spacing
        val collapsedOffsetY = (screenHeightPx - miniPlayerHeightPx - bottomBarHeightPx - navBarsBottomPaddingPx - bottomSpacingPx)
            .coerceAtLeast(0f)

        // Keep PlayerSheetState bounds updated when layout or insets change
        LaunchedEffect(collapsedOffsetY) {
            if (!playerSheetState.hasInitialized) {
                playerSheetState.initialize(collapsedOffsetY)
            } else {
                playerSheetState.updateBounds(collapsedOffsetY)
            }
        }

        val progress = playerSheetState.progress
        val currentOffsetPx = playerSheetState.animatableOffset.value

        // Interpolate horizontal padding: 8dp when collapsed (floating card look) -> 0dp when expanded
        val horizontalPadding = lerp(8.dp, 0.dp, (progress * 4f).coerceIn(0f, 1f))

        // Interpolate corner radius: 14dp when collapsed (card) -> 0dp when fully expanded
        val currentCornerRadius = lerp(14.dp, 0.dp, (progress * 3f).coerceIn(0f, 1f))
        val sheetShape = RoundedCornerShape(
            topStart = currentCornerRadius,
            topEnd = currentCornerRadius,
            bottomStart = currentCornerRadius,
            bottomEnd = currentCornerRadius
        )

        // Interpolate sheet height smoothly:
        // When collapsed (progress == 0): exactly miniPlayerHeightPx so it docks above bottom nav without obscuring it
        // When expanding/expanded: fills smoothly up to screenHeightPx
        val sheetHeightPx = androidx.compose.ui.util.lerp(miniPlayerHeightPx, screenHeightPx, progress)

        // Interpolate background: subtle tinted card at progress 0 -> deep atmospheric vertical gradient at progress 1
        val backgroundBrush = if (progress > 0.05f) {
            Brush.verticalGradient(
                colors = listOf(
                    palette.gradientTop.copy(alpha = (0.35f + progress * 0.65f).coerceIn(0f, 1f)),
                    palette.gradientBottom,
                    Color(0xFF0D0D0F)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    palette.surfaceTint,
                    palette.surfaceTint
                )
            )
        }

        // Draggable state for 1:1 sheet movement when dragging the mini-player
        val draggableState = rememberDraggableState { delta ->
            playerSheetState.dragBy(delta)
        }

        // Intercept back button when sheet is expanded or transitioning (including first 5% of expand)
        BackHandler(
            enabled = playerSheetState.targetValue == PlayerSheetValue.EXPANDED || progress > 0.05f
        ) {
            playerSheetState.collapse()
        }

        // Avoid collecting full 20 Hz PlaybackState: observe durationMs only (distinct)
        // and read progress lazily via progressProvider inside MiniPlayer's own ticker.
        val durationMs by remember(playbackController) {
            playbackController.playbackState
                .map { it.durationMs }
                .distinctUntilChanged()
        }.collectAsStateWithLifecycle(initialValue = playbackController.playbackState.value.durationMs)
        val isVisualizerEnabled by viewModel.isVisualizerEnabled.collectAsStateWithLifecycle()

        // Keep PlayerScreen mounted while transitioning so dragging around 0.10f does not destroy/recreate it.
        var keepFullPlayerMounted by remember { mutableStateOf(playerSheetState.targetValue == PlayerSheetValue.EXPANDED || progress > 0.05f) }
        if (playerSheetState.targetValue == PlayerSheetValue.EXPANDED || progress > 0.05f) {
            keepFullPlayerMounted = true
        } else if (progress <= 0.0f && playerSheetState.targetValue == PlayerSheetValue.COLLAPSED) {
            keepFullPlayerMounted = false
        }

        // Persistent Sheet Container with persistent nestedScroll connection
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(with(density) { sheetHeightPx.toDp() })
                .offset { IntOffset(0, currentOffsetPx.roundToInt()) }
                .padding(horizontal = horizontalPadding)
                .nestedScroll(playerSheetState.nestedScrollConnection)
                .clip(sheetShape)
                .background(backgroundBrush)
        ) {
            // ── 1. COLLAPSED VIEW (Mini-Player) ───────────────────────────────────
            if (progress < 0.35f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(with(density) { miniPlayerHeightPx.toDp() })
                        .graphicsLayer {
                            alpha = (1f - playerSheetState.progress * 3f).coerceIn(0f, 1f)
                        }
                        .draggable(
                            state = draggableState,
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity ->
                                playerSheetState.settle(velocity)
                            }
                        )
                ) {
                    MiniPlayer(
                        title = currentSong.title,
                        artist = currentSong.artist,
                        artworkUri = currentSong.artworkUri,
                        songId = currentSong.id.value,
                        isPlaying = isPlaying,
                        isLoading = isLoading,
                        progressProvider = { playbackController.playbackState.value.progress },
                        durationMs = durationMs,
                        onSeekTo = { pos -> playbackController.seekTo(pos) },
                        onSkipPreviousClick = { playbackController.skipPrevious() },
                        onSkipNextClick = { playbackController.skipNext() },
                        isFavorite = isFavorite,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onPlayPauseClick = {
                            if (isPlaying) playbackController.pause() else playbackController.resume()
                        },
                        onClick = {
                            playerSheetState.expand()
                        },
                        onSwipeNext = { playbackController.skipNext() },
                        onSwipePrevious = { playbackController.skipPrevious() },
                        surfaceTint = palette.surfaceTint,
                        progressFillColor = palette.accentColor,
                        visualizerStateProvider = { viewModel.visualizerState.value },
                        isVisualizerEnabled = isVisualizerEnabled,
                        isVisualizerVisible = progress < 0.35f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // ── 2. EXPANDED VIEW (Full Player) ───────────────────────────────────
            if (keepFullPlayerMounted) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            alpha = ((playerSheetState.progress - 0.10f) / 0.90f).coerceIn(0f, 1f)
                        }
                ) {
                    PlayerScreen(
                        viewModel = viewModel,
                        onNavigateBack = {
                            playerSheetState.collapse()
                        },
                        onOpenVisualizerSettings = onOpenVisualizerSettings,
                        onArtistClick = onArtistClick,
                        onAlbumClick = onAlbumClick,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}
