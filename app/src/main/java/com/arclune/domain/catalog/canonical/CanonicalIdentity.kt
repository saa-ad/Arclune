package com.arclune.domain.catalog.canonical

import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter

/**
 * Strongly typed canonical identifier for an Artist entity.
 * Must carry a canonical namespace prefix rather than a raw provider ID.
 */
@JvmInline
value class CanonicalArtistId(val value: String) {
    init {
        require(value.isNotBlank()) { "CanonicalArtistId cannot be blank" }
        require(!looksLikeRawProviderComposite(value)) {
            "CanonicalArtistId must not be derived solely from a provider composite ID: $value"
        }
    }

    override fun toString(): String = value
}

/**
 * Strongly typed canonical identifier for a Release (album, single, EP, edition) entity.
 * Must carry a canonical namespace prefix rather than a raw provider ID.
 */
@JvmInline
value class CanonicalReleaseId(val value: String) {
    init {
        require(value.isNotBlank()) { "CanonicalReleaseId cannot be blank" }
        require(!looksLikeRawProviderComposite(value)) {
            "CanonicalReleaseId must not be derived solely from a provider composite ID: $value"
        }
    }

    override fun toString(): String = value
}

/**
 * Strongly typed canonical identifier for a Recording entity.
 * Must carry a canonical namespace prefix rather than a raw provider ID.
 */
@JvmInline
value class CanonicalRecordingId(val value: String) {
    init {
        require(value.isNotBlank()) { "CanonicalRecordingId cannot be blank" }
        require(!looksLikeRawProviderComposite(value)) {
            "CanonicalRecordingId must not be derived solely from a provider composite ID: $value"
        }
    }

    override fun toString(): String = value
}

private fun looksLikeRawProviderComposite(raw: String): Boolean {
    val trimmed = raw.trim()
    val colonIdx = trimmed.indexOf(':')
    if (colonIdx <= 0) return false
    val prefix = trimmed.substring(0, colonIdx).lowercase()
    return prefix !in CANONICAL_ALLOWED_PREFIXES &&
        ProviderFormatter.canonicalProviderId(prefix).isNotBlank() &&
        prefix in KNOWN_RAW_PROVIDER_PREFIXES
}

private val CANONICAL_ALLOWED_PREFIXES = setOf("canon_artist", "canon_release", "canon_recording")
private val KNOWN_RAW_PROVIDER_PREFIXES = setOf(
    "itunes",
    "apple",
    "apple_music",
    "audius",
    "jamendo",
    "internet_archive",
    "archive",
    "archiveorg",
    "musopen",
    "jiosaavn",
    "netease",
    "kugou",
    "ccmixter",
    "openverse",
    "mp3pm",
    "arclune_cat"
)

enum class CatalogEntityKind {
    ARTIST,
    RELEASE,
    RECORDING
}

enum class ProviderRole {
    METADATA,
    PLAYBACK,
    METADATA_AND_PLAYBACK
}

/**
 * External or provider-scoped source reference attached to a catalogue entity.
 * Retained without overwriting canonical identity or mixing metadata vs playback roles.
 */
data class ProviderReference(
    val providerId: String,
    val providerEntityId: String,
    val entityKind: CatalogEntityKind,
    val role: ProviderRole = ProviderRole.METADATA,
    val sourceLabel: String? = null
) {
    val canonicalProviderId: String
        get() = ProviderFormatter.canonicalProviderId(providerId)
            .ifBlank { providerId.trim().lowercase() }

    val isValid: Boolean
        get() = canonicalProviderId.isNotBlank() && providerEntityId.isNotBlank()
}

/**
 * Explicit representation of how much identity confidence exists for a catalogue entity.
 * Phase A never fabricates [CONFIRMED] cross-provider canonical IDs for isolated provider hits.
 */
enum class IdentityCertainty {
    /** Explicitly established multi-signal or curated canonical identity. */
    CONFIRMED,

    /** Deterministic on-device/library identity (existing SHA-16 or persisted Room scope). */
    LOCAL_DERIVED,

    /** Anchored only to provider-specific IDs; cross-provider matching deferred to Phase G. */
    PROVIDER_SCOPED,

    /** Insufficient, placeholder, or conflicting metadata; do not match or guess. */
    UNRESOLVED
}

enum class ReleaseType {
    ALBUM,
    SINGLE,
    EP,
    COMPILATION,
    UNKNOWN
}

data class ReleaseEdition(
    val releaseType: ReleaseType = ReleaseType.UNKNOWN,
    val editionTag: String? = null,
    val isAlternateEdition: Boolean = false
)

/**
 * Field-level provenance tracking which provider supplied each displayed field.
 */
data class FieldProvenance(
    val titleProviderId: String? = null,
    val artistProviderId: String? = null,
    val albumProviderId: String? = null,
    val artworkProviderId: String? = null,
    val durationProviderId: String? = null,
    val collectionIdsProviderId: String? = null
)

/**
 * Separates catalogue metadata provenance from playback-stream provenance.
 */
data class CatalogProvenance(
    val metadataProviderId: String? = null,
    val metadataTrackId: String? = null,
    val metadataAlbumId: String? = null,
    val metadataArtistId: String? = null,
    val playbackProviderId: String? = null,
    val playbackTrackId: String? = null,
    val fieldProvenance: FieldProvenance = FieldProvenance(),
    val alternateProviders: Set<String> = emptySet()
)

data class CanonicalArtist(
    val id: CanonicalArtistId? = null,
    val displayName: String,
    val certainty: IdentityCertainty,
    val localArtistId: MediaId? = null,
    val providerReferences: List<ProviderReference> = emptyList(),
    val genres: List<String> = emptyList(),
    val artworkUrl: String? = null
) {
    val hasEstablishedCanonicalId: Boolean
        get() = id != null && certainty == IdentityCertainty.CONFIRMED
}

data class CanonicalRelease(
    val id: CanonicalReleaseId? = null,
    val title: String,
    val ownerArtistName: String,
    val certainty: IdentityCertainty,
    val edition: ReleaseEdition = ReleaseEdition(),
    val year: Int = 0,
    val releaseDate: String? = null,
    val trackCount: Int = 0,
    val localAlbumId: MediaId? = null,
    val primaryArtistId: CanonicalArtistId? = null,
    val providerReferences: List<ProviderReference> = emptyList(),
    val genres: List<String> = emptyList(),
    val artworkUrl: String? = null
) {
    val hasEstablishedCanonicalId: Boolean
        get() = id != null && certainty == IdentityCertainty.CONFIRMED
}

data class CanonicalRecording(
    val id: CanonicalRecordingId? = null,
    val title: String,
    val artistName: String,
    val releaseTitle: String? = null,
    val durationMs: Long = 0L,
    val certainty: IdentityCertainty,
    val localSongId: MediaId? = null,
    val releaseId: CanonicalReleaseId? = null,
    val artistId: CanonicalArtistId? = null,
    val provenance: CatalogProvenance? = null,
    val metadataReferences: List<ProviderReference> = emptyList(),
    val playbackReferences: List<ProviderReference> = emptyList()
) {
    val hasEstablishedCanonicalId: Boolean
        get() = id != null && certainty == IdentityCertainty.CONFIRMED
}

object CatalogCanonicalFactory {

    private val PLACEHOLDER_NAMES = setOf(
        "",
        "<unknown>",
        "unknown",
        "unknown artist",
        "unknown album",
        "various artists",
        "va"
    )

    private val EDITION_KEYWORDS: List<Pair<Regex, String>> = listOf(
        Regex("""(?i)\bdeluxe(?:\s+edition|\s+version)?\b""") to "Deluxe",
        Regex("""(?i)\bexpanded(?:\s+edition)?\b""") to "Expanded",
        Regex("""(?i)\bremaster(?:ed)?(?:\s+\d{4})?\b""") to "Remastered",
        Regex("""(?i)\blive(?:\s+at|\s+in|\s+from|\s+album|\s+edition)?\b""") to "Live",
        Regex("""(?i)\bacoustic(?:\s+edition|\s+version)?\b""") to "Acoustic",
        Regex("""(?i)\banniversary(?:\s+edition)?\b""") to "Anniversary",
        Regex("""(?i)\bcollector'?s(?:\s+edition)?\b""") to "Collector's",
        Regex("""(?i)\binstrumental\b""") to "Instrumental"
    )

    fun isPlaceholderName(raw: String?): Boolean {
        val cleaned = raw?.trim()?.replace(Regex("\\s+"), " ")?.lowercase().orEmpty()
        return cleaned in PLACEHOLDER_NAMES
    }

    fun classifyReleaseEdition(title: String?, collectionType: String?): ReleaseEdition {
        val cleanType = collectionType?.trim()?.lowercase().orEmpty()
        val rawTitle = title.orEmpty()
        val releaseType = when {
            "compilation" in cleanType || "greatest hits" in rawTitle.lowercase() -> ReleaseType.COMPILATION
            "single" in cleanType -> ReleaseType.SINGLE
            "ep" == cleanType || Regex("""(?i)\bep\b""").containsMatchIn(cleanType) -> ReleaseType.EP
            "album" in cleanType -> ReleaseType.ALBUM
            else -> ReleaseType.UNKNOWN
        }
        val matchedEdition = EDITION_KEYWORDS.firstOrNull { (regex, _) ->
            regex.containsMatchIn(rawTitle)
        }?.second
        return ReleaseEdition(
            releaseType = releaseType,
            editionTag = matchedEdition,
            isAlternateEdition = matchedEdition != null
        )
    }

    fun artistFromLocal(
        artist: Artist,
        providerReferences: List<ProviderReference> = emptyList()
    ): CanonicalArtist {
        val unresolved = isPlaceholderName(artist.name)
        return CanonicalArtist(
            id = null,
            displayName = artist.name,
            certainty = if (unresolved) IdentityCertainty.UNRESOLVED else IdentityCertainty.LOCAL_DERIVED,
            localArtistId = artist.id,
            providerReferences = providerReferences.filter { it.isValid && it.entityKind == CatalogEntityKind.ARTIST }
        )
    }

    fun artistFromCatalog(
        artist: CatalogArtist,
        localArtistId: MediaId? = null
    ): CanonicalArtist {
        val ref = ProviderReference(
            providerId = artist.providerId,
            providerEntityId = artist.providerArtistId,
            entityKind = CatalogEntityKind.ARTIST,
            role = ProviderRole.METADATA_AND_PLAYBACK,
            sourceLabel = ProviderFormatter.format(artist.providerId)
        )
        val certainty = when {
            isPlaceholderName(artist.name) && !ref.isValid -> IdentityCertainty.UNRESOLVED
            ref.isValid -> IdentityCertainty.PROVIDER_SCOPED
            localArtistId != null -> IdentityCertainty.LOCAL_DERIVED
            else -> IdentityCertainty.UNRESOLVED
        }
        return CanonicalArtist(
            id = null,
            displayName = artist.name,
            certainty = certainty,
            localArtistId = localArtistId,
            providerReferences = listOfNotNull(ref.takeIf { it.isValid }),
            genres = artist.genres,
            artworkUrl = artist.artworkUrl
        )
    }

    fun releaseFromLocal(
        album: Album,
        providerReferences: List<ProviderReference> = emptyList()
    ): CanonicalRelease {
        val unresolved = isPlaceholderName(album.title)
        return CanonicalRelease(
            id = null,
            title = album.title,
            ownerArtistName = album.artist,
            certainty = if (unresolved) IdentityCertainty.UNRESOLVED else IdentityCertainty.LOCAL_DERIVED,
            edition = classifyReleaseEdition(album.title, collectionType = null),
            year = album.year,
            trackCount = album.songCount,
            localAlbumId = album.id,
            providerReferences = providerReferences.filter { it.isValid && it.entityKind == CatalogEntityKind.RELEASE },
            artworkUrl = album.artworkUri?.toString()
        )
    }

    fun releaseFromCatalog(
        album: CatalogAlbum,
        localAlbumId: MediaId? = null
    ): CanonicalRelease {
        val releaseRef = ProviderReference(
            providerId = album.providerId,
            providerEntityId = album.providerAlbumId,
            entityKind = CatalogEntityKind.RELEASE,
            role = ProviderRole.METADATA,
            sourceLabel = ProviderFormatter.format(album.providerId)
        )
        val artistRef = album.providerArtistId?.takeIf { it.isNotBlank() }?.let { artId ->
            ProviderReference(
                providerId = album.providerId,
                providerEntityId = artId,
                entityKind = CatalogEntityKind.ARTIST,
                role = ProviderRole.METADATA,
                sourceLabel = ProviderFormatter.format(album.providerId)
            )
        }
        val refs = listOfNotNull(
            releaseRef.takeIf { it.isValid },
            artistRef?.takeIf { it.isValid }
        )
        val certainty = when {
            isPlaceholderName(album.title) && refs.none { it.entityKind == CatalogEntityKind.RELEASE } ->
                IdentityCertainty.UNRESOLVED
            releaseRef.isValid -> IdentityCertainty.PROVIDER_SCOPED
            localAlbumId != null -> IdentityCertainty.LOCAL_DERIVED
            else -> IdentityCertainty.UNRESOLVED
        }
        return CanonicalRelease(
            id = null,
            title = album.title,
            ownerArtistName = album.artist,
            certainty = certainty,
            edition = classifyReleaseEdition(album.title, album.collectionType),
            year = album.year,
            releaseDate = album.releaseDate,
            trackCount = album.trackCount,
            localAlbumId = localAlbumId,
            providerReferences = refs,
            genres = album.genres,
            artworkUrl = album.artworkUrl
        )
    }

    fun recordingFromCatalogTrack(track: CatalogTrack, localSongId: MediaId? = null): CanonicalRecording {
        val metaPid = track.provenance?.metadataProviderId ?: track.providerId
        val metaTrackId = track.provenance?.metadataTrackId ?: track.providerTrackId
        val playPid = track.provenance?.playbackProviderId ?: track.providerId
        val playTrackId = track.provenance?.playbackTrackId ?: track.providerTrackId

        val metaRefs = buildList {
            if (metaPid.isNotBlank() && metaTrackId.isNotBlank()) {
                add(ProviderReference(metaPid, metaTrackId, CatalogEntityKind.RECORDING, ProviderRole.METADATA))
            }
            val metaAlbId = track.provenance?.metadataAlbumId ?: track.providerAlbumId
            if (!metaAlbId.isNullOrBlank() && metaPid.isNotBlank()) {
                add(ProviderReference(metaPid, metaAlbId, CatalogEntityKind.RELEASE, ProviderRole.METADATA))
            }
            val metaArtId = track.provenance?.metadataArtistId ?: track.providerArtistId
            if (!metaArtId.isNullOrBlank() && metaPid.isNotBlank()) {
                add(ProviderReference(metaPid, metaArtId, CatalogEntityKind.ARTIST, ProviderRole.METADATA))
            }
        }
        val playRefs = listOfNotNull(
            if (playPid.isNotBlank() && playTrackId.isNotBlank()) {
                ProviderReference(playPid, playTrackId, CatalogEntityKind.RECORDING, ProviderRole.PLAYBACK)
            } else null
        )
        val certainty = when {
            track.title.isBlank() -> IdentityCertainty.UNRESOLVED
            localSongId != null -> IdentityCertainty.LOCAL_DERIVED
            metaRefs.isNotEmpty() || playRefs.isNotEmpty() -> IdentityCertainty.PROVIDER_SCOPED
            else -> IdentityCertainty.UNRESOLVED
        }
        return CanonicalRecording(
            id = null,
            title = track.title,
            artistName = track.artist,
            releaseTitle = track.album.takeIf { it.isNotBlank() },
            durationMs = track.durationMs,
            certainty = certainty,
            localSongId = localSongId,
            provenance = track.provenance,
            metadataReferences = metaRefs,
            playbackReferences = playRefs
        )
    }

    fun recordingFromSong(song: Song): CanonicalRecording {
        val metaPid = song.effectiveMetadataProviderId
        val metaTrackId = song.metadataTrackId ?: song.providerTrackId
        val metaRefs = buildList {
            if (!metaPid.isNullOrBlank() && !metaTrackId.isNullOrBlank()) {
                add(ProviderReference(metaPid, metaTrackId, CatalogEntityKind.RECORDING, ProviderRole.METADATA))
            }
            val metaAlbId = song.effectiveMetadataAlbumId
            if (!metaPid.isNullOrBlank() && !metaAlbId.isNullOrBlank()) {
                add(ProviderReference(metaPid, metaAlbId, CatalogEntityKind.RELEASE, ProviderRole.METADATA))
            }
            val metaArtId = song.effectiveMetadataArtistId
            if (!metaPid.isNullOrBlank() && !metaArtId.isNullOrBlank()) {
                add(ProviderReference(metaPid, metaArtId, CatalogEntityKind.ARTIST, ProviderRole.METADATA))
            }
        }
        val playRefs = listOfNotNull(
            if (!song.providerId.isNullOrBlank() && !song.providerTrackId.isNullOrBlank()) {
                ProviderReference(song.providerId, song.providerTrackId, CatalogEntityKind.RECORDING, ProviderRole.PLAYBACK)
            } else null
        )
        val certainty = when {
            song.title.isBlank() -> IdentityCertainty.UNRESOLVED
            !song.isTransientRemote && !song.isPreviewOnly -> IdentityCertainty.LOCAL_DERIVED
            metaRefs.isNotEmpty() || playRefs.isNotEmpty() -> IdentityCertainty.PROVIDER_SCOPED
            else -> IdentityCertainty.UNRESOLVED
        }
        return CanonicalRecording(
            id = null,
            title = song.title,
            artistName = song.artist,
            releaseTitle = song.album.takeIf { it.isNotBlank() },
            durationMs = song.durationMs,
            certainty = certainty,
            localSongId = song.id.takeUnless { song.isTransientRemote || song.isPreviewOnly },
            provenance = song.metadataProvenance,
            metadataReferences = metaRefs,
            playbackReferences = playRefs
        )
    }
}
