package com.arclune.domain.catalog

/**
 * Outcome wrapper for optional catalogue operations.
 * Isolates unsupported capabilities, missing upstream entities, and transient errors
 * from honest empty data without forcing providers to fabricate placeholders.
 */
sealed interface CatalogResult<out T> {
    data class Success<T>(val data: T) : CatalogResult<T>
    data class Unsupported(val providerId: String, val operation: String) : CatalogResult<Nothing>
    data class NotFound(val providerId: String, val id: String) : CatalogResult<Nothing>
    data class Error(
        val providerId: String,
        val message: String,
        val cause: Throwable? = null
    ) : CatalogResult<Nothing>
}

sealed interface CatalogCursor {
    data class Offset(val offset: Int) : CatalogCursor
    data class Page(val page: Int) : CatalogCursor
    data class Token(val token: String) : CatalogCursor
    data object End : CatalogCursor
}

data class CatalogPage<out T>(
    val items: List<T>,
    val nextCursor: CatalogCursor? = null,
    val totalCount: Int? = null,
    val hasMore: Boolean = nextCursor != null && nextCursor != CatalogCursor.End
)

interface PagedTrackSearchCapable {
    val providerId: String
    suspend fun searchTracksPage(
        query: String,
        limit: Int = 25,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<com.arclune.domain.provider.ProviderTrack>>
}

/**
 * Small optional capability interfaces for catalogue browsing and recommendations.
 * Providers implement only the capabilities they genuinely support without modifying
 * [com.arclune.domain.provider.MusicProvider].
 */
interface AlbumSearchCapable {
    val providerId: String
    suspend fun searchAlbums(
        query: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogAlbum>>

    suspend fun searchAlbumsPage(
        query: String,
        limit: Int = 20,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogAlbum>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        val offset = (cursor as? CatalogCursor.Offset)?.offset ?: 0
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "searchAlbumsPage")
        }
        val boundedLimit = limit.coerceAtLeast(1)
        return when (val result = searchAlbums(query, boundedLimit, offset)) {
            is CatalogResult.Success -> {
                val hasMore = result.data.size >= boundedLimit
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
}

interface AlbumDetailCapable {
    val providerId: String
    suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum>

    suspend fun getAlbumTracksPage(
        providerAlbumId: String,
        limit: Int = 50,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor != null) {
            return CatalogResult.Success(CatalogPage(emptyList(), nextCursor = null, hasMore = false))
        }
        return when (val result = getAlbum(providerAlbumId)) {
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
}

interface ArtistSearchCapable {
    val providerId: String
    suspend fun searchArtists(
        query: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogArtist>>

    suspend fun searchArtistsPage(
        query: String,
        limit: Int = 20,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogArtist>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        val offset = (cursor as? CatalogCursor.Offset)?.offset ?: 0
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "searchArtistsPage")
        }
        val boundedLimit = limit.coerceAtLeast(1)
        return when (val result = searchArtists(query, boundedLimit, offset)) {
            is CatalogResult.Success -> {
                val hasMore = result.data.size >= boundedLimit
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
}

interface ArtistDetailCapable {
    val providerId: String
    suspend fun getArtist(providerArtistId: String): CatalogResult<CatalogArtist>
}

interface ArtistAlbumsCapable {
    val providerId: String
    suspend fun getArtistAlbums(
        providerArtistId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogAlbum>>

    suspend fun getArtistAlbumsPage(
        providerArtistId: String,
        limit: Int = 20,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogAlbum>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        val offset = (cursor as? CatalogCursor.Offset)?.offset ?: 0
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistAlbumsPage")
        }
        val boundedLimit = limit.coerceAtLeast(1)
        return when (val result = getArtistAlbums(providerArtistId, boundedLimit, offset)) {
            is CatalogResult.Success -> {
                val hasMore = result.data.size >= boundedLimit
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
}

interface ArtistTracksCapable {
    val providerId: String
    suspend fun getArtistTracks(
        providerArtistId: String,
        limit: Int = 30,
        offset: Int = 0
    ): CatalogResult<List<CatalogTrack>>

    suspend fun getArtistTracksPage(
        providerArtistId: String,
        limit: Int = 30,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        val offset = (cursor as? CatalogCursor.Offset)?.offset ?: 0
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistTracksPage")
        }
        val boundedLimit = limit.coerceAtLeast(1)
        return when (val result = getArtistTracks(providerArtistId, boundedLimit, offset)) {
            is CatalogResult.Success -> {
                val hasMore = result.data.size >= boundedLimit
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
}

interface RelatedTracksCapable {
    val providerId: String
    suspend fun getRelatedTracks(
        providerTrackId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogTrack>>
}

interface RelatedArtistsCapable {
    val providerId: String
    suspend fun getRelatedArtists(
        providerArtistId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogArtist>>
}

/**
 * Optional capability configuration signal for providers that depend on credentials or
 * external configuration. Unconfigured providers must report [CatalogResult.Unsupported]
 * rather than transient outages.
 */
interface ConfigurableCatalogProvider {
    fun isProviderConfigured(): Boolean = true
}

/**
 * Safe capability dispatch helpers for callers operating on arbitrary provider instances.
 * Any provider not implementing the requested interface yields [CatalogResult.Unsupported].
 */
object CatalogCapabilitySupport {
    suspend fun searchAlbumsOrUnsupported(
        provider: Any,
        providerId: String,
        query: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogAlbum>> =
        (provider as? AlbumSearchCapable)?.searchAlbums(query, limit, offset)
            ?: CatalogResult.Unsupported(providerId, "searchAlbums")

    suspend fun getAlbumOrUnsupported(
        provider: Any,
        providerId: String,
        providerAlbumId: String
    ): CatalogResult<CatalogAlbum> =
        (provider as? AlbumDetailCapable)?.getAlbum(providerAlbumId)
            ?: CatalogResult.Unsupported(providerId, "getAlbum")

    suspend fun searchArtistsOrUnsupported(
        provider: Any,
        providerId: String,
        query: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogArtist>> =
        (provider as? ArtistSearchCapable)?.searchArtists(query, limit, offset)
            ?: CatalogResult.Unsupported(providerId, "searchArtists")

    suspend fun getArtistOrUnsupported(
        provider: Any,
        providerId: String,
        providerArtistId: String
    ): CatalogResult<CatalogArtist> =
        (provider as? ArtistDetailCapable)?.getArtist(providerArtistId)
            ?: CatalogResult.Unsupported(providerId, "getArtist")

    suspend fun getArtistAlbumsOrUnsupported(
        provider: Any,
        providerId: String,
        providerArtistId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogAlbum>> =
        (provider as? ArtistAlbumsCapable)?.getArtistAlbums(providerArtistId, limit, offset)
            ?: CatalogResult.Unsupported(providerId, "getArtistAlbums")

    suspend fun getArtistTracksOrUnsupported(
        provider: Any,
        providerId: String,
        providerArtistId: String,
        limit: Int = 30,
        offset: Int = 0
    ): CatalogResult<List<CatalogTrack>> =
        (provider as? ArtistTracksCapable)?.getArtistTracks(providerArtistId, limit, offset)
            ?: CatalogResult.Unsupported(providerId, "getArtistTracks")

    suspend fun getRelatedTracksOrUnsupported(
        provider: Any,
        providerId: String,
        providerTrackId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogTrack>> =
        (provider as? RelatedTracksCapable)?.getRelatedTracks(providerTrackId, limit, offset)
            ?: CatalogResult.Unsupported(providerId, "getRelatedTracks")

    suspend fun getRelatedArtistsOrUnsupported(
        provider: Any,
        providerId: String,
        providerArtistId: String,
        limit: Int = 20,
        offset: Int = 0
    ): CatalogResult<List<CatalogArtist>> =
        (provider as? RelatedArtistsCapable)?.getRelatedArtists(providerArtistId, limit, offset)
            ?: CatalogResult.Unsupported(providerId, "getRelatedArtists")

    suspend fun searchAlbumsPageOrUnsupported(
        provider: Any,
        providerId: String,
        query: String,
        limit: Int = 20,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogAlbum>> =
        (provider as? AlbumSearchCapable)?.searchAlbumsPage(query, limit, cursor)
            ?: CatalogResult.Unsupported(providerId, "searchAlbumsPage")

    suspend fun getAlbumTracksPageOrUnsupported(
        provider: Any,
        providerId: String,
        providerAlbumId: String,
        limit: Int = 50,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogTrack>> =
        (provider as? AlbumDetailCapable)?.getAlbumTracksPage(providerAlbumId, limit, cursor)
            ?: CatalogResult.Unsupported(providerId, "getAlbumTracksPage")

    suspend fun searchArtistsPageOrUnsupported(
        provider: Any,
        providerId: String,
        query: String,
        limit: Int = 20,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogArtist>> =
        (provider as? ArtistSearchCapable)?.searchArtistsPage(query, limit, cursor)
            ?: CatalogResult.Unsupported(providerId, "searchArtistsPage")

    suspend fun getArtistAlbumsPageOrUnsupported(
        provider: Any,
        providerId: String,
        providerArtistId: String,
        limit: Int = 20,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogAlbum>> =
        (provider as? ArtistAlbumsCapable)?.getArtistAlbumsPage(providerArtistId, limit, cursor)
            ?: CatalogResult.Unsupported(providerId, "getArtistAlbumsPage")

    suspend fun getArtistTracksPageOrUnsupported(
        provider: Any,
        providerId: String,
        providerArtistId: String,
        limit: Int = 30,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<CatalogTrack>> =
        (provider as? ArtistTracksCapable)?.getArtistTracksPage(providerArtistId, limit, cursor)
            ?: CatalogResult.Unsupported(providerId, "getArtistTracksPage")

    suspend fun searchTracksPageOrUnsupported(
        provider: Any,
        providerId: String,
        query: String,
        limit: Int = 25,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<com.arclune.domain.provider.ProviderTrack>> =
        (provider as? PagedTrackSearchCapable)?.searchTracksPage(query, limit, cursor)
            ?: CatalogResult.Unsupported(providerId, "searchTracksPage")
}
