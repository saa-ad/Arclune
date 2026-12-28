package com.arclune.data.discovery.netease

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
import java.nio.charset.StandardCharsets

class NetEaseMusicProviderTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var provider: NetEaseMusicProvider
    private val gson = Gson()

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        okHttpClient = OkHttpClient()
        provider = NetEaseMusicProvider(
            okHttpClient = okHttpClient,
            gson = gson,
            ioDispatcher = Dispatchers.Unconfined
        ).apply {
            searchBaseUrl = mockWebServer.url("/api/search/get").toString()
            songDetailBaseUrl = mockWebServer.url("/api/song/detail").toString()
            eapiBaseUrl = mockWebServer.url("/eapi/song/enhance/player/url/v1").toString()
        }
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun providerIdentity_isCorrect() {
        assertThat(provider.providerId).isEqualTo("netease")
        assertThat(provider.providerName).isEqualTo("NetEase Cloud Music")
    }

    @Test
    fun search_withValidResponse_parsesTrackCorrectly() = runTest {
        val sampleSearchResponse = """
            {
              "result": {
                "songs": [
                  {
                    "id": 1342426500,
                    "name": "Colors",
                    "artists": [
                      { "id": 964486, "name": "Tobu" }
                    ],
                    "album": {
                      "id": 2943226,
                      "name": "Colors",
                      "picUrl": "https://p1.music.126.net/sample.jpg"
                    },
                    "duration": 279419,
                    "fee": 0
                  }
                ]
              },
              "code": 200
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleSearchResponse))

        val result = provider.search("Colors", 10)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success

        assertThat(result.data).hasSize(1)
        val track = result.data.first()

        assertThat(track.providerId).isEqualTo("netease")
        assertThat(track.providerTrackId).isEqualTo("1342426500")
        assertThat(track.title).isEqualTo("Colors")
        assertThat(track.artist).isEqualTo("Tobu")
        assertThat(track.album).isEqualTo("Colors")
        assertThat(track.durationMs).isEqualTo(279419L)
        assertThat(track.artworkUrl).isEqualTo("https://p1.music.126.net/sample.jpg?param=500y500")
        assertThat(track.capabilities).contains("STREAM")
    }

    @Test
    fun search_emptyQuery_returnsEmptyWithoutNetworkCall() = runTest {
        val result = provider.search("   ", 10)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
        assertThat(mockWebServer.requestCount).isEqualTo(0)
    }

    @Test
    fun search_upstreamError_returnsResultError() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(500).setBody("Server Error"))

        val result = provider.search("Test", 10)
        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun getTrack_withValidDetailAndEapiStream_resolvesPlayableTrack() = runTest {
        val detailResponse = """
            {
              "songs": [
                {
                  "name": "Colors",
                  "id": 1342426500,
                  "artists": [
                    { "name": "Tobu" }
                  ],
                  "album": {
                    "name": "Colors",
                    "picUrl": "https://p1.music.126.net/sample.jpg"
                  },
                  "duration": 279419
                }
              ],
              "code": 200
            }
        """.trimIndent()

        val eapiPlainResponse = """
            {
              "data": [
                {
                  "id": 1342426500,
                  "url": "https://m8.music.126.net/20261019/sample.mp3",
                  "code": 200,
                  "freeTrialInfo": null
                }
              ],
              "code": 200
            }
        """.trimIndent()

        // 1. Song detail response
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(detailResponse))
        // 2. EAPI player response
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(eapiPlainResponse))

        val result = provider.getTrack("1342426500")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        val track = (result as Result.Success).data
        assertThat(track).isNotNull()
        track!!

        assertThat(track.providerId).isEqualTo("netease")
        assertThat(track.providerTrackId).isEqualTo("1342426500")
        assertThat(track.title).isEqualTo("Colors")
        assertThat(track.artist).isEqualTo("Tobu")
        assertThat(track.streamUri).isEqualTo("https://m8.music.126.net/20261019/sample.mp3")

        val playbackCap = provider.getPlaybackCapability(track)
        assertThat(playbackCap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        assertThat((playbackCap as PlaybackCapability.FullPlayback).streamUrl).isEqualTo("https://m8.music.126.net/20261019/sample.mp3")

        val streamUrlResult = provider.getStreamUrl(track)
        assertThat((streamUrlResult as Result.Success).data).isEqualTo("https://m8.music.126.net/20261019/sample.mp3")

        val downloadCap = provider.getDownloadCapability(track)
        assertThat(downloadCap).isInstanceOf(DownloadCapability.Downloadable::class.java)
        downloadCap as DownloadCapability.Downloadable
        assertThat(downloadCap.sourceUrl).isEqualTo("https://m8.music.126.net/20261019/sample.mp3")
        assertThat(downloadCap.fileName).isEqualTo("Tobu - Colors.mp3")

        val downloadInfoResult = provider.getDownloadInfo(track)
        val downloadInfo = (downloadInfoResult as Result.Success).data
        assertThat(downloadInfo?.sourceUrl).isEqualTo("https://m8.music.126.net/20261019/sample.mp3")
        assertThat(downloadInfo?.fileName).isEqualTo("Tobu - Colors.mp3")
    }

    @Test
    fun getTrack_withEncryptedEapiStream_decryptsAndResolvesSuccessfully() = runTest {
        val detailResponse = """
            {
              "songs": [
                {
                  "name": "Test Song",
                  "id": 12345,
                  "artists": [
                    { "name": "Artist A" }
                  ],
                  "album": {
                    "name": "Album A",
                    "picUrl": "https://p1.music.126.net/art.jpg"
                  },
                  "duration": 200000
                }
              ],
              "code": 200
            }
        """.trimIndent()

        val eapiPlain = """
            {
              "data": [
                {
                  "id": 12345,
                  "url": "http://m801.music.126.net/audio.mp3",
                  "code": 200,
                  "freeTrialInfo": null
                }
              ],
              "code": 200
            }
        """.trimIndent()

        val encryptedBytes = NetEaseCryptoUtil.aesEcbEncrypt(eapiPlain.toByteArray(StandardCharsets.UTF_8))

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(detailResponse))
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(encryptedBytes)))

        val result = provider.getTrack("12345")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        val track = (result as Result.Success).data
        assertThat(track?.streamUri).isEqualTo("http://m801.music.126.net/audio.mp3")
    }

    @Test
    fun getTrack_unavailableTrack_returnsNull() = runTest {
        val detailResponse = """
            {
              "songs": [],
              "code": 200
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(detailResponse))

        val result = provider.getTrack("999999999")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isNull()
    }

    @Test
    fun getTrack_unavailableStreamUrl_marksNotPlayable() = runTest {
        val detailResponse = """
            {
              "songs": [
                {
                  "name": "Restricted Song",
                  "id": 11111,
                  "artists": [{ "name": "Artist B" }],
                  "album": { "name": "Album B", "picUrl": null },
                  "duration": 180000
                }
              ],
              "code": 200
            }
        """.trimIndent()

        val eapi404Response = """
            {
              "data": [
                {
                  "id": 11111,
                  "url": null,
                  "code": 404,
                  "freeTrialInfo": null
                }
              ],
              "code": 200
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(detailResponse))
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(eapi404Response))

        val result = provider.getTrack("11111")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        val track = (result as Result.Success).data
        assertThat(track).isNotNull()
        track!!

        assertThat(track.streamUri).isNull()
        val cap = provider.getPlaybackCapability(track)
        assertThat(cap).isEqualTo(PlaybackCapability.NotPlayable)

        val downloadCap = provider.getDownloadCapability(track)
        assertThat(downloadCap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun getTrack_vipPreviewTrial_marksNotPlayable() = runTest {
        val detailResponse = """
            {
              "songs": [
                {
                  "name": "VIP Only",
                  "id": 22222,
                  "artists": [{ "name": "Artist C" }],
                  "album": { "name": "VIP Album", "picUrl": null },
                  "duration": 210000
                }
              ],
              "code": 200
            }
        """.trimIndent()

        val eapiTrialResponse = """
            {
              "data": [
                {
                  "id": 22222,
                  "url": "http://m8.music.126.net/trial.mp3",
                  "code": 200,
                  "freeTrialInfo": { "start": 0, "end": 30 }
                }
              ],
              "code": 200
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(detailResponse))
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(eapiTrialResponse))

        val result = provider.getTrack("22222")
        val track = (result as Result.Success).data!!

        // Full stream must be null because only trial is available
        assertThat(track.streamUri).isNull()
        val cap = provider.getPlaybackCapability(track)
        assertThat(cap).isEqualTo(PlaybackCapability.NotPlayable)
    }

    @Test
    fun cryptoUtil_encryptAndDecryptRoundtrip_matches() {
        val original = "Test payload for NetEase EAPI encryption roundtrip"
        val encrypted = NetEaseCryptoUtil.aesEcbEncrypt(original.toByteArray(StandardCharsets.UTF_8))
        val decryptedBytes = NetEaseCryptoUtil.aesEcbDecrypt(encrypted)
        val decrypted = String(decryptedBytes, StandardCharsets.UTF_8)
        assertThat(decrypted).isEqualTo(original)
    }

    @Test
    fun searchAndGetTrack_propagateProviderAlbumAndArtistIdsWithoutFabrication() = runTest {
        val searchJson = """
            {
              "result": {
                "songs": [
                  {
                    "id": 4444,
                    "name": "Track NE",
                    "artists": [{ "id": 888, "name": "Artist NE" }],
                    "album": { "id": 777, "name": "Album NE" },
                    "duration": 180000,
                    "fee": 0
                  }
                ]
              },
              "code": 200
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(searchJson))
        val searched = (provider.search("Track NE", 10) as Result.Success).data.single()
        assertThat(searched.providerAlbumId).isEqualTo("777")
        assertThat(searched.providerArtistId).isEqualTo("888")
        assertThat(searched.extra["albumId"]).isEqualTo("777")
        assertThat(searched.extra["album_id"]).isEqualTo("777")
        assertThat(searched.extra["artist_id"]).isEqualTo("888")

        val detailJson = """
            {
              "songs": [
                {
                  "id": 4444,
                  "name": "Track NE",
                  "artists": [{ "id": 888, "name": "Artist NE" }],
                  "album": { "id": 777, "name": "Album NE" },
                  "duration": 180000,
                  "fee": 0
                }
              ],
              "code": 200
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(detailJson))
        mockWebServer.enqueue(MockResponse().setResponseCode(500))
        val detailed = (provider.getTrack("4444") as Result.Success).data!!
        assertThat(detailed.providerAlbumId).isEqualTo("777")
        assertThat(detailed.providerArtistId).isEqualTo("888")
        assertThat(detailed.extra["album_id"]).isEqualTo("777")
        assertThat(detailed.extra["artist_id"]).isEqualTo("888")
    }
}
