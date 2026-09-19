package com.arclune.data.sources

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito

class LocalMusicSourceTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun createSong(
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long = 180000L,
        year: Int = 2024,
        dateAdded: Long = 1000L
    ): Song {
        return Song(
            id = MediaId(id),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            source = SongSource.DEVICE,
            uri = dummyUri,
            year = year,
            dateAdded = dateAdded
        )
    }

    @Test
    fun deriveAlbums_groupsAndSortsCorrectly() {
        val songs = listOf(
            createSong("1", "Midnight City", "M83", "Hurry Up, We're Dreaming", year = 2011),
            createSong("2", "Wait", "M83", "Hurry Up, We're Dreaming", year = 2011),
            createSong("3", "Get Lucky", "Daft Punk", "Random Access Memories", year = 2013),
            createSong("4", "Instant Crush", "Daft Punk", "Random Access Memories", year = 2013),
            createSong("5", "Intro", "The xx", "xx", year = 2009)
        )

        val albums = LocalMusicSource.deriveAlbums(songs)

        assertThat(albums).hasSize(3)
        assertThat(albums[0].title).isEqualTo("Hurry Up, We're Dreaming")
        assertThat(albums[0].songCount).isEqualTo(2)
        assertThat(albums[0].artist).isEqualTo("M83")
        assertThat(albums[0].year).isEqualTo(2011)

        assertThat(albums[1].title).isEqualTo("Random Access Memories")
        assertThat(albums[1].songCount).isEqualTo(2)

        assertThat(albums[2].title).isEqualTo("xx")
        assertThat(albums[2].songCount).isEqualTo(1)
    }

    @Test
    fun deriveArtists_groupsAndCountsAlbumsCorrectly() {
        val songs = listOf(
            createSong("1", "Song A", "Artist 1", "Album X"),
            createSong("2", "Song B", "Artist 1", "Album Y"),
            createSong("3", "Song C", "Artist 1", "Album X"),
            createSong("4", "Song D", "Artist 2", "Album Z")
        )

        val artists = LocalMusicSource.deriveArtists(songs)

        assertThat(artists).hasSize(2)
        assertThat(artists[0].name).isEqualTo("Artist 1")
        assertThat(artists[0].songCount).isEqualTo(3)
        assertThat(artists[0].albumCount).isEqualTo(2)

        assertThat(artists[1].name).isEqualTo("Artist 2")
        assertThat(artists[1].songCount).isEqualTo(1)
        assertThat(artists[1].albumCount).isEqualTo(1)
    }

    @Test
    fun searchSongs_matchesTitleArtistOrAlbum() {
        val songs = listOf(
            createSong("1", "Solaris", "Photay", "Onism"),
            createSong("2", "Aura", "Bicep", "Bicep"),
            createSong("3", "Glue", "Bicep", "Bicep")
        )

        val titleMatch = LocalMusicSource.searchSongs(songs, "solaris")
        assertThat(titleMatch).hasSize(1)
        assertThat(titleMatch[0].id.value).isEqualTo("1")

        val artistMatch = LocalMusicSource.searchSongs(songs, "bicep")
        assertThat(artistMatch).hasSize(2)

        val albumMatch = LocalMusicSource.searchSongs(songs, "onism")
        assertThat(albumMatch).hasSize(1)

        val noMatch = LocalMusicSource.searchSongs(songs, "nonexistent")
        assertThat(noMatch).isEmpty()

        val blankQuery = LocalMusicSource.searchSongs(songs, "   ")
        assertThat(blankQuery).isEmpty()
    }
}
