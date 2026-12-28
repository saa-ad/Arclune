package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.catalog.AlbumDetailCapable
import com.arclune.domain.catalog.AlbumSearchCapable
import com.arclune.domain.catalog.ArtistAlbumsCapable
import com.arclune.domain.catalog.ArtistDetailCapable
import com.arclune.domain.catalog.ArtistSearchCapable
import com.arclune.domain.catalog.ArtistTracksCapable
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.ConfigurableCatalogProvider
import com.arclune.domain.catalog.RelatedTracksCapable
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.toCatalogTrack
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogEnrichmentStatus
import com.arclune.domain.repository.CatalogProviderFailure
import com.arclune.domain.repository.CatalogProviderPageStatus
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.CatalogEntityDeduplicator
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Orchestrates remote catalogue browsing across registered provider capability sets
 * and reconciles remote tracks conservatively against the local library snapshot.
 *
 * Does not own playback, queue management, download execution, or UI state.
 */
@Singleton
class CatalogRepositoryImpl internal constructor(
    private val discoveryRepository: DiscoveryRepository,
    private val musicRepository: MusicRepository,
    albumSearchProviders: Set<AlbumSearchCapable>,
    albumDetailProviders: Set<AlbumDetailCapable>,
    artistSearchProviders: Set<ArtistSearchCapable>,
    artistDetailProviders: Set<ArtistDetailCapable>,
    artistAlbumsProviders: Set<ArtistAlbumsCapable>,
    artistTracksProviders: Set<ArtistTracksCapable>,
    relatedTracksProviders: Set<RelatedTracksCapable>,
    private val ioDispatcher: CoroutineDispatcher,
    private val defaultDispatcher: CoroutineDispatcher,
    private val searchRanker: SearchRanker = defaultSearchRanker(),
    private val providerTimeoutMs: Long = DEFAULT_PROVIDER_TIMEOUT_MS,
    private val librarySnapshotTimeoutMs: Long = DEFAULT_LIBRARY_SNAPSHOT_TIMEOUT_MS,
    private val detailCacheTtlMs: Long = DEFAULT_DETAIL_CACHE_TTL_MS,
    private val searchCacheTtlMs: Long = DEFAULT_SEARCH_CACHE_TTL_MS,
    private val maxDetailCacheEntries: Int = DEFAULT_MAX_DETAIL_CACHE_ENTRIES,
    private val maxSearchCacheEntries: Int = DEFAULT_MAX_SEARCH_CACHE_ENTRIES,
    private val clockMs: () -> Long = System::currentTimeMillis
) : CatalogRepository {

    @Inject
    constructor(
        discoveryRepository: DiscoveryRepository,
        musicRepository: MusicRepository,
        albumSearchProviders: Set<@JvmSuppressWildcards AlbumSearchCapable>,
        albumDetailProviders: Set<@JvmSuppressWildcards AlbumDetailCapable>,
        artistSearchProviders: Set<@JvmSuppressWildcards ArtistSearchCapable>,
        artistDetailProviders: Set<@JvmSuppressWildcards ArtistDetailCapable>,
        artistAlbumsProviders: Set<@JvmSuppressWildcards ArtistAlbumsCapable>,
        artistTracksProviders: Set<@JvmSuppressWildcards ArtistTracksCapable>,
        relatedTracksProviders: Set<@JvmSuppressWildcards RelatedTracksCapable>,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher
    ) : this(
        discoveryRepository = discoveryRepository,
        musicRepository = musicRepository,
        albumSearchProviders = albumSearchProviders,
        albumDetailProviders = albumDetailProviders,
        artistSearchProviders = artistSearchProviders,
        artistDetailProviders = artistDetailProviders,
        artistAlbumsProviders = artistAlbumsProviders,
        artistTracksProviders = artistTracksProviders,
        relatedTracksProviders = relatedTracksProviders,
        ioDispatcher = ioDispatcher,
        defaultDispatcher = defaultDispatcher,
        searchRanker = defaultSearchRanker(),
        providerTimeoutMs = DEFAULT_PROVIDER_TIMEOUT_MS,
        librarySnapshotTimeoutMs = DEFAULT_LIBRARY_SNAPSHOT_TIMEOUT_MS,
        detailCacheTtlMs = DEFAULT_DETAIL_CACHE_TTL_MS,
        searchCacheTtlMs = DEFAULT_SEARCH_CACHE_TTL_MS,
        maxDetailCacheEntries = DEFAULT_MAX_DETAIL_CACHE_ENTRIES,
        maxSearchCacheEntries = DEFAULT_MAX_SEARCH_CACHE_ENTRIES,
        clockMs = System::currentTimeMillis
    )

    private val albumSearchRegistry = buildRegistry(albumSearchProviders) { it.providerId }
    private val albumDetailRegistry = buildRegistry(albumDetailProviders) { it.providerId }
    private val artistSearchRegistry = buildRegistry(artistSearchProviders) { it.providerId }
    private val artistDetailRegistry = buildRegistry(artistDetailProviders) { it.providerId }
    private val artistAlbumsRegistry = buildRegistry(artistAlbumsProviders) { it.providerId }
    private val artistTracksRegistry = buildRegistry(artistTracksProviders) { it.providerId }
    private val relatedTracksRegistry = buildRegistry(relatedTracksProviders) { it.providerId }

    private val browseSemaphore = Semaphore(MAX_CONCURRENT_PROVIDERS)
    private val inFlightScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val albumDetailCache = BoundedTtlCache<String, CatalogAlbum>(maxDetailCacheEntries, detailCacheTtlMs, clockMs)
    private val artistDetailCache = BoundedTtlCache<String, CatalogArtistResolution>(maxDetailCacheEntries, detailCacheTtlMs, clockMs)
    private val albumSearchCache = BoundedTtlCache<String, CatalogBatchResult<CatalogAlbum>>(maxSearchCacheEntries, searchCacheTtlMs, clockMs)
    private val artistSearchCache = BoundedTtlCache<String, CatalogBatchResult<CatalogArtist>>(maxSearchCacheEntries, searchCacheTtlMs, clockMs)

    private val inFlightAlbums = ConcurrentHashMap<String, Deferred<CatalogResult<CatalogAlbum>>>()
    private val inFlightArtists = ConcurrentHashMap<String, Deferred<CatalogResult<CatalogArtistResolution>>>()

    override suspend fun searchTracks(
        query: String,
        limit: Int,
        offset: Int,
        providerFilter: String?
    ): CatalogBatchResult<CatalogTrack> = searchTracks(
        query = query,
        limit = limit,
        offset = offset,
        providerFilter = providerFilter,
        excludedProviders = emptySet()
    )

    override suspend fun searchTracks(
        query: String,
        limit: Int,
        offset: Int,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogTrack> {
        val trimmedQuery = query.trim()
        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)
        val normalizedFilter = providerFilter?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (trimmedQuery.isEmpty()) {
            return CatalogBatchResult(
                items = emptyList(),
                paginationSupported = true
            )
        }

        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return CatalogBatchResult(
                items = emptyList(),
                paginationSupported = false
            )
        }

        if (safeOffset > 0) {
            return CatalogBatchResult(
                items = emptyList(),
                unsupportedProviders = normalizedFilter?.let(::setOf).orEmpty(),
                paginationSupported = false
            )
        }

        val discoveryResult = if (normalizedExcluded.isNotEmpty()) {
            discoveryRepository.search(trimmedQuery, normalizedFilter, normalizedExcluded)
        } else if (normalizedFilter != null) {
            discoveryRepository.search(trimmedQuery, normalizedFilter)
        } else {
            discoveryRepository.search(trimmedQuery)
        }

        return when (discoveryResult) {
            is Result.Success -> {
                val filteredData = if (normalizedExcluded.isEmpty()) {
                    discoveryResult.data
                } else {
                    discoveryResult.data.filter {
                        ProviderFormatter.canonicalProviderId(it.provider) !in normalizedExcluded
                    }
                }
                val rankedItems = withContext(defaultDispatcher) {
                    searchRanker.rank(
                        rawQuery = trimmedQuery,
                        items = filteredData,
                        providerPrioritySelector = if (normalizedFilter == null) SearchRanker::defaultTrackProviderPriority else null,
                        filterUnplayable = true
                    )
                }.take(safeLimit)

                val catalogTracks = rankedItems.map { it.toCatalogTrack() }
                val reconciled = reconcileTracks(catalogTracks)
                val succeeded = reconciled.map { it.providerId }.toSet()

                CatalogBatchResult(
                    items = reconciled,
                    succeededProviders = succeeded,
                    providerPages = succeeded.map { pid ->
                        val count = reconciled.count { it.providerId == pid }
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = count,
                            requestedLimit = safeLimit,
                            hasMore = false
                        )
                    },
                    paginationSupported = false
                )
            }
            is Result.Error -> {
                val pid = normalizedFilter ?: "discovery"
                CatalogBatchResult(
                    items = emptyList(),
                    failedProviders = mapOf(
                        pid to CatalogProviderFailure(
                            providerId = pid,
                            message = discoveryResult.message ?: discoveryResult.exception.message ?: "Track search failed",
                            cause = discoveryResult.exception
                        )
                    ),
                    paginationSupported = false
                )
            }
            is Result.Loading -> CatalogBatchResult(items = emptyList(), paginationSupported = false)
        }
    }

    override suspend fun searchTracksPage(
        query: String,
        limitPerProvider: Int,
        cursors: Map<String, CatalogCursor?>,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogTrack> {
        val trimmedQuery = query.trim()
        val safeLimit = limitPerProvider.coerceIn(1, MAX_SEARCH_LIMIT)
        val normalizedFilter = providerFilter?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (trimmedQuery.isEmpty()) {
            return CatalogBatchResult(items = emptyList(), paginationSupported = true)
        }
        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return CatalogBatchResult(items = emptyList(), paginationSupported = false)
        }

        val normalizedCursors = normalizeCursorMap(cursors)
        val pagedResult = discoveryRepository.searchTracksPage(
            query = trimmedQuery,
            limitPerProvider = safeLimit,
            cursors = normalizedCursors,
            providerFilter = normalizedFilter,
            excludedProviders = normalizedExcluded
        )

        return when (pagedResult) {
            is Result.Success -> {
                val rawBatch = pagedResult.data
                val filteredItems = rawBatch.items
                    .filter {
                        val canonicalPid = ProviderFormatter.canonicalProviderId(it.provider)
                        canonicalPid !in normalizedExcluded &&
                            (normalizedFilter == null || canonicalPid == normalizedFilter)
                    }
                    .distinctBy {
                        val canonicalPid = ProviderFormatter.canonicalProviderId(it.provider)
                        "$canonicalPid:${it.providerItemId}"
                    }

                val rankedItems = withContext(defaultDispatcher) {
                    searchRanker.rank(
                        rawQuery = trimmedQuery,
                        items = filteredItems,
                        providerPrioritySelector = if (normalizedFilter == null) SearchRanker::defaultTrackProviderPriority else null,
                        filterUnplayable = true
                    )
                }

                val reconciled = reconcileTracks(rankedItems.map { it.toCatalogTrack() })
                val succeeded = if (rawBatch.succeededProviders.isNotEmpty()) {
                    rawBatch.succeededProviders.map { ProviderFormatter.canonicalProviderId(it) }.toSet()
                } else {
                    reconciled.map { it.providerId }.toSet()
                }
                CatalogBatchResult<CatalogTrack>(
                    items = reconciled,
                    succeededProviders = succeeded,
                    failedProviders = rawBatch.failedProviders,
                    unsupportedProviders = rawBatch.unsupportedProviders,
                    providerPages = rawBatch.providerPages,
                    paginationSupported = rawBatch.paginationSupported,
                    providerCursors = rawBatch.providerCursors
                )
            }
            is Result.Error -> {
                val pid = normalizedFilter ?: "discovery"
                CatalogBatchResult(
                    items = emptyList(),
                    failedProviders = mapOf(
                        pid to CatalogProviderFailure(
                            providerId = pid,
                            message = pagedResult.message ?: pagedResult.exception.message ?: "Track search failed",
                            cause = pagedResult.exception
                        )
                    ),
                    paginationSupported = false
                )
            }
            is Result.Loading -> CatalogBatchResult(items = emptyList(), paginationSupported = false)
        }
    }

    override suspend fun searchAlbums(
        query: String,
        limitPerProvider: Int,
        offset: Int,
        providerFilter: String?
    ): CatalogBatchResult<CatalogAlbum> = searchAlbums(
        query = query,
        limitPerProvider = limitPerProvider,
        offset = offset,
        providerFilter = providerFilter,
        excludedProviders = emptySet()
    )

    override suspend fun searchAlbums(
        query: String,
        limitPerProvider: Int,
        offset: Int,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogAlbum> {
        val trimmedQuery = query.trim()
        val safeLimit = limitPerProvider.coerceIn(1, MAX_SEARCH_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)
        val normalizedFilter = providerFilter?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (trimmedQuery.isEmpty()) {
            return CatalogBatchResult(items = emptyList())
        }

        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return CatalogBatchResult(items = emptyList())
        }

        if (normalizedFilter != null && normalizedFilter !in albumSearchRegistry) {
            return CatalogBatchResult(
                items = emptyList(),
                unsupportedProviders = setOf(normalizedFilter),
                providerPages = listOf(
                    CatalogProviderPageStatus(
                        providerId = normalizedFilter,
                        returnedCount = 0,
                        requestedLimit = safeLimit,
                        hasMore = false,
                        unsupported = true
                    )
                )
            )
        }

        val excludedKey = if (normalizedExcluded.isEmpty()) "" else ":excl=${normalizedExcluded.sorted().joinToString(",")}"
        val cacheKey = "album:${normalizedFilter ?: "*"}:${trimmedQuery.lowercase()}:$safeLimit:$safeOffset$excludedKey"
        albumSearchCache.get(cacheKey)?.let { return it }

        val targets = selectTargets(albumSearchRegistry, normalizedFilter, normalizedExcluded)
        val rawBatch = fanOutSearch(
            targets = targets,
            requestedLimit = safeLimit,
            callProvider = { _, provider ->
                provider.searchAlbums(trimmedQuery, safeLimit, safeOffset)
            },
            identitySelector = { album ->
                "${ProviderFormatter.canonicalProviderId(album.providerId)}:${album.providerAlbumId}"
            }
        )
        val rankedItems = withContext(defaultDispatcher) {
            val deduped = CatalogEntityDeduplicator.deduplicateAlbums(rawBatch.items)
            searchRanker.rankAlbums(trimmedQuery, deduped) { pid ->
                SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(pid))
            }
        }
        val batch = rawBatch.copy(items = rankedItems)

        if (batch.failedProviders.isEmpty()) {
            albumSearchCache.put(cacheKey, batch)
        }
        return batch
    }

    override suspend fun searchAlbumsPage(
        query: String,
        limitPerProvider: Int,
        cursors: Map<String, CatalogCursor?>,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogAlbum> {
        val trimmedQuery = query.trim()
        val safeLimit = limitPerProvider.coerceIn(1, MAX_SEARCH_LIMIT)
        val normalizedFilter = providerFilter?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (trimmedQuery.isEmpty()) return CatalogBatchResult(items = emptyList())
        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return CatalogBatchResult(items = emptyList())
        }
        if (normalizedFilter != null && normalizedFilter !in albumSearchRegistry) {
            return unsupportedBatchResult(normalizedFilter, safeLimit)
        }

        val normalizedCursors = normalizeCursorMap(cursors)
        val cursorKey = cursorCacheSuffix(normalizedCursors)
        val excludedKey = if (normalizedExcluded.isEmpty()) "" else ":excl=${normalizedExcluded.sorted().joinToString(",")}"
        val cacheKey = "albumPage:${normalizedFilter ?: "*"}:${trimmedQuery.lowercase()}:$safeLimit:$cursorKey$excludedKey"
        albumSearchCache.get(cacheKey)?.let { return it }

        val targets = selectTargets(albumSearchRegistry, normalizedFilter, normalizedExcluded)
        val rawBatch = fanOutPagedSearch(
            targets = targets,
            requestedLimit = safeLimit,
            cursors = normalizedCursors,
            callProvider = { _, provider, cursor ->
                provider.searchAlbumsPage(trimmedQuery, safeLimit, cursor)
            },
            identitySelector = { album ->
                "${ProviderFormatter.canonicalProviderId(album.providerId)}:${album.providerAlbumId}"
            }
        )
        val rankedItems = withContext(defaultDispatcher) {
            val deduped = CatalogEntityDeduplicator.deduplicateAlbums(rawBatch.items)
            searchRanker.rankAlbums(trimmedQuery, deduped) { pid ->
                SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(pid))
            }
        }
        val batch = rawBatch.copy(items = rankedItems)
        if (batch.failedProviders.isEmpty()) {
            albumSearchCache.put(cacheKey, batch)
        }
        return batch
    }

    override suspend fun searchArtists(
        query: String,
        limitPerProvider: Int,
        offset: Int,
        providerFilter: String?
    ): CatalogBatchResult<CatalogArtist> = searchArtists(
        query = query,
        limitPerProvider = limitPerProvider,
        offset = offset,
        providerFilter = providerFilter,
        excludedProviders = emptySet()
    )

    override suspend fun searchArtists(
        query: String,
        limitPerProvider: Int,
        offset: Int,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogArtist> {
        val trimmedQuery = query.trim()
        val safeLimit = limitPerProvider.coerceIn(1, MAX_SEARCH_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)
        val normalizedFilter = providerFilter?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (trimmedQuery.isEmpty()) {
            return CatalogBatchResult(items = emptyList())
        }

        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return CatalogBatchResult(items = emptyList())
        }

        if (normalizedFilter != null && normalizedFilter !in artistSearchRegistry) {
            return CatalogBatchResult(
                items = emptyList(),
                unsupportedProviders = setOf(normalizedFilter),
                providerPages = listOf(
                    CatalogProviderPageStatus(
                        providerId = normalizedFilter,
                        returnedCount = 0,
                        requestedLimit = safeLimit,
                        hasMore = false,
                        unsupported = true
                    )
                )
            )
        }

        val excludedKey = if (normalizedExcluded.isEmpty()) "" else ":excl=${normalizedExcluded.sorted().joinToString(",")}"
        val cacheKey = "artist:${normalizedFilter ?: "*"}:${trimmedQuery.lowercase()}:$safeLimit:$safeOffset$excludedKey"
        artistSearchCache.get(cacheKey)?.let { return it }

        val targets = selectTargets(artistSearchRegistry, normalizedFilter, normalizedExcluded)
        val rawBatch = fanOutSearch(
            targets = targets,
            requestedLimit = safeLimit,
            callProvider = { _, provider ->
                provider.searchArtists(trimmedQuery, safeLimit, safeOffset)
            },
            identitySelector = { artist ->
                "${ProviderFormatter.canonicalProviderId(artist.providerId)}:${artist.providerArtistId}"
            }
        )
        val rankedItems = withContext(defaultDispatcher) {
            val deduped = CatalogEntityDeduplicator.deduplicateArtists(rawBatch.items)
            searchRanker.rankArtists(trimmedQuery, deduped) { pid ->
                SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(pid))
            }
        }
        val batch = rawBatch.copy(items = rankedItems)

        if (batch.failedProviders.isEmpty()) {
            artistSearchCache.put(cacheKey, batch)
        }
        return batch
    }

    override suspend fun searchArtistsPage(
        query: String,
        limitPerProvider: Int,
        cursors: Map<String, CatalogCursor?>,
        providerFilter: String?,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogArtist> {
        val trimmedQuery = query.trim()
        val safeLimit = limitPerProvider.coerceIn(1, MAX_SEARCH_LIMIT)
        val normalizedFilter = providerFilter?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        val normalizedExcluded = excludedProviders
            .map { ProviderFormatter.canonicalProviderId(it) }
            .filter { it.isNotBlank() }
            .toSet()

        if (trimmedQuery.isEmpty()) return CatalogBatchResult(items = emptyList())
        if (normalizedFilter != null && normalizedFilter in normalizedExcluded) {
            return CatalogBatchResult(items = emptyList())
        }
        if (normalizedFilter != null && normalizedFilter !in artistSearchRegistry) {
            return unsupportedBatchResult(normalizedFilter, safeLimit)
        }

        val normalizedCursors = normalizeCursorMap(cursors)
        val cursorKey = cursorCacheSuffix(normalizedCursors)
        val excludedKey = if (normalizedExcluded.isEmpty()) "" else ":excl=${normalizedExcluded.sorted().joinToString(",")}"
        val cacheKey = "artistPage:${normalizedFilter ?: "*"}:${trimmedQuery.lowercase()}:$safeLimit:$cursorKey$excludedKey"
        artistSearchCache.get(cacheKey)?.let { return it }

        val targets = selectTargets(artistSearchRegistry, normalizedFilter, normalizedExcluded)
        val rawBatch = fanOutPagedSearch(
            targets = targets,
            requestedLimit = safeLimit,
            cursors = normalizedCursors,
            callProvider = { _, provider, cursor ->
                provider.searchArtistsPage(trimmedQuery, safeLimit, cursor)
            },
            identitySelector = { artist ->
                "${ProviderFormatter.canonicalProviderId(artist.providerId)}:${artist.providerArtistId}"
            }
        )
        val rankedItems = withContext(defaultDispatcher) {
            val deduped = CatalogEntityDeduplicator.deduplicateArtists(rawBatch.items)
            searchRanker.rankArtists(trimmedQuery, deduped) { pid ->
                SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(pid))
            }
        }
        val batch = rawBatch.copy(items = rankedItems)
        if (batch.failedProviders.isEmpty()) {
            artistSearchCache.put(cacheKey, batch)
        }
        return batch
    }

    override suspend fun getAlbum(
        providerId: String,
        providerAlbumId: String
    ): CatalogResult<CatalogAlbum> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedAlbumId = providerAlbumId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getAlbum")
        }
        if (trimmedAlbumId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerAlbumId)
        }

        val provider = albumDetailRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getAlbum")

        val cacheKey = "album:$canonicalPid:$trimmedAlbumId"
        val rawResult = albumDetailCache.get(cacheKey)?.let { CatalogResult.Success(it) }
            ?: runSharedFlight(inFlightAlbums, cacheKey) {
                val res = executeTimedProviderCall(canonicalPid, "getAlbum") {
                    provider.getAlbum(trimmedAlbumId)
                }
                if (res is CatalogResult.Success) {
                    albumDetailCache.put(cacheKey, res.data)
                }
                res
            }

        return when (rawResult) {
            is CatalogResult.Success -> {
                val album = rawResult.data
                val reconciledTracks = reconcileTracks(album.tracks)
                CatalogResult.Success(album.copy(tracks = reconciledTracks))
            }
            else -> rawResult
        }
    }

    override suspend fun getAlbumTracksPage(
        providerId: String,
        providerAlbumId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedAlbumId = providerAlbumId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getAlbumTracksPage")
        }
        if (trimmedAlbumId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerAlbumId)
        }
        if (cursor == CatalogCursor.End) {
            return CatalogResult.Success(CatalogPage(emptyList(), nextCursor = null, hasMore = false))
        }
        val provider = albumDetailRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getAlbumTracksPage")

        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val result = executeTimedProviderCall(canonicalPid, "getAlbumTracksPage") {
            provider.getAlbumTracksPage(trimmedAlbumId, safeLimit, cursor)
        }
        return when (result) {
            is CatalogResult.Success -> {
                val reconciled = reconcileTracks(result.data.items)
                CatalogResult.Success(result.data.copy(items = reconciled))
            }
            else -> result
        }
    }

    override val supportsProgressiveArtistLoading: Boolean = true

    override suspend fun getArtistCore(
        providerId: String,
        providerArtistId: String
    ): CatalogResult<CatalogArtist> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedArtistId = providerArtistId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getArtistCore")
        }
        if (trimmedArtistId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerArtistId)
        }
        val detailProvider = artistDetailRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getArtistCore")

        artistDetailCache.get("artist:$canonicalPid:$trimmedArtistId")?.let { cached ->
            return CatalogResult.Success(reconcileArtist(cached.artist))
        }

        val coreResult = executeTimedProviderCall(canonicalPid, "getArtist") {
            detailProvider.getArtist(trimmedArtistId)
        }
        return when (coreResult) {
            is CatalogResult.Success -> CatalogResult.Success(reconcileArtist(coreResult.data))
            else -> coreResult
        }
    }

    override suspend fun getArtist(
        providerId: String,
        providerArtistId: String
    ): CatalogResult<CatalogArtistResolution> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedArtistId = providerArtistId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getArtist")
        }
        if (trimmedArtistId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerArtistId)
        }

        val detailProvider = artistDetailRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getArtist")

        val cacheKey = "artist:$canonicalPid:$trimmedArtistId"
        val rawResult = artistDetailCache.get(cacheKey)?.let { CatalogResult.Success(it) }
            ?: runSharedFlight(inFlightArtists, cacheKey) {
                val resolutionResult = resolveRawArtistWithEnrichment(canonicalPid, trimmedArtistId, detailProvider)
                if (resolutionResult is CatalogResult.Success) {
                    val resolution = resolutionResult.data
                    val allEnrichmentsClean = resolution.albumsStatus !is CatalogEnrichmentStatus.Failed &&
                        resolution.tracksStatus !is CatalogEnrichmentStatus.Failed
                    if (allEnrichmentsClean) {
                        artistDetailCache.put(cacheKey, resolution)
                    }
                }
                resolutionResult
            }

        return when (rawResult) {
            is CatalogResult.Success -> {
                val resolution = rawResult.data
                val artist = resolution.artist
                val reconciledArtist = reconcileArtist(artist)
                CatalogResult.Success(resolution.copy(artist = reconciledArtist))
            }
            else -> rawResult
        }
    }

    override suspend fun getArtistAlbums(
        providerId: String,
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogAlbum>> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedArtistId = providerArtistId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getArtistAlbums")
        }
        if (trimmedArtistId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerArtistId)
        }

        val provider = artistAlbumsRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getArtistAlbums")

        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)

        return executeTimedProviderCall(canonicalPid, "getArtistAlbums") {
            provider.getArtistAlbums(trimmedArtistId, safeLimit, safeOffset)
        }
    }

    override suspend fun getArtistAlbumsPage(
        providerId: String,
        providerArtistId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogAlbum>> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedArtistId = providerArtistId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getArtistAlbumsPage")
        }
        if (trimmedArtistId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerArtistId)
        }
        if (cursor == CatalogCursor.End) {
            return CatalogResult.Success(CatalogPage(emptyList(), nextCursor = null, hasMore = false))
        }
        val provider = artistAlbumsRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getArtistAlbumsPage")
        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        return executeTimedProviderCall(canonicalPid, "getArtistAlbumsPage") {
            provider.getArtistAlbumsPage(trimmedArtistId, safeLimit, cursor)
        }
    }

    override suspend fun getArtistTracks(
        providerId: String,
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogTrack>> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedArtistId = providerArtistId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getArtistTracks")
        }
        if (trimmedArtistId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerArtistId)
        }

        val provider = artistTracksRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getArtistTracks")

        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)

        val result = executeTimedProviderCall(canonicalPid, "getArtistTracks") {
            provider.getArtistTracks(trimmedArtistId, safeLimit, safeOffset)
        }
        return when (result) {
            is CatalogResult.Success -> CatalogResult.Success(reconcileTracks(result.data))
            else -> result
        }
    }

    override suspend fun getArtistTracksPage(
        providerId: String,
        providerArtistId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedArtistId = providerArtistId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getArtistTracksPage")
        }
        if (trimmedArtistId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerArtistId)
        }
        if (cursor == CatalogCursor.End) {
            return CatalogResult.Success(CatalogPage(emptyList(), nextCursor = null, hasMore = false))
        }
        val provider = artistTracksRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getArtistTracksPage")
        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val result = executeTimedProviderCall(canonicalPid, "getArtistTracksPage") {
            provider.getArtistTracksPage(trimmedArtistId, safeLimit, cursor)
        }
        return when (result) {
            is CatalogResult.Success -> CatalogResult.Success(
                result.data.copy(items = reconcileTracks(result.data.items))
            )
            else -> result
        }
    }

    override suspend fun getRelatedTracks(
        providerId: String,
        providerTrackId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogTrack>> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val trimmedTrackId = providerTrackId.trim()
        if (canonicalPid.isEmpty()) {
            return CatalogResult.Unsupported(providerId, "getRelatedTracks")
        }
        if (trimmedTrackId.isEmpty()) {
            return CatalogResult.NotFound(canonicalPid, providerTrackId)
        }

        val provider = relatedTracksRegistry[canonicalPid]
            ?: return CatalogResult.Unsupported(canonicalPid, "getRelatedTracks")

        val safeLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val safeOffset = offset.coerceAtLeast(0)

        val result = executeTimedProviderCall(canonicalPid, "getRelatedTracks") {
            provider.getRelatedTracks(trimmedTrackId, safeLimit, safeOffset)
        }
        return when (result) {
            is CatalogResult.Success -> CatalogResult.Success(reconcileTracks(result.data))
            else -> result
        }
    }

    override fun supportsAlbumDetail(providerId: String): Boolean =
        isCapabilityConfigured(albumDetailRegistry[ProviderFormatter.canonicalProviderId(providerId)])

    override fun supportsArtistDetail(providerId: String): Boolean =
        isCapabilityConfigured(artistDetailRegistry[ProviderFormatter.canonicalProviderId(providerId)])

    override fun supportsArtistAlbums(providerId: String): Boolean =
        isCapabilityConfigured(artistAlbumsRegistry[ProviderFormatter.canonicalProviderId(providerId)])

    override fun supportsArtistTracks(providerId: String): Boolean =
        isCapabilityConfigured(artistTracksRegistry[ProviderFormatter.canonicalProviderId(providerId)])

    private fun isCapabilityConfigured(provider: Any?): Boolean {
        if (provider == null) return false
        return provider !is ConfigurableCatalogProvider || provider.isProviderConfigured()
    }

    private suspend fun resolveRawArtistWithEnrichment(
        canonicalPid: String,
        artistId: String,
        detailProvider: ArtistDetailCapable
    ): CatalogResult<CatalogArtistResolution> {
        val coreResult = executeTimedProviderCall(canonicalPid, "getArtist") {
            detailProvider.getArtist(artistId)
        }
        if (coreResult !is CatalogResult.Success) {
            @Suppress("UNCHECKED_CAST")
            return coreResult as CatalogResult<CatalogArtistResolution>
        }

        val coreArtist = coreResult.data
        return supervisorScope {
            val albumsDeferred = async {
                when {
                    coreArtist.albums.isNotEmpty() -> {
                        val albumsProvider = artistAlbumsRegistry[canonicalPid]
                        val nextCursor = if (albumsProvider != null && canonicalPid == "itunes" && coreArtist.albums.size >= 50) {
                            CatalogCursor.Offset(coreArtist.albums.size)
                        } else {
                            null
                        }
                        val page = CatalogPage(
                            items = coreArtist.albums,
                            nextCursor = nextCursor,
                            hasMore = nextCursor != null
                        )
                        Triple(coreArtist.albums, CatalogEnrichmentStatus.Loaded(isEmpty = false), page)
                    }
                    canonicalPid == "itunes" -> {
                        // iTunes getArtist already executes entity=album lookup; avoid duplicate call
                        Triple(
                            emptyList(),
                            CatalogEnrichmentStatus.Loaded(isEmpty = true),
                            CatalogPage(emptyList(), nextCursor = null, hasMore = false)
                        )
                    }
                    else -> {
                        val albumsProvider = artistAlbumsRegistry[canonicalPid]
                        if (albumsProvider == null) {
                            Triple(emptyList(), CatalogEnrichmentStatus.Unsupported, null)
                        } else {
                            when (val res = executeTimedProviderCall(canonicalPid, "getArtistAlbumsPage") {
                                albumsProvider.getArtistAlbumsPage(artistId, DEFAULT_ENRICHMENT_LIMIT, null)
                            }) {
                                is CatalogResult.Success -> Triple(
                                    res.data.items,
                                    CatalogEnrichmentStatus.Loaded(res.data.items.isEmpty()),
                                    res.data
                                )
                                is CatalogResult.NotFound -> Triple(
                                    emptyList(),
                                    CatalogEnrichmentStatus.Loaded(isEmpty = true),
                                    CatalogPage(emptyList(), nextCursor = null, hasMore = false)
                                )
                                is CatalogResult.Unsupported -> Triple(emptyList(), CatalogEnrichmentStatus.Unsupported, null)
                                is CatalogResult.Error -> Triple(
                                    emptyList(),
                                    CatalogEnrichmentStatus.Failed(
                                        CatalogProviderFailure(canonicalPid, res.message, res.cause)
                                    ),
                                    null
                                )
                            }
                        }
                    }
                }
            }

            val tracksDeferred = async {
                val tracksProvider = artistTracksRegistry[canonicalPid]
                val pagedRes = if (tracksProvider != null) {
                    executeTimedProviderCall(canonicalPid, "getArtistTracksPage") {
                        tracksProvider.getArtistTracksPage(artistId, DEFAULT_ENRICHMENT_LIMIT, null)
                    }
                } else {
                    null
                }
                if (coreArtist.topTracks.isNotEmpty()) {
                    val pagedItems = (pagedRes as? CatalogResult.Success)?.data
                    val seenKeys = coreArtist.topTracks.mapTo(linkedSetOf()) {
                        "${ProviderFormatter.canonicalProviderId(it.providerId)}:${it.providerTrackId}"
                    }
                    val extraPaged = pagedItems?.items.orEmpty().filter {
                        seenKeys.add("${ProviderFormatter.canonicalProviderId(it.providerId)}:${it.providerTrackId}")
                    }
                    val combinedTracks = coreArtist.topTracks + extraPaged
                    val effectivePage = CatalogPage(
                        items = combinedTracks,
                        nextCursor = pagedItems?.nextCursor,
                        hasMore = pagedItems?.hasMore == true && pagedItems.nextCursor != null
                    )
                    Triple(
                        combinedTracks,
                        CatalogEnrichmentStatus.Loaded(isEmpty = false),
                        effectivePage
                    )
                } else if (tracksProvider == null) {
                    Triple(emptyList(), CatalogEnrichmentStatus.Unsupported, null)
                } else {
                    when (val res = pagedRes!!) {
                        is CatalogResult.Success -> Triple(
                            res.data.items,
                            CatalogEnrichmentStatus.Loaded(res.data.items.isEmpty()),
                            res.data
                        )
                        is CatalogResult.NotFound -> Triple(
                            emptyList(),
                            CatalogEnrichmentStatus.Loaded(isEmpty = true),
                            CatalogPage(emptyList(), nextCursor = null, hasMore = false)
                        )
                        is CatalogResult.Unsupported -> Triple(emptyList(), CatalogEnrichmentStatus.Unsupported, null)
                        is CatalogResult.Error -> Triple(
                            emptyList(),
                            CatalogEnrichmentStatus.Failed(
                                CatalogProviderFailure(canonicalPid, res.message, res.cause)
                            ),
                            null
                        )
                    }
                }
            }

            val (albums, albumsStatus, albumsPage) = albumsDeferred.await()
            val (tracks, tracksStatus, tracksPage) = tracksDeferred.await()

            CatalogResult.Success(
                CatalogArtistResolution(
                    artist = coreArtist.copy(albums = albums, topTracks = tracks),
                    albumsStatus = albumsStatus,
                    tracksStatus = tracksStatus,
                    albumsPage = albumsPage,
                    tracksPage = tracksPage
                )
            )
        }
    }

    private suspend fun <P, R> fanOutSearch(
        targets: List<Pair<String, P>>,
        requestedLimit: Int,
        callProvider: suspend (String, P) -> CatalogResult<List<R>>,
        identitySelector: (R) -> String
    ): CatalogBatchResult<R> {
        if (targets.isEmpty()) {
            return CatalogBatchResult(items = emptyList())
        }

        val perProviderOutcomes = supervisorScope {
            targets.map { (pid, provider) ->
                async {
                    val result = browseSemaphore.withPermit {
                        executeTimedProviderCall(pid, "search") {
                            callProvider(pid, provider)
                        }
                    }
                    pid to result
                }
            }.awaitAll()
        }

        val items = mutableListOf<R>()
        val succeededProviders = linkedSetOf<String>()
        val failedProviders = linkedMapOf<String, CatalogProviderFailure>()
        val unsupportedProviders = linkedSetOf<String>()
        val pageStatuses = mutableListOf<CatalogProviderPageStatus>()

        for ((pid, outcome) in perProviderOutcomes) {
            when (outcome) {
                is CatalogResult.Success -> {
                    val dedupedForProvider = outcome.data.distinctBy(identitySelector)
                    items.addAll(dedupedForProvider)
                    succeededProviders.add(pid)
                    pageStatuses.add(
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = dedupedForProvider.size,
                            requestedLimit = requestedLimit,
                            hasMore = outcome.data.size >= requestedLimit
                        )
                    )
                }
                is CatalogResult.NotFound -> {
                    succeededProviders.add(pid)
                    pageStatuses.add(
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = 0,
                            requestedLimit = requestedLimit,
                            hasMore = false
                        )
                    )
                }
                is CatalogResult.Unsupported -> {
                    unsupportedProviders.add(pid)
                    pageStatuses.add(
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = 0,
                            requestedLimit = requestedLimit,
                            hasMore = false,
                            unsupported = true
                        )
                    )
                }
                is CatalogResult.Error -> {
                    failedProviders[pid] = CatalogProviderFailure(
                        providerId = pid,
                        message = outcome.message,
                        cause = outcome.cause
                    )
                }
            }
        }

        return CatalogBatchResult(
            items = items,
            succeededProviders = succeededProviders,
            failedProviders = failedProviders,
            unsupportedProviders = unsupportedProviders,
            providerPages = pageStatuses,
            paginationSupported = true
        )
    }

    private suspend fun <P, R> fanOutPagedSearch(
        targets: List<Pair<String, P>>,
        requestedLimit: Int,
        cursors: Map<String, CatalogCursor?>,
        callProvider: suspend (String, P, CatalogCursor?) -> CatalogResult<CatalogPage<R>>,
        identitySelector: (R) -> String
    ): CatalogBatchResult<R> {
        if (targets.isEmpty()) {
            return CatalogBatchResult(items = emptyList())
        }

        val perProviderOutcomes = supervisorScope {
            targets.map { (pid, provider) ->
                val cursor = cursors[pid]
                async {
                    if (cursor == CatalogCursor.End) {
                        pid to CatalogResult.Success(CatalogPage<R>(emptyList(), nextCursor = null, hasMore = false))
                    } else {
                        val result = browseSemaphore.withPermit {
                            executeTimedProviderCall(pid, "searchPage") {
                                callProvider(pid, provider, cursor)
                            }
                        }
                        pid to result
                    }
                }
            }.awaitAll()
        }

        val items = mutableListOf<R>()
        val succeededProviders = linkedSetOf<String>()
        val failedProviders = linkedMapOf<String, CatalogProviderFailure>()
        val unsupportedProviders = linkedSetOf<String>()
        val pageStatuses = mutableListOf<CatalogProviderPageStatus>()
        val nextCursors = linkedMapOf<String, CatalogCursor?>()

        for ((pid, outcome) in perProviderOutcomes) {
            when (outcome) {
                is CatalogResult.Success -> {
                    val page = outcome.data
                    val dedupedForProvider = page.items.distinctBy(identitySelector)
                    items.addAll(dedupedForProvider)
                    succeededProviders.add(pid)
                    nextCursors[pid] = page.nextCursor
                    pageStatuses.add(
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = dedupedForProvider.size,
                            requestedLimit = requestedLimit,
                            hasMore = page.hasMore,
                            nextCursor = page.nextCursor,
                            totalCount = page.totalCount
                        )
                    )
                }
                is CatalogResult.NotFound -> {
                    succeededProviders.add(pid)
                    nextCursors[pid] = null
                    pageStatuses.add(
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = 0,
                            requestedLimit = requestedLimit,
                            hasMore = false,
                            nextCursor = null
                        )
                    )
                }
                is CatalogResult.Unsupported -> {
                    unsupportedProviders.add(pid)
                    nextCursors[pid] = null
                    pageStatuses.add(
                        CatalogProviderPageStatus(
                            providerId = pid,
                            returnedCount = 0,
                            requestedLimit = requestedLimit,
                            hasMore = false,
                            unsupported = true,
                            nextCursor = null
                        )
                    )
                }
                is CatalogResult.Error -> {
                    failedProviders[pid] = CatalogProviderFailure(
                        providerId = pid,
                        message = outcome.message,
                        cause = outcome.cause
                    )
                }
            }
        }

        return CatalogBatchResult(
            items = items,
            succeededProviders = succeededProviders,
            failedProviders = failedProviders,
            unsupportedProviders = unsupportedProviders,
            providerPages = pageStatuses,
            paginationSupported = true,
            providerCursors = nextCursors
        )
    }

    private fun <T> unsupportedBatchResult(normalizedFilter: String, safeLimit: Int): CatalogBatchResult<T> =
        CatalogBatchResult(
            items = emptyList(),
            unsupportedProviders = setOf(normalizedFilter),
            providerPages = listOf(
                CatalogProviderPageStatus(
                    providerId = normalizedFilter,
                    returnedCount = 0,
                    requestedLimit = safeLimit,
                    hasMore = false,
                    unsupported = true
                )
            )
        )

    private fun normalizeCursorMap(cursors: Map<String, CatalogCursor?>): Map<String, CatalogCursor?> =
        buildMap {
            for ((rawPid, cursor) in cursors) {
                val canonical = ProviderFormatter.canonicalProviderId(rawPid)
                if (canonical.isNotEmpty()) {
                    put(canonical, cursor)
                }
            }
        }

    private fun cursorCacheSuffix(cursors: Map<String, CatalogCursor?>): String {
        if (cursors.isEmpty()) return "init"
        return cursors.entries
            .sortedBy { it.key }
            .joinToString(",") { (pid, c) ->
                val label = when (c) {
                    null -> "init"
                    is CatalogCursor.Offset -> "off:${c.offset}"
                    is CatalogCursor.Page -> "pg:${c.page}"
                    is CatalogCursor.Token -> "tok:${c.token}"
                    CatalogCursor.End -> "end"
                }
                "$pid=$label"
            }
    }

    private suspend fun <T> executeTimedProviderCall(
        providerId: String,
        operation: String,
        block: suspend () -> CatalogResult<T>
    ): CatalogResult<T> {
        return try {
            withTimeout(providerTimeoutMs) {
                block()
            }
        } catch (e: TimeoutCancellationException) {
            // Distinguish withTimeout expiration from outer caller cancellation
            currentCoroutineContext().ensureActive()
            CatalogResult.Error(
                providerId = providerId,
                message = "Provider '$providerId' timed out during $operation after ${providerTimeoutMs}ms",
                cause = e
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(
                providerId = providerId,
                message = e.message ?: "Provider '$providerId' failed during $operation",
                cause = e
            )
        }
    }

    private suspend fun <T> runSharedFlight(
        inFlightMap: ConcurrentHashMap<String, Deferred<CatalogResult<T>>>,
        key: String,
        block: suspend () -> CatalogResult<T>
    ): CatalogResult<T> {
        while (true) {
            inFlightMap[key]?.let { existing ->
                return existing.await()
            }
            val created = inFlightScope.async(start = CoroutineStart.LAZY) {
                try {
                    block()
                } finally {
                    inFlightMap.remove(key)
                }
            }
            val prior = inFlightMap.putIfAbsent(key, created)
            if (prior == null) {
                return try {
                    created.await()
                } catch (e: CancellationException) {
                    throw e
                }
            } else {
                created.cancel()
                return prior.await()
            }
        }
    }

    private suspend fun reconcileArtist(artist: CatalogArtist): CatalogArtist {
        if (artist.topTracks.isEmpty() && artist.albums.none { it.tracks.isNotEmpty() }) {
            return artist
        }
        val librarySongs = readLibrarySnapshot()
        if (librarySongs.isEmpty()) return artist
        val index = buildLibraryIndex(librarySongs)

        val reconciledTracks = artist.topTracks.map { reconcileWithIndex(it, index) }
        val reconciledAlbums = artist.albums.map { album ->
            if (album.tracks.isEmpty()) album
            else album.copy(tracks = album.tracks.map { reconcileWithIndex(it, index) })
        }
        return artist.copy(albums = reconciledAlbums, topTracks = reconciledTracks)
    }

    private suspend fun reconcileTracks(tracks: List<CatalogTrack>): List<CatalogTrack> {
        if (tracks.isEmpty()) return emptyList()
        val librarySongs = readLibrarySnapshot()
        if (librarySongs.isEmpty()) return tracks
        val index = buildLibraryIndex(librarySongs)
        return tracks.map { reconcileWithIndex(it, index) }
    }

    private suspend fun readLibrarySnapshot(): List<Song> {
        return try {
            withTimeoutOrNull(librarySnapshotTimeoutMs) {
                musicRepository.getSongs().first()
            }.orEmpty()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private class LibraryIndex(
        val byProviderKey: Map<String, List<Song>>,
        val deviceByTitleArtist: Map<Pair<String, String>, List<Song>>
    )

    private fun buildLibraryIndex(songs: List<Song>): LibraryIndex {
        val byProvider = HashMap<String, MutableList<Song>>(songs.size)
        val deviceByTitleArtist = HashMap<Pair<String, String>, MutableList<Song>>(songs.size)

        for (song in songs) {
            val pid = ProviderFormatter.canonicalProviderId(song.providerId)
            val ptid = song.providerTrackId?.trim()
            if (pid.isNotEmpty() && !ptid.isNullOrEmpty()) {
                byProvider.getOrPut("$pid\u0000$ptid") { mutableListOf() }.add(song)
            }

            if (song.source == SongSource.DEVICE && song.hasUsableLocalUri()) {
                val titleKey = DownloadedMediaDataSource.canonicalTitleKey(song.title)
                val artistKey = DownloadedMediaDataSource.canonicalPrimaryArtistKey(song.artist)
                if (titleKey.isNotEmpty() && artistKey.isNotEmpty()) {
                    deviceByTitleArtist.getOrPut(titleKey to artistKey) { mutableListOf() }.add(song)
                }
            }
        }
        return LibraryIndex(byProvider, deviceByTitleArtist)
    }

    private fun reconcileWithIndex(track: CatalogTrack, index: LibraryIndex): CatalogTrack {
        val canonicalPid = ProviderFormatter.canonicalProviderId(track.providerId)
        val providerKey = "$canonicalPid\u0000${track.providerTrackId}"
        val exactMatches = index.byProviderKey[providerKey]

        if (!exactMatches.isNullOrEmpty()) {
            val downloaded = exactMatches.firstOrNull { it.isDownloaded && it.localAudioUri != null }
            if (downloaded != null) {
                return track.copy(
                    availability = TrackAvailability.Downloaded(downloaded.localAudioUri!!),
                    matchedLocalSongId = downloaded.id
                )
            }

            val deviceMatch = exactMatches.firstOrNull { it.source == SongSource.DEVICE && it.hasUsableLocalUri() }
            if (deviceMatch != null) {
                return track.copy(
                    availability = TrackAvailability.LocalDevice(deviceMatch.uri.toString()),
                    matchedLocalSongId = deviceMatch.id
                )
            }

            // Saved provider placeholder (uri == Uri.EMPTY): preserve remote availability
            val savedPlaceholder = exactMatches.first()
            return track.copy(matchedLocalSongId = savedPlaceholder.id)
        }

        // Conservative fallback against SongSource.DEVICE tracks only
        val titleKey = DownloadedMediaDataSource.canonicalTitleKey(track.title)
        val artistKey = DownloadedMediaDataSource.canonicalPrimaryArtistKey(track.artist)
        if (titleKey.isEmpty() || artistKey.isEmpty()) return track

        val deviceCandidates = index.deviceByTitleArtist[titleKey to artistKey] ?: return track
        val trackAlbumKey = track.album.takeIf { it.isNotBlank() }?.let {
            LocalMusicSource.normalizeMetadataName(it, "")
        }?.takeIf { it.isNotBlank() }?.let { DownloadedMediaDataSource.canonicalTitleKey(it) }

        val plausibleMatches = deviceCandidates.filter { candidate ->
            if (trackAlbumKey != null) {
                val candidateAlbumClean = LocalMusicSource.normalizeMetadataName(candidate.album, "")
                if (candidateAlbumClean.isNotBlank()) {
                    val candidateAlbumKey = DownloadedMediaDataSource.canonicalTitleKey(candidateAlbumClean)
                    if (candidateAlbumKey != trackAlbumKey) return@filter false
                }
            }
            if (track.durationMs > 0L && candidate.durationMs > 0L) {
                if (abs(track.durationMs - candidate.durationMs) > CONSERVATIVE_DURATION_TOLERANCE_MS) {
                    return@filter false
                }
            }
            true
        }

        // Leave ambiguous multiple matches unreconciled rather than guessing
        if (plausibleMatches.size != 1) return track
        val match = plausibleMatches.single()
        return track.copy(
            availability = TrackAvailability.LocalDevice(match.uri.toString()),
            matchedLocalSongId = match.id
        )
    }

    private fun Song.hasUsableLocalUri(): Boolean {
        val raw = try {
            uri.toString()
        } catch (_: Exception) {
            return false
        }
        return uri != Uri.EMPTY && raw.isNotBlank()
    }

    private fun <T> buildRegistry(
        items: Set<T>,
        providerIdSelector: (T) -> String
    ): Map<String, T> {
        val sorted = items.sortedWith(
            compareBy<T>(
                { SearchDeduplicator.metadataPriority(ProviderFormatter.canonicalProviderId(providerIdSelector(it))) },
                { ProviderFormatter.canonicalProviderId(providerIdSelector(it)) }
            )
        )
        val registry = LinkedHashMap<String, T>(sorted.size)
        for (item in sorted) {
            val canonicalPid = ProviderFormatter.canonicalProviderId(providerIdSelector(item))
            if (canonicalPid.isNotEmpty()) {
                registry.putIfAbsent(canonicalPid, item)
            }
        }
        return registry
    }

    private fun <T> selectTargets(
        registry: Map<String, T>,
        normalizedFilter: String?,
        excludedProviders: Set<String> = emptySet()
    ): List<Pair<String, T>> {
        if (normalizedFilter != null) {
            if (normalizedFilter in excludedProviders) return emptyList()
            val match = registry[normalizedFilter] ?: return emptyList()
            return listOf(normalizedFilter to match)
        }
        return registry.entries
            .asSequence()
            .filter { (pid, _) -> pid !in excludedProviders }
            .map { (pid, provider) -> pid to provider }
            .sortedWith(
                compareBy<Pair<String, T>>(
                    { SearchDeduplicator.metadataPriority(it.first) },
                    { it.first }
                )
            )
            .toList()
    }

    private class BoundedTtlCache<K, V>(
        private val maxEntries: Int,
        private val ttlMs: Long,
        private val clockMs: () -> Long
    ) {
        private data class Entry<V>(
            val value: V,
            val storedAtMs: Long
        )

        private val map: MutableMap<K, Entry<V>> = Collections.synchronizedMap(
            object : LinkedHashMap<K, Entry<V>>(16, 0.75f, true) {
                override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, Entry<V>>?): Boolean =
                    size > maxEntries
            }
        )

        fun get(key: K): V? {
            if (maxEntries <= 0 || ttlMs <= 0L) return null
            val entry = map[key] ?: return null
            val ageMs = clockMs() - entry.storedAtMs
            if (ageMs >= ttlMs || ageMs < 0L) {
                map.remove(key, entry)
                return null
            }
            return entry.value
        }

        fun put(key: K, value: V) {
            if (maxEntries <= 0 || ttlMs <= 0L) return
            map[key] = Entry(value, clockMs())
        }
    }

    private companion object {
        const val MAX_CONCURRENT_PROVIDERS = 6
        const val MAX_SEARCH_LIMIT = 50
        const val DEFAULT_ENRICHMENT_LIMIT = 50
        const val DEFAULT_PROVIDER_TIMEOUT_MS = 7_000L
        const val DEFAULT_LIBRARY_SNAPSHOT_TIMEOUT_MS = 500L
        const val DEFAULT_DETAIL_CACHE_TTL_MS = 15 * 60_000L
        const val DEFAULT_SEARCH_CACHE_TTL_MS = 5 * 60_000L
        const val DEFAULT_MAX_DETAIL_CACHE_ENTRIES = 64
        const val DEFAULT_MAX_SEARCH_CACHE_ENTRIES = 48
        const val CONSERVATIVE_DURATION_TOLERANCE_MS = 3_000L

        fun defaultSearchRanker(): SearchRanker {
            val queryNormalizer = SearchQueryNormalizer()
            return SearchRanker(
                queryNormalizer = queryNormalizer,
                resultNormalizer = SearchResultNormalizer(queryNormalizer),
                deduplicator = SearchDeduplicator(),
                scorer = SearchRelevanceScorer()
            )
        }
    }
}
