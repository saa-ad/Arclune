package com.arclune.domain.provider

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.core.common.Result

sealed interface StreamResolutionResult {
    data class Success(val capability: PlaybackCapability.FullPlayback) : StreamResolutionResult
    data class PreviewOnly(val capability: PlaybackCapability.PreviewOnly) : StreamResolutionResult
    data object Unavailable : StreamResolutionResult
    data class RetryableError(val reason: String? = null, val httpCode: Int? = null) : StreamResolutionResult
}

interface TypedStreamResolutionCapable {
    suspend fun resolvePlaybackCapability(track: ProviderTrack): StreamResolutionResult
}

/**
 * Provider-neutral abstraction for music discovery and playback.
 * Each implementation represents an authorized music provider (e.g., Jamendo, iTunes).
 */
interface MusicProvider {

    /**
     * Unique provider identifier (e.g., "jamendo", "itunes").
     * Used for stable identity and capability routing.
     */
    val providerId: String

    /**
     * Human-readable provider name for UI display.
     */
    val providerName: String

    /**
     * Search the provider's catalog.
     *
     * @param query Search query string
     * @param limit Maximum number of results
     * @return List of [ProviderTrack] with stable identity and capabilities
     */
    suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>>

    /**
     * Retrieve the provider's trending/popular tracks, if the provider exposes
     * a charts endpoint.
     *
     * Optional: defaults to an empty list so providers without a legitimate
     * trending source keep compiling unchanged. Only override when the provider
     * has a real charts/popularity API — never synthesize trending data.
     *
     * @param limit Maximum number of tracks
     * @return Trending tracks with stable identity and capabilities
     */
    suspend fun getTrending(limit: Int = 10): Result<List<ProviderTrack>> =
        Result.Success(emptyList())

    /**
     * Retrieve a single track by provider-specific ID.
     *
     * @param providerTrackId Stable track ID from this provider
     * @return Track with full metadata and capabilities, or null if not found
     */
    suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?>

    /**
     * Determine the authorized playback capability for a track.
     *
     * @param track Track returned by this provider
     * @return Playback capability (NotPlayable, PreviewOnly, FullPlayback)
     */
    suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability

    /**
     * Determine the authorized download capability for a track.
     *
     * @param track Track returned by this provider
     * @return Download capability (NotDownloadable, Downloadable)
     */
    suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability

    /**
     * Get the authorized stream URL for full playback.
     * Only valid if [getPlaybackCapability] returns [PlaybackCapability.FullPlayback].
     *
     * @param track Track returned by this provider
     * @return Stream URL or null if not available
     */
    suspend fun getStreamUrl(track: ProviderTrack): Result<String?>

    /**
     * Get the authorized download URL and metadata.
     * Only valid if [getDownloadCapability] returns [DownloadCapability.Downloadable].
     *
     * @param track Track returned by this provider
     * @return Download metadata or null if not available
     */
    suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?>
}

/**
 * Track representation from a specific provider with stable identity.
 * Not a local [Song] — distinct identity, not inserted into MediaStore or Room.
 */
data class ProviderTrack(
    val providerId: String,
    val providerTrackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val previewUrl: String? = null,
    val genres: List<String> = emptyList(),
    val releaseDate: String? = null,
    val licenseUrl: String? = null,
    /** Provider-specific metadata for capability resolution */
    val extra: Map<String, String> = emptyMap(),
    val streamUri: String? = null,
    val capabilities: List<String> = emptyList(),
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val language: String? = null,
    val providerAlbumId: String? = null,
    val providerArtistId: String? = null,
    val isrc: String? = null
) {
    /** Stable composite identity across sessions */
    val stableId: String = "$providerId:$providerTrackId"

    /** Convert to DiscoveryItem for backward compatibility with existing UI */
    fun toDiscoveryItem(): DiscoveryItem {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
            .ifBlank { providerId }
        val resolvedIsrc = isrc?.trim()?.takeIf { it.isNotBlank() }
            ?: extra["isrc"]?.trim()?.takeIf { it.isNotBlank() }
        return DiscoveryItem(
            provider = canonicalPid,
            providerItemId = providerTrackId,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            durationMs = com.arclune.core.util.TimeUtils.normalizeDurationMs(durationMs),
            previewUrl = previewUrl ?: if (canonicalPid == "itunes") streamUri else null,
            licenseUrl = licenseUrl,
            isrc = resolvedIsrc,
            extra = buildMap {
                putAll(extra)
                resolvedIsrc?.let { putIfAbsent("isrc", it) }
                streamUri?.let {
                    put("streamUri", it)
                    put("streamUrl", it)
                    put("audioUrl", it)
                }
                if (capabilities.isNotEmpty()) {
                    put("capabilities", capabilities.joinToString(","))
                }
                if (trackNumber > 0) {
                    putIfAbsent("track_number", trackNumber.toString())
                }
                if (discNumber > 0) {
                    putIfAbsent("disc_number", discNumber.toString())
                }
                releaseDate?.trim()?.takeIf { it.isNotBlank() }?.let {
                    putIfAbsent("release_date", it)
                }
                language?.takeIf { it.isNotBlank() }?.let { putIfAbsent("language", it) }
                providerAlbumId?.takeIf { it.isNotBlank() }?.let { putIfAbsent("album_id", it) }
                providerArtistId?.takeIf { it.isNotBlank() }?.let { putIfAbsent("artist_id", it) }
                if (genres.isNotEmpty()) {
                    putIfAbsent("genres", genres.joinToString(","))
                }
            }
        )
    }
}

/**
 * Authorized download metadata from a provider.
 */
data class DownloadInfo(
    val sourceUrl: String,
    val fileName: String,
    val totalBytes: Long? = null,
    val format: String? = null,
    val lyricsLrcUrl: String? = null,
    val lyricsJsonUrl: String? = null,
    val lyricsLrcContent: String? = null,
    val lyricsJsonContent: String? = null,
    val lyricsLrcPath: String? = null,
    val lyricsJsonPath: String? = null,
    val requestHeaders: Map<String, String> = emptyMap()
)