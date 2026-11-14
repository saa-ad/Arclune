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
        lyricsUri: Uri? = null
    ): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            source = SongSource.DEVICE,
            uri = dummyUri,
            lyricsUri = lyricsUri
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

        val recommendedIds = recommendations.map { it.id.value }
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
        assertThat(recommendations.first().id.value).isEqualTo("2")
        // Second should be Ed Sheeran (+0.35)
        assertThat(recommendations[1].id.value).isEqualTo("3")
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
        val edSheeranCount = recommendations.count { it.artist == "Ed Sheeran" }
        assertThat(edSheeranCount).isAtMost(2)
        // Must include diverse artists (e.g., The Weeknd)
        val otherArtists = recommendations.map { it.artist }.toSet()
        assertThat(otherArtists).contains("The Weeknd")
    }
}
