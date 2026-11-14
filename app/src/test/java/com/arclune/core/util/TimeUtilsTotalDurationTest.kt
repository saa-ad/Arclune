package com.arclune.core.util

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression coverage for playlist total duration.
 *
 * Totals are computed from canonical hydrated metadata (downloaded,
 * streamed-only, and favorite tracks alike) — never from local-file
 * existence — and unknown durations are skipped gracefully.
 */
class TimeUtilsTotalDurationTest {

    @Test
    fun sumKnownDurations_downloadedOnly() {
        assertThat(TimeUtils.sumKnownDurationsMs(listOf(180_000L, 240_000L, 210_000L)))
            .isEqualTo(630_000L)
    }

    @Test
    fun sumKnownDurations_streamedOnly() {
        assertThat(TimeUtils.sumKnownDurationsMs(listOf(200_000L, 190_000L)))
            .isEqualTo(390_000L)
    }

    @Test
    fun sumKnownDurations_mixed() {
        assertThat(TimeUtils.sumKnownDurationsMs(listOf(180_000L, 200_000L, 190_000L, 210_000L)))
            .isEqualTo(780_000L)
    }

    @Test
    fun sumKnownDurations_skipsUnknownDurationsGracefully() {
        // Zero, negative, and missing metadata contribute nothing instead of
        // breaking the total — and nothing is fabricated for them.
        assertThat(TimeUtils.sumKnownDurationsMs(listOf(180_000L, 0L, -5L, 200_000L)))
            .isEqualTo(380_000L)
    }

    @Test
    fun sumKnownDurations_allUnknown_isZero() {
        assertThat(TimeUtils.sumKnownDurationsMs(listOf(0L, -1L))).isEqualTo(0L)
        assertThat(TimeUtils.sumKnownDurationsMs(emptyList())).isEqualTo(0L)
    }

    @Test
    fun formatTotalDuration_minutesAndSeconds() {
        // 12 songs example shape: "48 min 32 sec".
        assertThat(TimeUtils.formatTotalDuration(2_912_000L)).isEqualTo("48 min 32 sec")
    }

    @Test
    fun formatTotalDuration_secondsOnly() {
        assertThat(TimeUtils.formatTotalDuration(45_000L)).isEqualTo("45 sec")
    }

    @Test
    fun formatTotalDuration_hours() {
        assertThat(TimeUtils.formatTotalDuration(3_900_000L)).isEqualTo("1 hr 5 min")
        assertThat(TimeUtils.formatTotalDuration(3_600_000L)).isEqualTo("1 hr")
    }

    @Test
    fun formatTotalDuration_unknown_isBlankForBareCountFallback() {
        assertThat(TimeUtils.formatTotalDuration(0L)).isEmpty()
        assertThat(TimeUtils.formatTotalDuration(-10L)).isEmpty()
    }
}
