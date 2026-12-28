package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Room-persisted followed artist entry.
 */
@Entity(
    tableName = "followed_artists",
    indices = [
        Index(value = ["localArtistId"]),
        Index(value = ["providerId", "providerArtistId"]),
        Index(value = ["followedAt"])
    ]
)
data class FollowedArtistEntity(
    @PrimaryKey val artistKey: String,
    val canonicalArtistId: String? = null,
    val localArtistId: String? = null,
    val providerId: String? = null,
    val providerArtistId: String? = null,
    val routeToken: String,
    val name: String,
    val artworkUrl: String? = null,
    val followedAt: Long = System.currentTimeMillis()
)
