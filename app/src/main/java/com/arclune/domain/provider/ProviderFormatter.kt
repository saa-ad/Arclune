package com.arclune.domain.provider

/**
 * Formats provider identifiers into consistent, user-friendly display names.
 *
 * Preserves the original catalog provider identity while presenting canonical
 * names (e.g. "JioSaavn", "Apple Music", "NetEase", "KuGou", "Jamendo",
 * "ccMixter", "Internet Archive").
 */
object ProviderFormatter {

    fun format(providerId: String?): String {
        val trimmed = providerId?.trim()
        if (trimmed.isNullOrEmpty()) {
            return "Unknown"
        }

        return when (trimmed.lowercase()) {
            "jiosaavn" -> "JioSaavn"
            "itunes", "apple", "applemusic", "apple_music" -> "Apple Music"
            "netease", "163" -> "NetEase"
            "kugou" -> "KuGou"
            "jamendo" -> "Jamendo"
            "ccmixter" -> "ccMixter"
            "archive", "archiveorg", "internet_archive", "internetarchive" -> "Internet Archive"
            "musopen" -> "Musopen"
            "openverse" -> "Openverse"
            "mp3pm" -> "MP3.pm"
            "audius" -> "Audius"
            else -> {
                // Not a hardcoded list: format arbitrary providers cleanly
                if (trimmed.all { it.isLowerCase() } || trimmed.all { it.isUpperCase() }) {
                    trimmed.lowercase().replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
                } else {
                    trimmed
                }
            }
        }
    }
}
