package com.arclune.domain.usecase

import com.arclune.domain.model.Song
import com.arclune.playback.PlaybackController
import javax.inject.Inject

class PlaySongUseCase @Inject constructor(
    private val playbackController: PlaybackController
) {
    suspend operator fun invoke(song: Song, queue: List<Song> = emptyList()) {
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
