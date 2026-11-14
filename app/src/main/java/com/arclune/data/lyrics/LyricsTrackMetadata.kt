package com.arclune.data.lyrics

import java.text.Normalizer

/**
 * Source-agnostic normalized song metadata entering the lyrics resolution pipeline.
 *
 * song -> normalized metadata -> candidate discovery -> parsing -> validation
 *   -> ranking -> best valid lyrics -> LyricsState -> UI
 *
 * Normalization trims whitespace, collapses repeats, applies Unicode NFKC,
 * normalizes punctuation spacing, isolates featured artists, and preserves
 * version information (remix/live/acoustic/...) as [versionHints] instead of
 * blindly stripping it from the canonical identity.
 */
data class LyricsTrackMetadata(
    val title: String,
    val normalizedTitle: String,
    val artist: String,
    val normalizedArtist: String,
    val album: String? = null,
    val normalizedAlbum: String? = null,
    val durationMs: Long = 0L,
    /** Provider hint used ONLY as search optimization / exact-ID lookup. */
    val provider: String? = null,
    val providerTrackId: String? = null,
    val localUri: String? = null,
    /** Preserved version tokens, e.g. ["live", "remix", "acoustic", "remaster"]. */
    val versionHints: Set<String> = emptySet(),
    /** Title with feature suffix removed, for recall-improving variants. */
    val titleWithoutFeature: String = normalizedTitle,
    /** First/primary artist, for recall-improving variants. */
    val primaryArtist: String = normalizedArtist
) {
    /**
     * Search variants that materially improve recall without destroying precision.
     * Callers should try in order and stop at first validated winner.
     */
    fun searchVariants(): List<Pair<String, String>> {
        val out = LinkedHashSet<Pair<String, String>>()
        if (title.isNotBlank() && artist.isNotBlank()) out.add(title to artist)
        if (normalizedTitle.isNotBlank() && normalizedArtist.isNotBlank()) {
            out.add(normalizedTitle to normalizedArtist)
        }
        if (titleWithoutFeature.isNotBlank() && normalizedArtist.isNotBlank()) {
            out.add(titleWithoutFeature to normalizedArtist)
        }
        if (title.isNotBlank() && primaryArtist.isNotBlank()) {
            out.add(title to primaryArtist)
        }
        if (normalizedTitle.isNotBlank() && primaryArtist.isNotBlank()) {
            out.add(normalizedTitle to primaryArtist)
        }
        return out.toList().take(5)
    }

    companion object {
        private val VERSION_TOKENS = setOf(
            "live", "remix", "remaster", "remastered", "acoustic", "unplugged",
            "extended", "radio edit", "edit", "mix", "version", "deluxe",
            "anniversary", "original", "mono", "stereo", "clean", "explicit",
            "reprise", "cover", "demo", "instrumental", "karaoke", "sped up",
            "slowed", "lofi", "lo-fi"
        )

        private val FEATURE_REGEX = Regex(
            """\s*[\(\[]\s*(?:feat(?:uring)?\.?|ft\.?|with|x)\s+[^)\]]+[\)\]]""",
            RegexOption.IGNORE_CASE
        )
        private val MULTI_SPACE = Regex("""\s+""")

        fun from(
            title: String,
            artist: String,
            album: String? = null,
            durationMs: Long = 0L,
            provider: String? = null,
            providerTrackId: String? = null,
            localUri: String? = null
        ): LyricsTrackMetadata {
            val t = title.trim()
            val a = artist.trim()
            val al = album?.trim()?.takeIf { it.isNotEmpty() }
            val normalizedTitle = normalizeText(t)
            val normalizedArtist = normalizeText(MetadataSanitizer.sanitizeArtist(a))
            val normalizedAlbum = al?.let { normalizeText(it) }
            val titleWithoutFeature = FEATURE_REGEX.replace(normalizedTitle, "").replace(MULTI_SPACE, " ").trim()
                .ifEmpty { normalizedTitle }
            val primary = normalizedArtist
            val hints = extractVersionHints(t)
            return LyricsTrackMetadata(
                title = t,
                normalizedTitle = normalizedTitle.ifEmpty { t },
                artist = a,
                normalizedArtist = normalizedArtist.ifEmpty { a },
                album = al,
                normalizedAlbum = normalizedAlbum,
                durationMs = durationMs.coerceAtLeast(0L),
                provider = provider?.trim()?.takeIf { it.isNotEmpty() },
                providerTrackId = providerTrackId?.trim()?.takeIf { it.isNotEmpty() },
                localUri = localUri?.trim()?.takeIf { it.isNotEmpty() },
                versionHints = hints,
                titleWithoutFeature = titleWithoutFeature,
                primaryArtist = primary.ifEmpty { normalizedArtist.ifEmpty { a } }
            )
        }

        /** Unicode NFKC + whitespace/punctuation normalization. */
        fun normalizeText(raw: String): String {
            if (raw.isBlank()) return ""
            var s = Normalizer.normalize(raw.trim(), Normalizer.Form.NFKC)
            // Normalize curly quotes/dashes to ASCII equivalents for search stability.
            s = s.replace('’', '\'').replace('‘', '\'')
                .replace('“', '"').replace('”', '"')
                .replace('–', '-').replace('—', '-')
            // Collapse repeated whitespace.
            s = MULTI_SPACE.replace(s, " ").trim()
            // Normalize spacing around common punctuation: "a ,b" -> "a, b".
            s = s.replace(Regex("""\s*,\s*"""), ", ")
                .replace(Regex("""\s*&\s*"""), " & ")
                .replace(Regex("""\s{2,}"""), " ")
                .trim()
            return s
        }

        private fun extractVersionHints(title: String): Set<String> {
            val lower = title.lowercase()
            return VERSION_TOKENS.filter { lower.contains(it) }.toSet()
        }
    }
}
