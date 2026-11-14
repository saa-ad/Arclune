package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persisted record of actual audio listening.
 * Tracks meaningful playback events, listening duration, and playlist attribution.
 */
@Entity(
    tableName = "playback_sessions",
    indices = [
        Index(value = ["playedAt"]),
        Index(value = ["songId"]),
        Index(value = ["artist"]),
        Index(value = ["playlistId"])
    ]
)
data class PlaybackSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val songId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUri: String? = null,
    val playlistId: Long? = null,
    val playedAt: Long = System.currentTimeMillis(),
    val durationMs: Long = 0L,
    val listenedMs: Long = 0L,
    val isQualifyingPlay: Boolean = false
)
