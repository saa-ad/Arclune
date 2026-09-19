package com.arclune.domain.usecase

import com.arclune.domain.model.Playlist
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject

class GetPlaylistsUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    operator fun invoke(): Flow<List<Playlist>> = musicRepository.getPlaylists()
}
