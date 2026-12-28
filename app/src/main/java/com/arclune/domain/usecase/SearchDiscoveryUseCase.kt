package com.arclune.domain.usecase

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject

class SearchDiscoveryUseCase @Inject constructor(
    private val discoveryRepository: DiscoveryRepository,
    private val searchRanker: SearchRanker = SearchRanker(
        queryNormalizer = SearchQueryNormalizer(),
        resultNormalizer = SearchResultNormalizer(SearchQueryNormalizer()),
        deduplicator = SearchDeduplicator(),
        scorer = SearchRelevanceScorer()
    ),
    /**
     * CPU-bound ranking (normalization, O(n²) dedupe, Levenshtein scoring,
     * sorting) runs here instead of the caller's thread. The caller is
     * typically the Main thread (DiscoverViewModel.viewModelScope), where
     * ~250 results previously blocked the UI for hundreds of milliseconds
     * after providers completed. [Dispatchers.Default] (not IO) is correct:
     * this is CPU work, not blocking I/O. Network fetching stays on the
     * providers' own dispatchers; only aggregation output is shifted.
     * withContext is cancellable, so a superseded query still aborts ranking.
     */
    @Dispatcher(ArcluneDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default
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
                if (result.data.isEmpty()) {
                    return Result.Success(emptyList())
                }
                // CPU-bound: keep off the caller's (usually Main) thread.
                val finalItems = withContext(defaultDispatcher) {
                    // Textual relevance leads in buckets; full-track playback tier and canonical
                    // provider priority (YTM > JioSaavn > others > Apple Music) resolve comparable matches.
                    searchRanker.rank(
                        rawQuery = query,
                        items = result.data,
                        providerPrioritySelector = if (providerFilter == null) SearchRanker::defaultTrackProviderPriority else null,
                        filterUnplayable = true
                    )
                }
                Result.Success(finalItems)
            }
            is Result.Error -> result
            is Result.Loading -> result
        }
    }
}
