package com.arclune.domain.model

import android.net.Uri
import com.arclune.core.model.MediaId

data class Song(
    val id: MediaId,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val source: SongSource,
    val uri: Uri,
    val artworkUri: Uri? = null,
    val lyricsUri: Uri? = null,
    val trackNumber: Int = 0,
    val year: Int = 0,
    val dateAdded: Long = 0L,
    val sizeBytes: Long = 0L,
    val displayName: String? = null,
    val relativePath: String? = null,
    /** Provider ID for saved catalog tracks (e.g., "jamendo", "itunes") */
    val providerId: String? = null,
    /** Provider-specific track ID for saved catalog tracks */
    val providerTrackId: String? = null
) {
    /** Whether this song is a saved provider track that needs stream resolution */
    val isSavedProviderTrack: Boolean
        get() = providerId != null && providerTrackId != null && uri == Uri.EMPTY

    val isDownloaded: Boolean
        get() = source == SongSource.ARCLUNE_DOWNLOAD && uri != Uri.EMPTY

    val localAudioUri: String?
        get() = if (uri != Uri.EMPTY && (uri.scheme == "file" || uri.scheme == "content")) uri.toString() else null

    val localArtworkUri: String?
        get() = artworkUri?.takeIf { it.scheme == "file" }?.toString()
}
