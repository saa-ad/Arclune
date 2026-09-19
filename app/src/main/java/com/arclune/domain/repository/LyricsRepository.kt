package com.arclune.domain.repository

import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.Song

interface LyricsRepository {
    suspend fun getLyrics(song: Song): List<LyricsLine>
    suspend fun getLyricsOffsetMs(songId: String): Long
    suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long)
}
