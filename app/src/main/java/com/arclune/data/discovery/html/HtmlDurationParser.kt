package com.arclune.data.discovery.html

/**
 * Dedicated parser for converting human-readable duration strings from HTML into milliseconds.
 *
 * Supported formats:
 * - mm:ss (e.g. "03:23" -> 203_000 ms, "1:02" -> 62_000 ms)
 * - hh:mm:ss (e.g. "01:02:33" -> 3_753_000 ms)
 *
 * Fault tolerant: invalid, blank, or malformed strings safely return null without crashing.
 */
object HtmlDurationParser {

    fun parseToMs(rawDuration: String?): Long? {
        if (rawDuration.isNullOrBlank()) return null
        val trimmed = rawDuration.trim()
        val parts = trimmed.split(":")

        return try {
            when (parts.size) {
                2 -> {
                    val minutes = parts[0].trim().toLongOrNull() ?: return null
                    val seconds = parts[1].trim().toDoubleOrNull() ?: return null
                    if (minutes < 0 || seconds < 0 || seconds >= 60) return null
                    (minutes * 60_000L + (seconds * 1000).toLong())
                }
                3 -> {
                    val hours = parts[0].trim().toLongOrNull() ?: return null
                    val minutes = parts[1].trim().toLongOrNull() ?: return null
                    val seconds = parts[2].trim().toDoubleOrNull() ?: return null
                    if (hours < 0 || minutes < 0 || minutes >= 60 || seconds < 0 || seconds >= 60) return null
                    (hours * 3_600_000L + minutes * 60_000L + (seconds * 1000).toLong())
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }
}
