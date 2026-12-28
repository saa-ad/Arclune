package com.arclune.domain.recommendation

import com.arclune.domain.model.Song
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test

class PlaylistRecommendationPhase7EngineTest {

    private lateinit var engine: PlaylistRecommendationEngine

    @Before
    fun setUp() {
        engine = PlaylistRecommendationEngine()
    }

    private fun song(
        id: String,
        title: String,
        artist: String,
        album: String = "Album $artist",
        genre: String? = null,
        year: Int = 0,
        durationMs: Long = 200_000L,
        providerId: String? = null,
        providerTrackId: String? = null,
        isrc: String? = null
    ): Song = RecommendationTestData.song(
        id = id,
        title = title,
        artist = artist,
        album = album,
        genres = listOfNotNull(genre),
        genre = genre,
        year = year,
        durationMs = durationMs,
        providerId = providerId,
        providerTrackId = providerTrackId,
        isrc = isrc
    )

    @Test
    fun coherentPlaylist_ranksGenreMatchAboveUnrelatedCandidate() {
        val playlist = listOf(
            song("1", "Rock One", "Artist A", genre = "rock", year = 2005),
            song("2", "Rock Two", "Artist B", genre = "rock", year = 2006),
            song("3", "Rock Three", "Artist C", genre = "rock", year = 2007)
        )
        val rockCandidate = song("4", "New Rock", "Artist X", genre = "rock", year = 2005)
        val discoCandidate = song("5", "Disco Night", "Artist Y", genre = "disco", year = 2020)

        val result = engine.generateRecommendations(
            playlist,
            listOf(discoCandidate, rockCandidate),
            limit = 2
        )

        assertThat(result.map { it.song.id.value }).containsExactly("4", "5").inOrder()
        assertThat(result.first().score).isGreaterThan(result[1].score)
        assertThat(result.first().reason).contains("similar style (rock)")
    }

    @Test
    fun crossProviderPlaylistDuplicate_isExcludedByNormalizedMetadata() {
        val playlistSeed = song(
            id = "1",
            title = "Same Song",
            artist = "Artist A",
            durationMs = 210_000L,
            providerId = "jiosaavn",
            providerTrackId = "js-1"
        )
        val crossProviderDuplicate = song(
            id = "2",
            title = "Same Song",
            artist = "Artist A",
            durationMs = 212_000L,
            providerId = "itunes",
            providerTrackId = "it-1"
        )
        val other = song("3", "Different Song", "Artist B", providerId = "itunes", providerTrackId = "it-2")

        val result = engine.generateRecommendations(
            listOf(playlistSeed),
            listOf(crossProviderDuplicate, other),
            limit = 5
        )

        assertThat(result.map { it.song.id.value }).containsExactly("3")
    }

    @Test
    fun playlistDuplicate_byIsrcIsExcludedEvenWhenTitlesDiffer() {
        val playlistSeed = song(
            id = "1",
            title = "Original Title",
            artist = "Artist A",
            providerId = "jiosaavn",
            providerTrackId = "js-1",
            isrc = "USABC1234567"
        )
        val duplicate = song(
            id = "2",
            title = "Alternate Metadata Title",
            artist = "Artist A",
            providerId = "audius",
            providerTrackId = "au-1",
            isrc = "US-ABC-1234567"
        )
        val other = song("3", "Other", "Artist A", providerId = "audius", providerTrackId = "au-2")

        val result = engine.generateRecommendations(listOf(playlistSeed), listOf(duplicate, other), limit = 5)

        assertThat(result.map { it.song.id.value }).containsExactly("3")
    }

    @Test
    fun alternateRecordingVariant_isNotMergedWithStudioRecordingButIsDownWeighted() {
        val seed = song("1", "My Song", "Artist A", genre = "rock")
        val studio = song("2", "Another Song", "Artist A", genre = "rock")
        val remix = song("3", "My Song (Remix)", "Artist A", genre = "rock")

        val result = engine.generateRecommendations(
            listOf(seed),
            listOf(studio, remix),
            limit = 2
        )

        assertThat(result.map { it.song.id.value }).containsExactly("2", "3").inOrder()
        assertThat(result.first { it.song.id.value == "3" }.reason).contains("alternate version")
        assertThat(result.first().score).isGreaterThan(result[1].score)
    }

    @Test
    fun candidateDeduplication_collapsesCrossProviderDuplicatesAndPrefersJioSaavnProvenance() {
        val seed = song("1", "Rock Seed", "Artist A", genre = "rock")
        val jiosaavn = song(
            id = "2",
            title = "Duplicate Track",
            artist = "Artist B",
            genre = "rock",
            providerId = "jiosaavn",
            providerTrackId = "js-dup",
            isrc = "USABC7654321"
        )
        val itunes = song(
            id = "3",
            title = "Duplicate Track",
            artist = "Artist B",
            genre = "rock",
            providerId = "itunes",
            providerTrackId = "it-dup",
            isrc = "USABC7654321"
        )
        val audius = song(
            id = "4",
            title = "Duplicate Track",
            artist = "Artist B",
            genre = "rock",
            providerId = "audius",
            providerTrackId = "au-dup",
            isrc = "USABC7654321"
        )

        val result = engine.generateRecommendations(
            listOf(seed),
            listOf(itunes, audius, jiosaavn),
            limit = 5
        )

        val duplicates = result.filter { it.song.title == "Duplicate Track" }
        assertThat(duplicates).hasSize(1)
        assertThat(duplicates.first().song.providerId).isEqualTo("jiosaavn")
        assertThat(duplicates.first().song.providerTrackId).isEqualTo("js-dup")
    }

    @Test
    fun outlierSeed_cannotDominateRecommendationsOverCoreContext() {
        val playlist = listOf(
            song("1", "Rock 1", "Artist A", genre = "rock", year = 2000),
            song("2", "Rock 2", "Artist B", genre = "rock", year = 2000),
            song("3", "Rock 3", "Artist C", genre = "rock", year = 2000),
            song("4", "Rock 4", "Artist D", genre = "rock", year = 2000),
            song("5", "Jazz Outlier", "Artist E", genre = "jazz", year = 2024)
        )
        val coreCandidate = song("6", "More Rock", "Artist F", genre = "rock", year = 2000)
        val outlierCandidate = song("7", "More Jazz", "Artist E", genre = "jazz", year = 2024)

        val result = engine.generateRecommendations(
            playlist,
            listOf(outlierCandidate, coreCandidate),
            limit = 2
        )

        assertThat(result.map { it.song.id.value }).containsExactly("6", "7").inOrder()
        assertThat(result.first().score).isGreaterThan(result[1].score)
        assertThat(result.first().confidence).isEqualTo(RecommendationConfidence.HIGH)
    }

    @Test
    fun sparseMetadataPlaylist_stillProducesDeterministicLowConfidenceResults() {
        val playlist = listOf(
            song("1", "Midnight Rain", "Unknown Artist", album = "Unknown Album", durationMs = 0L)
        )
        val keywordCandidate = song("2", "Midnight Rain", "Unknown Artist", album = "Unknown Album", durationMs = 0L)
        val unrelated = song("3", "Bright Sun", "Unknown Artist", album = "Unknown Album", durationMs = 0L)

        val first = engine.generateRecommendations(playlist, listOf(unrelated, keywordCandidate), limit = 2)
        val second = engine.generateRecommendations(playlist, listOf(unrelated, keywordCandidate), limit = 2)

        assertThat(first).isEqualTo(second)
        assertThat(first.map { it.song.id.value }).containsExactly("2", "3").inOrder()
        assertThat(first.first().reason).contains("similar keywords")
        assertThat(first.first().confidence).isEqualTo(RecommendationConfidence.LOW)
    }

    @Test
    fun tinyAndEmptyPlaylists_handleGracefully() {
        val single = listOf(song("1", "Only", "Artist A", genre = "pop"))
        val pool = listOf(song("2", "Next", "Artist A", genre = "pop"))

        assertThat(engine.generateRecommendations(emptyList(), pool)).isEmpty()
        assertThat(engine.generateRecommendations(single, emptyList())).isEmpty()
        assertThat(engine.generateRecommendations(single, pool, limit = 0)).isEmpty()
        assertThat(engine.generateRecommendations(single, pool, limit = 1)).hasSize(1)
    }

    @Test
    fun similarSongs_usesQueueContextAndExcludesQueueTracks() {
        val current = song("1", "Current", "Artist A", genre = "rock", year = 2000)
        val queued = song("2", "Queued", "Artist B", genre = "rock", year = 2000)
        val candidateMatchingContext = song("3", "Context Match", "Artist B", genre = "rock", year = 2000)
        val candidateMatchingCurrentOnly = song("4", "Current Artist", "Artist A", genre = "jazz", year = 2024)

        val result = engine.generateSimilarRecommendations(
            currentSong = current,
            playlistContextSongs = listOf(queued),
            candidatePool = listOf(current, queued, candidateMatchingContext, candidateMatchingCurrentOnly),
            limit = 5
        )

        assertThat(result.map { it.song.id.value }).containsExactly("3", "4").inOrder()
        assertThat(result.none { it.song.id.value == "1" || it.song.id.value == "2" }).isTrue()
        assertThat(result.first().score).isGreaterThan(result[1].score)
    }

    @Test
    fun artistDiversityCap_holdsForMultiSeedPlaylist() {
        val playlist = listOf(
            song("1", "Seed Rock", "Artist A", genre = "rock")
        )
        val pool = listOf(
            song("2", "A1", "Popular Artist", genre = "rock"),
            song("3", "A2", "Popular Artist", genre = "rock"),
            song("4", "A3", "Popular Artist", genre = "rock"),
            song("5", "B1", "Other Artist", genre = "rock")
        )

        val result = engine.generateRecommendations(playlist, pool, limit = 3)

        assertThat(result.count { it.song.artist == "Popular Artist" }).isAtMost(2)
        assertThat(result.map { it.song.artist }).contains("Other Artist")
    }

    @Test
    fun artistDiversityCap_backfillsWhenUniqueArtistsAreExhausted() {
        val playlist = listOf(
            song("1", "Seed Rock", "Artist A", genre = "rock")
        )
        val pool = listOf(
            song("2", "A1", "Popular Artist", genre = "rock"),
            song("3", "A2", "Popular Artist", genre = "rock"),
            song("4", "A3", "Popular Artist", genre = "rock"),
            song("5", "A4", "Popular Artist", genre = "rock")
        )

        val result = engine.generateRecommendations(playlist, pool, limit = 4)

        assertThat(result).hasSize(4)
        assertThat(result.map { it.song.id.value }).containsExactly("2", "3", "4", "5").inOrder()
    }
}
