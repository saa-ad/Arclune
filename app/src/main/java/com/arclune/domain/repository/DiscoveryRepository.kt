package com.arclune.domain.repository

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem

interface DiscoveryRepository {
    suspend fun search(query: String): Result<List<DiscoveryItem>>
    suspend fun search(query: String, providerFilter: String? = null): Result<List<DiscoveryItem>> = search(query)
}
