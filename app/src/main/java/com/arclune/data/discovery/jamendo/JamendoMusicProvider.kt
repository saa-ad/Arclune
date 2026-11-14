package com.arclune.data.discovery.jamendo

import com.arclune.core.common.Result
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class JamendoMusicProvider @Inject constructor(
    private val api: JamendoApiService,
    private val clientId: String
) : MusicProvider {

    override val providerId: String = "jamendo"
    override val providerName: String = "Jamendo"

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        return try {
            val response = api.search(
                clientId = clientId,
                search = query,
                limit = limit
            )
            if (response.headers.code != 0) {
                Result.Error(RuntimeException("Jamendo API error: ${response.headers.errorMessage}"))
            } else {
                val tracks = response.results.mapNotNull { mapToProviderTrack(it) }
                Result.Success(tracks)
            }
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        return try {
            val response = api.getTrack(
                clientId = clientId,
                id = providerTrackId
            )
            if (response.headers.code != 0 || response.results.isEmpty()) {
                Result.Success(null)
            } else {
                val track = mapToProviderTrack(response.results.first())
                Result.Success(track)
            }
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): com.arclune.domain.model.PlaybackCapability {
        // Jamendo provides full-track streaming via the 'audio' field
        // The audio URL is always available for tracks in search results
        return if (track.extra["audioUrl"]?.isNotBlank() == true) {
            com.arclune.domain.model.PlaybackCapability.FullPlayback(track.extra["audioUrl"]!!)
        } else if (track.previewUrl?.isNotBlank() == true) {
            com.arclune.domain.model.PlaybackCapability.PreviewOnly(track.previewUrl!!)
        } else {
            com.arclune.domain.model.PlaybackCapability.NotPlayable
        }
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): com.arclune.domain.model.DownloadCapability {
        // Download authorization is derived from the actual Jamendo API response and the
        // licensed API arrangement in use. A track is only exposed as Downloadable when:
        //
        //   1. the provider response reports audiodownload_allowed == true, AND
        //   2. Jamendo supplies a valid downloadable (audiodownload) URL for the track.
        //
        // Otherwise the track is NotDownloadable. A download URL is never synthesized
        // from the streaming URL, and audiodownload_allowed == false is never overridden.
        val downloadAllowed = track.extra["audioDownloadAllowed"]?.toBooleanStrictOrNull() == true
        if (!downloadAllowed) return com.arclune.domain.model.DownloadCapability.NotDownloadable

        val downloadUrl = track.extra["audioDownloadUrl"]
            ?.trim()
            ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
            ?: return com.arclune.domain.model.DownloadCapability.NotDownloadable

        return com.arclune.domain.model.DownloadCapability.Downloadable(
            sourceUrl = downloadUrl,
            fileName = buildDownloadFileName(track),
            totalBytes = null // Jamendo does not expose file size in the track response
        )
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        val audioUrl = track.extra["audioUrl"]
        return if (audioUrl?.isNotBlank() == true) Result.Success(audioUrl) else Result.Success(null)
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> {
        val capability = getDownloadCapability(track)
        return when (capability) {
            is com.arclune.domain.model.DownloadCapability.Downloadable -> Result.Success(
                DownloadInfo(
                    sourceUrl = capability.sourceUrl,
                    fileName = capability.fileName,
                    totalBytes = capability.totalBytes,
                    format = "audio/mpeg" // audiodlformat=mp32 → MP3
                )
            )
            else -> Result.Success(null)
        }
    }

    /**
     * Deterministic, metadata-derived file name for a Jamendo download.
     * Safe filesystem characters only; the download repository re-sanitizes and
     * de-duplicates before writing. Server-supplied path components are never trusted.
     */
    private fun buildDownloadFileName(track: ProviderTrack): String {
        val artist = track.artist.trim().ifBlank { "Unknown Artist" }
        val title = track.title.trim().ifBlank { track.providerTrackId }
        return "$artist - $title.mp3"
    }

    private fun mapToProviderTrack(dto: JamendoTrackDto): ProviderTrack? {
        val trackId = dto.id.takeIf { it.isNotBlank() } ?: return null
        val title = dto.name.trim().takeIf { it.isNotBlank() } ?: return null
        val artist = dto.artistName.trim().takeIf { it.isNotBlank() } ?: return null

        val album = dto.albumName?.trim()?.takeIf { it.isNotBlank() }
        val artworkUrl = dto.albumImage?.trim()?.takeIf { it.isNotBlank() }
            ?: dto.image?.trim()?.takeIf { it.isNotBlank() }
        val durationMs = (dto.duration.toLong() * 1000).takeIf { it > 0 } ?: 0L

        // Build extra metadata for capability resolution
        val extra = mutableMapOf<String, String>()
        dto.audio?.let {
            extra["audioUrl"] = it
            extra["streamUri"] = it
            extra["streamUrl"] = it
        }
        dto.audioDownload?.let { extra["audioDownloadUrl"] = it }
        extra["audioDownloadAllowed"] = dto.audioDownloadAllowed?.toString() ?: "false"

        val genres = dto.musicInfo?.tags?.genres ?: emptyList()
        val releaseDate = dto.releaseDate?.trim()?.takeIf { it.isNotBlank() }
        val licenseUrl = dto.licenseCcurl?.trim()?.takeIf { it.isNotBlank() }

        val capabilities = if (!dto.audio.isNullOrBlank()) {
            listOf("SEARCH", "METADATA", "STREAM")
        } else {
            listOf("SEARCH", "METADATA")
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = trackId,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            previewUrl = dto.audio, // Use stream URL as preview too (full track available)
            genres = genres,
            releaseDate = releaseDate,
            licenseUrl = licenseUrl,
            extra = extra,
            streamUri = dto.audio,
            capabilities = capabilities
        )
    }
}