package com.arclune.domain.usecase

import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.Song
import com.arclune.domain.repository.LyricsRepository
import javax.inject.Inject

/**
 * Retrieves synchronized lyrics for a [Song].
 *
 * Acts as the single domain entry-point for lyrics access, keeping ViewModels
 * free of direct repository dependencies and following the use-case pattern
 * established in Phases 2–3.
 */
class GetLyricsUseCase @Inject constructor(
    private val lyricsRepository: LyricsRepository
) {
    suspend operator fun invoke(song: Song): List<LyricsLine> {
        return lyricsRepository.getLyrics(song)
    }
}
