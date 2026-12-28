package com.arclune.domain.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaylistContextScorerTest {

    private val analyzer = PlaylistContextAnalyzer()
    private val scorer = PlaylistContextScorer()

    @Test
    fun coherentGenreMatch_outranksUnrelatedGenre() {
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song("1", "Seed", "Artist A", genres = listOf("rock"), year = 2000)
            )
        )
        val rock = RecommendationTestData.song("2", "Candidate Rock", "Artist B", genres = listOf("rock"), year = 2000)
        val pop = RecommendationTestData.song("3", "Candidate Pop", "Artist C", genres = listOf("pop"), year = 2024)

        val rockScore = scorer.score(rock, context)
        val popScore = scorer.score(pop, context)

        assertThat(rockScore.score).isGreaterThan(popScore.score)
        assertThat(rockScore.reason).contains("similar style (rock)")
        assertThat(rockScore.score).isAtLeast(0.50f)
    }

    @Test
    fun multiSeedPlaylist_rewardsCandidatesSupportedByMoreSeeds() {
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song("1", "Seed One", "Artist A", genres = listOf("rock")),
                RecommendationTestData.song("2", "Seed Two", "Artist B", genres = listOf("rock"))
            )
        )
        val sharedGenre = RecommendationTestData.song(
            "3", "Genre Candidate", "Artist X", genres = listOf("rock")
        )
        val singleArtist = RecommendationTestData.song(
            "4", "Artist Candidate", "Artist A", album = "Different Album", genres = listOf("jazz")
        )

        val sharedResult = scorer.score(sharedGenre, context)
        val singleResult = scorer.score(singleArtist, context)

        assertThat(sharedResult.matchedCoreSeedCount).isEqualTo(2)
        assertThat(sharedResult.reason).contains("matches 2 playlist tracks")
        assertThat(singleResult.matchedCoreSeedCount).isEqualTo(1)
        assertThat(sharedResult.score).isGreaterThan(singleResult.score)
    }

    @Test
    fun outlierOnlyMatch_isExplicitlyFlaggedAndDownWeighted() {
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song("1", "Rock 1", "Artist A", genres = listOf("rock"), year = 2000),
                RecommendationTestData.song("2", "Rock 2", "Artist B", genres = listOf("rock"), year = 2000),
                RecommendationTestData.song("3", "Rock 3", "Artist C", genres = listOf("rock"), year = 2000),
                RecommendationTestData.song("4", "Rock 4", "Artist D", genres = listOf("rock"), year = 2000),
                RecommendationTestData.song("5", "Jazz 1", "Artist E", genres = listOf("jazz"), year = 2024)
            )
        )
        val coreCandidate = RecommendationTestData.song(
            "6", "Core Candidate", "Artist F", genres = listOf("rock"), year = 2000
        )
        val outlierCandidate = RecommendationTestData.song(
            "7", "Outlier Candidate", "Artist E", genres = listOf("jazz"), year = 2024
        )

        val coreResult = scorer.score(coreCandidate, context)
        val outlierResult = scorer.score(outlierCandidate, context)

        assertThat(outlierResult.outlierOnlyMatch).isTrue()
        assertThat(outlierResult.matchedCoreSeedCount).isEqualTo(0)
        assertThat(outlierResult.matchedOutlierSeedCount).isAtLeast(1)
        assertThat(coreResult.outlierOnlyMatch).isFalse()
        assertThat(coreResult.score).isGreaterThan(outlierResult.score)
    }

    @Test
    fun recordingVariantMismatch_isDownWeightedAndExplained() {
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song("1", "Song Name", "Artist A", genres = listOf("rock"))
            )
        )
        val studio = RecommendationTestData.song(
            "2", "Other Song", "Artist A", genres = listOf("rock")
        )
        val remix = RecommendationTestData.song(
            "3", "Other Song (Remix)", "Artist A", genres = listOf("rock")
        )

        val studioResult = scorer.score(studio, context)
        val remixResult = scorer.score(remix, context)

        assertThat(studioResult.score).isGreaterThan(remixResult.score)
        assertThat(remixResult.reason).contains("alternate version")
    }

    @Test
    fun sparseMetadata_usesKeywordFallbackAndHandlesMissingCandidateMetadata() {
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song("1", "Midnight Rain", "Unknown Artist")
            )
        )
        val keywordMatch = RecommendationTestData.song("2", "Midnight Rain", "Unknown Artist")
        val emptyMetadata = RecommendationTestData.song(
            id = "3",
            title = "Completely Different",
            artist = "Unknown Artist",
            album = "Unknown Album",
            durationMs = 0L
        )

        val keywordResult = scorer.score(keywordMatch, context)
        val emptyResult = scorer.score(emptyMetadata, context)

        assertThat(keywordResult.reason).contains("similar keywords")
        assertThat(keywordResult.score).isGreaterThan(0f)
        assertThat(keywordResult.score).isAtLeast(emptyResult.score)
        assertThat(emptyResult.score.isFinite()).isTrue()
        assertThat(emptyResult.score).isIn(com.google.common.collect.Range.closed(0f, 1f))
    }

    @Test
    fun artistAndAlbumAffinity_emitCompatibleReasonStrings() {
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song("1", "Seed", "Artist A", album = "Shared Album")
            )
        )
        val candidate = RecommendationTestData.song(
            "2", "Candidate", "Artist A", album = "Shared Album", durationMs = 205_000L
        )

        val result = scorer.score(candidate, context)

        assertThat(result.reason).contains("same artist")
        assertThat(result.reason).contains("same album")
    }
}
