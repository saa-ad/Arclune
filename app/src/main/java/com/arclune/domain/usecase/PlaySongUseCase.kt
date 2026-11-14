package com.arclune.domain.usecase

import android.util.Log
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
    suspend operator fun invoke(song: Song, queue: List<Song> = emptyList()) {
        invoke(song, queue, null)
    }

    suspend operator fun invoke(song: Song, queue: List<Song>, playlistId: Long?) {
        try {
            invokeOrThrow(song, queue, playlistId)
        } catch (e: Exception) {
            Log.w("PlaySongUseCase", "Play request failed for ${song.id.value}", e)
        }
    }

    private suspend fun invokeOrThrow(song: Song, queue: List<Song>, playlistId: Long?) {
        if (queue.isNotEmpty()) {
            val index = queue.indexOfFirst { it.id == song.id }
            val startIndex = if (index >= 0) {
                index
            } else {
                // 1. Match by composite provider identity (providerId + providerTrackId)
                val matchByComposite = if (!song.providerId.isNullOrBlank() && !song.providerTrackId.isNullOrBlank()) {
                    queue.indexOfFirst {
                        it.providerId.equals(song.providerId, ignoreCase = true) &&
                        it.providerTrackId == song.providerTrackId
                    }
                } else -1

                if (matchByComposite >= 0) {
                    matchByComposite
                } else {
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
                    if (metadataMatches.size == 1) {
                        metadataMatches.first()
                    } else {
                        // Ambiguous or not found in queue: play the exact selected song standalone.
                        // NEVER silently substitute an adjacent/neighboring song.
                        playbackController.play(song)
                        return
                    }
                }
            }
            if (playlistId != null) {
                playbackController.setPlaylistAttribution(playlistId)
            }
            playbackController.playQueue(queue, startIndex)
        } else {
            playbackController.play(song)
        }
    }
}
