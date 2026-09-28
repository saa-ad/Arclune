package com.arclune.data.discovery.html

/**
 * Internal structured representation of a single music catalog entry parsed from HTML.
 * Completely decoupled from ExoPlayer/Media3 and Room storage models.
 */
data class ParsedHtmlMusicResult(
    val providerTrackId: String?,
    val title: String,
    val artist: String?,
    val album: String?,
    val artworkUrl: String?,
    val durationMs: Long?,
    val resourceUrl: String?,
    val detailUrl: String?
)
