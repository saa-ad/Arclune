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
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * KuGou lyrics provider (native Android client calls only, no backend).
 *
 * Flow: search hash via mobilecdn search/song, then fetch LRC via m.kugou
 * krc.php (cmd=100) and Base64-decode. KRC/compressed payloads that cannot be
 * decoded deterministically are skipped. Isolated: failure -> emptyList.
 */
@Singleton
open class KuGouLyricsProvider @Inject constructor(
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
    internal var krcBaseUrl: String = KRC_URL

    companion object {
        const val ID = "kugou"
        const val SEARCH_URL = "http://mobilecdn.kugou.com/api/v3/search/song"
        const val KRC_URL = "http://m.kugou.com/app/i/krc.php"
        private const val USER_AGENT = "Arclune/1.0"
    }

    internal data class KgSongHit(
        val hash: String,
        val songname: String,
        val singername: String,
        val albumName: String?,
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
                                LyricsTrackMetadata.normalizeText(it.singername).lowercase()
                            ) * 0.4
                    }.take(2)
                    val out = mutableListOf<LyricsCandidate>()
                    for (hit in ranked) {
                        val raw = fetchKrc(hit.hash, metadata.durationMs) ?: continue
                        if (raw.isBlank()) continue
                        val fmt = if (raw.contains("[")) LyricsCandidateFormat.SYNCED_UNKNOWN
                        else LyricsCandidateFormat.PLAIN
                        out.add(
                            LyricsCandidate(
                                providerId = id,
                                providerTrackId = hit.hash,
                                title = hit.songname,
                                artist = hit.singername,
                                album = hit.albumName,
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

    private fun searchSongs(query: String): List<KgSongHit> {
        val encoded = try {
            URLEncoder.encode(query, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            return emptyList()
        }
        val urlStr = "$searchBaseUrl?format=json&keyword=$encoded&page=1&pagesize=5&showtype=1"
        val request = Request.Builder()
            .url(urlStr)
            .header("User-Agent", USER_AGENT)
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

    internal fun parseSearchJson(body: String): List<KgSongHit> {
        return try {
            val root = gson.fromJson(body, JsonObject::class.java) ?: return emptyList()
            val data = root.getAsJsonObject("data") ?: return emptyList()
            val info = data.getAsJsonArray("info") ?: return emptyList()
            val out = mutableListOf<KgSongHit>()
            for (el in info) {
                if (!el.isJsonObject) continue
                val o = el.asJsonObject
                val hash = o.get("hash")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                if (hash.isEmpty()) continue
                val songname = o.get("songname")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                val singer = o.get("singername")?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                val album = o.get("album_name")?.takeIf { it.isJsonPrimitive }?.asString?.trim()
                val durSec = try {
                    o.get("duration")?.asLong ?: 0L
                } catch (_: Exception) {
                    0L
                }
                out.add(KgSongHit(hash, songname, singer, album, durSec * 1000L))
            }
            out
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun fetchKrc(hash: String, durationMs: Long): String? {
        val timelength = if (durationMs > 0L) durationMs else 0L
        val url = krcBaseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("cmd", "100")
            ?.addQueryParameter("hash", hash)
            ?.addQueryParameter("timelength", timelength.toString())
            ?.addQueryParameter("d", "0.123")
            ?.build() ?: return null
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()
        return try {
            client.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                extractKrc(body)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractKrc(body: String): String? {
        return try {
            val root = gson.fromJson(body.trim(), JsonObject::class.java) ?: return null
            val content = root.get("content")?.takeIf { it.isJsonPrimitive }?.asString
            if (content.isNullOrBlank()) return null
            decodeContentToLrc(content)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    internal fun decodeContentToLrc(content: String): String? {
        return try {
            val bytes = java.util.Base64.getMimeDecoder().decode(content.trim())
            if (bytes.isEmpty() || bytes.size > 500_000) return null
            // Reject KRC-encrypted/compressed payloads (non-UTF8 binary).
            val text = String(bytes, Charsets.UTF_8)
            if (text.isEmpty() || text.contains("\uFFFD")) return null
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return null
            // Must look like lyrics: timestamps or several text lines.
            if (!trimmed.contains("[") && trimmed.lines().filter { it.isNotBlank() }.size < 2) return null
            // KRC word-tag payloads like [123,456]<...> are not safely decodable -> skip.
            if (trimmed.contains("<") && !trimmed.contains("<00:") && !trimmed.contains("<01:")) {
                // Still accept if standard LRC timestamps exist.
                if (!Regex("""\[\d+:\d{2}""").containsMatchIn(trimmed)) return null
            }
            trimmed
        } catch (_: Exception) {
            null
        }
    }
}
