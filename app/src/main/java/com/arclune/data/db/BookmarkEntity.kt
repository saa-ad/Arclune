package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Canonical app-owned bookmark entity covering songs, albums, artists, and playlists.
 *
 * [bookmarkKey] enforces logical deduplication across surfaces and providers:
 * - Song: `song:canon:<provider>:<providerTrackId>` or `song:local:<songId>`
 * - Album: `album:<AlbumSaveTarget.stableKey>`
 * - Artist: `artist:<ArtistFollowTarget.stableKey>`
 * - Playlist: `playlist:id:<playlistId>`
 *
 * Display snapshot fields ([title], [subtitle], [artworkUrl], etc.) allow offline
 * browsing and graceful fallback when a remote or deleted item cannot currently hydrate.
 */
@Entity(
    tableName = "bookmarks",
    indices = [
        Index(value = ["entityType"]),
        Index(value = ["createdAt"]),
        Index(value = ["localId"]),
        Index(value = ["providerId", "providerItemId"])
    ]
)
data class BookmarkEntity(
    @PrimaryKey
    val bookmarkKey: String,
    val entityType: String,
    val canonicalId: String,
    val localId: String? = null,
    val providerId: String? = null,
    val providerItemId: String? = null,
    val routeToken: String,
    val title: String,
    val subtitle: String = "",
    val artworkUrl: String? = null,
    val year: Int = 0,
    val releaseDate: String? = null,
    val trackCount: Int = 0,
    val durationMs: Long = 0L,
    val editionTag: String? = null,
    val releaseType: String? = null,
    val extraMetadata: String = "",
    val createdAt: Long = System.currentTimeMillis()
)
