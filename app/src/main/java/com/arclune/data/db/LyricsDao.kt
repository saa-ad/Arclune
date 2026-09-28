package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LyricsDao {

    @Query("SELECT * FROM lyrics WHERE providerTrackId = :providerTrackId LIMIT 1")
    suspend fun getLyricsByTrackId(providerTrackId: String): LyricsEntity?

    @Query("SELECT offsetMs FROM lyrics WHERE providerTrackId = :providerTrackId LIMIT 1")
    suspend fun getLyricsOffsetMs(providerTrackId: String): Long?

    @Query("UPDATE lyrics SET offsetMs = :offsetMs, updatedAt = :updatedAt WHERE providerTrackId = :providerTrackId")
    suspend fun updateLyricsOffsetMs(providerTrackId: String, offsetMs: Long, updatedAt: Long = System.currentTimeMillis()): Int

    @Query("SELECT * FROM lyrics WHERE providerTrackId = :providerTrackId LIMIT 1")
    fun observeLyricsByTrackId(providerTrackId: String): Flow<LyricsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLyrics(lyrics: LyricsEntity)

    @Query("DELETE FROM lyrics WHERE providerTrackId = :providerTrackId")
    suspend fun deleteLyrics(providerTrackId: String)
}
