package com.arclune.domain.model

/**
 * Represents a remote catalog item from an authorized provider.
 * NOT a local Song — distinct identity, not inserted into MediaStore or Room.
 */
data class DiscoveryItem(
    val provider: String, // e.g. "iTunes"
    val providerItemId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val previewUrl: String? = null,
    /** License URL for attribution-sensitive sources (ccMixter, Openverse), when available. */
    val licenseUrl: String? = null,
    /** ISRC identifier when supplied by the discovery provider. */
    val isrc: String? = null,
    /** Provider-specific metadata preserved through search (e.g. upstream source identity). */
    val extra: Map<String, String> = emptyMap()
)
