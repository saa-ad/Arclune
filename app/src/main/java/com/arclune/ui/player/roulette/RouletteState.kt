package com.arclune.ui.player.roulette

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.arclune.ui.theme.ArcluneTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * High-level gesture and animation state for the Coverflow roulette.
 */
enum class RouletteGestureState {
    IDLE,
    DRAGGING,
    SETTLING
}

/**
 * State coordinator and gesture physics model for the 3D Artwork Roulette.
 *
 * Implements decoupled local-selection architecture:
 * 1. Independent local [browsingIndex] decoupled from [authoritativePlayingIndex].
 * 2. Rapid intermediate gestures update only visual items without triggering playback.
 * 3. Commits to playback exactly once after the carousel genuinely settles at rest.
 * 4. Safe gesture interruption without stale animation frames or out-of-order commits.
 * 5. Instant snapping when reduced-motion preference is active.
 */
@Stable
class RouletteState(
    val coroutineScope: CoroutineScope,
    val isReducedMotion: Boolean = false,
    initialIndex: Int = 0
) {
    /** Local browsing index selected in the visual roulette carousel. */
    var browsingIndex: Int by mutableIntStateOf(initialIndex)
        internal set

    /** Authoritative queue index currently playing in the audio engine. */
    var authoritativePlayingIndex: Int by mutableIntStateOf(initialIndex)
        internal set

    /** Raw horizontal translation in pixels relative to center cover. */
    val dragOffset: Animatable<Float, AnimationVector1D> = Animatable(0f)

    /** Current interaction lifecycle state. */
    var gestureState: RouletteGestureState by mutableStateOf(RouletteGestureState.IDLE)
        internal set

    /** Whether the full-queue expanded roulette overlay is active. */
    var isExpanded: Boolean by mutableStateOf(false)
        internal set

    /** Active settling or transition coroutine job to prevent racing updates. */
    private var activeJob: Job? = null

    /** Active delayed commit job, cancelled immediately if the user touches the screen again. */
    private var activeCommitJob: Job? = null

    /** Snappy, damped settling spring with zero overshoot oscillation. */
    val settleSpring = spring<Float>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow
    )

    /**
     * Synchronizes authoritative playing index from ExoPlayer/QueueManager.
     * When resting at IDLE and not actively browsing a different song, aligns [browsingIndex].
     * Never interrupts active user dragging, settling, or deliberate browsing position.
     */
    fun syncAuthoritativeIndex(index: Int) {
        val wasInSync = browsingIndex == authoritativePlayingIndex
        authoritativePlayingIndex = index
        if (gestureState == RouletteGestureState.IDLE && (wasInSync || browsingIndex < 0)) {
            browsingIndex = index
        }
    }

    /**
     * Manually updates the browsing index (e.g. queue reorder).
     */
    fun setBrowsingIndexExplicitly(index: Int) {
        activeJob?.cancel()
        activeCommitJob?.cancel()
        browsingIndex = index
        coroutineScope.launch {
            dragOffset.snapTo(0f)
            gestureState = RouletteGestureState.IDLE
        }
    }

    /**
     * Continuous 1:1 finger dragging.
     * Applies elastic boundary resistance when dragging past the start or end of the queue.
     */
    fun dragBy(
        deltaPx: Float,
        cardWidthPx: Float,
        hasPrevious: Boolean,
        hasNext: Boolean
    ) {
        activeJob?.cancel()
        activeCommitJob?.cancel()
        gestureState = RouletteGestureState.DRAGGING
        coroutineScope.launch {
            val current = dragOffset.value
            val effectiveDelta = when {
                deltaPx > 0 && !hasPrevious && current >= 0 -> deltaPx * 0.25f // Damped right drag at queue start
                deltaPx < 0 && !hasNext && current <= 0 -> deltaPx * 0.25f     // Damped left drag at queue end
                else -> deltaPx
            }
            val maxBound = cardWidthPx * 1.25f
            val newOffset = (current + effectiveDelta).coerceIn(-maxBound, maxBound)
            dragOffset.snapTo(newOffset)
        }
    }

    /**
     * Settles the carousel on release onto the selected album cover.
     * Once the gesture settles, triggers playback immediately with zero artificial confirmation delay.
     */
    fun settle(
        velocityPx: Float,
        cardWidthPx: Float,
        hasPrevious: Boolean,
        hasNext: Boolean,
        onSnapPrevious: () -> Unit,
        onSnapNext: () -> Unit
    ) {
        activeJob?.cancel()
        activeCommitJob?.cancel()
        gestureState = RouletteGestureState.SETTLING

        activeJob = coroutineScope.launch {
            val current = dragOffset.value
            val threshold = cardWidthPx * 0.35f
            val velocityThreshold = 800f

            val shouldAdvanceNext = when {
                velocityPx < -velocityThreshold -> hasNext
                velocityPx > velocityThreshold -> false
                else -> current < -threshold && hasNext
            }
            val shouldAdvancePrev = when {
                velocityPx > velocityThreshold -> hasPrevious
                velocityPx < -velocityThreshold -> false
                else -> current > threshold && hasPrevious
            }

            val targetDelta = when {
                shouldAdvanceNext -> 1
                shouldAdvancePrev -> -1
                else -> 0
            }

            if (targetDelta != 0) {
                val targetOffset = if (targetDelta > 0) -cardWidthPx else cardWidthPx
                if (!isReducedMotion) {
                    dragOffset.animateTo(
                        targetValue = targetOffset,
                        initialVelocity = velocityPx,
                        animationSpec = settleSpring
                    )
                }
                browsingIndex = (browsingIndex + targetDelta).coerceAtLeast(0)
                if (targetDelta > 0) {
                    onSnapNext()
                } else {
                    onSnapPrevious()
                }
                dragOffset.snapTo(0f)
            } else {
                if (!isReducedMotion) {
                    dragOffset.animateTo(
                        targetValue = 0f,
                        initialVelocity = velocityPx,
                        animationSpec = settleSpring
                    )
                } else {
                    dragOffset.snapTo(0f)
                }
            }

            gestureState = RouletteGestureState.IDLE
        }
    }

    /**
     * Settles the carousel and commits selection without artificial delay.
     */
    fun settle(
        velocityPx: Float,
        cardWidthPx: Float,
        hasPrevious: Boolean,
        hasNext: Boolean,
        queueSize: Int = Int.MAX_VALUE,
        onCommitSelection: (Int) -> Unit
    ) {
        val initialIdx = browsingIndex
        settle(
            velocityPx = velocityPx,
            cardWidthPx = cardWidthPx,
            hasPrevious = hasPrevious,
            hasNext = hasNext,
            onSnapPrevious = {
                val nextIdx = (initialIdx - 1).coerceIn(0, (queueSize - 1).coerceAtLeast(0))
                browsingIndex = nextIdx
                onCommitSelection(nextIdx)
            },
            onSnapNext = {
                val nextIdx = (initialIdx + 1).coerceIn(0, (queueSize - 1).coerceAtLeast(0))
                browsingIndex = nextIdx
                onCommitSelection(nextIdx)
            }
        )
    }

    /**
     * Smoothly selects the next item (e.g. tap on right peek cover).
     */
    fun selectNext(
        cardWidthPx: Float,
        hasNext: Boolean,
        onSnapNext: () -> Unit
    ) {
        if (!hasNext) return
        activeJob?.cancel()
        activeCommitJob?.cancel()
        gestureState = RouletteGestureState.SETTLING
        activeJob = coroutineScope.launch {
            if (!isReducedMotion) {
                dragOffset.animateTo(
                    targetValue = -cardWidthPx,
                    animationSpec = settleSpring
                )
            }
            browsingIndex = (browsingIndex + 1).coerceAtLeast(0)
            onSnapNext()
            dragOffset.snapTo(0f)
            gestureState = RouletteGestureState.IDLE
        }
    }

    /**
     * Smoothly selects the next item (overload with commit selection).
     */
    fun selectNext(
        cardWidthPx: Float,
        hasNext: Boolean,
        queueSize: Int = Int.MAX_VALUE,
        onCommitSelection: (Int) -> Unit
    ) {
        val target = (browsingIndex + 1).coerceIn(0, (queueSize - 1).coerceAtLeast(0))
        selectNext(cardWidthPx, hasNext, onSnapNext = {
            onCommitSelection(target)
        })
    }

    /**
     * Smoothly selects the previous item (e.g. tap on left peek cover).
     */
    fun selectPrevious(
        cardWidthPx: Float,
        hasPrevious: Boolean,
        onSnapPrevious: () -> Unit
    ) {
        if (!hasPrevious) return
        activeJob?.cancel()
        activeCommitJob?.cancel()
        gestureState = RouletteGestureState.SETTLING
        activeJob = coroutineScope.launch {
            if (!isReducedMotion) {
                dragOffset.animateTo(
                    targetValue = cardWidthPx,
                    animationSpec = settleSpring
                )
            }
            browsingIndex = (browsingIndex - 1).coerceAtLeast(0)
            onSnapPrevious()
            dragOffset.snapTo(0f)
            gestureState = RouletteGestureState.IDLE
        }
    }

    /**
     * Smoothly selects the previous item (overload with commit selection).
     */
    fun selectPrevious(
        cardWidthPx: Float,
        hasPrevious: Boolean,
        queueSize: Int = Int.MAX_VALUE,
        onCommitSelection: (Int) -> Unit
    ) {
        val target = (browsingIndex - 1).coerceIn(0, (queueSize - 1).coerceAtLeast(0))
        selectPrevious(cardWidthPx, hasPrevious, onSnapPrevious = {
            onCommitSelection(target)
        })
    }

    /**
     * Programmatically resets the offset back to resting 0f.
     */
    fun resetOffset() {
        activeJob?.cancel()
        activeCommitJob?.cancel()
        coroutineScope.launch {
            dragOffset.snapTo(0f)
            gestureState = RouletteGestureState.IDLE
        }
    }

    /**
     * Expands into the full-queue carousel overlay.
     */
    fun expand() {
        isExpanded = true
    }

    /**
     * Collapses back to the normal player view.
     */
    fun collapse() {
        isExpanded = false
    }
}

/**
 * Creates and remembers a [RouletteState] instance bound to the composition.
 */
@Composable
fun rememberRouletteState(
    initialIndex: Int = 0,
    isReducedMotion: Boolean = ArcluneTheme.isReducedMotion
): RouletteState {
    val coroutineScope = rememberCoroutineScope()
    return remember(isReducedMotion) {
        RouletteState(
            coroutineScope = coroutineScope,
            isReducedMotion = isReducedMotion,
            initialIndex = initialIndex
        )
    }
}
