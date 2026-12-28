package com.arclune.domain.recommendation

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlaylistContextAnalyzerTest {

    private val analyzer = PlaylistContextAnalyzer()

    @Test
    fun emptyPlaylist_isEmptyContext() {
        val context = analyzer.analyze(emptyList())

        assertThat(context.identity).isEqualTo(PlaylistIdentity.EMPTY)
        assertThat(context.isEmpty).isTrue()
        assertThat(context.seeds).isEmpty()
        assertThat(context.era).isNull()
    }

    @Test
    fun coherentPlaylist_aggregatesDominantGenre() {
        val songs = listOf(
            RecommendationTestData.song("1", "Song A", "Artist A", genres = listOf("rock")),
            RecommendationTestData.song("2", "Song B", "Artist B", genres = listOf("rock")),
            RecommendationTestData.song("3", "Song C", "Artist C", genres = listOf("rock")),
            RecommendationTestData.song("4", "Song D", "Artist D", genres = listOf("rock", "indie"))
        )

        val context = analyzer.analyze(songs)

        assertThat(context.identity).isEqualTo(PlaylistIdentity.COHERENT)
        assertThat(context.dominantGenre).isEqualTo("rock")
        assertThat(context.genreWeights["rock"]).isEqualTo(4f)
        assertThat(context.genreWeights["indie"]).isEqualTo(1f)
        assertThat(context.genreCoverage).isEqualTo(1f)
        assertThat(context.identityReasons).isNotEmpty()
    }

    @Test
    fun mixedPlaylist_keepsMultipleGenreClusters() {
        val songs = listOf(
            RecommendationTestData.song("1", "Song A", "Artist A", genres = listOf("rock")),
            RecommendationTestData.song("2", "Song B", "Artist B", genres = listOf("jazz")),
            RecommendationTestData.song("3", "Song C", "Artist C", genres = listOf("classical")),
            RecommendationTestData.song("4", "Song D", "Artist D", genres = listOf("electronic"))
        )

        val context = analyzer.analyze(songs)

        assertThat(context.identity).isEqualTo(PlaylistIdentity.MIXED)
        assertThat(context.genreWeights.keys).containsExactly("rock", "jazz", "classical", "electronic")
        assertThat(context.identityReasons.first()).contains("multiple genre clusters")
    }

    @Test
    fun artistCenteredPlaylist_detectsDominantArtist() {
        val songs = listOf(
            RecommendationTestData.song("1", "Song A", "Artist A", genres = listOf("pop")),
            RecommendationTestData.song("2", "Song B", "Artist A", genres = listOf("pop")),
            RecommendationTestData.song("3", "Song C", "Artist A", genres = listOf("pop")),
            RecommendationTestData.song("4", "Song D", "Artist B", genres = listOf("pop"))
        )

        val context = analyzer.analyze(songs)

        assertThat(context.identity).isEqualTo(PlaylistIdentity.ARTIST_CENTERED)
        assertThat(context.dominantArtist).isEqualTo("artist a")
        assertThat(context.artistWeights["artist a"]).isEqualTo(3f)
        assertThat(context.identityReasons.first()).contains("artist a")
    }

    @Test
    fun periodPlaylist_clustersAroundEra() {
        val songs = listOf(
            RecommendationTestData.song("1", "Song A", "Artist A", genres = listOf("rock"), year = 1972),
            RecommendationTestData.song("2", "Song B", "Artist B", genres = listOf("rock"), year = 1974),
            RecommendationTestData.song("3", "Song C", "Artist C", genres = listOf("rock"), year = 1975),
            RecommendationTestData.song("4", "Song D", "Artist D", genres = listOf("rock"), year = 1976)
        )

        val context = analyzer.analyze(songs)

        assertThat(context.identity).isEqualTo(PlaylistIdentity.PERIOD)
        assertThat(context.era).isNotNull()
        assertThat(context.era!!.minYear).isEqualTo(1972)
        assertThat(context.era!!.maxYear).isEqualTo(1976)
        assertThat(context.era!!.spreadYears).isEqualTo(4)
        assertThat(context.era!!.centerYear).isWithin(0.1).of(1974.25)
    }

    @Test
    fun outlierPlaylist_downWeightsOutlierWithoutChangingDominantGenre() {
        val songs = listOf(
            RecommendationTestData.song("1", "Rock 1", "Artist A", genres = listOf("rock")),
            RecommendationTestData.song("2", "Rock 2", "Artist B", genres = listOf("rock")),
            RecommendationTestData.song("3", "Rock 3", "Artist C", genres = listOf("rock")),
            RecommendationTestData.song("4", "Rock 4", "Artist D", genres = listOf("rock")),
            RecommendationTestData.song("5", "Jazz 1", "Artist E", genres = listOf("jazz"))
        )

        val context = analyzer.analyze(songs)

        assertThat(context.identity).isEqualTo(PlaylistIdentity.COHERENT)
        assertThat(context.outlierSeedIndices).containsExactly(4)
        assertThat(context.seeds[4].isOutlier).isTrue()
        assertThat(context.seeds[4].weight).isLessThan(context.seeds[0].weight)
        assertThat(context.genreWeights["rock"]).isGreaterThan(context.genreWeights["jazz"] ?: 0f)
        assertThat(context.dominantGenre).isEqualTo("rock")
        assertThat(context.identityReasons.any { it.contains("outlier") }).isTrue()
    }

    @Test
    fun sparsePlaylist_reportsMissingMetadataWithoutFabrication() {
        val songs = listOf(
            RecommendationTestData.song("1", "Track One", "Unknown Artist", album = "Unknown Album"),
            RecommendationTestData.song("2", "Track Two", "Unknown Artist", album = "Unknown Album"),
            RecommendationTestData.song("3", "Track Three", "Unknown Artist", album = "Unknown Album")
        )

        val context = analyzer.analyze(songs)

        assertThat(context.identity).isEqualTo(PlaylistIdentity.SPARSE)
        assertThat(context.genreWeights).isEmpty()
        assertThat(context.artistWeights).isEmpty()
        assertThat(context.genreCoverage).isEqualTo(0f)
        assertThat(context.metadataCoverage).isEqualTo(0f)
        assertThat(context.era).isNull()
    }

    @Test
    fun placeholderGenresAreIgnoredAsMissingMetadata() {
        val songs = listOf(
            RecommendationTestData.song("1", "Track One", "Unknown Artist", genres = listOf("Unknown")),
            RecommendationTestData.song("2", "Track Two", "Unknown Artist", genres = listOf("uncategorized"))
        )

        val context = analyzer.analyze(songs)

        assertThat(context.identity).isEqualTo(PlaylistIdentity.SPARSE)
        assertThat(context.genreWeights).isEmpty()
    }

    @Test
    fun emphasizedSong_receivesHigherSeedWeight() {
        val first = RecommendationTestData.song("1", "Current", "Artist A", genres = listOf("rock"))
        val second = RecommendationTestData.song("2", "Next", "Artist B", genres = listOf("rock"))

        val context = analyzer.analyze(listOf(first, second), emphasizedSong = first)

        assertThat(context.seeds.first { it.song.id == first.id }.weight).isEqualTo(2f)
        assertThat(context.seeds.first { it.song.id == second.id }.weight).isEqualTo(1f)
    }
}
