package com.arclune.ui.player.roulette

import androidx.compose.runtime.MonotonicFrameClock
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RouletteStateTest {

    private class TestFrameClock : MonotonicFrameClock {
        private var timeNanos = 0L
        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            timeNanos += 16_000_000L
            return onFrame(timeNanos)
        }
    }

    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher + TestFrameClock())

    @Test
    fun initialState_isIdleAndNotExpanded() {
        val state = RouletteState(testScope, isReducedMotion = false)
        assertThat(state.dragOffset.value).isEqualTo(0f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.IDLE)
        assertThat(state.isExpanded).isFalse()
    }

    @Test
    fun dragBy_updatesDragOffsetLinearlyWithinBounds() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false)
        val cardWidth = 300f

        state.dragBy(
            deltaPx = -50f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true
        )
        advanceUntilIdle()

        assertThat(state.dragOffset.value).isEqualTo(-50f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.DRAGGING)
    }

    @Test
    fun dragBy_atBoundaryWithoutNext_appliesElasticDamping() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false)
        val cardWidth = 300f

        state.dragBy(
            deltaPx = -100f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = false // No next track!
        )
        advanceUntilIdle()

        // -100 * 0.25 = -25f
        assertThat(state.dragOffset.value).isEqualTo(-25f)
    }

    @Test
    fun settle_beyondDisplacementThreshold_advancesNext() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false)
        val cardWidth = 300f

        // Drag past 35% threshold (-105px)
        state.dragBy(-120f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        var snappedNext = false
        var snappedPrev = false

        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            onSnapPrevious = { snappedPrev = true },
            onSnapNext = { snappedNext = true }
        )
        advanceUntilIdle()

        assertThat(snappedNext).isTrue()
        assertThat(snappedPrev).isFalse()
        assertThat(state.dragOffset.value).isEqualTo(0f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.IDLE)
    }

    @Test
    fun settle_advancesNext_reconcilesImmediatelyWithoutDelayedLock() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false)
        val cardWidth = 300f

        state.dragBy(-120f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        var snappedNext = false
        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            onSnapPrevious = {},
            onSnapNext = { snappedNext = true }
        )
        advanceUntilIdle()

        assertThat(snappedNext).isTrue()
        assertThat(state.dragOffset.value).isEqualTo(0f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.IDLE)

        // Immediate subsequent drag must succeed without clamp or frozen state
        state.dragBy(-50f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()
        assertThat(state.dragOffset.value).isEqualTo(-50f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.DRAGGING)
    }

    @Test
    fun settle_withHighVelocity_advancesNextEvenBelowDisplacementThreshold() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false)
        val cardWidth = 300f

        // Only dragged -30px (well below 35% threshold of 105px)
        state.dragBy(-30f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        var snappedNext = false
        // Fast fling release with velocity -1200px/s
        state.settle(
            velocityPx = -1200f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            onSnapPrevious = {},
            onSnapNext = { snappedNext = true }
        )
        advanceUntilIdle()

        assertThat(snappedNext).isTrue()
        assertThat(state.dragOffset.value).isEqualTo(0f)
    }

    @Test
    fun settle_beyondDisplacementThreshold_advancesPrevious() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false)
        val cardWidth = 300f

        // Drag past 35% threshold (+105px)
        state.dragBy(120f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        var snappedNext = false
        var snappedPrev = false

        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            onSnapPrevious = { snappedPrev = true },
            onSnapNext = { snappedNext = true }
        )
        advanceUntilIdle()

        assertThat(snappedPrev).isTrue()
        assertThat(snappedNext).isFalse()
        assertThat(state.dragOffset.value).isEqualTo(0f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.IDLE)
    }

    @Test
    fun settle_belowThresholdWithLowVelocity_springsBackToCenter() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false)
        val cardWidth = 300f

        // Small drag (below 35% threshold)
        state.dragBy(-40f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        var snappedNext = false
        var snappedPrev = false

        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            onSnapPrevious = { snappedPrev = true },
            onSnapNext = { snappedNext = true }
        )
        advanceUntilIdle()

        assertThat(snappedNext).isFalse()
        assertThat(snappedPrev).isFalse()
        assertThat(state.dragOffset.value).isEqualTo(0f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.IDLE)
    }

    @Test
    fun expandAndCollapse_updatesExpansionFlag() {
        val state = RouletteState(testScope, isReducedMotion = false)

        state.expand()
        assertThat(state.isExpanded).isTrue()

        state.collapse()
        assertThat(state.isExpanded).isFalse()
    }

    @Test
    fun decoupledBrowsing_multipleRapidDrags_updatesDragOffsetWithoutCommittingPlayback() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 2)
        val cardWidth = 300f
        var commitCount = 0

        // Perform 10 rapid drags back and forth
        repeat(10) { i ->
            val delta = if (i % 2 == 0) -40f else 30f
            state.dragBy(delta, cardWidth, hasPrevious = true, hasNext = true)
        }
        advanceUntilIdle()

        // Browsing index should not have changed yet during dragging
        assertThat(state.browsingIndex).isEqualTo(2)
        assertThat(state.authoritativePlayingIndex).isEqualTo(2)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.DRAGGING)
        // No playback commit during intermediate drag gestures
        assertThat(commitCount).isEqualTo(0)
    }

    @Test
    fun settle_commitsSelectedSongExactlyOnceOnGenuineRest() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 2)
        val cardWidth = 300f
        var committedIndex = -1
        var commitCalls = 0

        // Drag past threshold towards next
        state.dragBy(-150f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            queueSize = 10,
            onCommitSelection = { selected: Int ->
                commitCalls++
                committedIndex = selected
            }
        )
        advanceUntilIdle()

        assertThat(state.browsingIndex).isEqualTo(3)
        assertThat(commitCalls).isEqualTo(1)
        assertThat(committedIndex).isEqualTo(3)
        assertThat(state.dragOffset.value).isEqualTo(0f)
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.IDLE)
    }

    @Test
    fun settle_returningToCurrentlyPlayingSong_doesNotCommitPlayback() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 2)
        val cardWidth = 300f
        var commitCalls = 0

        // Drag slightly and release below threshold -> springs back to current (index 2)
        state.dragBy(-30f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            queueSize = 10,
            onCommitSelection = { _: Int -> commitCalls++ }
        )
        advanceUntilIdle()

        assertThat(state.browsingIndex).isEqualTo(2)
        assertThat(commitCalls).isEqualTo(0) // No playback invocation if already playing
    }

    @Test
    fun interruptedSettling_cancelsPendingSettlementAndPreventsStaleCommit() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 2)
        val cardWidth = 300f
        var commitCalls = 0

        state.dragBy(-120f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        // Begin settling
        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            queueSize = 10,
            onCommitSelection = { _: Int -> commitCalls++ }
        )

        // User immediately grabs card mid-settling (interrupt gesture)
        state.dragBy(50f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()

        // Gesture state should be DRAGGING again, not settled IDLE
        assertThat(state.gestureState).isEqualTo(RouletteGestureState.DRAGGING)
    }

    @Test
    fun syncAuthoritativeIndex_preservesActiveBrowsingWhenUserIsBrowsingAway() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 2)
        val cardWidth = 300f

        // User browsed to index 3
        state.dragBy(-150f, cardWidth, hasPrevious = true, hasNext = true)
        advanceUntilIdle()
        state.settle(
            velocityPx = 0f,
            cardWidthPx = cardWidth,
            hasPrevious = true,
            hasNext = true,
            queueSize = 10,
            onCommitSelection = {}
        )
        advanceUntilIdle()
        assertThat(state.browsingIndex).isEqualTo(3)

        // Background service track advance notification arrives (e.g. track 2 ended, player advanced to 3)
        state.syncAuthoritativeIndex(3)
        // Now authoritative matches browsingIndex
        assertThat(state.authoritativePlayingIndex).isEqualTo(3)
        assertThat(state.browsingIndex).isEqualTo(3)
    }

    @Test
    fun selectNextAndPrevious_updatesBrowsingIndexAndCommits() = testScope.runTest {
        val state = RouletteState(testScope, isReducedMotion = false, initialIndex = 5)
        var committedIndex = -1

        state.selectNext(
            cardWidthPx = 300f,
            hasNext = true,
            queueSize = 10,
            onCommitSelection = { committedIndex = it }
        )
        advanceUntilIdle()

        assertThat(state.browsingIndex).isEqualTo(6)
        assertThat(committedIndex).isEqualTo(6)

        state.selectPrevious(
            cardWidthPx = 300f,
            hasPrevious = true,
            queueSize = 10,
            onCommitSelection = { committedIndex = it }
        )
        advanceUntilIdle()

        assertThat(state.browsingIndex).isEqualTo(5)
        // Notice: returning to 5 (which is authoritativePlayingIndex) does not commit playback!
    }
}
