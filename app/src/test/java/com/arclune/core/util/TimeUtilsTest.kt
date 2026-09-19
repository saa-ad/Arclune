package com.arclune.core.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class TimeUtilsTest {

    @Test
    fun formatDuration_underOneMinute() {
        assertThat(TimeUtils.formatDuration(45_000)).isEqualTo("0:45")
    }

    @Test
    fun formatDuration_multipleMinutes() {
        assertThat(TimeUtils.formatDuration(215_000)).isEqualTo("3:35")
    }

    @Test
    fun formatDuration_overOneHour() {
        assertThat(TimeUtils.formatDuration(3665_000)).isEqualTo("1:01:05")
    }

    @Test
    fun formatDuration_negativeOrZero() {
        assertThat(TimeUtils.formatDuration(0)).isEqualTo("0:00")
        assertThat(TimeUtils.formatDuration(-100)).isEqualTo("0:00")
    }

    @Test
    fun formatDurationPadded_standard() {
        assertThat(TimeUtils.formatDurationPadded(65_000)).isEqualTo("01:05")
    }

    @Test
    fun formatSize_bytes() {
        assertThat(TimeUtils.formatSize(512)).isEqualTo("512.0 B")
        assertThat(TimeUtils.formatSize(1024 * 1024 * 5)).isEqualTo("5.0 MB")
    }
}
