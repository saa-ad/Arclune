package com.arclune.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Stable
enum class ArcluneThemeVariant(val id: String, val displayName: String, val defaultDarkTheme: Boolean) {
    CRIMSON("crimson", "Crimson", true),
    AERO("aero", "Frutiger Aero", false),
    MIDNIGHT("midnight", "Midnight", true),
    SKETCH("sketch", "Sketch", false);

    companion object {
        /**
         * Maps a persisted theme_mode string to a variant.
         * Default is Premium Crimson (dark-first).
         * Controlled migration: legacy variants safely collapse to Crimson.
         */
        fun fromPersisted(value: String?): ArcluneThemeVariant {
            return when (value?.trim()?.lowercase()) {
                "crimson" -> CRIMSON
                // Controlled migration: map legacy variants safely to Crimson
                "aero", "midnight", "sketch" -> CRIMSON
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
    // Premium Crimson & Graphite extensions
    val cardSurface: Color = elevatedSurface,
    val frostedGlass: Color = secondaryBg.copy(alpha = 0.90f),
    val frostedBorder: Color = border.copy(alpha = 0.50f),
    // Sketch-specific
    val accentWarm: Color = Color.Unspecified,
    val paperLine: Color = Color.Unspecified,
    val ink: Color = Color.Unspecified,
    val redInk: Color = Color.Unspecified,
    // Midnight-specific
    val tealAccent: Color = Color.Unspecified,
    // Aero-specific tokens (Section 1. Color Palette)
    val sky: Color = AeroSky,
    val deepSky: Color = AeroDeepSky,
    val aqua: Color = AeroAqua,
    val water: Color = AeroWater,
    val freshGreen: Color = AeroFreshGreen,
    val leafGreen: Color = AeroLeafGreen,
    val cloud: Color = AeroCloud,
    val foam: Color = AeroFoam,
    val glassWhite: Color = AeroGlassWhite,
    val glassBorder: Color = AeroGlassBorder,
    val arcluneCrimson: Color = AeroArcluneCrimson,
    // Semantic visualizer ramp (BLACK→WINE→CRIMSON→ROSE per variant).
    val visualizerLow: Color,
    val visualizerMid: Color,
    val visualizerHigh: Color,
    val visualizerPeak: Color,
    // Shared ambient bloom source behind UI (subtle, never flat red).
    val atmosphere: Color
) {
    // Backwards compatibility aliases
    val textPrimary: Color get() = primaryText
    val textSecondary: Color get() = secondaryText
    val textMuted: Color get() = mutedText
    val deepTwilight: Color get() = deep

    // Semantic Brand & Interactive (Slice UI.1A Foundation)
    val brandPrimary: Color get() = accent
    val brandAccent: Color get() = accentBright
    val brandContainer: Color get() = deep
    val brandPeak: Color get() = visualizerPeak
    val brandGlow: Color get() = glow

    // Semantic Surfaces (Slice UI.1A Foundation)
    val surfaceBase: Color get() = primaryBg
    val surfaceSecondary: Color get() = secondaryBg
    val surfaceElevated: Color get() = elevatedSurface
    val surfaceCard: Color get() = cardSurface
    val surfaceGlass: Color get() = frostedGlass

    // Semantic Borders (Slice UI.1A Foundation)
    val borderHairline: Color get() = border
    val borderStructural: Color get() = borderStrong
    val borderGlass: Color get() = frostedBorder

    // Semantic Text & Content (Slice UI.1A Foundation)
    val contentPrimary: Color get() = primaryText
    val contentSecondary: Color get() = secondaryText
    val contentMuted: Color get() = mutedText
    companion object {
        // Frutiger Aero Light (Day Theme - Primary)
        val AeroLight = ArcluneColorScheme(
            primaryBg = AeroFoam,
            secondaryBg = AeroCloud,
            elevatedSurface = Color(0xEEFFFFFF),
            primaryText = AeroTextPrimary,
            secondaryText = AeroTextSecondary,
            mutedText = AeroTextMuted,
            border = AeroGlassBorder,
            borderStrong = AeroDeepSky.copy(alpha = 0.35f),
            accent = AeroDeepSky,
            accentBright = AeroAqua,
            deep = AeroDeepSky,
            glow = AeroAqua,
            sky = AeroSky,
            deepSky = AeroDeepSky,
            aqua = AeroAqua,
            water = AeroWater,
            freshGreen = AeroFreshGreen,
            leafGreen = AeroLeafGreen,
            cloud = AeroCloud,
            foam = AeroFoam,
            glassWhite = AeroGlassWhite,
            glassBorder = AeroGlassBorder,
            arcluneCrimson = AeroArcluneCrimson,
            visualizerLow = AeroWater.copy(alpha = 0.45f),
            visualizerMid = AeroAqua,
            visualizerHigh = AeroFreshGreen,
            visualizerPeak = AeroSky,
            atmosphere = AeroDeepSky,
        )

        // Frutiger Aero Dark (Night Theme)
        val AeroDark = ArcluneColorScheme(
            primaryBg = AeroDarkBase,
            secondaryBg = AeroDarkSurface,
            elevatedSurface = AeroDarkSurfaceElevated,
            primaryText = AeroDarkTextPrimary,
            secondaryText = AeroDarkTextSecondary,
            mutedText = AeroDarkTextMuted,
            border = AeroDarkBorder,
            borderStrong = AeroDarkBorderStrong,
            accent = AeroAqua,
            accentBright = AeroSky,
            deep = AeroDarkSurface,
            glow = AeroAqua,
            sky = AeroSky,
            deepSky = AeroDeepSky,
            aqua = AeroAqua,
            water = AeroWater,
            freshGreen = AeroFreshGreen,
            leafGreen = AeroLeafGreen,
            cloud = AeroDarkSurface,
            foam = AeroDarkSurfaceElevated,
            glassWhite = Color(0x2239D6D0),
            glassBorder = AeroDarkBorder,
            arcluneCrimson = AeroArcluneCrimson,
            visualizerLow = AeroDarkSurfaceElevated,
            visualizerMid = AeroWater,
            visualizerHigh = AeroAqua,
            visualizerPeak = AeroFreshGreen,
            atmosphere = Color(0xFF0D253A),
        )

        // Crimson Dark
        val CrimsonDark = ArcluneColorScheme(
            primaryBg = CrimsonPrimaryBg,
            secondaryBg = CrimsonSecondaryBg,
            elevatedSurface = CrimsonElevatedSurface,
            cardSurface = CrimsonCardSurface,
            frostedGlass = CrimsonFrostedGlass,
            frostedBorder = CrimsonFrostedBorder,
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
            visualizerLow = CrimsonVisualizerLow,
            visualizerMid = CrimsonVisualizerMid,
            visualizerHigh = CrimsonVisualizerHigh,
            visualizerPeak = CrimsonVisualizerPeak,
            atmosphere = CrimsonAtmosphere,
        )
        // Crimson Light
        val CrimsonLight = ArcluneColorScheme(
            primaryBg = CrimsonLightPrimaryBg,
            secondaryBg = CrimsonLightSecondaryBg,
            elevatedSurface = CrimsonLightElevatedSurface,
            cardSurface = CrimsonLightElevatedSurface,
            frostedGlass = Color(0xF2FFFFFF),
            frostedBorder = CrimsonLightBorder,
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
            visualizerLow = CrimsonVisualizerLow,
            visualizerMid = CrimsonVisualizerMid,
            visualizerHigh = CrimsonVisualizerHigh,
            visualizerPeak = CrimsonVisualizerPeak,
            atmosphere = CrimsonAtmosphere,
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
            visualizerLow = MidnightDeep,
            visualizerMid = MidnightAccent,
            visualizerHigh = MidnightAccentBright,
            visualizerPeak = Color(0xFF9FA8DA),
            atmosphere = MidnightDeep,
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
            visualizerLow = MidnightLightDeep,
            visualizerMid = MidnightLightAccent,
            visualizerHigh = MidnightAccentBright,
            visualizerPeak = Color(0xFF9FA8DA),
            atmosphere = MidnightLightDeep,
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
            redInk = SketchRedInk,
            visualizerLow = SketchDeep,
            visualizerMid = SketchAccent,
            visualizerHigh = SketchAccentBright,
            visualizerPeak = SketchAccentWarm,
            atmosphere = SketchDeep,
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
            redInk = SketchRedInk,
            visualizerLow = SketchDeep,
            visualizerMid = SketchDarkAccent,
            visualizerHigh = SketchDarkAccentWarm,
            visualizerPeak = Color(0xFFE8D9A8),
            atmosphere = SketchDeep,
        )

        fun getScheme(variant: ArcluneThemeVariant, isDark: Boolean): ArcluneColorScheme {
            return when (variant) {
                ArcluneThemeVariant.CRIMSON -> if (isDark) CrimsonDark else CrimsonLight
                ArcluneThemeVariant.AERO -> if (isDark) AeroDark else AeroLight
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
    // Aero-specific shapes (Design Sheet Section 3)
    val aeroCard: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    val aeroChip: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
    val aeroButton: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    val aeroIcon: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.CircleShape,
    // Sketch-specific organic shapes
    val organicSmall: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp),
    val organicMedium: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
    val organicLarge: androidx.compose.ui.graphics.Shape = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
    val tornPaper: androidx.compose.ui.graphics.Shape = TornPaperShape
)

// Semantic Shape Accessors (Slice UI.1A Foundation)
val ArcluneShapes.cardShape: androidx.compose.ui.graphics.Shape get() = medium
val ArcluneShapes.modalShape: androidx.compose.ui.graphics.Shape get() = large
val ArcluneShapes.sheetShape: androidx.compose.ui.graphics.Shape get() = extraLarge
val ArcluneShapes.pillShape: androidx.compose.ui.graphics.Shape get() = pill

// Semantic Shadows & Elevation Roles (Slice UI.1A Foundation)
@Stable
data class ArcluneShadowTokens(
    val cardElevation: androidx.compose.ui.unit.Dp = 4.dp,
    val modalElevation: androidx.compose.ui.unit.Dp = 16.dp,
    val dialogElevation: androidx.compose.ui.unit.Dp = 24.dp,
    val glowRadius: androidx.compose.ui.unit.Dp = 24.dp
) {
    companion object {
        val None = ArcluneShadowTokens(
            cardElevation = 0.dp,
            modalElevation = 0.dp,
            dialogElevation = 0.dp,
            glowRadius = 0.dp
        )

        fun forVariant(variant: ArcluneThemeVariant, override: ArcluneShadowTokens? = null): ArcluneShadowTokens {
            return override ?: when (variant) {
                ArcluneThemeVariant.SKETCH -> None
                else -> ArcluneShadowTokens()
            }
        }
    }
}

// Semantic Component Dimensions Contract (Slice UI.1A Foundation)
@Stable
data class ArcluneComponentTokens(
    val miniPlayerHeight: androidx.compose.ui.unit.Dp = 72.dp,
    val bottomBarHeight: androidx.compose.ui.unit.Dp = 72.dp,
    val playerArtworkCornerRadius: androidx.compose.ui.unit.Dp = 20.dp,
    val miniPlayerArtworkSize: androidx.compose.ui.unit.Dp = 56.dp,
    val trackRowHeight: androidx.compose.ui.unit.Dp = 56.dp,
    val playerTitle: String = "FULL PLAYER"
) {
    companion object {
        fun forTheme(variant: ArcluneThemeVariant): ArcluneComponentTokens {
            return when (variant) {
                ArcluneThemeVariant.AERO -> ArcluneComponentTokens(
                    playerTitle = "NOW PLAYING"
                )
                else -> ArcluneComponentTokens(
                    playerTitle = "FULL PLAYER"
                )
            }
        }
    }
}

// Semantic SeekBar Styling Contract (UI.2B.1)
@Stable
data class ArcluneSeekBarTokens(
    val trackHeight: Dp = 3.dp,
    val thumbDiameter: Dp = 12.dp,
    val inactiveTrackBrush: Brush,
    val activeTrackBrush: Brush,
    val thumbColor: Color,
    val thumbBorderColor: Color = Color.Transparent,
    val thumbBorderWidth: Dp = 0.dp,
    val thumbGlowColor: Color = Color.Transparent,
    val thumbGlowRadius: Dp = 0.dp
) {
    companion object {
        fun forTheme(
            variant: ArcluneThemeVariant,
            isDark: Boolean,
            colors: ArcluneColorScheme
        ): ArcluneSeekBarTokens {
            return when (variant) {
                ArcluneThemeVariant.AERO -> {
                    val inactiveColor = if (isDark) Color(0x3339D6D0) else Color(0x33168DCC)
                    ArcluneSeekBarTokens(
                        trackHeight = 4.dp,
                        thumbDiameter = 14.dp,
                        inactiveTrackBrush = SolidColor(inactiveColor),
                        activeTrackBrush = Brush.horizontalGradient(
                            listOf(AeroDeepSky, AeroAqua, AeroFreshGreen)
                        ),
                        thumbColor = Color.White,
                        thumbBorderColor = AeroAqua,
                        thumbBorderWidth = 2.5.dp,
                        thumbGlowColor = AeroAqua,
                        thumbGlowRadius = 3.dp
                    )
                }
                ArcluneThemeVariant.SKETCH -> {
                    ArcluneSeekBarTokens(
                        trackHeight = 2.dp,
                        thumbDiameter = 12.dp,
                        inactiveTrackBrush = SolidColor(colors.secondaryBg),
                        activeTrackBrush = SolidColor(colors.accent),
                        thumbColor = colors.elevatedSurface,
                        thumbBorderColor = if (colors.ink != Color.Unspecified) colors.ink else colors.textPrimary,
                        thumbBorderWidth = 1.5.dp,
                        thumbGlowColor = Color.Transparent,
                        thumbGlowRadius = 0.dp
                    )
                }
                else -> { // CRIMSON & MIDNIGHT
                    ArcluneSeekBarTokens(
                        trackHeight = 3.dp,
                        thumbDiameter = 12.dp,
                        inactiveTrackBrush = SolidColor(colors.secondaryBg),
                        activeTrackBrush = SolidColor(colors.accent),
                        thumbColor = colors.accent,
                        thumbBorderColor = Color.Transparent,
                        thumbBorderWidth = 0.dp,
                        thumbGlowColor = Color.Transparent,
                        thumbGlowRadius = 0.dp
                    )
                }
            }
        }
    }
}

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
        fun create(
            windowWidth: androidx.compose.ui.unit.Dp,
            isLandscape: Boolean = false
        ): ArcluneAdaptiveLayout {
            val widthDp = windowWidth.value

            return when {
                isLandscape -> {
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = androidx.compose.ui.unit.Dp.Unspecified,
                        horizontalPadding = 20.dp,
                        artworkWidthFraction = 0.65f,
                        isTablet = widthDp >= 840,
                        isLargePhone = false,
                        isLandscape = true
                    )
                }
                widthDp >= 840 -> {
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = 680.dp,
                        horizontalPadding = 40.dp,
                        artworkWidthFraction = 0.6f,
                        isTablet = true,
                        isLargePhone = false,
                        isLandscape = false
                    )
                }
                widthDp >= 600 -> {
                    ArcluneAdaptiveLayout(
                        contentMaxWidth = 520.dp,
                        horizontalPadding = 28.dp,
                        artworkWidthFraction = 0.7f,
                        isTablet = false,
                        isLargePhone = true,
                        isLandscape = false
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
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.4).sp
    ),
    displayMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.3).sp
    ),
    displaySmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp
    ),
    headlineMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.15).sp
    ),
    headlineSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.sp
    ),
    titleLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 17.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    titleMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.sp
    ),
    titleSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp
    ),
    bodyLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp
    ),
    bodyMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.15.sp
    ),
    bodySmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp
    ),
    labelLarge = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.2.sp
    ),
    labelMedium = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp
    ),
    labelSmall = androidx.compose.ui.text.TextStyle(
        fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
        fontWeight = androidx.compose.ui.text.font.FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
        letterSpacing = 0.4.sp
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

// SF Pro-inspired domain semantic typography accessors
val ArcluneTypography.songTitle: androidx.compose.ui.text.TextStyle get() = titleMedium
val ArcluneTypography.artistSubtitle: androidx.compose.ui.text.TextStyle get() = bodySmall
val ArcluneTypography.albumHeading: androidx.compose.ui.text.TextStyle get() = titleLarge
val ArcluneTypography.sectionHeading: androidx.compose.ui.text.TextStyle get() = headlineSmall
val ArcluneTypography.navigationLabel: androidx.compose.ui.text.TextStyle get() = labelSmall
val ArcluneTypography.tabLabel: androidx.compose.ui.text.TextStyle get() = labelSmall
val ArcluneTypography.metaDetail: androidx.compose.ui.text.TextStyle get() = labelMedium

@Stable
data class ArcluneMotion(
    // ── Pass 0 canonical tiers (Phase 2 Motion Audit) ─────────────────────
    // MICRO  = 120ms, FastOutSlowIn (default tween easing), no bounce.
    // SHORT  = 200ms, FastOutSlowIn, no spring.
    // MEDIUM = 350ms, FastOutSlowIn, deliberate larger transitions only.
    // NAV ENTER = 300ms / NAV EXIT = 200ms (Player route fade standard).
    val fast: FiniteAnimationSpec<Float> = tween(120),
    val medium: FiniteAnimationSpec<Float> = tween(200),
    val slow: FiniteAnimationSpec<Float> = tween(350),
    val enter: FiniteAnimationSpec<Float> = tween(300),
    val exit: FiniteAnimationSpec<Float> = tween(200),
    // Existing artwork spring, frozen physical behavior (MediumBouncy / Low).
    // ONLY for artwork play/pause scale + artwork drag-return. Do not spread.
    val springArtwork: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow
    ),
    // Preserved alias of the pre-Pass-0 `spring` field (identical behavior).
    val spring: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow
    ),
    // Preserved pre-Pass-0 quick spring. NOT for general use; toggle uses
    // the Micro tween below to avoid overshoot beyond its 19dp track.
    val springQuick: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioHighBouncy,
        stiffness = Spring.StiffnessMedium
    ),
    // Typed variants sharing the same canonical durations so call sites never
    // hardcode durations. No new tiers: these mirror fast/medium exactly.
    // Short fade/slide content (sync pill, expander fades) = 200ms.
    val colorMedium: FiniteAnimationSpec<Color> = tween(200),
    // Library expand/shrink height = Short 200ms.
    val expandShort: FiniteAnimationSpec<IntSize> = tween(200),
    // Lyrics overlay slide = nav-scale durations (enter 300 / exit 200).
    // Float tokens are type-incompatible with slide transitions, so these
    // typed variants mirror enter/exit exactly. Slide distance unchanged.
    val slideEnter: FiniteAnimationSpec<IntOffset> = tween(300),
    val slideExit: FiniteAnimationSpec<IntOffset> = tween(200),
    // Toggle thumb travel = Micro 120ms tween (no bounce, no overshoot).
    // Track/border/alpha remain instant by design.
    val toggleThumb: FiniteAnimationSpec<Dp> = tween(120),
    // Phase 5 interactive spring tokens:
    // Snappy compression on press (0.96x) with damped recovery
    val springPress: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioLowBouncy,
        stiffness = Spring.StiffnessMediumLow
    ),
    // Bouncy spring for favorite toggle micro-interaction (burst & scale overshoot)
    val springBounce: SpringSpec<Float> = spring(
        dampingRatio = Spring.DampingRatioMediumBouncy,
        stiffness = Spring.StiffnessLow
    ),
    // Shimmer sweep period (P5-004)
    val shimmerDurationMillis: Int = 1200,
    // iOS-style nested detail navigation transitions (P5-002)
    val detailEnter: FiniteAnimationSpec<IntOffset> = tween(260, easing = androidx.compose.animation.core.FastOutSlowInEasing),
    val detailExit: FiniteAnimationSpec<IntOffset> = tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing),
    // Immersive collection hero & micro-interaction motion extensions (Preserving Pass 0 tiers)
    val heroParallaxRatio: Float = 0.35f,
    val heroBackdropParallaxRatio: Float = 0.25f,
    val heroArtworkMinScale: Float = 0.86f,
    val stickyBarRevealThreshold: Float = 0.88f,
    val paletteCrossfadeMillis: Int = 400,
    val shuffleKickMillis: Int = 180,
    val sectionEntranceMillis: Int = 240
)
