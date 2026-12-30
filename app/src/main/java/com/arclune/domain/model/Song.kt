package com.arclune.domain.model

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.canonical.CatalogProvenance
import com.arclune.domain.provider.ProviderFormatter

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
    val providerTrackId: String? = null,
    /** Optional Album Artist tag from MediaStore (API 30+), falling back to [artist] when null */
    val albumArtist: String? = null,
    val discNumber: Int = 0,
    val genre: String? = null,
    val language: String? = null,
    val providerAlbumId: String? = null,
    val providerArtistId: String? = null,
    val genres: List<String> = emptyList(),
    /** Optional canonical metadata provenance kept distinct from playback provider identity */
    val metadataProviderId: String? = null,
    val metadataTrackId: String? = null,
    val metadataAlbumId: String? = null,
    val metadataArtistId: String? = null,
    val metadataProvenance: CatalogProvenance? = null,
    val isrc: String? = null
) {
    val effectiveMetadataProviderId: String?
        get() = metadataProviderId?.takeIf { it.isNotBlank() }
            ?: metadataProvenance?.metadataProviderId?.takeIf { it.isNotBlank() }
            ?: providerId?.takeIf { it.isNotBlank() }

    val effectiveMetadataTrackId: String?
        get() = metadataTrackId?.takeIf { it.isNotBlank() }
            ?: metadataProvenance?.metadataTrackId?.takeIf { it.isNotBlank() }
            ?: providerTrackId?.takeIf { it.isNotBlank() }

    val effectiveMetadataAlbumId: String?
        get() = metadataAlbumId?.takeIf { it.isNotBlank() }
            ?: metadataProvenance?.metadataAlbumId?.takeIf { it.isNotBlank() }
            ?: providerAlbumId?.takeIf { it.isNotBlank() }

    val effectiveMetadataArtistId: String?
        get() = metadataArtistId?.takeIf { it.isNotBlank() }
            ?: metadataProvenance?.metadataArtistId?.takeIf { it.isNotBlank() }
            ?: providerArtistId?.takeIf { it.isNotBlank() }
    /**
     * Returns all non-blank normalized genres associated with this song, preserving
     * primary [genre] and any secondary [genres] without fabrication.
     */
    fun effectiveGenres(): List<String> {
        val rawValues = buildList {
            if (genres.isNotEmpty()) addAll(genres)
            if (!genre.isNullOrBlank()) add(genre)
        }
        if (rawValues.isEmpty()) return emptyList()
        val seen = linkedSetOf<String>()
        val result = mutableListOf<String>()
        for (raw in rawValues) {
            for (token in raw.split(',', ';', '/', '|')) {
                val cleaned = token.trim()
                if (cleaned.isNotEmpty() && seen.add(cleaned.lowercase())) {
                    result.add(cleaned)
                }
            }
        }
        return result
    }
    /** Whether this song is a saved provider track that needs stream resolution */
    val isSavedProviderTrack: Boolean
        get() = !providerId.isNullOrBlank() && !providerTrackId.isNullOrBlank() && uri == Uri.EMPTY

    val isPreviewOnly: Boolean
        get() = source == SongSource.PREVIEW || id.value.startsWith("preview:", ignoreCase = true)

    /**
     * Whether this song represents a transient remote catalogue/search track (`online:` or `full:`)
     * rather than a library entry (`DEVICE`, `saved_`, `download_`) or a preview snippet.
     * Supports lazy stream resolution where [uri] is initially [Uri.EMPTY].
     */
    val isTransientRemote: Boolean
        get() {
            if (isPreviewOnly || source == SongSource.DEVICE) return false
            if (providerId.isNullOrBlank() || providerTrackId.isNullOrBlank()) return false
            val rawId = id.value
            return rawId.startsWith("online:", ignoreCase = true) ||
                rawId.startsWith("full:", ignoreCase = true)
        }

    val isDownloaded: Boolean
        get() = source == SongSource.ARCLUNE_DOWNLOAD &&
            uri != Uri.EMPTY &&
            (uri.scheme.equals("file", ignoreCase = true) ||
                uri.scheme.equals("content", ignoreCase = true))

    val localAudioUri: String?
        get() = if (uri != Uri.EMPTY && (uri.scheme == "file" || uri.scheme == "content")) uri.toString() else null

    val localArtworkUri: String?
        get() = artworkUri?.takeIf { it.scheme == "file" }?.toString()

    /**
     * Checks whether this song matches any ID in [favoriteSongIds], including canonical
     * `provider:trackId`, `full:`, `online:`, `preview:`, and `providerTrackId` equivalents.
     */
    fun matchesFavoriteIds(favoriteSongIds: Set<MediaId>): Boolean {
        if (id in favoriteSongIds) return true
        val pid = providerId?.takeIf { it.isNotBlank() } ?: return false
        val ptid = providerTrackId?.takeIf { it.isNotBlank() } ?: return false
        val providerCandidates = ProviderFormatter.providerIdAliases(pid)
            .ifEmpty { listOf(pid) }
        return favoriteSongIds.any { fav ->
            val raw = fav.value
            raw.equals(ptid, ignoreCase = true) ||
                providerCandidates.any { alias ->
                    val composite = "$alias:$ptid"
                    raw.equals(composite, ignoreCase = true) ||
                        raw.equals("full:$composite", ignoreCase = true) ||
                        raw.equals("online:$composite", ignoreCase = true) ||
                        raw.equals("preview:$composite", ignoreCase = true)
                }
        }
    }
}
