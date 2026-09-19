package com.arclune.domain.usecase

import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

class RenamePlaylistUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(playlistId: Long, newName: String) =
        musicRepository.renamePlaylist(playlistId, newName)
}
