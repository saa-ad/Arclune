package com.arclune.data.lyrics

import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.provider.ProviderTrack
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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

class MetadataLyricsFallbackTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()

    // ── TASK 1: OvhLyricsProvider Unit Tests ───────────────────────────────────

    @Test
    fun ovh_fetchesAndParsesPlainLyricsSuccessfully() = runTest(testDispatcher) {
        var recordedRequest: Request? = null
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                recordedRequest = chain.request()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body("""{"lyrics":"Line one\r\nLine two\r\n"}""".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = OvhLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "device",
            providerTrackId = "track_1",
            title = "A Sky Full of Stars",
            artist = "Coldplay"
        )

        val result = provider.getLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        val plain = result as LyricsState.Plain
        assertThat(plain.text).isEqualTo("Line one\nLine two")

        // Verify URL encoding of artist and title in path segments
        assertThat(recordedRequest?.url.toString()).contains("Coldplay/A%20Sky%20Full%20of%20Stars")
    }

    @Test
    fun ovh_when404NotFound_returnsUnavailable() = runTest(testDispatcher) {
        val mockHttpClient = createMockHttpClient(404, """{"error":"No lyrics found"}""")
        val provider = OvhLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(artist = "Unknown", title = "Unknown")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun ovh_whenNetworkError_returnsUnavailable() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor {
                throw IOException("Connection timed out")
            }
            .build()

        val provider = OvhLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(artist = "Coldplay", title = "Yellow")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun ovh_whenEmptyArtistOrTitle_returnsUnavailable() = runTest(testDispatcher) {
        val provider = OvhLyricsProvider(
            okHttpClient = createMockHttpClient(200, "{}"),
            gson = gson,
            ioDispatcher = testDispatcher
        )

        assertThat(provider.getLyrics(artist = "", title = "Song")).isEqualTo(LyricsState.Unavailable)
        assertThat(provider.getLyrics(artist = "Artist", title = "   ")).isEqualTo(LyricsState.Unavailable)
    }

    // ── TASK 2: YouTubeMusicSearchLyricsProvider Unit Tests ────────────────────

    @Test
    fun ytm_threeStepFlow_resolvesSyncedLyricsFromMusicNext() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val responseBody = when {
                    url.endsWith("/search") -> """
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
                                                                    "playlistItemData": {
                                                                        "videoId": "yt_video_123"
                                                                    }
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
                    url.endsWith("/next") -> """
                        {
                            "contents": {
                                "singleColumnMusicWatchNextResultsRenderer": {
                                    "tabbedRenderer": {
                                        "watchNextTabbedResultsRenderer": {
                                            "tabs": [{
                                                "tabRenderer": {
                                                    "title": "Lyrics",
                                                    "endpoint": {
                                                        "browseEndpoint": {
                                                            "browseId": "MPLYt_lyrics_abc"
                                                        }
                                                    }
                                                }
                                            }]
                                        }
                                    }
                                }
                            }
                        }
                    """.trimIndent()
                    url.endsWith("/browse") -> """
                        {
                            "musicNext": {
                                "lines": [
                                    { "text": "First synced line", "startTimeMs": 15000 },
                                    { "text": "Second synced line", "startTimeMs": 20000 }
                                ]
                            }
                        }
                    """.trimIndent()
                    else -> "{}"
                }

                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = YouTubeMusicSearchLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "device",
            providerTrackId = "track_yt_1",
            title = "Shape of You",
            artist = "Ed Sheeran"
        )

        val result = provider.getLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        val synced = result as LyricsState.Synced
        assertThat(synced.lines).containsExactly(
            SyncedLine(15000L, "First synced line"),
            SyncedLine(20000L, "Second synced line")
        ).inOrder()
    }

    @Test
    fun ytm_threeStepFlow_resolvesPlainLyricsFromDescriptionShelf() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val responseBody = when {
                    url.endsWith("/search") -> """{"videoId": "video_plain_999"}"""
                    url.endsWith("/next") -> """
                        {
                            "lyricsEndpoint": {
                                "browseEndpoint": {
                                    "browseId": "MPLYt_shelf_browse"
                                }
                            }
                        }
                    """.trimIndent()
                    url.endsWith("/browse") -> """
                        {
                            "musicDescriptionShelfRenderer": {
                                "description": {
                                    "runs": [
                                        { "text": "I was walking down the street\nThinking of you" }
                                    ]
                                }
                            }
                        }
                    """.trimIndent()
                    else -> "{}"
                }

                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = YouTubeMusicSearchLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Thinking of You", artist = "Artist")
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        val plain = result as LyricsState.Plain
        assertThat(plain.text).isEqualTo("I was walking down the street\nThinking of you")
    }

    @Test
    fun ytm_threeStepFlow_parsesLrcInDescriptionShelfAsSynced() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val responseBody = when {
                    url.endsWith("/search") -> """{"videoId": "video_lrc_1"}"""
                    url.endsWith("/next") -> """{"lyricsEndpoint": {"browseId": "MPLY_lrc"}}"""
                    url.endsWith("/browse") -> """
                        {
                            "musicDescriptionShelfRenderer": {
                                "description": {
                                    "runs": [
                                        { "text": "[00:10.50] LRC Line 1\n[00:25.00] LRC Line 2" }
                                    ]
                                }
                            }
                        }
                    """.trimIndent()
                    else -> "{}"
                }

                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(responseBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = YouTubeMusicSearchLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Song", artist = "Artist")
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        val synced = result as LyricsState.Synced
        assertThat(synced.lines).containsExactly(
            SyncedLine(10500L, "LRC Line 1"),
            SyncedLine(25000L, "LRC Line 2")
        ).inOrder()
    }

    @Test
    fun ytm_whenSearchFindsNoVideo_returnsUnavailableGracefully() = runTest(testDispatcher) {
        val mockHttpClient = createMockHttpClient(200, """{"contents": {}}""")
        val provider = YouTubeMusicSearchLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Nonexistent", artist = "No One")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun ytm_whenNextHasNoLyricsTab_returnsUnavailableGracefully() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val url = chain.request().url.toString()
                val body = if (url.endsWith("/search")) {
                    """{"videoId": "vid_no_lyrics"}"""
                } else {
                    """{"contents": {}}"""
                }
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()

        val provider = YouTubeMusicSearchLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Instrumental Track", artist = "Artist")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    @Test
    fun ytm_whenNetworkErrorOccurs_returnsUnavailableGracefully() = runTest(testDispatcher) {
        val mockHttpClient = OkHttpClient.Builder()
            .addInterceptor {
                throw IOException("YTM network unreachable")
            }
            .build()

        val provider = YouTubeMusicSearchLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics(title = "Any Song", artist = "Any Artist")
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    // ── TASK 3: Updated Waterfall Sequence Tests ───────────────────────────────

    @Test
    fun waterfall_whenLrcLibFails_andNativeFails_usesYouTubeMusicSynced() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Synced(listOf(SyncedLine(5000L, "YTM Synced"))))
        val fakeOvh = createFakeOvh(LyricsState.Plain("OVH Plain"))
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "device",
            providerTrackId = "track_ytm_priority",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        val synced = result as LyricsState.Synced
        assertThat(synced.lines).containsExactly(SyncedLine(5000L, "YTM Synced"))

        // Verify stored in Room cache
        val cached = fakeDao.getLyricsByTrackId("track_ytm_priority")
        assertThat(cached?.lyricsType).isEqualTo("SYNCED")
    }

    @Test
    fun waterfall_whenLrcLibFails_andNativeFails_andYtmReturnsPlain_prioritizesYtmPlainOverOvh() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Plain("YTM Plain Lyrics"))
        val fakeOvh = createFakeOvh(LyricsState.Plain("OVH Plain Lyrics"))
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "device",
            providerTrackId = "track_ytm_plain",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        assertThat((result as LyricsState.Plain).text).isEqualTo("YTM Plain Lyrics")
    }

    @Test
    fun waterfall_whenLrcLibFails_andNativeFails_andYtmFails_fallsBackToOvh() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Unavailable)
        val fakeOvh = createFakeOvh(LyricsState.Plain("OVH Fallback Lyrics"))
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "device",
            providerTrackId = "track_ovh_fallback",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        assertThat((result as LyricsState.Plain).text).isEqualTo("OVH Fallback Lyrics")

        // Verify stored in Room cache
        val cached = fakeDao.getLyricsByTrackId("track_ovh_fallback")
        assertThat(cached?.lyricsType).isEqualTo("PLAIN")
        assertThat(cached?.plainText).isEqualTo("OVH Fallback Lyrics")
    }

    @Test
    fun waterfall_whenYtmAndOvhFail_usesLrcLibPlainAsLastResort() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Plain("LRCLIB Last Resort Plain"))
        val fakeYtm = createFakeYtm(LyricsState.Unavailable)
        val fakeOvh = createFakeOvh(LyricsState.Unavailable)
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "device",
            providerTrackId = "track_lrclib_last_resort",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        assertThat((result as LyricsState.Plain).text).isEqualTo("LRCLIB Last Resort Plain")
    }

    @Test
    fun waterfall_whenAllFail_returnsUnavailable() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Unavailable)
        val fakeOvh = createFakeOvh(LyricsState.Unavailable)
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "device",
            providerTrackId = "track_all_fail",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isEqualTo(LyricsState.Unavailable)

        // Verify NOT cached in Room (never cache Unavailable)
        val cached = fakeDao.getLyricsByTrackId("track_all_fail")
        assertThat(cached).isNull()
    }

    // ── Helper Fakes ───────────────────────────────────────────────────────────

    private fun createFakeLrcLib(result: LyricsState): LrcLibLyricsProvider {
        val mockClient = createMockHttpClient(200, "{}")
        return object : LrcLibLyricsProvider(mockClient, gson, testDispatcher) {
            override suspend fun getLyrics(track: ProviderTrack): LyricsState = result
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState = result

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                result.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
        }
    }

    private fun createFakeYtm(result: LyricsState): YouTubeMusicSearchLyricsProvider {
        val mockClient = createMockHttpClient(200, "{}")
        return object : YouTubeMusicSearchLyricsProvider(mockClient, gson, testDispatcher) {
            override suspend fun getLyrics(track: ProviderTrack): LyricsState = result
            override suspend fun getLyrics(title: String, artist: String): LyricsState = result
        }
    }

    private fun createFakeOvh(result: LyricsState): OvhLyricsProvider {
        val mockClient = createMockHttpClient(200, "{}")
        return object : OvhLyricsProvider(mockClient, gson, testDispatcher) {
            override suspend fun getLyrics(track: ProviderTrack): LyricsState = result
            override suspend fun getLyrics(artist: String, title: String): LyricsState = result
        }
    }

    private class InMemoryLyricsDao : LyricsDao {
        private val map = mutableMapOf<String, LyricsEntity>()
        private val flows = mutableMapOf<String, MutableStateFlow<LyricsEntity?>>()

        override suspend fun getLyricsByTrackId(providerTrackId: String): LyricsEntity? =
            map[providerTrackId]

        override suspend fun getLyricsOffsetMs(providerTrackId: String): Long? =
            map[providerTrackId]?.offsetMs

        override suspend fun updateLyricsOffsetMs(providerTrackId: String, offsetMs: Long, updatedAt: Long): Int {
            val existing = map[providerTrackId] ?: return 0
            val updated = existing.copy(offsetMs = offsetMs, updatedAt = updatedAt)
            map[providerTrackId] = updated
            flows[providerTrackId]?.value = updated
            return 1
        }

        override fun observeLyricsByTrackId(providerTrackId: String): Flow<LyricsEntity?> =
            flows.getOrPut(providerTrackId) { MutableStateFlow(map[providerTrackId]) }

        override suspend fun insertLyrics(lyrics: LyricsEntity) {
            map[lyrics.providerTrackId] = lyrics
            flows.getOrPut(lyrics.providerTrackId) { MutableStateFlow(lyrics) }.value = lyrics
        }

        override suspend fun deleteLyrics(providerTrackId: String) {
            map.remove(providerTrackId)
            flows[providerTrackId]?.value = null
        }
    }

    private fun createMockHttpClient(statusCode: Int, responseBody: String): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(statusCode)
                    .message(if (statusCode == 200) "OK" else "Error")
                    .body(responseBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
    }
}
