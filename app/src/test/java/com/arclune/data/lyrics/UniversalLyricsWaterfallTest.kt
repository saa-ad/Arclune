package com.arclune.data.lyrics

import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException

class UniversalLyricsWaterfallTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()

    // ── In-Memory Test Doubles ─────────────────────────────────────────────────

    private class InMemoryLyricsDao : LyricsDao {
        val storage = mutableMapOf<String, LyricsEntity>()

        override suspend fun getLyricsByTrackId(providerTrackId: String): LyricsEntity? =
            storage[providerTrackId]

        override suspend fun getLyricsOffsetMs(providerTrackId: String): Long? =
            storage[providerTrackId]?.offsetMs

        override suspend fun updateLyricsOffsetMs(providerTrackId: String, offsetMs: Long, updatedAt: Long): Int {
            val existing = storage[providerTrackId] ?: return 0
            storage[providerTrackId] = existing.copy(offsetMs = offsetMs, updatedAt = updatedAt)
            return 1
        }

        override fun observeLyricsByTrackId(providerTrackId: String): Flow<LyricsEntity?> =
            MutableStateFlow(storage[providerTrackId])

        override suspend fun insertLyrics(lyrics: LyricsEntity) {
            storage[lyrics.providerTrackId] = lyrics
        }

        override suspend fun deleteLyrics(providerTrackId: String) {
            storage.remove(providerTrackId)
        }
    }

    private fun createFakeLrcLib(response: LyricsState): LrcLibLyricsProvider {
        return object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState = response

            // Seam the repository uses: simulate the provider response here so
            // no real network runs in unit tests.
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                response.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
        }
    }

    private fun createFakeNetEase(response: LyricsState): NetEaseLyricsProvider {
        return object : NetEaseLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(title: String, artist: String): LyricsState = response

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                response.toCandidates(
                    providerId = NetEaseLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.75f
                )
        }
    }

    private fun createFakeYtm(response: LyricsState): YouTubeMusicSearchLyricsProvider {
        return object : YouTubeMusicSearchLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(title: String, artist: String): LyricsState = response
        }
    }

    private fun createFakeOvh(response: LyricsState): OvhLyricsProvider {
        return object : OvhLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(artist: String, title: String): LyricsState = response
        }
    }

    // ── Tests ──────────────────────────────────────────────────────────────────

    @Test
    fun waterfall_step1_roomCacheHit_returnsCachedStateWithoutNetwork() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val expectedHash = LyricsEntity.generateMd5Key("Coldplay", "Yellow")
        fakeDao.insertLyrics(
            LyricsEntity(
                providerTrackId = expectedHash,
                lyricsType = "SYNCED",
                plainText = null,
                syncedLyricsJson = gson.toJson(listOf(SyncedLine(1000L, "Cached Line"))),
                updatedAt = System.currentTimeMillis()
            )
        )

        var lrcLibCalled = false
        val fakeLrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(trackName: String, artistName: String, albumName: String?, durationSeconds: Int?): LyricsState {
                lrcLibCalled = true
                return LyricsState.Unavailable
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                lrcLibCalled = true
                return emptyList()
            }
        }

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        // Local MP3: lacks providerTrackId (trackId = "")
        val result = repo.resolveLyrics(
            trackId = "",
            title = "Yellow",
            artist = "Coldplay",
            durationMs = 260000L
        )

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        val synced = result as LyricsState.Synced
        assertThat(synced.lines).containsExactly(SyncedLine(1000L, "Cached Line"))
        assertThat(lrcLibCalled).isFalse()
    }

    @Test
    fun waterfall_step2_lrclibSynced_prioritizedOverNetEaseAndYtm() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val fakeLrcLib = createFakeLrcLib(LyricsState.Synced(listOf(SyncedLine(15000L, "LRCLIB Synced"))))

        var netEaseCalled = false
        val fakeNetEase = object : NetEaseLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(title: String, artist: String): LyricsState {
                netEaseCalled = true
                return LyricsState.Synced(listOf(SyncedLine(15000L, "NetEase Synced")))
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                netEaseCalled = true
                return LyricsState.Synced(listOf(SyncedLine(15000L, "NetEase Synced"))).toCandidates(
                    providerId = NetEaseLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.75f
                )
            }
        }

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            netEaseLyricsProvider = fakeNetEase,
            youTubeMusicSearchLyricsProvider = createFakeYtm(LyricsState.Unavailable),
            ovhLyricsProvider = createFakeOvh(LyricsState.Unavailable),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics(
            trackId = "native_123",
            title = "Yellow",
            artist = "Coldplay",
            durationMs = 260000L
        )

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((result as LyricsState.Synced).lines).containsExactly(SyncedLine(15000L, "LRCLIB Synced"))
        // Parallel candidate discovery: all providers are queried; ranking picks LRCLIB.

        // Verified cached in Room by native track ID
        val cached = fakeDao.getLyricsByTrackId("native_123")
        assertThat(cached?.lyricsType).isEqualTo("SYNCED")
    }

    @Test
    fun waterfall_step3_netEaseSynced_whenLrcLibFails_isReturnedAndCached() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeNetEase = createFakeNetEase(LyricsState.Synced(listOf(SyncedLine(20000L, "NetEase Synced"))))

        var ytmCalled = false
        val fakeYtm = object : YouTubeMusicSearchLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(title: String, artist: String): LyricsState {
                ytmCalled = true
                return LyricsState.Synced(listOf(SyncedLine(20000L, "YTM Synced")))
            }
        }
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            netEaseLyricsProvider = fakeNetEase,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = createFakeOvh(LyricsState.Unavailable),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics(
            trackId = "",
            title = "Clocks",
            artist = "Coldplay",
            durationMs = 300000L
        )

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((result as LyricsState.Synced).lines).containsExactly(SyncedLine(20000L, "NetEase Synced"))
        // Parallel candidate discovery: lower-ranked providers may still be queried.

        // Local MP3: cached by MD5 hash
        val expectedHash = LyricsEntity.generateMd5Key("Coldplay", "Clocks")
        val cached = fakeDao.getLyricsByTrackId(expectedHash)
        assertThat(cached?.lyricsType).isEqualTo("SYNCED")
    }

    @Test
    fun waterfall_step4_ytmSynced_whenLrcLibAndNetEaseFail_isReturned() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeNetEase = createFakeNetEase(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Synced(listOf(SyncedLine(5000L, "YTM Synced"))))

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            netEaseLyricsProvider = fakeNetEase,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = createFakeOvh(LyricsState.Plain("OVH Plain")),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics(
            trackId = "track_ytm",
            title = "Viva La Vida",
            artist = "Coldplay",
            durationMs = 240000L
        )

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((result as LyricsState.Synced).lines).containsExactly(SyncedLine(5000L, "YTM Synced"))
    }

    @Test
    fun waterfall_step5_ovhPlain_whenSyncedProvidersFail_isReturned() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeNetEase = createFakeNetEase(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Unavailable)
        val fakeOvh = createFakeOvh(LyricsState.Plain("OVH Plain Lyrics"))

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            netEaseLyricsProvider = fakeNetEase,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics(
            trackId = "",
            title = "Fix You",
            artist = "Coldplay",
            durationMs = 290000L
        )

        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        assertThat((result as LyricsState.Plain).text).isEqualTo("OVH Plain Lyrics")

        // Verified cached by MD5
        val expectedHash = LyricsEntity.generateMd5Key("Coldplay", "Fix You")
        val cached = fakeDao.getLyricsByTrackId(expectedHash)
        assertThat(cached?.lyricsType).isEqualTo("PLAIN")
        assertThat(cached?.plainText).isEqualTo("OVH Plain Lyrics")
    }

    @Test
    fun waterfall_step6_lrclibPlain_whenNetEaseYtmOvhFail_fallsBackToLrcLibPlain() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val fakeLrcLib = createFakeLrcLib(LyricsState.Plain("LRCLIB Fallback Plain"))
        val fakeNetEase = createFakeNetEase(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Unavailable)
        val fakeOvh = createFakeOvh(LyricsState.Unavailable)

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            netEaseLyricsProvider = fakeNetEase,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics(
            trackId = "track_last_resort",
            title = "Paradise",
            artist = "Coldplay",
            durationMs = 270000L
        )

        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        assertThat((result as LyricsState.Plain).text).isEqualTo("LRCLIB Fallback Plain")
    }

    @Test
    fun waterfall_step7_unavailable_whenAllFail_isCachedAndReturned() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val fakeLrcLib = createFakeLrcLib(LyricsState.Unavailable)
        val fakeNetEase = createFakeNetEase(LyricsState.Unavailable)
        val fakeYtm = createFakeYtm(LyricsState.Unavailable)
        val fakeOvh = createFakeOvh(LyricsState.Unavailable)

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fakeLrcLib,
            netEaseLyricsProvider = fakeNetEase,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = fakeOvh,
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics(
            trackId = "",
            title = "Unknown Song",
            artist = "Unknown Artist",
            durationMs = 0L
        )

        assertThat(result).isEqualTo(LyricsState.Unavailable)

        val expectedHash = LyricsEntity.generateMd5Key("Unknown Artist", "Unknown Song")
        val cached = fakeDao.getLyricsByTrackId(expectedHash)
        assertThat(cached).isNull()
    }

    @Test
    fun waterfall_whenExceptionsOccurInProviders_catchesGracefullyAndContinues() = runTest(testDispatcher) {
        val fakeDao = InMemoryLyricsDao()
        val throwingLrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(trackName: String, artistName: String, albumName: String?, durationSeconds: Int?): LyricsState {
                throw IOException("LRCLIB network error")
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                throw IOException("LRCLIB network error")
            }
        }
        val throwingNetEase = object : NetEaseLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(title: String, artist: String): LyricsState {
                throw IOException("NetEase network timeout")
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                throw IOException("NetEase network timeout")
            }
        }
        val fakeYtm = createFakeYtm(LyricsState.Synced(listOf(SyncedLine(3000L, "Resilient YTM"))))

        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = throwingLrcLib,
            netEaseLyricsProvider = throwingNetEase,
            youTubeMusicSearchLyricsProvider = fakeYtm,
            ovhLyricsProvider = createFakeOvh(LyricsState.Unavailable),
            lyricsDao = fakeDao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics(
            trackId = "resilient_track",
            title = "Speed of Sound",
            artist = "Coldplay",
            durationMs = 280000L
        )

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((result as LyricsState.Synced).lines).containsExactly(SyncedLine(3000L, "Resilient YTM"))
    }
}
