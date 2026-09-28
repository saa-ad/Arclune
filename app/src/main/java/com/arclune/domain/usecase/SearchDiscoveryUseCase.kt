package com.arclune.domain.usecase

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import javax.inject.Inject

class SearchDiscoveryUseCase @Inject constructor(
    private val discoveryRepository: DiscoveryRepository,
    private val searchRanker: SearchRanker = SearchRanker(
        queryNormalizer = SearchQueryNormalizer(),
        resultNormalizer = SearchResultNormalizer(SearchQueryNormalizer()),
        deduplicator = SearchDeduplicator(),
        scorer = SearchRelevanceScorer()
    )
) {
    /**
     * @return Result.Success(emptyList) for blank queries without network call.
     * Trimmed query is used for search. Caller handles debounce/cancellation.
     */
    suspend operator fun invoke(rawQuery: String, providerFilter: String? = null): Result<List<DiscoveryItem>> {
        val query = rawQuery.trim()
        if (query.isBlank()) {
            return Result.Success(emptyList())
        }
        val result = if (providerFilter != null) {
            discoveryRepository.search(query, providerFilter)
        } else {
            discoveryRepository.search(query)
        }
        return when (result) {
            is Result.Success -> {
                val ranked = searchRanker.rank(query, result.data)
                // When "All" is selected (providerFilter == null), sort by fixed priority:
                // 1: JioSaavn, 2: Jamendo/YT Music/others, 3: iTunes, 4: Internet Archive
                // while preserving intra-provider search relevance via stable sorting.
                val finalItems = if (providerFilter == null) {
                    ranked.sortedWith(compareBy { providerPriority(it.provider) })
                } else {
                    ranked
                }
                Result.Success(finalItems)
            }
            is Result.Error -> result
            is Result.Loading -> result
        }
    }

    private fun providerPriority(provider: String): Int {
        return when (provider.lowercase()) {
            "jiosaavn" -> 1
            "itunes" -> 3
            "internet_archive", "archiveorg", "archive" -> 4
            else -> 2 // Jamendo, MP3.pm, Musopen, ccMixter, Openverse, etc.
        }
    }
}
