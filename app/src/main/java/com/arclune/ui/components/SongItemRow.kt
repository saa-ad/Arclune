package com.arclune.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.arclune.core.util.TimeUtils
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArtworkVariant
import com.arclune.ui.components.ArcluneCard
import com.arclune.ui.components.CardVariant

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
    isMissing: Boolean = false,
    variant: SongRowVariant = SongRowVariant.STANDARD
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val rowShape = if (isSketch) ArcluneTheme.shapes.organicSmall else ArcluneTheme.shapes.small
    val stateText = when {
        isMissing -> "Missing media"
        isPlaying -> "Playing"
        isSelected -> "Selected"
        isDownloaded -> "Downloaded"
        else -> null
    }

    val backgroundColor: androidx.compose.ui.graphics.Color
    val borderModifier: androidx.compose.ui.Modifier
    when {
        isMissing -> {
            backgroundColor = ArcluneTheme.colors.error.copy(alpha = 0.1f)
            borderModifier = Modifier.border(1.dp, ArcluneTheme.colors.error.copy(alpha = 0.5f), rowShape)
        }
        isPlaying -> {
            backgroundColor = ArcluneTheme.colors.accent.copy(alpha = 0.08f)
            borderModifier = Modifier.border(1.5.dp, ArcluneTheme.colors.accent.copy(alpha = 0.6f), rowShape)
        }
        isSelected -> {
            backgroundColor = ArcluneTheme.colors.elevatedSurface.copy(alpha = 0.5f)
            borderModifier = Modifier
        }
        else -> {
            backgroundColor = androidx.compose.ui.graphics.Color.Transparent
            borderModifier = Modifier
        }
    }

    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(onClick = onClick, onLongClick = onLongClick)
    } else {
        Modifier.clickable(onClick = onClick)
    }

    val artworkSize = when (variant) {
        SongRowVariant.STANDARD -> ArcluneTheme.dimensions.artworkThumbnailSmall
        SongRowVariant.COMPACT -> 40.dp
        SongRowVariant.DETAIL -> ArcluneTheme.dimensions.artworkThumbnailMedium
    }

    val horizontalPadding = ArcluneTheme.spacing.medium
    val verticalPadding = ArcluneTheme.spacing.small

    val content = @Composable {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(color = backgroundColor, shape = rowShape)
                .then(borderModifier)
                .then(clickModifier)
                .semantics { if (stateText != null) stateDescription = stateText }
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.medium)
        ) {
            // Artwork
            ArcluneArtwork(
                artworkUri = song.artworkUri,
                contentDescription = "${song.title} artwork",
                modifier = Modifier.size(artworkSize),
                variant = when (variant) {
                    SongRowVariant.STANDARD -> ArtworkVariant.STANDARD
                    SongRowVariant.COMPACT -> ArtworkVariant.STANDARD
                    SongRowVariant.DETAIL -> ArtworkVariant.CAROUSEL
                }
            )

            // Text content
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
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

                // Source badge for discover items
                if (song.source == SongSource.PREVIEW) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Surface(
                        shape = ArcluneTheme.shapes.pill,
                        color = ArcluneTheme.colors.accent.copy(alpha = 0.12f),
                        border = androidx.compose.foundation.BorderStroke(0.5.dp, ArcluneTheme.colors.accent.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = "PREVIEW",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                            color = ArcluneTheme.colors.accent,
                            letterSpacing = 0.8.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }

            // Duration
            if (song.durationMs > 0) {
                Text(
                    text = TimeUtils.formatDuration(song.durationMs),
                    style = MaterialTheme.typography.labelSmall,
                    color = ArcluneTheme.colors.textMuted
                )
            }

            // Favorite button
            if (showFavorite && onFavoriteToggle != null) {
                IconButton(
                    onClick = onFavoriteToggle,
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = if (isFavorite) "Unfavorite ${song.title}" else "Favorite ${song.title}" }
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                        contentDescription = null,
                        tint = if (isFavorite) ArcluneTheme.colors.accent else ArcluneTheme.colors.textMuted
                    )
                }
            }

            // Remove button
            if (showRemove && onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .size(36.dp)
                        .semantics { contentDescription = "Remove ${song.title} from playlist" }
                ) {
                    Icon(imageVector = Icons.Outlined.Close, contentDescription = null, tint = ArcluneTheme.colors.textMuted)
                }
            }
        }
    }

    if (isSketch && variant == SongRowVariant.STANDARD) {
        ArcluneCard(variant = CardVariant.PAPER, onClick = onClick, content = content)
    } else {
        content()
    }
}

enum class SongRowVariant { STANDARD, COMPACT, DETAIL }