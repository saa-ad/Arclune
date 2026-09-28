package com.arclune.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.arclune.domain.model.Artist
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.components.ArcluneCard
import com.arclune.ui.components.CardVariant
import androidx.compose.ui.unit.dp

@Composable
fun ArtistItemRow(
    artist: Artist,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    variant: ArtistRowVariant = ArtistRowVariant.LIST
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    @Composable
    fun Content() {
        when (variant) {
            ArtistRowVariant.LIST -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onClick)
                        .padding(
                            horizontal = ArcluneTheme.spacing.medium,
                            vertical = ArcluneTheme.spacing.small
                        ),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(ArcluneTheme.dimensions.artworkThumbnailSmall)
                            .clip(if (isSketch) ArcluneTheme.shapes.organicSmall else CircleShape)
                            .background(ArcluneTheme.colors.secondaryBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(ArcluneTheme.dimensions.iconSmall)
                        )
                    }

                    Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = artist.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = ArcluneTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        val tracksText = if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks"
                        val albumsText = if (artist.albumCount == 1) "1 album" else "${artist.albumCount} albums"

                        Text(
                            text = "$tracksText • $albumsText",
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            ArtistRowVariant.GRID -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onClick)
                        .padding(ArcluneTheme.spacing.small)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(if (isSketch) ArcluneTheme.shapes.organicMedium else CircleShape)
                            .background(ArcluneTheme.colors.secondaryBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(ArcluneTheme.dimensions.iconHero)
                        )
                    }
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    val tracksText = if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks"
                    Text(
                        text = tracksText,
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
            ArtistRowVariant.CAROUSEL -> {
                Column(
                    modifier = Modifier
                        .width(140.dp)
                        .clickable(onClick = onClick)
                ) {
                    Box(
                        modifier = Modifier
                            .size(140.dp)
                            .clip(if (isSketch) ArcluneTheme.shapes.organicMedium else CircleShape)
                            .background(ArcluneTheme.colors.secondaryBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = null,
                            tint = ArcluneTheme.colors.accent,
                            modifier = Modifier.size(56.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                    Text(
                        text = artist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    val tracksText = if (artist.songCount == 1) "1 track" else "${artist.songCount} tracks"
                    Text(
                        text = tracksText,
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }

    if (isSketch && variant == ArtistRowVariant.LIST) {
        ArcluneCard(variant = CardVariant.PAPER, onClick = onClick) {
            Content()
        }
    } else {
        Content()
    }
}

enum class ArtistRowVariant { LIST, GRID, CAROUSEL }