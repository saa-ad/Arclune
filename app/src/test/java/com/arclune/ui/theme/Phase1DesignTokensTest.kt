package com.arclune.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

/**
 * Phase 1 — Verification test for Authoritative Design Tokens & Foundations.
 *
 * Validates:
 * P1-001: Classic Crimson (#C2183A) and Graphite palette tokens.
 * P1-002: SF Pro-inspired typography hierarchy and semantic accessors.
 * P1-003: Dark-first theme defaults.
 * P1-004: Graceful legacy theme persistence normalization.
 */
class Phase1DesignTokensTest {

    @Test
    fun p1_001_authoritativeCrimsonAndGraphiteTokens() {
        val scheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.CRIMSON, isDark = true)

        // Accent & Glow
        assertThat(scheme.accent).isEqualTo(Color(0xFFC2183A))
        assertThat(scheme.accentBright).isEqualTo(Color(0xFFD82246))
        assertThat(scheme.deep).isEqualTo(Color(0xFF4A0B17))
        assertThat(scheme.glow).isEqualTo(Color(0xFFC2183A))

        // Graphite Surfaces
        assertThat(scheme.primaryBg).isEqualTo(Color(0xFF121113))
        assertThat(scheme.secondaryBg).isEqualTo(Color(0xFF18171A))
        assertThat(scheme.elevatedSurface).isEqualTo(Color(0xFF201E22))
        assertThat(scheme.cardSurface).isEqualTo(Color(0xFF28262B))

        // Borders & Hairlines
        assertThat(scheme.border).isEqualTo(Color(0xFF3A2228))
        assertThat(scheme.borderStrong).isEqualTo(Color(0xFF2D2B30))

        // Text Contrast
        assertThat(scheme.primaryText).isEqualTo(Color(0xFFF7F2F3))
        assertThat(scheme.secondaryText).isEqualTo(Color(0xFFBDB2B4))
        assertThat(scheme.mutedText).isEqualTo(Color(0xFF8E8285))

        // WCAG AA Contrast verification for muted text on base background (>= 4.5:1)
        val contrastRatio = calculateContrastRatio(Color(0xFF8E8285), Color(0xFF121113))
        assertThat(contrastRatio).isAtLeast(4.5)
    }

    @Test
    fun p1_002_sfProInspiredTypographyTokens() {
        val type = DefaultArcluneTypography

        // Display
        assertThat(type.displayLarge.fontSize).isEqualTo(34.sp)
        assertThat(type.displayLarge.letterSpacing).isEqualTo((-0.4).sp)

        // Title
        assertThat(type.titleLarge.fontSize).isEqualTo(17.sp)
        assertThat(type.titleMedium.fontSize).isEqualTo(15.sp)
        assertThat(type.titleSmall.fontSize).isEqualTo(13.sp)

        // Body
        assertThat(type.bodyLarge.fontSize).isEqualTo(16.sp)
        assertThat(type.bodyMedium.fontSize).isEqualTo(14.sp)
        assertThat(type.bodySmall.fontSize).isEqualTo(12.sp)

        // Label
        assertThat(type.labelLarge.fontSize).isEqualTo(13.sp)
        assertThat(type.labelMedium.fontSize).isEqualTo(11.sp)
        assertThat(type.labelSmall.fontSize).isEqualTo(10.sp)

        // Semantic domain accessors
        assertThat(type.songTitle).isEqualTo(type.titleMedium)
        assertThat(type.artistSubtitle).isEqualTo(type.bodySmall)
        assertThat(type.albumHeading).isEqualTo(type.titleLarge)
        assertThat(type.sectionHeading).isEqualTo(type.headlineSmall)
        assertThat(type.navigationLabel).isEqualTo(type.labelSmall)
    }

    @Test
    fun p1_003_darkFirstThemeDefaults() {
        val defaultConfig = ArcluneThemeConfig()
        assertThat(defaultConfig.variant).isEqualTo(ArcluneThemeVariant.CRIMSON)
        assertThat(defaultConfig.darkTheme).isTrue()

        assertThat(ArcluneThemeVariant.CRIMSON.defaultDarkTheme).isTrue()
    }

    @Test
    fun p1_004_legacyThemeMigrationSafelyCollapsesToCrimson() {
        // Controlled migration: legacy variants normalize to Crimson
        assertThat(ArcluneThemeVariant.fromPersisted("aero")).isEqualTo(ArcluneThemeVariant.CRIMSON)
        assertThat(ArcluneThemeVariant.fromPersisted("sketch")).isEqualTo(ArcluneThemeVariant.CRIMSON)
        assertThat(ArcluneThemeVariant.fromPersisted("midnight")).isEqualTo(ArcluneThemeVariant.CRIMSON)
        assertThat(ArcluneThemeVariant.fromPersisted("crimson")).isEqualTo(ArcluneThemeVariant.CRIMSON)
        assertThat(ArcluneThemeVariant.fromPersisted(null)).isEqualTo(ArcluneThemeVariant.CRIMSON)
        assertThat(ArcluneThemeVariant.fromPersisted("unknown_variant")).isEqualTo(ArcluneThemeVariant.CRIMSON)
    }

    @Test
    fun p1_005_semanticTokenAccessorsMapToAuthoritativeCrimson() {
        val scheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.CRIMSON, isDark = true)

        // Brand & Interactive
        assertThat(scheme.brandPrimary).isEqualTo(Color(0xFFC2183A))
        assertThat(scheme.brandAccent).isEqualTo(Color(0xFFD82246))
        assertThat(scheme.brandContainer).isEqualTo(Color(0xFF4A0B17))
        assertThat(scheme.brandPeak).isEqualTo(Color(0xFFFF758F))
        assertThat(scheme.brandGlow).isEqualTo(Color(0xFFC2183A))

        // Surfaces
        assertThat(scheme.surfaceBase).isEqualTo(Color(0xFF121113))
        assertThat(scheme.surfaceSecondary).isEqualTo(Color(0xFF18171A))
        assertThat(scheme.surfaceElevated).isEqualTo(Color(0xFF201E22))
        assertThat(scheme.surfaceCard).isEqualTo(Color(0xFF28262B))
        assertThat(scheme.surfaceGlass).isEqualTo(scheme.frostedGlass)

        // Borders
        assertThat(scheme.borderHairline).isEqualTo(Color(0xFF3A2228))
        assertThat(scheme.borderStructural).isEqualTo(Color(0xFF2D2B30))
        assertThat(scheme.borderGlass).isEqualTo(scheme.frostedBorder)

        // Content
        assertThat(scheme.contentPrimary).isEqualTo(Color(0xFFF7F2F3))
        assertThat(scheme.contentSecondary).isEqualTo(Color(0xFFBDB2B4))
        assertThat(scheme.contentMuted).isEqualTo(Color(0xFF8E8285))

        // Semantic Shapes
        val shapes = ArcluneShapes()
        assertThat(shapes.cardShape).isEqualTo(shapes.medium)
        assertThat(shapes.modalShape).isEqualTo(shapes.large)
        assertThat(shapes.sheetShape).isEqualTo(shapes.extraLarge)
        assertThat(shapes.pillShape).isEqualTo(shapes.pill)
    }

    @Test
    fun p1_006_shadowTokensDefaultsAndVariantResolution() {
        val standard = ArcluneShadowTokens()
        assertThat(standard.cardElevation).isEqualTo(4.dp)
        assertThat(standard.modalElevation).isEqualTo(16.dp)
        assertThat(standard.dialogElevation).isEqualTo(24.dp)
        assertThat(standard.glowRadius).isEqualTo(24.dp)

        // ArcluneShadowTokens.None must zero all four elevation properties
        val none = ArcluneShadowTokens.None
        assertThat(none.cardElevation).isEqualTo(0.dp)
        assertThat(none.modalElevation).isEqualTo(0.dp)
        assertThat(none.dialogElevation).isEqualTo(0.dp)
        assertThat(none.glowRadius).isEqualTo(0.dp)

        // Sketch default resolution gives None
        val sketchResolved = ArcluneShadowTokens.forVariant(ArcluneThemeVariant.SKETCH)
        assertThat(sketchResolved).isEqualTo(ArcluneShadowTokens.None)

        // Standard themes give standard shadow defaults
        assertThat(ArcluneShadowTokens.forVariant(ArcluneThemeVariant.CRIMSON)).isEqualTo(standard)
        assertThat(ArcluneShadowTokens.forVariant(ArcluneThemeVariant.AERO)).isEqualTo(standard)
        assertThat(ArcluneShadowTokens.forVariant(ArcluneThemeVariant.MIDNIGHT)).isEqualTo(standard)

        // Explicit caller override is never silently replaced by variant defaults
        val custom = ArcluneShadowTokens(cardElevation = 8.dp, glowRadius = 32.dp)
        assertThat(ArcluneShadowTokens.forVariant(ArcluneThemeVariant.SKETCH, custom)).isEqualTo(custom)
        assertThat(ArcluneShadowTokens.forVariant(ArcluneThemeVariant.CRIMSON, custom)).isEqualTo(custom)
    }

    @Test
    fun p1_007_componentTokensDefaultsAndOverride() {
        val defaultTokens = ArcluneComponentTokens()
        assertThat(defaultTokens.miniPlayerHeight).isEqualTo(72.dp)
        assertThat(defaultTokens.bottomBarHeight).isEqualTo(72.dp)
        assertThat(defaultTokens.playerArtworkCornerRadius).isEqualTo(20.dp)
        assertThat(defaultTokens.miniPlayerArtworkSize).isEqualTo(56.dp)
        assertThat(defaultTokens.trackRowHeight).isEqualTo(56.dp)

        // Custom override behavior
        val customTokens = defaultTokens.copy(
            miniPlayerHeight = 80.dp,
            trackRowHeight = 64.dp
        )
        assertThat(customTokens.miniPlayerHeight).isEqualTo(80.dp)
        assertThat(customTokens.trackRowHeight).isEqualTo(64.dp)
        assertThat(customTokens.bottomBarHeight).isEqualTo(72.dp)
        assertThat(customTokens.miniPlayerArtworkSize).isEqualTo(56.dp)
    }

    /**
     * Relative luminance calculation per WCAG 2.1 specs.
     */
    private fun calculateContrastRatio(foreground: Color, background: Color): Double {
        fun luminance(c: Color): Double {
            fun component(channel: Float): Double {
                val sRGB = channel.toDouble()
                return if (sRGB <= 0.03928) sRGB / 12.92 else Math.pow((sRGB + 0.055) / 1.055, 2.4)
            }
            val r = component(foreground.red)
            val g = component(foreground.green)
            val b = component(foreground.blue)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        fun bgLuminance(c: Color): Double {
            fun component(channel: Float): Double {
                val sRGB = channel.toDouble()
                return if (sRGB <= 0.03928) sRGB / 12.92 else Math.pow((sRGB + 0.055) / 1.055, 2.4)
            }
            val r = component(c.red)
            val g = component(c.green)
            val b = component(c.blue)
            return 0.2126 * r + 0.7152 * g + 0.0722 * b
        }

        val l1 = max(luminance(foreground), bgLuminance(background))
        val l2 = min(luminance(foreground), bgLuminance(background))
        return (l1 + 0.05) / (l2 + 0.05)
    }
}
