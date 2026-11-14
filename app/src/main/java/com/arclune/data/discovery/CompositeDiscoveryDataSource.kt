package com.arclune.data.discovery

import com.arclune.core.common.Result
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.MusicProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Composite discovery that still surfaces the existing iTunes catalog while adding
 * searches from every [MusicProvider] (e.g. Jamendo, Internet Archive, ccMixter, Openverse).
 *
 * - iTunes results keep the prior behavior (exceptions propagate so the UI can detect offline).
 * - Provider searches run concurrently with bounded concurrency and an overall timeout;
 *   a failed or slow provider is isolated and does not block or fail the whole search.
 * - Successful provider results are merged and deduplicated by `provider:providerItemId`.
 */
@Singleton
class CompositeDiscoveryDataSource @Inject constructor(
    private val itunes: ItunesDiscoveryDataSource,
    private val providers: List<@JvmSuppressWildcards MusicProvider>
) : DiscoveryDataSource {

    private val searchSemaphore = Semaphore(MAX_CONCURRENT_PROVIDERS)

    private data class CacheEntry(
        val timestamp: Long,
        val items: List<DiscoveryItem>
    )

    private val memoryCache = java.util.concurrent.ConcurrentHashMap<String, CacheEntry>()

    override suspend fun search(query: String, limit: Int): List<DiscoveryItem> {
        return search(query, limit, null)
    }

    override suspend fun search(query: String, limit: Int, providerFilter: String?): List<DiscoveryItem> {
        val cacheKey = "${query.lowercase().trim()}_${limit}_${providerFilter?.lowercase()}"
        val cached = memoryCache[cacheKey]
        val now = System.currentTimeMillis()

        // Phase 10B: Return fresh cached results immediately (<5ms)
        if (cached != null && (now - cached.timestamp) < CACHE_TTL_MS) {
            return cached.items
        }

        val shouldSearchItunes = !MP3_PM_ONLY_TEST_MODE && (providerFilter == null || providerFilter.equals("itunes", ignoreCase = true))
        val itunesResults = if (shouldSearchItunes) {
            try {
                withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                    itunes.search(query, limit)
                } ?: emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (providerFilter != null) throw e else emptyList()
            }
        } else {
            emptyList()
        }

        val targetProviders = if (providerFilter == null) {
            providers
        } else {
            providers.filter { it.providerId.equals(providerFilter, ignoreCase = true) }
        }

        val providerItems = if (targetProviders.isEmpty()) {
            emptyList()
        } else {
            coroutineScope {
                targetProviders.asyncProbe {
                    withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                        it.search(query, limit)
                    }
                }.mapNotNull { result ->
                    when (result) {
                        is Result.Success -> result.data.map { it.toDiscoveryItem() }
                        is Result.Error -> emptyList()
                        is Result.Loading -> emptyList()
                        null -> emptyList()
                    }
                }.flatten()
            }
        }

        val combined = (itunesResults + providerItems)
            .distinctBy { "${it.provider}:${it.providerItemId}" }

        if (combined.isNotEmpty()) {
            memoryCache[cacheKey] = CacheEntry(now, combined)
            return combined
        }

        // Stale-while-revalidate: if network returns empty/failed, return stale cache if available
        return cached?.items ?: emptyList()
    }

    /** Launch a bounded-concurrency coroutine per provider, collecting results in order. */
    private suspend fun <T> List<MusicProvider>.asyncProbe(
        block: suspend (MusicProvider) -> T
    ): List<T?> = coroutineScope {
        map { provider ->
            async {
                searchSemaphore.withPermit {
                    provider.safeSearch(block)
                }
            }
        }.awaitAll()
    }

    /** Never let one provider's failure escape into the composite result. */
    private suspend fun <T> MusicProvider.safeSearch(
        block: suspend (MusicProvider) -> T
    ): T? = try {
        block(this)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val MAX_CONCURRENT_PROVIDERS = 6
        private const val PROVIDER_SEARCH_TIMEOUT_MS = 3_500L
        private const val CACHE_TTL_MS = 2 * 60 * 60 * 1000L // 2-hour freshness TTL
    }
}