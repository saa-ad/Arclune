package com.arclune.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import coil.size.Scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Atmospheric dynamic color palette derived from track artwork.
 *
 * Provides a clean neutral obsidian foundation ([gradientBottom]) elevated by
 * an artwork-derived atmospheric bloom ([gradientTop]) and a subtle surface tint
 * for the mini-player ([surfaceTint]).
 */
data class ArtworkPalette(
    val dominantColor: Color,
    val accentColor: Color,
    val surfaceTint: Color,
    val gradientTop: Color,
    val gradientBottom: Color = Color(0xFF0D0D0F) // Obsidian neutral dark base
) {
    companion object {
        /**
         * Clean neutral dark default palette when no artwork is loaded or available.
         */
        val Default = ArtworkPalette(
            dominantColor = Color(0xFF282830),
            accentColor = Color(0xFFD8D8E0),
            surfaceTint = Color(0xFF1E1E24),
            gradientTop = Color(0xFF181820),
            gradientBottom = Color(0xFF0D0D0F)
        )
    }
}

/**
 * Resilient, off-main-thread palette extractor.
 *
 * Employs an in-memory LRU cache keyed by artwork URI to prevent redundant extraction
 * passes. Downsamples bitmaps to a 32x32 grid to keep extraction under 3ms with
 * zero impact on frame rendering.
 */
object ArtworkPaletteExtractor {

    private val cache = LruCache<String, ArtworkPalette>(32)

    /** Direct synchronous cache lookup without reflection. */
    fun getCached(uriString: String): ArtworkPalette? = cache.get(uriString)

    /**
     * Extracts and caches an [ArtworkPalette] synchronously from an already-decoded [Bitmap]
     * (e.g. reused inside AppWidget rendering without a second image load).
     */
    fun extractFromBitmap(uriString: String?, bitmap: Bitmap): ArtworkPalette {
        if (uriString != null) {
            cache.get(uriString)?.let { return it }
        }
        val palette = try {
            analyzeBitmap(bitmap)
        } catch (_: Throwable) {
            ArtworkPalette.Default
        }
        if (uriString != null) {
            cache.put(uriString, palette)
        }
        return palette
    }

    /**
     * Extracts an [ArtworkPalette] for the given [artworkUri] on [Dispatchers.IO].
     */
    suspend fun extract(context: Context, artworkUri: Uri?): ArtworkPalette {
        if (artworkUri == null) return ArtworkPalette.Default

        val key = artworkUri.toString()
        cache.get(key)?.let { return it }

        return withContext(Dispatchers.IO) {
            try {
                val imageLoader = Coil.imageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(32, 32)
                    .scale(Scale.FILL)
                    .allowHardware(false) // Software bitmap required for pixel access
                    .build()

                val result = imageLoader.execute(request)
                if (result is SuccessResult) {
                    val bitmap = (result.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
                    if (bitmap != null) {
                        val palette = analyzeBitmap(bitmap)
                        cache.put(key, palette)
                        return@withContext palette
                    }
                }
                ArtworkPalette.Default
            } catch (_: Throwable) {
                ArtworkPalette.Default
            }
        }
    }

    private fun analyzeBitmap(bitmap: Bitmap): ArtworkPalette {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) return ArtworkPalette.Default

        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)

        var bestColor = 0
        var maxScore = -1f
        val hsv = FloatArray(3)

        // Sample pixels, scoring for richness and vibrancy while discarding mud/glare
        for (color in pixels) {
            val alpha = (color ushr 24) and 0xFF
            if (alpha < 128) continue

            android.graphics.Color.colorToHSV(color, hsv)
            val sat = hsv[1]
            val value = hsv[2]

            // Filter near-black and washed-out near-white
            if (value < 0.12f || (value > 0.92f && sat < 0.12f)) continue

            // Score favors medium-to-high saturation and pleasing luminance
            val score = sat * 1.5f + (1f - kotlin.math.abs(value - 0.55f))
            if (score > maxScore) {
                maxScore = score
                bestColor = color
            }
        }

        if (bestColor == 0) {
            // Fallback to center pixel if scoring found no vibrant colors
            bestColor = pixels[pixels.size / 2]
        }

        android.graphics.Color.colorToHSV(bestColor, hsv)
        val dominant = Color(bestColor)

        // Produce a deep atmospheric top bloom:
        // Dampen value to 0.28f-0.38f and saturate for a deep glow that doesn't blow out text
        hsv[1] = (hsv[1] * 1.1f).coerceIn(0.35f, 0.85f)
        hsv[2] = (hsv[2] * 0.45f).coerceIn(0.18f, 0.36f)
        val topBloomColor = Color(android.graphics.Color.HSVToColor(hsv))

        // Vibrant accent for highlights/tints
        hsv[2] = 0.85f
        hsv[1] = hsv[1].coerceAtLeast(0.50f)
        val accent = Color(android.graphics.Color.HSVToColor(hsv))

        // Subtle surface tint for mini-player card
        val surfaceTint = Color(
            red = (topBloomColor.red * 0.25f + 0.10f).coerceIn(0f, 1f),
            green = (topBloomColor.green * 0.25f + 0.10f).coerceIn(0f, 1f),
            blue = (topBloomColor.blue * 0.25f + 0.12f).coerceIn(0f, 1f),
            alpha = 1.0f
        )

        return ArtworkPalette(
            dominantColor = dominant,
            accentColor = accent,
            surfaceTint = surfaceTint,
            gradientTop = topBloomColor,
            gradientBottom = Color(0xFF0D0D0F)
        )
    }
}

/**
 * Composable helper that remembers and asynchronously loads the [ArtworkPalette]
 * with smooth, flash-free color interpolation across track changes.
 *
 * Holds the previous palette while an uncached track's artwork extracts asynchronously
 * so transitions never dip through a muddy grey Default intermediate frame.
 */
@Composable
fun rememberArtworkPalette(artworkUri: Uri?): ArtworkPalette {
    val context = LocalContext.current
    val isReducedMotion = ArcluneTheme.isReducedMotion
    val latestUri by rememberUpdatedState(artworkUri)

    val cachedPalette = remember(artworkUri) {
        artworkUri?.toString()?.let { ArtworkPaletteExtractor.getCached(it) }
    }
    var extractedPalette by remember {
        mutableStateOf(cachedPalette ?: ArtworkPalette.Default)
    }

    LaunchedEffect(artworkUri) {
        if (artworkUri == null) {
            extractedPalette = ArtworkPalette.Default
            return@LaunchedEffect
        }
        val cached = ArtworkPaletteExtractor.getCached(artworkUri.toString())
        if (cached != null) {
            if (latestUri == artworkUri) {
                extractedPalette = cached
            }
            return@LaunchedEffect
        }
        // Hold previous palette until async extraction finishes; guard against stale URI races.
        val extracted = ArtworkPaletteExtractor.extract(context, artworkUri)
        if (latestUri == artworkUri) {
            extractedPalette = extracted
        }
    }

    // Use synchronous cache hit immediately on Frame 0 so palette crossfades in lockstep with artwork
    val targetPalette = when {
        artworkUri == null -> ArtworkPalette.Default
        cachedPalette != null -> cachedPalette
        else -> extractedPalette
    }

    val colorSpec = remember(isReducedMotion) {
        if (isReducedMotion) tween<Color>(0)
        else tween<Color>(durationMillis = 400, easing = FastOutSlowInEasing)
    }

    val animDominant by animateColorAsState(
        targetValue = targetPalette.dominantColor,
        animationSpec = colorSpec,
        label = "paletteDominant"
    )
    val animGradientTop by animateColorAsState(
        targetValue = targetPalette.gradientTop,
        animationSpec = colorSpec,
        label = "paletteGradientTop"
    )
    val animSurfaceTint by animateColorAsState(
        targetValue = targetPalette.surfaceTint,
        animationSpec = colorSpec,
        label = "paletteSurfaceTint"
    )
    val animAccent by animateColorAsState(
        targetValue = targetPalette.accentColor,
        animationSpec = colorSpec,
        label = "paletteAccent"
    )

    return remember(animDominant, animGradientTop, animSurfaceTint, animAccent) {
        ArtworkPalette(
            dominantColor = animDominant,
            accentColor = animAccent,
            surfaceTint = animSurfaceTint,
            gradientTop = animGradientTop,
            gradientBottom = targetPalette.gradientBottom
        )
    }
}

/** Synchronous cache check for initial composition frame */
fun ArtworkPaletteExtractor.extractFromCache(uriString: String): ArtworkPalette? =
    getCached(uriString)
