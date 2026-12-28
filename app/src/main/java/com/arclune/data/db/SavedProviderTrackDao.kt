package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.arclune.domain.provider.ProviderFormatter
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedProviderTrackDao {

    @Query("SELECT * FROM saved_provider_tracks ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<SavedProviderTrackEntity>>

    @Query("SELECT * FROM saved_provider_tracks WHERE id = :id")
    fun observeById(id: Long): Flow<SavedProviderTrackEntity?>

    @Query("SELECT * FROM saved_provider_tracks WHERE id = :id")
    suspend fun getById(id: Long): SavedProviderTrackEntity?

    @Query("SELECT * FROM saved_provider_tracks WHERE LOWER(provider) = LOWER(:provider) AND providerTrackId = :providerTrackId LIMIT 1")
    suspend fun findByProviderTrack(provider: String, providerTrackId: String): SavedProviderTrackEntity?

    @Query("SELECT * FROM saved_provider_tracks WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<SavedProviderTrackEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: SavedProviderTrackEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(entities: List<SavedProviderTrackEntity>): List<Long>

    @Query("DELETE FROM saved_provider_tracks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM saved_provider_tracks")
    suspend fun clearAll()

    @Query(
        """
        UPDATE saved_provider_tracks
        SET album = :album,
            artworkUrl = :artworkUrl,
            durationMs = :durationMs,
            previewUrl = :previewUrl,
            genres = :genres,
            releaseDate = :releaseDate,
            licenseUrl = :licenseUrl,
            extraMetadata = :extraMetadata,
            trackNumber = :trackNumber,
            discNumber = :discNumber,
            language = :language,
            providerAlbumId = :providerAlbumId,
            providerArtistId = :providerArtistId
        WHERE id = :id
        """
    )
    suspend fun updateMetadata(
        id: Long,
        album: String?,
        artworkUrl: String?,
        durationMs: Long,
        previewUrl: String?,
        genres: String,
        releaseDate: String?,
        licenseUrl: String?,
        extraMetadata: String,
        trackNumber: Int,
        discNumber: Int,
        language: String?,
        providerAlbumId: String?,
        providerArtistId: String?
    )

    @Query("SELECT COUNT(*) FROM saved_provider_tracks")
    suspend fun count(): Int
}

/**
 * Looks up a saved provider track by canonical provider ID first, then falls back
 * to legacy aliases (e.g. "archiveorg", "archive", "163") without colliding on
 * unique `(provider, providerTrackId)` indices.
 */
suspend fun SavedProviderTrackDao.findByCanonicalProviderTrack(
    provider: String,
    providerTrackId: String
): SavedProviderTrackEntity? {
    val canonical = ProviderFormatter.canonicalProviderId(provider)
        .ifBlank { provider.trim().lowercase() }
    findByProviderTrack(canonical, providerTrackId)?.let { return it }

    for (alias in ProviderFormatter.providerIdAliases(provider)) {
        if (!alias.equals(canonical, ignoreCase = true)) {
            findByProviderTrack(alias, providerTrackId)?.let { return it }
        }
    }
    val trimmed = provider.trim()
    if (trimmed.isNotEmpty() && !trimmed.equals(canonical, ignoreCase = true)) {
        findByProviderTrack(trimmed, providerTrackId)?.let { return it }
    }
    return null
}