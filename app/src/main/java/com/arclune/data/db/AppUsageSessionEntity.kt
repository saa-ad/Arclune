package com.arclune.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persisted record of foreground application usage.
 * Strictly measures foreground activity session time.
 */
@Entity(
    tableName = "app_usage_sessions",
    indices = [
        Index(value = ["startTime"]),
        Index(value = ["endTime"])
    ]
)
data class AppUsageSessionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val startTime: Long,
    val endTime: Long,
    val durationMs: Long
)
