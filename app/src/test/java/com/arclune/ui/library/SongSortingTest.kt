package com.arclune.ui.library

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito

class SongSortingTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun createSong(
        id: String,
        title: String,
        artist: String,
        album: String,
        durationMs: Long = 180000L,
        trackNumber: Int = 1,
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
            trackNumber = trackNumber,
            dateAdded = dateAdded
        )
    }

    @Test
    fun sortSongs_byTitle_sortsAlphabeticallyCaseInsensitive() {
        val songs = listOf(
            createSong("1", "Zebra", "Artist", "Album"),
            createSong("2", "apple", "Artist", "Album"),
            createSong("3", "Banana", "Artist", "Album")
        )

        val sorted = LibraryViewModel.sortSongs(songs, SongSortOption.TITLE)

        assertThat(sorted.map { it.title }).containsExactly("apple", "Banana", "Zebra").inOrder()
    }

    @Test
    fun sortSongs_byArtist_sortsByArtistThenTitle() {
        val songs = listOf(
            createSong("1", "Song B", "Zedd", "Album"),
            createSong("2", "Song A", "Adele", "Album"),
            createSong("3", "Song C", "Adele", "Album")
        )

        val sorted = LibraryViewModel.sortSongs(songs, SongSortOption.ARTIST)

        assertThat(sorted.map { "${it.artist} - ${it.title}" })
            .containsExactly("Adele - Song A", "Adele - Song C", "Zedd - Song B")
            .inOrder()
    }

    @Test
    fun sortSongs_byAlbum_sortsByAlbumThenTrackNumber() {
        val songs = listOf(
            createSong("1", "Track 2", "Artist", "Album B", trackNumber = 2),
            createSong("2", "Track 1", "Artist", "Album B", trackNumber = 1),
            createSong("3", "Track 1", "Artist", "Album A", trackNumber = 1)
        )

        val sorted = LibraryViewModel.sortSongs(songs, SongSortOption.ALBUM)

        assertThat(sorted.map { "${it.album} #${it.trackNumber}" })
            .containsExactly("Album A #1", "Album B #1", "Album B #2")
            .inOrder()
    }

    @Test
    fun sortSongs_byDuration_sortsDescending() {
        val songs = listOf(
            createSong("1", "Short", "Artist", "Album", durationMs = 60000L),
            createSong("2", "Long", "Artist", "Album", durationMs = 300000L),
            createSong("3", "Medium", "Artist", "Album", durationMs = 180000L)
        )

        val sorted = LibraryViewModel.sortSongs(songs, SongSortOption.DURATION)

        assertThat(sorted.map { it.title }).containsExactly("Long", "Medium", "Short").inOrder()
    }

    @Test
    fun sortSongs_byDateAdded_sortsDescending() {
        val songs = listOf(
            createSong("1", "Old", "Artist", "Album", dateAdded = 100L),
            createSong("2", "Newest", "Artist", "Album", dateAdded = 500L),
            createSong("3", "Medium", "Artist", "Album", dateAdded = 300L)
        )

        val sorted = LibraryViewModel.sortSongs(songs, SongSortOption.DATE_ADDED)

        assertThat(sorted.map { it.title }).containsExactly("Newest", "Medium", "Old").inOrder()
    }
}
