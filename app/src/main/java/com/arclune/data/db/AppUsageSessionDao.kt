package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppUsageSessionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: AppUsageSessionEntity): Long

    @Query("SELECT SUM(durationMs) FROM app_usage_sessions WHERE startTime >= :startTime AND startTime <= :endTime")
    fun observeTotalUsageDurationMs(startTime: Long, endTime: Long): Flow<Long?>

    @Query("SELECT SUM(durationMs) FROM app_usage_sessions WHERE startTime >= :startTime AND startTime <= :endTime")
    suspend fun getTotalUsageDurationMs(startTime: Long, endTime: Long): Long?

    @Query("DELETE FROM app_usage_sessions")
    suspend fun clear()
}
