package com.arclune.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.tween

/**
 * Pass 6 — centralized reduced-motion policy.
 *
 * Single source of truth mapping the system reduced-motion boolean to the
 * concrete animation specs used where a [CompositionLocal] cannot be read
 * directly (notably `NavHost` enter/exit lambdas, which are not `@Composable`).
 *
 * Composable call sites that CAN read [ArcluneTheme.isReducedMotion] keep
 * reading that CompositionLocal; navigation call sites capture the boolean
 * once in the `@Composable` scope and delegate to this policy so the
 * decision logic lives in exactly one testable place.
 *
 * Normal-mode durations are LOCKED mirrors of the accepted values:
 * - peer navigation = 500 ms (NavHost-level fade, Pass 5)
 * - Player enter = 300 ms / exit = 200 ms ([ArcluneMotion.enter]/[exit])
 *
 * Do NOT change these normal-mode values here; change them only via an
 * explicit roadmap pass. [ArcluneMotion] in Type.kt remains the canonical
 * token holder — the constants below must stay in sync with it.
 */
object ReducedMotionPolicy {
    // Phase 2 tuned peer transition: snappy 220 ms curve (200-250ms spec range)
    const val PEER_DURATION_MILLIS = 220
    const val PLAYER_ENTER_MILLIS = 300
    const val PLAYER_EXIT_MILLIS = 200
    const val DETAIL_ENTER_MILLIS = 260
    const val DETAIL_EXIT_MILLIS = 220

    /**
     * Platform source-of-truth predicate.
     *
     * `Settings.Global.ANIMATOR_DURATION_SCALE == 0` is what the system
     * Accessibility "Remove animations" toggle produces. Any non-zero scale
     * (including the default 1) means normal motion.
     */
    fun isReducedAnimationScale(scale: Float): Boolean = scale == 0f

    fun peerDurationMillis(reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else PEER_DURATION_MILLIS

    fun playerEnterMillis(reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else PLAYER_ENTER_MILLIS

    fun playerExitMillis(reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else PLAYER_EXIT_MILLIS

    fun detailEnterMillis(reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else DETAIL_ENTER_MILLIS

    fun detailExitMillis(reducedMotion: Boolean): Int =
        if (reducedMotion) 0 else DETAIL_EXIT_MILLIS

    fun peerEnterSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        if (reducedMotion) tween(0) else tween(PEER_DURATION_MILLIS, easing = androidx.compose.animation.core.FastOutSlowInEasing)

    fun peerExitSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        if (reducedMotion) tween(0) else tween(PEER_DURATION_MILLIS, easing = androidx.compose.animation.core.FastOutSlowInEasing)

    fun playerEnterSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        tween(playerEnterMillis(reducedMotion))

    fun playerExitSpec(reducedMotion: Boolean): FiniteAnimationSpec<Float> =
        tween(playerExitMillis(reducedMotion))

    fun playerSlideEnterSpec(reducedMotion: Boolean): FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        if (reducedMotion) tween(0) else tween(PLAYER_ENTER_MILLIS, easing = androidx.compose.animation.core.FastOutSlowInEasing)

    fun playerSlideExitSpec(reducedMotion: Boolean): FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        if (reducedMotion) tween(0) else tween(PLAYER_EXIT_MILLIS, easing = androidx.compose.animation.core.FastOutSlowInEasing)

    fun detailEnterSpec(reducedMotion: Boolean): FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        if (reducedMotion) tween(0) else tween(DETAIL_ENTER_MILLIS, easing = androidx.compose.animation.core.FastOutSlowInEasing)

    fun detailExitSpec(reducedMotion: Boolean): FiniteAnimationSpec<androidx.compose.ui.unit.IntOffset> =
        if (reducedMotion) tween(0) else tween(DETAIL_EXIT_MILLIS, easing = androidx.compose.animation.core.FastOutSlowInEasing)
}
