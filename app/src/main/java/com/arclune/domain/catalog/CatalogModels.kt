package com.arclune.domain.catalog

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.canonical.CatalogProvenance
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderFormatter

/**
 * Explicit availability state for a track surfaced from remote/local catalogue metadata.
 * Kept distinct from [SongSource] so metadata-only or unavailable catalogue entries
 * are never conflated with downloaded or locally playable library tracks.
 */
sealed interface TrackAvailability {
    /** Metadata exists in a remote catalogue, but no audio playback source is authorized/exposed. */
    data object MetadataOnly : TrackAvailability

    /** Only a bounded preview clip (e.g. 30s iTunes sample) is available, not full streaming. */
    data class PreviewAvailable(val previewUrl: String) : TrackAvailability {
        init {
            require(previewUrl.isNotBlank()) { "Preview URL must not be blank" }
        }
    }

    /** Full-track playback can be streamed (either directly or lazily resolved via SongResolver). */
    data class Streamable(val streamResolvable: Boolean = true) : TrackAvailability

    /** Already matched to an audio file on the user's device via MediaStore. */
    data class LocalDevice(val uri: String) : TrackAvailability

    /** Already downloaded into Arclune-managed offline storage. */
    data class Downloaded(val localUri: String) : TrackAvailability

    /** Explicitly marked unavailable (missing stream, geo-blocked, removed, or unresolved). */
    data object Unavailable : TrackAvailability

    val isPlayable: Boolean
        get() = when (this) {
            is PreviewAvailable -> previewUrl.isNotBlank()
            is Streamable -> streamResolvable
            is LocalDevice -> uri.isNotBlank()
            is Downloaded -> localUri.isNotBlank()
            MetadataOnly, Unavailable -> false
        }

    val isFullPlayable: Boolean
        get() = when (this) {
            is Streamable -> streamResolvable
            is LocalDevice -> uri.isNotBlank()
            is Downloaded -> localUri.isNotBlank()
            is PreviewAvailable, MetadataOnly, Unavailable -> false
        }

    val isPreviewOnly: Boolean
        get() = this is PreviewAvailable
}

/**
 * Catalogue-domain representation of a track, independent of local MediaStore or Room tables.
 */
data class CatalogTrack(
    val providerId: String,
    val providerTrackId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val year: Int = 0,
    val genres: List<String> = emptyList(),
    val language: String? = null,
    val providerAlbumId: String? = null,
    val providerArtistId: String? = null,
    val availability: TrackAvailability,
    val downloadSupported: Boolean = false,
    val matchedLocalSongId: MediaId? = null,
    val provenance: CatalogProvenance? = null,
    val isrc: String? = null
) {
    val compositeId: String
        get() {
            val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
                .ifBlank { providerId.lowercase() }
            return "$canonicalPid:$providerTrackId"
        }

    val isPlayable: Boolean
        get() = availability.isPlayable

    /**
     * Converts a playable catalogue entry into a queueable [Song] while strictly refusing
     * [TrackAvailability.MetadataOnly] and [TrackAvailability.Unavailable] items.
     *
     * Full remote streams carry an `online:` [MediaId] with [Uri.EMPTY] so `SongResolver`
     * resolves them lazily and `PersistStreamedSongUseCase` treats them as transient remote tracks.
     */
    fun toPlayableSongOrNull(uriParser: (String) -> Uri = Uri::parse): Song? {
        if (!availability.isPlayable) return null

        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
            .ifBlank { providerId.trim().lowercase() }
        val cleanGenres = genres.map { it.trim() }.filter { it.isNotBlank() }
        val primaryGenre = cleanGenres.firstOrNull()
        val artUri = artworkUrl?.takeIf { it.isNotBlank() }?.let(uriParser)
        val metaPid = provenance?.metadataProviderId?.takeIf { it.isNotBlank() }
        val metaTrack = provenance?.metadataTrackId?.takeIf { it.isNotBlank() }
        val metaAlbum = provenance?.metadataAlbumId?.takeIf { it.isNotBlank() }
        val metaArtist = provenance?.metadataArtistId?.takeIf { it.isNotBlank() }

        return when (val current = availability) {
            is TrackAvailability.PreviewAvailable -> Song(
                id = MediaId("preview:$canonicalPid:$providerTrackId"),
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs.coerceAtLeast(0L),
                source = SongSource.PREVIEW,
                uri = uriParser(current.previewUrl),
                artworkUri = artUri,
                trackNumber = trackNumber,
                year = year,
                providerId = canonicalPid,
                providerTrackId = providerTrackId,
                discNumber = discNumber,
                genre = primaryGenre,
                language = language,
                providerAlbumId = providerAlbumId,
                providerArtistId = providerArtistId,
                genres = cleanGenres,
                metadataProviderId = metaPid,
                metadataTrackId = metaTrack,
                metadataAlbumId = metaAlbum,
                metadataArtistId = metaArtist,
                metadataProvenance = provenance,
                isrc = isrc
            )

            is TrackAvailability.Streamable -> Song(
                id = MediaId("online:$canonicalPid:$providerTrackId"),
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs.coerceAtLeast(0L),
                source = SongSource.ARCLUNE_DOWNLOAD,
                uri = Uri.EMPTY,
                artworkUri = artUri,
                trackNumber = trackNumber,
                year = year,
                providerId = canonicalPid,
                providerTrackId = providerTrackId,
                discNumber = discNumber,
                genre = primaryGenre,
                language = language,
                providerAlbumId = providerAlbumId,
                providerArtistId = providerArtistId,
                genres = cleanGenres,
                metadataProviderId = metaPid,
                metadataTrackId = metaTrack,
                metadataAlbumId = metaAlbum,
                metadataArtistId = metaArtist,
                metadataProvenance = provenance,
                isrc = isrc
            )

            is TrackAvailability.LocalDevice -> Song(
                id = matchedLocalSongId ?: MediaId("$canonicalPid:$providerTrackId"),
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs.coerceAtLeast(0L),
                source = SongSource.DEVICE,
                uri = uriParser(current.uri),
                artworkUri = artUri,
                trackNumber = trackNumber,
                year = year,
                providerId = canonicalPid,
                providerTrackId = providerTrackId,
                discNumber = discNumber,
                genre = primaryGenre,
                language = language,
                providerAlbumId = providerAlbumId,
                providerArtistId = providerArtistId,
                genres = cleanGenres,
                metadataProviderId = metaPid,
                metadataTrackId = metaTrack,
                metadataAlbumId = metaAlbum,
                metadataArtistId = metaArtist,
                metadataProvenance = provenance,
                isrc = isrc
            )

            is TrackAvailability.Downloaded -> Song(
                id = matchedLocalSongId ?: MediaId("download_$providerTrackId"),
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs.coerceAtLeast(0L),
                source = SongSource.ARCLUNE_DOWNLOAD,
                uri = uriParser(current.localUri),
                artworkUri = artUri,
                trackNumber = trackNumber,
                year = year,
                providerId = canonicalPid,
                providerTrackId = providerTrackId,
                discNumber = discNumber,
                genre = primaryGenre,
                language = language,
                providerAlbumId = providerAlbumId,
                providerArtistId = providerArtistId,
                genres = cleanGenres,
                metadataProviderId = metaPid,
                metadataTrackId = metaTrack,
                metadataAlbumId = metaAlbum,
                metadataArtistId = metaArtist,
                metadataProvenance = provenance,
                isrc = isrc
            )

            TrackAvailability.MetadataOnly,
            TrackAvailability.Unavailable -> null
        }
    }
}

/**
 * Catalogue-domain representation of a release/album with optional canonical provider ID.
 */
data class CatalogAlbum(
    val providerId: String,
    val providerAlbumId: String,
    val title: String,
    val artist: String,
    val providerArtistId: String? = null,
    val artworkUrl: String? = null,
    val year: Int = 0,
    val trackCount: Int = 0,
    val genres: List<String> = emptyList(),
    val releaseDate: String? = null,
    val tracks: List<CatalogTrack> = emptyList(),
    val collectionType: String? = null,
    val tracksNextCursor: CatalogCursor? = null
)

/**
 * Catalogue-domain representation of an artist with optional albums and tracks.
 */
data class CatalogArtist(
    val providerId: String,
    val providerArtistId: String,
    val name: String,
    val artworkUrl: String? = null,
    val genres: List<String> = emptyList(),
    val albums: List<CatalogAlbum> = emptyList(),
    val topTracks: List<CatalogTrack> = emptyList(),
    val bio: String? = null,
    val isVerified: Boolean = false
)
