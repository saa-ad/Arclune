package com.arclune.domain.search

import com.arclune.domain.model.DiscoveryItem
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Centralized, provider-neutral search ranking pipeline.
 *
 * Execution flow:
 * 1. Normalize query
 * 2. Normalize search results
 * 3. Deduplicate across providers
 * 4. Compute deterministic relevance scores
 * 5. Sort by relevance descending (tie-broken by metadata completeness)
 * 6. Return ranked [DiscoveryItem] list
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
        limit: Int? = null
    ): List<DiscoveryItem> {
        if (items.isEmpty()) return emptyList()

        val normalizedQuery = queryNormalizer.normalize(rawQuery)
        if (normalizedQuery.isBlank) return items

        // 1. Result normalization
        val normalizedResults = items.map { resultNormalizer.normalize(it) }

        // 2. Deduplication
        val dedupedResults = deduplicator.deduplicate(normalizedResults)

        // 3. Relevance scoring
        val scoredResults = dedupedResults.map { result ->
            val score = scorer.score(result, normalizedQuery)
            result to score
        }

        // 4. Stable sort by score descending, breaking ties by metadata quality
        val rankedPairs = scoredResults.sortedWith(
            compareByDescending<Pair<NormalizedSearchResult, Double>> { it.second }
                .thenByDescending { it.first.durationMs > 0 }
                .thenByDescending { !it.first.originalItem.previewUrl.isNullOrBlank() }
                .thenBy { it.first.providerItemId }
        )

        // Optional diagnostic debug logging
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
    }
}
