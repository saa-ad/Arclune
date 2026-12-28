package com.arclune.data.discovery.jiosaavn

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class JioSaavnNativeProviderTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var provider: JioSaavnNativeProvider
    private val gson = Gson()

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        okHttpClient = OkHttpClient()
        provider = JioSaavnNativeProvider(
            okHttpClient = okHttpClient,
            gson = gson,
            ioDispatcher = Dispatchers.Unconfined
        ).apply {
            baseUrl = mockWebServer.url("/api.php").toString()
        }
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun search_withValidResponse_parsesTrackCorrectly() = runTest {
        val sampleResponse = """
            {
              "total": 1,
              "results": [
                {
                  "id": "iycr0gEh",
                  "title": "Taare &amp; Sitare",
                  "subtitle": "Saswat Balan, Farak - Deewar Ke Uss Paar",
                  "image": "https://c.saavncdn.com/508/album-150x150.jpg",
                  "more_info": {
                    "album": "Deewar Ke Uss Paar",
                    "duration": "180",
                    "320kbps": "true",
                    "has_lyrics": "true",
                    "encrypted_media_url": "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyok8+Kkj4UVVjmqr+I7Pa/cfiBl0GDvlxr/4/xBOO0rPWqTqdHcZrbhw7tS9a8Gtq",
                    "artistMap": {
                      "primary_artists": [
                        { "name": "Saswat Balan" },
                        { "name": "Farak" }
                      ]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleResponse))

        val result = provider.search("Taare", 10)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success

        assertThat(result.data).hasSize(1)
        val track = result.data.first()

        assertThat(track.providerId).isEqualTo("jiosaavn")
        assertThat(track.providerTrackId).isEqualTo("iycr0gEh")
        assertThat(track.title).isEqualTo("Taare & Sitare")
        assertThat(track.artist).isEqualTo("Saswat Balan, Farak")
        assertThat(track.album).isEqualTo("Deewar Ke Uss Paar")
        assertThat(track.durationMs).isEqualTo(180_000L)
        assertThat(track.artworkUrl).isEqualTo("https://c.saavncdn.com/508/album-500x500.jpg")
        assertThat(track.streamUri).isEqualTo("https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_320.mp4")
        assertThat(track.capabilities).containsExactly("SEARCH", "METADATA", "STREAM", "LYRICS").inOrder()

        val playbackCap = provider.getPlaybackCapability(track)
        assertThat(playbackCap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        playbackCap as PlaybackCapability.FullPlayback
        assertThat(playbackCap.streamUrl).isEqualTo(track.streamUri)

        val downloadCap = provider.getDownloadCapability(track)
        assertThat(downloadCap).isInstanceOf(DownloadCapability.Downloadable::class.java)
        downloadCap as DownloadCapability.Downloadable
        assertThat(downloadCap.sourceUrl).isEqualTo(track.streamUri)
        assertThat(downloadCap.fileName).isEqualTo("Saswat Balan, Farak - Taare & Sitare.mp4")

        val downloadInfoResult = provider.getDownloadInfo(track)
        assertThat(downloadInfoResult).isInstanceOf(Result.Success::class.java)
        val downloadInfo = (downloadInfoResult as Result.Success).data
        assertThat(downloadInfo).isNotNull()
        assertThat(downloadInfo?.sourceUrl).isEqualTo(track.streamUri)
        assertThat(downloadInfo?.format).isEqualTo("audio/mp4")
    }

    @Test
    fun search_withEmptyQuery_returnsEmptyListWithoutNetwork() = runTest {
        val result = provider.search("   ", 10)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success
        assertThat(result.data).isEmpty()
        assertThat(mockWebServer.requestCount).isEqualTo(0)
    }

    @Test
    fun getTrack_withValidResponse_returnsTrack() = runTest {
        val sampleResponse = """
            {
              "songs": [
                {
                  "id": "iycr0gEh",
                  "title": "Taare",
                  "subtitle": "Saswat Balan - Single",
                  "image": "https://c.saavncdn.com/508/album-150x150.jpg",
                  "more_info": {
                    "album": "Single Album",
                    "duration": "200",
                    "320kbps": "true",
                    "encrypted_media_url": "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyok8+Kkj4UVVjmqr+I7Pa/cfiBl0GDvlxr/4/xBOO0rPWqTqdHcZrbhw7tS9a8Gtq"
                  }
                }
              ]
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleResponse))

        val result = provider.getTrack("iycr0gEh")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success
        assertThat(result.data).isNotNull()
        val track = result.data!!
        assertThat(track.providerTrackId).isEqualTo("iycr0gEh")
        assertThat(track.title).isEqualTo("Taare")
        assertThat(track.streamUri).isEqualTo("https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_320.mp4")

        val streamUrlResult = provider.getStreamUrl(track)
        assertThat(streamUrlResult).isInstanceOf(Result.Success::class.java)
        assertThat((streamUrlResult as Result.Success).data).isEqualTo(track.streamUri)
    }

    @Test
    fun search_extractsOptionalAlbumArtistLanguageAndOrderingMetadata() = runTest {
        val sampleResponse = """
            {
              "total": 1,
              "results": [
                {
                  "id": "js_meta_1",
                  "title": "Safar",
                  "language": "hindi",
                  "year": "2023",
                  "image": "https://c.saavncdn.com/111/cover-150x150.jpg",
                  "more_info": {
                    "album": "Musafir",
                    "album_id": "alb_9988",
                    "duration": "240",
                    "release_date": "2023-11-10",
                    "track_number": "3",
                    "genre": "Indie",
                    "320kbps": "false",
                    "artistMap": {
                      "primary_artists": [
                        { "id": "art_501", "name": "Kaavish" }
                      ]
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleResponse))

        val result = provider.search("Safar", 5) as Result.Success
        val track = result.data.single()

        assertThat(track.providerAlbumId).isEqualTo("alb_9988")
        assertThat(track.providerArtistId).isEqualTo("art_501")
        assertThat(track.language).isEqualTo("hindi")
        assertThat(track.releaseDate).isEqualTo("2023-11-10")
        assertThat(track.trackNumber).isEqualTo(3)
        assertThat(track.genres).containsExactly("Indie")
        assertThat(track.extra["album_id"]).isEqualTo("alb_9988")
        assertThat(track.extra["artist_id"]).isEqualTo("art_501")
        assertThat(track.extra["language"]).isEqualTo("hindi")
        assertThat(track.extra["track_number"]).isEqualTo("3")
    }

    @Test
    fun mapToProviderTrack_handlesNullAndMissingOptionalMetadataSafely() {
        val rawJson = gson.fromJson(
            """
            {
              "id": "js_sparse_1",
              "title": "Sparse Track",
              "language": null,
              "year": null,
              "more_info": {
                "album_id": null,
                "track_number": "abc",
                "duration": "90",
                "artistMap": {
                  "primary_artists": [
                    { "id": null, "name": "Solo Artist" }
                  ]
                }
              }
            }
            """.trimIndent(),
            com.google.gson.JsonObject::class.java
        )

        val track = provider.mapToProviderTrack(rawJson)!!
        assertThat(track.providerTrackId).isEqualTo("js_sparse_1")
        assertThat(track.artist).isEqualTo("Solo Artist")
        assertThat(track.providerAlbumId).isNull()
        assertThat(track.providerArtistId).isNull()
        assertThat(track.language).isNull()
        assertThat(track.releaseDate).isNull()
        assertThat(track.trackNumber).isEqualTo(0)
        assertThat(track.genres).isEmpty()
    }

    @Test
    fun catalogBrowse_remainsExplicitlyUnsupportedUntilEndpointFixturesVerified() = runTest {
        assertThat(
            com.arclune.domain.catalog.CatalogCapabilitySupport.searchAlbumsOrUnsupported(
                provider, "jiosaavn", "Safar"
            )
        ).isEqualTo(com.arclune.domain.catalog.CatalogResult.Unsupported("jiosaavn", "searchAlbums"))
        assertThat(
            com.arclune.domain.catalog.CatalogCapabilitySupport.getAlbumOrUnsupported(
                provider, "jiosaavn", "alb_9988"
            )
        ).isEqualTo(com.arclune.domain.catalog.CatalogResult.Unsupported("jiosaavn", "getAlbum"))
        assertThat(
            com.arclune.domain.catalog.CatalogCapabilitySupport.getArtistOrUnsupported(
                provider, "jiosaavn", "art_501"
            )
        ).isEqualTo(com.arclune.domain.catalog.CatalogResult.Unsupported("jiosaavn", "getArtist"))
    }
}
