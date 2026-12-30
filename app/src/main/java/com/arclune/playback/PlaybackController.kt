package com.arclune.playback

import com.arclune.domain.model.PlaybackContext
import com.arclune.domain.model.PlaybackFailureCategory
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Song
import kotlinx.coroutines.flow.StateFlow

interface PlaybackController {
    val playbackState: StateFlow<PlaybackState>
    val queueFlow: StateFlow<List<Song>> get() = EmptyQueueFlow
    val playbackContextFlow: StateFlow<PlaybackContext> get() = EmptyContextFlow
    val contextGeneration: Long get() = 0L

    suspend fun play(song: Song)
    suspend fun play(song: Song, context: PlaybackContext) {
        play(song)
    }
    suspend fun playQueue(songs: List<Song>, startIndex: Int = 0)
    suspend fun playQueue(songs: List<Song>, startIndex: Int, playlistId: Long?) {
        setPlaylistAttribution(playlistId)
        playQueue(songs, startIndex)
    }
    suspend fun playQueue(songs: List<Song>, startIndex: Int, context: PlaybackContext) {
        playQueue(songs, startIndex, context.playlistId)
    }
    suspend fun playQueueShuffled(
        songs: List<Song>,
        startIndex: Int,
        context: PlaybackContext = PlaybackContext.None
    ) {
        setShuffleModeEnabled(true)
        playQueue(songs, startIndex, context)
    }
    /**
     * Upgrades the currently active track (e.g., preview → full version) while preserving
     * queue sequence, context provenance, and playback position when the active song still
     * matches [expectedSongId]. Returns true if applied, false if stale/superseded.
     */
    suspend fun replaceActiveSongPreservingPosition(
        expectedSongId: String,
        replacement: Song,
        positionMs: Long,
        resumePlayback: Boolean = true
    ): Boolean = false
    /**
     * Reflects a persisted playlist reorder in the active queue when playback currently
     * belongs to [playlistId], without restarting, seeking, or interrupting the active track.
     */
    suspend fun refreshPlaybackContextQueue(playlistId: Long, updatedSongs: List<Song>) {}
    /**
     * Appends similar-song recommendations only if [expectedGeneration] and [expectedSeedSongId]
     * still own an auto-recommendation-eligible single-song queue.
     */
    fun appendRecommendationsIfContextMatches(
        expectedGeneration: Long,
        expectedSeedSongId: String,
        recommendations: List<Song>
    ): Boolean = false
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
    fun scheduleArtworkPreload(queue: List<Song>, index: Int) {}
    fun removeQueueItem(index: Int) {}
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {}
    fun clearQueue() {}
    fun retryFailedPlayback() {}
    fun clearError() {}
    fun beginExternalResolution(song: Song) {}
    fun beginExternalResolutionWithToken(song: Song): Long {
        beginExternalResolution(song)
        return 0L
    }
    fun failExternalResolution(
        song: Song,
        category: PlaybackFailureCategory = PlaybackFailureCategory.RESOLVER_ERROR,
        retryable: Boolean = true
    ) {}
    fun failExternalResolution(
        requestId: Long,
        song: Song,
        category: PlaybackFailureCategory = PlaybackFailureCategory.RESOLVER_ERROR,
        retryable: Boolean = true
    ) {
        failExternalResolution(song, category, retryable)
    }

    companion object {
        private val EmptyQueueFlow: StateFlow<List<Song>> =
            kotlinx.coroutines.flow.MutableStateFlow(emptyList())
        private val EmptyContextFlow: StateFlow<PlaybackContext> =
            kotlinx.coroutines.flow.MutableStateFlow(PlaybackContext.None)
    }
}
