package com.arclune.data.repository

import com.arclune.core.common.Result
import com.arclune.data.discovery.DiscoveryDataSource
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.DiscoveryRepository
import kotlinx.coroutines.CancellationException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DiscoveryRepositoryImpl @Inject constructor(
    private val discoveryDataSource: DiscoveryDataSource
) : DiscoveryRepository {

    override suspend fun search(query: String): Result<List<DiscoveryItem>> {
        return try {
            val items = discoveryDataSource.search(query)
            Result.Success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // Network/offline
            Result.Error(e, e.message ?: "Network unavailable")
        } catch (e: Exception) {
            // HTTP errors, malformed response, timeout, etc.
            Result.Error(e, e.message ?: "Discovery failed")
        }
    }

    override suspend fun search(query: String, providerFilter: String?): Result<List<DiscoveryItem>> {
        if (providerFilter == null) {
            return search(query)
        }
        return try {
            val items = discoveryDataSource.search(query, 25, providerFilter)
            Result.Success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            // Network/offline
            Result.Error(e, e.message ?: "Network unavailable")
        } catch (e: Exception) {
            // HTTP errors, malformed response, timeout, etc.
            Result.Error(e, e.message ?: "Discovery failed")
        }
    }

    override suspend fun search(
        query: String,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): Result<List<DiscoveryItem>> {
        if (excludedProviders.isEmpty()) {
            return search(query, providerFilter)
        }
        return try {
            val items = discoveryDataSource.search(query, 25, providerFilter, excludedProviders)
            Result.Success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.Error(e, e.message ?: "Network unavailable")
        } catch (e: Exception) {
            Result.Error(e, e.message ?: "Discovery failed")
        }
    }

    override suspend fun searchTracksPage(
        query: String,
        limitPerProvider: Int,
        cursors: Map<String, CatalogCursor?>,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): Result<CatalogBatchResult<DiscoveryItem>> {
        return try {
            val batch = discoveryDataSource.searchTracksPage(
                query = query,
                limitPerProvider = limitPerProvider,
                cursors = cursors,
                providerFilter = providerFilter,
                excludedProviders = excludedProviders
            )
            Result.Success(batch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Result.Error(e, e.message ?: "Network unavailable")
        } catch (e: Exception) {
            Result.Error(e, e.message ?: "Discovery failed")
        }
    }
}
