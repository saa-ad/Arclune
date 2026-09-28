package com.arclune.data.lyrics

/**
 * Sanitizes track title and artist metadata prior to querying lyrics providers (LRCLIB, NetEase, YouTube Music, OVH).
 * Strips extraneous version tags, features, video markers, and isolates the primary artist to maximize search hit rates.
 */
object MetadataSanitizer {

    private val PARENTHETICAL_TAGS = Regex(
        """\s*[\(\[\{]\s*(?:remaster(?:ed)?|feat(?:uring)?\.?|ft\.?|official|radio edit|deluxe|bonus|version|acoustic|live|mono|stereo|expanded|anniversary|original|mix|extended|clean|explicit|audio|video|lyrics?|hd|4k)[^\)\]\}]*[\)\]\}]""",
        RegexOption.IGNORE_CASE
    )

    private val TRAILING_DASH_TAGS = Regex(
        """\s*-\s*(?:(?:\d{4}\s+)?(?:remaster(?:ed)?|mix|edit|version)|remaster(?:ed)?|feat(?:uring)?\.?|ft\.?|official|radio edit|deluxe|bonus|version|acoustic|live|mono|stereo|expanded|anniversary|original|mix|extended|clean|explicit|audio|video).*$""",
        RegexOption.IGNORE_CASE
    )

    private val MULTI_SPACE_REGEX = Regex("""\s+""")

    private val ARTIST_DELIMITERS = listOf(
        ",",
        " & ",
        " and ",
        " feat. ",
        " feat ",
        " ft. ",
        " ft ",
        " featuring ",
        " vs. ",
        " vs ",
        " / ",
        " x ",
        " X ",
        " with "
    )

    data class SanitizedMetadata(
        val title: String,
        val artist: String
    )

    /**
     * Cleans the song title by stripping metadata tags in parentheses/brackets and trailing descriptors.
     */
    fun sanitizeTitle(title: String): String {
        val trimmed = title.trim()
        if (trimmed.isEmpty()) return ""

        var cleaned = trimmed.replace(PARENTHETICAL_TAGS, "")
        cleaned = cleaned.replace(TRAILING_DASH_TAGS, "")
        cleaned = cleaned.replace(MULTI_SPACE_REGEX, " ").trim()

        return cleaned.ifEmpty { trimmed }
    }

    /**
     * Extracts the primary artist by taking the first artist before common delimiters (commas, ampersands, feat).
     */
    fun sanitizeArtist(artist: String): String {
        val trimmed = artist.trim()
        if (trimmed.isEmpty()) return ""

        var primary = trimmed
        for (delimiter in ARTIST_DELIMITERS) {
            val idx = primary.indexOf(delimiter, ignoreCase = true)
            if (idx > 0) {
                primary = primary.substring(0, idx)
            }
        }

        primary = primary.replace(MULTI_SPACE_REGEX, " ").trim()
        return primary.ifEmpty { trimmed }
    }

    /**
     * Sanitizes both title and artist.
     */
    fun sanitize(title: String, artist: String): SanitizedMetadata {
        return SanitizedMetadata(
            title = sanitizeTitle(title),
            artist = sanitizeArtist(artist)
        )
    }
}
