package com.arclune.domain.search

import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.ProviderFormatter
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centralized, provider-neutral search ranking pipeline.
 *
 * Execution flow:
 * 1. Normalize query
 * 2. Normalize search results
 * 3. Deduplicate across providers (preserving metadata provenance)
 * 4. Compute deterministic relevance scores
 * 5. Sort by relevance descending, breaking exact-score ties by full-track capability,
 *    metadata completeness, and optional provider priority
 */
@Singleton
class SearchRanker @Inject constructor(
    private val queryNormalizer: SearchQueryNormalizer,
    private val resultNormalizer: SearchResultNormalizer,
    private val deduplicator: SearchDeduplicator,
    private val scorer: SearchRelevanceScorer
) {

    fun rank(
        rawQuery: String,
        items: List<DiscoveryItem>,
        limit: Int? = null,
        providerPrioritySelector: ((String) -> Int)? = null,
        dropZeroScoreNoise: Boolean = false,
        filterUnplayable: Boolean = false
    ): List<DiscoveryItem> {
        if (items.isEmpty()) return emptyList()

        val normalizedQuery = queryNormalizer.normalize(rawQuery)
        if (normalizedQuery.isBlank) {
            val base = if (filterUnplayable) SearchPlayabilityFilter.filterPlayable(items) else items
            return if (limit != null && limit > 0) base.take(limit) else base
        }

        // 1. Result normalization
        val normalizedResults = items.map { resultNormalizer.normalize(it) }

        // 2. Deduplication (before playability filtering so metadata-only items can still enrich playable matches)
        val dedupedResults = deduplicator.deduplicate(normalizedResults)
            .let { deduped ->
                if (filterUnplayable) {
                    deduped.filter { SearchPlayabilityFilter.isEligibleForSearchResults(it.originalItem) }
                } else {
                    deduped
                }
            }
        if (dedupedResults.isEmpty()) return emptyList()

        // 3. Relevance scoring
        val scoredResults = dedupedResults.map { result ->
            val score = scorer.score(result, normalizedQuery)
            result to score
        }
        val filteredResults = if (dropZeroScoreNoise && scoredResults.any { it.second > 0.0 }) {
            scoredResults.filter { it.second > 0.0 }
        } else {
            scoredResults
        }

        // 4. Transitive, deterministic ranking:
        //    - Bucket adjusted relevance scores (100-pt buckets) so routine presentation noise
        //      (e.g. CLEAN_STUDIO_TITLE_BONUS = +15) never blocks playback-tier or provider priority
        //      on comparably relevant matches.
        //    - Penalize preview-only items (e.g. Apple Music 30s previews) strongly enough that
        //      matching full-track results lead, while exact preview matches still beat unrelated tracks.
        //    - Break ties by playback tier (Full > Preview > None), canonical provider priority
        //      (YTM > JioSaavn > other playable > NetEase > KuGou > Apple Music), exact adjusted score,
        //      metadata completeness, and stable item ID.
        val rankedPairs = filteredResults.sortedWith(
            compareByDescending<Pair<NormalizedSearchResult, Double>> { (item, score) ->
                relevanceBucket(adjustedScore(item.originalItem, score))
            }
                .thenByDescending { SearchDeduplicator.audioCapabilityLevel(it.first.originalItem) }
                .thenBy { providerPrioritySelector?.invoke(it.first.originalItem.provider) ?: 0 }
                .thenByDescending { adjustedScore(it.first.originalItem, it.second) }
                .thenByDescending { it.first.durationMs > 0 }
                .thenByDescending { !it.first.originalItem.artworkUrl.isNullOrBlank() }
                .thenByDescending { !it.first.originalItem.previewUrl.isNullOrBlank() }
                .thenBy { it.first.providerItemId }
        )

        if (rankedPairs.isNotEmpty()) {
            val top = rankedPairs.first()
            val topDesc = "${top.first.originalItem.artist} - ${top.first.originalItem.title}"
            logDiagnostic(
                query = rawQuery,
                rawCount = items.size,
                dedupCount = dedupedResults.size,
                topResult = topDesc,
                topScore = top.second
            )
        }

        val finalItems = rankedPairs.map { it.first.originalItem }
        return if (limit != null && limit > 0) finalItems.take(limit) else finalItems
    }

    fun rankAlbums(
        rawQuery: String,
        albums: List<CatalogAlbum>,
        providerPrioritySelector: ((String) -> Int)? = null
    ): List<CatalogAlbum> {
        if (albums.size <= 1) return albums
        val normalizedQuery = queryNormalizer.normalize(rawQuery)
        if (normalizedQuery.isBlank) return albums

        return albums.distinctBy {
            "${ProviderFormatter.canonicalProviderId(it.providerId)}:${it.providerAlbumId}"
        }
            .map { album -> album to scorer.scoreAlbum(album.title, album.artist, normalizedQuery) }
            .sortedWith(
                compareByDescending<Pair<CatalogAlbum, Double>> { it.second }
                    .thenBy { providerPrioritySelector?.invoke(it.first.providerId) ?: 0 }
                    .thenByDescending { !it.first.artworkUrl.isNullOrBlank() }
                    .thenByDescending { it.first.trackCount }
                    .thenBy { it.first.providerAlbumId }
            )
            .map { it.first }
    }

    fun rankArtists(
        rawQuery: String,
        artists: List<CatalogArtist>,
        providerPrioritySelector: ((String) -> Int)? = null
    ): List<CatalogArtist> {
        if (artists.size <= 1) return artists
        val normalizedQuery = queryNormalizer.normalize(rawQuery)
        if (normalizedQuery.isBlank) return artists

        return artists.distinctBy {
            "${ProviderFormatter.canonicalProviderId(it.providerId)}:${it.providerArtistId}"
        }
            .map { artist -> artist to scorer.scoreArtist(artist.name, normalizedQuery) }
            .sortedWith(
                compareByDescending<Pair<CatalogArtist, Double>> { it.second }
                    .thenBy { providerPrioritySelector?.invoke(it.first.providerId) ?: 0 }
                    .thenByDescending { !it.first.artworkUrl.isNullOrBlank() }
                    .thenBy { it.first.providerArtistId }
            )
            .map { it.first }
    }

    private fun adjustedScore(item: DiscoveryItem, rawScore: Double): Double {
        if (rawScore <= 0.0) return 0.0
        return if (SearchDeduplicator.audioCapabilityLevel(item) == 1) {
            (rawScore - PREVIEW_RANKING_ADJUSTMENT).coerceAtLeast(1.0)
        } else {
            rawScore
        }
    }

    private fun relevanceBucket(score: Double): Int = when {
        score <= 0.0 -> 0
        else -> ((score / SCORE_BUCKET_SIZE).toInt()).coerceAtLeast(1)
    }

    private fun logDiagnostic(
        query: String,
        rawCount: Int,
        dedupCount: Int,
        topResult: String,
        topScore: Double
    ) {
        try {
            android.util.Log.d(
                TAG,
                "SEARCH_QUERY=\"$query\" RAW_COUNT=$rawCount DEDUP_COUNT=$dedupCount TOP_RESULT=\"$topResult\" SCORE=$topScore"
            )
        } catch (_: Exception) {
            // Safe in pure JVM environments where Android Log may not be present
        }
    }

    companion object {
        private const val TAG = "SearchRanker"
        private const val SCORE_BUCKET_SIZE = 100.0
        // Ensures preview-only results (e.g. Apple Music 30s previews) stay below matching
        // full-track results without pushing exact previews behind unrelated tracks.
        private const val PREVIEW_RANKING_ADJUSTMENT = 450.0

        /**
         * Canonical track provider priority used consistently across search, pagination,
         * use cases, and repository ranking:
         * 1. YouTube Music (ytm)
         * 2. JioSaavn (jiosaavn)
         * 3. Other full-track playable providers (Audius, MP3.pm, Musopen, ccMixter, Openverse, Jamendo)
         * 4. Internet Archive
         * 5. NetEase
         * 6. KuGou
         * 7. Apple Music / iTunes (preview-only)
         */
        fun defaultTrackProviderPriority(provider: String): Int =
            when (ProviderFormatter.canonicalProviderId(provider)) {
                "ytm" -> 1
                "jiosaavn" -> 2
                "internet_archive" -> 4
                "netease" -> 5
                "kugou" -> 6
                "itunes" -> 7
                else -> 3
            }
    }
}
