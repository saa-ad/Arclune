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
    fun normalizeDurationMs_underTenThousandTreatedAsSeconds() {
        // 120 seconds -> 120,000 ms (2 minutes)
        assertThat(TimeUtils.normalizeDurationMs(120L)).isEqualTo(120_000L)
        // 9999 seconds -> 9,999,000 ms
        assertThat(TimeUtils.normalizeDurationMs(9999L)).isEqualTo(9_999_000L)
    }

    @Test
    fun normalizeDurationMs_tenThousandOrMoreTreatedAsMilliseconds() {
        // 10,000 ms -> 10,000 ms (10 seconds)
        assertThat(TimeUtils.normalizeDurationMs(10_000L)).isEqualTo(10_000L)
        // 215,000 ms -> 215,000 ms (3m 35s)
        assertThat(TimeUtils.normalizeDurationMs(215_000L)).isEqualTo(215_000L)
    }

    @Test
    fun normalizeDurationMs_zeroOrNegative_returnsZero() {
        assertThat(TimeUtils.normalizeDurationMs(0L)).isEqualTo(0L)
        assertThat(TimeUtils.normalizeDurationMs(-50L)).isEqualTo(0L)
    }

    @Test
    fun formatDuration_withSecondsInput_formatsCorrectly() {
        // 125 seconds = 2:05
        assertThat(TimeUtils.formatDuration(125L)).isEqualTo("2:05")
    }

    @Test
    fun formatSize_bytes() {
        assertThat(TimeUtils.formatSize(512)).isEqualTo("512.0 B")
        assertThat(TimeUtils.formatSize(1024 * 1024 * 5)).isEqualTo("5.0 MB")
    }
}
