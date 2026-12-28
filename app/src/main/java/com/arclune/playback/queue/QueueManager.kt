package com.arclune.playback.queue

import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

@Singleton
class QueueManager @Inject constructor() {

    private val lock = Any()
    private var shuffleCycleManager = ShuffleCycleManager()
    private val _queueFlow = MutableStateFlow<List<Song>>(emptyList())
    val queueFlow: StateFlow<List<Song>> = _queueFlow.asStateFlow()

    // Secondary constructor for deterministic tests
    constructor(random: Random) : this() {
        shuffleCycleManager = ShuffleCycleManager(random)
    }

    val queue: List<Song>
        get() = synchronized(lock) { shuffleCycleManager.currentQueue }

    val originalQueue: List<Song>
        get() = synchronized(lock) { shuffleCycleManager.originalList }

    val currentSong: Song?
        get() = synchronized(lock) { shuffleCycleManager.currentSong }

    val currentIndex: Int
        get() = synchronized(lock) { shuffleCycleManager.currentIndex }

    val isShuffleEnabled: Boolean
        get() = synchronized(lock) { shuffleCycleManager.isEnabled }

    val size: Int
        get() = synchronized(lock) { shuffleCycleManager.size }

    fun setQueue(songs: List<Song>, startIndex: Int = 0, shuffleEnabled: Boolean = shuffleCycleManager.isEnabled) {
        synchronized(lock) {
            shuffleCycleManager.setPlaylist(songs, startIndex, shuffleEnabled)
            _queueFlow.value = shuffleCycleManager.currentQueue
        }
    }

    fun setShuffleModeEnabled(enabled: Boolean) {
        synchronized(lock) {
            if (enabled) {
                shuffleCycleManager.enableShuffle()
            } else {
                shuffleCycleManager.disableShuffle()
            }
            _queueFlow.value = shuffleCycleManager.currentQueue
        }
    }

    fun findSongIndexById(mediaId: String): Int = synchronized(lock) {
        shuffleCycleManager.currentQueue.indexOfFirst { it.id.value == mediaId }
    }

    fun setCurrentIndex(index: Int) {
        synchronized(lock) {
            shuffleCycleManager.setCurrentIndex(index)
        }
    }

    fun setCurrentSongById(mediaId: String): Boolean = synchronized(lock) {
        shuffleCycleManager.setCurrentSongById(mediaId)
    }

    fun getSongByMediaId(mediaId: String): Song? = synchronized(lock) {
        shuffleCycleManager.currentQueue.firstOrNull { it.id.value == mediaId }
            ?: shuffleCycleManager.originalList.firstOrNull { it.id.value == mediaId }
    }

    fun addSong(song: Song) = synchronized(lock) {
        shuffleCycleManager.addSong(song)
        _queueFlow.value = shuffleCycleManager.currentQueue
    }

    fun removeAt(index: Int): Song? = synchronized(lock) {
        val removed = shuffleCycleManager.removeAt(index)
        _queueFlow.value = shuffleCycleManager.currentQueue
        removed
    }

    fun move(fromIndex: Int, toIndex: Int): Boolean = synchronized(lock) {
        val moved = shuffleCycleManager.move(fromIndex, toIndex)
        _queueFlow.value = shuffleCycleManager.currentQueue
        moved
    }

    fun getNextSong(repeatMode: RepeatMode): Song? = synchronized(lock) {
        val nextSong = shuffleCycleManager.next(repeatMode)
        _queueFlow.value = shuffleCycleManager.currentQueue
        nextSong
    }

    fun getPreviousSong(currentPositionMs: Long, repeatMode: RepeatMode): Song? = synchronized(lock) {
        val prevSong = shuffleCycleManager.previous(currentPositionMs, repeatMode)
        _queueFlow.value = shuffleCycleManager.currentQueue
        prevSong
    }

    fun getUpcomingTracks(count: Int = 3, repeatMode: RepeatMode = RepeatMode.OFF): List<Song> = synchronized(lock) {
        val list = shuffleCycleManager.currentQueue
        val cur = shuffleCycleManager.currentIndex
        if (list.isEmpty() || cur !in list.indices) return emptyList()
        val upcoming = mutableListOf<Song>()
        for (i in 1..count) {
            val idx = cur + i
            if (idx < list.size) {
                upcoming.add(list[idx])
            } else if (repeatMode == RepeatMode.REPEAT_ALL && list.size > 1) {
                val wrappedIdx = idx % list.size
                if (wrappedIdx != cur && upcoming.none { it.id == list[wrappedIdx].id }) {
                    upcoming.add(list[wrappedIdx])
                }
            }
        }
        upcoming
    }

    fun clear() {
        synchronized(lock) {
            shuffleCycleManager.clear()
            _queueFlow.value = emptyList()
        }
    }

    fun updateResolvedSongsInPlace(resolvedSongs: List<Song>) {
        synchronized(lock) {
            shuffleCycleManager.updateResolvedSongsInPlace(resolvedSongs)
            _queueFlow.value = shuffleCycleManager.currentQueue
        }
    }
}
