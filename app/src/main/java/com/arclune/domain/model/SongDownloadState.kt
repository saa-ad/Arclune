package com.arclune.domain.model

/**
 * Download affordance state for a song options/context menu row.
 *
 * Derived exclusively from canonical state: [Song.isDownloaded] (only true
 * for completed downloads whose file validates) and the [Download] record
 * for the song's stable provider identity. Never set from playlist
 * membership, and never marked downloaded before a download succeeds.
 */
sealed interface SongDownloadMenuState {
    /** No provider identity to download (device-only track): row omitted. */
    data object Hidden : SongDownloadMenuState
    /** Not downloaded (or a failed/cancelled attempt exists): offers retry. */
    data object Ready : SongDownloadMenuState
    /** Queued/downloading/paused: shown without starting a duplicate. */
    data object Busy : SongDownloadMenuState
    /** Completed download: shown instead of a second download action. */
    data object Done : SongDownloadMenuState
}

fun songDownloadMenuState(song: Song, downloads: List<Download>): SongDownloadMenuState {
    // A completed download is a *local file*. Streamed full-playback songs are
    // built with SongSource.ARCLUNE_DOWNLOAD but carry a remote http(s) URI —
    // they must resolve via the provider-identity path below (Ready/Busy),
    // never present as Done.
    if (song.isDownloaded && song.localAudioUri != null) return SongDownloadMenuState.Done
    val provider = song.providerId?.takeIf { it.isNotBlank() }
    val trackId = song.providerTrackId?.takeIf { it.isNotBlank() }
    if (provider == null || trackId == null) return SongDownloadMenuState.Hidden
    val match = downloads.firstOrNull {
        it.provider.equals(provider, ignoreCase = true) && it.providerItemId == trackId
    } ?: return SongDownloadMenuState.Ready
    return when (match.status) {
        DownloadStatus.COMPLETED -> SongDownloadMenuState.Done
        DownloadStatus.QUEUED,
        DownloadStatus.DOWNLOADING,
        DownloadStatus.PAUSED -> SongDownloadMenuState.Busy
        DownloadStatus.FAILED,
        DownloadStatus.CANCELLED -> SongDownloadMenuState.Ready
    }
}

/**
 * Converts a library [Song] with provider identity into a [DiscoveryItem] for
 * the existing download pipeline ([EnqueueDownloadUseCase]). Capability
 * resolution re-fetches the track from the provider, so only stable identity
 * plus display metadata is carried. Returns null for device-only songs.
 */
fun Song.toDownloadDiscoveryItem(): DiscoveryItem? {
    val provider = providerId?.takeIf { it.isNotBlank() } ?: return null
    val trackId = providerTrackId?.takeIf { it.isNotBlank() } ?: return null
    return DiscoveryItem(
        provider = provider,
        providerItemId = trackId,
        title = title,
        artist = artist,
        album = album.takeIf { it.isNotBlank() && it != "Unknown Album" },
        artworkUrl = artworkUri?.toString(),
        durationMs = durationMs
    )
}
