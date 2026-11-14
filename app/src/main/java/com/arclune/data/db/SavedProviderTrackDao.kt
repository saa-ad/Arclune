package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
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

    @Query("SELECT COUNT(*) FROM saved_provider_tracks")
    suspend fun count(): Int
}