package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface HistoryDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: HistoryEntity): Long

    // Recent distinct songs ordered by most recent play
    @Query("""
        SELECT songId FROM playback_history
        GROUP BY songId
        ORDER BY MAX(playedAt) DESC
        LIMIT :limit
    """)
    fun observeRecentSongIds(limit: Int = 50): Flow<List<String>>

    @Query("""
        SELECT songId FROM playback_history
        GROUP BY songId
        ORDER BY MAX(playedAt) DESC
        LIMIT :limit
    """)
    suspend fun getRecentSongIds(limit: Int = 50): List<String>

    @Query("SELECT * FROM playback_history ORDER BY playedAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 50): List<HistoryEntity>

    @Query("SELECT * FROM playback_history ORDER BY playedAt DESC LIMIT :limit")
    fun observeRecent(limit: Int = 100): Flow<List<HistoryEntity>>

    @Query("DELETE FROM playback_history WHERE songId = :songId")
    suspend fun deleteSong(songId: String): Int

    @Query("DELETE FROM playback_history")
    suspend fun clear()

    @Query("SELECT COUNT(*) FROM playback_history")
    suspend fun count(): Int
}
