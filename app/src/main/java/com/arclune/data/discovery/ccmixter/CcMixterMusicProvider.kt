package com.arclune.data.discovery.ccmixter

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Music catalog from ccMixter (remix culture, Creative Commons).
 *
 * ccMixter exposes direct, licensed audio file URLs (`files[].download_url`) plus
 * explicit license metadata — so tracks are playable and downloadable whenever a
 * playable file is present. ccMixter does not expose album artwork.
 */
@Singleton
class CcMixterMusicProvider @Inject constructor(
    private val api: CcMixterApiService
) : MusicProvider {

    override val providerId: String = "ccmixter"
    override val providerName: String = "ccMixter"

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        return try {
            val trimmed = query.trim()
            if (trimmed.isBlank()) {
                Result.Success(emptyList())
            } else {
                val uploads = api.query(q = trimmed, limit = limit)
                Result.Success(uploads.mapNotNull { mapToProviderTrack(it) })
            }
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        return try {
            val uploads = api.getById(ids = providerTrackId)
            Result.Success(uploads.firstOrNull()?.let { mapToProviderTrack(it) })
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        val audioUrl = track.extra[EXTRA_AUDIO_URL]?.takeIf { it.isNotBlank() }
        return if (audioUrl != null) {
            PlaybackCapability.FullPlayback(audioUrl)
        } else {
            PlaybackCapability.NotPlayable
        }
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        val audioUrl = track.extra[EXTRA_AUDIO_URL]?.isHttpsUrl() ?: return DownloadCapability.NotDownloadable
        val fileName = buildDownloadFileName(track)
        return DownloadCapability.Downloadable(
            sourceUrl = audioUrl,
            fileName = fileName,
            totalBytes = track.extra[EXTRA_FILE_SIZE]?.toLongOrNull(),
            requestHeaders = DOWNLOAD_REQUEST_HEADERS
        )
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        val audioUrl = track.extra[EXTRA_AUDIO_URL]?.takeIf { it.isNotBlank() }
        return Result.Success(audioUrl)
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> {
        val capability = getDownloadCapability(track)
        if (capability !is DownloadCapability.Downloadable) return Result.Success(null)

        val ext = track.extra[EXTRA_FORMAT] ?: capability.fileName.substringAfterLast('.', "mp3")
        return Result.Success(
            DownloadInfo(
                sourceUrl = capability.sourceUrl,
                fileName = capability.fileName,
                totalBytes = capability.totalBytes,
                format = when (ext.lowercase()) {
                    "mp3" -> "audio/mpeg"
                    "ogg" -> "audio/ogg"
                    "flac" -> "audio/flac"
                    "m4a", "m4b" -> "audio/mp4"
                    "wav" -> "audio/wav"
                    else -> "application/octet-stream"
                },
                requestHeaders = capability.requestHeaders
            )
        )
    }

    private fun mapToProviderTrack(upload: CcMixterUpload): ProviderTrack? {
        val uploadId = upload.uploadId ?: return null
        val title = upload.uploadName?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val artist = (upload.userRealName ?: upload.userName)?.trim()?.takeIf { it.isNotBlank() }
            ?: "ccMixter Artist"

        val playable = upload.files?.firstOrNull { file ->
            val format = file.fileFormatInfo?.defaultExt ?: file.fileNicname
            PLAYABLE_EXTS.any { format.equals(it, ignoreCase = true) }
        }

        val extra = mutableMapOf<String, String>()
        val streamUrl = playable?.downloadUrl
        playable?.let { file ->
            streamUrl?.let {
                extra[EXTRA_AUDIO_URL] = it
                extra["streamUri"] = it
                extra["streamUrl"] = it
            }
            val ext = (file.fileFormatInfo?.defaultExt ?: file.fileNicname)?.lowercase()
            ext?.let { extra[EXTRA_FORMAT] = it }
            file.fileRawSize?.let { extra[EXTRA_FILE_SIZE] = it.toString() }
        }
        upload.filePageUrl?.let { extra[EXTRA_FILE_PAGE] = it }

        val durationMs = parseDuration(filePs(upload)) * 1000L

        val capabilities = if (!streamUrl.isNullOrBlank()) {
            listOf("SEARCH", "METADATA", "STREAM")
        } else {
            listOf("SEARCH", "METADATA")
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = uploadId.toString(),
            title = title,
            artist = artist,
            album = null,
            artworkUrl = null,
            durationMs = durationMs,
            previewUrl = streamUrl,
            genres = splitTags(upload.uploadExtra?.userTags),
            releaseDate = null,
            licenseUrl = upload.licenseUrl?.trim()?.takeIf { it.isNotBlank() },
            extra = extra,
            streamUri = streamUrl,
            capabilities = capabilities
        )
    }

    private fun filePs(upload: CcMixterUpload): String? =
        upload.files?.firstOrNull()?.fileFormatInfo?.ps

    /** Usertags arrive as a comma-separated string; split into a list. */
    private fun splitTags(tags: String?): List<String> =
        tags?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()

    /** Parse "M:SS" / "MM:SS" / "H:MM:SS" into seconds. */
    private fun parseDuration(ps: String?): Long {
        if (ps == null) return 0L
        val parts = ps.trim().split(":").mapNotNull { it.toIntOrNull() }
        if (parts.isEmpty()) return 0L
        return when (parts.size) {
            1 -> parts[0].toLong()
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> 0L
        }
    }

    private fun buildDownloadFileName(track: ProviderTrack): String {
        val artist = track.artist.trim().ifBlank { "Unknown Artist" }
        val title = track.title.trim().ifBlank { track.providerTrackId }
        val ext = track.extra[EXTRA_FORMAT] ?: "mp3"
        return "$artist - $title.$ext"
    }

    private fun String.isHttpsUrl(): String? =
        trim().takeIf { it.startsWith("https://") || it.startsWith("http://") }

    companion object {
        const val EXTRA_AUDIO_URL = "audioUrl"
        const val EXTRA_FORMAT = "format"
        const val EXTRA_FILE_SIZE = "fileSizeBytes"
        const val EXTRA_FILE_PAGE = "filePageUrl"

        private val PLAYABLE_EXTS = setOf("mp3", "ogg", "oga", "flac", "m4a", "m4b", "aac", "wav")
        private val DOWNLOAD_REQUEST_HEADERS = mapOf("Referer" to "https://ccmixter.org/")
    }
}