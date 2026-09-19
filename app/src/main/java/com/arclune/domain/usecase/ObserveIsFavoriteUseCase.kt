package com.arclune.domain.usecase

import com.arclune.core.model.MediaId
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class ObserveIsFavoriteUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    operator fun invoke(songId: MediaId): Flow<Boolean> =
        musicRepository.observeIsFavorite(songId)
}
