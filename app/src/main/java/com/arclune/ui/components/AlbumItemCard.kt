package com.arclune.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.arclune.domain.model.Album
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.components.ArcluneCard
import com.arclune.ui.components.CardVariant
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArtworkVariant

@Composable
fun AlbumItemRow(
    album: Album,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    variant: AlbumRowVariant = AlbumRowVariant.LIST
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    @Composable
    fun Content() {
        when (variant) {
            AlbumRowVariant.LIST -> {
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
                    ArcluneArtwork(
                        artworkUri = album.artworkUri,
                        contentDescription = "${album.title} artwork",
                        modifier = Modifier.size(ArcluneTheme.dimensions.artworkThumbnailMedium),
                        variant = ArtworkVariant.STANDARD
                    )

                    Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = album.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = ArcluneTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = album.artist,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.width(ArcluneTheme.spacing.small))

                    val countText = if (album.songCount == 1) "1 track" else "${album.songCount} tracks"
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textMuted
                    )
                }
            }
            AlbumRowVariant.GRID -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onClick)
                        .padding(ArcluneTheme.spacing.small)
                ) {
                    ArcluneArtwork(
                        artworkUri = album.artworkUri,
                        contentDescription = album.title,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f),
                        variant = ArtworkVariant.CAROUSEL
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = album.artist,
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
            AlbumRowVariant.CAROUSEL -> {
                Column(
                    modifier = Modifier
                        .width(ArcluneTheme.dimensions.artworkCarouselItem)
                        .clickable(onClick = onClick)
                ) {
                    ArcluneArtwork(
                        artworkUri = album.artworkUri,
                        contentDescription = album.title,
                        modifier = Modifier.size(ArcluneTheme.dimensions.artworkCarouselItem),
                        variant = ArtworkVariant.CAROUSEL
                    )
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                    Text(
                        text = album.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = album.artist,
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

    if (isSketch && variant == AlbumRowVariant.LIST) {
        ArcluneCard(variant = CardVariant.PAPER, onClick = onClick) {
            Content()
        }
    } else {
        Content()
    }
}

enum class AlbumRowVariant { LIST, GRID, CAROUSEL }