package com.arclune.ui.components

import android.net.Uri
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.arclune.ui.theme.ArcluneThemeVariant
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.core.util.SeekPositionReconciler
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.navigation.playerSharedArtwork
import com.arclune.ui.visualizer.MiniPlayerArtworkHalo
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * Compact, unified Mini-Player adhering to the reference interaction benchmark:
 *
 * Composition:
 * - 42dp square album artwork on the left with 8dp rounded corners.
 * - Clear, readable metadata column (track title and artist).
 * - Connected device indicator.
 * - Save / favorite toggle action.
 * - High-contrast Play/Pause control with tactile spring interaction.
 * - Continuous 2dp playback progress line across the bottom edge.
 * - Rounded, elevated card with subtle artwork-derived surface tint.
 * - Upward drag or tap opens the Full Player.
 * - Horizontal swipe on card triggers next/previous track skip.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable
fun MiniPlayer(
    title: String? = null,
    artist: String? = null,
    artworkUri: Uri? = null,
    songId: String? = null,
    isPlaying: Boolean = false,
    isLoading: Boolean = false,
    progress: Float = 0f,
    progressProvider: () -> Float = { progress },
    durationMs: Long = 0L,
    isFavorite: Boolean = false,
    onToggleFavorite: () -> Unit = {},
    onPlayPauseClick: () -> Unit = {},
    onClick: () -> Unit = {},
    onSwipeNext: () -> Unit = {},
    onSwipePrevious: () -> Unit = {},
    surfaceTint: Color? = null,
    progressFillColor: Color = Color.White,
    onSkipPreviousClick: () -> Unit = {},
    onSkipNextClick: () -> Unit = {},
    onSeekTo: (Long) -> Unit = {},
    visualizerStateProvider: () -> VisualizerState = { VisualizerState() },
    isVisualizerEnabled: Boolean = true,
    isVisualizerVisible: Boolean = true,
    modifier: Modifier = Modifier
) {
    if (title == null) return

    val shape = RoundedCornerShape(14.dp)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val swipeThresholdPx = with(density) { 60.dp.toPx() }

    // Card background: blend user surface with artwork tint or fallback to cardSurface
    val cardBg = surfaceTint ?: ArcluneTheme.colors.cardSurface

    var dragOffsetX by remember { mutableFloatStateOf(0f) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (dragOffsetX < -swipeThresholdPx) {
                            ArcluneHaptics.tick(haptic)
                            onSwipeNext()
                        } else if (dragOffsetX > swipeThresholdPx) {
                            ArcluneHaptics.tick(haptic)
                            onSwipePrevious()
                        }
                        dragOffsetX = 0f
                    },
                    onDragCancel = { dragOffsetX = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        dragOffsetX += dragAmount
                    }
                )
            },
        shape = shape,
        color = cardBg,
        border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.35f)),
        shadowElevation = 6.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // 1. 42dp Square Album Artwork surrounded by restrained audio-reactive halo
                val artworkShape = RoundedCornerShape(8.dp)
                MiniPlayerArtworkHalo(
                    visualizerStateProvider = visualizerStateProvider,
                    isPlaying = isPlaying,
                    isVisible = isVisualizerVisible,
                    isEnabled = isVisualizerEnabled,
                    accentColor = progressFillColor,
                    cornerRadius = 8.dp,
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        ArcluneArtwork(
                            artworkUri = artworkUri,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .playerSharedArtwork(
                                    songId = songId,
                                    shape = artworkShape
                                ),
                            shape = artworkShape,
                            variant = ArtworkVariant.STANDARD
                        )
                        if (isLoading && !isPlaying) {
                            val reducedMotion = ArcluneTheme.isReducedMotion
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp))
                            ) {
                                if (reducedMotion) {
                                    androidx.compose.material3.LinearProgressIndicator(
                                        progress = { 0.4f },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(2.5.dp),
                                        color = progressFillColor,
                                        trackColor = Color.Black.copy(alpha = 0.35f)
                                    )
                                } else {
                                    androidx.compose.material3.LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(2.5.dp),
                                        color = progressFillColor,
                                        trackColor = Color.Black.copy(alpha = 0.35f)
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Metadata Column (Title & Artist — full available horizontal width)
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (!artist.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = artist,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                            color = ArcluneTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                val playPauseInteractionSource = remember { MutableInteractionSource() }

                // 3. Compact 3-Button Controls Row: [Previous] (( Play/Pause )) [Next]
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    val isAero = ArcluneTheme.config.variant == ArcluneThemeVariant.AERO
                    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
                    val secondaryBtnShape = RoundedCornerShape(8.dp)
                    val secondaryBtnBg = if (isSketch) ArcluneTheme.colors.secondaryBg else Color.White.copy(alpha = 0.08f)

                    // Previous
                    Surface(
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onSkipPreviousClick()
                        },
                        shape = secondaryBtnShape,
                        color = secondaryBtnBg,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.SkipPrevious,
                                contentDescription = "Previous track",
                                tint = ArcluneTheme.colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Primary Play / Pause Action — Soft Rounded Rectangle
                    val playPauseBg = when {
                        isAero -> com.arclune.ui.theme.AeroAqua
                        isSketch -> ArcluneTheme.colors.elevatedSurface
                        else -> Color.White
                    }
                    val playPauseTint = when {
                        isAero -> Color.White
                        isSketch -> ArcluneTheme.colors.ink.takeIf { it != Color.Unspecified } ?: ArcluneTheme.colors.textPrimary
                        else -> Color.Black
                    }

                    val isReducedMotion = ArcluneTheme.isReducedMotion
                    Surface(
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onPlayPauseClick()
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = playPauseBg,
                        border = if (isSketch) BorderStroke(1.dp, ArcluneTheme.colors.borderStrong) else null,
                        modifier = Modifier
                            .size(38.dp)
                            .arclunePress(interactionSource = playPauseInteractionSource, pressedScale = 0.94f)
                    ) {
                        AnimatedContent(
                            targetState = isPlaying,
                            transitionSpec = {
                                if (isReducedMotion) {
                                    fadeIn(animationSpec = tween(0)) togetherWith fadeOut(animationSpec = tween(0))
                                } else {
                                    (fadeIn(animationSpec = tween(180)) + scaleIn(initialScale = 0.72f, animationSpec = tween(180)))
                                        .togetherWith(fadeOut(animationSpec = tween(140)) + scaleOut(targetScale = 0.72f, animationSpec = tween(140)))
                                }
                            },
                            label = "miniPlayerPlayPauseMorph"
                        ) { playing ->
                            Icon(
                                imageVector = if (playing) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                                contentDescription = if (playing) "Pause" else "Play",
                                tint = playPauseTint,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(22.dp)
                            )
                        }
                    }

                    // Next
                    Surface(
                        onClick = {
                            ArcluneHaptics.click(haptic)
                            onSkipNextClick()
                        },
                        shape = secondaryBtnShape,
                        color = secondaryBtnBg,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.SkipNext,
                                contentDescription = "Next track",
                                tint = ArcluneTheme.colors.textPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // 4. Interactive Scrubber anchored along the bottom edge
            InteractiveMiniPlayerProgressBar(
                progressProvider = progressProvider,
                durationMs = durationMs,
                songId = songId,
                isPlaying = isPlaying,
                onSeekTo = onSeekTo,
                fillColor = progressFillColor,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

/**
 * Interactive Seek Scrubber along the bottom of the Mini-Player.
 *
 * Features:
 * 1. 16dp touch target for reliable touch interaction.
 * 2. Visual 2dp progress line expanding to 4dp during drag.
 * 3. Subtle glowing thumb indicator revealed during scrubbing.
 * 4. Tap-to-seek and drag-to-seek.
 * 5. Strict gesture isolation via pointer consumption to prevent accidental sheet expansion.
 */
@Composable
private fun InteractiveMiniPlayerProgressBar(
    progressProvider: () -> Float,
    durationMs: Long = 0L,
    songId: String? = null,
    isPlaying: Boolean = false,
    onSeekTo: (Long) -> Unit = {},
    fillColor: Color = Color.White,
    modifier: Modifier = Modifier
) {
    val trackColor = ArcluneTheme.colors.border.copy(alpha = 0.25f)
    val haptic = LocalHapticFeedback.current
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    val seekReconciler = remember { SeekPositionReconciler() }
    var syncedProgress by remember { mutableFloatStateOf(progressProvider().coerceIn(0f, 1f)) }

    val currentOnSeekTo by rememberUpdatedState(onSeekTo)
    val currentDurationMs by rememberUpdatedState(durationMs)
    val currentSongId by rememberUpdatedState(songId)

    LaunchedEffect(songId) {
        seekReconciler.clear()
        syncedProgress = progressProvider().coerceIn(0f, 1f)
    }

    LaunchedEffect(songId, durationMs, isPlaying) {
        val syncNow = {
            val rawFrac = progressProvider().coerceIn(0f, 1f)
            val dur = currentDurationMs
            val nextFrac = if (dur > 0L && seekReconciler.hasPendingSeek) {
                val resolvedMs = seekReconciler.resolvePosition(
                    reportedPositionMs = (rawFrac * dur).toLong(),
                    songId = currentSongId
                )
                (resolvedMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
            } else {
                rawFrac
            }
            if (syncedProgress != nextFrac) {
                syncedProgress = nextFrac
            }
        }
        syncNow()
        if (!isPlaying) return@LaunchedEffect
        while (isActive) {
            delay(50L)
            syncNow()
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(7.dp)
            .pointerInput(currentDurationMs) {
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

                    val targetMs = if (currentDurationMs > 0L) {
                        (dragFraction * currentDurationMs).toLong().coerceIn(0L, currentDurationMs)
                    } else 0L
                    if (currentDurationMs > 0L) {
                        val preSeekMs = (syncedProgress * currentDurationMs).toLong().coerceIn(0L, currentDurationMs)
                        seekReconciler.beginSeek(targetMs, preSeekMs, currentSongId)
                    }
                    syncedProgress = dragFraction
                    isDragging = false
                    currentOnSeekTo(targetMs)
                    ArcluneHaptics.click(haptic)
                }
            },
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
        ) {
            val fraction = (if (isDragging) dragFraction else syncedProgress).coerceIn(0f, 1f)
            val centerY = size.height - 2.dp.toPx()
            val lineHeight = if (isDragging) 4.dp.toPx() else 2.5.dp.toPx()

            // Inactive background line
            drawRect(
                color = trackColor,
                topLeft = Offset(0f, centerY - lineHeight / 2f),
                size = Size(size.width, lineHeight)
            )

            // Active progress line
            if (fraction > 0f) {
                drawRect(
                    color = fillColor,
                    topLeft = Offset(0f, centerY - lineHeight / 2f),
                    size = Size(size.width * fraction, lineHeight)
                )
            }

            // Scrubbing thumb & halo feedback
            if (isDragging) {
                val thumbX = size.width * fraction
                drawCircle(
                    color = fillColor.copy(alpha = 0.35f),
                    radius = 8.dp.toPx(),
                    center = Offset(thumbX, centerY)
                )
                drawCircle(
                    color = fillColor,
                    radius = 4.5.dp.toPx(),
                    center = Offset(thumbX, centerY)
                )
            }
        }
    }
}
