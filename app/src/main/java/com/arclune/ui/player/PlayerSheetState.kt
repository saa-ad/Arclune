package com.arclune.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Velocity
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Target state representation for the unified player sheet.
 */
enum class PlayerSheetValue {
    COLLAPSED,
    EXPANDED
}

/**
 * State holder and gesture coordinator for the unified persistent expandable player sheet.
 *
 * Coordinates:
 * 1. 1:1 direct finger-following translation during upward and downward drags.
 * 2. Velocity-aware settling with damped spring physics and stable thresholds.
 * 3. Nested scrolling: downward drag at content top boundary transitions seamlessly into sheet collapse.
 * 4. Interruption and reverse-direction continuity without stale offsets.
 * 5. Reduced-motion instantaneous snapping.
 */
@Stable
class PlayerSheetState(
    val coroutineScope: CoroutineScope,
    val initialExpanded: Boolean = false,
    var isReducedMotion: Boolean = false
) {
    /** Whether the resting offset bounds have been initialized by layout measurement. */
    var hasInitialized: Boolean by androidx.compose.runtime.mutableStateOf(false)
        internal set

    /** Active animation or settling job to avoid race conditions. */
    private var activeJob: Job? = null

    /** Target resting value: [PlayerSheetValue.COLLAPSED] or [PlayerSheetValue.EXPANDED]. */
    var targetValue: PlayerSheetValue by androidx.compose.runtime.mutableStateOf(
        if (initialExpanded) PlayerSheetValue.EXPANDED else PlayerSheetValue.COLLAPSED
    )
        internal set

    /**
     * Whether downward nested scroll dismissal is enabled.
     * Enabled only at the top boundary of MAIN mode; disabled during content scrolling & in LYRICS.
     */
    var allowNestedDismiss: Boolean by androidx.compose.runtime.mutableStateOf(false)

    /**
     * Vertical translation offset in pixels.
     * 0f = Fully expanded (Full Player).
     * [maxOffsetY] = Collapsed resting position (Mini-Player docked).
     */
    val animatableOffset: Animatable<Float, AnimationVector1D> = Animatable(0f)

    /** Maximum downward offset in pixels when collapsed. */
    var maxOffsetY: Float by mutableFloatStateOf(0f)
        internal set

    /**
     * Current expansion progress from 0.0f (fully collapsed / mini) to 1.0f (fully expanded / full).
     */
    val progress: Float
        get() {
            if (!hasInitialized) return if (initialExpanded) 1f else 0f
            val max = maxOffsetY
            if (max <= 0f) return if (animatableOffset.value == 0f) 1f else 0f
            return (1f - (animatableOffset.value / max)).coerceIn(0f, 1f)
        }

    val isExpanded: Boolean
        get() = progress >= 0.98f

    val isCollapsed: Boolean
        get() = progress <= 0.02f

    /** Spring spec for natural settling: snappy and damped (zero oscillation bounce). */
    val settleSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /**
     * Initializes the sheet offset once the layout bounds are measured.
     */
    fun initialize(maxOffset: Float) {
        maxOffsetY = maxOffset
        if (!hasInitialized) {
            hasInitialized = true
            val shouldStartExpanded = initialExpanded || targetValue == PlayerSheetValue.EXPANDED
            targetValue = if (shouldStartExpanded) PlayerSheetValue.EXPANDED else PlayerSheetValue.COLLAPSED
            activeJob?.cancel()
            activeJob = coroutineScope.launch {
                animatableOffset.snapTo(if (shouldStartExpanded) 0f else maxOffset)
            }
        }
    }

    /**
     * Dynamically updates the resting collapsed bounds when layout or insets change,
     * ensuring resting mini-players never retain stale offsets or distorted geometry.
     */
    fun updateBounds(newMaxOffset: Float) {
        maxOffsetY = newMaxOffset
        if (targetValue == PlayerSheetValue.COLLAPSED || isCollapsed || progress <= 0.05f) {
            activeJob?.cancel()
            activeJob = coroutineScope.launch {
                animatableOffset.snapTo(newMaxOffset)
            }
        }
    }

    /**
     * Expands the player sheet to full screen.
     */
    fun expand() {
        targetValue = PlayerSheetValue.EXPANDED
        activeJob?.cancel()
        activeJob = coroutineScope.launch {
            if (isReducedMotion) {
                animatableOffset.snapTo(0f)
            } else {
                animatableOffset.animateTo(0f, animationSpec = settleSpring)
            }
        }
    }

    /**
     * Collapses the player sheet to the mini-player docked position.
     */
    fun collapse() {
        targetValue = PlayerSheetValue.COLLAPSED
        activeJob?.cancel()
        activeJob = coroutineScope.launch {
            val target = maxOffsetY
            if (isReducedMotion) {
                animatableOffset.snapTo(target)
            } else {
                animatableOffset.animateTo(target, animationSpec = settleSpring)
            }
        }
    }

    /**
     * Directly snaps the offset during 1:1 finger dragging.
     */
    fun dragBy(delta: Float) {
        activeJob?.cancel()
        activeJob = coroutineScope.launch {
            val target = (animatableOffset.value + delta).coerceIn(0f, maxOffsetY)
            animatableOffset.snapTo(target)
        }
    }

    /**
     * Settles the sheet upon finger release based on displacement and release velocity.
     *
     * Downward velocity > 800 dp/s triggers collapse; upward velocity < -800 dp/s triggers expansion.
     * Otherwise, releases past the 40% threshold expand, while releases below 40% collapse.
     */
    fun settle(velocity: Float = 0f) {
        activeJob?.cancel()
        activeJob = coroutineScope.launch {
            val target = when {
                velocity > 800f -> {
                    targetValue = PlayerSheetValue.COLLAPSED
                    maxOffsetY
                }
                velocity < -800f -> {
                    targetValue = PlayerSheetValue.EXPANDED
                    0f
                }
                progress >= 0.40f -> {
                    targetValue = PlayerSheetValue.EXPANDED
                    0f
                }
                else -> {
                    targetValue = PlayerSheetValue.COLLAPSED
                    maxOffsetY
                }
            }

            if (isReducedMotion) {
                animatableOffset.snapTo(target)
            } else {
                animatableOffset.animateTo(
                    targetValue = target,
                    initialVelocity = velocity,
                    animationSpec = settleSpring
                )
            }
        }
    }

    /**
     * Nested scroll connection integrating child vertical content scrolling with sheet dismissal.
     *
     * Handles:
     * 1. Expanding the sheet first when user scrolls upward on a partially expanded sheet.
     * 2. Bounded elastic pull only when allowed at the MAIN boundary.
     * 3. Prevents general child content scrolling (lyrics, tracks) from minimizing the player.
     * 4. Guaranteed settling on fling or release to prevent getting stuck.
     */
    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val delta = available.y
            // If the sheet is partially open (not fully expanded), upward drag expands the sheet first
            if (delta < 0 && animatableOffset.value > 0f) {
                val previous = animatableOffset.value
                val newOffset = (previous + delta).coerceAtLeast(0f)
                val consumed = newOffset - previous
                dragBy(consumed)
                return Offset(0f, consumed)
            }
            return Offset.Zero
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            val delta = available.y
            // Child content scrolling must not minimize the Full Player.
            // Downward nested scroll dismissal is only permitted when allowNestedDismiss is true
            // (i.e. at the top of the MAIN screen boundary).
            if (allowNestedDismiss && delta > 0 && available.y > 0) {
                val previous = animatableOffset.value
                val dampedDelta = computeElasticOverscroll(delta, 0.003f)
                val newOffset = (previous + dampedDelta).coerceAtMost(maxOffsetY)
                val consumedDelta = newOffset - previous
                dragBy(consumedDelta)
                return Offset(0f, consumedDelta)
            }
            return Offset.Zero
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            // If the sheet is in mid-drag, consume the fling to settle the sheet
            if (animatableOffset.value > 0f && animatableOffset.value < maxOffsetY) {
                settle(available.y)
                return available
            }
            return Velocity.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            // Settle reliably on release if sheet was displaced via allowNestedDismiss
            if (allowNestedDismiss && animatableOffset.value > 0f) {
                settle(available.y)
                return available
            }
            return Velocity.Zero
        }
    }
}

/**
 * Creates and remembers a [PlayerSheetState] bound to the current composition.
 */
@Composable
fun rememberPlayerSheetState(
    initialExpanded: Boolean = false,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
): PlayerSheetState {
    val coroutineScope = rememberCoroutineScope()
    var savedExpanded by androidx.compose.runtime.saveable.rememberSaveable(initialExpanded) {
        androidx.compose.runtime.mutableStateOf(initialExpanded)
    }
    val state = remember(initialExpanded) {
        PlayerSheetState(
            coroutineScope = coroutineScope,
            initialExpanded = savedExpanded,
            isReducedMotion = isReducedMotion
        )
    }
    state.isReducedMotion = isReducedMotion
    androidx.compose.runtime.LaunchedEffect(state.targetValue) {
        savedExpanded = state.targetValue == PlayerSheetValue.EXPANDED
    }
    return state
}

/**
 * Damped elastic resistance formula for boundary overscroll.
 */
fun computeElasticOverscroll(rawOffset: Float, resistanceFactor: Float = 0.003f): Float {
    if (rawOffset == 0f) return 0f
    val sign = if (rawOffset > 0) 1f else -1f
    val absVal = abs(rawOffset)
    return sign * (absVal / (1f + absVal * resistanceFactor))
}
