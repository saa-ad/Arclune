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
        try {
            invokeOrThrow(song, queue)
        } catch (e: Exception) {
            Log.w("PlaySongUseCase", "Play request failed for ${song.id.value}", e)
        }
    }

    private suspend fun invokeOrThrow(song: Song, queue: List<Song>) {
        if (queue.isNotEmpty()) {
            val index = queue.indexOfFirst { it.id == song.id }
            val startIndex = if (index >= 0) {
                index
            } else {
                val matchByProviderTrackId = if (!song.providerTrackId.isNullOrBlank()) {
                    queue.indexOfFirst { it.providerTrackId == song.providerTrackId }
                } else -1

                if (matchByProviderTrackId >= 0) {
                    matchByProviderTrackId
                } else {
                    val matchByMetadata = queue.indexOfFirst {
                        it.title == song.title && it.artist == song.artist
                    }
                    if (matchByMetadata >= 0) {
                        matchByMetadata
                    } else {
                        playbackController.play(song)
                        return
                    }
                }
            }
            playbackController.playQueue(queue, startIndex)
        } else {
            playbackController.play(song)
        }
    }
}
