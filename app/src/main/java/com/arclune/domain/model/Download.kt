package com.arclune.domain.model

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
    val errorMessage: String? = null
) {
    val providerTrackId: String get() = providerItemId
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
        val lyricsJsonPath: String? = null
    ) : DownloadCapability
}
