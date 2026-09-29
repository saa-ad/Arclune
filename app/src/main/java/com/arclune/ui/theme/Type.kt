package com.arclune.ui.theme

import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Stable
enum class ArcluneThemeVariant(val id: String, val displayName: String, val defaultDarkTheme: Boolean) {
    CRIMSON("crimson", "Crimson", true),
    MIDNIGHT("midnight", "Midnight", true),
    SKETCH("sketch", "Sketch", false);

    companion object {
        /**
         * Maps a persisted theme_mode string to a variant.
         * Legacy SYSTEM / DARK / LIGHT values (and any unknown/missing value)
         * fall back deterministically to CRIMSON.
         */
        fun fromPersisted(value: String?): ArcluneThemeVariant {
            return when (value?.trim()?.lowercase()) {
                "crimson" -> CRIMSON
                "midnight" -> MIDNIGHT
                "sketch" -> SKETCH
                else -> CRIMSON
            }
        }
    }
}

@Stable
data class ArcluneColorScheme(
    val primaryBg: Color,
    val secondaryBg: Color,
    val elevatedSurface: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val mutedText: Color,
    val border: Color,
    val borderStrong: Color,
    val accent: Color,
    val accentBright: Color,
    val deep: Color,
    val glow: Color,
    val error: Color = ArcluneError,
    val success: Color = ArcluneSuccess,
    val warning: Color = ArcluneWarning,
    // Sketch-specific
    val accentWarm: Color = Color.Unspecified,
    val paperLine: Color = Color.Unspecified,
    val ink: Color = Color.Unspecified,
    val redInk: Color = Color.Unspecified,
    // Midnight-specific
    val tealAccent: Color = Color.Unspecified
) {
    // Backwards compatibility aliases
    val textPrimary: Color get() = primaryText
    val textSecondary: Color get() = secondaryText
    val textMuted: Color get() = mutedText
    val deepTwilight: Color get() = deep
    companion object {
        // Crimson Dark
        val CrimsonDark = ArcluneColorScheme(
            primaryBg = CrimsonPrimaryBg,
            secondaryBg = CrimsonSecondaryBg,
            elevatedSurface = CrimsonElevatedSurface,
            primaryText = CrimsonPrimaryText,
            secondaryText = CrimsonSecondaryText,
            mutedText = CrimsonMutedText,
            border = CrimsonBorder,
            borderStrong = CrimsonBorderStrong,
            accent = CrimsonAccent,
            accentBright = CrimsonAccentBright,
            deep = CrimsonDeep,
            glow = CrimsonGlow,
            ink = CrimsonPrimaryText,
            paperLine = CrimsonBorder,
        )
        // Crimson Light
        val CrimsonLight = ArcluneColorScheme(
            primaryBg = CrimsonLightPrimaryBg,
            secondaryBg = CrimsonLightSecondaryBg,
            elevatedSurface = CrimsonLightElevatedSurface,
            primaryText = CrimsonLightPrimaryText,
            secondaryText = CrimsonLightSecondaryText,
            mutedText = CrimsonLightMutedText,
            border = CrimsonLightBorder,
            borderStrong = CrimsonLightBorder.copy(alpha = 0.7f),
            accent = CrimsonLightAccent,
            accentBright = CrimsonLightAccent.copy(alpha = 0.85f),
            deep = CrimsonLightDeep,
            glow = CrimsonLightAccent,
            ink = CrimsonLightPrimaryText,
            paperLine = CrimsonLightBorder,
        )

        // Midnight Dark
        val MidnightDark = ArcluneColorScheme(
            primaryBg = MidnightPrimaryBg,
            secondaryBg = MidnightSecondaryBg,
            elevatedSurface = MidnightElevatedSurface,
            primaryText = MidnightPrimaryText,
            secondaryText = MidnightSecondaryText,
            mutedText = MidnightMutedText,
            border = MidnightBorder,
            borderStrong = MidnightBorderStrong,
            accent = MidnightAccent,
            accentBright = MidnightAccentBright,
            deep = MidnightDeep,
            glow = MidnightGlow,
            tealAccent = MidnightTealAccent,
            ink = MidnightPrimaryText,
            paperLine = MidnightBorder,
        )
        // Midnight Light
        val MidnightLight = ArcluneColorScheme(
            primaryBg = MidnightLightPrimaryBg,
            secondaryBg = MidnightLightSecondaryBg,
            elevatedSurface = MidnightLightElevatedSurface,
            primaryText = MidnightLightPrimaryText,
            secondaryText = MidnightLightSecondaryText,
            mutedText = MidnightLightMutedText,
            border = MidnightLightBorder,
            borderStrong = MidnightLightBorder.copy(alpha = 0.7f),
            accent = MidnightLightAccent,
            accentBright = MidnightLightAccent.copy(alpha = 0.85f),
            deep = MidnightLightDeep,
            glow = MidnightLightAccent,
            tealAccent = MidnightTealAccent.copy(alpha = 0.8f),
            ink = MidnightLightPrimaryText,
            paperLine = MidnightLightBorder,
        )

        // Sketch Light (primary)
        val SketchLight = ArcluneColorScheme(
            primaryBg = SketchPrimaryBg,
            secondaryBg = SketchSecondaryBg,
            elevatedSurface = SketchElevatedSurface,
            primaryText = SketchPrimaryText,
            secondaryText = SketchSecondaryText,
            mutedText = SketchMutedText,
            border = SketchBorder,
            borderStrong = SketchBorderStrong,
            accent = SketchAccent,
            accentBright = SketchAccentBright,
            deep = SketchDeep,
            glow = SketchAccent,
            accentWarm = SketchAccentWarm,
            paperLine = SketchPaperLine,
            ink = SketchInk,
            redInk = SketchRedInk
        )
        // Sketch Dark
        val SketchDark = ArcluneColorScheme(
            primaryBg = SketchDarkPrimaryBg,
            secondaryBg = SketchDarkSecondaryBg,
            elevatedSurface = SketchDarkElevatedSurface,
            primaryText = SketchDarkPrimaryText,
            secondaryText = SketchDarkSecondaryText,
            mutedText = SketchDarkMutedText,
            border = SketchDarkBorder,
            borderStrong = SketchDarkBorder.copy(alpha = 0.7f),
            accent = SketchDarkAccent,
            accentBright = SketchDarkAccent.copy(alpha = 0.85f),
            deep = SketchDarkAccent.copy(alpha = 0.6f),
            glow = SketchDarkAccent,
            accentWarm = SketchDarkAccentWarm,
            paperLine = SketchDarkBorder.copy(alpha = 0.3f),
            ink = SketchDarkPrimaryText,
            redInk = SketchRedInk
        )

        fun getScheme(variant: ArcluneThemeVariant, isDark: Boolean): ArcluneColorScheme {
            return when (variant) {
                ArcluneThemeVariant.CRIMSON -> if (isDark) CrimsonDark else CrimsonLight
                ArcluneThemeVariant.MIDNIGHT -> if (isDark) MidnightDark else MidnightLight
                ArcluneThemeVariant.SKETCH -> if (isDark) SketchDark else SketchLight
            }
        }
    }
}

@Stable
data class ArcluneCornerRadius(
    val small: androidx.compose.ui.unit.Dp = 4.dp,
    val medium: androidx.compose.ui.unit.Dp = 8.dp,
    val large: androidx.compose.ui.unit.Dp = 12.dp,
    val extraLarge: androidx.compose.ui.unit.Dp = 16.dp,
    val pill: androidx.compose.ui.unit.Dp = 24.dp
)

// Canonical torn-paper shape instance (single representation).
// Call sites must use ArcluneTheme.shapes.tornPaper, which defaults to this value.
val TornPaperShape: androidx.compose.ui.graphics.Shape =
    TornPaperShapeEdge(TornEdge.BOTTOM, tearCount = 3, tearHeight = 8f)

@Stable
data class ArcluneShapes(
    val small: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp),
    val medium: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
    val large: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
    val extraLarge: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    val pill: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
    val circle: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.CircleShape,
    // Sketch-specific organic shapes
    val organicSmall: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    val organicMedium: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    val organicLarge: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    val tornPaper: androidx.compose.ui.graphics.Shape = TornPaperShape
)

@Stable
data class ArcluneSpacing(
    val extraSmall: androidx.compose.ui.unit.Dp = 4.dp,
    val small: androidx.compose.ui.unit.Dp = 8.dp,
    val medium: androidx.compose.ui.unit.Dp = 16.dp,
    val large: androidx.compose.ui.unit.Dp = 24.dp,
    val extraLarge: androidx.compose.ui.unit.Dp = 32.dp,
    val huge: androidx.compose.ui.unit.Dp = 48.dp,
    val massive: androidx.compose.ui.unit.Dp = 64.dp
)

@Stable
data class ArcluneDimensions(
    val miniPlayerHeight: androidx.compose.ui.unit.Dp = 72.dp,
    val bottomBarHeight: androidx.compose.ui.unit.Dp = 72.dp,
    val artworkThumbnailSmall: androidx.compose.ui.unit.Dp = 56.dp,
    val artworkThumbnailMedium: androidx.compose.ui.unit.Dp = 64.dp,
    val artworkCarouselItem: androidx.compose.ui.unit.Dp = 160.dp,
    val iconSmall: androidx.compose.ui.unit.Dp = 20.dp,
    val iconMedium: androidx.compose.ui.unit.Dp = 24.dp,
    val iconLarge: androidx.compose.ui.unit.Dp = 32.dp,
    val iconHero: androidx.compose.ui.unit.Dp = 56.dp
)

@Stable
data class ArcluneAdaptiveLayout(
    val contentMaxWidth: androidx.compose.ui.unit.Dp,
    val horizontalPadding: androidx.compose.ui.unit.Dp,
    val artworkWidthFraction: Float,
    val isTablet: Boolean,
    val isLargePhone: Boolean,
    val isLandscape: Boolean
) {
    companion object {
        fun create(windowWidth: androidx.compose.ui.unit.Dp): ArcluneAdaptiveLayout {
            val isLandscape = windowWidth > 600.dp
            val widthDp = windowWidth.value

            return when {
                widthDp >= 840 && !isLandscape -> {
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = 680.dp,
                        horizontalPadding = 40.dp,
                        artworkWidthFraction = 0.6f,
                        isTablet = true,
                        isLargePhone = false,
                        isLandscape = false
                    )
                }
                widthDp >= 600 && !isLandscape -> {
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = 520.dp,
                        horizontalPadding = 28.dp,
                        artworkWidthFraction = 0.7f,
                        isTablet = false,
                        isLargePhone = true,
                        isLandscape = false
                    )
                }
                isLandscape -> {
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = androidx.compose.ui.unit.Dp.Unspecified,
                        horizontalPadding = 20.dp,
                        artworkWidthFraction = 0.65f,
                        isTablet = false,
                        isLargePhone = false,
                        isLandscape = true
                    )
                }
                else -> {
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = androidx.compose.ui.unit.Dp.Unspecified,
                        horizontalPadding = 20.dp,
                        artworkWidthFraction = 0.8f,
                        isTablet = false,
                        isLargePhone = false,
                        isLandscape = false
                    )
                }
            }
        }
    }
}

@Stable
data class ArcluneTypography(
    val displayLarge: androidx.compose.ui.text.TextStyle,
    val displayMedium: androidx.compose.ui.text.TextStyle,
    val displaySmall: androidx.compose.ui.text.TextStyle,
    val headlineLarge: androidx.compose.ui.text.TextStyle,
    val headlineMedium: androidx.compose.ui.text.TextStyle,
    val headlineSmall: androidx.compose.ui.text.TextStyle,
    val titleLarge: androidx.compose.ui.text.TextStyle,
    val titleMedium: androidx.compose.ui.text.TextStyle,
    val titleSmall: androidx.compose.ui.text.TextStyle,
    val bodyLarge: androidx.compose.ui.text.TextStyle,
    val bodyMedium: androidx.compose.ui.text.TextStyle,
    val bodySmall: androidx.compose.ui.text.TextStyle,
    val labelLarge: androidx.compose.ui.text.TextStyle,
    val labelMedium: androidx.compose.ui.text.TextStyle,
    val labelSmall: androidx.compose.ui.text.TextStyle,
    // Sketch-specific handwritten styles
    val handwrittenLarge: androidx.compose.ui.text.TextStyle,
    val handwrittenMedium: androidx.compose.ui.text.TextStyle,
    val handwrittenSmall: androidx.compose.ui.text.TextStyle
)

val DefaultArcluneTypography = ArcluneTypography(
    displayLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.8.sp
    ),
    displayMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.5.sp
    ),
    displaySmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.3.sp
    ),
    headlineLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.2.sp
    ),
    headlineMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        letterSpacing = 0.25.sp
    ),
    headlineSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp
    ),
    titleLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.15.sp
    ),
    titleMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp
    ),
    titleSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.5.sp
    ),
    bodyLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.25.sp
    ),
    bodyMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Light,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.25.sp
    ),
    bodySmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp
    ),
    labelLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.6.sp
    ),
    labelMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.6.sp
    ),
    labelSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.5.sp
    ),
    // Sketch handwritten styles (using cursive/serif for character)
    handwrittenLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.4.sp
    ),
    handwrittenMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.3.sp
    ),
    handwrittenSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp
    )
)

@Stable
data class ArcluneMotion(
    val fast: androidx.compose.animation.core.AnimationSpec<Float> = androidx.compose.animation.core.tween(150),
    val medium: androidx.compose.animation.core.AnimationSpec<Float> = androidx.compose.animation.core.tween(250),
    val slow: androidx.compose.animation.core.AnimationSpec<Float> = androidx.compose.animation.core.tween(400),
    val spring: androidx.compose.animation.core.SpringSpec<Float> = androidx.compose.animation.core.spring(
        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
        stiffness = androidx.compose.animation.core.Spring.StiffnessLow
    ),
    val springQuick: androidx.compose.animation.core.SpringSpec<Float> = androidx.compose.animation.core.spring(
        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioHighBouncy,
        stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
    )
)
