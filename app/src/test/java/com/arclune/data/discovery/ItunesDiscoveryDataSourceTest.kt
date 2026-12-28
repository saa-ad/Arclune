package com.arclune.data.discovery

import com.arclune.data.discovery.itunes.ItunesApiService
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.data.discovery.itunes.ItunesSearchResponse
import com.arclune.data.discovery.itunes.ItunesTrackDto
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import java.io.IOException

class ItunesDiscoveryDataSourceTest {

    private lateinit var api: ItunesApiService
    private lateinit var dataSource: ItunesDiscoveryDataSource

    @Before
    fun setUp() {
        api = Mockito.mock(ItunesApiService::class.java)
        dataSource = ItunesDiscoveryDataSource(api)
    }

    private fun trackDto(
        trackId: Long? = 123,
        trackName: String? = "Title",
        artistName: String? = "Artist",
        collectionName: String? = "Album",
        artworkUrl100: String? = "https://example.com/100x100bb.jpg",
        trackTimeMillis: Long? = 200000,
        previewUrl: String? = "https://example.com/preview.m4a",
        collectionId: Long? = null,
        artistId: Long? = null,
        trackNumber: Int? = null,
        discNumber: Int? = null,
        primaryGenreName: String? = null,
        releaseDate: String? = null
    ) = ItunesTrackDto(
        trackId = trackId,
        trackName = trackName,
        artistName = artistName,
        collectionName = collectionName,
        artworkUrl100 = artworkUrl100,
        trackTimeMillis = trackTimeMillis,
        previewUrl = previewUrl,
        collectionId = collectionId,
        artistId = artistId,
        trackNumber = trackNumber,
        discNumber = discNumber,
        primaryGenreName = primaryGenreName,
        releaseDate = releaseDate
    )

    @Test
    fun search_mapsValidResponse() = runTest {
        whenever(api.search("hello", limit = 25)).thenReturn(
            ItunesSearchResponse(
                resultCount = 1,
                results = listOf(trackDto())
            )
        )

        val items = dataSource.search("hello")

        assertThat(items).hasSize(1)
        val item = items.first()
        assertThat(item.provider).isEqualTo("itunes")
        assertThat(item.providerItemId).isEqualTo("123")
        assertThat(item.title).isEqualTo("Title")
        assertThat(item.artist).isEqualTo("Artist")
        assertThat(item.album).isEqualTo("Album")
        assertThat(item.artworkUrl).isEqualTo("https://example.com/600x600bb.jpg")
        assertThat(item.durationMs).isEqualTo(200000)
        assertThat(item.previewUrl).isEqualTo("https://example.com/preview.m4a")
    }

    @Test
    fun search_filtersMalformedMissingTrackId() = runTest {
        whenever(api.search("test", limit = 25)).thenReturn(
            ItunesSearchResponse(
                results = listOf(
                    trackDto(trackId = null),
                    trackDto(trackId = 1, trackName = "Valid")
                )
            )
        )

        val items = dataSource.search("test")
        assertThat(items).hasSize(1)
        assertThat(items.first().title).isEqualTo("Valid")
    }

    @Test
    fun search_filtersMalformedMissingTitle() = runTest {
        whenever(api.search("test", limit = 25)).thenReturn(
            ItunesSearchResponse(
                results = listOf(
                    trackDto(trackName = null),
                    trackDto(trackName = "  "),
                    trackDto(trackName = "Ok")
                )
            )
        )

        val items = dataSource.search("test")
        assertThat(items).hasSize(1)
        assertThat(items.first().title).isEqualTo("Ok")
    }

    @Test
    fun search_filtersMalformedMissingArtist() = runTest {
        whenever(api.search("test", limit = 25)).thenReturn(
            ItunesSearchResponse(results = listOf(trackDto(artistName = null)))
        )
        val items = dataSource.search("test")
        assertThat(items).isEmpty()
    }

    @Test
    fun search_handlesEmptyResponse() = runTest {
        whenever(api.search("nothing", limit = 25)).thenReturn(
            ItunesSearchResponse(resultCount = 0, results = emptyList())
        )
        val items = dataSource.search("nothing")
        assertThat(items).isEmpty()
    }

    @Test
    fun search_handlesMissingOptionalFields() = runTest {
        whenever(api.search("test", limit = 25)).thenReturn(
            ItunesSearchResponse(
                results = listOf(
                    trackDto(collectionName = null, artworkUrl100 = null, trackTimeMillis = null, previewUrl = null)
                )
            )
        )
        val items = dataSource.search("test")
        assertThat(items).hasSize(1)
        assertThat(items.first().album).isNull()
        assertThat(items.first().artworkUrl).isNull()
        assertThat(items.first().durationMs).isEqualTo(0L)
        assertThat(items.first().previewUrl).isNull()
    }

    @Test
    fun search_upgradesArtworkUrl() = runTest {
        whenever(api.search("test", limit = 25)).thenReturn(
            ItunesSearchResponse(
                results = listOf(trackDto(artworkUrl100 = "https://is1-ssl.mzstatic.com/image/thumb/Music/100x100bb.jpg"))
            )
        )
        val items = dataSource.search("test")
        assertThat(items.first().artworkUrl).isEqualTo("https://is1-ssl.mzstatic.com/image/thumb/Music/600x600bb.jpg")
    }

    @Test
    fun search_propagatesIOException() = runTest {
        whenever(api.search("test", limit = 25)).thenAnswer { throw IOException("No internet") }
        var threw = false
        try {
            dataSource.search("test")
        } catch (e: IOException) {
            threw = true
            assertThat(e.message).isEqualTo("No internet")
        }
        assertThat(threw).isTrue()
    }

    @Test
    fun search_propagatesHttpException() = runTest {
        val ex = RuntimeException("404")
        whenever(api.search("test", limit = 25)).thenAnswer { throw ex }
        var threw = false
        try {
            dataSource.search("test")
        } catch (e: Exception) {
            threw = true
            assertThat(e.message).isEqualTo("404")
        }
        assertThat(threw).isTrue()
    }

    @Test
    fun search_cancellationPropagates() = runTest {
        whenever(api.search("test", limit = 25)).thenAnswer { throw kotlinx.coroutines.CancellationException("cancel") }
        var threw = false
        try {
            dataSource.search("test")
        } catch (e: kotlinx.coroutines.CancellationException) {
            threw = true
        }
        assertThat(threw).isTrue()
    }

    @Test
    fun search_preservesOptionalIdsOrderingGenreAndReleaseDateInExtraNonDestructively() = runTest {
        whenever(api.search("enriched", limit = 25)).thenReturn(
            ItunesSearchResponse(
                resultCount = 1,
                results = listOf(
                    trackDto(
                        collectionId = 9001L,
                        artistId = 5001L,
                        trackNumber = 3,
                        discNumber = 2,
                        primaryGenreName = "Alternative",
                        releaseDate = "2024-02-01T08:00:00Z"
                    )
                )
            )
        )

        val item = dataSource.search("enriched").single()
        assertThat(item.extra["album_id"]).isEqualTo("9001")
        assertThat(item.extra["artist_id"]).isEqualTo("5001")
        assertThat(item.extra["track_number"]).isEqualTo("3")
        assertThat(item.extra["disc_number"]).isEqualTo("2")
        assertThat(item.extra["genre"]).isEqualTo("Alternative")
        assertThat(item.extra["genres"]).isEqualTo("Alternative")
        assertThat(item.extra["release_date"]).isEqualTo("2024-02-01T08:00:00Z")
    }

    @Test
    fun searchPage_passesOffsetOnSubsequentPagesViaSearchCatalog() = runTest {
        whenever(api.search(term = "acoustic", limit = 2)).thenReturn(
            ItunesSearchResponse(
                resultCount = 2,
                results = listOf(trackDto(trackId = 10, trackName = "First"), trackDto(trackId = 11, trackName = "Second"))
            )
        )
        whenever(api.searchCatalog(term = "acoustic", media = "music", entity = "song", limit = 2, offset = 2)).thenReturn(
            ItunesSearchResponse(
                resultCount = 1,
                results = listOf(trackDto(trackId = 12, trackName = "Third"))
            )
        )

        val p1 = (dataSource.searchPage("acoustic", limit = 2, cursor = null)
            as com.arclune.domain.catalog.CatalogResult.Success).data
        assertThat(p1.items.map { it.providerItemId }).containsExactly("10", "11").inOrder()
        assertThat(p1.hasMore).isTrue()
        assertThat(p1.nextCursor).isEqualTo(com.arclune.domain.catalog.CatalogCursor.Offset(2))

        val p2 = (dataSource.searchPage("acoustic", limit = 2, cursor = p1.nextCursor)
            as com.arclune.domain.catalog.CatalogResult.Success).data
        assertThat(p2.items.map { it.providerItemId }).containsExactly("12")
        assertThat(p2.hasMore).isFalse()
    }
}
