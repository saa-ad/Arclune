package com.arclune.domain.repository

import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack

/**
 * Failure detail for a single provider within a multi-provider batch operation or optional enrichment.
 */
data class CatalogProviderFailure(
    val providerId: String,
    val message: String,
    val cause: Throwable? = null
)

/**
 * Per-provider pagination outcome so callers never have to rely on a single global flag
 * across independent upstream page sizes.
 */
data class CatalogProviderPageStatus(
    val providerId: String,
    val returnedCount: Int,
    val requestedLimit: Int,
    val hasMore: Boolean,
    val unsupported: Boolean = false,
    val nextCursor: CatalogCursor? = null,
    val totalCount: Int? = null
)

/**
 * Result wrapper for multi-provider search operations preserving partial successes,
 * explicit failures, unsupported capability markers, and per-provider pagination status.
 */
data class CatalogBatchResult<out T>(
    val items: List<T>,
    val succeededProviders: Set<String> = emptySet(),
    val failedProviders: Map<String, CatalogProviderFailure> = emptyMap(),
    val unsupportedProviders: Set<String> = emptySet(),
    val providerPages: List<CatalogProviderPageStatus> = emptyList(),
    val paginationSupported: Boolean = true,
    val providerCursors: Map<String, CatalogCursor?> = emptyMap()
) {
    val isPartialFailure: Boolean
        get() = failedProviders.isNotEmpty() && succeededProviders.isNotEmpty()

    val isAllFailed: Boolean
        get() = failedProviders.isNotEmpty() && succeededProviders.isEmpty() && items.isEmpty()
}

/**
 * Distinguishes empty upstream results from unsupported capabilities and transient errors
 * for optional enrichment sections inside [CatalogArtistResolution].
 */
sealed interface CatalogEnrichmentStatus {
    data class Loaded(val isEmpty: Boolean) : CatalogEnrichmentStatus
    data object Unsupported : CatalogEnrichmentStatus
    data class Failed(val failure: CatalogProviderFailure) : CatalogEnrichmentStatus
}

/**
 * Resolved artist profile paired with honest status for album and track enrichment sub-requests.
 */
data class CatalogArtistResolution(
    val artist: CatalogArtist,
    val albumsStatus: CatalogEnrichmentStatus,
    val tracksStatus: CatalogEnrichmentStatus,
    val albumsPage: CatalogPage<CatalogAlbum>? = null,
    val tracksPage: CatalogPage<CatalogTrack>? = null
)

/**
 * Domain contract for multi-provider remote catalogue browsing and local/remote reconciliation.
 * Does not own playback, queue, download state, or UI state.
 */
interface CatalogRepository {

    suspend fun searchTracks(
        query: String,
        limit: Int = 25,
        offset: Int = 0,
        providerFilter: String? = null
    ): CatalogBatchResult<CatalogTrack>

    suspend fun searchTracks(
        query: String,
        limit: Int = 25,
        offset: Int = 0,
        providerFilter: String? = null,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogTrack> = searchTracks(query, limit, offset, providerFilter)

    suspend fun searchAlbums(
        query: String,
        limitPerProvider: Int = 10,
        offset: Int = 0,
        providerFilter: String? = null
    ): CatalogBatchResult<CatalogAlbum>

    suspend fun searchAlbums(
        query: String,
        limitPerProvider: Int = 10,
        offset: Int = 0,
        providerFilter: String? = null,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogAlbum> = searchAlbums(query, limitPerProvider, offset, providerFilter)

    suspend fun searchArtists(
        query: String,
        limitPerProvider: Int = 10,
        offset: Int = 0,
        providerFilter: String? = null
    ): CatalogBatchResult<CatalogArtist>

    suspend fun searchArtists(
        query: String,
        limitPerProvider: Int = 10,
        offset: Int = 0,
        providerFilter: String? = null,
        excludedProviders: Set<String>
    ): CatalogBatchResult<CatalogArtist> = searchArtists(query, limitPerProvider, offset, providerFilter)

    suspend fun getAlbum(
        providerId: String,
        providerAlbumId: String
    ): CatalogResult<CatalogAlbum>

    suspend fun getArtist(
        providerId: String,
        providerArtistId: String
    ): CatalogResult<CatalogArtistResolution>

    suspend fun getArtistAlbums(
        providerId: String,
        providerArtistId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogAlbum>>

    suspend fun getArtistTracks(
        providerId: String,
        providerArtistId: String,
        limit: Int = 30,
        offset: Int = 0
    ): CatalogResult<List<CatalogTrack>>

    suspend fun getRelatedTracks(
        providerId: String,
        providerTrackId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogTrack>>

    suspend fun searchTracksPage(
        query: String,
        limitPerProvider: Int = 25,
        cursors: Map<String, CatalogCursor?> = emptyMap(),
        providerFilter: String? = null,
        excludedProviders: Set<String> = emptySet()
    ): CatalogBatchResult<CatalogTrack> {
        if (cursors.any { it.value != null }) {
            return CatalogBatchResult(items = emptyList(), paginationSupported = false)
        }
        return searchTracks(query, limitPerProvider, 0, providerFilter, excludedProviders)
    }

    suspend fun searchAlbumsPage(
        query: String,
        limitPerProvider: Int = 10,
        cursors: Map<String, CatalogCursor?> = emptyMap(),
        providerFilter: String? = null,
        excludedProviders: Set<String> = emptySet()
    ): CatalogBatchResult<CatalogAlbum> {
        val offset = (cursors.values.firstOrNull() as? CatalogCursor.Offset)?.offset ?: 0
        return searchAlbums(query, limitPerProvider, offset, providerFilter, excludedProviders)
    }

    suspend fun searchArtistsPage(
        query: String,
        limitPerProvider: Int = 10,
        cursors: Map<String, CatalogCursor?> = emptyMap(),
        providerFilter: String? = null,
        excludedProviders: Set<String> = emptySet()
    ): CatalogBatchResult<CatalogArtist> {
        val offset = (cursors.values.firstOrNull() as? CatalogCursor.Offset)?.offset ?: 0
        return searchArtists(query, limitPerProvider, offset, providerFilter, excludedProviders)
    }

    suspend fun getAlbumTracksPage(
        providerId: String,
        providerAlbumId: String,
        limit: Int = 50,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor != null) {
            return CatalogResult.Success(CatalogPage(emptyList(), nextCursor = null, hasMore = false))
        }
        return when (val result = getAlbum(providerId, providerAlbumId)) {
            is CatalogResult.Success -> CatalogResult.Success(
                CatalogPage(
                    items = result.data.tracks,
                    nextCursor = null,
                    totalCount = result.data.trackCount.takeIf { it > 0 } ?: result.data.tracks.size,
                    hasMore = false
                )
            )
            is CatalogResult.Unsupported -> result
            is CatalogResult.NotFound -> result
            is CatalogResult.Error -> result
        }
    }

    val supportsProgressiveArtistLoading: Boolean
        get() = false

    suspend fun getArtistCore(
        providerId: String,
        providerArtistId: String
    ): CatalogResult<CatalogArtist> {
        return when (val res = getArtist(providerId, providerArtistId)) {
            is CatalogResult.Success -> CatalogResult.Success(res.data.artist)
            is CatalogResult.NotFound -> res
            is CatalogResult.Unsupported -> res
            is CatalogResult.Error -> res
        }
    }

    suspend fun getArtistAlbumsPage(
        providerId: String,
        providerArtistId: String,
        limit: Int = 20,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogAlbum>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        val offset = (cursor as? CatalogCursor.Offset)?.offset ?: 0
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistAlbumsPage")
        }
        return when (val result = getArtistAlbums(providerId, providerArtistId, limit, offset)) {
            is CatalogResult.Success -> {
                val hasMore = result.data.size >= limit.coerceAtLeast(1)
                CatalogResult.Success(
                    CatalogPage(
                        items = result.data,
                        nextCursor = if (hasMore) CatalogCursor.Offset(offset + result.data.size) else null,
                        hasMore = hasMore
                    )
                )
            }
            is CatalogResult.Unsupported -> result
            is CatalogResult.NotFound -> result
            is CatalogResult.Error -> result
        }
    }

    suspend fun getArtistTracksPage(
        providerId: String,
        providerArtistId: String,
        limit: Int = 30,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        val offset = (cursor as? CatalogCursor.Offset)?.offset ?: 0
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistTracksPage")
        }
        return when (val result = getArtistTracks(providerArtistId = providerArtistId, providerId = providerId, limit = limit, offset = offset)) {
            is CatalogResult.Success -> {
                val hasMore = result.data.size >= limit.coerceAtLeast(1)
                CatalogResult.Success(
                    CatalogPage(
                        items = result.data,
                        nextCursor = if (hasMore) CatalogCursor.Offset(offset + result.data.size) else null,
                        hasMore = hasMore
                    )
                )
            }
            is CatalogResult.Unsupported -> result
            is CatalogResult.NotFound -> result
            is CatalogResult.Error -> result
        }
    }

    fun supportsAlbumDetail(providerId: String): Boolean = false

    fun supportsArtistDetail(providerId: String): Boolean = false

    fun supportsArtistAlbums(providerId: String): Boolean = false

    fun supportsArtistTracks(providerId: String): Boolean = false
}
