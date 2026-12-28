package com.arclune.domain.catalog

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.domain.catalog.canonical.CatalogProvenance
import com.arclune.domain.catalog.canonical.FieldProvenance
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack

object CatalogProvenanceExtras {
    const val METADATA_PROVIDER = "metadata_provider"
    const val METADATA_TRACK_ID = "metadata_track_id"
    const val METADATA_ALBUM_ID = "metadata_album_id"
    const val METADATA_ARTIST_ID = "metadata_artist_id"
    const val PLAYBACK_PROVIDER = "playback_provider"
    const val PLAYBACK_TRACK_ID = "playback_track_id"
    const val SOURCE_TITLE_PROVIDER = "source_title_provider"
    const val SOURCE_ARTIST_PROVIDER = "source_artist_provider"
    const val SOURCE_ALBUM_PROVIDER = "source_album_provider"
    const val SOURCE_ARTWORK_PROVIDER = "source_artwork_provider"
    const val SOURCE_DURATION_PROVIDER = "source_duration_provider"
    const val COLLECTION_IDS_PROVIDER = "collection_ids_provider"
}

/**
 * Normalized catalogue identity and metadata extracted from either snake_case
 * or camelCase [DiscoveryItem.extra] keys without fabrication.
 */
data class ExtractedCatalogMetadata(
    val providerAlbumId: String? = null,
    val providerArtistId: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val releaseDate: String? = null,
    val year: Int = 0,
    val genres: List<String> = emptyList(),
    val language: String? = null
)

private val LAZY_FULL_STREAM_CANONICAL_PROVIDERS = setOf(
    "internet_archive",
    "musopen"
)

fun Map<String, String>.extractCatalogMetadata(): ExtractedCatalogMetadata {
    val providerAlbumId = (this["album_id"] ?: this["albumId"])
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val providerArtistId = (this["artist_id"] ?: this["artistId"])
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val trackNumber = (this["track_number"] ?: this["trackNumber"])
        ?.trim()
        ?.toIntOrNull()
        ?.takeIf { it > 0 }
        ?: 0
    val discNumber = (this["disc_number"] ?: this["discNumber"])
        ?.trim()
        ?.toIntOrNull()
        ?.takeIf { it > 0 }
        ?: 0
    val releaseDate = (this["release_date"] ?: this["releaseDate"])
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val year = releaseDate?.take(4)?.toIntOrNull()?.takeIf { it > 0 } ?: 0
    val genres = this["genres"]
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotBlank() }
        ?.distinctBy { it.lowercase() }
        ?.ifEmpty { null }
        ?: listOfNotNull(this["genre"]?.trim()?.takeIf { it.isNotBlank() })
    val language = this["language"]?.trim()?.takeIf { it.isNotBlank() }

    return ExtractedCatalogMetadata(
        providerAlbumId = providerAlbumId,
        providerArtistId = providerArtistId,
        trackNumber = trackNumber,
        discNumber = discNumber,
        releaseDate = releaseDate,
        year = year,
        genres = genres,
        language = language
    )
}

fun DiscoveryItem.extractCatalogMetadata(): ExtractedCatalogMetadata = extra.extractCatalogMetadata()

fun Map<String, String>.extractCatalogProvenance(
    fallbackProviderId: String? = null,
    fallbackTrackId: String? = null,
    fallbackAlbumId: String? = null,
    fallbackArtistId: String? = null
): CatalogProvenance {
    val cleanFallbackPid = fallbackProviderId?.trim()?.takeIf { it.isNotBlank() }?.let {
        ProviderFormatter.canonicalProviderId(it).ifBlank { it.lowercase() }
    }
    fun cleanPid(raw: String?): String? = raw?.trim()?.takeIf { it.isNotBlank() }?.let {
        ProviderFormatter.canonicalProviderId(it).ifBlank { it.lowercase() }
    }

    val metaPid = cleanPid(this[CatalogProvenanceExtras.METADATA_PROVIDER]) ?: cleanFallbackPid
    val metaTrackId = this[CatalogProvenanceExtras.METADATA_TRACK_ID]?.trim()?.takeIf { it.isNotBlank() }
        ?: fallbackTrackId?.trim()?.takeIf { it.isNotBlank() }
    val metaAlbumId = this[CatalogProvenanceExtras.METADATA_ALBUM_ID]?.trim()?.takeIf { it.isNotBlank() }
        ?: (this["album_id"] ?: this["albumId"])?.trim()?.takeIf { it.isNotBlank() }
        ?: fallbackAlbumId?.trim()?.takeIf { it.isNotBlank() }
    val metaArtistId = this[CatalogProvenanceExtras.METADATA_ARTIST_ID]?.trim()?.takeIf { it.isNotBlank() }
        ?: (this["artist_id"] ?: this["artistId"])?.trim()?.takeIf { it.isNotBlank() }
        ?: fallbackArtistId?.trim()?.takeIf { it.isNotBlank() }
    val playPid = cleanPid(this[CatalogProvenanceExtras.PLAYBACK_PROVIDER]) ?: cleanFallbackPid
    val playTrackId = this[CatalogProvenanceExtras.PLAYBACK_TRACK_ID]?.trim()?.takeIf { it.isNotBlank() }
        ?: fallbackTrackId?.trim()?.takeIf { it.isNotBlank() }

    val alternateSet = this["alternateProviders"]
        ?.split(",")
        ?.mapNotNull { cleanPid(it) }
        ?.toCollection(linkedSetOf())
        ?: emptySet()

    return CatalogProvenance(
        metadataProviderId = metaPid,
        metadataTrackId = metaTrackId,
        metadataAlbumId = metaAlbumId,
        metadataArtistId = metaArtistId,
        playbackProviderId = playPid,
        playbackTrackId = playTrackId,
        fieldProvenance = FieldProvenance(
            titleProviderId = cleanPid(this[CatalogProvenanceExtras.SOURCE_TITLE_PROVIDER]) ?: metaPid,
            artistProviderId = cleanPid(this[CatalogProvenanceExtras.SOURCE_ARTIST_PROVIDER]) ?: metaPid,
            albumProviderId = cleanPid(this[CatalogProvenanceExtras.SOURCE_ALBUM_PROVIDER]) ?: metaPid,
            artworkProviderId = cleanPid(this[CatalogProvenanceExtras.SOURCE_ARTWORK_PROVIDER]) ?: metaPid,
            durationProviderId = cleanPid(this[CatalogProvenanceExtras.SOURCE_DURATION_PROVIDER]) ?: playPid,
            collectionIdsProviderId = cleanPid(this[CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER]) ?: metaPid
        ),
        alternateProviders = alternateSet
    )
}

fun CatalogProvenance.toExtraMap(): Map<String, String> = buildMap {
    metadataProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_PROVIDER, it) }
    metadataTrackId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_TRACK_ID, it) }
    metadataAlbumId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_ALBUM_ID, it) }
    metadataArtistId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.METADATA_ARTIST_ID, it) }
    playbackProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.PLAYBACK_PROVIDER, it) }
    playbackTrackId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.PLAYBACK_TRACK_ID, it) }
    fieldProvenance.titleProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.SOURCE_TITLE_PROVIDER, it) }
    fieldProvenance.artistProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.SOURCE_ARTIST_PROVIDER, it) }
    fieldProvenance.albumProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.SOURCE_ALBUM_PROVIDER, it) }
    fieldProvenance.artworkProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.SOURCE_ARTWORK_PROVIDER, it) }
    fieldProvenance.durationProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.SOURCE_DURATION_PROVIDER, it) }
    fieldProvenance.collectionIdsProviderId?.takeIf { it.isNotBlank() }?.let { put(CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER, it) }
    if (alternateProviders.isNotEmpty()) {
        put("alternateProviders", alternateProviders.joinToString(","))
    }
}

/**
 * Canonical domain conversion from a search/discovery [DiscoveryItem] into a
 * [CatalogTrack], preserving provider identity and snake_case/camelCase metadata.
 * Enforces iTunes preview-only semantics so preview items never masquerade as full streams.
 */
fun DiscoveryItem.toCatalogTrack(): CatalogTrack {
    val canonicalPid = ProviderFormatter.canonicalProviderId(provider)
        .ifBlank { provider.trim().lowercase() }
    val metadata = extra.extractCatalogMetadata()

    val streamUrl = (extra["streamUri"]
        ?: extra["streamUrl"]
        ?: extra["audioUrl"]
        ?: extra["resourceUrl"])
        ?.trim()
        ?.takeIf { it.isNotBlank() }
    val capabilities = extra["capabilities"]
        ?.split(",")
        ?.map { it.trim().uppercase() }
        .orEmpty()
    val preview = previewUrl?.trim()?.takeIf { it.isNotBlank() }

    val isNeteaseRestricted = canonicalPid == "netease" &&
        extra["fee"] != null &&
        extra["fee"] != "0"
    val isAudiusDisallowed = canonicalPid == "audius" &&
        extra["isStreamable"]?.equals("false", ignoreCase = true) == true

    val availability: TrackAvailability = when {
        canonicalPid == "itunes" -> {
            if (preview != null) TrackAvailability.PreviewAvailable(preview)
            else TrackAvailability.MetadataOnly
        }
        isNeteaseRestricted || isAudiusDisallowed -> {
            if (preview != null) TrackAvailability.PreviewAvailable(preview)
            else TrackAvailability.MetadataOnly
        }
        !streamUrl.isNullOrBlank() ||
            "STREAM" in capabilities ||
            canonicalPid in LAZY_FULL_STREAM_CANONICAL_PROVIDERS -> {
            TrackAvailability.Streamable(streamResolvable = true)
        }
        preview != null -> TrackAvailability.PreviewAvailable(preview)
        else -> TrackAvailability.MetadataOnly
    }

    val downloadAllowed = canonicalPid != "itunes" &&
        !isNeteaseRestricted &&
        (canonicalPid == "ytm" ||
            extra["audioDownloadAllowed"]?.equals("true", ignoreCase = true) == true ||
            extra["isDownloadable"]?.equals("true", ignoreCase = true) == true ||
            (!streamUrl.isNullOrBlank() && canonicalPid == "jiosaavn") ||
            canonicalPid in LAZY_FULL_STREAM_CANONICAL_PROVIDERS)

    val provenance = extra.extractCatalogProvenance(
        fallbackProviderId = canonicalPid,
        fallbackTrackId = providerItemId,
        fallbackAlbumId = metadata.providerAlbumId,
        fallbackArtistId = metadata.providerArtistId
    )

    val resolvedIsrc = isrc?.trim()?.takeIf { it.isNotBlank() }
        ?: extra["isrc"]?.trim()?.takeIf { it.isNotBlank() }

    return CatalogTrack(
        providerId = canonicalPid,
        providerTrackId = providerItemId,
        title = title,
        artist = artist,
        album = album.orEmpty(),
        durationMs = TimeUtils.normalizeDurationMs(durationMs).coerceAtLeast(0L),
        artworkUrl = artworkUrl,
        trackNumber = metadata.trackNumber,
        discNumber = metadata.discNumber,
        year = metadata.year,
        genres = metadata.genres,
        language = metadata.language,
        providerAlbumId = metadata.providerAlbumId,
        providerArtistId = metadata.providerArtistId,
        availability = availability,
        downloadSupported = downloadAllowed,
        provenance = provenance,
        isrc = resolvedIsrc
    )
}

/**
 * Converts a [DiscoveryItem] into a [ProviderTrack] with canonical provider identity
 * and full catalogue metadata preserved for saving, resolving, and downloads.
 */
fun DiscoveryItem.toProviderTrack(resolvedStreamUrl: String? = null): ProviderTrack {
    val canonicalPid = ProviderFormatter.canonicalProviderId(provider)
        .ifBlank { provider.trim().lowercase() }
    val metadata = extra.extractCatalogMetadata()
    val liveStreamUrl = (resolvedStreamUrl
        ?: extra["streamUri"]
        ?: extra["streamUrl"]
        ?: extra["audioUrl"]
        ?: extra["resourceUrl"])
        ?.trim()
        ?.takeIf {
            it.isNotBlank() &&
                canonicalPid != "itunes" &&
                !it.contains("itunes.apple.com", ignoreCase = true) &&
                !it.equals(extra["itunesPreviewUrl"], ignoreCase = true)
        }
    val capabilities = extra["capabilities"]
        ?.split(",")
        ?.map { it.trim() }
        ?.filter { it.isNotBlank() }
        .orEmpty()
    val normalizedDuration = TimeUtils.normalizeDurationMs(durationMs).coerceAtLeast(0L)

    val mergedExtra = buildMap {
        putAll(extra)
        liveStreamUrl?.let {
            putIfAbsent("streamUri", it)
            putIfAbsent("streamUrl", it)
            putIfAbsent("audioUrl", it)
        }
        if (metadata.trackNumber > 0) putIfAbsent("track_number", metadata.trackNumber.toString())
        if (metadata.discNumber > 0) putIfAbsent("disc_number", metadata.discNumber.toString())
        metadata.releaseDate?.let { putIfAbsent("release_date", it) }
        metadata.language?.let { putIfAbsent("language", it) }
        metadata.providerAlbumId?.let { putIfAbsent("album_id", it) }
        metadata.providerArtistId?.let { putIfAbsent("artist_id", it) }
        if (metadata.genres.isNotEmpty()) putIfAbsent("genres", metadata.genres.joinToString(","))
        val resolvedIsrc = isrc?.trim()?.takeIf { it.isNotBlank() }
            ?: extra["isrc"]?.trim()?.takeIf { it.isNotBlank() }
        resolvedIsrc?.let { putIfAbsent("isrc", it) }
    }

    return ProviderTrack(
        providerId = canonicalPid,
        providerTrackId = providerItemId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        durationMs = normalizedDuration,
        previewUrl = previewUrl,
        genres = metadata.genres,
        releaseDate = metadata.releaseDate,
        licenseUrl = licenseUrl,
        extra = mergedExtra,
        streamUri = liveStreamUrl,
        capabilities = capabilities,
        trackNumber = metadata.trackNumber,
        discNumber = metadata.discNumber,
        language = metadata.language,
        providerAlbumId = metadata.providerAlbumId,
        providerArtistId = metadata.providerArtistId,
        isrc = isrc?.trim()?.takeIf { it.isNotBlank() }
            ?: extra["isrc"]?.trim()?.takeIf { it.isNotBlank() }
    )
}

/**
 * Converts a playable [DiscoveryItem] into a queueable [Song] while preserving canonical
 * provider identity, catalogue metadata, resolved stream URIs (never overwritten with [Uri.EMPTY]),
 * and strict iTunes preview-only semantics. Returns null for non-playable entries.
 */
fun DiscoveryItem.toPlayableSongOrNull(
    resolvedStreamUrl: String? = null,
    fullStreamIdPrefix: String = "online",
    uriParser: (String) -> Uri = Uri::parse
): Song? {
    val track = toCatalogTrack()
    val baseSong = track.toPlayableSongOrNull(uriParser) ?: return null
    if (track.availability !is TrackAvailability.Streamable) {
        return baseSong
    }

    val immediateStream = (resolvedStreamUrl
        ?: extra["streamUri"]
        ?: extra["streamUrl"]
        ?: extra["audioUrl"]
        ?: extra["resourceUrl"])
        ?.trim()
        ?.takeIf {
            it.isNotBlank() &&
                !it.contains("itunes.apple.com", ignoreCase = true) &&
                !it.equals(extra["itunesPreviewUrl"], ignoreCase = true)
        }

    val resolvedUri = if (immediateStream != null) uriParser(immediateStream) else baseSong.uri
    val canonicalPid = track.providerId
    val normalizedPrefix = fullStreamIdPrefix.trim().ifBlank { "online" }.lowercase()
    return baseSong.copy(
        id = MediaId("$normalizedPrefix:$canonicalPid:$providerItemId"),
        uri = resolvedUri
    )
}
