package com.arclune.data.discovery.itunes

import com.arclune.data.discovery.DiscoveryDataSource
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.ProviderFormatter
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

class ItunesDiscoveryDataSource @Inject constructor(
    private val api: ItunesApiService
) : DiscoveryDataSource {

    override suspend fun search(query: String, limit: Int): List<DiscoveryItem> {
        // Direct API call; cancellation is propagated via coroutine
        val countryCode = currentCountryCode()?.takeIf { it != "US" }
        val response = try {
            if (countryCode != null) {
                @Suppress("USELESS_ELVIS")
                api.search(term = query, limit = limit, country = countryCode)
                    ?: api.search(term = query, limit = limit)
            } else {
                api.search(term = query, limit = limit)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw mapException(e)
        }

        // Map DTOs to domain, filtering out malformed entries (missing required trackId/trackName/artistName)
        return response.results.mapNotNull { dto ->
            mapToDomain(dto)
        }
    }

    suspend fun searchPage(
        query: String,
        limit: Int = 25,
        cursor: CatalogCursor? = null
    ): CatalogResult<CatalogPage<DiscoveryItem>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported("itunes", "searchPage")
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return CatalogResult.Success(CatalogPage(emptyList()))

        val boundedLimit = limit.coerceIn(1, MAX_SEARCH_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val countryCode = currentCountryCode()?.takeIf { it != "US" }
        val response = try {
            if (boundedOffset == 0) {
                if (countryCode != null) {
                    @Suppress("USELESS_ELVIS")
                    api.search(term = trimmed, limit = boundedLimit, country = countryCode)
                        ?: api.search(term = trimmed, limit = boundedLimit)
                } else {
                    api.search(term = trimmed, limit = boundedLimit)
                }
            } else {
                api.searchCatalog(
                    term = trimmed,
                    media = "music",
                    entity = "song",
                    limit = boundedLimit,
                    offset = boundedOffset,
                    country = countryCode
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val mapped = mapException(e)
            return CatalogResult.Error("itunes", mapped.message ?: "iTunes search failed", mapped)
        }
        val rawCount = response.results.size
        val items = response.results.mapNotNull { mapToDomain(it) }
        val hasMore = rawCount >= boundedLimit
        return CatalogResult.Success(
            CatalogPage(
                items = items,
                nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                hasMore = hasMore
            )
        )
    }

    private fun currentCountryCode(): String? =
        java.util.Locale.getDefault().country
            ?.trim()
            ?.uppercase()
            ?.takeIf { it.length == 2 && it.all(Char::isLetter) }

    private companion object {
        const val MAX_SEARCH_LIMIT = 50
    }

    private fun mapToDomain(dto: ItunesTrackDto): DiscoveryItem? {
        // Only accept song-like results; filter out non-track wrappers if needed
        val trackId = dto.trackId ?: return null
        val title = dto.trackName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val artist = dto.artistName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        // Album may be null — optional
        val album = dto.collectionName?.trim()?.takeIf { it.isNotBlank() }
        // Upgrade artwork from 100x100 to 600x600 for better display, if present
        val artwork = dto.artworkUrl100?.replace("100x100bb", "600x600bb")
        val duration = dto.trackTimeMillis ?: 0L
        // Only keep positive durations, else 0
        val durationMs = if (duration > 0) duration else 0L

        val extra = buildMap {
            dto.collectionId?.takeIf { it > 0L }?.let { put("album_id", it.toString()) }
            dto.artistId?.takeIf { it > 0L }?.let { put("artist_id", it.toString()) }
            dto.trackNumber?.takeIf { it > 0 }?.let { put("track_number", it.toString()) }
            dto.discNumber?.takeIf { it > 0 }?.let { put("disc_number", it.toString()) }
            dto.primaryGenreName?.trim()?.takeIf { it.isNotBlank() }?.let {
                put("genre", it)
                put("genres", it)
            }
            dto.releaseDate?.trim()?.takeIf { it.isNotBlank() }?.let { put("release_date", it) }
            dto.isrc?.trim()?.takeIf { it.isNotBlank() }?.let { put("isrc", it) }
        }

        return DiscoveryItem(
            provider = ProviderFormatter.canonicalProviderId("itunes"),
            providerItemId = trackId.toString(),
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artwork,
            durationMs = durationMs,
            previewUrl = dto.previewUrl,
            isrc = dto.isrc?.trim()?.takeIf { it.isNotBlank() },
            extra = extra
        )
    }

    private fun mapException(e: Exception): Exception {
        // Preserve IOException for offline detection higher up, wrap others
        return e
    }
}
