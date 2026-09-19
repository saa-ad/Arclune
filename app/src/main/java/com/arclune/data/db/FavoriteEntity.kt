package com.arclune.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * App-owned favorite reference. Stores only the stable MediaStore song ID.
 * MediaStore remains source of truth; missing songs are filtered at repository layer.
 */
@Entity(tableName = "favorites")
data class FavoriteEntity(
    @PrimaryKey
    val songId: String,
    val addedAt: Long = System.currentTimeMillis()
)
