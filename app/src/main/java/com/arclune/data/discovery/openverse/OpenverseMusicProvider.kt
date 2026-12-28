package com.arclune.data.discovery.openverse

import com.arclune.core.common.Result
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.PagedTrackSearchCapable
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import kotlinx.coroutines.CancellationException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Music catalog from Openverse (the CC-licensed media search engine).
 *
 * Openverse offers a public, documented API. Anonymous access works but is rate-limited;
 * optional client credentials (local.properties → BuildConfig) raise those limits. When
 * credentials are configured a Bearer token is fetched via OAuth client_credentials and
 * refreshed before expiry; otherwise anonymous access is used.
 *
 * Openverse indexes audio sourced from other providers. Items that come from Jamendo
 * (`source == "jamendo"`) are skipped because a dedicated Jamendo provider already
 * covers that catalog with richer, authorized metadata. This is the ONLY dedup performed;
 * distinct recordings with identical titles/artists are never removed.
 */
@Singleton
class OpenverseMusicProvider @Inject constructor(
    private val api: OpenverseApiService,
    clientProvider: OpenverseOkHttpClientProvider
) : MusicProvider, PagedTrackSearchCapable {

    override val providerId: String = "openverse"
    override val providerName: String = "Openverse"

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        return try {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                Result.Success(emptyList())
            } else {
                val pageSize = limit.coerceIn(1, MAX_PAGE_SIZE)
                val response = api.searchAudio(query = trimmed, pageSize = pageSize)
                val tracks = response.results
                    .filter { it.source?.equals("jamendo", ignoreCase = true) != true }
                    .mapNotNull { mapToProviderTrack(it) }
                Result.Success(tracks)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun searchTracksPage(
        query: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<ProviderTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        val pageSize = limit.coerceIn(1, MAX_PAGE_SIZE)
        val page = when (cursor) {
            null -> 1
            is CatalogCursor.Page -> cursor.page.coerceAtLeast(1)
            is CatalogCursor.Offset -> (cursor.offset.coerceAtLeast(0) / pageSize) + 1
            else -> return CatalogResult.Unsupported(providerId, "searchTracksPage")
        }
        val trimmed = query.trim()
        if (trimmed.isBlank()) return CatalogResult.Success(CatalogPage(emptyList()))

        return try {
            val response = api.searchAudio(query = trimmed, pageSize = pageSize, page = page)
            val rawCount = response.results.size
            val tracks = response.results
                .filter { it.source?.equals("jamendo", ignoreCase = true) != true }
                .mapNotNull { mapToProviderTrack(it) }
            val fetchedSoFar = (page - 1).toLong() * pageSize + rawCount
            val hasMore = rawCount > 0 && if (response.resultCount > 0L) {
                fetchedSoFar < response.resultCount
            } else {
                rawCount >= pageSize
            }
            CatalogResult.Success(
                CatalogPage(
                    items = tracks,
                    nextCursor = if (hasMore) CatalogCursor.Page(page + 1) else null,
                    totalCount = response.resultCount.takeIf { it in 1L..Int.MAX_VALUE.toLong() }?.toInt(),
                    hasMore = hasMore
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogResult.Error(providerId, e.message ?: "Openverse search failed", e)
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        return try {
            val result = api.getAudio(id = providerTrackId)
            Result.Success(result.let { mapToProviderTrack(it) })
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        val audioUrl = track.extra[EXTRA_AUDIO_URL]?.isHttpUrl() ?: return PlaybackCapability.NotPlayable
        return PlaybackCapability.FullPlayback(audioUrl)
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        val audioUrl = track.extra[EXTRA_AUDIO_URL]?.isHttpUrl() ?: return DownloadCapability.NotDownloadable
        return DownloadCapability.Downloadable(
            sourceUrl = audioUrl,
            fileName = buildDownloadFileName(track),
            totalBytes = track.extra[EXTRA_FILE_SIZE]?.toLongOrNull()
        )
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        val audioUrl = track.extra[EXTRA_AUDIO_URL]?.takeIf { it.isNotBlank() }
        return Result.Success(audioUrl)
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> {
        val capability = getDownloadCapability(track)
        if (capability !is DownloadCapability.Downloadable) return Result.Success(null)

        return Result.Success(
            DownloadInfo(
                sourceUrl = capability.sourceUrl,
                fileName = capability.fileName,
                totalBytes = capability.totalBytes,
                format = mimeForExt(track.extra[EXTRA_FORMAT] ?: "mp3")
            )
        )
    }

    private fun mapToProviderTrack(result: OpenverseAudioResult): ProviderTrack? {
        val id = result.id?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val title = result.title?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val artist = result.creator?.trim()?.takeIf { it.isNotBlank() } ?: "Unknown Artist"

        val validAudioUrl = result.url?.isHttpUrl()
        val extra = mutableMapOf<String, String>()
        validAudioUrl?.let { extra[EXTRA_AUDIO_URL] = it }
        result.filesize?.let { extra[EXTRA_FILE_SIZE] = it.toString() }
        val filetype = result.filetype?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
            ?: validAudioUrl?.substringAfterLast('.', "")?.lowercase()?.takeIf { it.isNotBlank() }
        filetype?.let { extra[EXTRA_FORMAT] = it }
        result.foreignLandingUrl?.let { extra[EXTRA_LANDING_PAGE] = it }
        val capabilities = if (validAudioUrl != null) {
            listOf("SEARCH", "METADATA", "STREAM")
        } else {
            listOf("SEARCH", "METADATA")
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = id,
            title = title,
            artist = artist,
            album = result.audioSet?.title?.trim()?.takeIf { it.isNotBlank() },
            artworkUrl = result.thumbnail?.trim()?.takeIf { it.isNotBlank() },
            durationMs = com.arclune.core.util.TimeUtils.normalizeDurationMs(result.duration?.takeIf { it > 0 } ?: 0L),
            previewUrl = null,
            genres = result.genres ?: emptyList(),
            releaseDate = null,
            licenseUrl = result.licenseUrl?.trim()?.takeIf { it.isNotBlank() },
            extra = extra,
            capabilities = capabilities
        )
    }

    private fun buildDownloadFileName(track: ProviderTrack): String {
        val artist = track.artist.trim().ifBlank { "Unknown Artist" }
        val title = track.title.trim().ifBlank { track.providerTrackId }
        val ext = track.extra[EXTRA_FORMAT] ?: "mp3"
        return "$artist - $title.$ext"
    }

    private fun mimeForExt(ext: String): String = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"
        "ogg" -> "audio/ogg"
        "flac" -> "audio/flac"
        "m4a", "m4b" -> "audio/mp4"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    private fun String.isHttpUrl(): String? =
        trim().takeIf { it.startsWith("https://") || it.startsWith("http://") }

    companion object {
        const val EXTRA_AUDIO_URL = "audioUrl"
        const val EXTRA_FORMAT = "format"
        const val EXTRA_FILE_SIZE = "fileSizeBytes"
        const val EXTRA_LANDING_PAGE = "landingPageUrl"
        private const val MAX_PAGE_SIZE = 20
    }
}