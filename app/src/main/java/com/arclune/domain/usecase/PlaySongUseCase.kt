package com.arclune.domain.usecase

import com.arclune.domain.model.Song
import com.arclune.playback.PlaybackController
import javax.inject.Inject

class PlaySongUseCase @Inject constructor(
    private val playbackController: PlaybackController
) {
    suspend operator fun invoke(song: Song, queue: List<Song> = emptyList()) {
        if (queue.isNotEmpty()) {
            val startIndex = queue.indexOfFirst { it.id == song.id }.coerceAtLeast(0)
            playbackController.playQueue(queue, startIndex)
        } else {
            playbackController.play(song)
        }
    }
}
