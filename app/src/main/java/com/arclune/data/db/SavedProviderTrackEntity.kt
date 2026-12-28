package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A discovered track saved to the user's Arclune library.
 * Preserves provider identity for later resolution and playback.
 * Not a MediaStore entry - app-owned metadata only.
 */
@Entity(
    tableName = "saved_provider_tracks",
    indices = [
        Index(value = ["provider", "providerTrackId"], unique = true),
        Index(value = ["savedAt"])
    ]
)
data class SavedProviderTrackEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val provider: String,
    val providerTrackId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0L,
    val previewUrl: String? = null,
    val genres: String = "", // JSON array
    val releaseDate: String? = null,
    val licenseUrl: String? = null,
    val extraMetadata: String = "", // JSON map for capability resolution
    val savedAt: Long = System.currentTimeMillis(),
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val language: String? = null,
    val providerAlbumId: String? = null,
    val providerArtistId: String? = null
)