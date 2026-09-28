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
}
