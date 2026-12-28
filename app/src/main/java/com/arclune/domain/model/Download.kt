package com.arclune.domain.model

import com.arclune.domain.provider.ProviderFormatter

/**
 * App-owned download domain model. Distinct from local Song.
 * Persists provider metadata and download state.
 */
data class Download(
    val id: Long = 0L,
    val provider: String,
    val providerItemId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val sourceUrl: String? = null,
    val destinationPath: String? = null,
    val localAudioUri: String? = null,
    val isDownloaded: Boolean = false,
    val artworkUrl: String? = null,
    val localArtworkUri: String? = null,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Int = 0, // 0..100, 100 = complete, -1 = indeterminate
    val totalBytes: Long? = null,
    val downloadedBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
    val providerAlbumId: String? = null,
    val providerArtistId: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val year: Int = 0,
    val genres: List<String> = emptyList(),
    val language: String? = null,
    val sourceProvider: String? = null,
    val sourceTrackId: String? = null
) {
    val providerTrackId: String get() = providerItemId
    val isFallbackSource: Boolean
        get() = !sourceProvider.isNullOrBlank() &&
            !ProviderFormatter.isSameProvider(sourceProvider, provider)
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    CANCELLED
}

/**
 * Capability check for a discovery item.
 */
sealed interface DownloadCapability {
    data object NotDownloadable : DownloadCapability
    data class Downloadable(
        val sourceUrl: String,
        val fileName: String,
        val totalBytes: Long? = null,
        val lyricsLrcUrl: String? = null,
        val lyricsJsonUrl: String? = null,
        val lyricsLrcContent: String? = null,
        val lyricsJsonContent: String? = null,
        val lyricsLrcPath: String? = null,
        val lyricsJsonPath: String? = null,
        val requestHeaders: Map<String, String> = emptyMap(),
        val sourceProvider: String? = null,
        val sourceTrackId: String? = null,
        val matchConfidence: Double? = null,
        val isFallback: Boolean = false
    ) : DownloadCapability
}

/**
 * Typed exception thrown when neither the requested provider nor any eligible
 * alternate provider can supply an authorized downloadable source.
 * Subclasses [IllegalArgumentException] to preserve existing caller contracts.
 */
class DownloadUnavailableException(
    val userMessage: String,
    cause: Throwable? = null
) : IllegalArgumentException(userMessage, cause)
