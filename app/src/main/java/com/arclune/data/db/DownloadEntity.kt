package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "downloads",
    indices = [
        Index(value = ["provider", "providerItemId"], unique = true),
        Index(value = ["status"]),
        Index(value = ["createdAt"])
    ]
)
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val provider: String,
    val providerItemId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val sourceUrl: String? = null,
    val destinationPath: String? = null,
    val localAudioUri: String? = null,
    val isDownloaded: Boolean = false,
    val artworkUrl: String? = null,
    val localArtworkUri: String? = null,
    val status: String, // DownloadStatus.name
    val progress: Int = 0,
    val totalBytes: Long? = null,
    val downloadedBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val errorMessage: String? = null,
    val providerAlbumId: String? = null,
    val providerArtistId: String? = null,
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val year: Int = 0,
    val genres: String = "",
    val language: String? = null
) {
    val providerTrackId: String get() = providerItemId
}
