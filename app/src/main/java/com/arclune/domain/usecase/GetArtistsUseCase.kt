package com.arclune.domain.usecase

import com.arclune.domain.model.Artist
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetArtistsUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    operator fun invoke(): Flow<List<Artist>> = musicRepository.getArtists()
}
