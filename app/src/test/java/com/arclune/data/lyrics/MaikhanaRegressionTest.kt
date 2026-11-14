package com.arclune.data.lyrics

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.SyncedLine
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.mockito.Mockito
import java.io.File

/**
 * Golden-reference regression tests for Maikhana (title "Maikhana", artist "Aric").
 *
 * Uses the REAL canonical fixtures at app/src/main/assets/lyrics/Maikhana.lrc
 * (Enhanced LRC with inline word tags) and Maikhana.json (word-level sync) —
 * never synthetic lookalikes. Proves the local-sidecar path, both parsers, and
 * the cache round-trip for the exact data that ships with the app.
 */
class MaikhanaRegressionTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun canonicalFile(name: String): File {
        val candidates = listOf(
            File("app/src/main/assets/lyrics/$name"),
            File("../app/src/main/assets/lyrics/$name"),
            File("/home/saad/Arclune/app/src/main/assets/lyrics/$name")
        )
        return candidates.firstOrNull { it.exists() && it.isFile }
            ?: error("Canonical Maikhana fixture missing: $name")
    }

    private val maikhanaLrc: String by lazy { canonicalFile("Maikhana.lrc").readText() }
    private val maikhanaJson: String by lazy { canonicalFile("Maikhana.json").readText() }

    private fun maikhanaSong() = Song(
        id = MediaId("maikhana-local-1"),
        title = "Maikhana",
        artist = "Aric",
        album = "",
        durationMs = 147725L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    // ── TEST 6a: Maikhana JSON sidecar → word-level synced lines ──

    @Test
    fun maikhana_jsonSidecar_resolvesWordLevelSync() = runTest {
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { null },
            jsonContentProvider = { maikhanaJson },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser()
        )

        val lines = repo.getLyrics(maikhanaSong())

        assertThat(lines).isNotEmpty()
        assertThat(lines.first().text).isEqualTo("Oh Jaana Oh Jaana tu chalta firta Maikhana")
        assertThat(lines.first().timestampMs).isEqualTo(18060L)
        assertThat(lines.first().words).isNotEmpty()
        assertThat(lines.first().words.first().text).isEqualTo("Oh")
        assertThat(lines.first().words.first().startOffsetMs).isEqualTo(18060L)
    }

    // ── TEST 6b: Maikhana Enhanced-LRC sidecar → synced lines with words ──

    @Test
    fun maikhana_lrcSidecar_resolvesEnhancedSync() = runTest {
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { maikhanaLrc },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser()
        )

        val lines = repo.getLyrics(maikhanaSong())

        assertThat(lines).isNotEmpty()
        assertThat(lines.first().text).isEqualTo("Oh Jaana Oh Jaana tu chalta firta Maikhana")
        assertThat(lines.first().timestampMs).isEqualTo(18060L)
        // Inline <mm:ss.xx> word tags survive the line-level parser.
        assertThat(lines.first().words).isNotEmpty()
    }

    // ── TEST 7: EnhancedLrcParser consumes the canonical Enhanced LRC ──

    @Test
    fun maikhana_enhancedParser_producesSyncedWordTimings() {
        val lines = EnhancedLrcParser().parse(maikhanaLrc)

        assertThat(lines).isNotEmpty()
        val first = lines.first()
        assertThat(first.text).isEqualTo("Oh Jaana Oh Jaana tu chalta firta Maikhana")
        assertThat(first.timeMs).isEqualTo(18060L)
        assertThat(first.words).isNotEmpty()
        assertThat(first.words.map { it.text }).containsAtLeast("Oh", "Jaana", "Maikhana")
        // Word timings are ordered and bounded.
        val starts = first.words.map { it.startMs }
        assertThat(starts).isInOrder()
        assertThat(starts.first()).isEqualTo(18060L)
    }

    // ── TEST 8: line-only LRC stays usable (no word tags required) ──

    @Test
    fun lineOnlyLrc_parsesToSyncedLinesWithoutWords() {
        val lrc = "[00:01.00]Line one\n[00:05.50]Line two\n"
        val enhanced = EnhancedLrcParser().parse(lrc)
        val classic = LrcParser().parse(lrc)

        assertThat(enhanced).hasSize(2)
        assertThat(enhanced[0].text).isEqualTo("Line one")
        assertThat(enhanced[0].words).isEmpty()
        assertThat(classic).hasSize(2)
        assertThat(classic[1].timestampMs).isEqualTo(5500L)
    }

    // ── TEST 9: plain-text fallback yields Plain ──

    @Test
    fun plainFallback_resolvesPlainState() = runTest(testDispatcher) {
        val dao = object : LyricsDao {
            override suspend fun getLyricsByTrackId(id: String) = null
            override suspend fun getLyricsOffsetMs(id: String): Long? = null
            override suspend fun updateLyricsOffsetMs(id: String, o: Long, u: Long) = 0
            override fun observeLyricsByTrackId(id: String): Flow<LyricsEntity?> =
                MutableStateFlow(null)
            override suspend fun insertLyrics(l: LyricsEntity) {}
            override suspend fun deleteLyrics(id: String) {}
        }
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState = LyricsState.Unavailable

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                LyricsState.Unavailable.toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist
                )
        }
        val jio = object : JioSaavnLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(providerTrackId: String): LyricsState =
                LyricsState.Plain("Pehla nasha pehla khumaar")
        }
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = lrcLib,
            jioSaavnLyricsProvider = jio,
            jamendoLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        // Phase 1.4: exact-ID providers only fire for genuine provider
        // identity, so the plain fallback is resolved with it (a null
        // provider correctly yields no exact-ID candidate).
        val result = repo.resolveLyrics("js-track-9", "Plain Song", "Singer", 200000L, "jiosaavn")

        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
        assertThat((result as LyricsState.Plain).text).contains("Pehla nasha")
    }

    // ── TEST 11 (Maikhana): network success caches; second resolve hits cache ──

    @Test
    fun maikhana_networkSuccess_cachesAndHitsWithoutNetwork() = runTest(testDispatcher) {
        val storage = mutableMapOf<String, LyricsEntity>()
        val dao = object : LyricsDao {
            override suspend fun getLyricsByTrackId(id: String) = storage[id]
            override suspend fun getLyricsOffsetMs(id: String): Long? = storage[id]?.offsetMs
            override suspend fun updateLyricsOffsetMs(id: String, o: Long, u: Long) = 0
            override fun observeLyricsByTrackId(id: String): Flow<LyricsEntity?> =
                MutableStateFlow(storage[id])
            override suspend fun insertLyrics(l: LyricsEntity) {
                storage[l.providerTrackId] = l
            }
            override suspend fun deleteLyrics(id: String) {
                storage.remove(id)
            }
        }
        // Simulate a fetched Maikhana synced payload (parsed from the REAL lrc).
        val fetched = EnhancedLrcParser().parse(maikhanaLrc).take(3)
        assertThat(fetched).isNotEmpty()
        var networkCalls = 0
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState {
                networkCalls++
                return LyricsState.Synced(fetched)
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                networkCalls++
                return LyricsState.Synced(fetched).toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
            }
        }
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val first = repo.resolveLyrics("maikhana-net", "Maikhana", "Aric", 147725L)
        assertThat(first).isInstanceOf(LyricsState.Synced::class.java)
        assertThat(networkCalls).isEqualTo(1)

        val second = repo.resolveLyrics("maikhana-net", "Maikhana", "Aric", 147725L)
        assertThat(second).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((second as LyricsState.Synced).lines.first().text)
            .isEqualTo("Oh Jaana Oh Jaana tu chalta firta Maikhana")
        assertThat(networkCalls).isEqualTo(1) // cache hit: no second fetch
    }

    // ── TEST 12: legacy negative cache entry cannot stand in for a result ──

    @Test
    fun negativeCacheEntry_treatedAsMiss_notResult() = runTest(testDispatcher) {
        val storage = mutableMapOf(
            "neg-key" to LyricsEntity(
                providerTrackId = "neg-key",
                lyricsType = "UNAVAILABLE",
                updatedAt = System.currentTimeMillis()
            )
        )
        val dao = object : LyricsDao {
            override suspend fun getLyricsByTrackId(id: String) = storage[id]
            override suspend fun getLyricsOffsetMs(id: String): Long? = null
            override suspend fun updateLyricsOffsetMs(id: String, o: Long, u: Long) = 0
            override fun observeLyricsByTrackId(id: String): Flow<LyricsEntity?> =
                MutableStateFlow(storage[id])
            override suspend fun insertLyrics(l: LyricsEntity) {
                storage[l.providerTrackId] = l
            }
            override suspend fun deleteLyrics(id: String) {
                storage.remove(id)
            }
        }
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState = LyricsState.Synced(listOf(SyncedLine(500L, "Recovered")))

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                LyricsState.Synced(listOf(SyncedLine(500L, "Recovered"))).toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.8f
                )
        }
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val result = repo.resolveLyrics("neg-key", "Neg Song", "Singer", 180000L)

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((result as LyricsState.Synced).lines.first().text).isEqualTo("Recovered")
    }

    // ── TEST 13: three-track cascade — only the latest publishes ──

    @Test
    fun threeTrackCascade_onlyLatestPublishes() = runTest(testDispatcher) {
        val dao = object : LyricsDao {
            override suspend fun getLyricsByTrackId(id: String) = null
            override suspend fun getLyricsOffsetMs(id: String): Long? = null
            override suspend fun updateLyricsOffsetMs(id: String, o: Long, u: Long) = 0
            override fun observeLyricsByTrackId(id: String): Flow<LyricsEntity?> =
                MutableStateFlow(null)
            override suspend fun insertLyrics(l: LyricsEntity) {}
            override suspend fun deleteLyrics(id: String) {}
        }
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(
                trackName: String,
                artistName: String,
                albumName: String?,
                durationSeconds: Int?
            ): LyricsState {
                return when (trackName) {
                    "Song A" -> {
                        kotlinx.coroutines.delay(900)
                        LyricsState.Synced(listOf(SyncedLine(1L, "A")))
                    }
                    "Song B" -> {
                        kotlinx.coroutines.delay(500)
                        LyricsState.Plain("B plain")
                    }
                    else -> {
                        kotlinx.coroutines.delay(10)
                        LyricsState.Synced(listOf(SyncedLine(1L, "C")))
                    }
                }
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                val state = when (metadata.title) {
                    "Song A" -> {
                        kotlinx.coroutines.delay(900)
                        LyricsState.Synced(listOf(SyncedLine(1L, "A")))
                    }
                    "Song B" -> {
                        kotlinx.coroutines.delay(500)
                        LyricsState.Plain("B plain")
                    }
                    else -> {
                        kotlinx.coroutines.delay(10)
                        LyricsState.Synced(listOf(SyncedLine(1L, "C")))
                    }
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
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )

        val jobA = launch { repo.resolveLyrics("id-a", "Song A", "X", 1000L) }
        testScheduler.advanceTimeBy(5)
        val jobB = launch { repo.resolveLyrics("id-b", "Song B", "X", 1000L) }
        testScheduler.advanceTimeBy(5)
        val resultC = repo.resolveLyrics("id-c", "Song C", "X", 1000L)
        assertThat(resultC).isInstanceOf(LyricsState.Synced::class.java)
        testScheduler.advanceTimeBy(2000)
        jobA.join()
        jobB.join()
        testScheduler.runCurrent()

        val final = repo.lyricsState.value
        assertThat(final).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((final as LyricsState.Synced).lines.first().text).isEqualTo("C")
    }
}
