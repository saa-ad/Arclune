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

    override suspend fun search(query: String, limit: Int): List<DiscoveryItem> {
        return search(query, limit, null)
    }

    override suspend fun search(query: String, limit: Int, providerFilter: String?): List<DiscoveryItem> {
        val shouldSearchItunes = !MP3_PM_ONLY_TEST_MODE && (providerFilter == null || providerFilter.equals("itunes", ignoreCase = true))
        val itunesResults = if (shouldSearchItunes) {
            try {
                itunes.search(query, limit)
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

        return (itunesResults + providerItems)
            .distinctBy { "${it.provider}:${it.providerItemId}" }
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
        private const val MAX_CONCURRENT_PROVIDERS = 4
        private const val PROVIDER_SEARCH_TIMEOUT_MS = 15_000L
    }
}