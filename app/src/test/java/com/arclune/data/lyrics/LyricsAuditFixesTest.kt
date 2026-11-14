package com.arclune.data.lyrics

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test
import org.mockito.Mockito

/**
 * Forensic-audit regression tests: every verified defect fixed in the audit
 * pass is pinned here.
 *
 * 1. YTM/OVH-shaped candidates carry no fabricated provider identity and are
 *    capped so they can only win as fallback, never over verified lyrics.
 * 2. LRCLIB classifies word sync only from real inline word tags corroborated
 *    by the provider `hasWordSync` flag — never from stray angle brackets.
 * 3. Room-cache hits for a new track clear the previous track's Choose-lyrics
 *    options instead of leaking them.
 * 4. Concurrent identical automatic resolutions share one provider sweep.
 * 5. A manual Choose-lyrics selection survives in-memory re-entry.
 * 6. forceRefreshLyrics(song) evicts the panel memory entry keyed by song id.
 */
class LyricsAuditFixesTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private fun metadata(
        title: String = "Choose Song",
        artist: String = "Singer",
        durationMs: Long = 190_000L
    ) = LyricsTrackMetadata.from(title = title, artist = artist, durationMs = durationMs)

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

    private fun verifiedPlain(
        providerId: String = "lrclib",
        title: String = "Choose Song",
        artist: String = "Singer",
        durationMs: Long = 190_000L
    ) = LyricsCandidate(
        providerId = providerId,
        title = title,
        artist = artist,
        durationMs = durationMs,
        rawLyrics = (1..10).joinToString("\n") { "verified plain lyric line number $it with words" },
        format = LyricsCandidateFormat.PLAIN,
        providerConfidence = 0.6f
    )

    /** A candidate shaped like the fixed YTM/OVH path: no identity, unknown duration. */
    private fun unverifiedSynced(rawLrc: String = validLrc()) = LyricsCandidate(
        providerId = "ytm",
        title = "",
        artist = "",
        durationMs = 0L,
        rawLyrics = rawLrc,
        format = LyricsCandidateFormat.SYNCED_LINE,
        providerConfidence = 0.55f,
        diagnostics = mapOf("identity" to "unverified")
    )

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

    private fun song(id: String, title: String = "Choose Song", artist: String = "Singer") = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "",
        durationMs = 190000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    // ── 1. unverified identity is capped ─────────────────────────────
    @Test
    fun `unverified identity candidate is capped and warns`() {
        val md = metadata()
        val v = LyricsCandidateValidator.validate(unverifiedSynced(), md)
        assertThat(v.isUsable).isTrue()
        assertThat(v.metadataScore).isAtMost(LyricsCandidateValidator.UNVERIFIED_IDENTITY_CAP)
        assertThat(v.warnings.joinToString()).contains("unverified-identity")
    }

    @Test
    fun `unverified synced cannot beat verified plain`() {
        val md = metadata()
        val scored = LyricsCandidateResolver().scoreAll(
            listOf(unverifiedSynced(), verifiedPlain()),
            md
        )
        val winner = LyricsCandidateRanker.rank(scored)
        assertThat(winner).isNotNull()
        assertThat(winner!!.candidate.providerId).isEqualTo("lrclib")
        assertThat(winner.candidate.format).isEqualTo(LyricsCandidateFormat.PLAIN)
    }

    @Test
    fun `wrong identity still rejected even with fabricated title`() {
        val md = metadata(title = "Bairagi", artist = "RnG")
        val cand = LyricsCandidate(
            providerId = "qq",
            title = "Completely Different Song Name XYZ",
            artist = "Someone Else Entirely",
            durationMs = 190_000L,
            rawLyrics = validLrc(),
            format = LyricsCandidateFormat.SYNCED_LINE
        )
        assertThat(LyricsCandidateValidator.validate(cand, md).isUsable).isFalse()
    }

    // ── 2. LRCLIB word-sync classification ───────────────────────────
    private fun lrcLibWithBody(body: String): LrcLibLyricsProvider {
        val client = okhttp3.OkHttpClient.Builder()
            .addInterceptor { chain ->
                okhttp3.Response.Builder()
                    .request(chain.request())
                    .protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200)
                    .message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return LrcLibLyricsProvider(client, gson, testDispatcher)
    }

    private fun lrcLibBody(
        synced: String,
        hasWordSync: Boolean,
        id: Long = 99L
    ): String {
        val escaped = synced.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
        return """{"id":$id,"trackName":"Choose Song","artistName":"Singer","albumName":"Album","duration":190.0,"instrumental":false,"hasWordSync":$hasWordSync,"plainLyrics":"some plain","syncedLyrics":"$escaped"}"""
    }

    @Test
    fun `lrclib angle-bracket lyric text stays line sync`() = runTest(testDispatcher) {
        val raw = "[00:10.00]I <3 you so much\n[00:20.00]a < b test line here\n" +
            "[00:30.00]third line of the song\n[00:40.00]fourth line of the song\n"
        val provider = lrcLibWithBody(lrcLibBody(raw, hasWordSync = false))
        val candidates = provider.search(metadata())
        assertThat(candidates).isNotEmpty()
        // The old contains("<") heuristic would have claimed SYNCED_WORD here.
        assertThat(candidates.first().format).isEqualTo(LyricsCandidateFormat.SYNCED_LINE)
        assertThat(candidates.first().providerTrackId).isEqualTo("99")
    }

    @Test
    fun `lrclib flag alone without word tags stays line sync`() = runTest(testDispatcher) {
        val provider = lrcLibWithBody(lrcLibBody(validLrc(), hasWordSync = true))
        val candidates = provider.search(metadata())
        assertThat(candidates).isNotEmpty()
        assertThat(candidates.first().format).isEqualTo(LyricsCandidateFormat.SYNCED_LINE)
    }

    @Test
    fun `lrclib flag plus real word tags becomes word sync`() = runTest(testDispatcher) {
        val raw = "[00:10.00]<00:10.00> Hello <00:10.50> world\n" +
            "[00:20.00]<00:20.00> Second <00:20.60> line here\n" +
            "[00:30.00]<00:30.00> Third <00:30.70> line here\n"
        val provider = lrcLibWithBody(lrcLibBody(raw, hasWordSync = true))
        val candidates = provider.search(metadata())
        assertThat(candidates).isNotEmpty()
        assertThat(candidates.first().format).isEqualTo(LyricsCandidateFormat.SYNCED_WORD)
    }

    // ── 3. stale options cleared on Room hit ─────────────────────────
    @Test
    fun `room hit for new track clears previous track options`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        var calls = 0
        val fake = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                calls++
                return listOf(
                    LyricsCandidate(
                        providerId = LrcLibLyricsProvider.ID,
                        title = metadata.title,
                        artist = metadata.artist,
                        durationMs = metadata.durationMs,
                        rawLyrics = validLrc(),
                        format = LyricsCandidateFormat.SYNCED_LINE,
                        providerConfidence = 0.8f
                    )
                )
            }
        }
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fake,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        val first = repo.resolveLyrics("track-a", "Song A", "Artist A", 190_000L)
        assertThat(first).isInstanceOf(LyricsState.Synced::class.java)
        assertThat(repo.lyricsOptions.value.map { it.providerId }).containsExactly("lrclib")

        // Seed a Room entry for a different track, then resolve it: cache hit.
        dao.insertLyrics(
            LyricsEntity(
                providerTrackId = "track-b",
                lyricsType = "PLAIN",
                plainText = "cached plain for track b",
                updatedAt = System.currentTimeMillis()
            )
        )
        val second = repo.resolveLyrics("track-b", "Song B", "Artist B", 190_000L)
        assertThat(second).isInstanceOf(LyricsState.Plain::class.java)
        // Previous track's providers must not leak into this track's chooser.
        assertThat(repo.lyricsOptions.value).isEmpty()
        assertThat(repo.activeLyricsProviderId.value).isNull()
    }

    // ── 4. concurrent identical resolutions share one sweep ──────────
    @Test
    fun `concurrent identical auto resolutions share one sweep`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        var calls = 0
        val fake = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                calls++
                kotlinx.coroutines.delay(100)
                return listOf(
                    LyricsCandidate(
                        providerId = LrcLibLyricsProvider.ID,
                        title = metadata.title,
                        artist = metadata.artist,
                        durationMs = metadata.durationMs,
                        rawLyrics = validLrc(),
                        format = LyricsCandidateFormat.SYNCED_LINE,
                        providerConfidence = 0.8f
                    )
                )
            }
        }
        val repo = LyricsRepositoryImpl(
            lrcLibLyricsProvider = fake,
            netEaseLyricsProvider = null,
            youTubeMusicSearchLyricsProvider = null,
            ovhLyricsProvider = null,
            lyricsDao = dao,
            gson = gson,
            ioDispatcher = testDispatcher
        )
        val job1 = launch { repo.resolveLyrics("shared-1", "Shared Song", "Singer", 190_000L) }
        val job2 = launch { repo.resolveLyrics("shared-1", "Shared Song", "Singer", 190_000L) }
        advanceUntilIdle()
        job1.join()
        job2.join()
        assertThat(calls).isEqualTo(1)
        assertThat(repo.lyricsState.value).isInstanceOf(LyricsState.Synced::class.java)
    }

    // ── 5 + 6. manual choice + refresh vs panel memory ───────────────
    private fun twoProviderRepo(
        dao: InMemoryDao,
        store: InMemoryLyricsProviderPreferenceStore
    ): LyricsRepositoryImpl {
        val lrcLib = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                listOf(
                    LyricsCandidate(
                        providerId = LrcLibLyricsProvider.ID,
                        title = metadata.title,
                        artist = metadata.artist,
                        durationMs = metadata.durationMs,
                        rawLyrics = validLrc(),
                        format = LyricsCandidateFormat.SYNCED_LINE,
                        providerConfidence = 0.8f
                    )
                )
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

    @Test
    fun `manual choice survives in-memory re-entry`() = runTest(testDispatcher) {
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        val repo = twoProviderRepo(dao, store)
        val auto = repo.resolveLyrics("choose-mem", "Choose Song", "Singer", 190_000L)
        assertThat(auto).isInstanceOf(LyricsState.Synced::class.java)

        val chosen = repo.chooseLyricsProvider("choose-mem", "Choose Song", "Singer", 190_000L, "qq")
        assertThat((chosen as LyricsState.Synced).lines.first().timeMs).isEqualTo(12_000L)

        // Re-entry through getLyrics must serve the manual choice from memory
        // without disturbing it (no network needed for the assertion path:
        // a stale automatic winner here would start at 10_000ms).
        val reentered = repo.getLyrics(song("choose-mem"))
        assertThat(reentered).isNotEmpty()
        assertThat(reentered.first().timestampMs).isEqualTo(12_000L)
    }

    @Test
    fun `forceRefresh song overload evicts panel memory entry`() = runTest(testDispatcher) {
        var sidecarVersion = 0
        val sidecars = mapOf(
            0 to "[00:10.00]sidecar version one line\n[00:20.00]second line here\n",
            1 to "[00:10.00]sidecar version two line\n[00:20.00]second line here\n"
        )
        val dao = InMemoryDao()
        val store = InMemoryLyricsProviderPreferenceStore()
        val dead = object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                emptyList()
        }
        val repo = LyricsRepositoryImpl(
            lrcContentProvider = { sidecars[sidecarVersion] },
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
        val s = song("refresh-mem")
        val first = repo.getLyrics(s)
        assertThat(first.first().text).contains("version one")

        // File changed on disk; refresh (network dead) must not resurrect the
        // stale in-memory panel copy on the next read.
        sidecarVersion = 1
        repo.forceRefreshLyrics(s)
        val second = repo.getLyrics(s)
        assertThat(second.first().text).contains("version two")
    }
}
