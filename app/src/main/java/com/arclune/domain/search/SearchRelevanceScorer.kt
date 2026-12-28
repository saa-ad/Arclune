package com.arclune.domain.search

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.min

/**
 * Deterministic, provider-neutral relevance scorer for search results.
 *
 * Scoring hierarchy:
 * 1. Exact cleaned title match (with tiny preference for unannotated studio titles)
 * 2. Exact title + artist composite match
 * 3. Title prefix, fuzzy title, and phrase containment
 * 4. Artist & featured-artist exact, prefix, fuzzy, and phrase matches
 * 5. Album exact, prefix, fuzzy, and phrase matches
 * 6. Cross-field token analysis across title, artist (including featured credits), and album
 * 7. Length, extra-token, and recording-variant penalties (remix, cover, acoustic, live, karaoke)
 *
 * Provider identity is NEVER used as a scoring factor.
 */
@Singleton
class SearchRelevanceScorer @Inject constructor() {

    fun score(result: NormalizedSearchResult, query: NormalizedQuery): Double {
        if (query.isBlank) return 0.0

        val variant = RecordingVariantClassifier.classify(
            rawTitle = result.originalItem.title,
            rawArtist = result.originalItem.artist,
            rawAlbum = result.originalItem.album
        )
        val (titleWithoutFeat, titleFeaturedCredits) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(
            result.originalItem.title
        )
        val cleanTitleText = SearchQueryNormalizer.normalizeString(titleWithoutFeat)
            .ifBlank { variant.normalizedCleanedTitle }
            .ifBlank { result.normalizedTitle }
        val cleanTitleTokens = SearchQueryNormalizer.tokenize(cleanTitleText)
            .ifEmpty { result.titleTokens }

        val mergedArtistTokens = buildList {
            addAll(result.artistTokens)
            for (credit in titleFeaturedCredits) {
                addAll(SearchQueryNormalizer.tokenize(credit))
            }
        }.distinct()

        val baseScore = scoreFields(
            primary = cleanTitleText,
            primaryTokens = cleanTitleTokens,
            secondary = result.normalizedArtist,
            secondaryTokens = mergedArtistTokens,
            tertiaryAlbum = result.normalizedAlbum,
            tertiaryAlbumTokens = result.albumTokens,
            query = query,
            variant = variant,
            hasPresentationNoise = cleanTitleText != result.normalizedTitle
        )
        return baseScore
    }

    /** Score an Album entity with album title as primary field and artist as secondary field. */
    fun scoreAlbum(title: String, artist: String, query: NormalizedQuery): Double {
        if (query.isBlank) return 0.0
        val normTitle = SearchQueryNormalizer.normalizeString(title)
        val normArtist = SearchQueryNormalizer.normalizeString(artist)
        val variant = RecordingVariantClassifier.classify(rawTitle = title, rawArtist = artist)
        return scoreFields(
            primary = normTitle,
            primaryTokens = SearchQueryNormalizer.tokenize(normTitle),
            secondary = normArtist,
            secondaryTokens = SearchQueryNormalizer.tokenize(normArtist),
            tertiaryAlbum = "",
            tertiaryAlbumTokens = emptyList(),
            query = query,
            variant = variant,
            hasPresentationNoise = false
        )
    }

    /** Score an Artist entity with artist name as primary field. */
    fun scoreArtist(name: String, query: NormalizedQuery): Double {
        if (query.isBlank) return 0.0
        val normName = SearchQueryNormalizer.normalizeString(name)
        return scoreFields(
            primary = normName,
            primaryTokens = SearchQueryNormalizer.tokenize(normName),
            secondary = "",
            secondaryTokens = emptyList(),
            tertiaryAlbum = "",
            tertiaryAlbumTokens = emptyList(),
            query = query,
            variant = RecordingVariantClassifier.classify(rawTitle = name),
            hasPresentationNoise = false
        )
    }

    private fun scoreFields(
        primary: String,
        primaryTokens: List<String>,
        secondary: String,
        secondaryTokens: List<String>,
        tertiaryAlbum: String,
        tertiaryAlbumTokens: List<String>,
        query: NormalizedQuery,
        variant: RecordingVariantProfile,
        hasPresentationNoise: Boolean
    ): Double {
        val qText = query.text
        val qTokens = query.tokens
        val title = primary
        val titleTokens = primaryTokens
        val artist = secondary
        val artistTokens = secondaryTokens
        val album = tertiaryAlbum
        val albumTokens = tertiaryAlbumTokens

        var score = 0.0

        // 1. EXACT TITLE MATCH (Top priority)
        val isExactTitle = title == qText
        if (isExactTitle) {
            score += EXACT_TITLE_BOOST
            if (!hasPresentationNoise) {
                score += CLEAN_STUDIO_TITLE_BONUS
            }
        }

        // 2. COMPOSITE EXACT (Title + Artist match for multi-token queries)
        val compositeExact1 = artist.isNotBlank() && "$title $artist" == qText
        val compositeExact2 = artist.isNotBlank() && "$artist $title" == qText
        if (compositeExact1 || compositeExact2) {
            score += EXACT_TITLE_ARTIST_BOOST
        } else if (qTokens.size > 1 && artist.isNotBlank()) {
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

        // 4. FUZZY TITLE MATCH
        val isFuzzyTitle = !isExactTitle && !isTitleStartsWith && StringSimilarity.isFuzzyMatch(qText, title)
        if (isFuzzyTitle) {
            val sim = StringSimilarity.similarity(qText, title)
            score += FUZZY_TITLE_BOOST * sim
        }

        // 5. TITLE CONTAINS PHRASE (guarded for very short queries so "a" doesn't boost arbitrary substrings)
        val phraseGuardPassed = qText.length >= MIN_PHRASE_CONTAINS_LEN || SearchQueryNormalizer.containsCjk(qText)
        val isTitleContains = !isExactTitle && !isTitleStartsWith && !isFuzzyTitle &&
            phraseGuardPassed && containsWordBoundedPhrase(title, qText)
        if (isTitleContains) {
            score += TITLE_CONTAINS_PHRASE_BOOST
        }

        // 6. ARTIST / SECONDARY EXACT, PREFIX & FUZZY
        if (artist.isNotBlank()) {
            val isExactArtist = artist == qText
            if (isExactArtist) {
                score += EXACT_ARTIST_BOOST
            } else if (artist.startsWith(qText)) {
                score += ARTIST_STARTS_WITH_BOOST
            } else if (StringSimilarity.isFuzzyMatch(qText, artist)) {
                val sim = StringSimilarity.similarity(qText, artist)
                score += FUZZY_ARTIST_BOOST * sim
            } else if (phraseGuardPassed && containsWordBoundedPhrase(artist, qText)) {
                score += ARTIST_CONTAINS_PHRASE_BOOST
            }
        }

        // 7. ALBUM MATCH
        if (album.isNotBlank()) {
            if (album == qText) {
                score += ALBUM_EXACT_BOOST
            } else if (album.startsWith(qText)) {
                score += ALBUM_STARTS_WITH_BOOST
            } else if (StringSimilarity.isFuzzyMatch(qText, album)) {
                score += FUZZY_ALBUM_BOOST * StringSimilarity.similarity(qText, album)
            } else if (phraseGuardPassed && containsWordBoundedPhrase(album, qText)) {
                score += ALBUM_CONTAINS_BOOST
            }
        }

        // 8. TOKEN-LEVEL ANALYSIS (Cross-field multi-token mapping with short-token guardrails)
        val matchedTitleTokenIndices = HashSet<Int>()
        var matchedArtistTokens = 0
        var matchedAlbumTokens = 0
        var totalMatchedQueryTokens = 0

        for (qToken in qTokens) {
            var matched = false
            val allowPartial = qToken.length >= MIN_PARTIAL_TOKEN_LEN || SearchQueryNormalizer.containsCjk(qToken)

            // Title token matching
            val exactTitleIdx = titleTokens.indexOfFirst { it == qToken }
            if (exactTitleIdx >= 0) {
                matchedTitleTokenIndices.add(exactTitleIdx)
                matched = true
                score += TOKEN_IN_TITLE_WEIGHT
            } else {
                val fuzzyTitleIdx = titleTokens.indexOfFirst { StringSimilarity.isFuzzyMatch(qToken, it) }
                if (fuzzyTitleIdx >= 0) {
                    val sim = StringSimilarity.similarity(qToken, titleTokens[fuzzyTitleIdx])
                    matchedTitleTokenIndices.add(fuzzyTitleIdx)
                    matched = true
                    score += TOKEN_IN_TITLE_WEIGHT * sim
                } else if (allowPartial) {
                    val partialTitleIdx = titleTokens.indexOfFirst { it.startsWith(qToken) || it.contains(qToken) }
                    if (partialTitleIdx >= 0) {
                        matchedTitleTokenIndices.add(partialTitleIdx)
                        matched = true
                        score += PARTIAL_TOKEN_IN_TITLE_WEIGHT
                    }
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
                } else if (allowPartial && artistTokens.any { it.startsWith(qToken) || it.contains(qToken) }) {
                    matched = true
                    score += PARTIAL_TOKEN_IN_ARTIST_WEIGHT
                }
            }

            // Album token matching (contributes to cross-field coverage when query specifies album context)
            if (albumTokens.isNotEmpty()) {
                if (albumTokens.contains(qToken)) {
                    matchedAlbumTokens++
                    matched = true
                    score += TOKEN_IN_ALBUM_WEIGHT
                } else {
                    val bestFuzzyAlbumToken = albumTokens.firstOrNull { StringSimilarity.isFuzzyMatch(qToken, it) }
                    if (bestFuzzyAlbumToken != null) {
                        val sim = StringSimilarity.similarity(qToken, bestFuzzyAlbumToken)
                        matchedAlbumTokens++
                        matched = true
                        score += TOKEN_IN_ALBUM_WEIGHT * sim
                    } else if (allowPartial && albumTokens.any { it.startsWith(qToken) || it.contains(qToken) }) {
                        matched = true
                        score += PARTIAL_TOKEN_IN_ALBUM_WEIGHT
                    }
                }
            }

            if (matched) {
                totalMatchedQueryTokens++
            }
        }

        // Synergy bonuses: query terms span title + artist, or title + album
        if (matchedTitleTokenIndices.isNotEmpty() && matchedArtistTokens > 0) {
            score += TITLE_AND_ARTIST_SYNERGY_BOOST
        } else if (matchedTitleTokenIndices.isNotEmpty() && matchedAlbumTokens > 0) {
            score += TITLE_AND_ALBUM_SYNERGY_BOOST
        }

        // Full coverage bonus: 100% of query tokens found across metadata
        if (qTokens.size > 1 && totalMatchedQueryTokens == qTokens.size) {
            score += FULL_QUERY_COVERAGE_BOOST
        }

        // 9. PENALTIES
        // A. Extra non-matching title tokens penalty
        val extraTitleTokens = max(0, titleTokens.size - matchedTitleTokenIndices.size)
        if (!isExactTitle && extraTitleTokens > 0) {
            score -= extraTitleTokens * EXTRA_TOKEN_PENALTY
        }

        // B. Title length excess penalty
        if (!isExactTitle && title.length > qText.length) {
            val lengthDiff = title.length - qText.length
            score -= min(MAX_LENGTH_PENALTY, lengthDiff * LENGTH_PENALTY_FACTOR)
        }

        // C. Recording-variant penalty when user query did not ask for remix/cover/live/acoustic/karaoke/instrumental
        val unrequestedVariantPenalty = computeUnrequestedVariantPenalty(qTokens, variant, titleTokens)
        score -= unrequestedVariantPenalty

        return max(0.0, score)
    }

    private fun containsWordBoundedPhrase(haystack: String, needle: String): Boolean {
        if (haystack.isBlank() || needle.isBlank()) return false
        if (SearchQueryNormalizer.containsCjk(needle)) {
            return haystack.contains(needle)
        }
        val idx = haystack.indexOf(needle)
        if (idx < 0) return false
        val startOk = idx == 0 || haystack[idx - 1] == ' '
        val endIdx = idx + needle.length
        val endOk = endIdx == haystack.length || haystack[endIdx] == ' '
        return startOk && endOk
    }

    private fun computeUnrequestedVariantPenalty(
        qTokens: List<String>,
        variant: RecordingVariantProfile,
        titleTokens: List<String>
    ): Double {
        if (variant.hasAlternateRecordingVariant &&
            !RecordingVariantClassifier.queryRequestsVariant(qTokens, variant)
        ) {
            return variant.variantFlagCount * VARIANT_MISMATCH_PENALTY
        }
        if (!queryRequestsNoise(qTokens)) {
            val noiseCount = countNoiseTokens(titleTokens)
            if (noiseCount > 0) {
                return noiseCount * NOISE_TOKEN_PENALTY
            }
        }
        return 0.0
    }

    private fun queryRequestsNoise(queryTokens: List<String>): Boolean =
        queryTokens.any { NOISE_TOKENS.contains(it) }

    private fun countNoiseTokens(titleTokens: List<String>): Int =
        titleTokens.count { NOISE_TOKENS.contains(it) }

    companion object {
        private const val EXACT_TITLE_BOOST = 1000.0
        private const val CLEAN_STUDIO_TITLE_BONUS = 15.0
        private const val EXACT_TITLE_ARTIST_BOOST = 1200.0
        private const val TITLE_STARTS_WITH_BOOST = 700.0
        private const val FUZZY_TITLE_BOOST = 650.0
        private const val FUZZY_TITLE_ARTIST_BOOST = 500.0
        private const val TITLE_CONTAINS_PHRASE_BOOST = 400.0
        private const val EXACT_ARTIST_BOOST = 950.0
        private const val ARTIST_STARTS_WITH_BOOST = 350.0
        private const val FUZZY_ARTIST_BOOST = 350.0
        private const val ARTIST_CONTAINS_PHRASE_BOOST = 200.0
        private const val ALBUM_EXACT_BOOST = 150.0
        private const val ALBUM_STARTS_WITH_BOOST = 100.0
        private const val ALBUM_CONTAINS_BOOST = 75.0
        private const val FUZZY_ALBUM_BOOST = 60.0

        private const val TOKEN_IN_TITLE_WEIGHT = 150.0
        private const val PARTIAL_TOKEN_IN_TITLE_WEIGHT = 60.0
        private const val TOKEN_IN_ARTIST_WEIGHT = 120.0
        private const val PARTIAL_TOKEN_IN_ARTIST_WEIGHT = 40.0
        private const val TOKEN_IN_ALBUM_WEIGHT = 45.0
        private const val PARTIAL_TOKEN_IN_ALBUM_WEIGHT = 18.0

        private const val TITLE_AND_ARTIST_SYNERGY_BOOST = 250.0
        private const val TITLE_AND_ALBUM_SYNERGY_BOOST = 90.0
        private const val FULL_QUERY_COVERAGE_BOOST = 300.0

        private const val EXTRA_TOKEN_PENALTY = 25.0
        private const val LENGTH_PENALTY_FACTOR = 1.5
        private const val MAX_LENGTH_PENALTY = 100.0
        private const val NOISE_TOKEN_PENALTY = 50.0
        private const val VARIANT_MISMATCH_PENALTY = 220.0

        private const val MIN_PARTIAL_TOKEN_LEN = 3
        private const val MIN_PHRASE_CONTAINS_LEN = 3

        private val NOISE_TOKENS = setOf(
            "remix", "cover", "acoustic", "live", "karaoke", "instrumental",
            "mix", "extended", "tribute", "parody", "version"
        )
    }
}
