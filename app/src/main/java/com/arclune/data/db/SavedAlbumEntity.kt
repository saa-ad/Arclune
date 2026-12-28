package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room-persisted saved album release (distinct per edition/canonical/local identity).
 */
@Entity(
    tableName = "saved_albums",
    indices = [
        Index(value = ["localAlbumId"]),
        Index(value = ["providerId", "providerAlbumId"]),
        Index(value = ["savedAt"])
    ]
)
data class SavedAlbumEntity(
    @PrimaryKey val albumKey: String,
    val canonicalReleaseId: String? = null,
    val localAlbumId: String? = null,
    val providerId: String? = null,
    val providerAlbumId: String? = null,
    val routeToken: String,
    val title: String,
    val artistName: String,
    val artworkUrl: String? = null,
    val year: Int = 0,
    val trackCount: Int = 0,
    val editionTag: String? = null,
    val releaseType: String? = null,
    val savedAt: Long = System.currentTimeMillis()
)
