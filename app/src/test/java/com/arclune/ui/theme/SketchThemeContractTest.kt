package com.arclune.ui.theme

import androidx.compose.ui.graphics.Color
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression protection for the Sketch theme contract.
 *
 * Pins the variant identity, the paper/ink palette, and the scheme
 * selection as pure data (no composition harness needed). Rendering
 * optimizations (cached texture tile, size-cached strokes, static paper
 * cards) must never change these foundations — and Crimson/Midnight
 * schemes are asserted untouched alongside.
 */
class SketchThemeContractTest {

    @Test
    fun sketchVariant_identityIsStable() {
        assertThat(ArcluneThemeVariant.SKETCH.id).isEqualTo("sketch")
        assertThat(ArcluneThemeVariant.SKETCH.displayName).isEqualTo("Sketch")
        assertThat(ArcluneThemeVariant.SKETCH.defaultDarkTheme).isFalse()
    }

    @Test
    fun sketchLight_isPaperWithGraphite() {
        val scheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.SKETCH, isDark = false)
        assertThat(scheme.primaryBg).isEqualTo(Color(0xFFFDFBF7))
        assertThat(scheme.ink).isEqualTo(Color(0xFF1A1815))
        // Graphite pencil/ink accents — no green.
        assertThat(scheme.accent).isEqualTo(Color(0xFF333338))
        assertThat(scheme.accentBright).isEqualTo(Color(0xFF5B5B63))
        assertThat(scheme.deep).isEqualTo(Color(0xFF1E1E22))
        assertThat(scheme.paperLine).isEqualTo(Color(0xFFE8E3DC))
    }

    @Test
    fun sketchDark_isInkWithGraphiteAccent() {
        val scheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.SKETCH, isDark = true)
        assertThat(scheme.primaryBg).isEqualTo(Color(0xFF1A1815))
        assertThat(scheme.primaryText).isEqualTo(Color(0xFFFDFBF7))
        assertThat(scheme.accent).isEqualTo(Color(0xFFB9B9C2))
    }

    @Test
    fun crimsonScheme_unchanged() {
        val scheme = ArcluneColorScheme.getScheme(ArcluneThemeVariant.CRIMSON, isDark = true)
        assertThat(scheme.primaryBg).isEqualTo(Color(0xFF121113))
        assertThat(scheme.accent).isEqualTo(Color(0xFFC2183A))
    }

    @Test
    fun themeConfig_defaultsCarryNoSketchBehavior() {
        val defaults = ArcluneThemeConfig()
        assertThat(defaults.usePaperTexture).isFalse()
        assertThat(defaults.useSketchOutlines).isFalse()
        assertThat(defaults.variant).isEqualTo(ArcluneThemeVariant.CRIMSON)
    }
}
