package com.arclune.ui.components

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.ui.theme.ArcluneTheme

/**
 * Authoritative Premium Crimson Mini-Player.
 *
 * Adheres strictly to the single unified design system:
 * - Graphite card surface (#18171A / #201E22) with frosted styling.
 * - Transport controls: Previous, Play/Pause, Next with guaranteed 48dp minimum touch bounds.
 * - Thin bottom progress line (#C2183A).
 * - Upward drag or tap expands into the full-screen player.
 */
@Composable
fun MiniPlayer(
    title: String? = null,
    artist: String? = null,
    artworkUri: Uri? = null,
    isPlaying: Boolean = false,
    progress: Float = 0f,
    progressProvider: () -> Float = { progress },
    onSkipPreviousClick: () -> Unit = {},
    onPlayPauseClick: () -> Unit = {},
    onSkipNextClick: () -> Unit = {},
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (title == null) return

    val shape = RoundedCornerShape(14.dp)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .clip(shape)
            .clickable(onClick = onClick)
            .pointerInput(Unit) {
                // P4-002: Upward drag expands mini-player into full player
                detectVerticalDragGestures { _, dragAmount ->
                    if (dragAmount < -15f) {
                        onClick()
                    }
                }
            },
        shape = shape,
        color = ArcluneTheme.colors.cardSurface,
        border = BorderStroke(1.dp, ArcluneTheme.colors.border.copy(alpha = 0.5f)),
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ArcluneArtwork(
                    artworkUri = artworkUri,
                    contentDescription = null,
                    modifier = Modifier.size(42.dp),
                    shape = RoundedCornerShape(8.dp),
                    variant = ArtworkVariant.STANDARD
                )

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

                val haptic = LocalHapticFeedback.current
                val playPauseInteractionSource = remember { MutableInteractionSource() }

                // Previous Button — guaranteed 48dp touch bounds
                IconButton(
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onSkipPreviousClick()
                    },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipPrevious,
                        contentDescription = "Previous track",
                        tint = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Play / Pause Button — guaranteed 48dp touch bounds with tactile spring feedback
                IconButton(
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onPlayPauseClick()
                    },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .crimsonPress(interactionSource = playPauseInteractionSource, pressedScale = 0.90f)
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = ArcluneTheme.colors.accent,
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Next Button — guaranteed 48dp touch bounds
                IconButton(
                    onClick = {
                        ArcluneHaptics.click(haptic)
                        onSkipNextClick()
                    },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = "Next track",
                        tint = ArcluneTheme.colors.textSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // P4-001: Thin bottom progress indicator line
            MiniPlayerProgressBar(
                progressProvider = progressProvider
            )
        }
    }
}

/**
 * Lightweight canvas-rendered progress bar that redraws strictly during draw phase
 * without triggering parent composition passes.
 */
@Composable
private fun MiniPlayerProgressBar(
    progressProvider: () -> Float,
    modifier: Modifier = Modifier
) {
    val accent = ArcluneTheme.colors.accent
    val trackColor = ArcluneTheme.colors.border.copy(alpha = 0.20f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(2.dp)
    ) {
        val currentProgress = progressProvider().coerceIn(0f, 1f)
        drawRect(color = trackColor)
        if (currentProgress > 0f) {
            drawRect(
                color = accent,
                size = Size(width = size.width * currentProgress, height = size.height)
            )
        }
    }
}
