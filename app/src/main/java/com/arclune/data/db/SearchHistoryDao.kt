package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SearchHistoryDao {

    /**
     * Returns recent search queries ordered by most recent first.
     */
    @Query("SELECT query FROM search_history ORDER BY searchedAt DESC")
    fun observeSearchHistory(): Flow<List<String>>

    /**
     * Saves or updates a search query. If the query already exists, its
     * `searchedAt` timestamp is refreshed so it moves to the top of the list.
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: SearchHistoryEntity)

    /**
     * Deletes a specific query from history.
     */
    @Query("DELETE FROM search_history WHERE query = :query")
    suspend fun delete(query: String)

    /**
     * Clears all search history.
     */
    @Query("DELETE FROM search_history")
    suspend fun clearAll()

    /**
     * Returns the maximum number of recent queries to keep.
     */
    companion object {
        const val MAX_HISTORY_ENTRIES = 50
    }
}
