package com.arclune.domain.model

import com.arclune.domain.provider.ProviderFormatter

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
        ProviderFormatter.isSameProvider(it.provider, provider) && it.providerItemId == trackId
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
 * the existing download pipeline ([EnqueueDownloadUseCase]). Preserves canonical
 * provider identity and catalogue metadata alongside any authorized remote stream URI.
 * Returns null for device-only songs.
 */
fun Song.toDownloadDiscoveryItem(): DiscoveryItem? {
    val rawProvider = providerId?.takeIf { it.isNotBlank() } ?: return null
    val trackId = providerTrackId?.takeIf { it.isNotBlank() } ?: return null
    val canonicalPid = ProviderFormatter.canonicalProviderId(rawProvider).ifBlank { rawProvider }
    val cleanGenres = effectiveGenres()
    val extra = buildMap {
        providerAlbumId?.takeIf { it.isNotBlank() }?.let { put("album_id", it) }
        providerArtistId?.takeIf { it.isNotBlank() }?.let { put("artist_id", it) }
        if (trackNumber > 0) put("track_number", trackNumber.toString())
        if (discNumber > 0) put("disc_number", discNumber.toString())
        if (year > 0) put("release_date", year.toString())
        if (cleanGenres.isNotEmpty()) put("genres", cleanGenres.joinToString(","))
        language?.takeIf { it.isNotBlank() }?.let { put("language", it) }
        uri.takeIf { it != android.net.Uri.EMPTY }?.toString()
            ?.takeIf {
                (it.startsWith("http://") || it.startsWith("https://")) &&
                    canonicalPid != "itunes" &&
                    !it.contains("itunes.apple.com", ignoreCase = true)
            }
            ?.let {
                put("streamUri", it)
                put("streamUrl", it)
                put("audioUrl", it)
            }
    }
    return DiscoveryItem(
        provider = canonicalPid,
        providerItemId = trackId,
        title = title,
        artist = artist,
        album = album.takeIf { it.isNotBlank() && it != "Unknown Album" },
        artworkUrl = artworkUri?.toString(),
        durationMs = durationMs,
        extra = extra
    )
}
