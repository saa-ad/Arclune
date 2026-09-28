package com.arclune.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Song
import com.arclune.ui.theme.ArcluneTheme

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongItemRow(
    song: Song,
    onClick: () -> Unit = {},
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    showFavorite: Boolean = false,
    isFavorite: Boolean = false,
    onFavoriteToggle: (() -> Unit)? = null,
    showRemove: Boolean = false,
    onRemove: (() -> Unit)? = null,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    isDownloaded: Boolean = false,
    isMissing: Boolean = false
) {
    val rowShape = RoundedCornerShape(ArcluneTheme.cornerRadius.small)
    val stateText = when {
        isMissing -> "Missing media"
        isPlaying -> "Playing"
        isSelected -> "Selected"
        isDownloaded -> "Downloaded"
        else -> null
    }
    val backgroundColor = when {
        isMissing -> ArcluneTheme.colors.error.copy(alpha = 0.12f)
        isPlaying -> ArcluneTheme.colors.accent.copy(alpha = 0.12f)
        isSelected -> ArcluneTheme.colors.elevatedSurface
        else -> androidx.compose.ui.graphics.Color.Transparent
    }
    val borderModifier = if (isPlaying) {
        Modifier.border(1.dp, ArcluneTheme.colors.accent.copy(alpha = 0.45f), rowShape)
    } else if (isMissing) {
        Modifier.border(1.dp, ArcluneTheme.colors.error.copy(alpha = 0.45f), rowShape)
    } else {
        Modifier
    }
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
    } else {
        Modifier.clickable(onClick = onClick)
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color = backgroundColor, shape = rowShape)
            .then(borderModifier)
            .then(clickModifier)
            .semantics {
                if (stateText != null) stateDescription = stateText
            }
            .padding(
                horizontal = ArcluneTheme.spacing.medium,
                vertical = ArcluneTheme.spacing.small
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ArcluneArtwork(
            artworkUri = song.artworkUri,
            contentDescription = "${song.title} artwork",
            modifier = Modifier.size(ArcluneTheme.dimensions.artworkThumbnailSmall)
        )

        Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                color = ArcluneTheme.colors.textPrimary,
                fontWeight = if (isPlaying) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            val subtitle = if (song.album.isNotBlank() && song.album != "Unknown Album") {
                "${song.artist} • ${song.album}"
            } else {
                song.artist
            }

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = ArcluneTheme.colors.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.width(ArcluneTheme.spacing.small))

        if (song.durationMs > 0) {
            Text(
                text = TimeUtils.formatDuration(song.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = ArcluneTheme.colors.textMuted
            )
        }

        if (showFavorite && onFavoriteToggle != null) {
            IconButton(
                onClick = onFavoriteToggle,
                modifier = Modifier.semantics { contentDescription = if (isFavorite) "Unfavorite ${song.title}" else "Favorite ${song.title}" }
            ) {
                Icon(
                    imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                    contentDescription = null,
                    tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted
                )
            }
        }

        if (showRemove && onRemove != null) {
            IconButton(
                onClick = onRemove,
                modifier = Modifier.semantics { contentDescription = "Remove ${song.title} from playlist" }
            ) {
                Icon(imageVector = Icons.Outlined.Close, contentDescription = null, tint = ArcluneTheme.colors.textMuted)
            }
        }
    }
}
