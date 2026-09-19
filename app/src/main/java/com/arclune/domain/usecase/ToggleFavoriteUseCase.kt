package com.arclune.domain.usecase

import com.arclune.core.model.MediaId
import com.arclune.domain.repository.MusicRepository
import javax.inject.Inject

class ToggleFavoriteUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(songId: MediaId): Boolean =
        musicRepository.toggleFavorite(songId)
}
