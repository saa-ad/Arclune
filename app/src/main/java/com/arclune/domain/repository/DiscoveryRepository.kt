package com.arclune.domain.repository

import com.arclune.core.common.Result
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.model.DiscoveryItem

interface DiscoveryRepository {
    suspend fun search(query: String): Result<List<DiscoveryItem>>
    suspend fun search(query: String, providerFilter: String? = null): Result<List<DiscoveryItem>> = search(query)
    suspend fun search(
        query: String,
        providerFilter: String? = null,
        excludedProviders: Set<String>
    ): Result<List<DiscoveryItem>> = search(query, providerFilter)

    suspend fun searchTracksPage(
        query: String,
        limitPerProvider: Int = 25,
        cursors: Map<String, CatalogCursor?> = emptyMap(),
        providerFilter: String? = null,
        excludedProviders: Set<String> = emptySet()
    ): Result<CatalogBatchResult<DiscoveryItem>> {
        if (cursors.values.any { it != null }) {
            return Result.Success(CatalogBatchResult(items = emptyList(), paginationSupported = false))
        }
        return when (val result = search(query, providerFilter, excludedProviders)) {
            is Result.Success -> Result.Success(
                CatalogBatchResult(
                    items = result.data,
                    paginationSupported = false
                )
            )
            is Result.Error -> result
            is Result.Loading -> Result.Loading
        }
    }
}
