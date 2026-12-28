package com.arclune.data.discovery

import com.arclune.core.common.Result
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.PagedTrackSearchCapable
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogProviderFailure
import com.arclune.domain.repository.CatalogProviderPageStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Composite discovery that surfaces iTunes metadata/previews concurrently with every
 * registered [MusicProvider] (e.g., JioSaavn, Audius, Jamendo, Internet Archive, Musopen, YTM).
 *
 * - Runs iTunes and all target [MusicProvider]s concurrently in the same [coroutineScope].
 * - Single-provider failures/timeouts are isolated when other providers succeed.
 * - When ALL attempted providers fail (e.g., offline), propagates an [IOException] / failure
 *   instead of silently returning empty results so offline UI states work reliably.
 */
@Singleton
class CompositeDiscoveryDataSource @Inject constructor(
    private val itunes: ItunesDiscoveryDataSource,
    private val providers: List<@JvmSuppressWildcards MusicProvider>
) : DiscoveryDataSource {

    private val searchSemaphore = Semaphore(MAX_CONCURRENT_PROVIDERS)

    private data class CacheEntry(
        val timestamp: Long,
        val items: List<DiscoveryItem>,
        val ttlMs: Long = CACHE_TTL_MS
    )

    private val memoryCache: MutableMap<String, CacheEntry> = Collections.synchronizedMap(
        object : LinkedHashMap<String, CacheEntry>(32, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean =
                size > MAX_SEARCH_CACHE_ENTRIES
        }
    )

    private val inFlightSearchLocks = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.sync.Mutex>()

    private sealed interface ProbeOutcome {
        data class Succeeded(val items: List<DiscoveryItem>) : ProbeOutcome
        data class Failed(val error: Exception) : ProbeOutcome
    }

    override suspend fun search(query: String, limit: Int): List<DiscoveryItem> =
        search(query, limit, null, emptySet())

    override suspend fun search(query: String, limit: Int, providerFilter: String?): List<DiscoveryItem> =
        search(query, limit, providerFilter, emptySet())

    override suspend fun search(
        query: String,
        limit: Int,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): List<DiscoveryItem> {
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()
        val normalizedFilter = providerFilter
            ?.let { ProviderFormatter.canonicalProviderId(it) }
            ?.takeIf { it.isNotBlank() }
        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return emptyList()
        }

        val excludedSuffix = if (normalizedExcluded.isEmpty()) {
            ""
        } else {
            "_excl=${normalizedExcluded.sorted().joinToString(",")}"
        }
        val cacheKey = "${query.lowercase().trim()}_${limit}_${normalizedFilter}$excludedSuffix"
        val cachedInitial = memoryCache[cacheKey]
        val nowInitial = System.currentTimeMillis()
        if (cachedInitial != null && (nowInitial - cachedInitial.timestamp) < cachedInitial.ttlMs) {
            return cachedInitial.items
        }

        val lock = inFlightSearchLocks.computeIfAbsent(cacheKey) { kotlinx.coroutines.sync.Mutex() }
        return try {
            lock.withLock {
                val cached = memoryCache[cacheKey]
                val now = System.currentTimeMillis()
                if (cached != null && (now - cached.timestamp) < cached.ttlMs) {
                    return@withLock cached.items
                }

                val shouldSearchItunes = !MP3_PM_ONLY_TEST_MODE &&
                    "itunes" !in normalizedExcluded &&
                    (normalizedFilter == null || normalizedFilter == "itunes")

                val targetProviders = (if (normalizedFilter == null) {
                    providers
                } else {
                    providers.filter { ProviderFormatter.isSameProvider(it.providerId, normalizedFilter) }
                }).filter { provider ->
                    ProviderFormatter.canonicalProviderId(provider.providerId) !in normalizedExcluded &&
                        (provider !is com.arclune.domain.catalog.ConfigurableCatalogProvider || provider.isProviderConfigured())
                }

                if (!shouldSearchItunes && targetProviders.isEmpty()) {
                    return@withLock emptyList()
                }

                val outcomes: List<ProbeOutcome> = coroutineScope {
                    val tasks = ArrayList<kotlinx.coroutines.Deferred<ProbeOutcome>>(targetProviders.size + 1)
                    if (shouldSearchItunes) {
                        tasks.add(async {
                            try {
                                val items = withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                                    itunes.search(query, limit)
                                }
                                if (items != null) ProbeOutcome.Succeeded(items)
                                else ProbeOutcome.Failed(IOException("iTunes search timed out"))
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                ProbeOutcome.Failed(e)
                            }
                        })
                    }

                    for (provider in targetProviders) {
                        tasks.add(async {
                            searchSemaphore.withPermit {
                                try {
                                    val result = withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                                        provider.search(query, limit)
                                    }
                                    when (result) {
                                        is Result.Success -> ProbeOutcome.Succeeded(result.data.map { it.toDiscoveryItem() })
                                        is Result.Error -> ProbeOutcome.Failed(
                                            result.exception as? Exception ?: Exception(result.exception)
                                        )
                                        is Result.Loading -> ProbeOutcome.Succeeded(emptyList())
                                        null -> ProbeOutcome.Failed(IOException("${provider.providerId} search timed out"))
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    ProbeOutcome.Failed(e)
                                }
                            }
                        })
                    }
                    tasks.awaitAll()
                }

                val combinedItems = mutableListOf<DiscoveryItem>()
                var anySuccess = false
                val failures = mutableListOf<Exception>()

                for (outcome in outcomes) {
                    when (outcome) {
                        is ProbeOutcome.Succeeded -> {
                            anySuccess = true
                            combinedItems.addAll(outcome.items)
                        }
                        is ProbeOutcome.Failed -> failures.add(outcome.error)
                    }
                }

                val combined = combinedItems.distinctBy {
                    val canonicalPid = ProviderFormatter.canonicalProviderId(it.provider)
                        .ifBlank { it.provider.lowercase() }
                    "$canonicalPid:${it.providerItemId}"
                }

                if (combined.isNotEmpty()) {
                    val entryTtl = if (failures.isEmpty()) CACHE_TTL_MS else PARTIAL_CACHE_TTL_MS
                    memoryCache[cacheKey] = CacheEntry(now, combined, entryTtl)
                    return@withLock combined
                }

                if (cached != null) {
                    return@withLock cached.items
                }

                if (!anySuccess && failures.isNotEmpty()) {
                    throw (failures.firstOrNull { it is IOException } ?: failures.first())
                }

                emptyList()
            }
        } finally {
            if (!lock.isLocked) {
                inFlightSearchLocks.remove(cacheKey, lock)
            }
        }
    }

    override suspend fun searchTracksPage(
        query: String,
        limitPerProvider: Int,
        cursors: Map<String, CatalogCursor?>,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): CatalogBatchResult<DiscoveryItem> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return CatalogBatchResult(items = emptyList())

        val boundedLimit = limitPerProvider.coerceIn(1, MAX_PAGE_LIMIT)
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()
        val normalizedFilter = providerFilter
            ?.let { ProviderFormatter.canonicalProviderId(it) }
            ?.takeIf { it.isNotBlank() }
        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return CatalogBatchResult(items = emptyList(), paginationSupported = false)
        }

        val normalizedCursors = buildMap {
            for ((rawPid, cursor) in cursors) {
                val canonical = ProviderFormatter.canonicalProviderId(rawPid)
                if (canonical.isNotEmpty()) put(canonical, cursor)
            }
        }

        val shouldSearchItunes = !MP3_PM_ONLY_TEST_MODE &&
            "itunes" !in normalizedExcluded &&
            (normalizedFilter == null || normalizedFilter == "itunes")

        val targetProviders = (if (normalizedFilter == null) {
            providers
        } else {
            providers.filter { ProviderFormatter.isSameProvider(it.providerId, normalizedFilter) }
        }).filter { provider ->
            ProviderFormatter.canonicalProviderId(provider.providerId) !in normalizedExcluded &&
                (provider !is com.arclune.domain.catalog.ConfigurableCatalogProvider || provider.isProviderConfigured())
        }

        val pagedCapableCount = (if (shouldSearchItunes) 1 else 0) +
            targetProviders.count { it is PagedTrackSearchCapable }

        val outcomes: List<Pair<String, CatalogResult<CatalogPage<DiscoveryItem>>>> = coroutineScope {
            val tasks = mutableListOf<kotlinx.coroutines.Deferred<Pair<String, CatalogResult<CatalogPage<DiscoveryItem>>>>>()
            if (shouldSearchItunes) {
                val cursor = normalizedCursors["itunes"]
                tasks.add(async {
                    if (cursor == CatalogCursor.End) {
                        "itunes" to CatalogResult.Success(CatalogPage(emptyList(), nextCursor = null, hasMore = false))
                    } else {
                        val pageResult = try {
                            withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                                itunes.searchPage(trimmedQuery, boundedLimit, cursor)
                            } ?: CatalogResult.Error("itunes", "iTunes search timed out")
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            CatalogResult.Error("itunes", e.message ?: "iTunes search failed", e)
                        }
                        "itunes" to pageResult
                    }
                })
            }

            for (provider in targetProviders) {
                val canonicalPid = ProviderFormatter.canonicalProviderId(provider.providerId)
                val cursor = normalizedCursors[canonicalPid]
                tasks.add(async {
                    searchSemaphore.withPermit {
                        if (cursor == CatalogCursor.End) {
                            canonicalPid to CatalogResult.Success(
                                CatalogPage(emptyList(), nextCursor = null, hasMore = false)
                            )
                        } else if (provider is PagedTrackSearchCapable) {
                            val pageResult = try {
                                withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                                    when (val res = provider.searchTracksPage(trimmedQuery, boundedLimit, cursor)) {
                                        is CatalogResult.Success -> CatalogResult.Success(
                                            CatalogPage(
                                                items = res.data.items.map { it.toDiscoveryItem() },
                                                nextCursor = res.data.nextCursor,
                                                totalCount = res.data.totalCount,
                                                hasMore = res.data.hasMore
                                            )
                                        )
                                        is CatalogResult.Error -> res
                                        is CatalogResult.NotFound -> res
                                        is CatalogResult.Unsupported -> res
                                    }
                                } ?: CatalogResult.Error(canonicalPid, "$canonicalPid search timed out")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                CatalogResult.Error(canonicalPid, e.message ?: "$canonicalPid search failed", e)
                            }
                            canonicalPid to pageResult
                        } else if (cursor != null) {
                            canonicalPid to CatalogResult.Unsupported(canonicalPid, "searchTracksPage")
                        } else {
                            val singlePageResult = try {
                                withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                                    when (val res = provider.search(trimmedQuery, boundedLimit)) {
                                        is Result.Success -> CatalogResult.Success(
                                            CatalogPage(
                                                items = res.data.map { it.toDiscoveryItem() },
                                                nextCursor = null,
                                                hasMore = false
                                            )
                                        )
                                        is Result.Error -> CatalogResult.Error(
                                            canonicalPid,
                                            res.message ?: res.exception.message ?: "$canonicalPid search failed",
                                            res.exception
                                        )
                                        is Result.Loading -> CatalogResult.Error(canonicalPid, "Unexpected loading state")
                                    }
                                } ?: CatalogResult.Error(canonicalPid, "$canonicalPid search timed out")
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                CatalogResult.Error(canonicalPid, e.message ?: "$canonicalPid search failed", e)
                            }
                            canonicalPid to singlePageResult
                        }
                    }
                })
            }
            tasks.awaitAll()
        }

        val combinedItems = mutableListOf<DiscoveryItem>()
        val succeeded = linkedSetOf<String>()
        val failed = linkedMapOf<String, CatalogProviderFailure>()
        val unsupported = linkedSetOf<String>()
        val pageStatuses = mutableListOf<CatalogProviderPageStatus>()
        val nextCursors = linkedMapOf<String, CatalogCursor?>()

        for ((pid, outcome) in outcomes) {
            when (outcome) {
                is CatalogResult.Success -> {
                    val dedupedForProvider = outcome.data.items.distinctBy {
                        val itemPid = ProviderFormatter.canonicalProviderId(it.provider).ifBlank { pid }
                        "$itemPid:${it.providerItemId}"
                    }
                    combinedItems.addAll(dedupedForProvider)
                    succeeded.add(pid)
                    nextCursors[pid] = outcome.data.nextCursor
                    pageStatuses.add(
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = dedupedForProvider.size,
                            requestedLimit = boundedLimit,
                            hasMore = outcome.data.hasMore,
                            nextCursor = outcome.data.nextCursor,
                            totalCount = outcome.data.totalCount
                        )
                    )
                }
                is CatalogResult.NotFound -> {
                    succeeded.add(pid)
                    nextCursors[pid] = null
                    pageStatuses.add(
                        CatalogProviderPageStatus(pid, 0, boundedLimit, hasMore = false)
                    )
                }
                is CatalogResult.Unsupported -> {
                    unsupported.add(pid)
                    nextCursors[pid] = null
                    pageStatuses.add(
                        CatalogProviderPageStatus(pid, 0, boundedLimit, hasMore = false, unsupported = true)
                    )
                }
                is CatalogResult.Error -> {
                    failed[pid] = CatalogProviderFailure(pid, outcome.message, outcome.cause)
                }
            }
        }

        val dedupedAll = combinedItems.distinctBy {
            val itemPid = ProviderFormatter.canonicalProviderId(it.provider).ifBlank { it.provider.lowercase() }
            "$itemPid:${it.providerItemId}"
        }

        return CatalogBatchResult(
            items = dedupedAll,
            succeededProviders = succeeded,
            failedProviders = failed,
            unsupportedProviders = unsupported,
            providerPages = pageStatuses,
            paginationSupported = pagedCapableCount > 0,
            providerCursors = nextCursors
        )
    }

    companion object {
        private const val MAX_CONCURRENT_PROVIDERS = 6
        private const val MAX_PAGE_LIMIT = 50
        private const val PARTIAL_CACHE_TTL_MS = 20_000L
        private const val PROVIDER_SEARCH_TIMEOUT_MS = 5_000L
        private const val CACHE_TTL_MS = 30 * 60 * 1000L
        private const val MAX_SEARCH_CACHE_ENTRIES = 64
    }
}
