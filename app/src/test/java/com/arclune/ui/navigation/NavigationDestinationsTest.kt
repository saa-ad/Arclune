package com.arclune.ui.navigation

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.ui.components.defaultAeroNavItems
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.mockito.Mockito

class NavigationDestinationsTest {

    @Test
    fun bottomNavItems_containsExactlyFourPrimaryDestinationsInOrder() {
        val routes = Screen.bottomNavItems.map { it.route }
        assertThat(routes).containsExactly(
            Screen.Home.route,
            Screen.Discover.route,
            Screen.Library.route,
            Screen.Activity.route
        ).inOrder()
        assertThat(routes).doesNotContain(Screen.Downloads.route)
        assertThat(routes).doesNotContain(Screen.Playlists.route)
        assertThat(routes).doesNotContain(Screen.AlbumDetail.route)
        assertThat(routes).doesNotContain(Screen.ArtistDetail.route)
    }

    @Test
    fun defaultAeroNavItems_containsExpectedRoutes() {
        val routes = defaultAeroNavItems.map { it.route }
        assertThat(routes).containsExactly(
            Screen.Home.route,
            Screen.Discover.route,
            Screen.Library.route,
            Screen.Downloads.route
        ).inOrder()
    }

    @Test
    fun collectionDetailRoutes_constructCanonicalAlbumAndArtistPaths() {
        val sampleSong = Song(
            id = MediaId("s1"),
            title = "Track",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Mockito.mock(Uri::class.java)
        )
        val albumId = LocalMusicSource.canonicalAlbumId(sampleSong).value
        val artistId = LocalMusicSource.canonicalArtistId(sampleSong.artist).value

        assertThat(Screen.AlbumDetail.route).isEqualTo("album_detail/{albumId}")
        assertThat(Screen.ArtistDetail.route).isEqualTo("artist_detail/{artistId}")
        assertThat(Screen.AlbumDetail.routeFor(albumId)).isEqualTo("album_detail/$albumId")
        assertThat(Screen.ArtistDetail.routeFor(artistId)).isEqualTo("artist_detail/$artistId")
        assertThat(Screen.AlbumDetail.routeFor("   ")).isEqualTo(Screen.AlbumDetail.route)
        assertThat(Screen.ArtistDetail.routeFor("")).isEqualTo(Screen.ArtistDetail.route)
    }
}
