package com.arclune.playback.queue

import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class QueueManager @Inject constructor() {

    private val lock = Any()
    private var currentQueue: List<Song> = emptyList()
    private var currentIndex: Int = -1

    val queue: List<Song>
        get() = synchronized(lock) { currentQueue.toList() }

    val currentSong: Song?
        get() = synchronized(lock) {
            if (currentIndex in currentQueue.indices) currentQueue[currentIndex] else null
        }

    val size: Int
        get() = synchronized(lock) { currentQueue.size }

    fun setQueue(songs: List<Song>, startIndex: Int = 0) {
        synchronized(lock) {
            currentQueue = songs.toList()
            currentIndex = if (songs.isNotEmpty()) startIndex.coerceIn(0, songs.lastIndex) else -1
        }
    }

    fun findSongIndexById(mediaId: String): Int = synchronized(lock) {
        currentQueue.indexOfFirst { it.id.value == mediaId }
    }

    fun setCurrentIndex(index: Int) {
        synchronized(lock) {
            if (index in currentQueue.indices) {
                currentIndex = index
            }
        }
    }

    fun getSongByMediaId(mediaId: String): Song? = synchronized(lock) {
        currentQueue.firstOrNull { it.id.value == mediaId }
    }

    fun getNextSong(repeatMode: RepeatMode): Song? = synchronized(lock) {
        if (currentQueue.isEmpty()) return null
        if (repeatMode == RepeatMode.REPEAT_ONE) {
            return currentSong
        }
        val nextIndex = currentIndex + 1
        return if (nextIndex < currentQueue.size) {
            currentQueue[nextIndex]
        } else if (repeatMode == RepeatMode.REPEAT_ALL) {
            currentQueue.firstOrNull()
        } else {
            null
        }
    }

    fun getPreviousSong(currentPositionMs: Long, repeatMode: RepeatMode): Song? = synchronized(lock) {
        if (currentQueue.isEmpty()) return null
        if (currentPositionMs > 3000L) {
            return currentSong
        }
        val prevIndex = currentIndex - 1
        return if (prevIndex >= 0) {
            currentQueue[prevIndex]
        } else if (repeatMode == RepeatMode.REPEAT_ALL) {
            currentQueue.lastOrNull()
        } else {
            currentQueue.firstOrNull()
        }
    }

    fun clear() {
        synchronized(lock) {
            currentQueue = emptyList()
            currentIndex = -1
        }
    }
}
