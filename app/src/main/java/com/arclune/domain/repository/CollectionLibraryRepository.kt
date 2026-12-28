package com.arclune.domain.repository

import com.arclune.domain.provider.ProviderFormatter
import kotlinx.coroutines.flow.Flow

data class SavedAlbumRecord(
    val albumKey: String,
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
    val savedAt: Long = 0L
)

data class FollowedArtistRecord(
    val artistKey: String,
    val canonicalArtistId: String? = null,
    val localArtistId: String? = null,
    val providerId: String? = null,
    val providerArtistId: String? = null,
    val routeToken: String,
    val name: String,
    val artworkUrl: String? = null,
    val followedAt: Long = 0L
)

data class AlbumSaveTarget(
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
    val releaseType: String? = null
) {
    val stableKey: String
        get() = resolveAlbumKey(canonicalReleaseId, localAlbumId, providerId, providerAlbumId, routeToken)

    companion object {
        fun resolveAlbumKey(
            canonicalReleaseId: String? = null,
            localAlbumId: String? = null,
            providerId: String? = null,
            providerAlbumId: String? = null,
            routeToken: String = ""
        ): String {
            canonicalReleaseId?.trim()?.takeIf { it.isNotBlank() }?.let { return "canon:$it" }
            val cleanPid = ProviderFormatter.canonicalProviderId(providerId).takeIf { it.isNotBlank() }
            val cleanRemote = providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
            if (cleanPid != null && cleanRemote != null) {
                return "remote:$cleanPid:$cleanRemote"
            }
            localAlbumId?.trim()?.takeIf { it.isNotBlank() }?.let { return "local:$it" }
            return "route:${routeToken.trim()}"
        }
    }
}

data class ArtistFollowTarget(
    val canonicalArtistId: String? = null,
    val localArtistId: String? = null,
    val providerId: String? = null,
    val providerArtistId: String? = null,
    val routeToken: String,
    val name: String,
    val artworkUrl: String? = null
) {
    val stableKey: String
        get() = resolveArtistKey(canonicalArtistId, localArtistId, providerId, providerArtistId, routeToken)

    companion object {
        fun resolveArtistKey(
            canonicalArtistId: String? = null,
            localArtistId: String? = null,
            providerId: String? = null,
            providerArtistId: String? = null,
            routeToken: String = ""
        ): String {
            canonicalArtistId?.trim()?.takeIf { it.isNotBlank() }?.let { return "canon:$it" }
            val cleanPid = ProviderFormatter.canonicalProviderId(providerId).takeIf { it.isNotBlank() }
            val cleanRemote = providerArtistId?.trim()?.takeIf { it.isNotBlank() }
            if (cleanPid != null && cleanRemote != null) {
                return "remote:$cleanPid:$cleanRemote"
            }
            localArtistId?.trim()?.takeIf { it.isNotBlank() }?.let { return "local:$it" }
            return "route:${routeToken.trim()}"
        }
    }
}

/**
 * Room-backed repository for persisted Saved Albums and Followed Artists.
 */
interface CollectionLibraryRepository {
    fun observeSavedAlbums(): Flow<List<SavedAlbumRecord>>
    fun observeFollowedArtists(): Flow<List<FollowedArtistRecord>>

    fun observeIsAlbumSaved(target: AlbumSaveTarget): Flow<Boolean>
    suspend fun toggleSaveAlbum(target: AlbumSaveTarget): Boolean

    fun observeIsArtistFollowed(target: ArtistFollowTarget): Flow<Boolean>
    suspend fun toggleFollowArtist(target: ArtistFollowTarget): Boolean
}
