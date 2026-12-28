package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * App-owned search query history. Stores only the normalized query text and
 * the timestamp of the last search. Used to let users resume recent searches
 * without re-typing, and works fully offline (Room).
 *
 * MediaStore and provider catalogs are NOT involved — this is purely local
 * UI state, consistent with ARCLUNE's "Room stores app-owned state only"
 * architecture rule.
 */
@Entity(
    tableName = "search_history",
    indices = [Index(value = ["searchedAt"])]
)
data class SearchHistoryEntity(
    @PrimaryKey
    val query: String,
    val searchedAt: Long = System.currentTimeMillis()
)
