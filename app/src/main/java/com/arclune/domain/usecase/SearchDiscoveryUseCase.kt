package com.arclune.domain.usecase

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.DiscoveryRepository
import javax.inject.Inject

class SearchDiscoveryUseCase @Inject constructor(
    private val discoveryRepository: DiscoveryRepository
) {
    /**
     * @return Result.Success(emptyList) for blank queries without network call.
     * Trimmed query is used for search. Caller handles debounce/cancellation.
     */
    suspend operator fun invoke(rawQuery: String): Result<List<DiscoveryItem>> {
        val query = rawQuery.trim()
        if (query.isBlank()) {
            return Result.Success(emptyList())
        }
        return discoveryRepository.search(query)
    }
}
