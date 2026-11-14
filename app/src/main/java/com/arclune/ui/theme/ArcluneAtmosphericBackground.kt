package com.arclune.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Shared crimson atmospheric background.
 *
 * Single root treatment (used in [com.arclune.ui.navigation.ArcluneNavGraph]):
 * near-black base + deep-wine atmospheric bloom originating from the lower
 * planetary horizon line, establishing 1:1 continuity with the launch experience.
 *
 * Subtle by design — text, cards, artwork and visualizers stay dominant.
 * Static (no animation, no per-frame work) so it costs one background draw.
 *
 * Variant-aware via [ArcluneColorScheme.atmosphere]: crimson wine on Crimson,
 * indigo on Midnight, forest on Sketch.
 */
@Composable
fun ArcluneAtmosphericBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val colors = ArcluneTheme.colors
    val base = colors.primaryBg
    val wine = colors.atmosphere
    val isAero = ArcluneTheme.isAero()
    val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH

    if (isAero) {
        com.arclune.ui.components.AeroBackground(
            modifier = modifier,
            mood = com.arclune.ui.components.AeroMood.SKY,
            content = content
        )
        return
    }

    Box(modifier = modifier.fillMaxSize()) {
        if (isSketch) {
            // Paper foundation: flat base plus one static faint warm wash.
            // No dark planetary bloom here — that glow language belongs to
            // Crimson/Midnight and reads as a smear on paper. Grain comes
            // from the single cached texture tile, drawn once per size.
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(color = base)
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            colors.accentWarm.copy(alpha = 0.05f),
                            Color.Transparent,
                            colors.accentWarm.copy(alpha = 0.03f)
                        ),
                        startY = 0f,
                        endY = size.height
                    )
                )
            }
            PaperTextureOverlay(modifier = Modifier.fillMaxSize(), intensity = 0.035f)
        } else {
            // Single static canvas: base + planetary horizon wine bloom (BOTTOM -> TOP)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(color = base)

                // Horizon origin matching the launch experience settled horizon (~lower 35%)
                val horizonOrigin = Offset(size.width / 2f, size.height * 0.68f)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            wine.copy(alpha = 0.40f),
                            wine.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = horizonOrigin,
                        radius = size.maxDimension * 0.90f
                    )
                )

                // Upward vertical depth from horizon
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            wine.copy(alpha = 0.08f),
                            wine.copy(alpha = 0.22f)
                        ),
                        startY = 0f,
                        endY = size.height
                    )
                )
            }
        }
        content()
    }
}
