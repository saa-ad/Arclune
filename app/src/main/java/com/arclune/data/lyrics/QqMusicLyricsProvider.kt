package com.arclune.data.lyrics

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.search.StringSimilarity
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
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
 * QQ Music lyrics provider (native Android client calls only, no backend).
 *
 * Flow: search songmid via c.y.qq.com client_search_cp, then fetch Base64 LRC
 * via fcg_query_lyric_new.fcg and decode. Isolated: any failure -> emptyList.
 */
@Singleton
open class QqMusicLyricsProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : LyricsProvider {

    override val id: String = ID

    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .writeTimeout(4, TimeUnit.SECONDS)
        .build()

    constructor() : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build(),
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    constructor(gson: Gson, ioDispatcher: CoroutineDispatcher) : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(4, TimeUnit.SECONDS)
            .readTimeout(4, TimeUnit.SECONDS)
            .build(),
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    internal var searchBaseUrl: String = SEARCH_URL
    internal var lyricBaseUrl: String = LYRIC_URL

    companion object {
        const val ID = "qq"
        const val SEARCH_URL = "https://c.y.qq.com/soso/fcgi-bin/client_search_cp"
        const val LYRIC_URL = "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val REFERER = "https://y.qq.com/portal/player.html"
    }

    internal data class QqSongHit(
        val songmid: String,
        val songname: String,
        val singer: String,
        val album: String?,
        val durationMs: Long
    )

    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
        withContext(ioDispatcher) {
            try {
                val variants = metadata.searchVariants().take(2)
                for ((t, a) in variants) {
                    val query = if (a.isNotBlank()) "$t $a" else t
                    if (query.isBlank()) continue
                    val hits = searchSongs(query)
                    val ranked = hits.sortedByDescending {
                        StringSimilarity.similarity(
                            metadata.normalizedTitle.lowercase(),
                            LyricsTrackMetadata.normalizeText(it.songname).lowercase()
                        ) * 0.6 +
                            StringSimilarity.similarity(
                                metadata.normalizedArtist.lowercase(),
                                LyricsTrackMetadata.normalizeText(it.singer).lowercase()
                            ) * 0.4
                    }.take(2)
                    val out = mutableListOf<LyricsCandidate>()
                    for (hit in ranked) {
                        val raw = fetchLyric(hit.songmid) ?: continue
                        if (raw.isBlank()) continue
                        val fmt = if (raw.contains("[")) LyricsCandidateFormat.SYNCED_UNKNOWN
                        else LyricsCandidateFormat.PLAIN
                        out.add(
                            LyricsCandidate(
                                providerId = id,
                                providerTrackId = hit.songmid,
                                title = hit.songname,
                                artist = hit.singer,
                                album = hit.album,
                                durationMs = hit.durationMs,
                                rawLyrics = raw,
                                format = fmt,
                                sourceUrl = null,
                                providerConfidence = 0.6f
                            )
                        )
                    }
                    if (out.isNotEmpty()) return@withContext out
                }
                emptyList()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyList()
            }
        }

    private fun searchSongs(query: String): List<QqSongHit> {
        val url = searchBaseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("format", "json")
            ?.addQueryParameter("inCharset", "utf8")
            ?.addQueryParameter("outCharset", "utf-8")
            ?.addQueryParameter("w", query)
            ?.addQueryParameter("catZhida", "1")
            ?.addQueryParameter("p", "1")
            ?.addQueryParameter("n", "5")
            ?.build() ?: return emptyList()
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER)
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val body = resp.body?.string() ?: return emptyList()
                parseSearchJson(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    internal fun parseSearchJson(body: String): List<QqSongHit> {
        return try {
            val root = gson.fromJson(body, JsonObject::class.java) ?: return emptyList()
            val data = root.getAsJsonObject("data") ?: return emptyList()
            val song = data.getAsJsonObject("song") ?: return emptyList()
            val list = song.getAsJsonArray("list") ?: return emptyList()
            val out = mutableListOf<QqSongHit>()
            for (el in list) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val mid = o.get("songmid")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                if (mid.isEmpty()) continue
                val name = o.get("songname")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                var singer = ""
                try {
                    val singers = o.getAsJsonArray("singer")
                    if (singers != null && singers.size() > 0) {
                        singer = singers.mapNotNull {
                            it.asJsonObject?.get("name")?.takeIf { p -> p.isJsonPrimitive }?.asString
                        }.joinToString(", ").trim()
                    }
                } catch (_: Exception) {
                }
                val album = o.get("albumname")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                val intervalSec = try {
                    o.get("interval")?.asLong ?: 0L
                } catch (_: Exception) {
                    0L
                }
                out.add(QqSongHit(mid, name, singer, album, intervalSec * 1000L))
            }
            out
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchLyric(songmid: String): String? {
        val url = lyricBaseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("songmid", songmid)
            ?.addQueryParameter("format", "json")
            ?.addQueryParameter("nobase64", "1")
            ?.addQueryParameter("songtype", "0")
            ?.build() ?: return null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER)
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                extractLyric(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractLyric(body: String): String? {
        return try {
            // QQ sometimes wraps JSON in callback parentheses; strip defensively.
            val jsonText = body.trim().let {
                if (it.startsWith("(") && it.endsWith(")")) it.substring(1, it.length - 1) else it
            }.let {
                val s = it.indexOf('{')
                val e = it.lastIndexOf('}')
                if (s >= 0 && e > s) it.substring(s, e + 1) else it
            }
            val root = gson.fromJson(jsonText, JsonObject::class.java) ?: return null
            val encoded = root.get("lyric")?.takeIf { it.isJsonPrimitive }?.asString
            if (encoded.isNullOrBlank()) return null
            decodeBase64ToString(encoded)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun decodeBase64ToString(encoded: String): String? {
        return try {
            val bytes = java.util.Base64.getMimeDecoder().decode(encoded.trim())
            // QQ lyric payloads are plain UTF-8 LRC; reject gzip/binary magic.
            if (bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) return null
            val text = String(bytes, Charsets.UTF_8).trim()
            if (text.isEmpty()) return null
            // Heuristic: must look like lyrics (timestamps or multi-line text).
            if (!text.contains("[") && text.lines().size < 2) return null
            text
        } catch (_: Exception) {
            null
        }
    }
}
