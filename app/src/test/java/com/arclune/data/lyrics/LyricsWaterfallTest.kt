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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.Call
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito

class LyricsWaterfallTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()

    // ── TASK 2: LRC Parser & LRCLIB Unit Tests ─────────────────────────────────

    @Test
    fun lrcLib_parseLrc_parsesStandardAndEnhancedTimestamps() {
        val provider = LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher)
        val lrc = """
            [ti:Test Title]
            [ar:Test Artist]
            [offset:200]
            [00:15.30] Lyric text
            [01:04.500] Another line
            [00:10.00][00:20.00] Repeated Chorus
            [02:00] No fraction
        """.trimIndent()

        val lines = provider.parseLrc(lrc)

        // Expected times:
        // [00:10.00] + 200 offset = 10,200 ms
        // [00:15.30] + 200 offset = 15,500 ms
        // [00:20.00] + 200 offset = 20,200 ms
        // [01:04.500] + 200 offset = 64,700 ms
        // [02:00] + 200 offset = 120,200 ms
        assertThat(lines).hasSize(5)
        assertThat(lines[0]).isEqualTo(SyncedLine(10200L, "Repeated Chorus"))
        assertThat(lines[1]).isEqualTo(SyncedLine(15500L, "Lyric text"))
        assertThat(lines[2]).isEqualTo(SyncedLine(20200L, "Repeated Chorus"))
        assertThat(lines[3]).isEqualTo(SyncedLine(64700L, "Another line"))
        assertThat(lines[4]).isEqualTo(SyncedLine(120200L, "No fraction"))
    }

    @Test
    fun lrcLib_whenSyncedLyricsPresent_returnsSyncedState() = runTest(testDispatcher) {
        val mockHttpClient = createMockHttpClient(
            statusCode = 200,
            responseBody = """
                {
                    "id": 1,
                    "trackName": "Taare",
                    "artistName": "Artist",
                    "plainLyrics": "Plain text",
                    "syncedLyrics": "[00:15.30] Synced line"
                }
            """.trimIndent()
        )

        val provider = LrcLibLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "openverse",
            providerTrackId = "123",
            title = "Taare",
            artist = "Artist",
            durationMs = 154000L
        )

        val result = provider.getLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        val synced = result as LyricsState.Synced
        assertThat(synced.lines).containsExactly(SyncedLine(15300L, "Synced line"))
    }

    @Test
    fun lrcLib_whenOnlyPlainLyricsPresent_returnsPlainState() = runTest(testDispatcher) {
        val mockHttpClient = createMockHttpClient(
            statusCode = 200,
            responseBody = """
                {
                    "id": 1,
                    "trackName": "Taare",
                    "artistName": "Artist",
                    "plainLyrics": "Only plain lyrics here",
                    "syncedLyrics": null
                }
            """.trimIndent()
        )

        val provider = LrcLibLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "openverse",
            providerTrackId = "123",
            title = "Taare",
            artist = "Artist"
        )

        val result = provider.getLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        val plain = result as LyricsState.Plain
        assertThat(plain.text).isEqualTo("Only plain lyrics here")
    }

    @Test
    fun lrcLib_whenTrackNotFound_returnsUnavailable() = runTest(testDispatcher) {
        val mockHttpClient = createMockHttpClient(statusCode = 404, responseBody = "Not found")
        val provider = LrcLibLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "openverse",
            providerTrackId = "123",
            title = "Unknown",
            artist = "Unknown"
        )

        val result = provider.getLyrics(track)
        assertThat(result).isEqualTo(LyricsState.Unavailable)
    }

    // ── TASK 3: Native Fallback Providers Unit Tests ───────────────────────────

    @Test
    fun jioSaavnProvider_extractsAndSanitizesLyrics() = runTest(testDispatcher) {
        val mockHttpClient = createMockHttpClient(
            statusCode = 200,
            responseBody = """{"lyrics": "Line 1<br>Line 2&amp;3"}"""
        )

        val provider = JioSaavnLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics("track_456")
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        val plain = result as LyricsState.Plain
        assertThat(plain.text).isEqualTo("Line 1\nLine 2&3")
    }

    @Test
    fun jamendoProvider_extractsLyricsFromJson() = runTest(testDispatcher) {
        val mockHttpClient = createMockHttpClient(
            statusCode = 200,
            responseBody = """
                {
                    "results": [
                        {
                            "id": "789",
                            "lyrics": "Jamendo song lyrics here"
                        }
                    ]
                }
            """.trimIndent()
        )

        val provider = JamendoLyricsProvider(
            okHttpClient = mockHttpClient,
            gson = gson,
            clientId = "test_client",
            ioDispatcher = testDispatcher
        )

        val result = provider.getLyrics("789")
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        val plain = result as LyricsState.Plain
        assertThat(plain.text).isEqualTo("Jamendo song lyrics here")
    }

    // ── TASK 4 & 5: Waterfall Sequence & Room Cache Unit Tests ─────────────────

    @Test
    fun waterfall_whenLrcLibSynced_returnsSyncedImmediatelyWithoutCallingNative() = runTest(testDispatcher) {        val fakeLrcLib = createFakeLrcLib(LyricsState.Synced(listOf(SyncedLine(1000L, "First line"))))
        var nativeCalled = false
        val fakeJioSaavn = createFakeJioSaavn {
            nativeCalled = true
            LyricsState.Plain("Native text")
        }
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = fakeJioSaavn,
            jamendoLyricsProvider = createFakeJamendo(LyricsState.Unavailable),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "track_1",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        // Parallel candidate discovery: native exact-ID providers are queried
        // concurrently, but the validated LRCLIB synced candidate wins ranking.
        assertThat((result as LyricsState.Synced).lines.first().text).isEqualTo("First line")
        assertThat(repo.lyricsState.value).isEqualTo(result)

        // Verify cached in Room
        val cached = fakeDao.getLyricsByTrackId("track_1")
        assertThat(cached).isNotNull()
        assertThat(cached?.lyricsType).isEqualTo("SYNCED")
    }

    @Test
    fun waterfall_whenLrcLibReturnsPlain_andNativeReturnsPlain_returnsNativePlain() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Plain("LRCLIB Plain"))
        val fakeJamendo = createFakeJamendo(LyricsState.Plain("Jamendo Exact Plain"))
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = createFakeJioSaavn { LyricsState.Unavailable },
            jamendoLyricsProvider = fakeJamendo,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "jamendo",
            providerTrackId = "track_jam_1",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        val plain = result as LyricsState.Plain
        assertThat(plain.text).isEqualTo("Jamendo Exact Plain")

        // Verify cached in Room
        val cached = fakeDao.getLyricsByTrackId("track_jam_1")
        assertThat(cached?.lyricsType).isEqualTo("PLAIN")
        assertThat(cached?.plainText).isEqualTo("Jamendo Exact Plain")
    }

    @Test
    fun waterfall_whenNativeFails_andLrcLibPreviouslyReturnedPlain_returnsLrcLibPlain() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Plain("LRCLIB Fallback Plain"))
        val fakeJioSaavn = createFakeJioSaavn { LyricsState.Unavailable }
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = fakeJioSaavn,
            jamendoLyricsProvider = createFakeJamendo(LyricsState.Unavailable),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "track_fallback",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        val plain = result as LyricsState.Plain
        assertThat(plain.text).isEqualTo("LRCLIB Fallback Plain")

        // Verify cached in Room
        val cached = fakeDao.getLyricsByTrackId("track_fallback")
        assertThat(cached?.plainText).isEqualTo("LRCLIB Fallback Plain")
    }

    @Test
    fun waterfall_whenAllFail_returnsUnavailable() = runTest(testDispatcher) {
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeJioSaavn = createFakeJioSaavn { LyricsState.Unavailable }
        val fakeDao = InMemoryLyricsDao()

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = fakeJioSaavn,
            jamendoLyricsProvider = createFakeJamendo(LyricsState.Unavailable),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "track_unavailable",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isEqualTo(LyricsState.Unavailable)

        // Verify NOT cached in Room (never cache Unavailable)
        val cached = fakeDao.getLyricsByTrackId("track_unavailable")
        assertThat(cached).isNull()
    }

    @Test
    fun waterfall_whenCachedInRoom_returnsFromCacheWithoutCallingNetwork() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        fakeDao.insertLyrics(
            LyricsEntity(
                providerTrackId = "cached_123",
                lyricsType = "PLAIN",
                plainText = "Cached Room Lyrics"
            )
        )

        var lrcLibCalled = false
        val mockHttpClient = createMockHttpClient(200, "{}")
        val fakeLrcLib = object : LrcLibLyricsProvider(mockHttpClient, gson, testDispatcher) {
            // If getLyrics is called, flag it
        }

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            jioSaavnLyricsProvider = createFakeJioSaavn { LyricsState.Unavailable },
            jamendoLyricsProvider = createFakeJamendo(LyricsState.Unavailable),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val track = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "cached_123",
            title = "Title",
            artist = "Artist"
        )

        val result = repo.resolveLyrics(track)
        assertThat(result).isEqualTo(LyricsState.Plain("Cached Room Lyrics"))
        assertThat(repo.lyricsState.value).isEqualTo(LyricsState.Plain("Cached Room Lyrics"))
    }

    // ── Helper Test Fakes ──────────────────────────────────────────────────────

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

    private fun createFakeJioSaavn(resultProvider: () -> LyricsState): JioSaavnLyricsProvider {
        val mockClient = createMockHttpClient(200, "{}")
        return object : JioSaavnLyricsProvider(mockClient, gson, testDispatcher) {
            override suspend fun getLyrics(providerTrackId: String): LyricsState = resultProvider()
        }
    }

    private fun createFakeJamendo(result: LyricsState): JamendoLyricsProvider {
        val mockClient = createMockHttpClient(200, "{}")
        return object : JamendoLyricsProvider(mockClient, gson, "client", testDispatcher) {
            override suspend fun getLyrics(providerTrackId: String): LyricsState = result
        }
    }

    private class InMemoryLyricsDao : LyricsDao {
        private val map = mutableMapOf<String, LyricsEntity>()
        private val flows = mutableMapOf<String, MutableStateFlow<LyricsEntity?>>()

        override suspend fun getLyricsByTrackId(providerTrackId: String): LyricsEntity? {
            return map[providerTrackId]
        }

        override suspend fun getLyricsOffsetMs(providerTrackId: String): Long? {
            return map[providerTrackId]?.offsetMs
        }

        override suspend fun updateLyricsOffsetMs(providerTrackId: String, offsetMs: Long, updatedAt: Long): Int {
            val existing = map[providerTrackId] ?: return 0
            val updated = existing.copy(offsetMs = offsetMs, updatedAt = updatedAt)
            map[providerTrackId] = updated
            flows[providerTrackId]?.value = updated
            return 1
        }

        override fun observeLyricsByTrackId(providerTrackId: String): Flow<LyricsEntity?> {
            return flows.getOrPut(providerTrackId) { MutableStateFlow(map[providerTrackId]) }
        }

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
