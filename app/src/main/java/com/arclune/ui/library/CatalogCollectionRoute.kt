package com.arclune.ui.library

import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogProvenanceExtras
import com.arclune.domain.catalog.canonical.CanonicalArtist
import com.arclune.domain.catalog.canonical.CanonicalArtistId
import com.arclune.domain.catalog.canonical.CanonicalRelease
import com.arclune.domain.catalog.canonical.CanonicalReleaseId
import com.arclune.domain.catalog.canonical.CatalogEntityKind
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.ProviderFormatter
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.util.Base64

/**
 * Decoded navigation target for Album Detail or Artist Detail routes.
 *
 * Remote catalogue tokens (`arclune_cat:`) and canonical tokens (`arclune_canon:`)
 * never fall back to [Local] on parse error.
 */
sealed interface CatalogCollectionTarget {
    data object Blank : CatalogCollectionTarget
    data class Local(val localId: String) : CatalogCollectionTarget
    data class RemoteAlbum(val providerId: String, val providerAlbumId: String) : CatalogCollectionTarget
    data class RemoteArtist(val providerId: String, val providerArtistId: String) : CatalogCollectionTarget
    data class CanonicalAlbum(
        val canonicalId: CanonicalReleaseId?,
        val localId: String?,
        val providerId: String?,
        val providerAlbumId: String?
    ) : CatalogCollectionTarget
    data class CanonicalArtist(
        val canonicalId: CanonicalArtistId?,
        val localId: String?,
        val providerId: String?,
        val providerArtistId: String?
    ) : CatalogCollectionTarget
    data class Invalid(val raw: String, val reason: String) : CatalogCollectionTarget
}

fun CatalogCollectionTarget.remoteAlbumPairOrNull(): Pair<String, String>? = when (this) {
    is CatalogCollectionTarget.RemoteAlbum -> providerId to providerAlbumId
    is CatalogCollectionTarget.CanonicalAlbum ->
        if (!providerId.isNullOrBlank() && !providerAlbumId.isNullOrBlank()) {
            providerId to providerAlbumId
        } else {
            null
        }
    else -> null
}

fun CatalogCollectionTarget.remoteArtistPairOrNull(): Pair<String, String>? = when (this) {
    is CatalogCollectionTarget.RemoteArtist -> providerId to providerArtistId
    is CatalogCollectionTarget.CanonicalArtist ->
        if (!providerId.isNullOrBlank() && !providerArtistId.isNullOrBlank()) {
            providerId to providerArtistId
        } else {
            null
        }
    else -> null
}

/**
 * Safe, reversible route codec for remote provider albums and artists as well as
 * canonical multi-reference collection tokens while keeping existing local
 * MediaStore / SHA-16 album/artist IDs and `arclune_cat:` tokens backwards compatible.
 */
object CatalogCollectionRoute {

    private const val REMOTE_PREFIX = "arclune_cat:"
    private const val BARE_REMOTE_TOKEN = "arclune_cat"
    private const val CANON_PREFIX = "arclune_canon:"
    private const val BARE_CANON_TOKEN = "arclune_canon"
    private const val KIND_ALBUM = "album"
    private const val KIND_ARTIST = "artist"
    private const val PAYLOAD_SEPARATOR = '.'
    private const val ABSENT_SEGMENT = "~"

    private val KNOWN_ALBUM_DETAIL_PROVIDERS = setOf(
        "itunes",
        "audius",
        "musopen",
        "ytm"
    )

    private val KNOWN_ARTIST_DETAIL_PROVIDERS = setOf(
        "itunes",
        "audius",
        "ytm"
    )

    private val encoder: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
    private val decoder: Base64.Decoder = Base64.getUrlDecoder()

    fun isKnownAlbumDetailSupported(providerId: String?): Boolean {
        val canonical = ProviderFormatter.canonicalProviderId(providerId)
        return canonical.isNotEmpty() && canonical in KNOWN_ALBUM_DETAIL_PROVIDERS
    }

    fun isKnownArtistDetailSupported(providerId: String?): Boolean {
        val canonical = ProviderFormatter.canonicalProviderId(providerId)
        return canonical.isNotEmpty() && canonical in KNOWN_ARTIST_DETAIL_PROVIDERS
    }

    fun isRemoteToken(rawId: String?): Boolean {
        val trimmed = rawId?.trim().orEmpty()
        return trimmed.equals(BARE_REMOTE_TOKEN, ignoreCase = true) ||
            trimmed.startsWith(REMOTE_PREFIX, ignoreCase = true)
    }

    fun isCanonicalToken(rawId: String?): Boolean {
        val trimmed = rawId?.trim().orEmpty()
        return trimmed.equals(BARE_CANON_TOKEN, ignoreCase = true) ||
            trimmed.startsWith(CANON_PREFIX, ignoreCase = true)
    }

    fun canonicalAlbumRouteIdOrNull(
        release: CanonicalRelease,
        isSupported: (String) -> Boolean = ::isKnownAlbumDetailSupported
    ): String? {
        val remoteRef = release.providerReferences.firstOrNull { ref ->
            ref.entityKind == CatalogEntityKind.RELEASE &&
                ref.isValid &&
                isSupported(ref.canonicalProviderId)
        }
        return canonicalAlbumRouteIdOrNull(
            canonicalId = release.id,
            localId = release.localAlbumId?.value,
            providerId = remoteRef?.canonicalProviderId,
            providerAlbumId = remoteRef?.providerEntityId,
            isSupported = isSupported
        )
    }

    fun canonicalAlbumRouteIdOrNull(
        canonicalId: CanonicalReleaseId? = null,
        localId: String? = null,
        providerId: String? = null,
        providerAlbumId: String? = null,
        isSupported: (String) -> Boolean = ::isKnownAlbumDetailSupported
    ): String? {
        val cleanLocal = localId?.trim()?.takeIf { it.isNotBlank() && !isRemoteToken(it) && !isCanonicalToken(it) }
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId).takeIf { it.isNotBlank() }
        val cleanRemoteId = providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
        val validRemote = canonicalPid != null && cleanRemoteId != null && isSupported(canonicalPid)
        if (cleanLocal == null && !validRemote) return null
        return encodeCanonical(
            kind = KIND_ALBUM,
            canonicalId = canonicalId?.value,
            localId = cleanLocal,
            providerId = if (validRemote) canonicalPid else null,
            providerEntityId = if (validRemote) cleanRemoteId else null
        )
    }

    fun canonicalArtistRouteIdOrNull(
        artist: CanonicalArtist,
        isSupported: (String) -> Boolean = ::isKnownArtistDetailSupported
    ): String? {
        val remoteRef = artist.providerReferences.firstOrNull { ref ->
            ref.entityKind == CatalogEntityKind.ARTIST &&
                ref.isValid &&
                isSupported(ref.canonicalProviderId)
        }
        return canonicalArtistRouteIdOrNull(
            canonicalId = artist.id,
            localId = artist.localArtistId?.value,
            providerId = remoteRef?.canonicalProviderId,
            providerArtistId = remoteRef?.providerEntityId,
            isSupported = isSupported
        )
    }

    fun canonicalArtistRouteIdOrNull(
        canonicalId: CanonicalArtistId? = null,
        localId: String? = null,
        providerId: String? = null,
        providerArtistId: String? = null,
        isSupported: (String) -> Boolean = ::isKnownArtistDetailSupported
    ): String? {
        val cleanLocal = localId?.trim()?.takeIf { it.isNotBlank() && !isRemoteToken(it) && !isCanonicalToken(it) }
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId).takeIf { it.isNotBlank() }
        val cleanRemoteId = providerArtistId?.trim()?.takeIf { it.isNotBlank() }
        val validRemote = canonicalPid != null && cleanRemoteId != null && isSupported(canonicalPid)
        if (cleanLocal == null && !validRemote) return null
        return encodeCanonical(
            kind = KIND_ARTIST,
            canonicalId = canonicalId?.value,
            localId = cleanLocal,
            providerId = if (validRemote) canonicalPid else null,
            providerEntityId = if (validRemote) cleanRemoteId else null
        )
    }

    /**
     * Resolves an Album detail route ID from a merged/unmerged [DiscoveryItem],
     * preferring preserved metadata provenance (`collection_ids_provider` / `metadata_provider`
     * + `metadata_album_id`) over playback provider.
     */
    fun resolveAlbumRouteForDiscoveryItem(
        item: DiscoveryItem,
        isSupported: (String) -> Boolean = ::isKnownAlbumDetailSupported
    ): String? {
        val provenanceAlbumId = item.extra[CatalogProvenanceExtras.METADATA_ALBUM_ID]
            ?.trim()?.takeIf { it.isNotBlank() }
        val provenancePid = item.extra[CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: item.extra[CatalogProvenanceExtras.METADATA_PROVIDER]?.trim()?.takeIf { it.isNotBlank() }
        val fromProvenance = if (!provenancePid.isNullOrBlank() && !provenanceAlbumId.isNullOrBlank()) {
            albumRouteIdOrNull(provenancePid, provenanceAlbumId, isSupported)
        } else null
        if (fromProvenance != null) return fromProvenance

        val directAlbumId = (item.extra["album_id"] ?: item.extra["albumId"])
            ?.trim()?.takeIf { it.isNotBlank() }
        return albumRouteIdOrNull(item.provider, directAlbumId, isSupported)
    }

    /**
     * Resolves an Artist detail route ID from a merged/unmerged [DiscoveryItem],
     * preferring preserved metadata provenance over playback provider.
     */
    fun resolveArtistRouteForDiscoveryItem(
        item: DiscoveryItem,
        isSupported: (String) -> Boolean = ::isKnownArtistDetailSupported
    ): String? {
        val provenanceArtistId = item.extra[CatalogProvenanceExtras.METADATA_ARTIST_ID]
            ?.trim()?.takeIf { it.isNotBlank() }
        val provenancePid = item.extra[CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER]
            ?.trim()?.takeIf { it.isNotBlank() }
            ?: item.extra[CatalogProvenanceExtras.METADATA_PROVIDER]?.trim()?.takeIf { it.isNotBlank() }
        val fromProvenance = if (!provenancePid.isNullOrBlank() && !provenanceArtistId.isNullOrBlank()) {
            artistRouteIdOrNull(provenancePid, provenanceArtistId, isSupported)
        } else null
        if (fromProvenance != null) return fromProvenance

        val directArtistId = (item.extra["artist_id"] ?: item.extra["artistId"])
            ?.trim()?.takeIf { it.isNotBlank() }
        return artistRouteIdOrNull(item.provider, directArtistId, isSupported)
    }

    fun albumRouteIdOrNull(
        album: CatalogAlbum,
        isSupported: (String) -> Boolean = ::isKnownAlbumDetailSupported
    ): String? = albumRouteIdOrNull(
        providerId = album.providerId,
        providerAlbumId = album.providerAlbumId,
        isSupported = isSupported
    )

    fun albumRouteIdOrNull(
        providerId: String?,
        providerAlbumId: String?,
        isSupported: (String) -> Boolean = ::isKnownAlbumDetailSupported
    ): String? {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val cleanAlbumId = providerAlbumId?.trim().orEmpty()
        if (canonicalPid.isEmpty() || cleanAlbumId.isEmpty() || !isSupported(canonicalPid)) {
            return null
        }
        return encode(KIND_ALBUM, canonicalPid, cleanAlbumId)
    }

    fun artistRouteIdOrNull(
        artist: CatalogArtist,
        isSupported: (String) -> Boolean = ::isKnownArtistDetailSupported
    ): String? = artistRouteIdOrNull(
        providerId = artist.providerId,
        providerArtistId = artist.providerArtistId,
        isSupported = isSupported
    )

    fun artistRouteIdOrNull(
        providerId: String?,
        providerArtistId: String?,
        isSupported: (String) -> Boolean = ::isKnownArtistDetailSupported
    ): String? {
        val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        val cleanArtistId = providerArtistId?.trim().orEmpty()
        if (canonicalPid.isEmpty() || cleanArtistId.isEmpty() || !isSupported(canonicalPid)) {
            return null
        }
        return encode(KIND_ARTIST, canonicalPid, cleanArtistId)
    }

    fun parseAlbumTarget(
        rawId: String?,
        isSupported: (String) -> Boolean = ::isKnownAlbumDetailSupported
    ): CatalogCollectionTarget = parseTarget(rawId, expectedKind = KIND_ALBUM, isSupported = isSupported)

    fun parseArtistTarget(
        rawId: String?,
        isSupported: (String) -> Boolean = ::isKnownArtistDetailSupported
    ): CatalogCollectionTarget = parseTarget(rawId, expectedKind = KIND_ARTIST, isSupported = isSupported)

    private fun encode(kind: String, canonicalProviderId: String, entityId: String): String {
        val encodedProvider = encoder.encodeToString(canonicalProviderId.toByteArray(StandardCharsets.UTF_8))
        val encodedEntity = encoder.encodeToString(entityId.toByteArray(StandardCharsets.UTF_8))
        return "$REMOTE_PREFIX$kind:$encodedProvider$PAYLOAD_SEPARATOR$encodedEntity"
    }

    private fun encodeOptionalSegment(raw: String?): String {
        val trimmed = raw?.trim().orEmpty()
        return if (trimmed.isEmpty()) ABSENT_SEGMENT
        else encoder.encodeToString(trimmed.toByteArray(StandardCharsets.UTF_8))
    }

    private fun encodeCanonical(
        kind: String,
        canonicalId: String?,
        localId: String?,
        providerId: String?,
        providerEntityId: String?
    ): String {
        val parts = listOf(
            encodeOptionalSegment(canonicalId),
            encodeOptionalSegment(localId),
            encodeOptionalSegment(providerId),
            encodeOptionalSegment(providerEntityId)
        )
        return "$CANON_PREFIX$kind:${parts.joinToString(PAYLOAD_SEPARATOR.toString())}"
    }

    private fun parseTarget(
        rawId: String?,
        expectedKind: String,
        isSupported: (String) -> Boolean
    ): CatalogCollectionTarget {
        val trimmed = rawId?.trim().orEmpty()
        if (trimmed.isEmpty()) return CatalogCollectionTarget.Blank

        if (isCanonicalToken(trimmed)) {
            return parseCanonicalTarget(trimmed, expectedKind, isSupported)
        }

        if (!isRemoteToken(trimmed)) {
            return CatalogCollectionTarget.Local(trimmed)
        }

        if (!trimmed.startsWith(REMOTE_PREFIX, ignoreCase = true)) {
            return CatalogCollectionTarget.Invalid(trimmed, "Incomplete remote collection token")
        }

        val afterPrefix = trimmed.substring(REMOTE_PREFIX.length)
        val kindSep = afterPrefix.indexOf(':')
        if (kindSep <= 0) {
            return CatalogCollectionTarget.Invalid(trimmed, "Missing collection kind in remote token")
        }

        val kind = afterPrefix.substring(0, kindSep).lowercase()
        if (kind != expectedKind) {
            return CatalogCollectionTarget.Invalid(
                trimmed,
                "Unexpected remote collection kind '$kind' (expected '$expectedKind')"
            )
        }

        val payload = afterPrefix.substring(kindSep + 1)
        val dotIndex = payload.indexOf(PAYLOAD_SEPARATOR)
        if (dotIndex <= 0 || dotIndex >= payload.lastIndex || payload.indexOf(PAYLOAD_SEPARATOR, dotIndex + 1) >= 0) {
            return CatalogCollectionTarget.Invalid(trimmed, "Malformed remote collection payload")
        }

        val providerSegment = payload.substring(0, dotIndex)
        val entitySegment = payload.substring(dotIndex + 1)
        val decodedProvider = decodeUtf8Base64Url(providerSegment)
            ?: return CatalogCollectionTarget.Invalid(trimmed, "Invalid Base64URL provider ID")
        val decodedEntity = decodeUtf8Base64Url(entitySegment)
            ?: return CatalogCollectionTarget.Invalid(trimmed, "Invalid Base64URL collection ID")

        val canonicalPid = ProviderFormatter.canonicalProviderId(decodedProvider)
        val cleanEntityId = decodedEntity.trim()
        if (canonicalPid.isEmpty() || cleanEntityId.isEmpty()) {
            return CatalogCollectionTarget.Invalid(trimmed, "Blank provider or collection ID")
        }
        if (!isSupported(canonicalPid)) {
            return CatalogCollectionTarget.Invalid(trimmed, "Unsupported $expectedKind provider '$canonicalPid'")
        }

        return when (expectedKind) {
            KIND_ALBUM -> CatalogCollectionTarget.RemoteAlbum(canonicalPid, cleanEntityId)
            KIND_ARTIST -> CatalogCollectionTarget.RemoteArtist(canonicalPid, cleanEntityId)
            else -> CatalogCollectionTarget.Invalid(trimmed, "Unsupported collection kind")
        }
    }

    private fun parseCanonicalTarget(
        trimmed: String,
        expectedKind: String,
        isSupported: (String) -> Boolean
    ): CatalogCollectionTarget {
        if (!trimmed.startsWith(CANON_PREFIX, ignoreCase = true)) {
            return CatalogCollectionTarget.Invalid(trimmed, "Incomplete canonical collection token")
        }
        val afterPrefix = trimmed.substring(CANON_PREFIX.length)
        val kindSep = afterPrefix.indexOf(':')
        if (kindSep <= 0) {
            return CatalogCollectionTarget.Invalid(trimmed, "Missing collection kind in canonical token")
        }
        val kind = afterPrefix.substring(0, kindSep).lowercase()
        if (kind != expectedKind) {
            return CatalogCollectionTarget.Invalid(
                trimmed,
                "Unexpected canonical collection kind '$kind' (expected '$expectedKind')"
            )
        }

        val payload = afterPrefix.substring(kindSep + 1)
        val segments = payload.split(PAYLOAD_SEPARATOR)
        if (segments.size != 4) {
            return CatalogCollectionTarget.Invalid(trimmed, "Malformed canonical collection payload")
        }

        fun decodeOpt(segment: String): Pair<Boolean, String?> {
            if (segment == ABSENT_SEGMENT) return true to null
            val decoded = decodeUtf8Base64Url(segment)?.trim()
            return if (decoded.isNullOrEmpty()) false to null else true to decoded
        }

        val (okCanon, rawCanon) = decodeOpt(segments[0])
        val (okLocal, rawLocal) = decodeOpt(segments[1])
        val (okProv, rawProv) = decodeOpt(segments[2])
        val (okEntity, rawEntity) = decodeOpt(segments[3])
        if (!okCanon || !okLocal || !okProv || !okEntity) {
            return CatalogCollectionTarget.Invalid(trimmed, "Invalid Base64URL segment in canonical token")
        }

        if (rawLocal != null && (isRemoteToken(rawLocal) || isCanonicalToken(rawLocal))) {
            return CatalogCollectionTarget.Invalid(trimmed, "Nested token not allowed in canonical localId")
        }

        val canonicalPid = rawProv?.let { ProviderFormatter.canonicalProviderId(it) }?.takeIf { it.isNotBlank() }
        val cleanRemoteEntity = rawEntity?.takeIf { it.isNotBlank() }
        if ((canonicalPid == null) != (cleanRemoteEntity == null)) {
            return CatalogCollectionTarget.Invalid(trimmed, "Incomplete remote reference in canonical token")
        }
        val remoteSupported = canonicalPid != null && cleanRemoteEntity != null && isSupported(canonicalPid)
        if (canonicalPid != null && !remoteSupported && rawLocal == null) {
            return CatalogCollectionTarget.Invalid(trimmed, "Unsupported $expectedKind provider '$canonicalPid'")
        }
        if (rawLocal == null && !remoteSupported) {
            return CatalogCollectionTarget.Invalid(trimmed, "No resolvable collection target in canonical token")
        }

        return try {
            when (expectedKind) {
                KIND_ALBUM -> CatalogCollectionTarget.CanonicalAlbum(
                    canonicalId = rawCanon?.let(::CanonicalReleaseId),
                    localId = rawLocal,
                    providerId = if (remoteSupported) canonicalPid else null,
                    providerAlbumId = if (remoteSupported) cleanRemoteEntity else null
                )
                KIND_ARTIST -> CatalogCollectionTarget.CanonicalArtist(
                    canonicalId = rawCanon?.let(::CanonicalArtistId),
                    localId = rawLocal,
                    providerId = if (remoteSupported) canonicalPid else null,
                    providerArtistId = if (remoteSupported) cleanRemoteEntity else null
                )
                else -> CatalogCollectionTarget.Invalid(trimmed, "Unsupported collection kind")
            }
        } catch (e: IllegalArgumentException) {
            CatalogCollectionTarget.Invalid(trimmed, e.message ?: "Invalid canonical identifier")
        }
    }

    private fun decodeUtf8Base64Url(segment: String): String? {
        if (segment.isBlank()) return null
        val bytes = try {
            decoder.decode(segment)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return try {
            val charsetDecoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            charsetDecoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: Exception) {
            null
        }
    }
}
