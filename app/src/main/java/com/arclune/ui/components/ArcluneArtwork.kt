package com.arclune.ui.components

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.arclune.ui.theme.SketchPlayerHeroFrame
import com.arclune.ui.theme.SketchStroke

/** Standard mini-player and list item thumbnail size in pixels. */
const val ARTWORK_THUMBNAIL_SIZE_PX: Int = 240

/** Standard atmospheric background artwork target size in pixels. */
const val ARTWORK_BACKGROUND_SIZE_PX: Int = 480

/** Dedicated Coverflow visual roulette carousel target size in pixels (512x512). */
const val ARTWORK_CAROUSEL_SIZE_PX: Int = 512

/** Standard full-player hero presentation target size in pixels. */
const val ARTWORK_HERO_SIZE_PX: Int = 1024

/**
 * Computes a deterministic resolution-aware memory cache key for artwork.
 * Prevents low-resolution thumbnail requests (e.g. 240px) from colliding with
 * or satisfying high-resolution hero requests (e.g. 1024px) in Coil's MemoryCache.
 */
fun artworkMemoryCacheKey(artworkUri: Uri, targetSize: Int?): String {
    return if (targetSize != null) {
        "${artworkUri}_size_${targetSize}"
    } else {
        "${artworkUri}_size_orig"
    }
}

/**
 * Computes the memory cache key of a lower-resolution thumbnail that can serve as an
 * instant placeholder while a high-resolution hero image decodes.
 * Returns null if the request itself is already at or below thumbnail resolution, avoiding
 * redundant or self-referential placeholder lookups.
 */
fun artworkPlaceholderMemoryCacheKey(
    artworkUri: Uri,
    targetSize: Int?,
    fallbackSizeOverride: Int? = null
): String? {
    val candidate = fallbackSizeOverride ?: ARTWORK_THUMBNAIL_SIZE_PX
    return if (targetSize != null && targetSize > candidate) {
        "${artworkUri}_size_$candidate"
    } else {
        null
    }
}

@Composable
fun ArcluneArtwork(
    artworkUri: Uri?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    shape: Shape = ArcluneTheme.shapes.small,
    iconSize: Dp = ArcluneTheme.dimensions.iconMedium,
    targetSize: Int? = ARTWORK_THUMBNAIL_SIZE_PX,
    variant: ArtworkVariant = ArtworkVariant.STANDARD,
    placeholderTargetSize: Int? = null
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
        val context = LocalContext.current
        val isReducedMotion = ArcluneTheme.isReducedMotion
        val request = remember(context, artworkUri, targetSize, placeholderTargetSize, isReducedMotion) {
            val cacheKey = artworkMemoryCacheKey(artworkUri, targetSize)
            val placeholderKey = artworkPlaceholderMemoryCacheKey(artworkUri, targetSize, placeholderTargetSize)
            ImageRequest.Builder(context)
                .data(artworkUri)
                .memoryCacheKey(cacheKey)
                .apply {
                    if (placeholderKey != null) {
                        placeholderMemoryCacheKey(placeholderKey)
                    }
                    if (targetSize != null) {
                        size(targetSize)
                    }
                }
                .crossfade(if (isReducedMotion) 0 else 150)
                .build()
        }
        var showFallback by remember(artworkUri, targetSize) { mutableStateOf(true) }

        Box(
            modifier = baseModifier
                .then(
                    if (isSketch && variant != ArtworkVariant.PLAYER_LARGE)
                        SketchStroke(color = ArcluneTheme.colors.ink.copy(alpha = 0.6f))
                    else Modifier
                )
        ) {
            if (showFallback) {
                ArtworkFallback(
                    modifier = Modifier.matchParentSize(),
                    shape = effectiveShape,
                    iconSize = iconSize,
                    variant = variant
                )
            }
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onSuccess = { showFallback = false },
                onError = { showFallback = true },
                modifier = Modifier.matchParentSize()
            )
        }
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
    // Pass 0: canonical artwork spring (frozen MediumBouncy / StiffnessLow).
    val animatedScale = animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.96f,
        animationSpec = if (ArcluneTheme.isReducedMotion)
            tween(0)
        else
            ArcluneTheme.motion.springArtwork,
        label = "playerArtworkScale"
    )
    val isSketchArtwork = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = animatedScale.value
                scaleY = animatedScale.value
                // No blur shadow on paper: the ink outline carries the frame.
                shadowElevation = if (isSketchArtwork) 0f else 28.dp.toPx()
                shape = RoundedCornerShape(24.dp)
                clip = true
            }
            .then(
                // Sketch gets the illustrated frame smaller artwork already
                // carries (cheap now that SketchStroke is size-cached).
                if (isSketchArtwork) {
                    SketchStroke(color = ArcluneTheme.colors.ink.copy(alpha = 0.6f))
                } else {
                    Modifier
                }
            )
    ) {
        if (isSketchArtwork) {
            // Hero torn-paper mount: dynamic artwork shows through the
            // transparent opening of the approved MainPlayerTornPaper raster
            // (design-sheet Full Player language). No procedural frame.
            SketchPlayerHeroFrame(
                modifier = Modifier.fillMaxSize()
            ) {
                ArcluneArtwork(
                    artworkUri = artworkUri,
                    contentDescription = contentDescription,
                    modifier = Modifier.fillMaxSize(),
                    shape = RoundedCornerShape(24.dp),
                    iconSize = 80.dp,
                    targetSize = 1024,
                    variant = ArtworkVariant.PLAYER_LARGE
                )
            }
        } else {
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
    // Paper carries an ink outline instead of a blur shadow.
    val isSketchCarousel = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    ArcluneArtwork(
        artworkUri = artworkUri,
        contentDescription = contentDescription,
        modifier = clickableModifier
            .size(ArcluneTheme.dimensions.artworkCarouselItem)
            .graphicsLayer {
                shadowElevation = if (isSketchCarousel) 0f else 8.dp.toPx()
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