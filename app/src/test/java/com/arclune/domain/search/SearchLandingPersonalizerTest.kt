package com.arclune.domain.search

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SearchLandingPersonalizerTest {

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        genre: String? = null,
        providerId: String? = null,
        providerTrackId: String? = null,
        dateAdded: Long = 100L
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.EMPTY,
        genre = genre,
        providerId = providerId,
        providerTrackId = providerTrackId,
        dateAdded = dateAdded
    )

    @Test
    fun buildLandingSections_withEmptyData_returnsAllEmpty() {
        val result = SearchLandingPersonalizer.buildLandingSections(
            recentlyPlayed = emptyList(),
            favorites = emptyList(),
            playlistTracks = emptyList(),
            librarySongs = emptyList(),
            recentSearches = emptyList()
        )

        assertThat(result.recentSearches).isEmpty()
        assertThat(result.recentlyPlayed).isEmpty()
        assertThat(result.favorites).isEmpty()
        assertThat(result.suggestedTracks).isEmpty()
        assertThat(result.playlistTracks).isEmpty()
    }

    @Test
    fun buildLandingSections_deduplicatesAcrossAllSectionsByCanonicalIdentity() {
        val recent = song("r1", "Midnight Rain", "Luna", providerId = "jiosaavn", providerTrackId = "js_1")
        val favDuplicateByProvider = song("fav_alias", "Midnight Rain", "Luna", providerId = "jiosaavn", providerTrackId = "js_1")
        val favUnique = song("f1", "Solar Flare", "Aria")
        val playlistDuplicateByMeta = song("pl_alias", "solar flare", "aria")
        val playlistUnique = song("p1", "Echo Valley", "Drift")
        val library = listOf(recent, favUnique, playlistUnique)

        val result = SearchLandingPersonalizer.buildLandingSections(
            recentlyPlayed = listOf(recent),
            favorites = listOf(favDuplicateByProvider, favUnique),
            playlistTracks = listOf(playlistDuplicateByMeta, playlistUnique),
            librarySongs = library,
            recentSearches = listOf("  Luna  ", "luna", "Drift")
        )

        assertThat(result.recentSearches).containsExactly("Luna", "Drift").inOrder()
        assertThat(result.recentlyPlayed.map { it.id.value }).containsExactly("r1")
        assertThat(result.favorites.map { it.id.value }).containsExactly("f1")
        assertThat(result.suggestedTracks).isEmpty() // no unshown library tracks remain
        assertThat(result.playlistTracks.map { it.id.value }).containsExactly("p1")
    }

    @Test
    fun buildLandingSections_personalizesSuggestionsFromArtistGenreAndHistory() {
        val recent = song("r1", "Dream State", "Kora", genre = "Ambient")
        val fav = song("f1", "Night Sky", "Kora", genre = "Electronic")
        val matchBoth = song("lib_1", "Deep Horizon", "Kora", genre = "Ambient", dateAdded = 200L)
        val matchGenre = song("lib_2", "Cloud Drift", "Vesper", genre = "Ambient", dateAdded = 190L)
        val matchHistory = song("lib_3", "Twilight Echo", "Solis", genre = "Classical", dateAdded = 180L)
        val unrelated = song("lib_4", "Heavy Riff", "Iron Band", genre = "Metal", dateAdded = 500L)
        val library = listOf(recent, fav, matchBoth, matchGenre, matchHistory, unrelated)

        val result = SearchLandingPersonalizer.buildLandingSections(
            recentlyPlayed = listOf(recent),
            favorites = listOf(fav),
            playlistTracks = emptyList(),
            librarySongs = library,
            recentSearches = listOf("Solis")
        )

        assertThat(result.suggestedTracks.map { it.id.value })
            .containsExactly("lib_1", "lib_2", "lib_3")
            .inOrder()
        assertThat(result.suggestedTracks.map { it.id.value }).doesNotContain("lib_4")
    }

    @Test
    fun buildLandingSections_capsArtistDiversityInSuggestions() {
        val recent = song("r1", "Seed", "Repeat Artist", genre = "Indie")
        val library = listOf(
            recent,
            song("a1", "One", "Repeat Artist", genre = "Indie", dateAdded = 300L),
            song("a2", "Two", "Repeat Artist", genre = "Indie", dateAdded = 290L),
            song("a3", "Three", "Repeat Artist", genre = "Indie", dateAdded = 280L),
            song("b1", "Other", "Fresh Artist", genre = "Indie", dateAdded = 100L)
        )

        val result = SearchLandingPersonalizer.buildLandingSections(
            recentlyPlayed = listOf(recent),
            favorites = emptyList(),
            playlistTracks = emptyList(),
            librarySongs = library,
            recentSearches = emptyList()
        )

        val suggestedArtists = result.suggestedTracks.map { it.artist }
        assertThat(suggestedArtists.count { it == "Repeat Artist" }).isEqualTo(2)
        assertThat(suggestedArtists).contains("Fresh Artist")
    }

    @Test
    fun buildLandingSections_noSignals_returnsNoFabricatedSuggestions() {
        val library = listOf(
            song("l1", "Track 1", "Unknown", genre = "Unknown"),
            song("l2", "Track 2", "Various Artists", genre = "Music")
        )

        val result = SearchLandingPersonalizer.buildLandingSections(
            recentlyPlayed = emptyList(),
            favorites = emptyList(),
            playlistTracks = emptyList(),
            librarySongs = library,
            recentSearches = emptyList()
        )

        assertThat(result.suggestedTracks).isEmpty()
    }

    @Test
    fun buildPrefixSuggestions_prioritizesPrefixThenSubstring_andExcludesExactMatch() {
        val history = listOf(
            "Darshan Raval",
            "Lo-Fi Beats",
            "Darshan",
            "Best of Darshan",
            "Ambient"
        )

        val suggestions = SearchLandingPersonalizer.buildPrefixSuggestions("darshan", history)

        assertThat(suggestions).containsExactly("Darshan Raval", "Best of Darshan").inOrder()
    }
}
