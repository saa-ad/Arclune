package com.arclune.data.discovery.ytm

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YouTubeMusicProviderAndStreamTest {

    private lateinit var server: MockWebServer
    private lateinit var client: YouTubeMusicClient
    private lateinit var streamResolver: YouTubeMusicStreamResolver
    private lateinit var provider: YouTubeMusicProvider

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        client = YouTubeMusicClient().apply {
            musicBaseUrl = base
            playerBaseUrl = base
            validateCandidateUrls = false
        }
        streamResolver = YouTubeMusicStreamResolver(client)
        provider = YouTubeMusicProvider(client, streamResolver)
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun searchSongsAndResolveLazyAudioStreamWithoutLeakingExpiringUrl() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "contents": {
                    "tabbedSearchResultsRenderer": {
                      "tabs": [{
                        "tabRenderer": {
                          "content": {
                            "sectionListRenderer": {
                              "contents": [{
                                "musicShelfRenderer": {
                                  "contents": [{
                                    "musicResponsiveListItemRenderer": {
                                      "playlistItemData": { "videoId": "vid_abc123" },
                                      "flexColumns": [
                                        {
                                          "musicResponsiveListItemFlexColumnRenderer": {
                                            "text": { "runs": [{ "text": "Starlight" }] }
                                          }
                                        },
                                        {
                                          "musicResponsiveListItemFlexColumnRenderer": {
                                            "text": {
                                              "runs": [
                                                { "text": "Muse", "navigationEndpoint": { "browseEndpoint": { "browseId": "UCmuse" } } },
                                                { "text": " • " },
                                                { "text": "Black Holes", "navigationEndpoint": { "browseEndpoint": { "browseId": "MPREb_muse" } } },
                                                { "text": " • 4:00" }
                                              ]
                                            }
                                          }
                                        }
                                      ]
                                    }
                                  }]
                                }
                              }]
                            }
                          }
                        }
                      }]
                    }
                  }
                }
                """.trimIndent()
            )
        )

        val searchRes = provider.search("Starlight Muse", 10) as Result.Success
        assertThat(searchRes.data).hasSize(1)
        val track = searchRes.data.first()
        assertThat(track.providerTrackId).isEqualTo("vid_abc123")
        assertThat(track.title).isEqualTo("Starlight")
        assertThat(track.artist).isEqualTo("Muse")
        assertThat(track.durationMs).isEqualTo(240_000L)
        assertThat(track.providerAlbumId).isEqualTo("MPREb_muse")

        // Enqueue visitor_id seed + player response with direct AAC audio stream
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_test_1"}}""")
        )
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "playabilityStatus": { "status": "OK" },
                  "streamingData": {
                    "expiresInSeconds": "21540",
                    "adaptiveFormats": [
                      {
                        "itag": 140,
                        "url": "https://rr1---sn.googlevideo.com/videoplayback?id=first",
                        "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                        "bitrate": 128000
                      },
                      {
                        "itag": 251,
                        "url": "https://rr1---sn.googlevideo.com/videoplayback?id=opus",
                        "mimeType": "audio/webm; codecs=\"opus\"",
                        "bitrate": 130000
                      }
                    ]
                  }
                }
                """.trimIndent()
            )
        )

        val cap = provider.getPlaybackCapability(track)
        assertThat(cap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        val full = cap as PlaybackCapability.FullPlayback
        // Track exposes lazy ytm:<videoId> URI rather than leaking expiring googlevideo.com URL
        assertThat(full.streamUrl).isEqualTo("ytm:vid_abc123")
        assertThat(streamResolver.parseVideoId(Uri.parse(full.streamUrl))).isEqualTo("vid_abc123")

        // Invalidate after simulated HTTP 403/410 -> next resolution calls /player again cleanly
        streamResolver.invalidate("vid_abc123")
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "playabilityStatus": { "status": "OK" },
                  "streamingData": {
                    "expiresInSeconds": "21540",
                    "adaptiveFormats": [{
                      "itag": 140,
                      "url": "https://rr2---sn.googlevideo.com/videoplayback?id=refreshed",
                      "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"",
                      "bitrate": 128000
                    }]
                  }
                }
                """.trimIndent()
            )
        )
        val refreshed = streamResolver.resolveBlocking("vid_abc123")
        assertThat(refreshed?.url).isEqualTo("https://rr2---sn.googlevideo.com/videoplayback?id=refreshed")
    }

    @Test
    fun albumDetailAndCipherRejectionDoNotBypassDrm() = runTest {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """
                {
                  "header": {
                    "musicResponsiveHeaderRenderer": {
                      "title": { "runs": [{ "text": "Origin of Symmetry" }] },
                      "subtitle": { "runs": [{ "text": "Album • 2001" }] },
                      "straplineTextOne": {
                        "runs": [{ "text": "Muse", "navigationEndpoint": { "browseEndpoint": { "browseId": "UCmuse" } } }]
                      }
                    }
                  },
                  "contents": {
                    "musicShelfRenderer": {
                      "contents": [{
                        "musicResponsiveListItemRenderer": {
                          "playlistItemData": { "videoId": "cipher_only_vid" },
                          "flexColumns": [
                            { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "New Born" }] } } },
                            { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Muse • 6:03" }] } } }
                          ]
                        }
                      }]
                    }
                  }
                }
                """.trimIndent()
            )
        )

        val albumRes = provider.getAlbum("MPREb_origin") as CatalogResult.Success
        assertThat(albumRes.data.title).isEqualTo("Origin of Symmetry")
        assertThat(albumRes.data.tracks).hasSize(1)
        assertThat(albumRes.data.tracks.first().title).isEqualTo("New Born")

        // Cipher-only / non-OK across candidate clients cleanly returns NotPlayable
        server.enqueue(
            MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_test_2"}}""")
        )
        repeat(8) {
            server.enqueue(
                MockResponse().setResponseCode(200).setBody(
                    """
                    {
                      "playabilityStatus": { "status": "OK" },
                      "streamingData": {
                        "adaptiveFormats": [{
                          "itag": 140,
                          "mimeType": "audio/mp4",
                          "signatureCipher": "s=abc&url=https://blocked"
                        }]
                      }
                    }
                    """.trimIndent()
                )
            )
        }
        val cap = provider.getPlaybackCapability(
            com.arclune.domain.provider.ProviderTrack(
                providerId = "ytm",
                providerTrackId = "cipher_only_vid",
                title = "New Born",
                artist = "Muse"
            )
        )
        assertThat(cap).isEqualTo(PlaybackCapability.NotPlayable)
    }
}
