package com.arclune.ui.player.components

import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import com.arclune.ui.components.ARTWORK_BACKGROUND_SIZE_PX
import com.arclune.ui.components.ARTWORK_HERO_SIZE_PX
import com.arclune.ui.components.artworkMemoryCacheKey
import com.arclune.ui.components.artworkPlaceholderMemoryCacheKey
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArtworkPalette

/**
 * Atmospheric cinematic background for the Immersive Player 2.0 (MAIN mode).
 *
 * Replaces muddy, over-blurred color washes with a recognizable rendering of the album artwork:
 * 1. Decodes a dedicated 480x480 texture (cached and instant via thumbnail placeholder).
 * 2. Moderately blurred (18dp) to preserve the original composition and shape identity.
 * 3. Elevated alpha (0.65f) for vibrant depth.
 * 4. Multi-stop atmospheric vignette: dark status-bar scrim, open middle window for artwork,
 *    and smooth gradient fade into the obsidian foundation.
 */
@Composable
fun CinematicBackground(
    artworkUri: Uri?,
    palette: ArtworkPalette,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0D0D0F))
    ) {
        if (artworkUri != null) {
            Crossfade(
                targetState = artworkUri,
                animationSpec = if (isReducedMotion) tween(0) else tween(durationMillis = 400),
                label = "cinematicArtworkCrossfade"
            ) { uri ->
                val bgRequest = rememberArtworkBackgroundRequest(
                    uri = uri,
                    targetSizePx = ARTWORK_BACKGROUND_SIZE_PX,
                    isReducedMotion = isReducedMotion
                )

                SubcomposeAsyncImage(
                    model = bgRequest,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .blur(18.dp)
                        .graphicsLayer { alpha = 0.65f }
                )
            }
        }

        // Layered atmospheric lighting & contrast vignettes:
        // Top: subtle dark scrim for status bar readability
        // Mid: transparent window showcasing vibrant album art textures and colors
        // Bottom: smooth atmospheric gradient merging with palette and foundation base
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to Color.Black.copy(alpha = 0.45f),
                            0.20f to Color.Transparent,
                            0.55f to palette.gradientTop.copy(alpha = 0.25f),
                            0.82f to palette.gradientBottom.copy(alpha = 0.75f),
                            1.0f to Color(0xFF0D0D0F)
                        )
                    )
                )
        )
    }
}

/**
 * Fullscreen, artwork-integrated atmospheric background for the cinematic LYRICS mode.
 *
 * Visual composition:
 * 1. Fullscreen blurred artwork layer provides continuous, recognizable tonal atmosphere
 *    behind the entire synchronized lyrics region without turning into a muddy blob.
 * 2. Edge-to-edge crisp top artwork layer showcases the album cover across the upper canvas
 *    and dissolves seamlessly via an offscreen DstIn alpha gradient into the blurred lyric field.
 * 3. Calibrated atmospheric palette wash and contrast scrims ensure strong legibility for both
 *    the persistent top bar and bright white active lyrics across dark and bright covers alike.
 */
@Composable
fun CinematicLyricsBackground(
    artworkUri: Uri?,
    palette: ArtworkPalette,
    modifier: Modifier = Modifier
) {
    val isReducedMotion = ArcluneTheme.isReducedMotion

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0D))
    ) {
        if (artworkUri != null) {
            Crossfade(
                targetState = artworkUri,
                animationSpec = if (isReducedMotion) tween(0) else tween(durationMillis = 450),
                label = "cinematicLyricsArtworkCrossfade"
            ) { uri ->
                val blurredRequest = rememberArtworkBackgroundRequest(
                    uri = uri,
                    targetSizePx = ARTWORK_BACKGROUND_SIZE_PX,
                    isReducedMotion = isReducedMotion
                )
                val heroRequest = rememberArtworkBackgroundRequest(
                    uri = uri,
                    targetSizePx = ARTWORK_HERO_SIZE_PX,
                    isReducedMotion = isReducedMotion
                )

                Box(modifier = Modifier.fillMaxSize()) {
                    // Base: softly blurred fullscreen artwork preserving color & atmosphere in lyric zone
                    SubcomposeAsyncImage(
                        model = blurredRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .blur(26.dp)
                            .graphicsLayer { alpha = 0.74f }
                    )

                    // Top showcase: recognizable edge-to-edge artwork fading seamlessly downward
                    SubcomposeAsyncImage(
                        model = heroRequest,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                compositingStrategy = CompositingStrategy.Offscreen
                            }
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.00f to Color.Black,
                                            0.28f to Color.Black.copy(alpha = 0.96f),
                                            0.42f to Color.Black.copy(alpha = 0.45f),
                                            0.55f to Color.Transparent
                                        )
                                    ),
                                    blendMode = BlendMode.DstIn
                                )
                            }
                    )
                }
            }
        }

        // Subtle palette color cohesion in the lower atmospheric field
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.36f to palette.gradientTop.copy(alpha = 0.22f),
                            0.68f to palette.gradientTop.copy(alpha = 0.34f),
                            1.00f to Color(0xFF0A0A0D).copy(alpha = 0.55f)
                        )
                    )
                )
        )

        // Calibrated contrast scrim: protects top navigation bar & guarantees crisp white lyric legibility
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Black.copy(alpha = 0.42f),
                            0.12f to Color.Transparent,
                            0.30f to Color.Black.copy(alpha = 0.14f),
                            0.44f to Color(0xFF0A0A0D).copy(alpha = 0.48f),
                            0.64f to Color(0xFF0A0A0D).copy(alpha = 0.62f),
                            1.00f to Color(0xFF0A0A0D).copy(alpha = 0.86f)
                        )
                    )
                )
        )
    }
}

@Composable
private fun rememberArtworkBackgroundRequest(
    uri: Uri,
    targetSizePx: Int,
    isReducedMotion: Boolean
): ImageRequest {
    val context = LocalContext.current
    val cacheKey = remember(uri, targetSizePx) { artworkMemoryCacheKey(uri, targetSizePx) }
    val placeholderKey = remember(uri, targetSizePx) { artworkPlaceholderMemoryCacheKey(uri, targetSizePx) }

    return remember(uri, targetSizePx, isReducedMotion) {
        ImageRequest.Builder(context)
            .data(uri)
            .memoryCacheKey(cacheKey)
            .apply {
                if (placeholderKey != null) {
                    placeholderMemoryCacheKey(placeholderKey)
                }
            }
            .size(targetSizePx, targetSizePx)
            .scale(Scale.FILL)
            .crossfade(if (isReducedMotion) 0 else 300)
            .build()
    }
}
