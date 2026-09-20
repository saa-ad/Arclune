package com.arclune.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class ArcluneSpacing(
    val extraSmall: Dp = 4.dp,
    val small: Dp = 8.dp,
    val medium: Dp = 16.dp,
    val large: Dp = 24.dp,
    val extraLarge: Dp = 32.dp,
    val huge: Dp = 48.dp
)

@Immutable
data class ArcluneCornerRadius(
    val small: Dp = 4.dp,
    val medium: Dp = 8.dp,
    val large: Dp = 12.dp,
    val extraLarge: Dp = 16.dp,
    val pill: Dp = 24.dp
)

@Immutable
data class ArcluneDimensions(
    val miniPlayerHeight: Dp = 64.dp,
    val bottomBarHeight: Dp = 64.dp,
    val artworkThumbnailSmall: Dp = 48.dp,
    val artworkThumbnailMedium: Dp = 56.dp,
    val artworkCarouselItem: Dp = 140.dp,
    val iconSmall: Dp = 20.dp,
    val iconMedium: Dp = 24.dp,
    val iconLarge: Dp = 32.dp,
    val iconHero: Dp = 48.dp
)

val LocalArcluneSpacing = staticCompositionLocalOf { ArcluneSpacing() }
val LocalArcluneCornerRadius = staticCompositionLocalOf { ArcluneCornerRadius() }
val LocalArcluneDimensions = staticCompositionLocalOf { ArcluneDimensions() }
