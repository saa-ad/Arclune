package com.arclune.ui.components

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

/**
 * Regression tests for generated playlist artwork selection.
 *
 * Covers the collage contract: order, distinctness, the 4-cover cap, the
 * 1/2/3-cover graceful cases (handled by layout, fed by this selector),
 * and the empty fallback.
 */
class PlaylistCollageTest {

    private fun artUri(value: String): Uri =
        Mockito.mock(Uri::class.java).also { whenever(it.toString()).thenReturn(value) }

    private fun song(id: String, artwork: String? = null): Song =
        Song(
            id = MediaId(id),
            title = "Title $id",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Mockito.mock(Uri::class.java),
            artworkUri = artwork?.let { artUri(it) }
        )

    @Test
    fun emptyPlaylist_selectsNothing() {
        assertThat(selectPlaylistCollageArtworks(emptyList())).isEmpty()
    }

    @Test
    fun singleArtwork_usedDominant() {
        val songs = listOf(song("1", "art://a"), song("2", "art://a"))
        val selected = selectPlaylistCollageArtworks(songs)
        assertThat(selected.map { it.toString() }).containsExactly("art://a")
    }

    @Test
    fun twoArtworks_balancedPair() {
        val songs = listOf(song("1", "art://a"), song("2", "art://b"))
        val selected = selectPlaylistCollageArtworks(songs)
        assertThat(selected.map { it.toString() }).containsExactly("art://a", "art://b").inOrder()
    }

    @Test
    fun threeArtworks_allUsed() {
        val songs = listOf(song("1", "art://a"), song("2", "art://b"), song("3", "art://c"))
        val selected = selectPlaylistCollageArtworks(songs)
        assertThat(selected.map { it.toString() })
            .containsExactly("art://a", "art://b", "art://c").inOrder()
    }

    @Test
    fun fourPlusArtworks_cappedAtFourInPlaylistOrder() {
        val songs = listOf(
            song("1", "art://a"),
            song("2", "art://b"),
            song("3", "art://c"),
            song("4", "art://d"),
            song("5", "art://e")
        )
        val selected = selectPlaylistCollageArtworks(songs)
        assertThat(selected.map { it.toString() })
            .containsExactly("art://a", "art://b", "art://c", "art://d").inOrder()
    }

    @Test
    fun duplicateAlbums_deduplicatedKeepingFirstOccurrence() {
        val songs = listOf(
            song("1", "art://b"),
            song("2", "art://a"),
            song("3", "art://b"),
            song("4", "art://a"),
            song("5", "art://c")
        )
        val selected = selectPlaylistCollageArtworks(songs)
        assertThat(selected.map { it.toString() })
            .containsExactly("art://b", "art://a", "art://c").inOrder()
    }

    @Test
    fun tracksWithoutArtwork_skipped() {
        val songs = listOf(
            song("1"),
            song("2", "art://a"),
            song("3"),
            song("4", "art://b"),
            song("5")
        )
        val selected = selectPlaylistCollageArtworks(songs)
        assertThat(selected.map { it.toString() })
            .containsExactly("art://a", "art://b").inOrder()
    }

    @Test
    fun noUsableArtwork_selectsNothing() {
        val songs = listOf(song("1"), song("2"), song("3"))
        assertThat(selectPlaylistCollageArtworks(songs)).isEmpty()
    }
}
