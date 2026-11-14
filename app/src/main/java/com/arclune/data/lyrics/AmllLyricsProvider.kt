package com.arclune.data.lyrics

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * AMLL TTML lyrics provider: Apple-Music-ecosystem syllable/word
 * synchronization via the open AMLL TTML database API.
 *
 * Interface (third-party community database, same category as LRCLIB —
 * documented public HTTPS API, no authentication, CC0 lyric content):
 * - Search: GET https://api.amll.dev/v1/lyrics/search?musicName={t}&artistName={a}
 *   -> `{ status, data: { items: [{ id, musicNames[], artistNames[],
 *   albumNames[], ncmMusicIds[], qqMusicIds[], appleMusicIds[],
 *   spotifyIds[], isrcs[] }] } }`
 * - Fetch: GET https://api.amll.dev/v1/lyrics/get?id={id}
 *   -> `{ status, data: { ..., lyrics: "<tt ...itunes:timing=\"Word\">..." } }`
 *
 * The TTML payload carries genuine word/syllable `<span begin end>` timing.
 * It is converted to Enhanced LRC via [TtmlLyricsParser] +
 * [EnhancedLrcSerializer] at the provider boundary, so the candidate
 * pipeline (validator, ranker, cache, LyricsState, UI) works unchanged and
 * word timestamps are never flattened. A WORD claim additionally requires
 * the serialized Enhanced LRC to re-parse with real inline word tags;
 * otherwise the hit downgrades to LINE or is skipped.
 *
 * Storefront/country: none — the database is global and deterministic.
 * Isolated: any miss, malformed TTML, HTTP error, or timeout becomes an
 * empty candidate list at this boundary. Cancellation propagates.
 */
@Singleton
open class AmllLyricsProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    private val ttmlParser: TtmlLyricsParser = TtmlLyricsParser()
) : LyricsProvider {

    override val id: String = ID

    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    // Secondary test constructors
    constructor() : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build(),
        gson = Gson(),
        ioDispatcher = Dispatchers.IO,
        ttmlParser = TtmlLyricsParser()
    )

    constructor(gson: Gson, ioDispatcher: CoroutineDispatcher) : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build(),
        gson = gson,
        ioDispatcher = ioDispatcher,
        ttmlParser = TtmlLyricsParser()
    )

    constructor(okHttpClient: OkHttpClient, gson: Gson) : this(
        okHttpClient = okHttpClient,
        gson = gson,
        ioDispatcher = Dispatchers.IO,
        ttmlParser = TtmlLyricsParser()
    )

    internal var baseUrl: String = BASE_URL

    companion object {
        const val ID = "amll"
        const val BASE_URL = "https://api.amll.dev"
        private const val USER_AGENT = "Arclune/1.0"

        /**
         * Ground truth for word-level synchronization: an actual inline word
         * timestamp tag (`<mm:ss.xx>`), mirroring the LRCLIB provider rule.
         */
        private val WORD_TAG_REGEX = Regex("""<\d+:\d{2}(?:\.\d+)?>""")
    }

    internal data class AmllSearchHit(
        val id: String,
        val musicNames: List<String>,
        val artistNames: List<String>,
        val albumNames: List<String>,
        val isrcs: List<String>,
        val appleMusicIds: List<String>,
        val ncmMusicIds: List<String>,
        val qqMusicIds: List<String>
    )

    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
        withContext(ioDispatcher) {
            try {
                val variants = metadata.searchVariants().take(2)
                for ((t, a) in variants) {
                    if (t.isBlank() || a.isBlank()) continue
                    val hits = searchHits(t, a)
                    val out = mutableListOf<LyricsCandidate>()
                    for (hit in hits.take(2)) {
                        val candidate = fetchCandidate(hit, metadata) ?: continue
                        out.add(candidate)
                    }
                    if (out.isNotEmpty()) return@withContext out
                }
                emptyList()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun searchHits(title: String, artist: String): List<AmllSearchHit> {
        val query = "$title $artist".trim()
        val url = baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegment("v1")
            ?.addPathSegment("lyrics")
            ?.addPathSegment("search")
            ?.addQueryParameter("q", query)
            ?.build() ?: return emptyList()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                parseSearchJson(body)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseSearchJson(body: String): List<AmllSearchHit> {
        return try {
            val root = gson.fromJson(body, JsonObject::class.java) ?: return emptyList()
            if (root.get("status")?.takeIf { it.isJsonPrimitive }?.asInt != 200) return emptyList()
            val data = root.getAsJsonObject("data") ?: return emptyList()
            val items = data.getAsJsonArray("items") ?: return emptyList()
            val out = mutableListOf<AmllSearchHit>()
            for (el in items) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val id = o.get("id")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                if (id.isEmpty()) continue
                out.add(
                    AmllSearchHit(
                        id = id,
                        musicNames = stringList(o, "musicNames"),
                        artistNames = stringList(o, "artistNames"),
                        albumNames = stringList(o, "albumNames"),
                        isrcs = stringList(o, "isrcs"),
                        appleMusicIds = stringList(o, "appleMusicIds"),
                        ncmMusicIds = stringList(o, "ncmMusicIds"),
                        qqMusicIds = stringList(o, "qqMusicIds")
                    )
                )
            }
            out
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun stringList(o: JsonObject, key: String): List<String> {
        return try {
            val arr = o.getAsJsonArray(key) ?: return emptyList()
            arr.mapNotNull {
                it.takeIf { p -> p.isJsonPrimitive }?.asString?.trim()?.takeIf { s -> s.isNotEmpty() }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchCandidate(hit: AmllSearchHit, metadata: LyricsTrackMetadata): LyricsCandidate? {
        val url = baseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addPathSegment("v1")
            ?.addPathSegment("lyrics")
            ?.addPathSegment("get")
            ?.addQueryParameter("id", hit.id)
            ?.build() ?: return null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                buildCandidate(hit, body, metadata)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun buildCandidate(
        hit: AmllSearchHit,
        getResponseBody: String,
        metadata: LyricsTrackMetadata
    ): LyricsCandidate? {
        return try {
            val root = gson.fromJson(getResponseBody, JsonObject::class.java) ?: return null
            if (root.get("status")?.takeIf { it.isJsonPrimitive }?.asInt != 200) return null
            val data = root.getAsJsonObject("data") ?: return null
            val ttml = data.get("lyrics")?.takeIf { it.isJsonPrimitive }?.asString
            if (ttml.isNullOrBlank()) return null

            val parsed = ttmlParser.parse(ttml)
            if (parsed.lines.isEmpty()) return null

            // Provider-reported identity (never the query) so validation can
            // reject wrong-song responses. Per-lyric `get` payload wins over
            // the search hit when both carry identity.
            val title = firstString(data, "musicNames", hit.musicNames).orEmpty()
            val artistList = stringList(data, "artistNames").ifEmpty { hit.artistNames }
            val artist = artistList.joinToString(", ").trim()
            val album = firstString(data, "albumNames", hit.albumNames)
            val isrc = firstString(data, "isrcs", hit.isrcs)
            val appleId = firstString(data, "appleMusicIds", hit.appleMusicIds)
            val durationMs = parsed.durationMs.takeIf { it > 0 } ?: metadata.durationMs

            // Serialize to canonical Enhanced LRC so the whole downstream
            // pipeline (validator -> ranker -> Room -> LyricsState -> UI)
            // operates unchanged with word timings intact.
            val enhancedLrc = EnhancedLrcSerializer.serialize(parsed.lines)
            if (enhancedLrc.isBlank()) return null

            // WORD claim requires BOTH the TTML-declared Word timing mode AND
            // actually re-parsable inline word tags in the serialized form.
            // Ordinary line timing stays SYNCED_LINE; anything unparsable is
            // skipped (downgrade/reject, never a sync bonus).
            val reparsed = try {
                EnhancedLrcParser().parse(enhancedLrc)
            } catch (_: Exception) {
                emptyList()
            }
            if (reparsed.isEmpty()) return null
            val hasWordTags = WORD_TAG_REGEX.containsMatchIn(enhancedLrc)
            val hasWordTimings = reparsed.any { it.words.isNotEmpty() }
            val isWordSynced = parsed.timingMode == TtmlLyricsParser.TimingMode.WORD &&
                hasWordTags && hasWordTimings
            val format = if (isWordSynced) LyricsCandidateFormat.SYNCED_WORD
            else LyricsCandidateFormat.SYNCED_LINE

            LyricsCandidate(
                providerId = id,
                providerTrackId = hit.id,
                title = title,
                artist = artist,
                album = album,
                durationMs = durationMs,
                rawLyrics = enhancedLrc,
                format = format,
                sourceUrl = null,
                providerConfidence = if (isWordSynced) 0.8f else 0.65f,
                diagnostics = buildMap {
                    isrc?.let { put("isrc", it) }
                    appleId?.let { put("appleMusicId", it) }
                    firstString(data, "ncmMusicIds", hit.ncmMusicIds)?.let { put("ncmMusicId", it) }
                    firstString(data, "qqMusicIds", hit.qqMusicIds)?.let { put("qqMusicId", it) }
                    put("ttmlTiming", parsed.timingMode.name)
                    put("ttmlLines", parsed.lines.size.toString())
                }
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun firstString(data: JsonObject, key: String, fallback: List<String>): String? {
        return try {
            stringList(data, key).firstOrNull() ?: fallback.firstOrNull()
        } catch (_: Exception) {
            fallback.firstOrNull()
        }
    }
}
