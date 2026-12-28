package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SavedAlbumDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(album: SavedAlbumEntity)

    @Query("DELETE FROM saved_albums WHERE albumKey = :albumKey")
    suspend fun deleteByKey(albumKey: String)

    @Query(
        """
        DELETE FROM saved_albums
        WHERE albumKey = :albumKey
           OR (:localAlbumId IS NOT NULL AND localAlbumId = :localAlbumId)
           OR (:providerId IS NOT NULL AND :providerAlbumId IS NOT NULL AND providerId = :providerId AND providerAlbumId = :providerAlbumId)
        """
    )
    suspend fun deleteMatching(
        albumKey: String,
        localAlbumId: String?,
        providerId: String?,
        providerAlbumId: String?
    )

    @Query("SELECT EXISTS(SELECT 1 FROM saved_albums WHERE albumKey = :albumKey)")
    suspend fun isSaved(albumKey: String): Boolean

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM saved_albums
            WHERE albumKey = :albumKey
               OR (:localAlbumId IS NOT NULL AND localAlbumId = :localAlbumId)
               OR (:providerId IS NOT NULL AND :providerAlbumId IS NOT NULL AND providerId = :providerId AND providerAlbumId = :providerAlbumId)
        )
        """
    )
    fun observeIsSaved(
        albumKey: String,
        localAlbumId: String?,
        providerId: String?,
        providerAlbumId: String?
    ): Flow<Boolean>

    @Query("SELECT * FROM saved_albums ORDER BY savedAt DESC")
    fun observeAll(): Flow<List<SavedAlbumEntity>>

    @Query("SELECT * FROM saved_albums ORDER BY savedAt DESC")
    suspend fun getAll(): List<SavedAlbumEntity>
}
