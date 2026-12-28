package com.arclune.domain.playback

import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.search.RecordingVariantProfile

/**
 * Metadata-locked identity of a recording selected by the user from Search,
 * Artist, Album, or Discover.
 *
 * The display metadata here acts as the source of truth across playback resolution:
 * resolved audio providers supply only the audio stream/provider track identity
 * and must never overwrite the user's selected title, artist, album, artwork, or release context.
 */
data class RecordingIdentity(
    val title: String,
    val mainArtist: String,
    val artistAliases: List<String> = emptyList(),
    val albumTitle: String? = null,
    val durationMs: Long = 0L,
    val isrc: String? = null,
    val canonicalRecordingId: String? = null,
    val metadataProviderId: String,
    val metadataTrackId: String,
    val metadataAlbumId: String? = null,
    val metadataArtistId: String? = null,
    val artworkUrl: String? = null,
    val releaseYear: Int = 0,
    val previewUrl: String? = null,
    val genres: List<String> = emptyList(),
    val language: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val requestedVariants: RecordingVariantProfile = RecordingVariantClassifier.classify(title, mainArtist, albumTitle)
) {
    val stableKey: String
        get() = "$metadataProviderId:$metadataTrackId"
}

fun DiscoveryItem.toRecordingIdentity(): RecordingIdentity {
    val canonicalPid = ProviderFormatter.canonicalProviderId(provider)
        .ifBlank { provider.trim().lowercase() }
    val (strippedTitle, featured) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(title)
    val mainCredits = RecordingVariantClassifier.splitArtistCredits(artist)
    val primaryArtist = mainCredits.firstOrNull()?.takeIf { it.isNotBlank() } ?: artist.trim()
    val aliases = (mainCredits.drop(1) + featured).distinctBy { it.lowercase() }
    val year = extra["release_date"]?.trim()?.take(4)?.toIntOrNull()
        ?: extra["year"]?.trim()?.toIntOrNull()
        ?: 0
    val genres = extra["genres"]?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }
        ?: listOfNotNull(extra["genre"]?.trim()?.takeIf { it.isNotBlank() })
    val cleanDuration = durationMs.takeIf { it > 0L } ?: 0L
    // Do not trust synthetic 30_000ms preview durations from preview-only providers as studio length bounds.
    val referenceDuration = if (canonicalPid == "itunes" && cleanDuration in 29_000L..31_000L && previewUrl != null) {
        0L
    } else {
        cleanDuration
    }
    val metaPid = extra["metadata_provider"]?.trim()?.takeIf { it.isNotBlank() }
        ?.let { ProviderFormatter.canonicalProviderId(it).ifBlank { it.lowercase() } }
        ?: canonicalPid
    val metaTrackId = extra["metadata_track_id"]?.trim()?.takeIf { it.isNotBlank() } ?: providerItemId
    val resolvedIsrc = isrc?.trim()?.takeIf { it.isNotBlank() }
        ?: extra["isrc"]?.trim()?.takeIf { it.isNotBlank() }

    return RecordingIdentity(
        title = title.trim().ifBlank { strippedTitle },
        mainArtist = artist.trim().ifBlank { primaryArtist },
        artistAliases = aliases,
        albumTitle = album?.trim()?.takeIf { it.isNotBlank() },
        durationMs = referenceDuration,
        isrc = resolvedIsrc,
        canonicalRecordingId = extra["canonical_recording_id"]?.trim()?.takeIf { it.isNotBlank() },
        metadataProviderId = metaPid,
        metadataTrackId = metaTrackId,
        metadataAlbumId = (extra["metadata_album_id"] ?: extra["album_id"] ?: extra["albumId"])?.trim()?.takeIf { it.isNotBlank() },
        metadataArtistId = (extra["metadata_artist_id"] ?: extra["artist_id"] ?: extra["artistId"])?.trim()?.takeIf { it.isNotBlank() },
        artworkUrl = artworkUrl?.trim()?.takeIf { it.isNotBlank() },
        releaseYear = year,
        previewUrl = previewUrl?.trim()?.takeIf { it.isNotBlank() },
        genres = genres,
        language = extra["language"]?.trim()?.takeIf { it.isNotBlank() },
        trackNumber = (extra["track_number"] ?: extra["trackNumber"])?.toIntOrNull() ?: 0,
        discNumber = (extra["disc_number"] ?: extra["discNumber"])?.toIntOrNull() ?: 0,
        requestedVariants = RecordingVariantClassifier.classify(title, artist, album)
    )
}

fun CatalogTrack.toRecordingIdentity(): RecordingIdentity {
    val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        .ifBlank { providerId.trim().lowercase() }
    val (_, featured) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(title)
    val mainCredits = RecordingVariantClassifier.splitArtistCredits(artist)
    val aliases = (mainCredits.drop(1) + featured).distinctBy { it.lowercase() }
    val preview = (availability as? com.arclune.domain.catalog.TrackAvailability.PreviewAvailable)?.previewUrl
    val metaPid = provenance?.metadataProviderId?.takeIf { it.isNotBlank() } ?: canonicalPid
    val metaTrackId = provenance?.metadataTrackId?.takeIf { it.isNotBlank() } ?: providerTrackId
    val cleanDuration = durationMs.takeIf { it > 0L } ?: 0L
    val referenceDuration = if (canonicalPid == "itunes" && cleanDuration in 29_000L..31_000L && preview != null) {
        0L
    } else {
        cleanDuration
    }
    return RecordingIdentity(
        title = title.trim(),
        mainArtist = artist.trim(),
        artistAliases = aliases,
        albumTitle = album.trim().takeIf { it.isNotBlank() },
        durationMs = referenceDuration,
        isrc = isrc?.trim()?.takeIf { it.isNotBlank() },
        canonicalRecordingId = null,
        metadataProviderId = metaPid,
        metadataTrackId = metaTrackId,
        metadataAlbumId = provenance?.metadataAlbumId ?: providerAlbumId,
        metadataArtistId = provenance?.metadataArtistId ?: providerArtistId,
        artworkUrl = artworkUrl?.trim()?.takeIf { it.isNotBlank() },
        releaseYear = year,
        previewUrl = preview,
        genres = genres,
        language = language,
        trackNumber = trackNumber,
        discNumber = discNumber,
        requestedVariants = RecordingVariantClassifier.classify(title, artist, album)
    )
}

fun Song.toRecordingIdentity(): RecordingIdentity {
    val metaPid = effectiveMetadataProviderId
        ?.let { ProviderFormatter.canonicalProviderId(it).ifBlank { it.lowercase() } }
        ?: "local"
    val metaTrackId = effectiveMetadataTrackId ?: id.value
    val (_, featured) = RecordingVariantClassifier.extractTitleAndFeaturedArtists(title)
    val mainCredits = RecordingVariantClassifier.splitArtistCredits(artist)
    val aliases = (mainCredits.drop(1) + featured).distinctBy { it.lowercase() }
    val cleanDuration = durationMs.takeIf { it > 0L } ?: 0L
    return RecordingIdentity(
        title = title.trim(),
        mainArtist = artist.trim(),
        artistAliases = aliases,
        albumTitle = album.trim().takeIf { it.isNotBlank() },
        durationMs = cleanDuration,
        isrc = isrc?.trim()?.takeIf { it.isNotBlank() },
        canonicalRecordingId = null,
        metadataProviderId = metaPid,
        metadataTrackId = metaTrackId,
        metadataAlbumId = effectiveMetadataAlbumId,
        metadataArtistId = effectiveMetadataArtistId,
        artworkUrl = artworkUri?.toString()?.takeIf { it.isNotBlank() },
        releaseYear = year,
        previewUrl = uri.takeIf { isPreviewOnly && it != android.net.Uri.EMPTY }?.toString(),
        genres = effectiveGenres(),
        language = language,
        trackNumber = trackNumber,
        discNumber = discNumber,
        requestedVariants = RecordingVariantClassifier.classify(title, artist, album)
    )
}
