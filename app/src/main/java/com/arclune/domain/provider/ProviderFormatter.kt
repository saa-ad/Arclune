package com.arclune.domain.provider

/**
 * Formats provider identifiers into consistent, user-friendly display names.
 *
 * Preserves the original catalog provider identity while presenting canonical
 * names (e.g. "JioSaavn", "Apple Music", "NetEase", "KuGou", "Jamendo",
 * "ccMixter", "Internet Archive").
 */
object ProviderFormatter {

    /**
     * Maps provider identifier aliases and mixed-case variants onto one canonical
     * lowercase provider ID (e.g. "iTunes" -> "itunes", "archiveorg"/"archive" -> "internet_archive").
     */
    fun canonicalProviderId(providerId: String?): String {
        val trimmed = providerId?.trim()?.lowercase().orEmpty()
        if (trimmed.isEmpty()) return ""
        return when (trimmed) {
            "itunes", "apple", "applemusic", "apple_music" -> "itunes"
            "archive", "archiveorg", "internet_archive", "internetarchive" -> "internet_archive"
            "netease", "163" -> "netease"
            "ytm", "youtube", "youtubemusic", "youtube_music", "yt_music" -> "ytm"
            else -> trimmed
        }
    }

    /**
     * Returns all known lowercase provider identifier aliases corresponding to [providerId]
     * so Room DAOs can remain backward-compatible with pre-existing legacy rows.
     */
    fun providerIdAliases(providerId: String?): List<String> {
        val trimmed = providerId?.trim()?.lowercase().orEmpty()
        val canonical = canonicalProviderId(providerId)
        if (canonical.isEmpty()) return emptyList()
        val group = when (canonical) {
            "itunes" -> listOf("itunes", "apple", "applemusic", "apple_music")
            "internet_archive" -> listOf("internet_archive", "archive", "archiveorg", "internetarchive")
            "netease" -> listOf("netease", "163")
            "ytm" -> listOf("ytm", "youtube_music", "youtubemusic", "yt_music", "youtube")
            else -> listOf(canonical)
        }
        return if (trimmed in group) group else listOf(canonical, trimmed).distinct()
    }

    fun isSameProvider(first: String?, second: String?): Boolean {
        val c1 = canonicalProviderId(first)
        val c2 = canonicalProviderId(second)
        return c1.isNotEmpty() && c1 == c2
    }

    fun format(providerId: String?): String {
        val trimmed = providerId?.trim()
        if (trimmed.isNullOrEmpty()) {
            return "Unknown"
        }

        return when (canonicalProviderId(trimmed)) {
            "jiosaavn" -> "JioSaavn"
            "itunes" -> "Apple Music"
            "netease" -> "NetEase"
            "kugou" -> "KuGou"
            "jamendo" -> "Jamendo"
            "ccmixter" -> "ccMixter"
            "internet_archive" -> "Internet Archive"
            "musopen" -> "Musopen"
            "openverse" -> "Openverse"
            "mp3pm" -> "MP3.pm"
            "audius" -> "Audius"
            "ytm" -> "YouTube Music"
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
