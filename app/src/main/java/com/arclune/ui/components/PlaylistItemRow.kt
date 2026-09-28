package com.arclune.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.domain.model.Playlist
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.components.ArcluneCard
import com.arclune.ui.components.CardVariant
import com.arclune.ui.components.ArcluneArtwork
import com.arclune.ui.components.ArtworkVariant
import java.io.File

@Composable
fun PlaylistItemRow(
    playlist: Playlist,
    onClick: () -> Unit = {},
    modifier: Modifier = Modifier,
    variant: PlaylistRowVariant = PlaylistRowVariant.LIST
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    @Composable
    fun Content() {
        when (variant) {
            PlaylistRowVariant.LIST -> {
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
                            .size(ArcluneTheme.dimensions.artworkThumbnailMedium)
                            .clip(ArcluneTheme.shapes.small)
                            .background(ArcluneTheme.colors.secondaryBg),
                        contentAlignment = Alignment.Center
                    ) {
                        val coverPath = playlist.coverPath
                        if (!coverPath.isNullOrBlank() && File(coverPath).exists()) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(File(coverPath))
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "${playlist.name} cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(ArcluneTheme.dimensions.iconMedium))
                                }
                            )
                        } else {
                            Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(ArcluneTheme.dimensions.iconMedium))
                        }
                    }

                    Spacer(modifier = Modifier.width(ArcluneTheme.spacing.medium))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = playlist.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = ArcluneTheme.colors.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        val countText = if (playlist.songCount == 1) "1 track" else "${playlist.songCount} tracks"
                        Text(
                            text = countText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = ArcluneTheme.colors.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            PlaylistRowVariant.GRID -> {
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
                            .clip(ArcluneTheme.shapes.medium)
                            .background(ArcluneTheme.colors.secondaryBg),
                        contentAlignment = Alignment.Center
                    ) {
                        val coverPath = playlist.coverPath
                        if (!coverPath.isNullOrBlank() && File(coverPath).exists()) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(File(coverPath))
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "${playlist.name} cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(ArcluneTheme.dimensions.iconHero))
                                }
                            )
                        } else {
                            Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(ArcluneTheme.dimensions.iconHero))
                        }
                    }
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    val countText = if (playlist.songCount == 1) "1 track" else "${playlist.songCount} tracks"
                    Text(
                        text = countText,
                        style = MaterialTheme.typography.labelSmall,
                        color = ArcluneTheme.colors.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
            PlaylistRowVariant.CAROUSEL -> {
                Column(
                    modifier = Modifier
                        .width(ArcluneTheme.dimensions.artworkCarouselItem)
                        .clickable(onClick = onClick)
                ) {
                    Box(
                        modifier = Modifier
                            .size(ArcluneTheme.dimensions.artworkCarouselItem)
                            .clip(ArcluneTheme.shapes.medium)
                            .background(ArcluneTheme.colors.secondaryBg),
                        contentAlignment = Alignment.Center
                    ) {
                        val coverPath = playlist.coverPath
                        if (!coverPath.isNullOrBlank() && File(coverPath).exists()) {
                            SubcomposeAsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(File(coverPath))
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "${playlist.name} cover",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                                error = {
                                    Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(ArcluneTheme.dimensions.iconHero))
                                }
                            )
                        } else {
                            Icon(Icons.Outlined.QueueMusic, contentDescription = null, tint = ArcluneTheme.colors.deepTwilight, modifier = Modifier.size(ArcluneTheme.dimensions.iconHero))
                        }
                    }
                    Spacer(modifier = Modifier.height(ArcluneTheme.spacing.extraSmall))
                    Text(
                        text = playlist.name,
                        style = MaterialTheme.typography.bodyMedium,
                        color = ArcluneTheme.colors.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    val countText = if (playlist.songCount == 1) "1 track" else "${playlist.songCount} tracks"
                    Text(
                        text = countText,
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

    if (isSketch) {
        ArcluneCard(
            variant = if (variant == PlaylistRowVariant.LIST) CardVariant.TORN_PAPER else CardVariant.PAPER,
            onClick = onClick
        ) {
            Content()
        }
    } else {
        Content()
    }
}

enum class PlaylistRowVariant { LIST, GRID, CAROUSEL }