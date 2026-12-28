package com.arclune.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.arclune.domain.lyrics.LyricsSynchronizer
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchPencilUnderline
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Top-level screen composable that binds [MainPlayerViewModel] to [LyricsComponent].
 */
@Composable
fun LyricsScreen(
    viewModel: MainPlayerViewModel,
    modifier: Modifier = Modifier,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    val lyricsState by viewModel.lyricsState.collectAsStateWithLifecycle()
    val syncOffsetMs by viewModel.syncOffsetMs.collectAsStateWithLifecycle()

    LyricsComponent(
        lyricsState = lyricsState,
        currentPlaybackPositionMs = { viewModel.currentPlaybackPositionMs.value },
        syncOffsetMs = syncOffsetMs,
        onOffsetChange = { viewModel.setSyncOffsetMs(it) },
        onRefreshLyrics = { viewModel.refreshLyrics() },
        isMaximized = true,
        modifier = modifier,
        onLineClick = onLineClick ?: { line ->
            viewModel.playbackController.seekTo(line.timeMs)
        }
    )
}

/**
 * Reusable Jetpack Compose component that renders lyrics according to [LyricsState].
 * Completely unboxed: displays lyrics directly on the screen without enclosing cards or borders.
 *
 * Supports progressive karaoke word highlighting, centered auto-scrolling, manual scroll override,
 * artwork-derived dynamic accent colors, and a floating "Sync to Song" action.
 */
@Composable
fun LyricsComponent(
    lyricsState: LyricsState,
    currentPlaybackPositionMs: () -> Long,
    modifier: Modifier = Modifier,
    syncOffsetMs: Long = 0L,
    onOffsetChange: ((Long) -> Unit)? = null,
    onRefreshLyrics: (() -> Unit)? = null,
    isMaximized: Boolean = false,
    accentColor: Color = ArcluneTheme.colors.accent,
    isPlaying: Boolean = true,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        when (lyricsState) {
            is LyricsState.Searching -> {
                LyricsSearchingView(message = lyricsState.message)
            }

            is LyricsState.TryingAnotherSource -> {
                LyricsSearchingView(message = lyricsState.message)
            }

            is LyricsState.TemporarilyUnavailable -> {
                LyricsTemporarilyUnavailableView(
                    message = lyricsState.message,
                    onRetry = onRefreshLyrics
                )
            }

            is LyricsState.Unavailable,
            is LyricsState.NotFound -> {
                LyricsUnavailableView(onRefresh = onRefreshLyrics)
            }

            is LyricsState.Plain -> {
                LyricsPlainView(
                    text = lyricsState.text,
                    isMaximized = isMaximized
                )
            }

            is LyricsState.Synced -> {
                val effectiveOffset = if (onOffsetChange != null) syncOffsetMs else lyricsState.offsetMs
                LyricsSyncedView(
                    lines = lyricsState.lines,
                    currentPlaybackPositionMs = currentPlaybackPositionMs,
                    offsetMs = effectiveOffset,
                    onOffsetChange = onOffsetChange,
                    isMaximized = isMaximized,
                    accentColor = accentColor,
                    isPlaying = isPlaying,
                    onLineClick = onLineClick
                )
            }
        }
    }
}

/**
 * Overload of [LyricsComponent] accepting a static/direct position value.
 */
@Composable
fun LyricsComponent(
    lyricsState: LyricsState,
    currentPlaybackPositionMs: Long,
    modifier: Modifier = Modifier,
    syncOffsetMs: Long = 0L,
    onOffsetChange: ((Long) -> Unit)? = null,
    onRefreshLyrics: (() -> Unit)? = null,
    isMaximized: Boolean = false,
    accentColor: Color = ArcluneTheme.colors.accent,
    onLineClick: ((SyncedLine) -> Unit)? = null
) = LyricsComponent(
    lyricsState = lyricsState,
    currentPlaybackPositionMs = { currentPlaybackPositionMs },
    syncOffsetMs = syncOffsetMs,
    onOffsetChange = onOffsetChange,
    onRefreshLyrics = onRefreshLyrics,
    isMaximized = isMaximized,
    accentColor = accentColor,
    modifier = modifier,
    onLineClick = onLineClick
)

/**
 * Active search state displaying transparent progress messages ("Searching for lyrics...", "Trying NetEase...").
 */
@Composable
private fun LyricsSearchingView(
    message: String,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            color = ArcluneTheme.colors.accent,
            strokeWidth = 2.dp,
            modifier = Modifier.size(28.dp)
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.4.sp
            ),
            color = ArcluneTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * Temporary network or timeout state with clear retry prompt.
 */
@Composable
private fun LyricsTemporarilyUnavailableView(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.Refresh,
            contentDescription = null,
            tint = ArcluneTheme.colors.accent.copy(alpha = 0.8f),
            modifier = Modifier.size(36.dp)
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(ArcluneTheme.colors.accent.copy(alpha = 0.15f))
                    .clickable { onRetry() }
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Tap to retry",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        color = ArcluneTheme.colors.accent
                    )
                )
            }
        }
    }
}

/**
 * Fallback when all applicable providers have been exhausted and no lyrics were found.
 */
@Composable
private fun LyricsUnavailableView(
    onRefresh: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(ArcluneTheme.spacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.MusicOff,
            contentDescription = null,
            tint = ArcluneTheme.colors.textMuted.copy(alpha = 0.45f),
            modifier = Modifier.size(40.dp)
        )
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
        Text(
            text = "Lyrics not available for this track",
            style = MaterialTheme.typography.bodyMedium,
            color = ArcluneTheme.colors.textMuted,
            textAlign = TextAlign.Center
        )
        if (onRefresh != null) {
            Spacer(modifier = Modifier.height(ArcluneTheme.spacing.small))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .background(ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.6f))
                    .clickable { onRefresh() }
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "Search again",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Medium,
                        color = ArcluneTheme.colors.accent
                    )
                )
            }
        }
    }
}

/**
 * Scrollable text block for plain unsynchronized lyrics without truncation.
 */
@Composable
private fun LyricsPlainView(
    text: String,
    isMaximized: Boolean = false,
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(
                horizontal = if (isMaximized) 24.dp else ArcluneTheme.spacing.medium,
                vertical = if (isMaximized) 20.dp else 12.dp
            ),
        horizontalAlignment = if (isMaximized) Alignment.Start else Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.10f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(12.dp))
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "UNSYNCHRONIZED LYRICS",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.8.sp
                ),
                color = Color.White.copy(alpha = 0.78f)
            )
        }
        Spacer(modifier = Modifier.height(ArcluneTheme.spacing.medium))

        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = if (isMaximized) 21.sp else 15.sp,
                lineHeight = if (isMaximized) 34.sp else 26.sp,
                fontWeight = if (isMaximized) FontWeight.SemiBold else FontWeight.Normal,
                letterSpacing = 0.1.sp
            ),
            color = Color.White.copy(alpha = 0.92f),
            textAlign = if (isMaximized) TextAlign.Start else TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/**
 * Ensures artwork-derived accent colors remain crisp and legible against the dark
 * cinematic lyrics backdrop without altering the underlying hue.
 */
internal fun ensureReadableLyricAccent(accentColor: Color): Color {
    if (accentColor == Color.Unspecified || accentColor.alpha <= 0.1f) {
        return Color.White
    }
    val luminance = 0.299f * accentColor.red + 0.587f * accentColor.green + 0.114f * accentColor.blue
    if (luminance >= 0.36f) return accentColor
    val liftFraction = (((0.36f - luminance) / 0.36f) * 0.50f + 0.18f).coerceIn(0f, 0.62f)
    return lerp(accentColor, Color.White, liftFraction)
}

/**
 * Computed visual hierarchy parameters for a synchronized lyric line.
 */
internal data class LyricLineVisualStyle(
    val alpha: Float,
    val scale: Float,
    val blurRadius: Dp
)

/**
 * Computes progressive cinematic emphasis across active, adjacent, and distant lyric lines.
 * Preserves near-native scale (`0.90f..1.0f`) so subtle optical blur on inactive lines
 * never causes downsampled or pixelated glyphs, while keeping the active line razor-sharp.
 */
internal fun computeLyricLineVisualStyle(
    isActive: Boolean,
    distance: Int,
    isMaximized: Boolean,
    isUserBrowsing: Boolean
): LyricLineVisualStyle {
    if (!isMaximized) {
        val alpha = when {
            isActive -> 1.0f
            distance == 1 -> 0.40f
            distance == 2 -> 0.25f
            else -> 0.14f
        }
        return LyricLineVisualStyle(
            alpha = alpha,
            scale = if (isActive) 1.04f else 1.0f,
            blurRadius = 0.dp
        )
    }

    if (isActive) {
        return LyricLineVisualStyle(
            alpha = 1.0f,
            scale = 1.0f,
            blurRadius = 0.dp
        )
    }

    if (isUserBrowsing) {
        return LyricLineVisualStyle(
            alpha = 0.84f,
            scale = 0.96f,
            blurRadius = 0.dp
        )
    }

    return when (distance) {
        1 -> LyricLineVisualStyle(alpha = 0.58f, scale = 0.96f, blurRadius = 0.6.dp)
        2 -> LyricLineVisualStyle(alpha = 0.38f, scale = 0.93f, blurRadius = 1.0.dp)
        else -> LyricLineVisualStyle(alpha = 0.22f, scale = 0.90f, blurRadius = 1.4.dp)
    }
}

/**
 * Synchronized lyrics with:
 * - Cinematic unboxed, left-aligned typography integrated directly into artwork atmosphere.
 * - Dominant high-contrast white active line with smooth progressive word-level illumination.
 * - Progressive de-emphasis (reduced opacity, scale, and subtle depth blur) on inactive lines.
 * - Smooth vertical auto-scrolling anchored to the upper-middle focal zone, with manual scroll override.
 * - Floating "Sync to Song" and offset fine-tuning controls.
 */
@Composable
private fun LyricsSyncedView(
    lines: List<SyncedLine>,
    currentPlaybackPositionMs: () -> Long,
    offsetMs: Long,
    onOffsetChange: ((Long) -> Unit)?,
    isMaximized: Boolean,
    accentColor: Color = ArcluneTheme.colors.accent,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier,
    onLineClick: ((SyncedLine) -> Unit)? = null
) {
    val listState = rememberLazyListState()

    // Local position state updated at 40ms interval while actively playing for smooth syllable karaoke animation
    var rawPositionMs by remember { mutableLongStateOf(currentPlaybackPositionMs()) }

    LaunchedEffect(isPlaying, lines) {
        val current = currentPlaybackPositionMs()
        if (rawPositionMs != current) {
            rawPositionMs = current
        }
        if (!isPlaying) return@LaunchedEffect
        while (isActive) {
            delay(40L)
            val fresh = currentPlaybackPositionMs()
            if (rawPositionMs != fresh) {
                rawPositionMs = fresh
            }
        }
    }

    val effectivePositionMs = rawPositionMs + offsetMs

    // Active line index resolved via binary search; read rawPositionMs inside derivedStateOf
    // so recomposition only triggers when the active line actually transitions.
    val activeIndex by remember(lines, offsetMs) {
        derivedStateOf {
            findActiveLineIndex(lines, rawPositionMs + offsetMs)
        }
    }

    // Manual scroll suspension and "Sync to Song" button
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    var isAutoScrollSuspended by remember { mutableStateOf(false) }

    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            isAutoScrollSuspended = true
        }
    }

    // Reset suspension and start cleanly at the top when lines change and intro precedes line 0
    LaunchedEffect(lines) {
        isAutoScrollSuspended = false
        if (activeIndex < 0 && lines.isNotEmpty()) {
            listState.scrollToItem(0)
        }
    }

    val syncedReducedMotion = ArcluneTheme.isReducedMotion
    val lyricScrollSpring = remember {
        spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 175f
        )
    }

    // Fluid, continuous focal auto-scrolling when auto-scroll is active:
    // Positions the active line smoothly using pixel-accurate spring scroll when already in/near
    // the viewport, and gracefully falls back to animateScrollToItem when jumping far off-screen.
    LaunchedEffect(activeIndex, isAutoScrollSuspended, lines) {
        if (isAutoScrollSuspended) return@LaunchedEffect
        if (activeIndex !in lines.indices) return@LaunchedEffect

        val viewportHeight = listState.layoutInfo.viewportSize.height.takeIf { it > 0 }
            ?: snapshotFlow { listState.layoutInfo.viewportSize.height }.first { it > 0 }
        val desiredViewportY = if (isMaximized) (viewportHeight * 0.22f).toInt() else (viewportHeight / 4)
        val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == activeIndex }

        if (visibleItem != null) {
            val deltaPx = (visibleItem.offset - desiredViewportY).toFloat()
            if (kotlin.math.abs(deltaPx) > 1.5f) {
                if (syncedReducedMotion) {
                    listState.scrollBy(deltaPx)
                } else {
                    listState.animateScrollBy(
                        value = deltaPx,
                        animationSpec = lyricScrollSpring
                    )
                }
            }
        } else {
            val targetOffset = -(desiredViewportY - listState.layoutInfo.beforeContentPadding).coerceAtLeast(0)
            if (syncedReducedMotion) {
                listState.scrollToItem(index = activeIndex, scrollOffset = targetOffset)
            } else {
                listState.animateScrollToItem(index = activeIndex, scrollOffset = targetOffset)
            }
        }
    }

    var isOffsetSliderExpanded by remember { mutableStateOf(false) }

    val edgeFadeModifier = if (isMaximized) {
        Modifier
            .graphicsLayer {
                compositingStrategy = CompositingStrategy.Offscreen
            }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.07f to Color.Black,
                            0.86f to Color.Black,
                            1.00f to Color.Transparent
                        )
                    ),
                    blendMode = BlendMode.DstIn
                )
            }
    } else Modifier

    Box(modifier = modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .then(edgeFadeModifier),
            horizontalAlignment = if (isMaximized) Alignment.Start else Alignment.CenterHorizontally,
            contentPadding = PaddingValues(
                top = if (isMaximized) 20.dp else 40.dp,
                bottom = if (isMaximized) 148.dp else 44.dp,
                start = if (isMaximized) 24.dp else ArcluneTheme.spacing.small,
                end = if (isMaximized) 24.dp else ArcluneTheme.spacing.small
            )
        ) {
            itemsIndexed(
                items = lines,
                key = { index, line -> "${line.timeMs}_$index" }
            ) { index, line ->
                val isActive = index == activeIndex
                val distance = kotlin.math.abs(index - activeIndex)
                SyncedLyricLineRow(
                    line = line,
                    isActive = isActive,
                    distance = distance,
                    isMaximized = isMaximized,
                    isUserBrowsing = isAutoScrollSuspended,
                    effectivePositionMs = if (isActive && line.words.isNotEmpty()) effectivePositionMs else Long.MIN_VALUE,
                    accentColor = accentColor,
                    onClick = onLineClick?.let { onClick ->
                        {
                            isAutoScrollSuspended = false
                            onClick(line)
                        }
                    }
                )
            }
        }

        // Floating "Sync to Song" button when user manually scrolls
        AnimatedVisibility(
            visible = isAutoScrollSuspended && activeIndex in lines.indices,
            enter = if (syncedReducedMotion) EnterTransition.None else fadeIn(animationSpec = ArcluneTheme.motion.medium),
            exit = if (syncedReducedMotion) ExitTransition.None else fadeOut(animationSpec = ArcluneTheme.motion.medium),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (isMaximized) 62.dp else 8.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xE618181D))
                    .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(20.dp))
                    .clickable {
                        isAutoScrollSuspended = false
                    }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.Sync,
                    contentDescription = "Sync to Song",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Sync to Song",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp
                    ),
                    color = Color.White
                )
            }
        }

        // Lyrics Sync Offset Slider Control (Fine-tuning)
        if (onOffsetChange != null && isMaximized) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                contentAlignment = Alignment.Center
            ) {
                AnimatedVisibility(
                    visible = isOffsetSliderExpanded,
                    enter = if (syncedReducedMotion) EnterTransition.None
                    else fadeIn(animationSpec = ArcluneTheme.motion.medium),
                    exit = if (syncedReducedMotion) ExitTransition.None
                    else fadeOut(animationSpec = ArcluneTheme.motion.medium)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xEB141418))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp))
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { onOffsetChange(0L) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = "Reset offset",
                                tint = accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Spacer(modifier = Modifier.width(6.dp))

                        Text(
                            text = "${if (offsetMs > 0) "+" else ""}${offsetMs}ms",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = Color.White,
                            modifier = Modifier.width(64.dp),
                            textAlign = TextAlign.Center
                        )

                        Slider(
                            value = offsetMs.toFloat(),
                            onValueChange = { onOffsetChange(it.toLong()) },
                            valueRange = -5000f..5000f,
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = accentColor,
                                inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier.width(160.dp)
                        )

                        Spacer(modifier = Modifier.width(4.dp))

                        IconButton(
                            onClick = { isOffsetSliderExpanded = false },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Close sync slider",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(
                    visible = !isOffsetSliderExpanded,
                    enter = if (syncedReducedMotion) EnterTransition.None
                    else fadeIn(animationSpec = ArcluneTheme.motion.medium),
                    exit = if (syncedReducedMotion) ExitTransition.None
                    else fadeOut(animationSpec = ArcluneTheme.motion.medium)
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(Color(0xB8141418))
                            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
                            .clickable { isOffsetSliderExpanded = true }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Open lyrics sync slider",
                            tint = if (offsetMs != 0L) accentColor else Color.White.copy(alpha = 0.70f),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (offsetMs != 0L) "Sync: ${if (offsetMs > 0) "+" else ""}${offsetMs}ms" else "Lyrics Sync",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = if (offsetMs != 0L) accentColor else Color.White.copy(alpha = 0.78f)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Single synchronized lyric line row:
 * - Stable typography metrics prevent item-height jitter during lazy list scrolling.
 * - Left-aligned cinematic hierarchy in fullscreen mode with TransformOrigin(0f, 0.5f) scaling.
 * - High-contrast crisp white active line with smooth alpha, scale, and depth blur transitions.
 * - Word-level progressive karaoke synchronization when word timing is present.
 * - Clean line-level highlight fallback without boxy backgrounds.
 */
@Composable
private fun SyncedLyricLineRow(
    line: SyncedLine,
    isActive: Boolean,
    distance: Int,
    isMaximized: Boolean,
    isUserBrowsing: Boolean,
    effectivePositionMs: Long,
    accentColor: Color = ArcluneTheme.colors.accent,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val readableAccent = remember(accentColor) { ensureReadableLyricAccent(accentColor) }
    val visualStyle = computeLyricLineVisualStyle(
        isActive = isActive,
        distance = distance,
        isMaximized = isMaximized,
        isUserBrowsing = isUserBrowsing
    )

    val textAlpha by animateFloatAsState(
        targetValue = visualStyle.alpha,
        animationSpec = if (isReducedMotion) tween(0) else ArcluneTheme.motion.medium,
        label = "lyric_line_alpha"
    )

    val textScale by animateFloatAsState(
        targetValue = visualStyle.scale,
        animationSpec = if (isReducedMotion) tween(0) else ArcluneTheme.motion.medium,
        label = "lyric_line_scale"
    )

    val blurRadius by animateDpAsState(
        targetValue = visualStyle.blurRadius,
        animationSpec = if (isReducedMotion) tween(0) else tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "lyric_line_blur"
    )

    val targetLineColor = when {
        isActive -> readableAccent
        isMaximized -> Color.White
        else -> ArcluneTheme.colors.textMuted
    }
    val textColor by animateColorAsState(
        targetValue = targetLineColor,
        animationSpec = if (isReducedMotion) tween(0) else ArcluneTheme.motion.colorMedium,
        label = "lyric_line_color"
    )

    val baseFontSize = if (isMaximized) 26.sp else 16.sp
    val baseLineHeight = if (isMaximized) 34.sp else 24.sp
    val lineTextAlign = if (isMaximized) TextAlign.Start else TextAlign.Center
    val rowAlignment = if (isMaximized) Alignment.CenterStart else Alignment.Center
    val columnAlignment = if (isMaximized) Alignment.Start else Alignment.CenterHorizontally
    val scaleOrigin = if (isMaximized) TransformOrigin(0f, 0.5f) else TransformOrigin.Center
    val blurModifier = if (blurRadius > 0.05.dp) {
        Modifier.blur(radius = blurRadius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onClick
                    )
                } else Modifier
            )
            .padding(
                vertical = if (isMaximized) 7.dp else 4.dp,
                horizontal = if (isMaximized) 0.dp else 12.dp
            ),
        contentAlignment = rowAlignment
    ) {
        if (line.words.isNotEmpty()) {
            // Progressive Word-Level Synchronization:
            // Active singing word glows bright white, completed words sweep into artwork accent,
            // and upcoming words remain cleanly legible in soft white.
            val activeWordGlow = Shadow(
                color = readableAccent.copy(alpha = 0.70f),
                blurRadius = 10f
            )

            val annotatedString = buildAnnotatedString {
                for (i in line.words.indices) {
                    val word = line.words[i]
                    val isPast = isActive && effectivePositionMs >= word.endMs
                    val isCurrentlySinging = isActive && effectivePositionMs in word.startMs..word.endMs

                    val spanStyle = when {
                        !isActive -> {
                            SpanStyle(
                                color = textColor.copy(alpha = textAlpha),
                                fontWeight = if (isMaximized && distance <= 2) FontWeight.Medium else FontWeight.Normal
                            )
                        }
                        isCurrentlySinging -> {
                            SpanStyle(
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                shadow = activeWordGlow
                            )
                        }
                        isPast -> {
                            SpanStyle(
                                color = readableAccent,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        else -> {
                            SpanStyle(
                                color = Color.White.copy(alpha = 0.48f),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    withStyle(spanStyle) {
                        append(word.text)
                    }
                    if (i < line.words.lastIndex) {
                        append(" ")
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        transformOrigin = scaleOrigin
                        scaleX = textScale
                        scaleY = textScale
                    }
                    .then(blurModifier),
                horizontalAlignment = columnAlignment
            ) {
                Text(
                    text = annotatedString,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = baseFontSize,
                        lineHeight = baseLineHeight,
                        letterSpacing = if (isMaximized) (-0.2).sp else 0.sp
                    ),
                    textAlign = lineTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isActive && ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH) {
                    SketchPencilUnderline()
                }
            }
        } else {
            // Unboxed line-level highlight (artwork-derived accent emphasis when active)
            val activeShadow = if (isActive) {
                Shadow(
                    color = readableAccent.copy(alpha = if (isMaximized) 0.42f else 0.55f),
                    blurRadius = 10f
                )
            } else null

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        transformOrigin = scaleOrigin
                        scaleX = textScale
                        scaleY = textScale
                    }
                    .then(blurModifier),
                horizontalAlignment = columnAlignment
            ) {
                Text(
                    text = line.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = when {
                            isActive -> FontWeight.Bold
                            isMaximized && distance <= 2 -> FontWeight.Medium
                            else -> FontWeight.Normal
                        },
                        fontSize = baseFontSize,
                        lineHeight = baseLineHeight,
                        letterSpacing = if (isMaximized) (-0.2).sp else 0.sp,
                        shadow = activeShadow
                    ),
                    color = textColor.copy(alpha = textAlpha),
                    textAlign = lineTextAlign,
                    modifier = Modifier.fillMaxWidth()
                )
                if (isActive && ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH) {
                    SketchPencilUnderline()
                }
            }
        }
    }
}

/**
 * Calculates the active lyric line index using binary search O(log N).
 * The line remains active until the next line starts.
 */
internal fun findActiveLineIndex(lines: List<SyncedLine>, positionMs: Long): Int {
    if (lines.isEmpty() || positionMs < lines[0].timeMs) return -1
    var low = 0
    var high = lines.lastIndex
    var result = 0
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].timeMs <= positionMs) {
            result = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return result
}
