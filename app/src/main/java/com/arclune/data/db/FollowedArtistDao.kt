package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface FollowedArtistDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(artist: FollowedArtistEntity)

    @Query("DELETE FROM followed_artists WHERE artistKey = :artistKey")
    suspend fun deleteByKey(artistKey: String)

    @Query(
        """
        DELETE FROM followed_artists
        WHERE artistKey = :artistKey
           OR (:localArtistId IS NOT NULL AND localArtistId = :localArtistId)
           OR (:providerId IS NOT NULL AND :providerArtistId IS NOT NULL AND providerId = :providerId AND providerArtistId = :providerArtistId)
        """
    )
    suspend fun deleteMatching(
        artistKey: String,
        localArtistId: String?,
        providerId: String?,
        providerArtistId: String?
    )

    @Query("SELECT EXISTS(SELECT 1 FROM followed_artists WHERE artistKey = :artistKey)")
    suspend fun isFollowed(artistKey: String): Boolean

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM followed_artists
            WHERE artistKey = :artistKey
               OR (:localArtistId IS NOT NULL AND localArtistId = :localArtistId)
               OR (:providerId IS NOT NULL AND :providerArtistId IS NOT NULL AND providerId = :providerId AND providerArtistId = :providerArtistId)
        )
        """
    )
    fun observeIsFollowed(
        artistKey: String,
        localArtistId: String?,
        providerId: String?,
        providerArtistId: String?
    ): Flow<Boolean>

    @Query("SELECT * FROM followed_artists ORDER BY followedAt DESC")
    fun observeAll(): Flow<List<FollowedArtistEntity>>

    @Query("SELECT * FROM followed_artists ORDER BY followedAt DESC")
    suspend fun getAll(): List<FollowedArtistEntity>
}
