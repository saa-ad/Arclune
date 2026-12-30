package com.arclune.ui.theme

import android.app.Activity
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

data class ArcluneThemeConfig(
    val variant: ArcluneThemeVariant = ArcluneThemeVariant.CRIMSON,
    val darkTheme: Boolean = true,
    val reducedMotion: Boolean = false,
    val usePaperTexture: Boolean = false,
    val useSketchOutlines: Boolean = false
)

private val LocalArcluneThemeConfig = staticCompositionLocalOf { ArcluneThemeConfig(variant = ArcluneThemeVariant.CRIMSON, darkTheme = true) }
private val LocalArcluneColors = staticCompositionLocalOf { ArcluneColorScheme.CrimsonDark }
private val LocalArcluneShapes = staticCompositionLocalOf { ArcluneShapes() }
private val LocalArcluneCornerRadius = staticCompositionLocalOf { ArcluneCornerRadius() }
private val LocalArcluneSpacing = staticCompositionLocalOf { ArcluneSpacing() }
private val LocalArcluneDimensions = staticCompositionLocalOf { ArcluneDimensions() }
private val LocalArcluneAdaptiveLayout = staticCompositionLocalOf {
    ArcluneAdaptiveLayout(
        contentMaxWidth = androidx.compose.ui.unit.Dp.Unspecified,
        horizontalPadding = 20.dp,
        artworkWidthFraction = 0.8f,
        isTablet = false,
        isLargePhone = false,
        isLandscape = false
    )
}
private val LocalArcluneTypography = staticCompositionLocalOf { DefaultArcluneTypography }
private val LocalArcluneMotion = staticCompositionLocalOf { ArcluneMotion() }
private val LocalReducedMotion = staticCompositionLocalOf { false }
private val LocalArcluneShadows = staticCompositionLocalOf { ArcluneShadowTokens() }
private val LocalArcluneComponentTokens = staticCompositionLocalOf { ArcluneComponentTokens() }
private val LocalArcluneSeekBarTokens = staticCompositionLocalOf {
    ArcluneSeekBarTokens.forTheme(ArcluneThemeVariant.CRIMSON, isDark = true, ArcluneColorScheme.CrimsonDark)
}

object ArcluneTheme {
    val config: ArcluneThemeConfig
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneThemeConfig.current

    val colors: ArcluneColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneColors.current

    val shapes: ArcluneShapes
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneShapes.current

    // Backwards compatibility - cornerRadius maps to shapes
    val cornerRadius: ArcluneCornerRadius
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneCornerRadius.current

    val spacing: ArcluneSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneSpacing.current

    val dimensions: ArcluneDimensions
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneDimensions.current

    val adaptiveLayout: ArcluneAdaptiveLayout
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneAdaptiveLayout.current

    val typography: ArcluneTypography
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneTypography.current

    val motion: ArcluneMotion
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneMotion.current

    val isReducedMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReducedMotion.current

    val shadows: ArcluneShadowTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneShadows.current

    val componentTokens: ArcluneComponentTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneComponentTokens.current

    val seekBar: ArcluneSeekBarTokens
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneSeekBarTokens.current

    val semantic: ArcluneColorScheme
        @Composable
        @ReadOnlyComposable
        get() = colors
}

@Composable
fun ArcluneTheme(
    variant: ArcluneThemeVariant = ArcluneThemeVariant.CRIMSON,
    darkTheme: Boolean = true,
    userReducedMotion: Boolean = false,
    spacing: ArcluneSpacing = ArcluneSpacing(),
    shapes: ArcluneShapes = ArcluneShapes(),
    dimensions: ArcluneDimensions = ArcluneDimensions(),
    typography: ArcluneTypography = DefaultArcluneTypography,
    motion: ArcluneMotion = ArcluneMotion(),
    shadows: ArcluneShadowTokens? = null,
    componentTokens: ArcluneComponentTokens? = null,
    seekBarTokens: ArcluneSeekBarTokens? = null,
    content: @Composable () -> Unit
) {
    val colorScheme = ArcluneColorScheme.getScheme(variant, darkTheme)
    val effectiveShadows = ArcluneShadowTokens.forVariant(variant, shadows)
    val effectiveSeekBarTokens = seekBarTokens ?: ArcluneSeekBarTokens.forTheme(variant, darkTheme, colorScheme)
    val effectiveComponentTokens = componentTokens ?: ArcluneComponentTokens.forTheme(variant)
    val materialScheme = if (darkTheme) {
        darkColorScheme(
            primary = colorScheme.accent,
            onPrimary = Color.White,
            primaryContainer = colorScheme.deep,
            onPrimaryContainer = Color.White,
            secondary = colorScheme.secondaryText,
            onSecondary = Color.White,
            background = colorScheme.primaryBg,
            onBackground = colorScheme.primaryText,
            surface = colorScheme.secondaryBg,
            onSurface = colorScheme.primaryText,
            surfaceVariant = colorScheme.elevatedSurface,
            onSurfaceVariant = colorScheme.secondaryText,
            outline = colorScheme.border,
            error = colorScheme.error,
            onError = Color.White
        )
    } else {
        lightColorScheme(
            primary = colorScheme.accent,
            onPrimary = Color.White,
            primaryContainer = colorScheme.deep,
            onPrimaryContainer = Color.White,
            secondary = colorScheme.secondaryText,
            onSecondary = Color.Black,
            background = colorScheme.primaryBg,
            onBackground = colorScheme.primaryText,
            surface = colorScheme.secondaryBg,
            onSurface = colorScheme.primaryText,
            surfaceVariant = colorScheme.elevatedSurface,
            onSurfaceVariant = colorScheme.secondaryText,
            outline = colorScheme.border,
            error = colorScheme.error,
            onError = Color.White
        )
    }

    val view = LocalView.current
    val configuration = LocalConfiguration.current
    val windowWidth = configuration.screenWidthDp.dp
    val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    val adaptiveLayout = ArcluneAdaptiveLayout.create(windowWidth, isLandscape)

    // Detect system reduced-motion preference.
    // Pass 6: Settings.Global.ANIMATOR_DURATION_SCALE is the platform source
    // of truth backing Accessibility > "Remove animations" (scale 0 = reduced).
    // Available since API 17, so no version branching is needed for
    // minSdk 26..target 35. Compose exposes no built-in reduced-motion
    // CompositionLocal in this stack, hence this minimal read into the
    // existing LocalReducedMotion. ArcluneThemeConfig.reducedMotion remains
    // as a test/instance override (not a user-facing toggle).
    val context = LocalContext.current
    val systemReducedMotion: Boolean = try {
        ReducedMotionPolicy.isReducedAnimationScale(
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        )
    } catch (_: Exception) {
        false
    }

    val effectiveReducedMotion = systemReducedMotion || userReducedMotion || LocalArcluneThemeConfig.current.reducedMotion

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                // Full edge-to-edge transparent system bars for Android 15 (targetSdk 35) & API 26..34
                window.statusBarColor = android.graphics.Color.TRANSPARENT
                window.navigationBarColor = android.graphics.Color.TRANSPARENT
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    val themeConfig = ArcluneThemeConfig(
        variant = variant,
        darkTheme = darkTheme,
        reducedMotion = effectiveReducedMotion,
        usePaperTexture = variant == ArcluneThemeVariant.SKETCH && !darkTheme,
        useSketchOutlines = variant == ArcluneThemeVariant.SKETCH
    )

    CompositionLocalProvider(
        LocalArcluneThemeConfig provides themeConfig,
        LocalArcluneColors provides colorScheme,
        LocalArcluneShapes provides shapes,
        LocalArcluneCornerRadius provides ArcluneCornerRadius(
            small = 4.dp,
            medium = 10.dp,
            large = 16.dp,
            extraLarge = 24.dp,
            pill = 28.dp
        ),
        LocalArcluneSpacing provides spacing,
        LocalArcluneDimensions provides dimensions,
        LocalArcluneAdaptiveLayout provides adaptiveLayout,
        LocalArcluneTypography provides typography,
        LocalArcluneMotion provides motion,
        LocalReducedMotion provides effectiveReducedMotion,
        LocalArcluneShadows provides effectiveShadows,
        LocalArcluneComponentTokens provides effectiveComponentTokens,
        LocalArcluneSeekBarTokens provides effectiveSeekBarTokens
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = androidx.compose.material3.Typography(
                displayLarge = typography.displayLarge,
                displayMedium = typography.displayMedium,
                displaySmall = typography.displaySmall,
                headlineLarge = typography.headlineLarge,
                headlineMedium = typography.headlineMedium,
                headlineSmall = typography.headlineSmall,
                titleLarge = typography.titleLarge,
                titleMedium = typography.titleMedium,
                titleSmall = typography.titleSmall,
                bodyLarge = typography.bodyLarge,
                bodyMedium = typography.bodyMedium,
                bodySmall = typography.bodySmall,
                labelLarge = typography.labelLarge,
                labelMedium = typography.labelMedium,
                labelSmall = typography.labelSmall
            ),
            shapes = androidx.compose.material3.Shapes(
                extraSmall = shapes.small as androidx.compose.foundation.shape.CornerBasedShape,
                small = shapes.medium as androidx.compose.foundation.shape.CornerBasedShape,
                medium = shapes.large as androidx.compose.foundation.shape.CornerBasedShape,
                large = shapes.extraLarge as androidx.compose.foundation.shape.CornerBasedShape,
                extraLarge = shapes.extraLarge as androidx.compose.foundation.shape.CornerBasedShape
            ),
            content = content
        )
    }
}

// Helper extension for easy access to variant-specific colors
@Composable
fun ArcluneTheme.getVariantColor(): ArcluneColorScheme = colors

@Composable
fun ArcluneTheme.isAero(): Boolean = config.variant == ArcluneThemeVariant.AERO

@Composable
fun ArcluneTheme.isSketch(): Boolean = config.variant == ArcluneThemeVariant.SKETCH

@Composable
fun ArcluneTheme.isCrimson(): Boolean = config.variant == ArcluneThemeVariant.CRIMSON

@Composable
fun ArcluneTheme.isMidnight(): Boolean = config.variant == ArcluneThemeVariant.MIDNIGHT