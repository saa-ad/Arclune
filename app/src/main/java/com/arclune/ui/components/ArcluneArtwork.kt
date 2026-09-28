package com.arclune.ui.components

import android.net.Uri
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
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
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchStroke

@Composable
fun ArcluneArtwork(
    artworkUri: Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = ArcluneTheme.shapes.small,
    iconSize: Dp = ArcluneTheme.dimensions.iconMedium,
    targetSize: Int? = 240,
    variant: ArtworkVariant = ArtworkVariant.STANDARD
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val effectiveShape: Shape = when {
        variant == ArtworkVariant.PLAYER_LARGE -> RoundedCornerShape(24.dp)
        variant == ArtworkVariant.CAROUSEL -> ArcluneTheme.shapes.medium
        variant == ArtworkVariant.SKETCH_TORN -> ArcluneTheme.shapes.tornPaper
        else -> shape
    }

    val baseModifier = modifier.clip(effectiveShape)

    if (artworkUri != null) {
        SubcomposeAsyncImage(
            model = ImageRequest.Builder(LocalContext.current)
                .data(artworkUri)
                .crossfade(200)
                .apply {
                    if (targetSize != null) {
                        size(targetSize)
                    }
                }
                .build(),
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = baseModifier
                .then(
                    if (isSketch && variant != ArtworkVariant.PLAYER_LARGE)
                        SketchStroke(color = ArcluneTheme.colors.ink.copy(alpha = 0.6f))
                    else Modifier
                ),
            loading = {
                ArtworkFallback(modifier = Modifier.matchParentSize(), shape = effectiveShape, iconSize = iconSize, variant = variant)
            },
            error = {
                ArtworkFallback(modifier = Modifier.matchParentSize(), shape = effectiveShape, iconSize = iconSize, variant = variant)
            }
        )
    } else {
        ArtworkFallback(modifier = baseModifier, shape = effectiveShape, iconSize = iconSize, variant = variant)
    }
}

@Composable
fun ArtworkFallback(
    modifier: Modifier = Modifier,
    shape: Shape = ArcluneTheme.shapes.small,
    iconSize: Dp = 24.dp,
    variant: ArtworkVariant = ArtworkVariant.STANDARD
) {
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
    val bgColor = when (variant) {
        ArtworkVariant.PLAYER_LARGE -> ArcluneTheme.colors.deep.copy(alpha = 0.3f)
        ArtworkVariant.SKETCH_TORN -> ArcluneTheme.colors.secondaryBg
        else -> ArcluneTheme.colors.secondaryBg
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bgColor)
            .then(
                if (isSketch && variant != ArtworkVariant.PLAYER_LARGE)
                    SketchStroke(color = ArcluneTheme.colors.ink.copy(alpha = 0.4f))
                else Modifier
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.MusicNote,
            contentDescription = null,
            tint = ArcluneTheme.colors.deepTwilight.copy(alpha = 0.7f),
            modifier = Modifier.size(iconSize)
        )
    }
}

enum class ArtworkVariant {
    STANDARD,
    PLAYER_LARGE,
    CAROUSEL,
    SKETCH_TORN
}

// Specialized artwork for player screen with atmospheric treatment
@Composable
fun PlayerArtwork(
    artworkUri: Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false
) {
    val animatedScale = animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.96f,
        animationSpec = if (ArcluneTheme.isReducedMotion)
            tween(0)
        else
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessLow
            ),
        label = "playerArtworkScale"
    )

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = animatedScale.value
                scaleY = animatedScale.value
                shadowElevation = 28.dp.toPx()
                shape = RoundedCornerShape(24.dp)
                clip = true
            }
    ) {
        ArcluneArtwork(
            artworkUri = artworkUri,
            contentDescription = contentDescription,
            modifier = Modifier
                .fillMaxSize()
                .border(
                    androidx.compose.foundation.BorderStroke(
                        1.5.dp,
                        ArcluneTheme.colors.border.copy(alpha = 0.6f)
                    ),
                    shape = RoundedCornerShape(24.dp)
                ),
            shape = RoundedCornerShape(24.dp),
            iconSize = 80.dp,
            targetSize = 1024,
            variant = ArtworkVariant.PLAYER_LARGE
        )
    }
}

// Carousel artwork for horizontal scrolling
@Composable
fun CarouselArtwork(
    artworkUri: Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val clickableModifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier

    ArcluneArtwork(
        artworkUri = artworkUri,
        contentDescription = contentDescription,
        modifier = clickableModifier
            .size(ArcluneTheme.dimensions.artworkCarouselItem)
            .graphicsLayer {
                shadowElevation = 8.dp.toPx()
            },
        shape = ArcluneTheme.shapes.medium,
        iconSize = 40.dp,
        targetSize = 400,
        variant = ArtworkVariant.CAROUSEL
    )
}

// Sketch-style torn paper artwork
@Composable
fun TornPaperArtwork(
    artworkUri: Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val clickableModifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier

    Box(
        modifier = clickableModifier
            .clip(ArcluneTheme.shapes.tornPaper)
            .background(ArcluneTheme.colors.elevatedSurface)
            .padding(4.dp) // Inner padding for torn effect
    ) {
        ArcluneArtwork(
            artworkUri = artworkUri,
            contentDescription = contentDescription,
            modifier = Modifier
                .fillMaxSize()
                .clip(ArcluneTheme.shapes.tornPaper),
            shape = ArcluneTheme.shapes.tornPaper,
            iconSize = 36.dp,
            targetSize = 300,
            variant = ArtworkVariant.SKETCH_TORN
        )
    }
}