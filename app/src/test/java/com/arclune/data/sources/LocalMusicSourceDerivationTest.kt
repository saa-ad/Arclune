package com.arclune.data.sources

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito

class LocalMusicSourceDerivationTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun song(
        id: String,
        title: String,
        artist: String,
        album: String,
        albumArtist: String? = null,
        trackNumber: Int = 1,
        discNumber: Int = 0,
        artworkUri: Uri? = null,
        year: Int = 2024
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = dummyUri,
        artworkUri = artworkUri,
        trackNumber = trackNumber,
        year = year,
        albumArtist = albumArtist,
        discNumber = discNumber
    )

    @Test
    fun deriveAlbums_normalizesCaseAndWhitespace_andPreservesSameTitleAcrossArtists() {
        val artQueen = Mockito.mock(Uri::class.java)
        val artJourney = Mockito.mock(Uri::class.java)

        val songs = listOf(
            song("q1", "Bohemian Rhapsody", "Queen", "  Greatest   Hits ", trackNumber = 1, artworkUri = artQueen),
            song("q2", "Killer Queen", "queen", "greatest hits", trackNumber = 2, artworkUri = artQueen),
            song("j1", "Don't Stop Believin'", "Journey", "Greatest Hits", trackNumber = 1, artworkUri = artJourney)
        )

        val albums = LocalMusicSource.deriveAlbums(songs)
        val grouped = LocalMusicSource.groupSongsByAlbumId(songs)

        assertThat(albums).hasSize(2)
        // Sorted deterministically by title then artist
        val journeyAlbum = albums[0]
        val queenAlbum = albums[1]

        assertThat(journeyAlbum.artist).isEqualTo("Journey")
        assertThat(journeyAlbum.songCount).isEqualTo(1)
        assertThat(queenAlbum.artist).isEqualTo("Queen")
        assertThat(queenAlbum.songCount).isEqualTo(2)
        assertThat(queenAlbum.id).isNotEqualTo(journeyAlbum.id)

        assertThat(grouped[queenAlbum.id.value]?.map { it.id.value }).containsExactly("q1", "q2").inOrder()
        assertThat(grouped[journeyAlbum.id.value]?.map { it.id.value }).containsExactly("j1")
    }

    @Test
    fun deriveAlbums_usesAlbumArtistPrecedenceAndFallback() {
        val songs = listOf(
            song(
                id = "t2",
                title = "Lose Yourself to Dance",
                artist = "Daft Punk feat. Pharrell",
                album = "Random Access Memories",
                albumArtist = "Daft Punk",
                trackNumber = 6
            ),
            song(
                id = "t1",
                title = "Give Life Back to Music",
                artist = "Daft Punk",
                album = "Random Access Memories",
                albumArtist = null,
                trackNumber = 1
            )
        )

        val albums = LocalMusicSource.deriveAlbums(songs)

        assertThat(albums).hasSize(1)
        assertThat(albums[0].artist).isEqualTo("Daft Punk")
        assertThat(albums[0].songCount).isEqualTo(2)
        assertThat(LocalMusicSource.groupSongsByAlbumId(songs)[albums[0].id.value]?.map { it.id.value })
            .containsExactly("t1", "t2")
            .inOrder()
    }

    @Test
    fun deriveAlbums_picksFirstNonNullArtworkAndTracksSortedDeterministically() {
        val validArt = Mockito.mock(Uri::class.java)
        val songs = listOf(
            song("untagged", "Hidden Track", "Band", "Echoes", trackNumber = 0, artworkUri = null),
            song("t3", "Track Three", "Band", "Echoes", trackNumber = 3, artworkUri = null),
            song("t2", "Track Two", "Band", "Echoes", trackNumber = 2, artworkUri = validArt)
        )

        val albums = LocalMusicSource.deriveAlbums(songs)
        val grouped = LocalMusicSource.groupSongsByAlbumId(songs)

        assertThat(albums).hasSize(1)
        assertThat(albums[0].artworkUri).isEqualTo(validArt)
        // Positive track numbers come first in numerical order, then trackNumber == 0
        assertThat(grouped[albums[0].id.value]?.map { it.id.value })
            .containsExactly("t2", "t3", "untagged")
            .inOrder()
    }

    @Test
    fun deriveAlbums_handlesMissingMetadataWithoutMergingUnrelatedArtists() {
        val songs = listOf(
            song("s1", "Demo 1", "Artist One", ""),
            song("s2", "Demo 2", "<unknown>", "<unknown>"),
            song("s3", "Demo 3", "Artist Two", "Unknown Album")
        )

        val albums = LocalMusicSource.deriveAlbums(songs)

        assertThat(albums).hasSize(3)
        assertThat(albums.map { it.title }.distinct()).containsExactly("Unknown Album")
        assertThat(albums.map { it.artist }).containsExactly("Artist One", "Artist Two", "Unknown Artist").inOrder()
    }

    @Test
    fun deriveArtists_normalizesKeysMatchesGroupLookupAndCountsCanonicalAlbums() {
        val songs = listOf(
            song("1", "Alpha", "  The   Weeknd ", "After Hours", trackNumber = 1),
            song("2", "Beta", "the weeknd", "after hours ", trackNumber = 2),
            song("3", "Gamma", "THE WEEKND", "Dawn FM", trackNumber = 1),
            song("4", "Delta", "<unknown>", "Compilation")
        )

        val artists = LocalMusicSource.deriveArtists(songs)
        val grouped = LocalMusicSource.groupSongsByArtistId(songs)

        assertThat(artists).hasSize(2)
        val weeknd = artists[0]
        val unknown = artists[1]

        assertThat(weeknd.name).isEqualTo("The Weeknd")
        assertThat(weeknd.songCount).isEqualTo(3)
        // Two case/whitespace variants of "After Hours" count as 1 album + "Dawn FM" = 2 albums
        assertThat(weeknd.albumCount).isEqualTo(2)
        assertThat(weeknd.id).isEqualTo(LocalMusicSource.canonicalArtistId("the weeknd"))
        assertThat(grouped[weeknd.id.value]?.map { it.id.value })
            .containsExactly("1", "2", "3")
            .inOrder()

        assertThat(unknown.name).isEqualTo("Unknown Artist")
        assertThat(unknown.songCount).isEqualTo(1)
    }

    @Test
    fun sortAlbumSongs_sortsByDiscThenTrack_andHandlesMissingOrInvalidMetadataDeterministically() {
        val songs = listOf(
            song("d2_t1", "Disc 2 Intro", "Artist", "Double LP", trackNumber = 1, discNumber = 2),
            song("d_missing_t1", "Unknown Disc Track 1", "Artist", "Double LP", trackNumber = 1, discNumber = 0),
            song("d_invalid_t2", "Negative Disc", "Artist", "Double LP", trackNumber = 2, discNumber = -1),
            song("d1_t_unnumbered_z", "Bonus B", "Artist", "Double LP", trackNumber = 0, discNumber = 1),
            song("d1_t2", "Disc 1 Second", "Artist", "Double LP", trackNumber = 2, discNumber = 1),
            song("d1_t1", "Disc 1 First", "Artist", "Double LP", trackNumber = 1, discNumber = 1),
            song("d1_t_unnumbered_a", "Bonus A", "Artist", "Double LP", trackNumber = -3, discNumber = 1),
            song("d2_t_missing", "Disc 2 Unnumbered", "Artist", "Double LP", trackNumber = 0, discNumber = 2)
        )

        val sortedIds = LocalMusicSource.sortAlbumSongs(songs).map { it.id.value }
        assertThat(sortedIds).containsExactly(
            "d1_t1",
            "d1_t2",
            "d1_t_unnumbered_a",
            "d1_t_unnumbered_z",
            "d2_t1",
            "d2_t_missing",
            "d_missing_t1",
            "d_invalid_t2"
        ).inOrder()
    }

    @Test
    fun deriveAlbums_doesNotMixSeparateEditionsOfSameAlbum() {
        val songs = listOf(
            song("orig_1", "Intro", "Artist", "Moonlight", trackNumber = 1, discNumber = 1),
            song("deluxe_1", "Intro", "Artist", "Moonlight (Deluxe Edition)", trackNumber = 1, discNumber = 1),
            song("remaster_1", "Intro", "Artist", "Moonlight (2024 Remaster)", trackNumber = 1, discNumber = 1)
        )

        val albums = LocalMusicSource.deriveAlbums(songs)
        val grouped = LocalMusicSource.groupSongsByAlbumId(songs)

        assertThat(albums).hasSize(3)
        assertThat(albums.map { it.id.value }.distinct()).hasSize(3)
        for (album in albums) {
            assertThat(grouped[album.id.value]).hasSize(1)
        }
    }
}
