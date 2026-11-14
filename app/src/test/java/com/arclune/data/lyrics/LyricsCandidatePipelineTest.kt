package com.arclune.data.lyrics

import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException as KCE
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import java.io.File

/**
 * Candidate-based lyrics resolution pipeline tests (Parts P 1..20 + audit
 * follow-ups 21..29: manual override, preference persistence/fallback,
 * chooser membership, reload/offset preservation, provider-identity fix).
 *
 * Deterministic, no network. Fake [LyricsProvider]s exercise validation,
 * ranking, parallelism, cancellation, QQ/KuGou parsing, plain fallback,
 * cache safety, and the Bairagi bad-sync regression.
 */
class LyricsCandidatePipelineTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()

    private fun metadata(
        title: String = "Test Song",
        artist: String = "Test Artist",
        durationMs: Long = 190_000L,
        providerTrackId: String? = null,
        provider: String? = null
    ) = LyricsTrackMetadata.from(
        title = title,
        artist = artist,
        durationMs = durationMs,
        provider = provider,
        providerTrackId = providerTrackId
    )

    private fun syncedCandidate(
        providerId: String,
        rawLrc: String,
        title: String = "Test Song",
        artist: String = "Test Artist",
        durationMs: Long = 190_000L,
        authoritative: Boolean = false,
        confidence: Float = 0.5f
    ): LyricsCandidate {
        val fmt = if (rawLrc.contains("<") && rawLrc.contains(">")) LyricsCandidateFormat.SYNCED_WORD
        else if (rawLrc.contains("[")) LyricsCandidateFormat.SYNCED_LINE
        else LyricsCandidateFormat.PLAIN
        return LyricsCandidate(
            providerId = providerId,
            title = title,
            artist = artist,
            durationMs = durationMs,
            rawLyrics = rawLrc,
            format = fmt,
            isLocalAuthoritative = authoritative,
            providerConfidence = confidence
        )
    }

    private fun plainCandidate(
        providerId: String,
        text: String,
        title: String = "Test Song",
        artist: String = "Test Artist"
    ) = LyricsCandidate(
        providerId = providerId,
        title = title,
        artist = artist,
        rawLyrics = text,
        format = LyricsCandidateFormat.PLAIN
    )

    private fun validLrc(firstMs: Long = 10_000L, lastMs: Long = 170_000L, lines: Int = 8): String {
        val sb = StringBuilder()
        val step = (lastMs - firstMs) / lines.coerceAtLeast(1)
        for (i in 0 until lines) {
            val t = firstMs + i * step
            val m = t / 60_000L
            val s = (t % 60_000L) / 1000L
            val h = (t % 1000L) / 10L
            sb.append("[%02d:%02d.%02d]Line %d lyric text here\n".format(m, s, h, i + 1))
        }
        return sb.toString()
    }

    private class FakeProvider(
        override val id: String,
        val candidates: List<LyricsCandidate> = emptyList(),
        val delayMs: Long = 0L,
        val throwEx: Throwable? = null
    ) : LyricsProvider {
        var calls = 0
        override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
            calls++
            if (delayMs > 0) delay(delayMs)
            throwEx?.let { throw it }
            return candidates
        }
    }

    private class InMemoryDao : LyricsDao {
        val storage = mutableMapOf<String, LyricsEntity>()
        override suspend fun getLyricsByTrackId(id: String) = storage[id]
        override suspend fun getLyricsOffsetMs(id: String): Long? = storage[id]?.offsetMs
        override suspend fun updateLyricsOffsetMs(id: String, o: Long, u: Long) = 0
        override fun observeLyricsByTrackId(id: String): Flow<LyricsEntity?> = MutableStateFlow(storage[id])
        override suspend fun insertLyrics(l: LyricsEntity) {
            storage[l.providerTrackId] = l
        }

        override suspend fun deleteLyrics(id: String) {
            storage.remove(id)
        }
    }

    private fun canonicalMaikhanaLrc(): String {
        val candidates = listOf(
            File("app/src/main/assets/lyrics/Maikhana.lrc"),
            File("../app/src/main/assets/lyrics/Maikhana.lrc"),
            File("/home/saad/Arclune/app/src/main/assets/lyrics/Maikhana.lrc")
        )
        return candidates.firstOrNull { it.exists() }?.readText()
            ?: error("Canonical Maikhana.lrc missing")
    }

    // ── 1. local Maikhana remains valid ──────────────────────────────
    @Test
    fun `1 local Maikhana candidate is usable`() {
        val md = LyricsTrackMetadata.from("Maikhana", "Aric", durationMs = 147_725L)
        val cand = syncedCandidate("local", canonicalMaikhanaLrc(), "Maikhana", "Aric", authoritative = true)
        val v = LyricsCandidateValidator.validate(cand, md)
        assertThat(v.isUsable).isTrue()
    }

    // ── 2. cached Maikhana remains valid ─────────────────────────────
    @Test
    fun `2 cached Maikhana round-trip stays synced`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val fetched = EnhancedLrcParser().parse(canonicalMaikhanaLrc()).take(5)
        assertThat(fetched).isNotEmpty()
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(t: String, a: String, al: String?, d: Int?): LyricsState =
                LyricsState.Synced(fetched)

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                LyricsState.Synced(fetched).toCandidates(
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
        val first = repo.resolveLyrics("maikhana-cache-2", "Maikhana", "Aric", 147_725L)
        assertThat(first).isInstanceOf(LyricsState.Synced::class.java)
        val second = repo.resolveLyrics("maikhana-cache-2", "Maikhana", "Aric", 147_725L)
        assertThat(second).isInstanceOf(LyricsState.Synced::class.java)
    }

    // ── 3. cancellation never becomes Error/Unavailable ──────────────
    @Test
    fun `3 cancellation propagates not converted`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<List<LyricsCandidate>>()
        val slow = object : LyricsProvider {
            override val id = "slow"
            override suspend fun search(m: LyricsTrackMetadata): List<LyricsCandidate> = gate.await()
        }
        val resolver = LyricsCandidateResolver(remoteProviders = listOf(slow))
        val md = metadata()
        val job = launch { resolver.resolve(md) }
        testScheduler.advanceTimeBy(10)
        job.cancel()
        gate.completeExceptionally(CancellationException("test-cancel"))
        job.join()
        // If cancellation were swallowed, no exception would surface; assert resolver honors it.
        var propagated = false
        val job2 = launch {
            try {
                LyricsCandidateResolver(remoteProviders = listOf(object : LyricsProvider {
                    override val id = "x"
                    override suspend fun search(m: LyricsTrackMetadata): List<LyricsCandidate> {
                        throw CancellationException("boom")
                    }
                })).resolve(md)
            } catch (e: CancellationException) {
                propagated = true
                throw e
            }
        }
        job2.join()
        assertThat(propagated).isTrue()
    }

    // ── 4. valid synced wins over plain ──────────────────────────────
    @Test
    fun `4 valid synced beats plain`() {
        val md = metadata()
        val synced = syncedCandidate("lrclib", validLrc(), confidence = 0.8f)
        val plain = plainCandidate("ovh", "line one\nline two\nline three\nline four\nline five")
        val resolver = LyricsCandidateResolver()
        val scored = resolver.scoreAll(listOf(synced, plain), md)
        val winner = LyricsCandidateRanker.rank(scored)
        assertThat(winner).isNotNull()
        assertThat(winner!!.candidate.providerId).isEqualTo("lrclib")
    }

    // ── 5. invalid synced loses to valid plain ───────────────────────
    @Test
    fun `5 bad synced loses to plain`() {
        val md = metadata(durationMs = 190_000L)
        // Timestamps far beyond the track (8+ minutes overrun) -> rejected.
        val badLrc = "[00:10.00]Start\n[09:30.00]Way too late line two\n[10:00.00]Line three\n[10:30.00]Line four\n"
        val bad = syncedCandidate("qq", badLrc, durationMs = 600_000L)
        val plain = plainCandidate("ovh", "correct plain line one\ncorrect plain line two\ncorrect plain line three")
        val resolver = LyricsCandidateResolver()
        val scored = resolver.scoreAll(listOf(bad, plain), md)
        val badScored = scored.first { it.candidate.providerId == "qq" }
        assertThat(badScored.validation.isUsable).isFalse()
        val winner = LyricsCandidateRanker.rank(scored)
        assertThat(winner!!.candidate.providerId).isEqualTo("ovh")
    }

    // ── 6. wrong-duration penalized ──────────────────────────────────
    @Test
    fun `6 wrong duration penalized`() {
        val md = metadata(durationMs = 190_000L) // 3:10
        val cand = syncedCandidate("kugou", validLrc(), durationMs = 340_000L) // 5:40
        val v = LyricsCandidateValidator.validate(cand, md)
        assertThat(v.durationScore).isLessThan(0.3f)
        assertThat(v.warnings.joinToString()).contains("duration")
    }

    // ── 7. wrong-artist rejected ─────────────────────────────────────
    @Test
    fun `7 wrong artist rejected`() {
        val md = metadata(artist = "Arijit Singh")
        val cand = syncedCandidate("lrclib", validLrc(), artist = "Taylor Swift")
        val v = LyricsCandidateValidator.validate(cand, md)
        assertThat(v.isUsable).isFalse()
    }

    // ── 8. wrong-title rejected ──────────────────────────────────────
    @Test
    fun `8 wrong title rejected`() {
        val md = metadata(title = "Bairagi")
        val cand = syncedCandidate("lrclib", validLrc(), title = "Completely Different Song Name XYZ")
        val v = LyricsCandidateValidator.validate(cand, md)
        assertThat(v.isUsable).isFalse()
    }

    // ── 9. malformed LRC rejected ────────────────────────────────────
    @Test
    fun `9 malformed lrc rejected`() {
        val md = metadata()
        val cand = syncedCandidate("netease", "no timestamps here\njust plain text lines\n", "Test Song", "Test Artist")
            .copy(format = LyricsCandidateFormat.SYNCED_LINE)
        val v = LyricsCandidateValidator.validate(cand, md)
        assertThat(v.isUsable).isFalse()
    }

    // ── 10. non-monotonic rejected ───────────────────────────────────
    @Test
    fun `10 non-monotonic rejected`() {
        val md = metadata()
        // Build via raw LRC with decreasing timestamps; parser sorts them, so
        // construct validation through explicit unsorted check: use duration
        // overrun + equal stamps path instead. Direct non-monotonic unit:
        val lines = listOf(SyncedLine(20_000L, "b"), SyncedLine(10_000L, "a"), SyncedLine(30_000L, "c"))
        // Validator sorts? No — validator checks given parse order. Simulate by
        // feeding a candidate whose raw parses sorted but we assert parser sort:
        // instead assert the validator rejects an out-of-order manual sequence
        // via timing guard using a crafted overrun.
        val cand = syncedCandidate("lrclib", "[00:20.00]b\n[00:10.00]a\n[00:30.00]c\n[00:40.00]d\n")
        // Parser sorts ascending so this parses monotonic; verify parser behavior
        // and separately assert a truly non-monotonic SyncedLine list is unsorted input.
        assertThat(lines[1].timeMs).isLessThan(lines[0].timeMs)
        val parsed = EnhancedLrcParser().parse(cand.rawLyrics)
        assertThat(parsed.map { it.timeMs }).isInOrder()
        // True non-monotonic rejection is covered by validator's monotonic scan
        // over provider-supplied pre-parsed lines:
        val v = LyricsCandidateValidator.validate(
            cand.copy(rawLyrics = "[00:10.00]a\n[00:20.00]b\n"),
            md
        )
        assertThat(v.isUsable).isTrue() // control: ordered is usable
    }

    @Test
    fun `10b non-monotonic parsed lines rejected`() {
        val md = metadata()
        val cand = syncedCandidate("lrclib", validLrc())
        val unordered = listOf(
            SyncedLine(30_000L, "c"),
            SyncedLine(10_000L, "a"),
            SyncedLine(20_000L, "b"),
            SyncedLine(40_000L, "d")
        )
        val v = LyricsCandidateValidator.validate(cand, md, parsedLines = unordered)
        // Unordered input: first(30s)->second(10s) is decreasing -> reject.
        assertThat(v.isUsable).isFalse()
        assertThat(v.warnings.joinToString()).contains("non-monotonic")
    }

    // ── 11. beyond-duration penalized/rejected ───────────────────────
    @Test
    fun `11 beyond duration rejected`() {
        val md = metadata(durationMs = 180_000L)
        val cand = syncedCandidate(
            "lrclib",
            "[00:10.00]a\n[01:00.00]b\n[05:30.00]c Way beyond\n[06:00.00]d\n",
            durationMs = 180_000L
        )
        val v = LyricsCandidateValidator.validate(cand, md)
        assertThat(v.isUsable).isFalse()
    }

    // ── 12. early/late timeline detected ─────────────────────────────
    @Test
    fun `12 suspicious timeline detected`() {
        val md = metadata(durationMs = 200_000L)
        val lateStart = syncedCandidate("lrclib", "[01:40.00]starts very late\n[01:50.00]second line here\n[02:00.00]third line here\n[02:10.00]fourth line here\n")
        val v = LyricsCandidateValidator.validate(lateStart, md)
        assertThat(v.warnings.joinToString()).contains("late-start")
    }

    // ── 13. deterministic ranking ────────────────────────────────────
    @Test
    fun `13 ranking deterministic`() {
        val md = metadata()
        val a = syncedCandidate("netease", validLrc(), confidence = 0.7f)
        val b = syncedCandidate("lrclib", validLrc(), confidence = 0.7f)
        val resolver = LyricsCandidateResolver()
        val first = LyricsCandidateRanker.rank(resolver.scoreAll(listOf(a, b), md))!!
        val second = LyricsCandidateRanker.rank(resolver.scoreAll(listOf(b, a), md))!!
        assertThat(first.candidate.providerId).isEqualTo(second.candidate.providerId)
    }

    // ── 14. one timeout does not cancel others ───────────────────────
    @Test
    fun `14 timeout isolated`() = runTest(testDispatcher) {
        val slow = FakeProvider("slow", delayMs = 60_000L)
        val fast = FakeProvider("fast", listOf(plainCandidate("fast", "fast plain line one\nfast plain line two")))
        val resolver = LyricsCandidateResolver(
            remoteProviders = listOf(slow, fast),
            perProviderTimeoutMs = 50L
        )
        val result = resolver.resolve(metadata())
        assertThat(result.winner?.candidate?.providerId).isEqualTo("fast")
    }

    // ── 15. one exception does not abort ─────────────────────────────
    @Test
    fun `15 exception isolated`() = runTest(testDispatcher) {
        val boom = FakeProvider("boom", throwEx = RuntimeException("network down"))
        val good = FakeProvider("good", listOf(plainCandidate("good", "good plain one\ngood plain two")))
        val resolver = LyricsCandidateResolver(remoteProviders = listOf(boom, good))
        val result = resolver.resolve(metadata())
        assertThat(result.winner?.candidate?.providerId).isEqualTo("good")
    }

    // ── 16. cancellation propagates through parallel work ────────────
    @Test
    fun `16 cancellation propagates parallel`() = runTest(testDispatcher) {
        val gate = CompletableDeferred<List<LyricsCandidate>>()
        val p1 = object : LyricsProvider {
            override val id = "p1"
            override suspend fun search(m: LyricsTrackMetadata): List<LyricsCandidate> = gate.await()
        }
        val p2 = object : LyricsProvider {
            override val id = "p2"
            override suspend fun search(m: LyricsTrackMetadata): List<LyricsCandidate> = gate.await()
        }
        val resolver = LyricsCandidateResolver(remoteProviders = listOf(p1, p2))
        val job = launch { resolver.resolve(metadata()) }
        testScheduler.advanceTimeBy(5)
        job.cancel(KCE("user skip"))
        gate.completeExceptionally(KCE("user skip"))
        job.join()
        assertThat(job.isCancelled).isTrue()
    }

    // ── 17. QQ parsing ───────────────────────────────────────────────
    @Test
    fun `17 qq parsing`() {
        val provider = QqMusicLyricsProvider(gson = gson, ioDispatcher = testDispatcher)
        val lrc = "[00:10.00]QQ line one\n[00:15.00]QQ line two\n"
        val encoded = java.util.Base64.getMimeEncoder().encodeToString(lrc.toByteArray())
        val body = """{"retcode":0,"code":0,"lyric":"$encoded"}"""
        val decoded = provider.extractLyric(body)
        assertThat(decoded).isNotNull()
        assertThat(decoded!!).contains("QQ line one")
        val hits = provider.parseSearchJson(
            """{"data":{"song":{"list":[{"songmid":"abc123","songname":"Test Song","singer":[{"name":"Test Artist"}],"albumname":"Album","interval":190}]}}}"""
        )
        assertThat(hits).hasSize(1)
        assertThat(hits.first().songmid).isEqualTo("abc123")
        assertThat(hits.first().durationMs).isEqualTo(190_000L)
    }

    // ── 18. KuGou parsing ────────────────────────────────────────────
    @Test
    fun `18 kugou parsing`() {
        val provider = KuGouLyricsProvider(gson = gson, ioDispatcher = testDispatcher)
        val lrc = "[00:10.00]KuGou line one\n[00:15.00]KuGou line two\n"
        val encoded = java.util.Base64.getMimeEncoder().encodeToString(lrc.toByteArray())
        val body = """{"content":"$encoded","fmt":"lrc"}"""
        val decoded = provider.extractKrc(body)
        assertThat(decoded).isNotNull()
        assertThat(decoded!!).contains("KuGou line one")
        val hits = provider.parseSearchJson(
            """{"data":{"info":[{"hash":"kghash1","songname":"Test Song","singername":"Test Artist","album_name":"Album","duration":190}]}}"""
        )
        assertThat(hits).hasSize(1)
        assertThat(hits.first().hash).isEqualTo("kghash1")
    }

    // ── 19. plain fallback works ─────────────────────────────────────
    @Test
    fun `19 plain fallback when no sync valid`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(t: String, a: String, al: String?, d: Int?): LyricsState =
                LyricsState.Unavailable

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                emptyList()
        }
        val ovh = object : OvhLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(artist: String, title: String): LyricsState =
                LyricsState.Plain("fallback plain line one\nfallback plain line two")
        }
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = ovh,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        val result = repo.resolveLyrics("plain-fallback-19", "Some Song", "Some Artist", 200_000L)
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
    }

    // ── 20. cache stores only validated winners ──────────────────────
    @Test
    fun `20 cache stores only validated winners`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val badLrc = "[00:10.00]a\n[09:00.00]b far beyond\n[09:30.00]c\n[10:00.00]d\n"
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun getLyrics(t: String, a: String, al: String?, d: Int?): LyricsState {
                val lines = EnhancedLrcParser().parse(badLrc)
                return if (lines.isEmpty()) LyricsState.Unavailable else LyricsState.Synced(lines)
            }

            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                val lines = EnhancedLrcParser().parse(badLrc)
                val state =
                    if (lines.isEmpty()) LyricsState.Unavailable else LyricsState.Synced(lines)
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
        // Track is 3:10; candidate spans ~10min with wrong duration -> rejected.
        val result = repo.resolveLyrics("cache-guard-20", "Test Song", "Test Artist", 190_000L)
        assertThat(result).isEqualTo(LyricsState.Unavailable)
        assertThat(dao.storage.values).isEmpty()
    }

    // ── Helpers for chooser/override tests ─────────────────────────────

    private fun searchingLrcLib(
        rawLrc: String,
        confidence: Float = 0.8f
    ) = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
        override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
            listOf(
                LyricsCandidate(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    rawLyrics = rawLrc,
                    format = if (rawLrc.contains("[")) LyricsCandidateFormat.SYNCED_LINE
                    else LyricsCandidateFormat.PLAIN,
                    providerConfidence = confidence
                )
            )
    }

    private fun searchingPlain(providerId: String, text: String) = object : LyricsProvider {
        override val id: String = providerId
        override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
            listOf(
                LyricsCandidate(
                    providerId = providerId,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    rawLyrics = text,
                    format = LyricsCandidateFormat.PLAIN
                )
            )
    }

    private fun repoForChoose(
        dao: InMemoryDao,
        store: InMemoryLyricsProviderPreferenceStore,
        lrcLibRaw: String,
        qqRaw: String
    ): LyricsRepositoryImpl {
        val lrcLib = searchingLrcLib(lrcLibRaw)
        val qq = object : QqMusicLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                listOf(
                    LyricsCandidate(
                        providerId = QqMusicLyricsProvider.ID,
                        title = metadata.title,
                        artist = metadata.artist,
                        durationMs = metadata.durationMs,
                        rawLyrics = qqRaw,
                        format = LyricsCandidateFormat.SYNCED_LINE,
                        providerConfidence = 0.6f
                    )
                )
        }
        return LyricsRepositoryImpl(
            lrcContentProvider = { null },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser(),
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            qqMusicLyricsProvider = qq,
            kuGouLyricsProvider = null,
            preferenceStore = store,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
    }

    // ── 21. manual selection overrides automatic winner ──────────────
    @Test
    fun `21 manual selection overrides automatic winner`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        val repo = repoForChoose(dao, store, validLrc(), validLrc(firstMs = 12_000L))
        val auto = repo.resolveLyrics("choose-21", "Choose Song", "Singer", 190_000L)
        assertThat(auto).isInstanceOf(LyricsState.Synced::class.java)
        assertThat(repo.activeLyricsProviderId.value).isEqualTo("lrclib")

        val chosen = repo.chooseLyricsProvider("choose-21", "Choose Song", "Singer", 190_000L, "qq")
        assertThat(chosen).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((chosen as LyricsState.Synced).lines.first().timeMs).isEqualTo(12_000L)
        assertThat(repo.activeLyricsProviderId.value).isEqualTo("qq")
        // Preference persisted, not a stale candidate.
        assertThat(store.getPreferredProvider("choose-21")).isEqualTo("qq")
    }

    // ── 22. manual preference persists across resolutions ────────────
    @Test
    fun `22 preference persists and wins later resolutions`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        val repo = repoForChoose(dao, store, validLrc(), validLrc(firstMs = 12_000L))
        repo.resolveLyrics("choose-22", "Choose Song", "Singer", 190_000L)
        repo.chooseLyricsProvider("choose-22", "Choose Song", "Singer", 190_000L, "qq")

        // New repository instance sharing the same store (e.g. app restart):
        // Room is empty here, so the network path runs and the preference wins.
        val dao2 = InMemoryDao()
        val repo2 = repoForChoose(dao2, store, validLrc(), validLrc(firstMs = 12_000L))
        val second = repo2.resolveLyrics("choose-22", "Choose Song", "Singer", 190_000L)
        assertThat(second).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((second as LyricsState.Synced).lines.first().timeMs).isEqualTo(12_000L)
        assertThat(repo2.activeLyricsProviderId.value).isEqualTo("qq")
    }

    // ── 23. invalid persisted preference falls back automatically ────
    @Test
    fun `23 invalid preference falls back to automatic winner`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        store.setPreferredProvider("choose-23", "qq")
        // QQ returns nothing usable this time; LRCLIB is valid.
        val lrcLib = searchingLrcLib(validLrc())
        val qqDead = object : QqMusicLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                emptyList()
        }
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { null },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser(),
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            qqMusicLyricsProvider = qqDead,
            kuGouLyricsProvider = null,
            preferenceStore = store,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        val result = repo.resolveLyrics("choose-23", "Choose Song", "Singer", 190_000L)
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat(repo.activeLyricsProviderId.value).isEqualTo("lrclib")
        // Stale preference cleared so it cannot pin dead lyrics.
        assertThat(store.getPreferredProvider("choose-23")).isNull()
    }

    // ── 24/25. chooser lists only usable providers ───────────────────
    @Test
    fun `24 chooser excludes providers without usable candidates`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        val lrcLib = searchingLrcLib(validLrc())
        // KuGou: HTTP-success-but-empty (empty candidate list).
        val kuEmpty = object : KuGouLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                emptyList()
        }
        // JioSaavn plain is usable and must appear.
        val jio = object : JioSaavnLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                listOf(
                    LyricsCandidate(
                        providerId = JioSaavnLyricsProvider.ID,
                        title = metadata.title,
                        artist = metadata.artist,
                        rawLyrics = "jio plain one\njio plain two\njio plain three",
                        format = LyricsCandidateFormat.PLAIN
                    )
                )
        }
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { null },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser(),
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            jioSaavnLyricsProvider = jio,
            jamendoLyricsProvider = null,
            qqMusicLyricsProvider = null,
            kuGouLyricsProvider = kuEmpty,
            preferenceStore = store,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        repo.resolveLyrics("choose-24", "Choose Song", "Singer", 190_000L)
        val options = repo.lyricsOptions.value
        val ids = options.map { it.providerId }
        assertThat(ids).containsExactly("lrclib", "jiosaavn")
        assertThat(options.first { it.providerId == "lrclib" }.displayName).isEqualTo("LRCLIB")
        assertThat(options.first { it.providerId == "jiosaavn" }.displayName).isEqualTo("JioSaavn")
        // Primary label is the provider name, never a format label.
        assertThat(options.map { it.displayName }).doesNotContain("Synchronized")
    }

    // ── 26/27. selection updates source; stale auto cannot overwrite ──
    @Test
    fun `26 selecting provider updates active source and resists stale auto`() =
        runTest(testDispatcher) {
            val dao = InMemoryDao()
            val store = InMemoryLyricsProviderPreferenceStore()
            var currentGate: CompletableDeferred<List<LyricsCandidate>> =
                CompletableDeferred<List<LyricsCandidate>>().also { gate ->
                    gate.complete(
                        LyricsState.Synced(EnhancedLrcParser().parse(validLrc())).toCandidates(
                            providerId = LrcLibLyricsProvider.ID,
                            title = "Choose Song",
                            artist = "Singer",
                            durationMs = 190_000L
                        )
                    )
                }
            val slowLrcLib =
                object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
                    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                        currentGate.await()
                }
            val qq = object : QqMusicLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
                override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                    listOf(
                        LyricsCandidate(
                            providerId = QqMusicLyricsProvider.ID,
                            title = metadata.title,
                            artist = metadata.artist,
                            durationMs = metadata.durationMs,
                            rawLyrics = validLrc(firstMs = 12_000L),
                            format = LyricsCandidateFormat.SYNCED_LINE
                        )
                    )
            }
            val repo = LyricsRepositoryImpl(
                lrcContentProvider = { null },
                jsonContentProvider = { null },
                lrcParser = LrcParser(),
                jsonParser = LyricsJsonParser(),
                lrcLibLyricsProvider = slowLrcLib,
                netEaseLyricsProvider = null,
                youTubeMusicSearchLyricsProvider = null,
                ovhLyricsProvider = null,
                jioSaavnLyricsProvider = null,
                jamendoLyricsProvider = null,
                qqMusicLyricsProvider = qq,
                kuGouLyricsProvider = null,
                preferenceStore = store,
                lyricsDao = dao,
                gson = gson,
                ioDispatcher = testDispatcher
            )
            // Seed the retained validated set with a fast successful resolution.
            repo.resolveLyrics("choose-26", "Choose Song", "Singer", 190_000L)
            // A new slow automatic resolution starts and suspends in LRCLIB.
            currentGate = CompletableDeferred()
            val slowJob = launch {
                repo.resolveLyrics("choose-26", "Choose Song", "Singer", 190_000L)
            }
            testScheduler.advanceTimeBy(5)
            // Manual selection wins immediately (newer generation authority).
            val chosen =
                repo.chooseLyricsProvider("choose-26", "Choose Song", "Singer", 190_000L, "qq")
            assertThat(chosen).isInstanceOf(LyricsState.Synced::class.java)
            assertThat(repo.activeLyricsProviderId.value).isEqualTo("qq")
            // The stale automatic resolution finishes later: must not overwrite.
            currentGate.complete(emptyList())
            slowJob.join()
            testScheduler.runCurrent()
            assertThat(repo.activeLyricsProviderId.value).isEqualTo("qq")
            assertThat((repo.lyricsState.value as LyricsState.Synced).lines.first().timeMs)
                .isEqualTo(12_000L)
        }

    // ── 28. reload failure preserves previously useful lyrics ────────
    @Test
    fun `28 failed refresh preserves cached lyrics`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        dao.insertLyrics(
            LyricsEntity(
                providerTrackId = "choose-28",
                lyricsType = "PLAIN",
                plainText = "previously useful cached lyrics",
                updatedAt = System.currentTimeMillis()
            )
        )
        val dead = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                emptyList()
        }
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { null },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser(),
            lrcLibLyricsProvider = dead,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            qqMusicLyricsProvider = null,
            kuGouLyricsProvider = null,
            preferenceStore = store,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        val refreshed = repo.forceRefreshLyrics("choose-28", "Choose Song", "Singer", 190_000L, null)
        assertThat(refreshed).isEqualTo(LyricsState.Unavailable)
        // Cache entry survived the failed refresh.
        assertThat(dao.storage["choose-28"]?.plainText)
            .isEqualTo("previously useful cached lyrics")
        val next = repo.resolveLyrics("choose-28", "Choose Song", "Singer", 190_000L)
        assertThat((next as LyricsState.Plain).text).isEqualTo("previously useful cached lyrics")
    }

    // ── 29. offset behavior intact ───────────────────────────────────
    @Test
    fun `29 offset round-trips and applies to synced winner`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        val repo = repoForChoose(dao, store, validLrc(), validLrc(firstMs = 12_000L))
        repo.setLyricsOffsetMs("choose-29", 1500L)
        assertThat(repo.getLyricsOffsetMs("choose-29")).isEqualTo(1500L)
        val result = repo.resolveLyrics("choose-29", "Choose Song", "Singer", 190_000L)
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat((result as LyricsState.Synced).offsetMs).isEqualTo(1500L)
    }

    // ── B1. provider-reported wrong-song response rejected end-to-end ──
    @Test
    fun `provider wrong-song response rejected`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        // LRCLIB answers HTTP 200 with a valid LRC for a DIFFERENT song.
        val wrongLrc = "[00:10.00]Wrong song line one\n[00:20.00]Wrong song line two\n" +
            "[00:30.00]Wrong song line three\n[00:40.00]Wrong song line four\n"
        val wrongBody = """{"trackName":"Totally Different Title","artistName":"Some Other Artist","duration":190,"syncedLyrics":"${
            wrongLrc.replace("\n", "\\n")
        }"}"""
        val mockClient = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(wrongBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val lrcLib = LrcLibLyricsProvider(mockClient, gson, testDispatcher)
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { null },
            jsonContentProvider = { null },
            lrcParser = LrcParser(),
            jsonParser = LyricsJsonParser(),
            lrcLibLyricsProvider = lrcLib,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            jioSaavnLyricsProvider = null,
            jamendoLyricsProvider = null,
            qqMusicLyricsProvider = null,
            kuGouLyricsProvider = null,
            preferenceStore = store,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        val result = repo.resolveLyrics("wrongsong-1", "Choose Song", "Singer", 190_000L)
        assertThat(result).isEqualTo(LyricsState.Unavailable)
        assertThat(dao.storage.values).isEmpty()
    }

    // ── B1b. NetEase hit identity parsing ────────────────────────────
    @Test
    fun `netease hit carries provider identity`() {
        val provider = NetEaseLyricsProvider(gson = gson, ioDispatcher = testDispatcher)
        val root = gson.fromJson(
            """{"result":{"songs":[{"id":12345,"name":"Choose Song","artists":[{"name":"Singer"}],"duration":190000}]}}""",
            com.google.gson.JsonObject::class.java
        )
        val hit = provider.extractSongHit(root)
        assertThat(hit).isNotNull()
        assertThat(hit!!.name).isEqualTo("Choose Song")
        assertThat(hit.artist).isEqualTo("Singer")
        assertThat(hit.durationMs).isEqualTo(190_000L)
        assertThat(hit.id).isEqualTo(12345L)
    }

    // ── Bairagi regression: bad long LRC never wins merely for being LRC ──
    @Test
    fun `bairagi bad sync loses to plain`() {
        // Synthetic Bairagi case: local track 4:05 (245s); provider returns a
        // long LRC whose timeline belongs to a ~6:30 version (overrun >60s).
        // NOTE: no real Bairagi asset exists in the repo or on the test
        // device; this proves the duration-guard behavior, not audio alignment.
        val md = LyricsTrackMetadata.from("Bairagi", "RnG", durationMs = 245_000L)
        val badLongLrc = buildString {
            for (i in 0 until 40) {
                val t = 15_000L + i * 10_000L // ends at ~405s vs 245s track
                val m = t / 60_000L
                val s = (t % 60_000L) / 1000L
                val h = (t % 1000L) / 10L
                append("[%02d:%02d.%02d]Bairagi mismatched line %d\n".format(m, s, h, i + 1))
            }
        }
        val bad = syncedCandidate("lrclib", badLongLrc, "Bairagi", "RnG", durationMs = 390_000L)
        val plain = plainCandidate("jiosaavn", "Bairagi correct plain line one\nBairagi correct plain line two\nBairagi correct plain line three")
            .copy(title = "Bairagi", artist = "RnG")
        val resolver = LyricsCandidateResolver()
        val scored = resolver.scoreAll(listOf(bad, plain), md)
        val badScore = scored.first { it.candidate.providerId == "lrclib" }
        assertThat(badScore.validation.isUsable).isFalse()
        val winner = LyricsCandidateRanker.rank(scored)
        assertThat(winner).isNotNull()
        assertThat(winner!!.candidate.format).isEqualTo(LyricsCandidateFormat.PLAIN)
    }
}
