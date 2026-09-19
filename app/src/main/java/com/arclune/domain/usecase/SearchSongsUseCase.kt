package com.arclune.domain.usecase

import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class SearchSongsUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    operator fun invoke(query: String): Flow<List<Song>> = musicRepository.searchSongs(query)
}
