package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Listening history entry. Each meaningful playback creates a row;
 * ordering by playedAt DESC gives recently played. Repeated plays insert new rows;
 * queries deduplicate by most recent play per song.
 */
@Entity(
    tableName = "playback_history",
    indices = [
        Index(value = ["playedAt"]),
        Index(value = ["songId"])
    ]
)
data class HistoryEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val songId: String,
    val playedAt: Long = System.currentTimeMillis()
)
