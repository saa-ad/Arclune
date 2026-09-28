package com.arclune.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArtworkVariant

@Composable
fun MiniPlayer(
    title: String? = null,
    artist: String? = null,
    artworkUri: Uri? = null,
    isPlaying: Boolean = false,
    onPlayPauseClick: () -> Unit = {},
    onSkipNextClick: () -> Unit = {},
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (title == null) return

    val isMidnight = ArcluneTheme.config.variant == ArcluneThemeVariant.MIDNIGHT
    val isCrimson = ArcluneTheme.config.variant == ArcluneThemeVariant.CRIMSON

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(ArcluneTheme.dimensions.miniPlayerHeight)
            .clickable(onClick = onClick),
        color = ArcluneTheme.colors.elevatedSurface,
        shape = RoundedCornerShape(
            topStart = ArcluneTheme.cornerRadius.large,
            topEnd = ArcluneTheme.cornerRadius.large
        ),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            ArcluneTheme.colors.border.copy(alpha = 0.5f)
        ),
        shadowElevation = 8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArcluneTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.medium)
        ) {
            ArcluneArtwork(
                artworkUri = artworkUri,
                contentDescription = "$title artwork",
                modifier = Modifier.size(ArcluneTheme.dimensions.artworkThumbnailSmall),
                variant = ArtworkVariant.STANDARD
            )

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = ArcluneTheme.colors.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                if (!artist.isNullOrBlank()) {
                    Text(
                        text = artist,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            IconButton(onClick = onPlayPauseClick) {
                Icon(
                    imageVector = if (isPlaying) Icons.Outlined.Pause else Icons.Outlined.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(onClick = onSkipNextClick) {
                Icon(
                    imageVector = Icons.Outlined.SkipNext,
                    contentDescription = "Skip Next",
                    tint = ArcluneTheme.colors.textSecondary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}