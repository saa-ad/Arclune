package com.arclune.domain.usecase

import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import javax.inject.Inject

class GetFavoriteSongsUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    operator fun invoke(): Flow<List<Song>> =
        combine(
            musicRepository.getFavoriteSongIds(),
            musicRepository.getSongs()
        ) { favIds, songs ->
            if (favIds.isEmpty()) emptyList()
            else {
                val favSet = favIds.map { it.value }.toSet()
                songs.filter { it.id.value in favSet }
            }
        }
}
