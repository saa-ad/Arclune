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
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Test

/**
 * End-to-end pipeline coverage for the AMLL provider:
 * provider -> parser -> candidate -> validator -> ranker -> cache ->
 * Choose lyrics -> manual override -> Room persistence -> reload.
 */
class AmllLyricsPipelineTest {

    private val testDispatcher = StandardTestDispatcher()
    private val gson = Gson()

    private val ttmlWord = "<tt xmlns=\"http://www.w3.org/ns/ttml\" " +
        "xmlns:itunes=\"http://music.apple.com/lyric-ttml-internal\" " +
        "xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\" itunes:timing=\"Word\">" +
        "<head><metadata></metadata></head>" +
        "<body dur=\"3:14.571\"><div begin=\"27.173\" end=\"3:14.571\">" +
        "<p begin=\"27.173\" end=\"28.516\" itunes:key=\"L1\" ttm:agent=\"v1\">" +
        "<span begin=\"27.173\" end=\"27.407\">I&apos;ve</span> " +
        "<span begin=\"27.407\" end=\"27.510\">been</span> " +
        "<span begin=\"27.510\" end=\"27.899\">tryna</span> " +
        "<span begin=\"27.899\" end=\"28.516\">call</span></p>" +
        "<p begin=\"29.988\" end=\"32.075\" itunes:key=\"L2\" ttm:agent=\"v1\">" +
        "<span begin=\"29.988\" end=\"30.117\">I&apos;ve</span> " +
        "<span begin=\"30.117\" end=\"32.075\">been</span></p>" +
        "</div></body></tt>"

    private class InMemoryLyricsDao : LyricsDao {
        val storage = mutableMapOf<String, LyricsEntity>()
        override suspend fun getLyricsByTrackId(providerTrackId: String): LyricsEntity? =
            storage[providerTrackId]
        override suspend fun getLyricsOffsetMs(providerTrackId: String): Long? =
            storage[providerTrackId]?.offsetMs
        override suspend fun updateLyricsOffsetMs(
            providerTrackId: String, offsetMs: Long, updatedAt: Long
        ): Int {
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

    private fun searchJson(music: String = "Blinding Lights", artist: String = "The Weeknd") =
        "{\"status\":200,\"data\":{\"items\":[{" +
            "\"id\":8269588720193923,\"musicNames\":[\"$music\"]," +
            "\"artistNames\":[\"$artist\"],\"albumNames\":[\"Blinding Lights\"]," +
            "\"isrcs\":[\"USUG11904206\"],\"appleMusicIds\":[\"1488408568\"]}]," +
            "\"pagination\":{\"page\":1,\"pageSize\":50,\"total\":1,\"totalPages\":1,\"hasMore\":false}}}"

    private fun getJson(
        ttml: String,
        music: String = "Blinding Lights",
        artist: String = "The Weeknd"
    ): String {
        val escaped = ttml.replace("\\", "\\\\").replace("\"", "\\\"")
        return "{\"status\":200,\"data\":{\"id\":8269588720193923," +
            "\"musicNames\":[\"$music\"],\"artistNames\":[\"$artist\"]," +
            "\"albumNames\":[\"Blinding Lights\"],\"isrcs\":[\"USUG11904206\"]," +
            "\"lyrics\":\"$escaped\",\"format\":\"ttml\"}}"
    }

    private fun amllProvider(
        searchBody: String = searchJson(),
        getBody: String = getJson(ttmlWord)
    ): AmllLyricsProvider {
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val request = chain.request()
                val body = if (request.url.encodedPath.endsWith("/search")) searchBody else getBody
                Response.Builder()
                    .request(request)
                    .protocol(Protocol.HTTP_1_1)
                    .code(200).message("OK")
                    .body(body.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        return AmllLyricsProvider(client, gson, testDispatcher)
    }

    private fun fakePlainLrcLib(text: String = "plain fallback lyrics\nsecond line"): LrcLibLyricsProvider {
        return object : LrcLibLyricsProvider(gson = gson, ioDispatcher = testDispatcher) {
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                LyricsState.Plain(text).toCandidates(
                    providerId = LrcLibLyricsProvider.ID,
                    title = metadata.title,
                    artist = metadata.artist,
                    durationMs = metadata.durationMs,
                    providerConfidence = 0.6f
                )
        }
    }

    private fun repoWith(
        amll: AmllLyricsProvider?,
        lrcLib: LrcLibLyricsProvider? = null,
        dao: LyricsDao,
        prefs: LyricsProviderPreferenceStore = InMemoryLyricsProviderPreferenceStore()
    ): LyricsRepositoryImpl = LyricsRepositoryImpl(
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
        amllLyricsProvider = amll,
        preferenceStore = prefs,
        lyricsDao = dao,
        gson = gson,
        ioDispatcher = testDispatcher
    )

    // ── Winner + chooser + state ───────────────────────────────────────────

    @Test
    fun resolve_amllWordWinner_syncedWithWords_andChooserEntry() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val repo = repoWith(amllProvider(), dao = dao)

        val result = repo.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        val synced = result as LyricsState.Synced
        assertThat(synced.lines).hasSize(2)
        assertThat(synced.hasWordLevelSync).isTrue()
        assertThat(synced.lines[0].words).isNotEmpty()

        val options = repo.lyricsOptions.value
        val amll = options.firstOrNull { it.providerId == AmllLyricsProvider.ID }
        assertThat(amll).isNotNull()
        assertThat(amll!!.displayName).isEqualTo("AMLL")
        assertThat(amll.isSynced).isTrue()
        assertThat(amll.isWordSynced).isTrue()
        assertThat(amll.secondaryLabel).isEqualTo("Word synchronized")
        assertThat(repo.activeLyricsProviderId.value).isEqualTo(AmllLyricsProvider.ID)
    }

    @Test
    fun resolve_amllBeatsPlainFallback_onQualityNotFormat() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val repo = repoWith(amllProvider(), lrcLib = fakePlainLrcLib(), dao = dao)

        val result = repo.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )

        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)
        assertThat(repo.activeLyricsProviderId.value).isEqualTo(AmllLyricsProvider.ID)
        val ids = repo.lyricsOptions.value.map { it.providerId }
        assertThat(ids).containsAtLeast(AmllLyricsProvider.ID, LrcLibLyricsProvider.ID)
    }

    @Test
    fun resolve_unusableAmll_doesNotAppearInChooser() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        // HTTP 200 with a usable payload shape, but for the wrong song
        // (identity comes from the per-lyric `get` payload).
        val repo = repoWith(
            amllProvider(
                searchBody = searchJson(),
                getBody = getJson(ttmlWord, music = "Totally Other Song", artist = "Stranger")
            ),
            dao = dao
        )

        val result = repo.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )

        assertThat(result).isEqualTo(LyricsState.Unavailable)
        assertThat(repo.lyricsOptions.value).isEmpty()
    }

    // ── Manual override ────────────────────────────────────────────────────

    @Test
    fun choose_manualOverride_persistsPreference_andFallbackWorks() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val prefs = InMemoryLyricsProviderPreferenceStore()
        val repo = repoWith(amllProvider(), lrcLib = fakePlainLrcLib(), dao = dao, prefs = prefs)

        val auto = repo.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )
        assertThat(auto).isInstanceOf(LyricsState.Synced::class.java)

        // Manual switch to the plain fallback.
        val manual = repo.chooseLyricsProvider(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L,
            providerId = LrcLibLyricsProvider.ID
        )
        assertThat(manual).isInstanceOf(LyricsState.Plain::class.java)
        val cacheKey = LyricsEntity.getDeterministicId("", "Blinding Lights", "The Weeknd")
        assertThat(prefs.getPreferredProvider(cacheKey)).isEqualTo(LrcLibLyricsProvider.ID)

        // A fresh resolution honors the persisted manual preference.
        val honored = repo.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )
        assertThat(honored).isInstanceOf(LyricsState.Plain::class.java)

        // Choosing an unknown provider falls back to automatic ranking.
        val fallback = repo.chooseLyricsProvider(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L,
            providerId = "nope"
        )
        assertThat(fallback).isInstanceOf(LyricsState.Synced::class.java)
    }

    // ── Cache: Room write path, reload, word survival ─────────────────────

    @Test
    fun resolve_amllWinner_leavesRoomRow_andReloadPreservesWords() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val repo = repoWith(amllProvider(), dao = dao)

        val result = repo.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )
        assertThat(result).isInstanceOf(LyricsState.Synced::class.java)

        // Same production write path as every other provider: validated
        // winner -> Room row under the deterministic cache key.
        val cacheKey = LyricsEntity.getDeterministicId("", "Blinding Lights", "The Weeknd")
        val row = dao.getLyricsByTrackId(cacheKey)
        assertThat(row).isNotNull()
        assertThat(row!!.lyricsType).isEqualTo("SYNCED")
        assertThat(row.syncedLyricsJson).isNotEmpty()

        // A provider-less repo serving the same track reloads from Room with
        // word timings intact (Enhanced LRC serialization round-trip).
        val cold = repoWith(amll = null, dao = dao)
        val reloaded = cold.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )
        assertThat(reloaded).isInstanceOf(LyricsState.Synced::class.java)
        val lines = (reloaded as LyricsState.Synced).lines
        assertThat(lines).hasSize(2)
        assertThat(lines[0].words).isNotEmpty()
        assertThat(lines[0].text).isEqualTo("I've been tryna call")
    }

    @Test
    fun resolve_malformedAmll_neverCached() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val repo = repoWith(
            amllProvider(getBody = getJson("<tt><p broken")),
            dao = dao
        )

        assertThat(
            repo.resolveLyrics(
                trackId = "", title = "Blinding Lights",
                artist = "The Weeknd", durationMs = 194_571L
            )
        ).isEqualTo(LyricsState.Unavailable)
        assertThat(dao.storage).isEmpty()
    }

    // ── Isolation ─────────────────────────────────────────────────────────

    @Test
    fun resolve_amllTimeout_doesNotBlockOtherProviders() = runTest(testDispatcher) {
        val dao = InMemoryLyricsDao()
        val failingClient = OkHttpClient.Builder()
            .addInterceptor { throw java.io.IOException("timeout") }
            .build()
        val failingAmll = AmllLyricsProvider(failingClient, gson, testDispatcher)
        val repo = repoWith(failingAmll, lrcLib = fakePlainLrcLib(), dao = dao)

        val result = repo.resolveLyrics(
            trackId = "", title = "Blinding Lights",
            artist = "The Weeknd", durationMs = 194_571L
        )
        assertThat(result).isInstanceOf(LyricsState.Plain::class.java)
    }

    @Test
    fun candidate_endToEnd_wordDataReachesLyricsState() = runTest(testDispatcher) {
        val provider = amllProvider()
        val metadata = LyricsTrackMetadata.from(
            title = "Blinding Lights", artist = "The Weeknd", durationMs = 194_571L
        )
        val candidates = provider.search(metadata)
        assertThat(candidates).hasSize(1)

        val resolver = LyricsCandidateResolver(remoteProviders = listOf(provider))
        val outcome = resolver.resolve(metadata)
        assertThat(outcome.winner?.candidate?.providerId).isEqualTo(AmllLyricsProvider.ID)

        val state = resolver.toLyricsState(outcome.winner)
        assertThat(state).isInstanceOf(LyricsState.Synced::class.java)
        val lines = (state as LyricsState.Synced).lines
        assertThat(lines[0].words.map { it.text })
            .containsExactly("I've", "been", "tryna", "call")
        // Word timestamps live inside the line interval, ordered, non-negative.
        for (line in lines) {
            var prev = -1L
            for (w in line.words) {
                assertThat(w.startOffsetMs).isAtLeast(0L)
                assertThat(w.startOffsetMs).isAtLeast(prev)
                assertThat(w.durationMs).isAtLeast(0L)
                prev = w.startOffsetMs
            }
        }
    }
}
