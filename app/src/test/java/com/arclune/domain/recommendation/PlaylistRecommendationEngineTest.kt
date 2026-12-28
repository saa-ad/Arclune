package com.arclune.domain.recommendation

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock

class PlaylistRecommendationEngineTest {

    private lateinit var engine: PlaylistRecommendationEngine
    private val dummyUri: Uri = mock(Uri::class.java)

    private fun createSong(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        durationMs: Long = 200_000L,
        lyricsUri: Uri? = null,
        genres: List<String> = emptyList()
    ): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            source = SongSource.DEVICE,
            uri = dummyUri,
            lyricsUri = lyricsUri,
            genres = genres
        )
    }

    @Before
    fun setUp() {
        engine = PlaylistRecommendationEngine()
    }

    @Test
    fun strictExclusion_neverRecommendsSongsAlreadyInPlaylist() {
        val song1 = createSong("1", "Tum Hi Ho", "Arijit Singh", "Aashiqui 2")
        val song2 = createSong("2", "Channa Mereya", "Arijit Singh", "Ae Dil Hai Mushkil")
        val playlist = listOf(song1, song2)

        val candidatePool = listOf(
            song1, // in playlist
            song2, // in playlist
            createSong("3", "Ae Dil Hai Mushkil", "Arijit Singh", "Ae Dil Hai Mushkil"),
            createSong("4", "Kal Ho Naa Ho", "Sonu Nigam", "Kal Ho Naa Ho")
        )

        val recommendations = engine.generateRecommendations(playlist, candidatePool, limit = 5)

        val recommendedIds = recommendations.map { it.song.id.value }
        assertThat(recommendedIds).doesNotContain("1")
        assertThat(recommendedIds).doesNotContain("2")
        assertThat(recommendedIds).contains("3")
    }

    @Test
    fun multiFactorScoring_ranksSameArtistAndAlbumHigher() {
        val playlist = listOf(
            createSong("1", "Photograph", "Ed Sheeran", "X")
        )

        val sameArtistAndAlbum = createSong("2", "Thinking Out Loud", "Ed Sheeran", "X")
        val sameArtistDiffAlbum = createSong("3", "Shape of You", "Ed Sheeran", "Divide")
        val differentArtist = createSong("4", "Blinding Lights", "The Weeknd", "After Hours")

        val pool = listOf(differentArtist, sameArtistDiffAlbum, sameArtistAndAlbum)
        val recommendations = engine.generateRecommendations(playlist, pool, limit = 3)

        // Top recommendation should be Ed Sheeran + X (+0.35 + +0.20)
        assertThat(recommendations.first().song.id.value).isEqualTo("2")
        // Second should be Ed Sheeran (+0.35)
        assertThat(recommendations[1].song.id.value).isEqualTo("3")
    }

    @Test
    fun fingerprintCaching_returnsCachedResultsWhenPlaylistUnchanged() {
        val playlist = listOf(
            createSong("1", "Song A", "Artist 1"),
            createSong("2", "Song B", "Artist 2")
        )
        val pool = listOf(
            createSong("3", "Song C", "Artist 1"),
            createSong("4", "Song D", "Artist 2")
        )

        val first = engine.generateRecommendations(playlist, pool)
        val second = engine.generateRecommendations(playlist, pool)

        assertThat(first).isEqualTo(second)
    }

    @Test
    fun dynamicRefresh_updatesWhenPlaylistContentChanges() {
        val song1 = createSong("1", "Song A", "Artist 1")
        val song2 = createSong("2", "Song B", "Artist 2")
        val pool = listOf(
            createSong("3", "Song C", "Artist 1"),
            createSong("4", "Song D", "Artist 3")
        )

        val fp1 = engine.computeFingerprint(listOf(song1))
        val fp2 = engine.computeFingerprint(listOf(song1, song2))

        assertThat(fp1).isNotEqualTo(fp2)
    }

    @Test
    fun artistDiversityCap_limitsToAtMostTwoTracksPerArtist() {
        val playlist = listOf(
            createSong("1", "Photograph", "Ed Sheeran", "X")
        )

        val pool = listOf(
            createSong("2", "Shape of You", "Ed Sheeran", "Divide"),
            createSong("3", "Thinking Out Loud", "Ed Sheeran", "X"),
            createSong("4", "Perfect", "Ed Sheeran", "Divide"),
            createSong("5", "Castle on the Hill", "Ed Sheeran", "Divide"),
            createSong("6", "Blinding Lights", "The Weeknd", "After Hours"),
            createSong("7", "Save Your Tears", "The Weeknd", "After Hours")
        )

        val recommendations = engine.generateRecommendations(playlist, pool, limit = 4)

        // At most 2 songs by Ed Sheeran in the top recommendations
        val edSheeranCount = recommendations.count { it.song.artist == "Ed Sheeran" }
        assertThat(edSheeranCount).isAtMost(2)
        // Must include diverse artists (e.g., The Weeknd)
        val otherArtists = recommendations.map { it.song.artist }.toSet()
        assertThat(otherArtists).contains("The Weeknd")
    }

    @Test
    fun cacheIsolation_separatesDifferentCandidatePoolsAndLimitsForSamePlaylist() {
        val playlist = listOf(
            createSong("1", "Seed", "Ed Sheeran", "Divide")
        )
        val poolA = listOf(
            createSong("2", "Track A", "Ed Sheeran", "Divide"),
            createSong("3", "Track B", "The Weeknd", "After Hours")
        )
        val poolB = listOf(
            createSong("4", "Track C", "Ed Sheeran", "X"),
            createSong("5", "Track D", "Coldplay", "Parachutes")
        )

        val recsA = engine.generateRecommendations(playlist, poolA, limit = 2)
        val recsB = engine.generateRecommendations(playlist, poolB, limit = 2)
        val recsALimit1 = engine.generateRecommendations(playlist, poolA, limit = 1)

        assertThat(recsA.map { it.song.id.value }).containsExactly("2", "3").inOrder()
        assertThat(recsB.map { it.song.id.value }).containsExactly("4", "5").inOrder()
        assertThat(recsALimit1.map { it.song.id.value }).containsExactly("2")
    }

    @Test
    fun confidence_highForSameArtistAndAlbum() {
        val playlist = listOf(
            createSong("1", "Photograph", "Ed Sheeran", "X")
        )
        val sameArtistAndAlbum = createSong("2", "Thinking Out Loud", "Ed Sheeran", "X")
        val differentArtist = createSong("4", "Blinding Lights", "The Weeknd", "After Hours")

        val pool = listOf(differentArtist, sameArtistAndAlbum)
        val recommendations = engine.generateRecommendations(playlist, pool, limit = 2)

        val highConfidence = recommendations.find { it.song.id.value == "2" }
        assertThat(highConfidence).isNotNull()
        assertThat(highConfidence!!.confidence).isEqualTo(RecommendationConfidence.HIGH)
    }

    @Test
    fun confidence_highForSameArtistAndGenre() {
        val playlist = listOf(
            createSong("1", "Song A", "Artist 1", "Album 1")
        )
        val sameArtistAndGenre = createSong("2", "Song B", "Artist 1", "Album 2")

        val pool = listOf(sameArtistAndGenre)
        val recommendations = engine.generateRecommendations(playlist, pool, limit = 1)

        val match = recommendations.find { it.song.id.value == "2" }
        assertThat(match).isNotNull()
        assertThat(match!!.confidence).isEqualTo(RecommendationConfidence.HIGH)
    }

    @Test
    fun confidence_notHighForNoArtistMatch() {
        val playlist = listOf(
            createSong("1", "Song A", "Artist 1", "Album 1", lyricsUri = dummyUri)
        )
        val noArtistMatch = createSong("2", "Xyzzy Totally Different", "Artist 2", "Album 2", durationMs = 10_000L, lyricsUri = null)

        val pool = listOf(noArtistMatch)
        val recommendations = engine.generateRecommendations(playlist, pool, limit = 1)

        val match = recommendations.find { it.song.id.value == "2" }
        assertThat(match).isNotNull()
        // No shared genre, artist, duration, or lyrics -> score well below 0.50
        assertThat(match!!.confidence).isNotEqualTo(RecommendationConfidence.HIGH)
    }

    @Test
    fun confidence_hasReasonWhenScoringFactorsPresent() {
        val playlist = listOf(
            createSong("1", "Photograph", "Ed Sheeran", "X")
        )
        val sameArtistAndAlbum = createSong("2", "Thinking Out Loud", "Ed Sheeran", "X")

        val pool = listOf(sameArtistAndAlbum)
        val recommendations = engine.generateRecommendations(playlist, pool, limit = 1)

        val rec = recommendations.firstOrNull()
        assertThat(rec).isNotNull()
        assertThat(rec!!.reason).isNotEmpty()
    }
}
