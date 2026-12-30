package com.arclune.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arclune.domain.playback.PlaybackResolutionState
import com.arclune.ui.theme.ArcluneTheme

/**
 * Lightweight, non-blocking status bar for Search-to-Full-Playback resolution.
 * Displays user-friendly progress, retry actions, and an explicit "Play full song" trigger
 * without ever exposing internal provider logs or interrupting existing audio playback.
 */
@Composable
fun PlaybackResolutionBanner(
    state: PlaybackResolutionState,
    onPlayFullSong: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = !(state is PlaybackResolutionState.Waiting && state.target == null)
    val isReducedMotion = ArcluneTheme.isReducedMotion

    AnimatedVisibility(
        visible = visible,
        enter = if (isReducedMotion) {
            fadeIn(androidx.compose.animation.core.tween(0))
        } else {
            fadeIn(androidx.compose.animation.core.tween(160)) + expandVertically(androidx.compose.animation.core.tween(180))
        },
        exit = if (isReducedMotion) {
            fadeOut(androidx.compose.animation.core.tween(0))
        } else {
            fadeOut(androidx.compose.animation.core.tween(120)) + shrinkVertically(androidx.compose.animation.core.tween(140))
        },
        modifier = modifier
    ) {
        val target = state.target ?: return@AnimatedVisibility
        val isAccentBorder = state is PlaybackResolutionState.FullVersionFound ||
            state is PlaybackResolutionState.PlaybackReady

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ArcluneTheme.colors.cardSurface,
            border = BorderStroke(
                width = 1.dp,
                color = if (isAccentBorder) {
                    ArcluneTheme.colors.accent.copy(alpha = 0.55f)
                } else {
                    ArcluneTheme.colors.border
                }
            ),
            shadowElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (state) {
                    is PlaybackResolutionState.Waiting,
                    is PlaybackResolutionState.Searching,
                    is PlaybackResolutionState.MatchingCandidate -> {
                        if (isReducedMotion) {
                            Icon(
                                imageVector = Icons.Outlined.Refresh,
                                contentDescription = "Searching",
                                tint = ArcluneTheme.colors.accent,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = ArcluneTheme.colors.accent
                            )
                        }
                    }
                    is PlaybackResolutionState.FullVersionFound,
                    is PlaybackResolutionState.PlaybackReady -> {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    is PlaybackResolutionState.Retry,
                    is PlaybackResolutionState.NotFound -> {
                        Icon(
                            imageVector = Icons.Outlined.ErrorOutline,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${target.title} • ${target.mainArtist}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = when (state) {
                        is PlaybackResolutionState.Waiting -> "Preparing full-song check..."
                        is PlaybackResolutionState.Searching -> if (state.totalProviders > 0) {
                            "Checking sources (${state.checkedProviders}/${state.totalProviders})..."
                        } else {
                            "Checking available sources..."
                        }
                        is PlaybackResolutionState.MatchingCandidate -> if (state.candidateCount > 0) {
                            "Verifying ${state.candidateCount} matching recording${if (state.candidateCount == 1) "" else "s"}..."
                        } else {
                            "Verifying matching recording..."
                        }
                        is PlaybackResolutionState.FullVersionFound -> "Full version ready"
                        is PlaybackResolutionState.PlaybackReady -> "Playing full version"
                        is PlaybackResolutionState.Retry -> state.message
                        is PlaybackResolutionState.NotFound -> if (state.previewAvailable) {
                            "No full match found. 30s preview available."
                        } else {
                            "No matching full version found."
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    when (state) {
                        is PlaybackResolutionState.FullVersionFound -> {
                            Button(
                                onClick = onPlayFullSong,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ArcluneTheme.colors.accent,
                                    contentColor = androidx.compose.ui.graphics.Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Play full song",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1
                                )
                            }
                        }
                        is PlaybackResolutionState.Retry -> {
                            Button(
                                onClick = onRetry,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ArcluneTheme.colors.secondaryBg,
                                    contentColor = ArcluneTheme.colors.textPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = "Retry",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                            }
                        }
                        else -> Unit
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Dismiss full song status",
                            tint = ArcluneTheme.colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }
}
