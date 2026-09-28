package com.arclune.domain.search

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Deterministic, provider-neutral relevance scorer for search results.
 *
 * Scoring hierarchy:
 * 1. Exact title match (top priority: +1000.0)
 * 2. Exact title + artist composite match (+1200.0)
 * 3. Title prefix match (+700.0)
 * 4. Fuzzy title match (e.g. "Tare" -> "Taare", "Barsat" -> "Barsaat", +650.0 * similarity)
 * 5. Title contains phrase (+400.0)
 * 6. Artist exact & fuzzy matches (+600.0 exact, +350.0 * similarity fuzzy)
 * 7. Token-level analysis (exact & fuzzy matching across title, artist, album)
 * 8. Multi-token cross-field synergy and full coverage bonuses
 * 9. Length & noise penalties (remix, cover, acoustic, live)
 *
 * Short-word guardrails & strict edit-distance rules prevent false matches.
 * Provider identity is NEVER used as a scoring factor.
 */
@Singleton
class SearchRelevanceScorer @Inject constructor() {

    fun score(result: NormalizedSearchResult, query: NormalizedQuery): Double {
        if (query.isBlank) return 0.0

        val qText = query.text
        val qTokens = query.tokens
        val title = result.normalizedTitle
        val titleTokens = result.titleTokens
        val artist = result.normalizedArtist
        val artistTokens = result.artistTokens
        val album = result.normalizedAlbum

        var score = 0.0

        // 1. EXACT TITLE MATCH (Top priority)
        val isExactTitle = title == qText
        if (isExactTitle) {
            score += EXACT_TITLE_BOOST
        }

        // 2. COMPOSITE EXACT (Title + Artist match for multi-token queries)
        val compositeExact1 = "$title $artist" == qText
        val compositeExact2 = "$artist $title" == qText
        if (compositeExact1 || compositeExact2) {
            score += EXACT_TITLE_ARTIST_BOOST
        } else if (qTokens.size > 1) {
            val compositeTitleArtist = "$title $artist"
            val compositeArtistTitle = "$artist $title"
            if (StringSimilarity.isFuzzyMatch(qText, compositeTitleArtist)) {
                val sim = StringSimilarity.similarity(qText, compositeTitleArtist)
                score += FUZZY_TITLE_ARTIST_BOOST * sim
            } else if (StringSimilarity.isFuzzyMatch(qText, compositeArtistTitle)) {
                val sim = StringSimilarity.similarity(qText, compositeArtistTitle)
                score += FUZZY_TITLE_ARTIST_BOOST * sim
            }
        }

        // 3. TITLE PREFIX (Title starts with query phrase)
        val isTitleStartsWith = !isExactTitle && title.startsWith(qText)
        if (isTitleStartsWith) {
            score += TITLE_STARTS_WITH_BOOST
        }

        // 4. FUZZY TITLE MATCH (e.g. "Tare" -> "Taare", "Barsat" -> "Barsaat")
        val isFuzzyTitle = !isExactTitle && !isTitleStartsWith && StringSimilarity.isFuzzyMatch(qText, title)
        if (isFuzzyTitle) {
            val sim = StringSimilarity.similarity(qText, title)
            score += FUZZY_TITLE_BOOST * sim
        }

        // 5. TITLE CONTAINS PHRASE
        val isTitleContains = !isExactTitle && !isTitleStartsWith && !isFuzzyTitle && title.contains(qText)
        if (isTitleContains) {
            score += TITLE_CONTAINS_PHRASE_BOOST
        }

        // 6. ARTIST EXACT, PREFIX & FUZZY
        val isExactArtist = artist == qText
        if (isExactArtist) {
            score += EXACT_ARTIST_BOOST
        } else if (artist.startsWith(qText)) {
            score += ARTIST_STARTS_WITH_BOOST
        } else if (StringSimilarity.isFuzzyMatch(qText, artist)) {
            val sim = StringSimilarity.similarity(qText, artist)
            score += FUZZY_ARTIST_BOOST * sim
        } else if (artist.contains(qText)) {
            score += ARTIST_CONTAINS_PHRASE_BOOST
        }

        // 7. ALBUM MATCH
        if (album.isNotBlank()) {
            if (album == qText) {
                score += ALBUM_EXACT_BOOST
            } else if (StringSimilarity.isFuzzyMatch(qText, album)) {
                score += FUZZY_ALBUM_BOOST * StringSimilarity.similarity(qText, album)
            } else if (album.contains(qText)) {
                score += ALBUM_CONTAINS_BOOST
            }
        }

        // 8. TOKEN-LEVEL ANALYSIS (Cross-field multi-token mapping with fuzzy matching)
        var matchedTitleTokens = 0
        var matchedArtistTokens = 0
        var totalMatchedQueryTokens = 0

        for (qToken in qTokens) {
            var matched = false

            // Title token matching
            if (titleTokens.contains(qToken)) {
                matchedTitleTokens++
                matched = true
                score += TOKEN_IN_TITLE_WEIGHT
            } else {
                val bestFuzzyTitleToken = titleTokens.firstOrNull { StringSimilarity.isFuzzyMatch(qToken, it) }
                if (bestFuzzyTitleToken != null) {
                    val sim = StringSimilarity.similarity(qToken, bestFuzzyTitleToken)
                    matchedTitleTokens++
                    matched = true
                    score += TOKEN_IN_TITLE_WEIGHT * sim
                } else if (titleTokens.any { it.startsWith(qToken) || it.contains(qToken) }) {
                    score += PARTIAL_TOKEN_IN_TITLE_WEIGHT
                    matched = true
                }
            }

            // Artist token matching
            if (artistTokens.contains(qToken)) {
                matchedArtistTokens++
                matched = true
                score += TOKEN_IN_ARTIST_WEIGHT
            } else {
                val bestFuzzyArtistToken = artistTokens.firstOrNull { StringSimilarity.isFuzzyMatch(qToken, it) }
                if (bestFuzzyArtistToken != null) {
                    val sim = StringSimilarity.similarity(qToken, bestFuzzyArtistToken)
                    matchedArtistTokens++
                    matched = true
                    score += TOKEN_IN_ARTIST_WEIGHT * sim
                } else if (artistTokens.any { it.startsWith(qToken) || it.contains(qToken) }) {
                    score += PARTIAL_TOKEN_IN_ARTIST_WEIGHT
                    matched = true
                }
            }

            if (matched) {
                totalMatchedQueryTokens++
            }
        }

        // Synergy bonus: query terms span both title AND artist (e.g. "Tare Banjare")
        if (matchedTitleTokens > 0 && matchedArtistTokens > 0) {
            score += TITLE_AND_ARTIST_SYNERGY_BOOST
        }

        // Full coverage bonus: 100% of query tokens found across metadata
        if (qTokens.size > 1 && totalMatchedQueryTokens == qTokens.size) {
            score += FULL_QUERY_COVERAGE_BOOST
        }

        // 9. PENALTIES
        // A. Extra non-matching title tokens penalty
        val extraTitleTokens = max(0, titleTokens.size - matchedTitleTokens)
        if (!isExactTitle && extraTitleTokens > 0) {
            score -= extraTitleTokens * EXTRA_TOKEN_PENALTY
        }

        // B. Title length excess penalty
        if (!isExactTitle && title.length > qText.length) {
            val lengthDiff = title.length - qText.length
            score -= min(MAX_LENGTH_PENALTY, lengthDiff * LENGTH_PENALTY_FACTOR)
        }

        // C. Noise tokens penalty (remix, cover, acoustic, live, karaoke) if query didn't ask for it
        if (!queryRequestsNoise(qTokens)) {
            val noiseCount = countNoiseTokens(titleTokens)
            if (noiseCount > 0) {
                score -= noiseCount * NOISE_TOKEN_PENALTY
            }
        }

        return max(0.0, score)
    }

    private fun queryRequestsNoise(queryTokens: List<String>): Boolean {
        return queryTokens.any { NOISE_TOKENS.contains(it) }
    }

    private fun countNoiseTokens(titleTokens: List<String>): Int {
        return titleTokens.count { NOISE_TOKENS.contains(it) }
    }

    companion object {
        private const val EXACT_TITLE_BOOST = 1000.0
        private const val EXACT_TITLE_ARTIST_BOOST = 1200.0
        private const val TITLE_STARTS_WITH_BOOST = 700.0
        private const val FUZZY_TITLE_BOOST = 650.0
        private const val FUZZY_TITLE_ARTIST_BOOST = 500.0
        private const val TITLE_CONTAINS_PHRASE_BOOST = 400.0
        private const val EXACT_ARTIST_BOOST = 600.0
        private const val ARTIST_STARTS_WITH_BOOST = 350.0
        private const val FUZZY_ARTIST_BOOST = 350.0
        private const val ARTIST_CONTAINS_PHRASE_BOOST = 200.0
        private const val ALBUM_EXACT_BOOST = 150.0
        private const val ALBUM_CONTAINS_BOOST = 75.0
        private const val FUZZY_ALBUM_BOOST = 60.0

        private const val TOKEN_IN_TITLE_WEIGHT = 150.0
        private const val PARTIAL_TOKEN_IN_TITLE_WEIGHT = 60.0
        private const val TOKEN_IN_ARTIST_WEIGHT = 120.0
        private const val PARTIAL_TOKEN_IN_ARTIST_WEIGHT = 40.0

        private const val TITLE_AND_ARTIST_SYNERGY_BOOST = 250.0
        private const val FULL_QUERY_COVERAGE_BOOST = 300.0

        private const val EXTRA_TOKEN_PENALTY = 25.0
        private const val LENGTH_PENALTY_FACTOR = 1.5
        private const val MAX_LENGTH_PENALTY = 100.0
        private const val NOISE_TOKEN_PENALTY = 50.0

        private val NOISE_TOKENS = setOf(
            "remix", "cover", "acoustic", "live", "karaoke", "instrumental",
            "mix", "extended", "tribute", "parody", "version"
        )
    }
}
