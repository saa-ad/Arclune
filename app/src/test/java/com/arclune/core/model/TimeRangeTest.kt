package com.arclune.core.model

import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test

class TimeRangeTest {

    @Test
    fun timeRange_durationCalculation() {
        val range = TimeRange(1000L, 5000L)
        assertThat(range.durationMs).isEqualTo(4000L)
    }

    @Test
    fun timeRange_containsPosition() {
        val range = TimeRange(1000L, 5000L)
        assertThat(range.contains(1000L)).isTrue()
        assertThat(range.contains(3000L)).isTrue()
        assertThat(range.contains(5000L)).isTrue()
        assertThat(range.contains(999L)).isFalse()
        assertThat(range.contains(5001L)).isFalse()
    }

    @Test
    fun timeRange_invalidBounds_throwsException() {
        assertThrows(IllegalArgumentException::class.java) {
            TimeRange(-1L, 100L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            TimeRange(200L, 100L)
        }
    }
}
