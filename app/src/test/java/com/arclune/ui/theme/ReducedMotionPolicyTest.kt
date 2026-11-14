package com.arclune.ui.theme

import androidx.compose.animation.core.TweenSpec
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Pass 6 — focused policy tests for [ReducedMotionPolicy].
 *
 * Verifies durations/specs only; no rendering-frame assertions.
 */
class ReducedMotionPolicyTest {

    private fun durationOf(spec: Any): Int {
        val tween = spec as TweenSpec<*>
        return tween.durationMillis
    }

    @Test
    fun normalMode_peerUses220ms() {
        assertThat(ReducedMotionPolicy.peerDurationMillis(false)).isEqualTo(220)
        assertThat(durationOf(ReducedMotionPolicy.peerEnterSpec(false))).isEqualTo(220)
        assertThat(durationOf(ReducedMotionPolicy.peerExitSpec(false))).isEqualTo(220)
    }

    @Test
    fun normalMode_playerUses300And200ms() {
        assertThat(ReducedMotionPolicy.playerEnterMillis(false)).isEqualTo(300)
        assertThat(ReducedMotionPolicy.playerExitMillis(false)).isEqualTo(200)
        assertThat(durationOf(ReducedMotionPolicy.playerEnterSpec(false))).isEqualTo(300)
        assertThat(durationOf(ReducedMotionPolicy.playerExitSpec(false))).isEqualTo(200)
        assertThat(durationOf(ReducedMotionPolicy.playerSlideEnterSpec(false))).isEqualTo(300)
        assertThat(durationOf(ReducedMotionPolicy.playerSlideExitSpec(false))).isEqualTo(200)
    }

    @Test
    fun normalMode_detailUses260And220ms() {
        assertThat(ReducedMotionPolicy.detailEnterMillis(false)).isEqualTo(260)
        assertThat(ReducedMotionPolicy.detailExitMillis(false)).isEqualTo(220)
        assertThat(durationOf(ReducedMotionPolicy.detailEnterSpec(false))).isEqualTo(260)
        assertThat(durationOf(ReducedMotionPolicy.detailExitSpec(false))).isEqualTo(220)
    }

    @Test
    fun reducedMotion_peerDoesNotUseFull500ms() {
        assertThat(ReducedMotionPolicy.peerDurationMillis(true)).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.peerEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.peerExitSpec(true))).isEqualTo(0)
    }

    @Test
    fun reducedMotion_playerIsMinimized() {
        assertThat(ReducedMotionPolicy.playerEnterMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.playerExitMillis(true)).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerExitSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerSlideEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.playerSlideExitSpec(true))).isEqualTo(0)
    }

    @Test
    fun reducedMotion_detailIsMinimized() {
        assertThat(ReducedMotionPolicy.detailEnterMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.detailExitMillis(true)).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.detailEnterSpec(true))).isEqualTo(0)
        assertThat(durationOf(ReducedMotionPolicy.detailExitSpec(true))).isEqualTo(0)
    }

    @Test
    fun policy_isDeterministic_normalModeUnaffectedByReducedQueries() {
        // Interleaved calls must not leak state; normal values stay locked.
        assertThat(ReducedMotionPolicy.peerDurationMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.peerDurationMillis(false)).isEqualTo(220)
        assertThat(ReducedMotionPolicy.playerEnterMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.playerEnterMillis(false)).isEqualTo(300)
        assertThat(ReducedMotionPolicy.playerExitMillis(true)).isEqualTo(0)
        assertThat(ReducedMotionPolicy.playerExitMillis(false)).isEqualTo(200)
    }

    @Test
    fun animationScale_zeroIsReduced_nonZeroIsNot() {
        assertThat(ReducedMotionPolicy.isReducedAnimationScale(0f)).isTrue()
        assertThat(ReducedMotionPolicy.isReducedAnimationScale(1f)).isFalse()
        assertThat(ReducedMotionPolicy.isReducedAnimationScale(0.5f)).isFalse()
    }
}
