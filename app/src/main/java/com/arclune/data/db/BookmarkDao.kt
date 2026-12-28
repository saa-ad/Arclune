package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface BookmarkDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: BookmarkEntity)

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    suspend fun getAll(): List<BookmarkEntity>

    @Query("SELECT * FROM bookmarks WHERE entityType = :entityType ORDER BY createdAt DESC")
    fun observeByType(entityType: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE bookmarkKey = :bookmarkKey LIMIT 1")
    suspend fun getByKey(bookmarkKey: String): BookmarkEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE bookmarkKey = :bookmarkKey)")
    suspend fun existsByKey(bookmarkKey: String): Boolean

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE bookmarkKey = :bookmarkKey)")
    fun observeExistsByKey(bookmarkKey: String): Flow<Boolean>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM bookmarks
            WHERE entityType = :entityType
              AND (
                  bookmarkKey = :bookmarkKey
                  OR (:localId IS NOT NULL AND localId = :localId)
                  OR (:providerId IS NOT NULL AND :providerItemId IS NOT NULL AND providerId = :providerId AND providerItemId = :providerItemId)
              )
        )
        """
    )
    fun observeIsBookmarked(
        entityType: String,
        bookmarkKey: String,
        localId: String?,
        providerId: String?,
        providerItemId: String?
    ): Flow<Boolean>

    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM bookmarks
            WHERE entityType = :entityType
              AND (
                  bookmarkKey = :bookmarkKey
                  OR (:localId IS NOT NULL AND localId = :localId)
                  OR (:providerId IS NOT NULL AND :providerItemId IS NOT NULL AND providerId = :providerId AND providerItemId = :providerItemId)
              )
        )
        """
    )
    suspend fun isBookmarked(
        entityType: String,
        bookmarkKey: String,
        localId: String?,
        providerId: String?,
        providerItemId: String?
    ): Boolean

    @Query("DELETE FROM bookmarks WHERE bookmarkKey = :bookmarkKey")
    suspend fun deleteByKey(bookmarkKey: String): Int

    @Query(
        """
        DELETE FROM bookmarks
        WHERE entityType = :entityType
          AND (
              bookmarkKey = :bookmarkKey
              OR (:localId IS NOT NULL AND localId = :localId)
              OR (:providerId IS NOT NULL AND :providerItemId IS NOT NULL AND providerId = :providerId AND providerItemId = :providerItemId)
          )
        """
    )
    suspend fun deleteMatching(
        entityType: String,
        bookmarkKey: String,
        localId: String?,
        providerId: String?,
        providerItemId: String?
    ): Int

    @Query("DELETE FROM bookmarks WHERE entityType = 'PLAYLIST' AND localId = :playlistId")
    suspend fun deletePlaylistBookmark(playlistId: String): Int

    @Query(
        """
        UPDATE bookmarks
        SET title = :title,
            trackCount = :trackCount,
            artworkUrl = COALESCE(:artworkUrl, artworkUrl)
        WHERE entityType = 'PLAYLIST' AND localId = :playlistId
        """
    )
    suspend fun updatePlaylistSnapshot(
        playlistId: String,
        title: String,
        trackCount: Int,
        artworkUrl: String?
    )

    @Query("DELETE FROM bookmarks")
    suspend fun clearAll()
}
