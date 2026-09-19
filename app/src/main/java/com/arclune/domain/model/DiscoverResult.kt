package com.arclune.domain.model

data class DiscoverResult(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val downloadUrl: String? = null,
    val isDownloadable: Boolean = false
)
