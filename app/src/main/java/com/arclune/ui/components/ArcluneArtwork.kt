package com.arclune.ui.components

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.arclune.ui.theme.ArcluneTheme

@Composable
fun ArcluneArtwork(
    artworkUri: Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ArcluneTheme.cornerRadius.small),
    iconSize: Dp = ArcluneTheme.dimensions.iconMedium,
    targetSize: Int? = 240
) {
    if (artworkUri != null) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(artworkUri)
                .crossfade(150)
                .apply {
                    if (targetSize != null) {
                        size(targetSize)
                    }
                }
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(shape),
            loading = {
                ArtworkFallback(modifier = Modifier.matchParentSize(), shape = shape, iconSize = iconSize)
            },
            error = {
                ArtworkFallback(modifier = Modifier.matchParentSize(), shape = shape, iconSize = iconSize)
            }
        )
    } else {
        ArtworkFallback(modifier = modifier, shape = shape, iconSize = iconSize)
    }
}

@Composable
fun ArtworkFallback(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(ArcluneTheme.cornerRadius.small),
    iconSize: Dp = 24.dp
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(ArcluneTheme.colors.secondaryBg),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = ArcluneTheme.colors.deepTwilight,
            modifier = Modifier.size(iconSize)
        )
    }
}
