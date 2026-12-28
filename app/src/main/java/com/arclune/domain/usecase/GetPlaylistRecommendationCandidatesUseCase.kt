package com.arclune.domain.usecase

import com.arclune.domain.model.Song
import com.arclune.domain.recommendation.PlaylistContextAnalyzer
import com.arclune.domain.recommendation.PlaylistRecommendationCandidateSource
import com.arclune.domain.recommendation.RecommendationCandidateBatch
import com.arclune.domain.recommendation.RecommendationCandidateRequest
import javax.inject.Inject

/**
 * Retrieves bounded remote/local-catalog candidates for playlist recommendations.
 *
 * Analysis and candidate retrieval are kept separate from ranking: this use case
 * infers the playlist context, asks the candidate source for raw candidates, and
 * returns them to the recommendation engine (which performs exclusions, duplicate
 * collapsing, scoring, confidence, and diversity selection).
 */
class GetPlaylistRecommendationCandidatesUseCase @Inject constructor(
    private val candidateSource: PlaylistRecommendationCandidateSource
) {
    private val contextAnalyzer = PlaylistContextAnalyzer()

    suspend operator fun invoke(
        playlistSongs: List<Song>,
        emphasizedSong: Song? = null,
        limit: Int = DEFAULT_CANDIDATE_LIMIT,
        forceRefresh: Boolean = false
    ): RecommendationCandidateBatch {
        if (playlistSongs.isEmpty() || limit <= 0) {
            return RecommendationCandidateBatch(songs = emptyList())
        }
        val context = contextAnalyzer.analyze(playlistSongs, emphasizedSong)
        if (context.isEmpty) {
            return RecommendationCandidateBatch(songs = emptyList())
        }
        return candidateSource.retrieveCandidates(
            RecommendationCandidateRequest(
                context = context,
                limit = limit.coerceIn(1, MAX_CANDIDATE_LIMIT),
                forceRefresh = forceRefresh
            )
        )
    }

    companion object {
        const val DEFAULT_CANDIDATE_LIMIT = 24
        const val MAX_CANDIDATE_LIMIT = 40
    }
}
