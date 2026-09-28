package com.arclune.data.lyrics

import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import java.io.IOException

class NetEaseLyricsProviderTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()

    @Test
    fun getLyrics_whenSuccessful_executesSearchAndLrcFetchAndReturnsSynced() = runTest(testDispatcher) {
        val recordedRequests = mutableListOf<Request>()

        val searchResponseJson = """
            {
                "result": {
                    "songs": [
                        {
                            "id": 186016,
                            "name": "Yellow"
                        }
                    ]
                },
                "code": 200
            }
        """.trimIndent()

        val lyricResponseJson = """
            {
                "lrc": {
                    "version": 1,
                    "lyric": "[00:15.30] Look at the stars\n[00:20.500] Look how they shine for you\n[01:02] And everything you do"
                },
                "code": 200
            }
        """.trimIndent()

        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                recordedRequests.add(request)
                val url = request.url.toString()

                val body = when {
                    url.contains("search/get/web") -> searchResponseJson
                    url.contains("song/lyric") -> lyricResponseJson
                    else -> """{}"""
                }

                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = NetEaseLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Yellow", artist = "Coldplay")

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        val synced = result as LyricsState.Synced
        assertThat(synced.lines).hasSize(3)
        assertThat(synced.lines[0]).isEqualTo(SyncedLine(15300L, "Look at the stars"))
        assertThat(synced.lines[1]).isEqualTo(SyncedLine(20500L, "Look how they shine for you"))
        assertThat(synced.lines[2]).isEqualTo(SyncedLine(62000L, "And everything you do"))

        // Verify request 1 (Search POST)
        assertThat(recordedRequests).hasSize(2)
        val searchReq = recordedRequests[0]
        assertThat(searchReq.method).isEqualTo("POST")
        assertThat(searchReq.url.toString()).contains("https://music.163.com/api/search/get/web")

        // Verify request 2 (Lyric GET)
        val lyricReq = recordedRequests[1]
        assertThat(lyricReq.method).isEqualTo("GET")
        assertThat(lyricReq.url.queryParameter("id")).isEqualTo("186016")
        assertThat(lyricReq.url.queryParameter("lv")).isEqualTo("1")
        assertThat(lyricReq.url.queryParameter("kv")).isEqualTo("1")
        assertThat(lyricReq.url.queryParameter("tv")).isEqualTo("-1")
        assertThat(lyricReq.url.queryParameter("yv")).isEqualTo("1")
    }

    @Test
    fun getLyrics_whenSearchFindsNoSongs_returnsUnavailable() = runTest(testDispatcher) {
        val emptySearchJson = """{"result": {"songs": []}, "code": 200}"""

        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(emptySearchJson.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = NetEaseLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Nonexistent Song", artist = "Ghost Artist")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun getLyrics_whenSearchHttpFails_returnsUnavailable() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(500)
                    .message("Internal Server Error")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = NetEaseLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Yellow", artist = "Coldplay")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun getLyrics_whenLrcHasNoValidTimestamps_returnsUnavailable() = runTest(testDispatcher) {
        val searchResponseJson = """{"result": {"songs": [{"id": 12345}]}, "code": 200}"""
        val plainOnlyLrcJson = """{"lrc": {"lyric": "Plain lyrics without any timestamp brackets"}, "code": 200}"""

        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val body = if (url.contains("search")) searchResponseJson else plainOnlyLrcJson
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = NetEaseLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Yellow", artist = "Coldplay")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun getLyrics_whenLrcIsNull_orNoLyricTag_returnsUnavailable() = runTest(testDispatcher) {
        val searchResponseJson = """{"result": {"songs": [{"id": 12345}]}, "code": 200}"""
        val noLyricJson = """{"nolyric": true, "code": 200}"""

        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val body = if (url.contains("search")) searchResponseJson else noLyricJson
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = NetEaseLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Yellow", artist = "Coldplay")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun getLyrics_whenNetworkThrowsIOException_returnsUnavailableGracefully() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor {
                throw IOException("Network unreachable")
            }
            .build()

        val provider = NetEaseLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Yellow", artist = "Coldplay")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun getLyrics_whenTitleAndArtistBlank_returnsUnavailableImmediatelyWithoutNetwork() = runTest(testDispatcher) {
        var networkCalled = false
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                networkCalled = true
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = NetEaseLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "  ", artist = "")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
        assertThat(networkCalled).isFalse()
    }

    @Test
    fun parseLrc_whenYrcFormat_parsesWordLevelSyllableTimings() {
        val yrcContent = """
            [14250,3120](14250,500,0)Hello (14750,800,0)world
            [18000,2000](18000,1000,0)Singing (19000,1000,0)loud
        """.trimIndent()

        val provider = NetEaseLyricsProvider()
        val lines = provider.parseLrc(yrcContent)

        assertThat(lines).hasSize(2)
        assertThat(lines[0].timeMs).isEqualTo(14250L)
        assertThat(lines[0].text).isEqualTo("Hello world")
        assertThat(lines[0].words).hasSize(2)
        assertThat(lines[0].words[0].text).isEqualTo("Hello")
        assertThat(lines[0].words[0].startMs).isEqualTo(14250L)
        assertThat(lines[0].words[0].endMs).isEqualTo(14750L)
        assertThat(lines[0].words[1].text).isEqualTo("world")
        assertThat(lines[0].words[1].startMs).isEqualTo(14750L)
        assertThat(lines[0].words[1].endMs).isEqualTo(15550L)

        assertThat(lines[1].timeMs).isEqualTo(18000L)
        assertThat(lines[1].text).isEqualTo("Singing loud")
        assertThat(lines[1].words).hasSize(2)
    }

    @Test
    fun parseLrc_whenEnhancedLrcFormat_parsesWordTimings() {
        val enhancedLrc = """
            [00:15.30] <00:15.30>Hello <00:15.80>there
        """.trimIndent()

        val provider = NetEaseLyricsProvider()
        val lines = provider.parseLrc(enhancedLrc)

        assertThat(lines).hasSize(1)
        assertThat(lines[0].timeMs).isEqualTo(15300L)
        assertThat(lines[0].text).isEqualTo("Hello there")
        assertThat(lines[0].words).hasSize(2)
        assertThat(lines[0].words[0].text).isEqualTo("Hello")
        assertThat(lines[0].words[0].startMs).isEqualTo(15300L)
        assertThat(lines[0].words[0].endMs).isEqualTo(15800L)
        assertThat(lines[0].words[1].text).isEqualTo("there")
        assertThat(lines[0].words[1].startMs).isEqualTo(15800L)
    }
}
