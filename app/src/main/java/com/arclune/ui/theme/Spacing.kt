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

@Immutable
data class ArcluneAdaptiveLayout(
    val contentMaxWidth: Dp,
    val horizontalPadding: Dp,
    val artworkWidthFraction: Float,
    val isTablet: Boolean,
    val isLargePhone: Boolean,
    val isLandscape: Boolean
) {
    companion object {
        fun create(windowWidth: Dp): ArcluneAdaptiveLayout {
            val isLandscape = windowWidth > 600.dp // Approximate landscape detection
            val widthDp = windowWidth.value

            return when {
                widthDp >= 840 && !isLandscape -> {
                    // Tablet portrait: max content width ~600dp, generous padding, smaller artwork fraction
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = 600.dp,
                        horizontalPadding = 32.dp,
                        artworkWidthFraction = 0.65f,
                        isTablet = true,
                        isLargePhone = false,
                        isLandscape = false
                    )
                }
                widthDp >= 600 && !isLandscape -> {
                    // Large phone / small tablet: max content width ~480dp
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = 480.dp,
                        horizontalPadding = 24.dp,
                        artworkWidthFraction = 0.75f,
                        isTablet = false,
                        isLargePhone = true,
                        isLandscape = false
                    )
                }
                isLandscape -> {
                    // Phone landscape: constrained height, full width with moderate padding
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = Dp.Unspecified,
                        horizontalPadding = 16.dp,
                        artworkWidthFraction = 0.7f,
                        isTablet = false,
                        isLargePhone = false,
                        isLandscape = true
                    )
                }
                else -> {
                    // Small/Normal phone: current behavior
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = Dp.Unspecified,
                        horizontalPadding = 16.dp,
                        artworkWidthFraction = 0.84f,
                        isTablet = false,
                        isLargePhone = false,
                        isLandscape = false
                    )
                }
            }
        }
    }
}

val LocalArcluneSpacing = staticCompositionLocalOf { ArcluneSpacing() }
val LocalArcluneCornerRadius = staticCompositionLocalOf { ArcluneCornerRadius() }
val LocalArcluneDimensions = staticCompositionLocalOf { ArcluneDimensions() }
val LocalArcluneAdaptiveLayout = staticCompositionLocalOf { 
    ArcluneAdaptiveLayout(
        contentMaxWidth = Dp.Unspecified,
        horizontalPadding = 16.dp,
        artworkWidthFraction = 0.84f,
        isTablet = false,
        isLargePhone = false,
        isLandscape = false
    )
}