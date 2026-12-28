package com.arclune.ui.player.roulette

import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song

/**
 * Bounded queue window displaying the spatial context [N-2, N-1, N, N+1, N+2] around the active track.
 *
 * Used by the 3D Coverflow roulette to render 5 visible items without loading or measuring the complete playback queue.
 */
data class QueueWindow(
    val farPrevious: Song? = null,
    val previous: Song?,
    val current: Song?,
    val next: Song?,
    val farNext: Song? = null,
    val farPreviousIndex: Int? = null,
    val previousIndex: Int? = null,
    val currentIndex: Int = -1,
    val nextIndex: Int? = null,
    val farNextIndex: Int? = null,
    val hasFarPrevious: Boolean = farPrevious != null,
    val hasPrevious: Boolean = previous != null,
    val hasNext: Boolean = next != null,
    val hasFarNext: Boolean = farNext != null
) {
    companion object {
        val Empty = QueueWindow(
            farPrevious = null,
            previous = null,
            current = null,
            next = null,
            farNext = null,
            farPreviousIndex = null,
            previousIndex = null,
            currentIndex = -1,
            nextIndex = null,
            farNextIndex = null
        )
    }
}

/**
 * Pure domain utility for calculating the 5-card queue window around the active track.
 *
 * Correctly handles:
 * - Empty queue: all entries null.
 * - Single-track queue: only current track populated, no adjacent peek covers.
 * - Multi-track queue: resolves [N-2, N-1, N, N+1, N+2] according to boundary conditions and [RepeatMode].
 * - RepeatMode.REPEAT_ALL: wraps around queue boundaries while avoiding duplicates if queue size < 4.
 */
object QueueWindowCalculator {

    fun computeWindow(
        queue: List<Song>,
        currentSong: Song?,
        repeatMode: RepeatMode = RepeatMode.OFF
    ): QueueWindow {
        if (queue.isEmpty() || currentSong == null) {
            return QueueWindow.Empty
        }
        val currentIndex = queue.indexOfFirst { it.id.value == currentSong.id.value }
        if (currentIndex < 0) {
            return QueueWindow.Empty
        }
        return computeWindow(queue, currentIndex, repeatMode)
    }

    fun computeWindow(
        queue: List<Song>,
        currentIndex: Int,
        repeatMode: RepeatMode = RepeatMode.OFF
    ): QueueWindow {
        if (queue.isEmpty() || currentIndex !in queue.indices) {
            return QueueWindow.Empty
        }

        val currentSong = queue[currentIndex]

        // Single-track queue: no peek covers, only center cover
        if (queue.size == 1) {
            return QueueWindow(
                farPrevious = null,
                previous = null,
                current = currentSong,
                next = null,
                farNext = null,
                farPreviousIndex = null,
                previousIndex = null,
                currentIndex = 0,
                nextIndex = null,
                farNextIndex = null
            )
        }

        // Multi-track queue: resolve previous (N-1)
        val prevIdx: Int? = when {
            currentIndex > 0 -> currentIndex - 1
            repeatMode == RepeatMode.REPEAT_ALL -> queue.lastIndex
            else -> null
        }
        val previousSong = prevIdx?.let { queue.getOrNull(it) }

        // Multi-track queue: resolve next (N+1)
        val nextIdx: Int? = when {
            currentIndex < queue.lastIndex -> currentIndex + 1
            repeatMode == RepeatMode.REPEAT_ALL -> 0
            else -> null
        }
        val nextSong = nextIdx?.let { queue.getOrNull(it) }

        // Multi-track queue: resolve farPrevious (N-2)
        val farPrevIdx: Int? = when {
            currentIndex >= 2 -> currentIndex - 2
            repeatMode == RepeatMode.REPEAT_ALL && queue.size >= 4 -> {
                (currentIndex - 2 + queue.size) % queue.size
            }
            else -> null
        }
        val farPreviousSong = farPrevIdx?.let { queue.getOrNull(it) }

        // Multi-track queue: resolve farNext (N+2)
        val farNextIdx: Int? = when {
            currentIndex + 2 <= queue.lastIndex -> currentIndex + 2
            repeatMode == RepeatMode.REPEAT_ALL && queue.size >= 4 -> {
                (currentIndex + 2) % queue.size
            }
            else -> null
        }
        val farNextSong = farNextIdx?.let { queue.getOrNull(it) }

        return QueueWindow(
            farPrevious = farPreviousSong,
            previous = previousSong,
            current = currentSong,
            next = nextSong,
            farNext = farNextSong,
            farPreviousIndex = farPrevIdx,
            previousIndex = prevIdx,
            currentIndex = currentIndex,
            nextIndex = nextIdx,
            farNextIndex = farNextIdx
        )
    }
}
