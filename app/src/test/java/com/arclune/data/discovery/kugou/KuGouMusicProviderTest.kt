package com.arclune.data.discovery.kugou

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test

class KuGouMusicProviderTest {

    private lateinit var mockWebServer: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var provider: KuGouMusicProvider
    private val gson = Gson()

    @Before
    fun setUp() {
        mockWebServer = MockWebServer()
        mockWebServer.start()

        okHttpClient = OkHttpClient()
        provider = KuGouMusicProvider(
            okHttpClient = okHttpClient,
            gson = gson,
            ioDispatcher = Dispatchers.Unconfined
        ).apply {
            searchBaseUrl = mockWebServer.url("/api/v3/search/song").toString()
            searchFallbackUrl = ""
            songInfoBaseUrl = mockWebServer.url("/app/i/getSongInfo.php").toString()
            songInfoFallbackUrl = ""
        }
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
    }

    @Test
    fun providerIdentity_isCorrect() {
        assertThat(provider.providerId).isEqualTo("kugou")
        assertThat(provider.providerName).isEqualTo("KuGou Music")
    }

    @Test
    fun search_withValidFreeResponse_parsesTrackCorrectly() = runTest {
        val sampleSearchJson = """
            {
              "status": 1,
              "errcode": 0,
              "data": {
                "info": [
                  {
                    "hash": "e1eca765bfe852f54d5446e49e5792de",
                    "songname": "Hope",
                    "singername": "Tobu",
                    "album_name": "Turn it Up House",
                    "album_id": "9485640",
                    "duration": 288,
                    "privilege": 0,
                    "pay_type": 0,
                    "trans_param": {
                      "union_cover": "http://imge.kugou.com/stdmusic/{size}/20180816/20180816171745400754.jpg"
                    },
                    "group": []
                  }
                ]
              }
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleSearchJson))

        val result = provider.search("Tobu Hope", 10)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success

        assertThat(result.data).hasSize(1)
        val track = result.data.first()

        assertThat(track.providerId).isEqualTo("kugou")
        assertThat(track.providerTrackId).isEqualTo("e1eca765bfe852f54d5446e49e5792de")
        assertThat(track.title).isEqualTo("Hope")
        assertThat(track.artist).isEqualTo("Tobu")
        assertThat(track.album).isEqualTo("Turn it Up House")
        assertThat(track.durationMs).isEqualTo(288000L)
        assertThat(track.artworkUrl).isEqualTo("https://imge.kugou.com/stdmusic/400/20180816/20180816171745400754.jpg")
        assertThat(track.capabilities).contains("STREAM")
    }

    @Test
    fun search_withVipMainTrack_prefersFreeGroupTrack() = runTest {
        val sampleVipSearchJson = """
            {
              "status": 1,
              "errcode": 0,
              "data": {
                "info": [
                  {
                    "hash": "vip_main_hash_12345",
                    "songname": "Faded",
                    "singername": "Alan Walker",
                    "album_name": "Different World",
                    "album_id": "1001",
                    "duration": 212,
                    "privilege": 8,
                    "pay_type": 3,
                    "trans_param": {
                      "union_cover": "http://imge.kugou.com/stdmusic/{size}/cover.jpg"
                    },
                    "group": [
                      {
                        "hash": "free_group_hash_67890",
                        "privilege": 0,
                        "pay_type": 0
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleVipSearchJson))

        val result = provider.search("Alan Walker Faded", 10)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success

        assertThat(result.data).hasSize(1)
        val track = result.data.first()

        // Should adopt the free hash from group
        assertThat(track.providerTrackId).isEqualTo("free_group_hash_67890")
        assertThat(track.capabilities).contains("STREAM")
    }

    @Test
    fun search_emptyQuery_returnsEmptyWithoutNetworkCall() = runTest {
        val result = provider.search("   ", 10)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success
        assertThat(result.data).isEmpty()
        assertThat(mockWebServer.requestCount).isEqualTo(0)
    }

    @Test
    fun getTrack_withValidPlayInfo_resolvesStreamAndMetadata() = runTest {
        val samplePlayInfoJson = """
            {
              "errcode": 0,
              "songName": "Hope",
              "singerName": "Tobu",
              "albumid": 9485640,
              "album_name": "Turn it Up House",
              "timeLength": 288,
              "url": "https://sharefs.kugou.com/20261020/stream.mp3",
              "album_img": "http://imge.kugou.com/stdmusic/{size}/cover.jpg"
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(samplePlayInfoJson))

        val result = provider.getTrack("e1eca765bfe852f54d5446e49e5792de")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success

        val track = result.data
        assertThat(track).isNotNull()
        assertThat(track!!.title).isEqualTo("Hope")
        assertThat(track.artist).isEqualTo("Tobu")
        assertThat(track.durationMs).isEqualTo(288000L)
        assertThat(track.streamUri).isEqualTo("https://sharefs.kugou.com/20261020/stream.mp3")
        assertThat(track.artworkUrl).isEqualTo("https://imge.kugou.com/stdmusic/400/cover.jpg")
        assertThat(track.capabilities).contains("STREAM")
    }

    @Test
    fun getTrack_withBackupUrlFallback_resolvesStreamCorrectly() = runTest {
        val sampleBackupJson = """
            {
              "errcode": 0,
              "songName": "Fade",
              "singerName": "Alan Walker",
              "timeLength": 264,
              "url": "",
              "backup_url": [
                "http://sharefs.tx.kugou.com/backup/stream.mp3"
              ]
            }
        """.trimIndent()

        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleBackupJson))

        val result = provider.getTrack("2a77f96ba262827f643bd3e36a732014")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success

        val track = result.data
        assertThat(track).isNotNull()
        assertThat(track!!.streamUri).isEqualTo("https://sharefs.tx.kugou.com/backup/stream.mp3")
        assertThat(track.capabilities).contains("STREAM")
    }

    @Test
    fun getTrack_emptyId_returnsNullWithoutNetworkCall() = runTest {
        val result = provider.getTrack("   ")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success
        assertThat(result.data).isNull()
        assertThat(mockWebServer.requestCount).isEqualTo(0)
    }

    @Test
    fun getTrack_upstreamError_returnsError() = runTest {
        mockWebServer.enqueue(MockResponse().setResponseCode(500))

        val result = provider.getTrack("invalid_hash")
        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun getPlaybackCapability_withExistingStreamUri_returnsFullPlayback() = runTest {
        val track = provider.mapSearchSongToTrack(
            gson.fromJson(
                """{"hash":"h1","songname":"T","singername":"A","privilege":0,"pay_type":0}""",
                JsonObject::class.java
            )
        )!!.copy(streamUri = "https://sharefs.kugou.com/audio.mp3")

        val capability = provider.getPlaybackCapability(track)
        assertThat(capability).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        val full = capability as PlaybackCapability.FullPlayback
        assertThat(full.streamUrl).isEqualTo("https://sharefs.kugou.com/audio.mp3")
    }

    @Test
    fun getPlaybackCapability_withoutStreamUri_resolvesDynamically() = runTest {
        val track = provider.mapSearchSongToTrack(
            gson.fromJson(
                """{"hash":"dynamic_hash","songname":"T","singername":"A","privilege":0,"pay_type":0}""",
                JsonObject::class.java
            )
        )!!

        val playInfoResponse = """
            {
              "errcode": 0,
              "url": "https://sharefs.kugou.com/dynamic_stream.mp3"
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(playInfoResponse))

        val capability = provider.getPlaybackCapability(track)
        assertThat(capability).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        val full = capability as PlaybackCapability.FullPlayback
        assertThat(full.streamUrl).isEqualTo("https://sharefs.kugou.com/dynamic_stream.mp3")
    }

    @Test
    fun getPlaybackCapability_unresolvable_returnsNotPlayable() = runTest {
        val track = provider.mapSearchSongToTrack(
            gson.fromJson(
                """{"hash":"unresolvable_hash","songname":"T","singername":"A","privilege":8,"pay_type":3}""",
                JsonObject::class.java
            )
        )!!

        val playInfoResponse = """
            {
              "errcode": 0,
              "url": ""
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(playInfoResponse))

        val capability = provider.getPlaybackCapability(track)
        assertThat(capability).isEqualTo(PlaybackCapability.NotPlayable)
    }

    @Test
    fun getDownloadCapability_withStreamUrl_returnsDownloadable() = runTest {
        val track = provider.mapSearchSongToTrack(
            gson.fromJson(
                """{"hash":"dl_hash","songname":"Song Title","singername":"Artist Name","privilege":0,"pay_type":0}""",
                JsonObject::class.java
            )
        )!!.copy(streamUri = "https://sharefs.kugou.com/dl.mp3")

        val capability = provider.getDownloadCapability(track)
        assertThat(capability).isInstanceOf(DownloadCapability.Downloadable::class.java)
        val dl = capability as DownloadCapability.Downloadable
        assertThat(dl.sourceUrl).isEqualTo("https://sharefs.kugou.com/dl.mp3")
        assertThat(dl.fileName).isEqualTo("Artist Name - Song Title.mp3")
    }

    @Test
    fun getStreamUrl_returnsDirectStreamUrl() = runTest {
        val track = provider.mapSearchSongToTrack(
            gson.fromJson(
                """{"hash":"s_hash","songname":"S","singername":"A","privilege":0,"pay_type":0}""",
                JsonObject::class.java
            )
        )!!.copy(streamUri = "https://sharefs.kugou.com/direct.mp3")

        val result = provider.getStreamUrl(track)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success
        assertThat(result.data).isEqualTo("https://sharefs.kugou.com/direct.mp3")
    }

    @Test
    fun getDownloadInfo_returnsAudioMpegDownloadInfo() = runTest {
        val track = provider.mapSearchSongToTrack(
            gson.fromJson(
                """{"hash":"di_hash","songname":"Di Title","singername":"Di Artist","privilege":0,"pay_type":0}""",
                JsonObject::class.java
            )
        )!!.copy(streamUri = "https://sharefs.kugou.com/stream.mp3")

        val result = provider.getDownloadInfo(track)
        assertThat(result).isInstanceOf(Result.Success::class.java)
        result as Result.Success
        assertThat(result.data).isNotNull()
        assertThat(result.data!!.format).isEqualTo("audio/mpeg")
        assertThat(result.data!!.fileName).isEqualTo("Di Artist - Di Title.mp3")
    }

    @Test
    fun searchAndGetTrack_preserveAlbumAndOptionalArtistIdsWithoutFabrication() = runTest {
        val searchJson = """
            {
              "status": 1,
              "errcode": 0,
              "data": {
                "info": [
                  {
                    "hash": "kg_hash_1",
                    "songname": "KG Title",
                    "singername": "KG Artist",
                    "album_name": "KG Album",
                    "album_id": "9001",
                    "duration": 200,
                    "privilege": 0,
                    "pay_type": 0
                  }
                ]
              }
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(searchJson))
        val searched = (provider.search("KG Title", 10) as Result.Success).data.single()
        assertThat(searched.providerAlbumId).isEqualTo("9001")
        assertThat(searched.providerArtistId).isNull()
        assertThat(searched.extra["albumId"]).isEqualTo("9001")
        assertThat(searched.extra["album_id"]).isEqualTo("9001")
        assertThat(searched.extra["artist_id"]).isNull()

        val playInfoJson = """
            {
              "errcode": 0,
              "songName": "KG Title",
              "singerName": "KG Artist",
              "singerId": 321,
              "albumid": 9001,
              "album_name": "KG Album",
              "timeLength": 200,
              "url": "https://sharefs.kugou.com/kg_hash_1.mp3"
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(playInfoJson))
        val detailed = (provider.getTrack("kg_hash_1") as Result.Success).data!!
        assertThat(detailed.providerAlbumId).isEqualTo("9001")
        assertThat(detailed.providerArtistId).isEqualTo("321")
        assertThat(detailed.extra["albumId"]).isEqualTo("9001")
        assertThat(detailed.extra["album_id"]).isEqualTo("9001")
        assertThat(detailed.extra["artist_id"]).isEqualTo("321")
    }
}
