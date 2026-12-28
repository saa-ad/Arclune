package com.arclune.data.discovery.itunes

import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.TrackAvailability
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException

class ItunesCatalogAdapterTest {

    private lateinit var api: ItunesApiService
    private lateinit var adapter: ItunesCatalogAdapter

    @Before
    fun setUp() {
        api = Mockito.mock(ItunesApiService::class.java)
        adapter = ItunesCatalogAdapter(api)
    }

    @Test
    fun searchAlbums_passesOffsetLimitAndMapsCollectionMetadata() = runTest {
        whenever(
            api.searchCatalog(
                term = "Midnight",
                media = "music",
                entity = "album",
                limit = 15,
                offset = 30
            )
        ).thenReturn(
            ItunesSearchResponse(
                resultCount = 2,
                results = listOf(
                    ItunesTrackDto(
                        wrapperType = "collection",
                        collectionType = "Album",
                        collectionId = 1440857781L,
                        artistId = 471211L,
                        collectionName = "Currents",
                        artistName = "Tame Impala",
                        artworkUrl100 = "https://is1-ssl.mzstatic.com/image/thumb/Music/100x100bb.jpg",
                        trackCount = 13,
                        primaryGenreName = "Alternative",
                        releaseDate = "2015-07-17T07:00:00Z"
                    ),
                    // Non-collection noise filtered cleanly
                    ItunesTrackDto(
                        wrapperType = "track",
                        trackId = 999L,
                        trackName = "Ignored Track",
                        artistName = "Someone"
                    )
                )
            )
        )

        val result = adapter.searchAlbums("  Midnight ", limit = 15, offset = 30)

        assertThat(result).isInstanceOf(CatalogResult.Success::class.java)
        val albums = (result as CatalogResult.Success).data
        assertThat(albums).hasSize(1)
        val album = albums.single()
        assertThat(album.providerId).isEqualTo("itunes")
        assertThat(album.providerAlbumId).isEqualTo("1440857781")
        assertThat(album.providerArtistId).isEqualTo("471211")
        assertThat(album.title).isEqualTo("Currents")
        assertThat(album.artist).isEqualTo("Tame Impala")
        assertThat(album.artworkUrl).isEqualTo("https://is1-ssl.mzstatic.com/image/thumb/Music/600x600bb.jpg")
        assertThat(album.year).isEqualTo(2015)
        assertThat(album.trackCount).isEqualTo(13)
        assertThat(album.genres).containsExactly("Alternative")
        assertThat(album.collectionType).isEqualTo("Album")
    }

    @Test
    fun getAlbum_ordersByDiscAndTrackAndEnforcesPreviewOrMetadataOnly() = runTest {
        whenever(
            api.lookup(
                id = "1001",
                media = "music",
                entity = "song",
                limit = 200,
                offset = 0
            )
        ).thenReturn(
            ItunesSearchResponse(
                resultCount = 4,
                results = listOf(
                    ItunesTrackDto(
                        wrapperType = "collection",
                        collectionType = "Album",
                        collectionId = 1001L,
                        artistId = 200L,
                        collectionName = "Double Disc",
                        artistName = "The Band",
                        artworkUrl100 = "https://example.com/album/100x100bb.jpg",
                        trackCount = 3,
                        primaryGenreName = "Rock",
                        releaseDate = "2020-05-01T07:00:00Z"
                    ),
                    // Disc 2 track 1 listed before Disc 1 track 2 in API response
                    ItunesTrackDto(
                        wrapperType = "track",
                        kind = "song",
                        trackId = 303L,
                        collectionId = 1001L,
                        artistId = 200L,
                        trackName = "Disc Two Opener",
                        artistName = "The Band",
                        collectionName = "Double Disc",
                        discNumber = 2,
                        trackNumber = 1,
                        trackTimeMillis = 190_000L,
                        previewUrl = "   " // Blank preview must map to MetadataOnly
                    ),
                    ItunesTrackDto(
                        wrapperType = "track",
                        kind = "song",
                        trackId = 302L,
                        collectionId = 1001L,
                        artistId = 200L,
                        trackName = "Disc One Second",
                        artistName = "The Band",
                        collectionName = "Double Disc",
                        discNumber = 1,
                        trackNumber = 2,
                        trackTimeMillis = 210_000L,
                        previewUrl = "https://audio-ssl.itunes.apple.com/302.m4a"
                    ),
                    ItunesTrackDto(
                        wrapperType = "track",
                        kind = "song",
                        trackId = 301L,
                        collectionId = 1001L,
                        artistId = 200L,
                        trackName = "Disc One First",
                        artistName = "The Band",
                        collectionName = "Double Disc",
                        discNumber = 1,
                        trackNumber = 1,
                        trackTimeMillis = 180_000L,
                        previewUrl = "https://audio-ssl.itunes.apple.com/301.m4a"
                    )
                )
            )
        )

        val result = adapter.getAlbum("1001")

        assertThat(result).isInstanceOf(CatalogResult.Success::class.java)
        val album = (result as CatalogResult.Success).data
        assertThat(album.tracks.map { it.title }).containsExactly(
            "Disc One First",
            "Disc One Second",
            "Disc Two Opener"
        ).inOrder()

        val firstTrack = album.tracks[0]
        assertThat(firstTrack.availability).isEqualTo(
            TrackAvailability.PreviewAvailable("https://audio-ssl.itunes.apple.com/301.m4a")
        )
        assertThat(firstTrack.availability.isFullPlayable).isFalse()
        assertThat(firstTrack.downloadSupported).isFalse()
        assertThat(firstTrack.providerAlbumId).isEqualTo("1001")
        assertThat(firstTrack.providerArtistId).isEqualTo("200")

        val noPreviewTrack = album.tracks[2]
        assertThat(noPreviewTrack.availability).isEqualTo(TrackAvailability.MetadataOnly)
        assertThat(noPreviewTrack.isPlayable).isFalse()
        assertThat(noPreviewTrack.downloadSupported).isFalse()
        assertThat(noPreviewTrack.discNumber).isEqualTo(2)
        assertThat(noPreviewTrack.trackNumber).isEqualTo(1)
    }

    @Test
    fun artistEndpoints_searchDetailAlbumsAndTracksWorkCleanly() = runTest {
        whenever(
            api.searchCatalog(
                term = "Kaavish",
                media = "music",
                entity = "musicArtist",
                limit = 10,
                offset = 5
            )
        ).thenReturn(
            ItunesSearchResponse(
                resultCount = 1,
                results = listOf(
                    ItunesTrackDto(
                        wrapperType = "artist",
                        artistId = 445566L,
                        artistName = "Kaavish",
                        primaryGenreName = "Pop"
                    )
                )
            )
        )
        whenever(
            api.lookup(id = "445566", media = "music", entity = "album", limit = 50, offset = 0)
        ).thenReturn(
            ItunesSearchResponse(
                resultCount = 2,
                results = listOf(
                    ItunesTrackDto(
                        wrapperType = "artist",
                        artistId = 445566L,
                        artistName = "Kaavish",
                        primaryGenreName = "Pop"
                    ),
                    ItunesTrackDto(
                        wrapperType = "collection",
                        collectionId = 7788L,
                        artistId = 445566L,
                        collectionName = "Gunkali",
                        artistName = "Kaavish",
                        trackCount = 8
                    )
                )
            )
        )
        whenever(
            api.lookup(id = "445566", media = "music", entity = "album", limit = 20, offset = 20)
        ).thenReturn(ItunesSearchResponse(resultCount = 0, results = emptyList()))
        whenever(
            api.lookup(id = "445566", media = "music", entity = "song", limit = 10, offset = 0)
        ).thenReturn(
            ItunesSearchResponse(
                resultCount = 2,
                results = listOf(
                    ItunesTrackDto(wrapperType = "artist", artistId = 445566L, artistName = "Kaavish"),
                    ItunesTrackDto(
                        wrapperType = "track",
                        kind = "song",
                        trackId = 901L,
                        collectionId = 7788L,
                        artistId = 445566L,
                        trackName = "Nindiya Re",
                        artistName = "Kaavish",
                        collectionName = "Gunkali",
                        previewUrl = "https://audio.example/nindiya.m4a"
                    )
                )
            )
        )

        val searchRes = adapter.searchArtists("Kaavish", limit = 10, offset = 5) as CatalogResult.Success
        assertThat(searchRes.data.single().providerArtistId).isEqualTo("445566")
        assertThat(searchRes.data.single().genres).containsExactly("Pop")

        val artistDetail = adapter.getArtist("445566") as CatalogResult.Success
        assertThat(artistDetail.data.name).isEqualTo("Kaavish")
        assertThat(artistDetail.data.albums.map { it.title }).containsExactly("Gunkali")

        val secondPage = adapter.getArtistAlbums("445566", limit = 20, offset = 20) as CatalogResult.Success
        assertThat(secondPage.data).isEmpty()

        val tracks = adapter.getArtistTracks("445566", limit = 10, offset = 0) as CatalogResult.Success
        assertThat(tracks.data.single().availability)
            .isEqualTo(TrackAvailability.PreviewAvailable("https://audio.example/nindiya.m4a"))
    }

    @Test
    fun missingRateLimitNetworkAndCancellationErrors_areDistinguishedAccurately() = runTest {
        whenever(api.lookup(id = "missing", media = "music", entity = "song", limit = 200, offset = 0))
            .thenReturn(ItunesSearchResponse(resultCount = 0, results = emptyList()))
        whenever(api.searchCatalog(term = "empty", media = "music", entity = "album", limit = 20, offset = 0))
            .thenReturn(ItunesSearchResponse(resultCount = 0, results = emptyList()))
        whenever(api.lookup(id = "rate", media = "music", entity = "song", limit = 200, offset = 0))
            .thenThrow(HttpException(Response.error<Any>(429, "Too many requests".toResponseBody())))
        whenever(api.searchCatalog(term = "offline", media = "music", entity = "musicArtist", limit = 20, offset = 0))
            .thenAnswer { throw IOException("timeout") }
        whenever(api.lookup(id = "cancel", media = "music", entity = "album", limit = 50, offset = 0))
            .thenAnswer { throw CancellationException("aborted") }

        assertThat(adapter.getAlbum("missing")).isEqualTo(CatalogResult.NotFound("itunes", "missing"))
        assertThat(adapter.searchAlbums("empty")).isEqualTo(CatalogResult.Success(emptyList<Any>()))

        val rateErr = adapter.getAlbum("rate") as CatalogResult.Error
        assertThat(rateErr.message).contains("rate limited")
        assertThat(rateErr.message).contains("429")

        val netErr = adapter.searchArtists("offline") as CatalogResult.Error
        assertThat(netErr.cause).isInstanceOf(IOException::class.java)

        var cancelled = false
        try {
            adapter.getArtist("cancel")
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertThat(cancelled).isTrue()
    }
}
