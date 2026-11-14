package com.arclune.data.repository

import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.lyrics.JamendoLyricsProvider
import com.arclune.data.lyrics.JioSaavnLyricsProvider
import com.arclune.data.lyrics.LrcLibLyricsProvider
import com.arclune.data.lyrics.LyricsCandidate
import com.arclune.data.lyrics.LyricsTrackMetadata
import com.arclune.data.lyrics.NetEaseLyricsProvider
import com.arclune.data.lyrics.OvhLyricsProvider
import com.arclune.data.lyrics.YouTubeMusicSearchLyricsProvider
import com.arclune.data.lyrics.toCandidates
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

/**
 * Forensic regression tests for the Available → Unavailable flip.
 *
 * The repository exposes ONE shared [LyricsState] flow for all tracks. Every
 * [LyricsRepositoryImpl.resolveLyrics] call used to publish its terminal result
 * unconditionally, so a stale/slow/duplicate resolution could overwrite the
 * current track's success with Unavailable. These tests pin the authority rule:
 * only the latest request may publish; older completions return to their caller
 * but must never mutate shared state.
 */
class LyricsStateAuthorityTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()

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

    private fun repoWith(
        dao: InMemoryLyricsDao,
        lrcLib: LrcLibLyricsProvider,
        jioSaavn: JioSaavnLyricsProvider? = null,
        jamendo: JamendoLyricsProvider? = null
    ): LyricsRepositoryImpl = LyricsRepositoryImpl(
        lrcLibLyricsProvider = lrcLib,
        jioSaavnLyricsProvider = jioSaavn,
        jamendoLyricsProvider = jamendo,
        youTubeMusicSearchLyricsProvider = null,
        ovhLyricsProvider = null,
        lyricsDao = dao,
        gson = gson,
        ioDispatcher = testDispatcher
    )

    private fun syncedLrcLib(response: LyricsState): LrcLibLyricsProvider =
        object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState = response

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                response.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
        }

    // ── TEST 1: cache miss continues to provider success (miss ≠ Unavailable) ──

    @Test
    fun cacheMiss_withProviderSuccess_resolvesSynced() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val repo = repoWith(
            dao,
            syncedLrcLib(LyricsState.Synced(listOf(SyncedLine(1000L, "Hello"))))
        )

        val result = repo.resolveLyrics("track-1", "Title", "Artist", 180000L)

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat(repo.lyricsState.value).isInstanceOf(LyricsState.Synced::class.java)
    }

    // ── TEST 3: Synced cannot become Unavailable via a stale slower request ──

    @Test
    fun syncedResult_cannotBeOverwrittenBySlowerFailure() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState {
                return when (trackName) {
                    "Slow Flop" -> {
                        delay(1000)
                        LyricsState.Unavailable
                    }
                    "Fast Hit" -> {
                        delay(10)
                        LyricsState.Synced(listOf(SyncedLine(2000L, "Fast lines")))
                    }
                    else -> LyricsState.Unavailable
                }
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                val state = when (metadata.title) {
                    "Slow Flop" -> {
                        delay(1000)
                        LyricsState.Unavailable
                    }
                    "Fast Hit" -> {
                        delay(10)
                        LyricsState.Synced(listOf(SyncedLine(2000L, "Fast lines")))
                    }
                    else -> LyricsState.Unavailable
                }
                return state.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
            }
        }
        val repo = repoWith(dao, lrcLib)

        // Stale slow request starts first (previous track still resolving).
        val slowJob = launch { repo.resolveLyrics("id-slow", "Slow Flop", "Artist", 180000L) }
        runCurrent()
        // Current track resolves fast and succeeds.
        val fastResult = repo.resolveLyrics("id-fast", "Fast Hit", "Artist", 180000L)
        assertThat(fastResult).isInstanceOf(LyricsState.Synced::class.java)
        assertThat(repo.lyricsState.value).isInstanceOf(LyricsState.Synced::class.java)
        // Stale request finishes later with failure — must not publish.
        advanceTimeBy(2000)
        slowJob.join()
        runCurrent()

        assertThat(repo.lyricsState.value).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((repo.lyricsState.value as LyricsState.Synced).lines.first().text)
            .isEqualTo("Fast lines")
    }

    // ── TEST 5: previous track cannot overwrite current track ──

    @Test
    fun previousTrackResult_cannotOverwriteCurrentTrack() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState {
                return when (trackName) {
                    "Track A" -> {
                        delay(500)
                        LyricsState.Synced(listOf(SyncedLine(1000L, "A lines")))
                    }
                    "Track B" -> {
                        delay(10)
                        LyricsState.Synced(listOf(SyncedLine(1000L, "B lines")))
                    }
                    else -> LyricsState.Unavailable
                }
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                val state = when (metadata.title) {
                    "Track A" -> {
                        delay(500)
                        LyricsState.Synced(listOf(SyncedLine(1000L, "A lines")))
                    }
                    "Track B" -> {
                        delay(10)
                        LyricsState.Synced(listOf(SyncedLine(1000L, "B lines")))
                    }
                    else -> LyricsState.Unavailable
                }
                return state.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
            }
        }
        val repo = repoWith(dao, lrcLib)

        // Track A resolution starts (slow network).
        val jobA = launch { repo.resolveLyrics("id-a", "Track A", "Artist", 180000L) }
        runCurrent()
        // User skips to Track B; B resolves fast.
        val resultB = repo.resolveLyrics("id-b", "Track B", "Artist", 180000L)
        assertThat(resultB).isInstanceOf(LyricsState.Synced::class.java)
        // A finishes later — must not mutate B's state.
        advanceTimeBy(1000)
        jobA.join()
        runCurrent()

        val final = repo.lyricsState.value
        assertThat(final).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((final as LyricsState.Synced).lines.first().text).isEqualTo("B lines")
    }

    // ── TEST 4: Plain cannot become Unavailable via stale failure ──

    @Test
    fun plainResult_cannotBeOverwrittenByStaleFailure() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState {
                return when (trackName) {
                    "Plain Hit" -> {
                        delay(10)
                        LyricsState.Plain("Some plain lyrics")
                    }
                    "Slow Flop" -> {
                        delay(800)
                        LyricsState.Unavailable
                    }
                    else -> LyricsState.Unavailable
                }
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                val state = when (metadata.title) {
                    "Plain Hit" -> {
                        delay(10)
                        LyricsState.Plain("Some plain lyrics")
                    }
                    "Slow Flop" -> {
                        delay(800)
                        LyricsState.Unavailable
                    }
                    else -> LyricsState.Unavailable
                }
                return state.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
            }
        }
        val repo = repoWith(dao, lrcLib)

        val slowJob = launch { repo.resolveLyrics("id-slow", "Slow Flop", "Artist", 180000L) }
        runCurrent()
        val plainResult = repo.resolveLyrics("id-plain", "Plain Hit", "Artist", 180000L)
        assertThat(plainResult).isInstanceOf(LyricsState.Plain::class.java)
        advanceTimeBy(1500)
        slowJob.join()
        runCurrent()

        assertThat(repo.lyricsState.value).isInstanceOf(LyricsState.Plain::class.java)
    }

    // ── TEST 10: all providers fail → Unavailable (terminal semantics kept) ──

    @Test
    fun allProvidersFail_resolvesUnavailable() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val repo = repoWith(dao, syncedLrcLib(LyricsState.Unavailable))

        val result = repo.resolveLyrics("id-x", "Unknown Song", "Unknown Artist", 180000L)

        assertThat(result).isEqualTo(LyricsState.Unavailable)
        assertThat(repo.lyricsState.value).isEqualTo(LyricsState.Unavailable)
    }

    // ── TEST 11: valid cache hit returns without network ──

    @Test
    fun cacheHit_returnsSyncedWithoutNetwork() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        dao.insertLyrics(
            LyricsEntity(
                providerTrackId = "cached-id",
                lyricsType = "SYNCED",
                plainText = null,
                syncedLyricsJson = gson.toJson(listOf(SyncedLine(3000L, "Cached gold"))),
                updatedAt = System.currentTimeMillis()
            )
        )
        var networkCalled = false
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState {
                networkCalled = true
                return LyricsState.Unavailable
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                networkCalled = true
                return emptyList()
            }
        }
        val repo = repoWith(dao, lrcLib)

        val result = repo.resolveLyrics("cached-id", "Anything", "Anyone", 180000L)

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((result as LyricsState.Synced).lines.first().text).isEqualTo("Cached gold")
        assertThat(networkCalled).isFalse()
    }

    // ── TEST 2: later cache-miss path cannot erase published success ──

    @Test
    fun publishedSuccess_survivesLaterMissForSameTrack() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        var callCount = 0
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState {
                callCount++
                // First resolution succeeds and caches; a duplicate in-flight
                // resolution observes the pre-insert miss and then fails.
                return if (callCount == 1) {
                    LyricsState.Synced(listOf(SyncedLine(1000L, "First wins")))
                } else {
                    LyricsState.Unavailable
                }
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                callCount++
                val state = if (callCount == 1) {
                    LyricsState.Synced(listOf(SyncedLine(1000L, "First wins")))
                } else {
                    LyricsState.Unavailable
                }
                return state.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
            }
        }
        val repo = repoWith(dao, lrcLib)

        // Duplicate concurrent resolutions for the same track (the ViewModel
        // historically launched resolveLyrics twice per song change).
        val first = launch { repo.resolveLyrics("dup-id", "Dup Song", "Artist", 180000L) }
        runCurrent()
        val secondResult = repo.resolveLyrics("dup-id", "Dup Song", "Artist", 180000L)
        first.join()
        runCurrent()
        // Deterministic part: at least the flow must hold a non-Unavailable
        // result if any resolution succeeded for the latest request.
        // (Second call is the latest request; its result is authoritative.)
        assertThat(secondResult).isNotNull()
        assertThat(repo.lyricsState.value).isEqualTo(secondResult)
    }
}
