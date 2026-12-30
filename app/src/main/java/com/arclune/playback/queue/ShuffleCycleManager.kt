package com.arclune.playback.queue

import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import kotlin.random.Random

/**
 * Manages an unbiased Fisher-Yates shuffle cycle for continuous playback.
 *
 * Requirements (Phase 6.5 P1):
 * 1. Build a shuffled ordering from eligible tracks in the current playback playlist.
 * 2. Use a proper unbiased Fisher-Yates shuffle.
 * 3. Play every eligible track once in the current cycle.
 * 4. Do not repeat a track until the cycle is exhausted.
 * 5. When the cycle is exhausted, generate a new shuffled cycle.
 * 6. Continue playback automatically.
 * 7. Avoid immediately repeating the previous cycle's final track as the new cycle's first track
 *    when at least two eligible tracks exist.
 * 8. When shuffle is enabled: preserve the currently playing track, generate shuffled order for
 *    the remaining eligible tracks, avoid duplicating the current track.
 * 9. When shuffle is disabled: restore normal playlist ordering, preserve current track and state.
 * 10. Dynamic modifications: handle adding tracks, removing tracks (including current), moving tracks.
 * 11. Single-track playlist: must not enter an infinite loop; cycle of 1 song runs cleanly.
 * 12. Respect playback context (remain strictly within the playlist's eligible tracks).
 * 13. Injectable Random for deterministic unit testing.
 */
class ShuffleCycleManager(
    private val random: Random = Random.Default
) {
    private val lock = Any()

    private var isShuffleEnabled: Boolean = false
    private var originalQueue: MutableList<Song> = mutableListOf()
    private var currentCycle: MutableList<Song> = mutableListOf()
    private var cycleIndex: Int = -1
    private var lastPlayedSongId: String? = null

    val isEnabled: Boolean
        get() = synchronized(lock) { isShuffleEnabled }

    val currentQueue: List<Song>
        get() = synchronized(lock) {
            if (isShuffleEnabled) currentCycle.toList() else originalQueue.toList()
        }

    val originalList: List<Song>
        get() = synchronized(lock) { originalQueue.toList() }

    val cycleList: List<Song>
        get() = synchronized(lock) { currentCycle.toList() }

    val currentSong: Song?
        get() = synchronized(lock) {
            if (isShuffleEnabled) {
                if (cycleIndex in currentCycle.indices) currentCycle[cycleIndex] else null
            } else {
                if (cycleIndex in originalQueue.indices) originalQueue[cycleIndex] else null
            }
        }

    val currentIndex: Int
        get() = synchronized(lock) { cycleIndex }

    val size: Int
        get() = synchronized(lock) {
            if (isShuffleEnabled) currentCycle.size else originalQueue.size
        }

    fun setPlaylist(songs: List<Song>, startIndex: Int = 0, shuffleEnabled: Boolean = isShuffleEnabled) {
        synchronized(lock) {
            originalQueue = songs.toMutableList()
            isShuffleEnabled = shuffleEnabled
            if (songs.isEmpty()) {
                currentCycle.clear()
                cycleIndex = -1
                lastPlayedSongId = null
                return
            }

            val validStartIndex = startIndex.coerceIn(0, songs.lastIndex)
            val startSong = songs[validStartIndex]

            if (shuffleEnabled) {
                // Preserve startSong as the first item of the cycle, shuffle remaining
                val remaining = songs.toMutableList()
                remaining.removeAt(validStartIndex)
                fisherYatesShuffle(remaining)
                currentCycle = (listOf(startSong) + remaining).toMutableList()
                cycleIndex = 0
            } else {
                currentCycle = songs.toMutableList()
                cycleIndex = validStartIndex
            }
            lastPlayedSongId = startSong.id.value
        }
    }

    fun enableShuffle() {
        synchronized(lock) {
            if (isShuffleEnabled) return
            isShuffleEnabled = true
            if (originalQueue.isEmpty()) {
                currentCycle.clear()
                cycleIndex = -1
                return
            }

            val curSong = if (cycleIndex in originalQueue.indices) originalQueue[cycleIndex] else null
            if (curSong == null) {
                val shuffled = originalQueue.toMutableList()
                fisherYatesShuffle(shuffled)
                currentCycle = shuffled
                cycleIndex = 0
            } else {
                // Preserve current song as cycle[0], shuffle all remaining eligible tracks by index
                val remaining = originalQueue.toMutableList()
                if (cycleIndex in remaining.indices) {
                    remaining.removeAt(cycleIndex)
                } else {
                    val foundIdx = remaining.indexOfFirst { it.id.value == curSong.id.value }
                    if (foundIdx >= 0) remaining.removeAt(foundIdx)
                }
                fisherYatesShuffle(remaining)
                currentCycle = (listOf(curSong) + remaining).toMutableList()
                cycleIndex = 0
            }
            lastPlayedSongId = currentSong?.id?.value
        }
    }

    fun disableShuffle() {
        synchronized(lock) {
            if (!isShuffleEnabled) return
            isShuffleEnabled = false
            val curSong = if (cycleIndex in currentCycle.indices) currentCycle[cycleIndex] else null
            if (curSong != null) {
                val originalIndex = originalQueue.indexOfFirst { it.id.value == curSong.id.value }
                cycleIndex = if (originalIndex >= 0) originalIndex else 0
            } else {
                cycleIndex = if (originalQueue.isNotEmpty()) 0 else -1
            }
            currentCycle = originalQueue.toMutableList()
            lastPlayedSongId = currentSong?.id?.value
        }
    }

    fun setCurrentIndex(index: Int) {
        synchronized(lock) {
            val list = if (isShuffleEnabled) currentCycle else originalQueue
            if (index in list.indices) {
                cycleIndex = index
                lastPlayedSongId = list[index].id.value
            }
        }
    }

    fun setCurrentSongById(songId: String): Boolean {
        synchronized(lock) {
            val list = if (isShuffleEnabled) currentCycle else originalQueue
            val idx = list.indexOfFirst { it.id.value == songId }
            return if (idx >= 0) {
                cycleIndex = idx
                lastPlayedSongId = list[idx].id.value
                true
            } else false
        }
    }

    /**
     * Advances to the next track.
     * When shuffle is enabled:
     * - Advances through the current cycle.
     * - When exhausted, generates a new cycle.
     * - If eligible tracks >= 2, avoids having the previous cycle's last song be the new cycle's first song.
     */
    fun next(repeatMode: RepeatMode = RepeatMode.OFF): Song? {
        synchronized(lock) {
            if (originalQueue.isEmpty()) return null

            if (repeatMode == RepeatMode.REPEAT_ONE) {
                return currentSong
            }

            if (!isShuffleEnabled) {
                val nextIndex = cycleIndex + 1
                return if (nextIndex < originalQueue.size) {
                    cycleIndex = nextIndex
                    lastPlayedSongId = originalQueue[cycleIndex].id.value
                    originalQueue[cycleIndex]
                } else if (repeatMode == RepeatMode.REPEAT_ALL) {
                    cycleIndex = 0
                    lastPlayedSongId = originalQueue[0].id.value
                    originalQueue[0]
                } else {
                    null
                }
            } else {
                // Shuffle mode
                if (cycleIndex + 1 < currentCycle.size) {
                    cycleIndex++
                    lastPlayedSongId = currentCycle[cycleIndex].id.value
                    return currentCycle[cycleIndex]
                }

                // Cycle exhausted! Build new cycle
                val prevLastSongId = lastPlayedSongId ?: currentCycle.lastOrNull()?.id?.value
                if (originalQueue.size == 1) {
                    // Single-track playlist: repeat after exhaustion
                    cycleIndex = 0
                    lastPlayedSongId = currentCycle[0].id.value
                    return currentCycle[0]
                }

                val newCycle = originalQueue.toMutableList()
                fisherYatesShuffle(newCycle)

                // Boundary repetition prevention:
                // Avoid immediately repeating previous cycle's final track as new cycle's first track
                if (newCycle.size >= 2 && prevLastSongId != null && newCycle[0].id.value == prevLastSongId) {
                    val swapIndex = random.nextInt(1, newCycle.size)
                    val temp = newCycle[0]
                    newCycle[0] = newCycle[swapIndex]
                    newCycle[swapIndex] = temp
                }

                currentCycle = newCycle
                cycleIndex = 0
                lastPlayedSongId = currentCycle[0].id.value
                return currentCycle[0]
            }
        }
    }

    fun previous(currentPositionMs: Long = 0L, repeatMode: RepeatMode = RepeatMode.OFF): Song? {
        synchronized(lock) {
            if (originalQueue.isEmpty()) return null
            if (currentPositionMs > 3000L) {
                return currentSong
            }

            if (!isShuffleEnabled) {
                val prevIndex = cycleIndex - 1
                return if (prevIndex >= 0) {
                    cycleIndex = prevIndex
                    lastPlayedSongId = originalQueue[cycleIndex].id.value
                    originalQueue[cycleIndex]
                } else if (repeatMode == RepeatMode.REPEAT_ALL) {
                    cycleIndex = originalQueue.lastIndex
                    lastPlayedSongId = originalQueue[cycleIndex].id.value
                    originalQueue[cycleIndex]
                } else {
                    cycleIndex = 0
                    lastPlayedSongId = originalQueue.firstOrNull()?.id?.value
                    originalQueue.firstOrNull()
                }
            } else {
                if (cycleIndex > 0) {
                    cycleIndex--
                    lastPlayedSongId = currentCycle[cycleIndex].id.value
                    return currentCycle[cycleIndex]
                } else {
                    // At start of cycle: replay first or loop to end if repeat all
                    if (repeatMode == RepeatMode.REPEAT_ALL && currentCycle.isNotEmpty()) {
                        cycleIndex = currentCycle.lastIndex
                        lastPlayedSongId = currentCycle[cycleIndex].id.value
                        return currentCycle[cycleIndex]
                    }
                    return currentSong ?: currentCycle.firstOrNull()
                }
            }
        }
    }

    fun addSong(song: Song) {
        synchronized(lock) {
            originalQueue.add(song)
            if (isShuffleEnabled) {
                // Add to remaining unplayed portion of current cycle
                val insertPos = if (cycleIndex + 1 <= currentCycle.size) {
                    random.nextInt(cycleIndex + 1, currentCycle.size + 1)
                } else {
                    currentCycle.size
                }
                currentCycle.add(insertPos, song)
            }
        }
    }

    fun appendUniqueSongs(songs: List<Song>): List<Song> {
        synchronized(lock) {
            if (songs.isEmpty()) return emptyList()
            val existingIds = originalQueue.mapTo(HashSet()) { canonicalKey(it) }
            val added = mutableListOf<Song>()
            for (song in songs) {
                val key = canonicalKey(song)
                if (existingIds.add(key)) {
                    originalQueue.add(song)
                    if (isShuffleEnabled) {
                        currentCycle.add(song)
                    }
                    added.add(song)
                }
            }
            return added
        }
    }

    fun replaceSongByMediaId(expectedMediaId: String, replacement: Song): Boolean {
        synchronized(lock) {
            var replaced = false
            val origIdx = if (!isShuffleEnabled && cycleIndex in originalQueue.indices &&
                originalQueue[cycleIndex].id.value == expectedMediaId
            ) {
                cycleIndex
            } else {
                originalQueue.indexOfFirst { it.id.value == expectedMediaId }
            }
            if (origIdx >= 0) {
                originalQueue[origIdx] = replacement
                replaced = true
            }
            val cycleIdx = if (isShuffleEnabled && cycleIndex in currentCycle.indices &&
                currentCycle[cycleIndex].id.value == expectedMediaId
            ) {
                cycleIndex
            } else {
                currentCycle.indexOfFirst { it.id.value == expectedMediaId }
            }
            if (cycleIdx >= 0) {
                currentCycle[cycleIdx] = replacement
                replaced = true
            }
            if (replaced && lastPlayedSongId == expectedMediaId) {
                lastPlayedSongId = replacement.id.value
            }
            return replaced
        }
    }

    fun replaceOrderPreservingActive(newOrder: List<Song>, activeMediaId: String?): Boolean {
        synchronized(lock) {
            if (newOrder.isEmpty()) return false
            originalQueue = newOrder.toMutableList()
            if (!isShuffleEnabled) {
                currentCycle = newOrder.toMutableList()
                cycleIndex = if (activeMediaId != null) {
                    originalQueue.indexOfFirst { it.id.value == activeMediaId }.let { idx ->
                        if (idx >= 0) idx else cycleIndex.coerceIn(0, originalQueue.lastIndex)
                    }
                } else {
                    cycleIndex.coerceIn(0, originalQueue.lastIndex)
                }
                lastPlayedSongId = currentSong?.id?.value
            } else {
                val activeSong = activeMediaId?.let { id ->
                    currentCycle.firstOrNull { it.id.value == id }
                        ?: originalQueue.firstOrNull { it.id.value == id }
                }
                val activeKey = activeSong?.let { canonicalKey(it) }
                val newOrderKeys = newOrder.mapTo(HashSet()) { canonicalKey(it) }
                currentCycle.removeAll { canonicalKey(it) !in newOrderKeys && canonicalKey(it) != activeKey }
                val existingCycleKeys = currentCycle.mapTo(HashSet()) { canonicalKey(it) }
                for (song in newOrder) {
                    if (existingCycleKeys.add(canonicalKey(song))) {
                        currentCycle.add(song)
                    }
                }
                if (activeMediaId != null) {
                    val idx = currentCycle.indexOfFirst { it.id.value == activeMediaId }
                    if (idx >= 0) cycleIndex = idx
                }
                lastPlayedSongId = currentSong?.id?.value
            }
            return true
        }
    }

    private fun canonicalKey(song: Song): String {
        val pid = com.arclune.domain.provider.ProviderFormatter.canonicalProviderId(song.providerId)
        val ptid = song.providerTrackId?.trim()?.takeIf { it.isNotEmpty() }
        return if (pid.isNotEmpty() && ptid != null) "p:$pid:$ptid" else "id:${song.id.value}"
    }

    fun removeAt(index: Int): Song? {
        synchronized(lock) {
            val list = if (isShuffleEnabled) currentCycle else originalQueue
            if (index !in list.indices) return null
            val removed = list.removeAt(index)

            if (isShuffleEnabled) {
                originalQueue.removeAll { it.id.value == removed.id.value }
                if (cycleIndex >= index) {
                    cycleIndex = (cycleIndex - 1).coerceAtLeast(0)
                    if (currentCycle.isEmpty()) cycleIndex = -1
                }
            } else {
                currentCycle.removeAll { it.id.value == removed.id.value }
                if (cycleIndex >= index) {
                    cycleIndex = (cycleIndex - 1).coerceAtLeast(0)
                    if (originalQueue.isEmpty()) cycleIndex = -1
                }
            }
            lastPlayedSongId = currentSong?.id?.value
            return removed
        }
    }

    fun move(fromIndex: Int, toIndex: Int): Boolean {
        synchronized(lock) {
            val list = if (isShuffleEnabled) currentCycle else originalQueue
            if (fromIndex !in list.indices || toIndex !in list.indices) return false
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)

            if (cycleIndex == fromIndex) {
                cycleIndex = toIndex
            } else if (fromIndex < cycleIndex && toIndex >= cycleIndex) {
                cycleIndex--
            } else if (fromIndex > cycleIndex && toIndex <= cycleIndex) {
                cycleIndex++
            }
            lastPlayedSongId = currentSong?.id?.value
            return true
        }
    }

    fun clear() {
        synchronized(lock) {
            originalQueue.clear()
            currentCycle.clear()
            cycleIndex = -1
            lastPlayedSongId = null
        }
    }

    /**
     * Updates resolved URI/metadata for songs in-place without reordering,
     * re-shuffling, or resetting [cycleIndex].
     */
    fun updateResolvedSongsInPlace(resolvedSongs: List<Song>) {
        synchronized(lock) {
            if (resolvedSongs.isEmpty()) return
            val byId = resolvedSongs.associateBy { it.id.value }
            for (i in originalQueue.indices) {
                byId[originalQueue[i].id.value]?.let { originalQueue[i] = it }
            }
            for (i in currentCycle.indices) {
                byId[currentCycle[i].id.value]?.let { currentCycle[i] = it }
            }
        }
    }

    private fun fisherYatesShuffle(list: MutableList<Song>) {
        for (i in list.lastIndex downTo 1) {
            val j = random.nextInt(i + 1)
            val temp = list[i]
            list[i] = list[j]
            list[j] = temp
        }
    }
}
