package com.arclune.ui.theme

import android.app.Activity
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
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

data class ArcluneColors(
    val primaryBg: Color,
    val secondaryBg: Color,
    val elevatedSurface: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textMuted: Color,
    val border: Color,
    val accent: Color,
    val deepTwilight: Color,
    val error: Color,
    val success: Color
)

private val DarkArcluneColors = ArcluneColors(
    primaryBg = ArclunePrimaryBgDark,
    secondaryBg = ArcluneSecondaryBgDark,
    elevatedSurface = ArcluneElevatedSurfaceDark,
    textPrimary = ArclunePrimaryTextDark,
    textSecondary = ArcluneSecondaryTextDark,
    textMuted = ArcluneMutedTextDark,
    border = ArcluneBorderDark,
    accent = ArcluneAccent,
    deepTwilight = ArcluneDeepTwilight,
    error = ArcluneError,
    success = ArcluneSuccess
)

private val LightArcluneColors = ArcluneColors(
    primaryBg = ArclunePrimaryBgLight,
    secondaryBg = ArcluneSecondaryBgLight,
    elevatedSurface = ArcluneElevatedSurfaceLight,
    textPrimary = ArclunePrimaryTextLight,
    textSecondary = ArcluneSecondaryTextLight,
    textMuted = ArcluneMutedTextLight,
    border = ArcluneBorderLight,
    accent = ArcluneAccentLight,
    deepTwilight = ArcluneDeepTwilight,
    error = ArcluneError,
    success = ArcluneSuccess
)

private val LocalArcluneColors = staticCompositionLocalOf { DarkArcluneColors }

private val DarkMaterialColorScheme = darkColorScheme(
    primary = ArcluneAccent,
    onPrimary = Color.Black,
    primaryContainer = ArcluneDeepTwilight,
    onPrimaryContainer = Color.White,
    secondary = ArcluneSecondaryTextDark,
    onSecondary = Color.White,
    background = ArclunePrimaryBgDark,
    onBackground = ArclunePrimaryTextDark,
    surface = ArcluneSecondaryBgDark,
    onSurface = ArclunePrimaryTextDark,
    surfaceVariant = ArcluneElevatedSurfaceDark,
    onSurfaceVariant = ArcluneSecondaryTextDark,
    outline = ArcluneBorderDark,
    error = ArcluneError,
    onError = Color.White
)

private val LightMaterialColorScheme = lightColorScheme(
    primary = ArcluneAccentLight,
    onPrimary = Color.White,
    primaryContainer = ArcluneDeepTwilight,
    onPrimaryContainer = Color.White,
    secondary = ArcluneSecondaryTextLight,
    onSecondary = Color.Black,
    background = ArclunePrimaryBgLight,
    onBackground = ArclunePrimaryTextLight,
    surface = ArcluneSecondaryBgLight,
    onSurface = ArclunePrimaryTextLight,
    surfaceVariant = ArcluneElevatedSurfaceLight,
    onSurfaceVariant = ArcluneSecondaryTextLight,
    outline = ArcluneBorderLight,
    error = ArcluneError,
    onError = Color.White
)

object ArcluneTheme {
    val colors: ArcluneColors
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneColors.current

    val spacing: ArcluneSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneSpacing.current

    val cornerRadius: ArcluneCornerRadius
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneCornerRadius.current

    val dimensions: ArcluneDimensions
        @Composable
        @ReadOnlyComposable
        get() = LocalArcluneDimensions.current
}

@Composable
fun ArcluneTheme(
    darkTheme: Boolean = true, // Dark theme is the PRIMARY ARCLUNE experience
    spacing: ArcluneSpacing = ArcluneSpacing(),
    cornerRadius: ArcluneCornerRadius = ArcluneCornerRadius(),
    dimensions: ArcluneDimensions = ArcluneDimensions(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkArcluneColors else LightArcluneColors
    val materialScheme = if (darkTheme) DarkMaterialColorScheme else LightMaterialColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                window.statusBarColor = colors.primaryBg.toArgb()
                window.navigationBarColor = colors.primaryBg.toArgb()
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalArcluneColors provides colors,
        LocalArcluneSpacing provides spacing,
        LocalArcluneCornerRadius provides cornerRadius,
        LocalArcluneDimensions provides dimensions
    ) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = ArcluneTypography,
            content = content
        )
    }
}
