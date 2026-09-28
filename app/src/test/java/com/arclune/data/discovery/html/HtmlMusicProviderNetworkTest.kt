package com.arclune.data.discovery.html

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalCoroutinesApi::class)
class HtmlMusicProviderNetworkTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    private val testDispatcher = StandardTestDispatcher()
    private val parser = HtmlMusicParser()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = OkHttpClient.Builder()
            .connectTimeout(500, TimeUnit.MILLISECONDS)
            .readTimeout(500, TimeUnit.MILLISECONDS)
            .build()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun createProvider(
        allowStreaming: Boolean = true,
        allowDownloading: Boolean = false
    ): HtmlMusicProvider {
        val serverUrl = server.url("/search")
        val config = HtmlMusicProviderConfig(
            providerId = "test_html_provider",
            providerName = "Test HTML Provider",
            searchUrl = serverUrl,
            queryParameterName = "q",
            resultSelector = ".sound-item",
            trackIdAttribute = "data-id",
            titleSelector = ".title",
            artistSelector = ".artist",
            durationSelector = ".duration",
            resourceUrlAttribute = "data-audio-url",
            detailUrlSelector = ".download-btn",
            detailUrlAttribute = "href",
            baseUrl = serverUrl,
            allowStreaming = allowStreaming,
            allowDownloading = allowDownloading
        )
        return HtmlMusicProvider(config, client, parser, testDispatcher)
    }

    @Test
    fun search_http200_successWithParsedTracks() = runTest(testDispatcher) {
        val html = """
            <div class="sound-item" data-id="101" data-audio-url="https://audio.example.com/101.mp3">
                <span class="artist">Dua Lipa</span>
                <span class="title">Levitating</span>
                <span class="duration">03:23</span>
                <a class="download-btn" href="/track/101">Download</a>
            </div>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val provider = createProvider(allowStreaming = true, allowDownloading = false)
        val result = provider.search("dua lipa", limit = 10)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val tracks = (result as Result.Success).data
        assertThat(tracks).hasSize(1)

        val track = tracks[0]
        assertThat(track.providerId).isEqualTo("test_html_provider")
        assertThat(track.providerTrackId).isEqualTo("101")
        assertThat(track.artist).isEqualTo("Dua Lipa")
        assertThat(track.title).isEqualTo("Levitating")
        assertThat(track.durationMs).isEqualTo(203_000L)
        assertThat(track.extra["resourceUrl"]).isEqualTo("https://audio.example.com/101.mp3")

        // Playback capability verification (allowStreaming = true)
        val playbackCap = provider.getPlaybackCapability(track)
        assertThat(playbackCap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        assertThat((playbackCap as PlaybackCapability.FullPlayback).streamUrl)
            .isEqualTo("https://audio.example.com/101.mp3")

        // Download capability verification (allowDownloading = false default)
        val downloadCap = provider.getDownloadCapability(track)
        assertThat(downloadCap).isEqualTo(DownloadCapability.NotDownloadable)

        // getStreamUrl verification
        val streamUrlResult = provider.getStreamUrl(track)
        assertThat(streamUrlResult).isInstanceOf(Result.Success::class.java)
        assertThat((streamUrlResult as Result.Success).data).isEqualTo("https://audio.example.com/101.mp3")

        // getDownloadInfo verification
        val downloadInfoResult = provider.getDownloadInfo(track)
        assertThat(downloadInfoResult).isInstanceOf(Result.Success::class.java)
        assertThat((downloadInfoResult as Result.Success).data).isNull()

        // getTrack cached lookup
        val getTrackResult = provider.getTrack("101")
        assertThat(getTrackResult).isInstanceOf(Result.Success::class.java)
        assertThat((getTrackResult as Result.Success).data).isEqualTo(track)
    }

    @Test
    fun search_streamingDisabled_reportsNotPlayable() = runTest(testDispatcher) {
        val html = """
            <div class="sound-item" data-id="102" data-audio-url="https://audio.example.com/102.mp3">
                <span class="title">Track Without Stream Rights</span>
            </div>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(html))

        val provider = createProvider(allowStreaming = false, allowDownloading = false)
        val result = provider.search("test", limit = 5)

        val tracks = (result as Result.Success).data
        val track = tracks[0]

        assertThat(provider.getPlaybackCapability(track)).isEqualTo(PlaybackCapability.NotPlayable)
        assertThat((provider.getStreamUrl(track) as Result.Success).data).isNull()
    }

    @Test
    fun search_http404_returnsResultError() = runTest(testDispatcher) {
        server.enqueue(MockResponse().setResponseCode(404).setBody("Not Found"))

        val provider = createProvider()
        val result = provider.search("query", limit = 10)

        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun search_http403_returnsResultError() = runTest(testDispatcher) {
        server.enqueue(MockResponse().setResponseCode(403).setBody("Forbidden"))

        val provider = createProvider()
        val result = provider.search("query", limit = 10)

        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun search_http429_returnsResultError() = runTest(testDispatcher) {
        server.enqueue(MockResponse().setResponseCode(429).setBody("Rate limit exceeded"))

        val provider = createProvider()
        val result = provider.search("query", limit = 10)

        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun search_http500_returnsResultError() = runTest(testDispatcher) {
        server.enqueue(MockResponse().setResponseCode(500).setBody("Internal Server Error"))

        val provider = createProvider()
        val result = provider.search("query", limit = 10)

        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun search_networkTimeout_returnsResultErrorGracefully() = runTest(testDispatcher) {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        val provider = createProvider()
        val result = provider.search("query", limit = 10)

        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun search_malformedHtml_returnsEmptyListWithoutCrashing() = runTest(testDispatcher) {
        server.enqueue(MockResponse().setResponseCode(200).setBody("<<<broken<<html"))

        val provider = createProvider()
        val result = provider.search("query", limit = 10)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
    }

    @Test
    fun search_queryPropagation_producesDifferentOutgoingRequestUrlsWithEncodedParameters() = runTest(testDispatcher) {
        val serverUrl = server.url("/search")
        val config = HtmlMusicProviderConfig(
            providerId = "mp3pm",
            providerName = "MP3.pm",
            searchUrl = serverUrl,
            queryParameterName = "q",
            defaultQueryParams = mapOf("a" to "redirect"),
            resultSelector = ".sound-item",
            trackIdAttribute = "data-id",
            titleSelector = ".title",
            baseUrl = serverUrl
        )
        val provider = HtmlMusicProvider(config, client, parser, testDispatcher)

        server.enqueue(MockResponse().setResponseCode(200).setBody("<html></html>"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html></html>"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("<html></html>"))

        provider.search("adele", limit = 10)
        provider.search("metallica", limit = 10)
        provider.search("Dua Lipa", limit = 10)

        val request1 = server.takeRequest()
        val request2 = server.takeRequest()
        val request3 = server.takeRequest()

        val url1 = request1.requestUrl!!
        val url2 = request2.requestUrl!!
        val url3 = request3.requestUrl!!

        // Verify request 1 parameter propagation
        assertThat(url1.queryParameter("a")).isEqualTo("redirect")
        assertThat(url1.queryParameter("q")).isEqualTo("adele")

        // Verify request 2 parameter propagation
        assertThat(url2.queryParameter("a")).isEqualTo("redirect")
        assertThat(url2.queryParameter("q")).isEqualTo("metallica")

        // URLs must be distinct
        assertThat(url1.toString()).isNotEqualTo(url2.toString())

        // Verify request 3 query representation and proper encoding
        assertThat(url3.queryParameter("a")).isEqualTo("redirect")
        assertThat(url3.queryParameter("q")).isEqualTo("Dua Lipa")
        assertThat(request3.path).contains("q=Dua")
    }

    @Test
    fun search_separateQueries_returnDistinctResultsWithoutCrossQueryCollision() = runTest(testDispatcher) {
        val serverUrl = server.url("/search")
        val config = HtmlMusicProviderConfig(
            providerId = "mp3pm",
            providerName = "MP3.pm",
            searchUrl = serverUrl,
            queryParameterName = "q",
            defaultQueryParams = mapOf("a" to "redirect"),
            resultSelector = ".sound-item",
            trackIdAttribute = "data-id",
            titleSelector = ".title",
            artistSelector = ".artist",
            baseUrl = serverUrl
        )
        val provider = HtmlMusicProvider(config, client, parser, testDispatcher)

        val adeleHtml = """
            <div class="sound-item" data-id="adele_1" data-audio-url="https://audio.example.com/adele.mp3">
                <span class="artist">Adele</span>
                <span class="title">Hello</span>
            </div>
        """.trimIndent()
        val metallicaHtml = """
            <div class="sound-item" data-id="metallica_1" data-audio-url="https://audio.example.com/metallica.mp3">
                <span class="artist">Metallica</span>
                <span class="title">Enter Sandman</span>
            </div>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(adeleHtml))
        server.enqueue(MockResponse().setResponseCode(200).setBody(metallicaHtml))

        val adeleResult = provider.search("adele", limit = 10)
        val metallicaResult = provider.search("metallica", limit = 10)

        assertThat(adeleResult).isInstanceOf(Result.Success::class.java)
        assertThat(metallicaResult).isInstanceOf(Result.Success::class.java)

        val adeleTracks = (adeleResult as Result.Success).data
        val metallicaTracks = (metallicaResult as Result.Success).data

        assertThat(adeleTracks).hasSize(1)
        assertThat(adeleTracks[0].artist).isEqualTo("Adele")

        assertThat(metallicaTracks).hasSize(1)
        assertThat(metallicaTracks[0].artist).isEqualTo("Metallica")

        // Ensure distinct track IDs and artists between the two searches
        assertThat(adeleTracks[0].providerTrackId).isNotEqualTo(metallicaTracks[0].providerTrackId)
    }
}
