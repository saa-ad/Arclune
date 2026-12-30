package com.arclune.domain.search

/**
 * Shared recording-variant and presentation-noise classifier used consistently
 * across search relevance scoring, cross-provider deduplication, and full-track
 * playback candidate matching.
 */
data class RecordingVariantProfile(
    val cleanedTitle: String,
    val normalizedCleanedTitle: String,
    val cleanedTokens: List<String>,
    val isRemix: Boolean = false,
    val isCover: Boolean = false,
    val isLive: Boolean = false,
    val isAcoustic: Boolean = false,
    val isInstrumental: Boolean = false,
    val isKaraoke: Boolean = false,
    val isSpedUpOrSlowed: Boolean = false,
    val isTribute: Boolean = false,
    val isParody: Boolean = false,
    val isExtendedOrEdit: Boolean = false,
    val isMusicVideo: Boolean = false,
    val isExplicit: Boolean? = null,
    val isDemo: Boolean = false,
    val isAcapella: Boolean = false
) {
    val hasAlternateRecordingVariant: Boolean
        get() = isRemix || isCover || isLive || isAcoustic || isInstrumental ||
            isKaraoke || isSpedUpOrSlowed || isTribute || isParody || isDemo || isAcapella

    val variantFlagCount: Int
        get() = listOf(
            isRemix, isCover, isLive, isAcoustic, isInstrumental,
            isKaraoke, isSpedUpOrSlowed, isTribute, isParody, isDemo, isAcapella
        ).count { it }
}

object RecordingVariantClassifier {

    // Strips ONLY non-semantic presentation suffixes (never strips Remix, Live, Cover, Acoustic, Instrumental, Karaoke).
    private val PRESENTATION_NOISE_REGEX = Regex(
        """(?i)\s*[\(\[\{]\s*(?:official\s*(?:audio|video|music\s*video|lyric\s*video|visualizer|hd|4k)?|lyric\s*video|lyrics|audio|music\s*video|visualizer|remastered(?:\s+\d{4})?|remaster(?:\s+\d{4})?|hd|4k|hq|explicit|clean|album\s*version|original\s*mix)\s*[\)\]\}]"""
    )

    private val TRAILING_PRESENTATION_REGEX = Regex(
        """(?i)\s*[-–—|]\s*(?:official\s*(?:audio|video|music\s*video|lyric\s*video|visualizer)|lyric\s*video|official\s*visualizer|remastered(?:\s+\d{4})?|audio)\s*$"""
    )

    private val FEAT_IN_TITLE_REGEX = Regex(
        """(?i)\s*[\(\[\{]\s*(?:feat\.?|ft\.?|featuring|with)\s+([^\)\]\}]*?)[\)\]\}]"""
    )

    private val FEAT_INLINE_REGEX = Regex(
        """(?i)\s+(?:feat\.?|ft\.?|featuring)\s+(.+)$"""
    )

    private val REMIX_REGEX = Regex("""(?i)\b(?:remix|rework|bootleg|flip|mashup|vip\s*mix|club\s*mix|dub\s*mix)\b""")
    private val COVER_REGEX = Regex("""(?i)\b(?:cover|covered\s+by|originally\s+performed\s+by|in\s+the\s+style\s+of|piano\s+version|guitar\s+version|violin\s+version)\b""")
    private val LIVE_REGEX = Regex("""(?i)(?:\blive\b(?:\s+(?:at|in|on|from|session|version|performance|unplugged|concert))?|\bunplugged\b)""")
    private val ACOUSTIC_REGEX = Regex("""(?i)\bacoustic\b""")
    private val INSTRUMENTAL_REGEX = Regex("""(?i)\b(?:instrumental|backing\s*track|minus\s*one)\b""")
    private val KARAOKE_REGEX = Regex("""(?i)\bkaraoke\b""")
    private val SPED_SLOWED_REGEX = Regex("""(?i)\b(?:sped\s*up|slowed(?:\s*(?:\+|&|and)?\s*reverb)?|nightcore|8d\s*audio|8d)\b""")
    private val TRIBUTE_REGEX = Regex("""(?i)\btribute\b""")
    private val PARODY_REGEX = Regex("""(?i)\bparody\b""")
    private val EDIT_EXTENDED_REGEX = Regex("""(?i)\b(?:radio\s*edit|extended(?:\s*(?:mix|version))?|short\s*edit|clean\s*edit|tv\s*size)\b""")
    private val MUSIC_VIDEO_REGEX = Regex("""(?i)\b(?:official\s+music\s+video|music\s+video|m/v|mv)\b""")
    private val EXPLICIT_TAG_REGEX = Regex("""(?i)[\(\[\{]\s*explicit\s*[\)\]\}]|\bexplicit\s+version\b""")
    private val CLEAN_TAG_REGEX = Regex("""(?i)[\(\[\{]\s*clean\s*[\)\]\}]|\bclean\s+(?:version|edit)\b""")
    private val DEMO_REGEX = Regex("""(?i)\bdemo(?:\s+version)?\b""")
    private val ACAPELLA_REGEX = Regex("""(?i)\b(?:a\s*cappella|acapella)\b""")

    private val ARTIST_SPLIT_REGEX = Regex("""(?i)\s*(?:[,&/×]|;|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b)\s*|(?<=\S{2})\s+x\s+(?=\S{2})""")

    fun classify(rawTitle: String?, rawArtist: String? = null, rawAlbum: String? = null): RecordingVariantProfile {
        val title = rawTitle.orEmpty().trim()
        val combinedText = listOfNotNull(
            title.takeIf { it.isNotBlank() },
            rawArtist?.takeIf { it.isNotBlank() },
            rawAlbum?.takeIf { it.isNotBlank() }
        ).joinToString(" ")

        // Detect variant flags on the full title (and album / artist hints where reliable)
        val titleAndAlbum = listOfNotNull(
            title.takeIf { it.isNotBlank() },
            rawAlbum?.takeIf { it.isNotBlank() }
        ).joinToString(" ")
        val isRemix = REMIX_REGEX.containsMatchIn(titleAndAlbum)
        val isCover = COVER_REGEX.containsMatchIn(combinedText)
        val isLive = LIVE_REGEX.containsMatchIn(titleAndAlbum)
        val isAcoustic = ACOUSTIC_REGEX.containsMatchIn(titleAndAlbum)
        val isInstrumental = INSTRUMENTAL_REGEX.containsMatchIn(titleAndAlbum)
        val isKaraoke = KARAOKE_REGEX.containsMatchIn(combinedText)
        val isSpedUpOrSlowed = SPED_SLOWED_REGEX.containsMatchIn(titleAndAlbum)
        val isTribute = TRIBUTE_REGEX.containsMatchIn(combinedText)
        val isParody = PARODY_REGEX.containsMatchIn(combinedText)
        val isExtendedOrEdit = EDIT_EXTENDED_REGEX.containsMatchIn(title)
        val isMusicVideo = MUSIC_VIDEO_REGEX.containsMatchIn(title)
        val isDemo = DEMO_REGEX.containsMatchIn(title)
        val isAcapella = ACAPELLA_REGEX.containsMatchIn(title)
        val isExplicit = when {
            EXPLICIT_TAG_REGEX.containsMatchIn(title) -> true
            CLEAN_TAG_REGEX.containsMatchIn(title) -> false
            else -> null
        }

        val cleaned = stripPresentationNoise(title)
        val normCleaned = SearchQueryNormalizer.normalizeString(cleaned)
        val tokens = SearchQueryNormalizer.tokenize(normCleaned)

        return RecordingVariantProfile(
            cleanedTitle = cleaned,
            normalizedCleanedTitle = normCleaned,
            cleanedTokens = tokens,
            isRemix = isRemix,
            isCover = isCover,
            isLive = isLive,
            isAcoustic = isAcoustic,
            isInstrumental = isInstrumental,
            isKaraoke = isKaraoke,
            isSpedUpOrSlowed = isSpedUpOrSlowed,
            isTribute = isTribute,
            isParody = isParody,
            isExtendedOrEdit = isExtendedOrEdit,
            isMusicVideo = isMusicVideo,
            isExplicit = isExplicit,
            isDemo = isDemo,
            isAcapella = isAcapella
        )
    }

    fun stripPresentationNoise(rawTitle: String?): String {
        if (rawTitle.isNullOrBlank()) return ""
        return rawTitle
            .replace(PRESENTATION_NOISE_REGEX, "")
            .replace(TRAILING_PRESENTATION_REGEX, "")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    /**
     * Strips parenthetical or trailing `feat. ...` from a title while returning the extracted guest artist names.
     */
    fun extractTitleAndFeaturedArtists(rawTitle: String?): Pair<String, List<String>> {
        if (rawTitle.isNullOrBlank()) return "" to emptyList()
        val featured = mutableListOf<String>()
        var working = rawTitle
        FEAT_IN_TITLE_REGEX.findAll(working).forEach { match ->
            val inner = match.groupValues.getOrNull(1)?.trim().orEmpty()
            if (inner.isNotBlank()) featured.addAll(splitArtistCredits(inner))
        }
        working = working.replace(FEAT_IN_TITLE_REGEX, "").trim()
        val inlineMatch = FEAT_INLINE_REGEX.find(working)
        if (inlineMatch != null) {
            val inner = inlineMatch.groupValues.getOrNull(1)?.trim().orEmpty()
            if (inner.isNotBlank()) featured.addAll(splitArtistCredits(inner))
            working = working.removeRange(inlineMatch.range).trim()
        }
        return stripPresentationNoise(working) to featured.distinctBy { it.lowercase() }
    }

    fun splitArtistCredits(rawArtist: String?): List<String> {
        if (rawArtist.isNullOrBlank()) return emptyList()
        return rawArtist
            .split(ARTIST_SPLIT_REGEX)
            .map { SearchQueryNormalizer.normalizeString(it) }
            .filter { it.isNotBlank() && it != "unknown artist" }
            .distinct()
    }

    /**
     * Returns true when two recordings represent compatible studio/variant categories
     * (prevents merging a studio original with a remix, cover, live, acoustic, instrumental, or karaoke version).
     */
    fun areVariantsCompatible(a: RecordingVariantProfile, b: RecordingVariantProfile): Boolean {
        return a.isRemix == b.isRemix &&
            a.isCover == b.isCover &&
            a.isLive == b.isLive &&
            a.isAcoustic == b.isAcoustic &&
            a.isInstrumental == b.isInstrumental &&
            a.isKaraoke == b.isKaraoke &&
            a.isSpedUpOrSlowed == b.isSpedUpOrSlowed &&
            a.isTribute == b.isTribute &&
            a.isParody == b.isParody &&
            a.isDemo == b.isDemo &&
            a.isAcapella == b.isAcapella
    }

    fun queryRequestsVariant(queryTokens: List<String>, variant: RecordingVariantProfile): Boolean {
        if (queryTokens.isEmpty()) return false
        val tokenSet = queryTokens.toSet()
        if (variant.isRemix && tokenSet.any { it in REMIX_QUERY_TOKENS }) return true
        if (variant.isCover && tokenSet.any { it in COVER_QUERY_TOKENS }) return true
        if (variant.isLive && tokenSet.any { it in LIVE_QUERY_TOKENS }) return true
        if (variant.isAcoustic && "acoustic" in tokenSet) return true
        if (variant.isInstrumental && tokenSet.any { it in INSTRUMENTAL_QUERY_TOKENS }) return true
        if (variant.isKaraoke && "karaoke" in tokenSet) return true
        if (variant.isSpedUpOrSlowed && tokenSet.any { it in SPED_QUERY_TOKENS }) return true
        if (variant.isTribute && "tribute" in tokenSet) return true
        if (variant.isParody && "parody" in tokenSet) return true
        return false
    }

    private val REMIX_QUERY_TOKENS = setOf("remix", "mix", "rework", "bootleg", "mashup", "flip", "vip")
    private val COVER_QUERY_TOKENS = setOf("cover", "covered", "piano", "guitar", "violin")
    private val LIVE_QUERY_TOKENS = setOf("live", "unplugged", "concert")
    private val INSTRUMENTAL_QUERY_TOKENS = setOf("instrumental", "backing")
    private val SPED_QUERY_TOKENS = setOf("sped", "slowed", "reverb", "nightcore", "8d")
}
