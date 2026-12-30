package com.arclune.domain.usecase

import android.util.Log
import com.arclune.domain.model.PlaybackContext
import com.arclune.domain.model.Song
import com.arclune.playback.PlaybackController
import javax.inject.Inject

class PlaySongUseCase @Inject constructor(
    private val playbackController: PlaybackController
) {
    /**
     * Phase 1.2: play-request failures (e.g. controller connection loss while
     * the service restarts) are logged, never thrown. Several callers invoke
     * this from `viewModelScope.launch` without their own guard, where a throw
     * would crash the process on a routine tap. With controller reconnect in
     * place the failure is transient: the next tap rebuilds and plays.
     */
    fun beginExternalResolution(song: Song) {
        playbackController.beginExternalResolution(song)
    }

    suspend operator fun invoke(song: Song, queue: List<Song> = emptyList()) {
        invoke(song, queue, playlistId = null)
    }

    suspend operator fun invoke(song: Song, queue: List<Song>, playlistId: Long?) {
        val context = if (playlistId != null) {
            PlaybackContext.playlist(playlistId)
        } else {
            PlaybackContext.None
        }
        invoke(song, queue, context, selectedIndex = null)
    }

    suspend operator fun invoke(
        song: Song,
        queue: List<Song>,
        context: PlaybackContext,
        selectedIndex: Int? = null
    ) {
        try {
            invokeOrThrow(song, queue, context, selectedIndex)
        } catch (e: Exception) {
            Log.w("PlaySongUseCase", "Play request failed for ${song.id.value}", e)
        }
    }

    suspend fun playShuffled(
        queue: List<Song>,
        startIndex: Int? = null,
        playlistId: Long? = null,
        context: PlaybackContext = if (playlistId != null) PlaybackContext.playlist(playlistId) else PlaybackContext.None
    ) {
        if (queue.isEmpty()) return
        try {
            val resolvedStart = (startIndex ?: queue.indices.random()).coerceIn(0, queue.lastIndex)
            val effectiveContext = if (playlistId != null && context.playlistId == null) {
                context.copy(playlistId = playlistId)
            } else {
                context
            }
            playbackController.playQueueShuffled(queue, resolvedStart, effectiveContext)
        } catch (e: Exception) {
            Log.w("PlaySongUseCase", "Shuffled play request failed", e)
        }
    }

    private suspend fun invokeOrThrow(
        song: Song,
        queue: List<Song>,
        context: PlaybackContext,
        selectedIndex: Int?
    ) {
        if (queue.isNotEmpty()) {
            val startIndex = when {
                selectedIndex != null &&
                    selectedIndex in queue.indices &&
                    queue[selectedIndex].id == song.id -> selectedIndex
                else -> resolveStartIndex(song, queue)
            }
            if (startIndex < 0) {
                // Ambiguous or not found in queue: play the exact selected song standalone.
                // NEVER silently substitute an adjacent/neighboring song.
                playbackController.play(song)
                return
            }
            val hasRichContext =
                context.albumId != null ||
                    context.artistId != null ||
                    context.title != null ||
                    (context.type != com.arclune.domain.model.PlaybackContextType.NONE &&
                        context.type != com.arclune.domain.model.PlaybackContextType.PLAYLIST)
            when {
                hasRichContext -> {
                    playbackController.playQueue(queue, startIndex, context)
                }
                context.playlistId != null -> {
                    playbackController.playQueue(queue, startIndex, context.playlistId)
                }
                else -> {
                    playbackController.playQueue(queue, startIndex)
                }
            }
        } else {
            val hasRichSingleContext =
                context.type != com.arclune.domain.model.PlaybackContextType.NONE &&
                    context.type != com.arclune.domain.model.PlaybackContextType.SINGLE
            if (hasRichSingleContext) {
                playbackController.play(song, context)
            } else {
                playbackController.play(song)
            }
        }
    }

    private fun resolveStartIndex(song: Song, queue: List<Song>): Int {
        val exactIndex = queue.indexOfFirst { it.id == song.id }
        if (exactIndex >= 0) return exactIndex

        // 1. Match by composite provider identity (providerId + providerTrackId)
        if (!song.providerId.isNullOrBlank() && !song.providerTrackId.isNullOrBlank()) {
            val matchByComposite = queue.indexOfFirst {
                it.providerId.equals(song.providerId, ignoreCase = true) &&
                    it.providerTrackId == song.providerTrackId
            }
            if (matchByComposite >= 0) return matchByComposite
        }

        // 2. Only match by metadata if unambiguous (e.g. self-titled "Kaavish - Kaavish")
        val metadataMatches = queue.indices.filter { i ->
            val candidate = queue[i]
            val sameTitle = candidate.title.equals(song.title, ignoreCase = true)
            val sameArtist = candidate.artist.equals(song.artist, ignoreCase = true)
            if (!sameTitle || !sameArtist) return@filter false
            if (song.album.isNotBlank() && candidate.album.isNotBlank()) {
                candidate.album.equals(song.album, ignoreCase = true)
            } else {
                true
            }
        }
        return if (metadataMatches.size == 1) metadataMatches.first() else -1
    }
}
