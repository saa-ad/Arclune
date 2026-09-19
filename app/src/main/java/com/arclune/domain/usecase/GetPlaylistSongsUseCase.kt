package com.arclune.domain.usecase

import com.arclune.domain.model.Song
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetPlaylistSongsUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    operator fun invoke(playlistId: Long): Flow<List<Song>> =
        musicRepository.getPlaylistSongs(playlistId)
}
