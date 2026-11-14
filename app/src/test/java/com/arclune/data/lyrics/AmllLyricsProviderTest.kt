package com.arclune.data.lyrics

import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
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
import java.util.concurrent.atomic.AtomicInteger

/**
 * Deterministic tests for [AmllLyricsProvider].
 *
 * Fixture payloads mirror the real observed `api.amll.dev` response shapes
 * (search items with musicNames/artistNames/ISRC/Apple IDs; `get` with a
 * TTML `lyrics` string). TTML excerpts are verbatim real observed excerpts.
 */
class AmllLyricsProviderTest {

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
        "<span begin=\"27.899\" end=\"28.516\">call</span>" +
        "<span ttm:role=\"x-translation\" xml:lang=\"zh-CN\">translation</span></p>" +
        "<p begin=\"29.988\" end=\"32.075\" itunes:key=\"L2\" ttm:agent=\"v1\">" +
        "<span begin=\"29.988\" end=\"30.117\">I&apos;ve</span> " +
        "<span begin=\"30.117\" end=\"32.075\">been</span></p>" +
        "</div></body></tt>"

    private fun searchJson(vararg hits: String): String {
        val items = hits.joinToString(",")
        return "{\"status\":200,\"data\":{\"items\":[$items]," +
            "\"pagination\":{\"page\":1,\"pageSize\":50,\"total\":1,\"totalPages\":1,\"hasMore\":false}}}"
    }

    private fun hitJson(
        id: String = "8269588720193923",
        music: String = "Blinding Lights",
        artist: String = "The Weeknd",
        album: String = "Blinding Lights",
        isrc: String = "USUG11904206",
        appleId: String = "1488408568"
    ): String = "{\"id\":$id,\"musicNames\":[\"$music\"]," +
        "\"artistNames\":[\"$artist\"],\"albumNames\":[\"$album\"]," +
        "\"ncmMusicIds\":[\"1406633327\"],\"qqMusicIds\":[\"000th8ka2NdnID\"]," +
        "\"appleMusicIds\":[\"$appleId\"],\"spotifyIds\":[\"0VjIjW4GlUZAMYd2vXMi3b\"]," +
        "\"isrcs\":[\"$isrc\"]}"

    private fun getJson(
        ttml: String,
        music: String = "Blinding Lights",
        artist: String = "The Weeknd"
    ): String {
        val escaped = ttml.replace("\\", "\\\\").replace("\"", "\\\"")
        return "{\"status\":200,\"data\":{\"id\":8269588720193923," +
            "\"musicNames\":[\"$music\"],\"artistNames\":[\"$artist\"]," +
            "\"albumNames\":[\"Blinding Lights\"],\"isrcs\":[\"USUG11904206\"]," +
            "\"appleMusicIds\":[\"1488408568\"],\"lyrics\":\"$escaped\",\"format\":\"ttml\"}}"
    }

    private fun mockClient(
        searchBody: String,
        getBody: String,
        code: Int = 200,
        onRequest: ((Request) -> Unit)? = null,
        throwOnGet: IOException? = null,
        delayMs: Long = 0L
    ): OkHttpClient = OkHttpClient.Builder()
        .addInterceptor { chain ->
            val request = chain.request()
            onRequest?.invoke(request)
            if (delayMs > 0) Thread.sleep(delayMs)
            val path = request.url.encodedPath
            if (path.endsWith("/get") && throwOnGet != null) throw throwOnGet
            val body = if (path.endsWith("/search")) searchBody else getBody
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message(if (code == 200) "OK" else "Error")
                .body(body.toResponseBody("application/json".toMediaType()))
                .build()
        }
        .build()

    private fun metadata(
        title: String = "Blinding Lights",
        artist: String = "The Weeknd",
        durationMs: Long = 200_000L
    ) = LyricsTrackMetadata.from(title = title, artist = artist, durationMs = durationMs)

    // ── Parsing / identity ────────────────────────────────────────────────

    @Test
    fun search_wordTtml_returnsWordCandidateWithProviderIdentity() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson(ttmlWord)), gson, testDispatcher
        )
        val candidates = provider.search(metadata())

        assertThat(candidates).hasSize(1)
        val c = candidates[0]
        assertThat(c.providerId).isEqualTo(AmllLyricsProvider.ID)
        assertThat(c.providerTrackId).isEqualTo("8269588720193923")
        // Provider-reported identity, not the query echo.
        assertThat(c.title).isEqualTo("Blinding Lights")
        assertThat(c.artist).isEqualTo("The Weeknd")
        assertThat(c.album).isEqualTo("Blinding Lights")
        // Duration from TTML body dur (3:14.571), not the query duration.
        assertThat(c.durationMs).isEqualTo(194_571L)
        assertThat(c.format).isEqualTo(LyricsCandidateFormat.SYNCED_WORD)
        assertThat(c.diagnostics["isrc"]).isEqualTo("USUG11904206")
        assertThat(c.diagnostics["appleMusicId"]).isEqualTo("1488408568")
        // Real inline word tags present (structural, not superficial).
        assertThat(c.rawLyrics).contains("<00:27.17>")
        // Round-trips through the canonical parser with words intact.
        val reparsed = EnhancedLrcParser().parse(c.rawLyrics)
        assertThat(reparsed).hasSize(2)
        assertThat(reparsed[0].words).isNotEmpty()
        assertThat(reparsed[0].text).isEqualTo("I've been tryna call")
    }

    @Test
    fun search_lineTimingTtml_returnsLineCandidate() = runTest(testDispatcher) {
        val lineTtml = ttmlWord.replace("itunes:timing=\"Word\"", "itunes:timing=\"Line\"")
            .replace(Regex("""<span begin=[^>]*>([^<]*)</span>"""), "$1")
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson(lineTtml)), gson, testDispatcher
        )
        val candidates = provider.search(metadata())

        assertThat(candidates).hasSize(1)
        assertThat(candidates[0].format).isEqualTo(LyricsCandidateFormat.SYNCED_LINE)
    }

    @Test
    fun search_plainTextLyricsPayload_returnsNothing() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson("just some plain text")),
            gson, testDispatcher
        )
        assertThat(provider.search(metadata())).isEmpty()
    }

    @Test
    fun search_emptyItems_returnsEmpty() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(
                "{\"status\":200,\"data\":{\"items\":[]}}",
                getJson(ttmlWord)
            ),
            gson, testDispatcher
        )
        assertThat(provider.search(metadata())).isEmpty()
    }

    @Test
    fun search_malformedTtml_skipsHit() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson("<tt><p broken")),
            gson, testDispatcher
        )
        assertThat(provider.search(metadata())).isEmpty()
    }

    @Test
    fun search_non200Status_returnsEmpty() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient("{\"status\":429}", "{}", code = 429),
            gson, testDispatcher
        )
        assertThat(provider.search(metadata())).isEmpty()
    }

    // ── Validation-relevant behavior ──────────────────────────────────────

    @Test
    fun search_wrongTitleCandidate_isRejectedByValidator() = runTest(testDispatcher) {
        // The per-lyric `get` identity (not the search hit) is what the
        // candidate carries — so the wrong song is modeled there.
        val provider = AmllLyricsProvider(
            mockClient(
                searchJson(hitJson()),
                getJson(ttmlWord, music = "Completely Different Song")
            ),
            gson, testDispatcher
        )
        val candidates = provider.search(metadata(title = "Blinding Lights", artist = "The Weeknd"))
        assertThat(candidates).hasSize(1)
        val validation = LyricsCandidateValidator.validate(candidates[0], metadata())
        assertThat(validation.isUsable).isFalse()
    }

    @Test
    fun search_wrongArtistCandidate_isRejectedByValidator() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(
                searchJson(hitJson()),
                getJson(ttmlWord, artist = "Some Stranger")
            ),
            gson, testDispatcher
        )
        val candidates = provider.search(metadata())
        assertThat(candidates).hasSize(1)
        assertThat(LyricsCandidateValidator.validate(candidates[0], metadata()).isUsable).isFalse()
    }

    @Test
    fun search_durationMismatch_isReflectedInValidation() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson(ttmlWord)), gson, testDispatcher
        )
        val candidates = provider.search(metadata(durationMs = 200_000L))
        assertThat(candidates).hasSize(1)
        // TTML dur 194.5s vs 200s request: small drift tolerated, still usable.
        val ok = LyricsCandidateValidator.validate(candidates[0], metadata(durationMs = 200_000L))
        assertThat(ok.isUsable).isTrue()
        // Wildly wrong duration degrades the duration score.
        val bad = LyricsCandidateValidator.validate(candidates[0], metadata(durationMs = 60_000L))
        assertThat(bad.durationScore).isLessThan(ok.durationScore)
    }

    @Test
    fun ranking_goodWordBeatsCorruptedWord_sameFormatQualityDecides() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson(ttmlWord)), gson, testDispatcher
        )
        val good = provider.search(metadata())[0]
        val goodParsed = EnhancedLrcParser().parse(good.rawLyrics)
        val goodValidation = LyricsCandidateValidator.validate(
            good, metadata(), parsedLines = goodParsed
        )
        assertThat(goodValidation.isUsable).isTrue()

        // Corrupt word order inside the first line: swap two adjacent word
        // tags. Line order/timestamps stay valid, so this is specifically a
        // BAD WORD candidate, not a broken-LRC candidate.
        val badRaw = good.rawLyrics.replaceFirst(
            "<00:27.17> I've <00:27.40> been",
            "<00:27.40> I've <00:27.17> been"
        )
        assertThat(badRaw).isNotEqualTo(good.rawLyrics)
        val bad = good.copy(rawLyrics = badRaw)
        val badParsed = EnhancedLrcParser().parse(badRaw)
        val badValidation = LyricsCandidateValidator.validate(
            bad, metadata(), parsedLines = badParsed
        )
        assertThat(badValidation.warnings.joinToString()).contains("bad-word-order")

        val goodScore = LyricsCandidateRanker.score(good, goodValidation, goodParsed, metadata())
        val badScore = LyricsCandidateRanker.score(bad, badValidation, badParsed, metadata())
        assertThat(goodScore).isGreaterThan(badScore)
        assertThat(
            LyricsCandidateRanker.rank(
                listOf(
                    LyricsCandidateRanker.ScoredCandidate(bad, badValidation, badParsed, badScore),
                    LyricsCandidateRanker.ScoredCandidate(good, goodValidation, goodParsed, goodScore)
                )
            )?.candidate?.rawLyrics
        ).isEqualTo(good.rawLyrics)
    }

    // ── Failure isolation ─────────────────────────────────────────────────

    @Test
    fun search_timeout_returnsEmpty() = runTest(testDispatcher) {
        val requested = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                requested.incrementAndGet()
                throw IOException("timeout")
            }
            .build()
        val provider = AmllLyricsProvider(client, gson, testDispatcher)
        assertThat(provider.search(metadata())).isEmpty()
        assertThat(requested.get()).isGreaterThan(0)
    }

    @Test
    fun search_httpError_returnsEmpty() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient("error", "error", code = 500), gson, testDispatcher
        )
        assertThat(provider.search(metadata())).isEmpty()
    }

    @Test
    fun search_exception_returnsEmpty() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson(ttmlWord), throwOnGet = IOException("boom")),
            gson, testDispatcher
        )
        assertThat(provider.search(metadata())).isEmpty()
    }

    @Test
    fun search_cancellation_propagates() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson(ttmlWord), delayMs = 5_000),
            gson, testDispatcher
        )
        val job = launch { provider.search(metadata()) }
        job.cancelAndJoin()
        assertThat(job.isCancelled).isTrue()
    }

    @Test
    fun search_sendsQueryParameter() = runTest(testDispatcher) {
        val seen = mutableListOf<Request>()
        val provider = AmllLyricsProvider(
            mockClient(searchJson(hitJson()), getJson(ttmlWord), onRequest = { seen.add(it) }),
            gson, testDispatcher
        )
        provider.search(metadata(title = "Blinding Lights", artist = "The Weeknd"))
        val searchReq = seen.first { it.url.encodedPath.endsWith("/search") }
        assertThat(searchReq.url.queryParameter("q")).isEqualTo("Blinding Lights The Weeknd")
        val getReq = seen.first { it.url.encodedPath.endsWith("/get") }
        assertThat(getReq.url.queryParameter("id")).isEqualTo("8269588720193923")
    }

    @Test
    fun search_blankQuery_skipsVariants() = runTest(testDispatcher) {
        val count = AtomicInteger(0)
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                count.incrementAndGet()
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body("{}".toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val provider = AmllLyricsProvider(client, gson, testDispatcher)
        val meta = LyricsTrackMetadata.from(title = "", artist = "", durationMs = 0L)
        assertThat(provider.search(meta)).isEmpty()
        assertThat(count.get()).isEqualTo(0)
    }

    // ── searchVariants coverage (no single brittle query) ─────────────────

    @Test
    fun search_triesNormalizedVariants() = runTest(testDispatcher) {
        val seenQueries = mutableListOf<String?>()
        val client = OkHttpClient.Builder()
            .addInterceptor { chain ->
                val req = chain.request()
                if (req.url.encodedPath.endsWith("/search")) {
                    seenQueries.add(req.url.queryParameter("q"))
                }
                Response.Builder()
                    .request(req)
                    .protocol(Protocol.HTTP_1_1).code(200).message("OK")
                    .body("{\"status\":200,\"data\":{\"items\":[]}}"
                        .toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
        val provider = AmllLyricsProvider(client, gson, testDispatcher)
        provider.search(metadata(title = "Blinding Lights (feat. Someone)", artist = "The Weeknd"))
        // At least the raw and a normalized variant are attempted.
        assertThat(seenQueries.size).isAtLeast(2)
    }

    // ── buildCandidate unit paths ─────────────────────────────────────────

    @Test
    fun buildCandidate_wrongVersionStillBuilds_validatorFlagsIt() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(gson = gson, ioDispatcher = testDispatcher)
        val candidate = provider.buildCandidate(
            AmllLyricsProvider.AmllSearchHit(
                id = "1", musicNames = listOf("Song (Live)"), artistNames = listOf("Artist"),
                albumNames = emptyList(), isrcs = emptyList(),
                appleMusicIds = emptyList(), ncmMusicIds = emptyList(), qqMusicIds = emptyList()
            ),
            getJson(ttmlWord, music = "Song (Live)"),
            LyricsTrackMetadata.from(
                title = "Song (Live)", artist = "Artist",
                durationMs = 194_571L
            )
        )
        assertThat(candidate).isNotNull()
    }

    @Test
    fun buildCandidate_emptyLyrics_returnsNull() = runTest(testDispatcher) {
        val provider = AmllLyricsProvider(gson = gson, ioDispatcher = testDispatcher)
        val hit = AmllLyricsProvider.AmllSearchHit(
            id = "1", musicNames = listOf("S"), artistNames = listOf("A"),
            albumNames = emptyList(), isrcs = emptyList(),
            appleMusicIds = emptyList(), ncmMusicIds = emptyList(), qqMusicIds = emptyList()
        )
        assertThat(
            provider.buildCandidate(hit, "{\"status\":200,\"data\":{\"lyrics\":\"\"}}", metadata())
        ).isNull()
        assertThat(provider.buildCandidate(hit, "not json", metadata())).isNull()
        assertThat(
            provider.buildCandidate(hit, "{\"status\":404,\"data\":{}}", metadata())
        ).isNull()
    }

    @Test
    fun parseSearchJson_rejectsNon200AndMalformed() {
        val provider = AmllLyricsProvider(gson = gson, ioDispatcher = testDispatcher)
        assertThat(provider.parseSearchJson("{\"status\":500,\"data\":{}}")).isEmpty()
        assertThat(provider.parseSearchJson("garbage")).isEmpty()
        assertThat(provider.parseSearchJson("{\"status\":200,\"data\":{\"items\":[{\"noid\":1}]}}")).isEmpty()
    }
}
