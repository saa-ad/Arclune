package com.arclune.data.discovery.archiveorg

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.JsonArray
import com.google.gson.JsonPrimitive
import kotlinx.coroutines.CancellationException
import java.util.Collections
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Music catalog from the public Internet Archive (archive.org).
 *
 * Playback/download capability is resolved lazily via the per-item `metadata/<id>`
 * endpoint (which lists the item's files), then selecting the best playable audio
 * file. Resolved metadata is cached in a bounded LRU map so repeated capability
 * queries for the same item do not re-hit the network (errors are never cached).
 */
open class AbstractArchiveOrgMusicProvider internal constructor(
    internal val api: ArchiveOrgApiService,
    override val providerId: String,
    override val providerName: String,
    internal val collectionFilter: String?
) : MusicProvider {

    private val trackCache: MutableMap<String, ProviderTrack?> = Collections.synchronizedMap(
        object : LinkedHashMap<String, ProviderTrack?>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProviderTrack?>?): Boolean =
                size > MAX_TRACK_CACHE_ENTRIES
        }
    )

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        return try {
            val q = buildSearchQuery(query)
            val response = api.search(
                query = q,
                fields = SEARCH_FIELDS,
                rows = limit
            )
            val tracks = response.response?.docs
                ?.filter { it.mediatype == null || it.mediatype == "audio" }
                ?.mapNotNull { mapSearchDoc(it) }
                ?: emptyList()
            Result.Success(tracks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    /**
     * Trending = most-downloaded audio in scope (global archive or the
     * provider's collection filter). Real charts ordering via the
     * advancedsearch `sort[]` parameter — never synthesized.
     */
    override suspend fun getTrending(limit: Int): Result<List<ProviderTrack>> {
        return try {
            val response = api.trending(
                query = buildSearchQuery(""),
                fields = SEARCH_FIELDS,
                rows = limit
            )
            val tracks = response.response?.docs
                ?.filter { it.mediatype == null || it.mediatype == "audio" }
                ?.mapNotNull { mapSearchDoc(it) }
                ?: emptyList()
            Result.Success(tracks)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        if (trackCache.containsKey(providerTrackId)) {
            return Result.Success(trackCache[providerTrackId])
        }

        return try {
            val response = api.getMetadata(providerTrackId)
            val result = mapMetadataToTrack(providerTrackId, response)
            if (result is Result.Success) {
                trackCache[providerTrackId] = result.data
            }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        val resolved = resolveTrack(track) ?: return PlaybackCapability.NotPlayable
        val audioUrl = resolved.extra[EXTRA_AUDIO_URL]?.takeIf { it.isNotBlank() }
        return if (audioUrl != null) {
            PlaybackCapability.FullPlayback(audioUrl)
        } else {
            PlaybackCapability.NotPlayable
        }
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        val resolved = resolveTrack(track) ?: return DownloadCapability.NotDownloadable
        val audioUrl = resolved.extra[EXTRA_AUDIO_URL]?.takeIf { it.isNotBlank() }
            ?: return DownloadCapability.NotDownloadable

        return DownloadCapability.Downloadable(
            sourceUrl = audioUrl,
            fileName = buildDownloadFileName(resolved),
            totalBytes = resolved.extra[EXTRA_FILE_SIZE]?.toLongOrNull()
        )
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        val audioUrl = resolveTrack(track)?.extra?.get(EXTRA_AUDIO_URL)
        return Result.Success(audioUrl?.takeIf { it.isNotBlank() })
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<com.arclune.domain.provider.DownloadInfo?> {
        val capability = getDownloadCapability(track)
        if (capability !is DownloadCapability.Downloadable) return Result.Success(null)
        return Result.Success(
            com.arclune.domain.provider.DownloadInfo(
                sourceUrl = capability.sourceUrl,
                fileName = capability.fileName,
                totalBytes = capability.totalBytes,
                format = capability.sourceUrl.substringAfterLast('.', "").let { mimeForExt(it) }
            )
        )
    }

    internal suspend fun resolveTrack(track: ProviderTrack): ProviderTrack? {
        if (track.extra[EXTRA_AUDIO_URL]?.isNotBlank() == true) return track
        val result = getTrack(track.providerTrackId)
        return when (result) {
            is Result.Success -> result.data
            else -> null
        }
    }

    private fun buildSearchQuery(query: String): String {
        val base = "mediatype:audio"
        val terms = query.trim()
        val filtered = if (collectionFilter.isNullOrBlank()) base else "$base AND collection:${collectionFilter}"
        if (terms.isBlank()) return filtered
        return "($filtered) AND ($terms)"
    }

    private fun mapSearchDoc(doc: ArchiveOrgDoc): ProviderTrack? {
        val identifier = doc.identifier?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val title = doc.title?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val creator = doc.creator.asText() ?: "Unknown Artist"

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = identifier,
            title = title,
            artist = creator,
            album = null,
            artworkUrl = artworkUrl(identifier),
            durationMs = 0L,
            previewUrl = null,
            genres = emptyList(),
            releaseDate = doc.year.asText(),
            licenseUrl = doc.licenseurl?.trim()?.takeIf { it.isNotBlank() }
        )
    }

    private fun mapMetadataToTrack(
        identifier: String,
        response: ArchiveOrgMetadataResponse
    ): Result<ProviderTrack?> {
        val metadata = response.metadata
        if (metadata == null) {
            // Item no longer exists or has no metadata
            return Result.Success(null)
        }

        val title = metadata.title?.trim()?.takeIf { it.isNotBlank() }
        if (title == null) return Result.Success(null)

        val playable = pickPlayableFile(response.files)
        if (playable == null) {
            // Item exists but exposes no directly playable audio file
            return Result.Success(null)
        }

        val creator = metadata.creator.asText()
            ?: playable.artist?.trim()?.takeIf { it.isNotBlank() }
            ?: "Unknown Artist"

        val durationMs = playable.length?.trim()?.toLongOrNull()?.let { it * 1000L } ?: 0L

        val audioUrl = audioFileUrl(identifier, playable.name ?: "")
        val extra = mutableMapOf<String, String>()
        extra[EXTRA_AUDIO_URL] = audioUrl
        extra["streamUri"] = audioUrl
        extra["streamUrl"] = audioUrl
        playable.format?.let { extra[EXTRA_FORMAT] = it }
        playable.size?.trim()?.toLongOrNull()?.let { extra[EXTRA_FILE_SIZE] = it.toString() }
        playable.name?.let { extra[EXTRA_FILE_NAME] = it }

        return Result.Success(
            ProviderTrack(
                providerId = providerId,
                providerTrackId = identifier,
                title = title,
                artist = creator,
                album = playable.album?.trim()?.takeIf { it.isNotBlank() },
                artworkUrl = artworkUrl(identifier),
                durationMs = durationMs,
                previewUrl = audioUrl,
                genres = emptyList(),
                releaseDate = metadata.year.asText() ?: metadata.date?.trim()?.takeIf { it.isNotBlank() },
                licenseUrl = metadata.licenseurl?.trim()?.takeIf { it.isNotBlank() },
                extra = extra,
                streamUri = audioUrl,
                capabilities = listOf("SEARCH", "METADATA", "STREAM")
            )
        )
    }

    /**
     * Selects the best playable audio file from the item's file list.
     * Prefers a streaming-friendly format (MP3 > Ogg > M4A/AAC > FLAC > WAV).
     * A single audio file inside the item is strongly preferred.
     */
    private fun pickPlayableFile(files: List<ArchiveOrgFile>): ArchiveOrgFile? {
        val audioFiles = files.mapNotNull { file ->
            val format = file.format?.trim().orEmpty()
            val ext = extForFormat(format) ?: return@mapNotNull null
            file.name?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            PlayableCandidate(file, ext, rankForFormat(format))
        }.sortedWith(compareBy({ it.rank }, { it.file.size?.length ?: 0 }))

        if (audioFiles.isEmpty()) return null

        // Prefer items that present exactly one audio file (a single track).
        val single = audioFiles.filter { it.file.bitrate.orEmpty().isBlank() && it.rank <= RANK_OGG }
        if (audioFiles.size == 1) return audioFiles.first().file
        if (audioFiles.size in 2..4 && single.size == 1) return single.first().file

        // Default: the highest-ranked audio file.
        return audioFiles.first().file
    }

    private fun artUrl(identifier: String): String = "https://archive.org/services/img/$identifier"

    private fun audioFileUrl(identifier: String, fileName: String): String =
        "https://archive.org/download/$identifier/${fileName}"

    private fun buildDownloadFileName(track: ProviderTrack): String {
        val artist = track.artist.trim().ifBlank { "Unknown Artist" }
        val title = track.title.trim().ifBlank { track.providerTrackId }
        val ext = track.extra[EXTRA_FORMAT]?.let { extForFormat(it) } ?: "mp3"
        return "$artist - $title.$ext"
    }

    private fun mimeForExt(ext: String): String = when (ext.lowercase()) {
        "mp3" -> "audio/mpeg"
        "ogg", "oga" -> "audio/ogg"
        "m4a", "aac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    companion object {
        private const val MAX_TRACK_CACHE_ENTRIES = 256
        const val EXTRA_AUDIO_URL = "audioUrl"
        const val EXTRA_FORMAT = "format"
        const val EXTRA_FILE_SIZE = "fileSizeBytes"
        const val EXTRA_FILE_NAME = "fileName"
        private const val SEARCH_FIELDS = "identifier,title,creator,mediatype,year,licenseurl"

        private const val RANK_MP3 = 1
        private const val RANK_OGG = 2
        private const val RANK_M4A = 3
        private const val RANK_FLAC = 4
        private const val RANK_WAV = 5

        private fun rankForFormat(format: String): Int = when {
            format.contains("mp3", ignoreCase = true) && !format.contains("mpeg-4", ignoreCase = true) -> RANK_MP3
            format.contains("ogg", ignoreCase = true) -> RANK_OGG
            format.contains("mpeg-4", ignoreCase = true) || format.contains("m4a", ignoreCase = true)
                || format.contains("aac", ignoreCase = true) -> RANK_M4A
            format.contains("flac", ignoreCase = true) || format.contains("flc", ignoreCase = true) -> RANK_FLAC
            format.contains("wave", ignoreCase = true) || format.contains("wav", ignoreCase = true)
                || format.contains("pcm", ignoreCase = true) -> RANK_WAV
            else -> Int.MAX_VALUE
        }

        private fun extForFormat(format: String): String? = when {
            format.contains("mp3", ignoreCase = true) && !format.contains("mpeg-4", ignoreCase = true) -> "mp3"
            format.contains("ogg", ignoreCase = true) -> "ogg"
            format.contains("mpeg-4", ignoreCase = true) || format.contains("m4a", ignoreCase = true)
                || format.contains("aac", ignoreCase = true) -> "m4a"
            format.contains("flac", ignoreCase = true) || format.contains("flc", ignoreCase = true) -> "flac"
            format.contains("wave", ignoreCase = true) || format.contains("wav", ignoreCase = true)
                || format.contains("pcm", ignoreCase = true) -> "wav"
            else -> null
        }
    }

    private fun artworkUrl(identifier: String): String = "https://archive.org/services/img/$identifier"
}

/** Wrapper around an audio file candidate. */
private data class PlayableCandidate(
    val file: ArchiveOrgFile,
    val ext: String,
    val rank: Int
)

/** Read a Gson string-or-array leaf defensively (IA `creator`/`year` are sometimes arrays). */
private fun com.google.gson.JsonElement?.asText(): String? = when (this) {
    null -> null
    is JsonPrimitive -> asString.takeIf { it.isNotBlank() }
    is JsonArray -> firstOrNull()
        ?.takeIf { it.isJsonPrimitive }
        ?.asString
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    else -> null
}

/** Bitrate hint for discriminating single-track items in file lists. */
private val ArchiveOrgFile.bitrate: String?
    get() = format?.trim()?.takeIf {
        it.contains("kbps", ignoreCase = true) ||
            it.contains("vbr", ignoreCase = true) ||
            it.contains("abr", ignoreCase = true)
    }