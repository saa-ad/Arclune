package com.arclune.domain.model

/**
 * A playlist ranked by local playback interaction, with its play count.
 * Derived purely from on-device playback history joined against playlist
 * membership — no analytics, no telemetry, no network.
 */
data class InteractedPlaylist(
    val playlist: Playlist,
    val playCount: Int
)
