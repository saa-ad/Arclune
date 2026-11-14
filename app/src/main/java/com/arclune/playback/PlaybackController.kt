package com.arclune.playback

import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import kotlinx.coroutines.flow.StateFlow

interface PlaybackController {
    val playbackState: StateFlow<PlaybackState>
    val queueFlow: StateFlow<List<Song>> get() = kotlinx.coroutines.flow.MutableStateFlow(emptyList())

    suspend fun play(song: Song)
    suspend fun playQueue(songs: List<Song>, startIndex: Int = 0)
    suspend fun playQueue(songs: List<Song>, startIndex: Int, playlistId: Long?) {
        setPlaylistAttribution(playlistId)
        playQueue(songs, startIndex)
    }
    fun setPlaylistAttribution(playlistId: Long?) {}
    fun pause()
    fun resume()
    fun seekTo(positionMs: Long)
    fun skipNext()
    fun skipPrevious()
    fun toggleShuffle()
    fun setShuffleModeEnabled(enabled: Boolean) {}
    fun cycleRepeatMode()
    fun playQueueIndex(index: Int) {}
    fun removeQueueItem(index: Int) {}
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {}
    fun clearQueue() {}
}
