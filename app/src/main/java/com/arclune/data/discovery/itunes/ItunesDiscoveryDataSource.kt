package com.arclune.data.discovery.itunes

import com.arclune.data.discovery.DiscoveryDataSource
import com.arclune.domain.model.DiscoveryItem
import kotlinx.coroutines.CancellationException
import javax.inject.Inject

class ItunesDiscoveryDataSource @Inject constructor(
    private val api: ItunesApiService
) : DiscoveryDataSource {

    override suspend fun search(query: String, limit: Int): List<DiscoveryItem> {
        // Direct API call; cancellation is propagated via coroutine
        val response = try {
            api.search(term = query, limit = limit)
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

        return DiscoveryItem(
            provider = "iTunes",
            providerItemId = trackId.toString(),
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artwork,
            durationMs = durationMs,
            previewUrl = dto.previewUrl
        )
    }

    private fun mapException(e: Exception): Exception {
        // Preserve IOException for offline detection higher up, wrap others
        return e
    }
}
