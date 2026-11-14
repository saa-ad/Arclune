package com.arclune.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Sketch highlight must never fill a rounded surface over the paper texture:
 * selection state is line-art only (transparent fill + border). Other themes
 * keep their existing filled washes. Covers selected/unselected × Sketch/other.
 */
class SongRowTreatmentTest {

    private val accent = Color(0xFF8B0F1A)
    private val elevated = Color(0xFF201B1E)
    private val error = Color(0xFFD94F4F)
    private val inkLine = Color(0xFF8A8580)

    private fun treatment(
        isSketch: Boolean,
        isPlaying: Boolean = false,
        isSelected: Boolean = false,
        isMissing: Boolean = false
    ) = resolveSongRowTreatment(
        isSketch = isSketch,
        isPlaying = isPlaying,
        isSelected = isSelected,
        isMissing = isMissing,
        accent = accent,
        elevatedSurface = elevated,
        error = error,
        inkLine = inkLine
    )

    @Test
    fun sketch_unselected_isFullyTransparentWithoutBorder() {
        val t = treatment(isSketch = true)

        assertThat(t.backgroundColor).isEqualTo(Color.Transparent)
        assertThat(t.borderColor).isNull()
    }

    @Test
    fun sketch_selected_isTransparentWithLineArtBorder() {
        val t = treatment(isSketch = true, isSelected = true)

        // No filled surface to cut the paper texture — border only.
        assertThat(t.backgroundColor).isEqualTo(Color.Transparent)
        assertThat(t.borderColor).isEqualTo(inkLine.copy(alpha = 0.5f))
        assertThat(t.borderWidth).isEqualTo(1.dp)
    }

    @Test
    fun sketch_playing_isTransparentWithAccentBorder() {
        val t = treatment(isSketch = true, isPlaying = true)

        assertThat(t.backgroundColor).isEqualTo(Color.Transparent)
        assertThat(t.borderColor).isEqualTo(accent.copy(alpha = 0.6f))
        assertThat(t.borderWidth).isEqualTo(1.5.dp)
    }

    @Test
    fun sketch_missing_keepsErrorBorderWithoutFill() {
        val t = treatment(isSketch = true, isMissing = true)

        assertThat(t.backgroundColor).isEqualTo(Color.Transparent)
        assertThat(t.borderColor).isEqualTo(error.copy(alpha = 0.5f))
    }

    @Test
    fun otherTheme_selected_keepsFilledWash() {
        val t = treatment(isSketch = false, isSelected = true)

        assertThat(t.backgroundColor).isEqualTo(elevated.copy(alpha = 0.5f))
        assertThat(t.borderColor).isNull()
    }

    @Test
    fun otherTheme_playing_keepsAccentWashAndBorder() {
        val t = treatment(isSketch = false, isPlaying = true)

        assertThat(t.backgroundColor).isEqualTo(accent.copy(alpha = 0.08f))
        assertThat(t.borderColor).isEqualTo(accent.copy(alpha = 0.6f))
    }

    @Test
    fun otherTheme_unselected_isTransparentWithoutBorder() {
        val t = treatment(isSketch = false)

        assertThat(t.backgroundColor).isEqualTo(Color.Transparent)
        assertThat(t.borderColor).isNull()
    }

    @Test
    fun missing_takesPrecedenceOverPlayingAndSelected() {
        val t = treatment(isSketch = true, isPlaying = true, isSelected = true, isMissing = true)

        assertThat(t.borderColor).isEqualTo(error.copy(alpha = 0.5f))
    }
}
