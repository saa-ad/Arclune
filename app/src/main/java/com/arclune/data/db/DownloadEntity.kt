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
    val sourceUrl: String? = null,
    val destinationPath: String? = null,
    val status: String, // DownloadStatus.name
    val progress: Int = 0,
    val totalBytes: Long? = null,
    val downloadedBytes: Long = 0L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val errorMessage: String? = null
)
