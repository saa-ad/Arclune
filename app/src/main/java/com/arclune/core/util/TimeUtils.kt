package com.arclune.core.util

import java.util.Locale
import java.util.concurrent.TimeUnit

object TimeUtils {

    /**
     * Normalizes a duration value into milliseconds.
     * If duration is under 10,000 (and > 0), it is treated as seconds and multiplied by 1000.
     * Otherwise, it is treated as already in milliseconds.
     */
    fun normalizeDurationMs(duration: Long): Long {
        if (duration <= 0L) return 0L
        return if (duration < 10000L) {
            duration * 1000L
        } else {
            duration
        }
    }

    /**
     * Formats duration in milliseconds into "m:ss" or "h:mm:ss".
     * Automatically normalizes seconds to milliseconds if needed.
     */
    fun formatDuration(durationMs: Long): String {
        val normalized = normalizeDurationMs(durationMs)
        if (normalized <= 0L) return "0:00"
        val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(normalized)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60

        return if (hours > 0) {
            String.format(Locale.getDefault(), "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
        }
    }

    /**
     * Formats duration in milliseconds into "mm:ss".
     */
    fun formatDurationPadded(durationMs: Long): String {
        val normalized = normalizeDurationMs(durationMs)
        if (normalized <= 0L) return "00:00"
        val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(normalized)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return String.format(Locale.getDefault(), "%02d:%02d", minutes, seconds)
    }

    /**
     * Sums known track durations (milliseconds) for playlist totals.
     *
     * Every hydrated playlist item contributes its canonical metadata duration —
     * downloaded, streamed-only, and favorite tracks alike. Duration is never
     * derived from local-file existence. Tracks with genuinely unknown durations
     * (`<= 0` after normalization) are skipped gracefully instead of breaking
     * the total; nothing is fabricated.
     */
    fun sumKnownDurationsMs(durationsMs: List<Long>): Long =
        durationsMs.sumOf { normalizeDurationMs(it).coerceAtLeast(0L) }

    /**
     * Formats a playlist total (milliseconds) as "48 min 32 sec", "45 sec",
     * or "1 hr 5 min". Returns "" when no known duration exists so callers can
     * fall back to a bare track count.
     */
    fun formatTotalDuration(durationMs: Long): String {
        val normalized = normalizeDurationMs(durationMs)
        if (normalized <= 0L) return ""
        val totalSeconds = TimeUnit.MILLISECONDS.toSeconds(normalized)
        val hours = totalSeconds / 3600
        val minutes = (totalSeconds % 3600) / 60
        val seconds = totalSeconds % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours hr $minutes min"
            hours > 0 -> "$hours hr"
            minutes > 0 -> "$minutes min $seconds sec"
            else -> "$seconds sec"
        }
    }

    fun formatSize(bytes: Long): String {
        if (bytes <= 0) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (Math.log10(bytes.toDouble()) / Math.log10(1024.0)).toInt()
        val formatted = bytes / Math.pow(1024.0, digitGroups.toDouble())
        return String.format(Locale.getDefault(), "%.1f %s", formatted, units[digitGroups])
    }
}
