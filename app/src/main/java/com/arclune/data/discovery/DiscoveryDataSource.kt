package com.arclune.data.discovery

import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.CatalogBatchResult

/**
 * Provider-neutral abstraction for online catalog discovery.
 * Domain layer depends only on this interface, not on Retrofit DTOs.
 */
interface DiscoveryDataSource {
    suspend fun search(query: String, limit: Int = 25): List<DiscoveryItem>
    suspend fun search(query: String, limit: Int = 25, providerFilter: String? = null): List<DiscoveryItem> = search(query, limit)
    suspend fun search(
        query: String,
        limit: Int = 25,
        providerFilter: String? = null,
        excludedProviders: Set<String>
    ): List<DiscoveryItem> = search(query, limit, providerFilter)

    suspend fun searchTracksPage(
        query: String,
        limitPerProvider: Int = 25,
        cursors: Map<String, CatalogCursor?> = emptyMap(),
        providerFilter: String? = null,
        excludedProviders: Set<String> = emptySet()
    ): CatalogBatchResult<DiscoveryItem> {
        val hasNonInitialCursor = cursors.values.any { it != null }
        if (hasNonInitialCursor) {
            return CatalogBatchResult(items = emptyList(), paginationSupported = false)
        }
        return CatalogBatchResult(
            items = search(query, limitPerProvider, providerFilter, excludedProviders),
            paginationSupported = false
        )
    }
}
