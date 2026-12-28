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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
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
    showAdd: Boolean = false,
    onAdd: (() -> Unit)? = null,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    isDownloaded: Boolean = false,
    isMissing: Boolean = false,
    variant: SongRowVariant = SongRowVariant.STANDARD,
    onMoreClick: (() -> Unit)? = null,
    recommendationBadge: String? = null,
    recommendationReason: String? = null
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

    val treatment = resolveSongRowTreatment(
        isSketch = isSketch,
        isPlaying = isPlaying,
        isSelected = isSelected,
        isMissing = isMissing,
        accent = ArcluneTheme.colors.accent,
        elevatedSurface = ArcluneTheme.colors.elevatedSurface,
        error = ArcluneTheme.colors.error,
        inkLine = ArcluneTheme.colors.textMuted
    )
    val backgroundColor: androidx.compose.ui.graphics.Color = treatment.backgroundColor
    val borderModifier: androidx.compose.ui.Modifier =
        if (treatment.borderColor != null) {
            Modifier.border(treatment.borderWidth, treatment.borderColor, rowShape)
        } else {
            Modifier
        }

    val rowInteractionSource = remember { MutableInteractionSource() }
    val clickModifier = if (onLongClick != null) {
        Modifier.combinedClickable(
            interactionSource = rowInteractionSource,
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
    } else {
        Modifier.clickable(
            interactionSource = rowInteractionSource,
            indication = null,
            onClick = onClick
        )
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
                .crimsonPress(interactionSource = rowInteractionSource, pressedScale = 0.985f)
                .background(color = backgroundColor, shape = rowShape)
                .then(borderModifier)
                .then(clickModifier)
                .semantics { if (stateText != null) stateDescription = stateText }
                .padding(horizontal = horizontalPadding, vertical = verticalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ArcluneTheme.spacing.medium)
        ) {
            // Artwork (decorative within row; TalkBack reads row text)
            ArcluneArtwork(
                artworkUri = song.artworkUri,
                contentDescription = null,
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

                // Source badge for discover items or recommendation confidence
                if (song.source == SongSource.PREVIEW || recommendationBadge != null || !recommendationReason.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (song.source == SongSource.PREVIEW) {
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
                        if (recommendationBadge != null) {
                            val isHigh = recommendationBadge == "HIGH"
                            val badgeColor = if (isHigh) ArcluneTheme.colors.accent else ArcluneTheme.colors.textSecondary
                            Surface(
                                shape = ArcluneTheme.shapes.pill,
                                color = badgeColor.copy(alpha = if (isHigh) 0.12f else 0.08f),
                                border = androidx.compose.foundation.BorderStroke(0.5.dp, badgeColor.copy(alpha = 0.35f))
                            ) {
                                Text(
                                    text = recommendationBadge,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 8.sp),
                                    color = badgeColor,
                                    letterSpacing = 0.8.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                )
                            }
                        }
                        if (!recommendationReason.isNullOrBlank()) {
                            Text(
                                text = recommendationReason.removePrefix("(").removeSuffix(")"),
                                style = MaterialTheme.typography.labelSmall,
                                color = ArcluneTheme.colors.textMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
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

            // Favorite button (P5-002: Animated Favorite with Spring Bounce & Haptics)
            if (showFavorite && onFavoriteToggle != null) {
                CrimsonFavoriteButton(
                    isFavorite = isFavorite,
                    onToggle = onFavoriteToggle,
                    contentDescription = if (isFavorite) "Unfavorite ${song.title}" else "Favorite ${song.title}"
                )
            }

            // Remove button (guaranteed 48dp minimum touch bounds)
            if (showRemove && onRemove != null) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = "Remove ${song.title} from playlist" }
                ) {
                    Icon(imageVector = Icons.Outlined.Close, contentDescription = null, tint = ArcluneTheme.colors.textMuted)
                }
            }

            // Add button for recommendations
            if (showAdd && onAdd != null) {
                IconButton(
                    onClick = onAdd,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = "Add ${song.title} to playlist" }
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, tint = ArcluneTheme.colors.accent)
                }
            }

            if (onMoreClick != null) {
                IconButton(
                    onClick = onMoreClick,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .semantics { contentDescription = "More options for ${song.title}" }
                ) {
                    Icon(
                        imageVector = Icons.Outlined.MoreVert,
                        contentDescription = null,
                        tint = ArcluneTheme.colors.textMuted
                    )
                }
            }
        }
    }

    if (isSketch && variant == SongRowVariant.STANDARD) {
        // Sketch rows render directly on the continuous paper background.
        // A per-row paper card here would clip the texture into rounded
        // rectangles and stack click handling; selection state is carried
        // by the line-art border treatment above instead.
        content()
    } else {
        content()
    }
}

/**
 * Selection/highlight treatment for a song row, as pure data so both
 * selected and unselected states are unit-testable.
 *
 * Layering contract (Sketch): paper texture stays continuous underneath —
 * highlight is line-art only (graphite/accent border, transparent fill),
 * never a filled rounded surface that would cut a hole in the paper.
 * Other themes keep their existing filled washes.
 */
internal data class SongRowTreatment(
    val backgroundColor: androidx.compose.ui.graphics.Color,
    val borderColor: androidx.compose.ui.graphics.Color?,
    val borderWidth: androidx.compose.ui.unit.Dp
)

internal fun resolveSongRowTreatment(
    isSketch: Boolean,
    isPlaying: Boolean,
    isSelected: Boolean,
    isMissing: Boolean,
    accent: androidx.compose.ui.graphics.Color,
    elevatedSurface: androidx.compose.ui.graphics.Color,
    error: androidx.compose.ui.graphics.Color,
    inkLine: androidx.compose.ui.graphics.Color
): SongRowTreatment {
    val transparent = androidx.compose.ui.graphics.Color.Transparent
    return when {
        isMissing -> SongRowTreatment(
            backgroundColor = if (isSketch) transparent else error.copy(alpha = 0.1f),
            borderColor = error.copy(alpha = 0.5f),
            borderWidth = 1.dp
        )
        isPlaying -> SongRowTreatment(
            backgroundColor = if (isSketch) transparent else accent.copy(alpha = 0.08f),
            borderColor = accent.copy(alpha = 0.6f),
            borderWidth = 1.5.dp
        )
        isSelected -> SongRowTreatment(
            backgroundColor = if (isSketch) transparent else elevatedSurface.copy(alpha = 0.5f),
            borderColor = if (isSketch) inkLine.copy(alpha = 0.5f) else null,
            borderWidth = 1.dp
        )
        else -> SongRowTreatment(
            backgroundColor = transparent,
            borderColor = null,
            borderWidth = 0.dp
        )
    }
}

enum class SongRowVariant { STANDARD, COMPACT, DETAIL }