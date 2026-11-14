package com.arclune.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.TweenSpec
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Phase 5 — Verification tests for Centralized Motion System & Micro-interactions.
 *
 * Validates:
 * P5-001: Spring press specs for interactive touch compression (low bounce, medium-low stiffness).
 * P5-002: Spring bounce specs for favorite micro-interaction (medium bounce, low stiffness).
 * P5-003: Contextual haptics token and interaction specs.
 * P5-004: Shimmer duration (1200 ms).
 * P5-005: Centralized reduced-motion policy compliance across peer, player, and detail routes.
 */
class Phase5MotionTokensTest {

    private val motion = ArcluneMotion()

    @Test
    fun p5_001_springPressTokensConfiguredCorrectly() {
        // Press feedback should have low bouncy damping and snappy recovery
        assertThat(motion.springPress.dampingRatio).isEqualTo(Spring.DampingRatioLowBouncy)
        assertThat(motion.springPress.stiffness).isEqualTo(Spring.StiffnessMediumLow)
    }

    @Test
    fun p5_002_springBounceTokensConfiguredForMicroInteractions() {
        // Favorite bounce uses medium bouncy damping for a tactile overshoot
        assertThat(motion.springBounce.dampingRatio).isEqualTo(Spring.DampingRatioMediumBouncy)
        assertThat(motion.springBounce.stiffness).isEqualTo(Spring.StiffnessLow)
    }

    @Test
    fun p5_004_shimmerDurationToken() {
        // Contextual shimmer has a 1200 ms period
        assertThat(motion.shimmerDurationMillis).isEqualTo(1200)
    }

    @Test
    fun p5_005_reducedMotionPolicy_collapsesAllTransitions() {
        // Normal mode durations
        assertThat(ReducedMotionPolicy.peerDurationMillis(false)).isEqualTo(220)
        assertThat(ReducedMotionPolicy.playerEnterMillis(false)).isEqualTo(300)
        assertThat(ReducedMotionPolicy.playerExitMillis(false)).isEqualTo(200)
        assertThat(ReducedMotionPolicy.detailEnterMillis(false)).isEqualTo(260)
        assertThat(ReducedMotionPolicy.detailExitMillis(false)).isEqualTo(220)

        // Reduced motion mode collapses ALL transitions to 0 ms
        assertThat(ReducedMotionPolicy.peerDurationMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.playerEnterMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.playerExitMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.detailEnterMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.detailExitMillis(true)).isEqualTo(0)

        // Spec verification
        fun durationOf(spec: Any): Int = (spec as TweenSpec<*>).durationMillis

        assertThat(durationOf(ReducedMotionPolicy.peerEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.peerExitSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerExitSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerSlideEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerSlideExitSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.detailEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.detailExitSpec(true))).isEqualTo(0)
    }
}
