package com.arclune.domain.usecase

import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

class CreatePlaylistUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(name: String): Long = musicRepository.createPlaylist(name)
}
