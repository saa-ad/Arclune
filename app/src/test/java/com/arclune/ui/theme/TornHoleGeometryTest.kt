package com.arclune.ui.theme

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Contract for the deterministic torn-opening geometry behind
 * [SketchTornFrame]. The tear must be irregular but controlled and, above
 * all, stable: identical on every frame, every size, every launch — never
 * runtime-random.
 */
class TornHoleGeometryTest {

    @Test
    fun radii_areDeterministic() {
        assertThat(tornHoleRadii().toList()).containsExactlyElementsIn(tornHoleRadii().toList())
    }

    @Test
    fun radii_stayWithinControlledBounds() {
        for (radius in tornHoleRadii()) {
            assertThat(radius).isAtLeast(0.6f)
            assertThat(radius).isAtMost(1.4f)
        }
    }

    @Test
    fun radii_areIrregularButNotWild() {
        val radii = tornHoleRadii()
        assertThat(radii.size).isAtLeast(32)
        val spread = radii.max() - radii.min()
        assertThat(spread).isGreaterThan(0.1f)
        assertThat(spread).isLessThan(0.8f)
    }

    @Test
    fun radii_respectRequestedSteps() {
        assertThat(tornHoleRadii(steps = 48)).hasLength(48)
    }
}
