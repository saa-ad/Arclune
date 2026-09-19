package com.arclune.domain.usecase

import com.arclune.core.model.MediaId
import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

class AddSongToPlaylistUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(playlistId: Long, songId: MediaId) =
        musicRepository.addSongToPlaylist(playlistId, songId)
}
