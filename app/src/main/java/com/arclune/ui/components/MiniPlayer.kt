package com.arclune.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun MiniPlayer(
    title: String? = null,
    artist: String? = null,
    isPlaying: Boolean = false,
    onPlayPauseClick: () -> Unit = {},
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    if (title == null) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(ArcluneTheme.dimensions.miniPlayerHeight)
            .clickable(onClick = onClick),
        color = ArcluneTheme.colors.elevatedSurface,
        shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ArcluneTheme.spacing.medium),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                modifier = Modifier
                    .size(ArcluneTheme.dimensions.artworkThumbnailSmall)
                    .clip(RoundedCornerShape(ArcluneTheme.cornerRadius.small)),
                color = ArcluneTheme.colors.secondaryBg
            ) {
                Icon(
                    imageVector = Icons.Outlined.MusicNote,
                    contentDescription = null,
                    tint = ArcluneTheme.colors.accent,
                    modifier = Modifier.padding(10.dp)
                )
            }

            Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = ArcluneTheme.colors.textPrimary,
                modifier = Modifier.weight(1f)
            )

            IconButton(onClick = onPlayPauseClick) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = ArcluneTheme.colors.textPrimary
                )
            }
        }
    }
}
