package com.arclune.playback

import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import kotlinx.coroutines.flow.StateFlow

interface PlaybackController {
    val playbackState: StateFlow<PlaybackState>

    suspend fun play(song: Song)
    suspend fun playQueue(songs: List<Song>, startIndex: Int = 0)
    fun pause()
    fun resume()
    fun seekTo(positionMs: Long)
    fun skipNext()
    fun skipPrevious()
    fun toggleShuffle()
    fun setShuffleModeEnabled(enabled: Boolean) {}
    fun cycleRepeatMode()
}
