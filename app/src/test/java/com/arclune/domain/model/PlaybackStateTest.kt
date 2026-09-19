package com.arclune.domain.model

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaybackStateTest {

    @Test
    fun playbackState_progressCalculation() {
        val state = PlaybackState(
            currentPositionMs = 30_000L,
            durationMs = 60_000L
        )
        assertThat(state.progress).isWithin(0.001f).of(0.5f)
    }

    @Test
    fun playbackState_zeroDuration_returnsZeroProgress() {
        val state = PlaybackState(
            currentPositionMs = 0L,
            durationMs = 0L
        )
        assertThat(state.progress).isEqualTo(0f)
    }

    @Test
    fun playbackState_positionExceedsDuration_clampsToOne() {
        val state = PlaybackState(
            currentPositionMs = 70_000L,
            durationMs = 60_000L
        )
        assertThat(state.progress).isEqualTo(1.0f)
    }
}
