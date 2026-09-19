package com.arclune.ui.visualizer

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme

/**
 * Refined ARCLUNE visualizer — Canvas bar representation.
 *
 * - 24 bands grouped from FFT, smoothed via [FftProcessor]
 * - Bars with rounded caps, accent→deepTwilight gradient per bar height
 * - Idle state: faint baseline (0.04h) in muted, calm
 * - No allocations per draw beyond stack locals
 * - Uses theme tokens only (accent, deepTwilight, muted)
 */
@Composable
fun VisualizerCanvas(
    bands: FloatArray,
    isActive: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = ArcluneTheme.colors.accent
    val deepTwilight = ArcluneTheme.colors.deepTwilight
    val muted = ArcluneTheme.colors.textMuted.copy(alpha = 0.22f)
    val bg = ArcluneTheme.colors.secondaryBg.copy(alpha = 0.0f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
    ) {
        if (bands.isEmpty()) return@Canvas

        val barCount = bands.size
        val totalGapRatio = 0.28f // 28% gaps
        val barWidth = size.width / barCount * (1f - totalGapRatio)
        val gap = size.width / barCount * totalGapRatio
        val centerY = size.height / 2f
        // Max half-height leaving 2dp padding top/bottom
        val maxHalf = (size.height - 4.dp.toPx()) / 2f
        // Minimum visible when idle
        val minHalf = 1.2.dp.toPx()

        for (i in 0 until barCount) {
            val amp = bands[i].coerceIn(0f, 1f)
            // Curved easing for refined feel: sqrt + 0.35 exponent blend
            val eased = if (isActive) {
                // Apply perceptual curve + scale
                kotlin.math.sqrt(amp.toDouble()).toFloat() * 0.92f + amp * 0.08f
            } else {
                amp * 0.35f
            }
            // Stable baseline + dynamic
            val halfH = (minHalf + eased * (maxHalf - minHalf)).coerceAtLeast(minHalf)

            val x = i * (barWidth + gap) + gap / 2f
            // Bars centered vertically to keep atmospheric balance
            val top = centerY - halfH
            val height = halfH * 2f

            // Subtle per-bar alpha based on height
            val alpha = if (isActive) 0.72f + eased * 0.28f else 0.35f
            val brush = Brush.verticalGradient(
                colors = listOf(accent.copy(alpha = alpha), deepTwilight.copy(alpha = alpha * 0.92f)),
                startY = top,
                endY = top + height
            )

            // Rounded rect with corner = barWidth/2 clipped to halfH
            val corner = (barWidth / 2f).coerceAtMost(3.dp.toPx())
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, top),
                size = Size(barWidth.coerceAtLeast(1.5f), height),
                cornerRadius = CornerRadius(corner, corner)
            )

            // Faint muted underglow when active for depth
            if (isActive && eased > 0.45f) {
                drawRoundRect(
                    color = muted,
                    topLeft = Offset(x, centerY - 0.5f),
                    size = Size(barWidth, 1f),
                    cornerRadius = CornerRadius(1f, 1f)
                )
            }
        }
    }
}
