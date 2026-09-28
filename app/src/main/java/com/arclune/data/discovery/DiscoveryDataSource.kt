package com.arclune.data.discovery

import com.arclune.domain.model.DiscoveryItem

/**
 * Provider-neutral abstraction for online catalog discovery.
 * Domain layer depends only on this interface, not on Retrofit DTOs.
 */
interface DiscoveryDataSource {
    suspend fun search(query: String, limit: Int = 25): List<DiscoveryItem>
    suspend fun search(query: String, limit: Int = 25, providerFilter: String? = null): List<DiscoveryItem> = search(query, limit)
}
