package com.arclune.domain.catalog

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderTrack
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CatalogFoundationTest {

    @Test
    fun songAndProviderTrack_defaultsRemainBackwardCompatible() {
        val dummyUri = Mockito.mock(Uri::class.java)
        val song = Song(
            id = MediaId("101"),
            title = "Legacy Track",
            artist = "Legacy Artist",
            album = "Legacy Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )

        assertThat(song.trackNumber).isEqualTo(0)
        assertThat(song.discNumber).isEqualTo(0)
        assertThat(song.genre).isNull()
        assertThat(song.language).isNull()
        assertThat(song.providerAlbumId).isNull()
        assertThat(song.providerArtistId).isNull()
        assertThat(song.isTransientRemote).isFalse()
        assertThat(song.isPreviewOnly).isFalse()

        val providerTrack = ProviderTrack(
            providerId = "jamendo",
            providerTrackId = "t1",
            title = "Remote Track",
            artist = "Remote Artist",
            genres = listOf("Electronic"),
            trackNumber = 4,
            discNumber = 2,
            language = "en",
            providerAlbumId = "alb_1",
            providerArtistId = "art_1"
        )
        val item = providerTrack.toDiscoveryItem()
        assertThat(item.extra["track_number"]).isEqualTo("4")
        assertThat(item.extra["disc_number"]).isEqualTo("2")
        assertThat(item.extra["language"]).isEqualTo("en")
        assertThat(item.extra["album_id"]).isEqualTo("alb_1")
        assertThat(item.extra["artist_id"]).isEqualTo("art_1")
        assertThat(item.extra["genres"]).isEqualTo("Electronic")
    }

    @Test
    fun song_matchesFavoriteIds_recognizesOnlineAndFullPrefixes() {
        val song = Song(
            id = MediaId("saved_12"),
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 120_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "js123"
        )

        assertThat(song.matchesFavoriteIds(setOf(MediaId("online:jiosaavn:js123")))).isTrue()
        assertThat(song.matchesFavoriteIds(setOf(MediaId("full:jiosaavn:js123")))).isTrue()
        assertThat(song.matchesFavoriteIds(setOf(MediaId("jiosaavn:js123")))).isTrue()
    }

    @Test
    fun trackAvailability_distinguishesMetadataPreviewStreamLocalDownloadedAndUnavailable() {
        val metadataOnly = CatalogTrack(
            providerId = "itunes",
            providerTrackId = "1",
            title = "No Audio",
            artist = "Artist",
            availability = TrackAvailability.MetadataOnly
        )
        val unavailable = metadataOnly.copy(
            providerTrackId = "2",
            availability = TrackAvailability.Unavailable
        )
        val preview = metadataOnly.copy(
            providerTrackId = "3",
            availability = TrackAvailability.PreviewAvailable("https://audio.example/30s.m4a")
        )
        val streamable = metadataOnly.copy(
            providerId = "jiosaavn",
            providerTrackId = "4",
            availability = TrackAvailability.Streamable()
        )
        val local = metadataOnly.copy(
            providerId = "local",
            providerTrackId = "5",
            availability = TrackAvailability.LocalDevice("content://media/external/audio/media/5"),
            matchedLocalSongId = MediaId("5")
        )
        val downloaded = metadataOnly.copy(
            providerId = "jamendo",
            providerTrackId = "6",
            availability = TrackAvailability.Downloaded("file:///downloads/6.mp3"),
            matchedLocalSongId = MediaId("download_6")
        )

        assertThat(metadataOnly.isPlayable).isFalse()
        assertThat(metadataOnly.toPlayableSongOrNull()).isNull()

        assertThat(unavailable.isPlayable).isFalse()
        assertThat(unavailable.toPlayableSongOrNull()).isNull()

        assertThat(preview.isPlayable).isTrue()
        assertThat(preview.availability.isFullPlayable).isFalse()
        assertThat(preview.availability.isPreviewOnly).isTrue()
        val previewSong = preview.toPlayableSongOrNull()!!
        assertThat(previewSong.source).isEqualTo(SongSource.PREVIEW)
        assertThat(previewSong.isPreviewOnly).isTrue()
        assertThat(previewSong.isTransientRemote).isFalse()

        // Streamable catalog tracks remain lazy-resolvable (Uri.EMPTY) yet transient remote.
        assertThat(streamable.isPlayable).isTrue()
        assertThat(streamable.availability.isFullPlayable).isTrue()
        val streamSong = streamable.toPlayableSongOrNull()!!
        assertThat(streamSong.id).isEqualTo(MediaId("online:jiosaavn:4"))
        assertThat(streamSong.uri).isEqualTo(Uri.EMPTY)
        assertThat(streamSong.isSavedProviderTrack).isTrue()
        assertThat(streamSong.isTransientRemote).isTrue()

        val localSong = local.toPlayableSongOrNull()!!
        assertThat(localSong.source).isEqualTo(SongSource.DEVICE)
        assertThat(localSong.id).isEqualTo(MediaId("5"))
        assertThat(localSong.isTransientRemote).isFalse()

        val downloadedSong = downloaded.toPlayableSongOrNull()!!
        assertThat(downloadedSong.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
        assertThat(downloadedSong.isDownloaded).isTrue()
        assertThat(downloadedSong.id).isEqualTo(MediaId("download_6"))
        assertThat(downloadedSong.isTransientRemote).isFalse()
    }

    @Test
    fun optionalCapabilityInterfaces_returnUnsupportedWhenNotImplementedAndDelegateWhenSupported() = runTest {
        val minimalProvider = object {
            val providerId = "minimal"
        }

        val albumUnsupported = CatalogCapabilitySupport.getAlbumOrUnsupported(
            provider = minimalProvider,
            providerId = minimalProvider.providerId,
            providerAlbumId = "alb_1"
        )
        assertThat(albumUnsupported).isEqualTo(CatalogResult.Unsupported("minimal", "getAlbum"))

        val artistUnsupported = CatalogCapabilitySupport.getArtistOrUnsupported(
            provider = minimalProvider,
            providerId = minimalProvider.providerId,
            providerArtistId = "art_1"
        )
        assertThat(artistUnsupported).isEqualTo(CatalogResult.Unsupported("minimal", "getArtist"))

        val relatedUnsupported = CatalogCapabilitySupport.getRelatedTracksOrUnsupported(
            provider = minimalProvider,
            providerId = minimalProvider.providerId,
            providerTrackId = "t_1"
        )
        assertThat(relatedUnsupported).isEqualTo(CatalogResult.Unsupported("minimal", "getRelatedTracks"))

        val albumOnlyProvider = object : AlbumDetailCapable {
            override val providerId: String = "archive"
            override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> {
                return if (providerAlbumId == "found") {
                    CatalogResult.Success(
                        CatalogAlbum(
                            providerId = providerId,
                            providerAlbumId = providerAlbumId,
                            title = "Live Tape",
                            artist = "Archive Artist"
                        )
                    )
                } else {
                    CatalogResult.NotFound(providerId, providerAlbumId)
                }
            }
        }

        val albumFound = CatalogCapabilitySupport.getAlbumOrUnsupported(
            provider = albumOnlyProvider,
            providerId = "archive",
            providerAlbumId = "found"
        )
        assertThat(albumFound).isInstanceOf(CatalogResult.Success::class.java)
        assertThat((albumFound as CatalogResult.Success).data.title).isEqualTo("Live Tape")

        // Implementing AlbumDetailCapable does NOT require implementing artist browse or recommendations.
        val artistOnAlbumProvider = CatalogCapabilitySupport.getArtistOrUnsupported(
            provider = albumOnlyProvider,
            providerId = "archive",
            providerArtistId = "art_1"
        )
        assertThat(artistOnAlbumProvider).isEqualTo(CatalogResult.Unsupported("archive", "getArtist"))
    }

    @Test
    fun paginationOffset_isPassedThroughOptionalCapabilityDispatchAndDefaultsToZero() = runTest {
        val capturedOffsets = mutableListOf<Pair<Int, Int>>()
        val pagedProvider = object : AlbumSearchCapable, ArtistTracksCapable {
            override val providerId: String = "paged"

            override suspend fun searchAlbums(
                query: String,
                limit: Int,
                offset: Int
            ): CatalogResult<List<CatalogAlbum>> {
                capturedOffsets += limit to offset
                return CatalogResult.Success(emptyList())
            }

            override suspend fun getArtistTracks(
                providerArtistId: String,
                limit: Int,
                offset: Int
            ): CatalogResult<List<CatalogTrack>> {
                capturedOffsets += limit to offset
                return CatalogResult.Success(emptyList())
            }
        }

        CatalogCapabilitySupport.searchAlbumsOrUnsupported(pagedProvider, "paged", "rock")
        CatalogCapabilitySupport.searchAlbumsOrUnsupported(pagedProvider, "paged", "rock", limit = 15, offset = 30)
        CatalogCapabilitySupport.getArtistTracksOrUnsupported(pagedProvider, "paged", "art_1", limit = 25, offset = 50)

        assertThat(capturedOffsets).containsExactly(20 to 0, 15 to 30, 25 to 50).inOrder()
    }
}
