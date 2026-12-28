package com.arclune.domain.usecase

import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistIdentity
import com.arclune.domain.recommendation.PlaylistRecommendationCandidateSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.recommendation.RecommendationCandidateBatch
import com.arclune.domain.recommendation.RecommendationCandidateRequest
import com.arclune.domain.recommendation.RecommendationTestData
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class GetPlaylistRecommendationCandidatesUseCaseTest {

    @Test
    fun emptyPlaylist_returnsEmptyWithoutCallingSource() = runTest {
        var calls = 0
        val source = object : PlaylistRecommendationCandidateSource {
            override suspend fun retrieveCandidates(
                request: RecommendationCandidateRequest
            ): RecommendationCandidateBatch {
                calls++
                return RecommendationCandidateBatch(songs = emptyList())
            }
        }
        val useCase = GetPlaylistRecommendationCandidatesUseCase(source)

        val result = useCase(emptyList())

        assertThat(result.songs).isEmpty()
        assertThat(calls).isEqualTo(0)
    }

    @Test
    fun passesInferredContextAndClampsLimit() = runTest {
        var captured: RecommendationCandidateRequest? = null
        val remoteSong = RecommendationTestData.song(
            id = "online:jiosaavn:r1",
            title = "Remote Song",
            artist = "Artist X",
            providerId = "jiosaavn",
            providerTrackId = "r1",
            source = SongSource.ARCLUNE_DOWNLOAD
        )
        val source = object : PlaylistRecommendationCandidateSource {
            override suspend fun retrieveCandidates(
                request: RecommendationCandidateRequest
            ): RecommendationCandidateBatch {
                captured = request
                return RecommendationCandidateBatch(songs = listOf(remoteSong))
            }
        }
        val useCase = GetPlaylistRecommendationCandidatesUseCase(source)
        val playlist = listOf(
            RecommendationTestData.song("1", "Rock One", "Artist A", genres = listOf("rock")),
            RecommendationTestData.song("2", "Rock Two", "Artist B", genres = listOf("rock"))
        )

        val result = useCase(playlist, limit = 999, forceRefresh = true)

        assertThat(result.songs).containsExactly(remoteSong)
        assertThat(captured).isNotNull()
        assertThat(captured!!.context.identity).isEqualTo(PlaylistIdentity.COHERENT)
        assertThat(captured!!.context.dominantGenre).isEqualTo("rock")
        assertThat(captured!!.limit).isEqualTo(GetPlaylistRecommendationCandidatesUseCase.MAX_CANDIDATE_LIMIT)
        assertThat(captured!!.forceRefresh).isTrue()
    }

    @Test
    fun remoteCandidatesAreRankedByTheSameContextAwareEngine() = runTest {
        val playlist = listOf(
            RecommendationTestData.song("1", "Rock One", "Artist A", genres = listOf("rock"), year = 2000),
            RecommendationTestData.song("2", "Rock Two", "Artist B", genres = listOf("rock"), year = 2001)
        )
        val rockRemote = RecommendationTestData.song(
            id = "online:jiosaavn:rock",
            title = "Remote Rock",
            artist = "Artist X",
            genres = listOf("rock"),
            year = 2000,
            durationMs = 200_000L,
            providerId = "jiosaavn",
            providerTrackId = "rock",
            source = SongSource.ARCLUNE_DOWNLOAD
        )
        val unrelatedRemote = RecommendationTestData.song(
            id = "online:jiosaavn:jazz",
            title = "Remote Jazz",
            artist = "Artist Y",
            genres = listOf("jazz"),
            year = 2024,
            durationMs = 60_000L,
            providerId = "jiosaavn",
            providerTrackId = "jazz",
            source = SongSource.ARCLUNE_DOWNLOAD
        )
        val source = object : PlaylistRecommendationCandidateSource {
            override suspend fun retrieveCandidates(
                request: RecommendationCandidateRequest
            ): RecommendationCandidateBatch = RecommendationCandidateBatch(
                songs = listOf(unrelatedRemote, rockRemote),
                queries = listOf("artist a", "rock")
            )
        }
        val useCase = GetPlaylistRecommendationCandidatesUseCase(source)
        val engine = PlaylistRecommendationEngine()

        val batch = useCase(playlist)
        val ranked = engine.generateRecommendations(playlist, batch.songs, limit = 2)

        assertThat(ranked.map { it.song.id.value }).containsExactly(
            "online:jiosaavn:rock",
            "online:jiosaavn:jazz"
        ).inOrder()
        assertThat(ranked.first().score).isGreaterThan(ranked[1].score)
    }
}
