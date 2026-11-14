package com.arclune.ui.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Contract for the approved Sketch raster framing geometry.
 *
 * The centered artwork window placed BEHIND each torn-paper asset must fully
 * cover the asset's transparent opening with margin on every side, so the
 * torn lip overlaps the artwork like a real mount instead of leaking the
 * background through gaps.
 *
 * Hole fractions were measured from the genuine PNG alpha channels; the
 * window fractions are the SketchAssets.kt framing choice.
 */
class SketchAssetGeometryTest {

    @Test
    fun holes_areWellFormed() {
        assertThat(SketchAssetGeometry.PLAYER_HOLE_LEFT)
            .isLessThan(SketchAssetGeometry.PLAYER_HOLE_RIGHT)
        assertThat(SketchAssetGeometry.PLAYER_HOLE_TOP)
            .isLessThan(SketchAssetGeometry.PLAYER_HOLE_BOTTOM)
        assertThat(SketchAssetGeometry.ALBUM_HOLE_LEFT)
            .isLessThan(SketchAssetGeometry.ALBUM_HOLE_RIGHT)
        assertThat(SketchAssetGeometry.ALBUM_HOLE_TOP)
            .isLessThan(SketchAssetGeometry.ALBUM_HOLE_BOTTOM)
    }

    @Test
    fun playerArtworkWindow_coversHoleWithLipMargin() {
        val half = SketchAssetGeometry.PLAYER_ARTWORK_FRACTION / 2f
        val left = 0.5f - half
        val right = 0.5f + half
        assertThat(left).isLessThan(SketchAssetGeometry.PLAYER_HOLE_LEFT)
        assertThat(right).isGreaterThan(SketchAssetGeometry.PLAYER_HOLE_RIGHT)
        assertThat(left).isLessThan(SketchAssetGeometry.PLAYER_HOLE_TOP)
        assertThat(right).isGreaterThan(SketchAssetGeometry.PLAYER_HOLE_BOTTOM)
        // Lip overlap of at least 3% on every side.
        assertThat(SketchAssetGeometry.PLAYER_HOLE_LEFT - left).isAtLeast(0.03f)
        assertThat(right - SketchAssetGeometry.PLAYER_HOLE_RIGHT).isAtLeast(0.03f)
        assertThat(SketchAssetGeometry.PLAYER_HOLE_TOP - left).isAtLeast(0.03f)
        assertThat(right - SketchAssetGeometry.PLAYER_HOLE_BOTTOM).isAtLeast(0.03f)
    }

    @Test
    fun albumArtworkWindow_coversHoleWithLipMargin() {
        val half = SketchAssetGeometry.ALBUM_ARTWORK_FRACTION / 2f
        val left = 0.5f - half
        val right = 0.5f + half
        assertThat(left).isLessThan(SketchAssetGeometry.ALBUM_HOLE_LEFT)
        assertThat(right).isGreaterThan(SketchAssetGeometry.ALBUM_HOLE_RIGHT)
        assertThat(left).isLessThan(SketchAssetGeometry.ALBUM_HOLE_TOP)
        assertThat(right).isGreaterThan(SketchAssetGeometry.ALBUM_HOLE_BOTTOM)
        // Lip overlap of at least 3% on every side.
        assertThat(SketchAssetGeometry.ALBUM_HOLE_LEFT - left).isAtLeast(0.03f)
        assertThat(right - SketchAssetGeometry.ALBUM_HOLE_RIGHT).isAtLeast(0.03f)
        assertThat(SketchAssetGeometry.ALBUM_HOLE_TOP - left).isAtLeast(0.03f)
        assertThat(right - SketchAssetGeometry.ALBUM_HOLE_BOTTOM).isAtLeast(0.03f)
    }
}
