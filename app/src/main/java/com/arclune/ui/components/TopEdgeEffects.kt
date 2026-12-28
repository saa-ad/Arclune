package com.arclune.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.arclune.ui.theme.ArcluneTheme

/**
 * Lightweight gradient top-edge scrim placed along the top boundary of scrolling
 * viewports so content transitions smoothly beneath headers and status bars
 * without expensive blur or offscreen compositing passes.
 */
@Composable
fun TopEdgeFadeScrim(
    modifier: Modifier = Modifier,
    color: Color = ArcluneTheme.colors.primaryBg,
    height: Dp = 20.dp,
    topAlpha: Float = 0.88f
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        color.copy(alpha = topAlpha),
                        color.copy(alpha = topAlpha * 0.45f),
                        Color.Transparent
                    )
                )
            )
    )
}
