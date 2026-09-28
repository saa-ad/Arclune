package com.arclune.data.lyrics

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.LyricWord
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.LyricsWord
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import retrofit2.HttpException
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native NetEase Cloud Music lyrics provider for synchronized LRC and YRC syllable fallback.
 * Strictly uses HTTPS to avoid Android 9+ cleartext HTTP blocking.
 *
 * Flow:
 * 1. Search: POST https://music.163.com/api/search/get/web?csrf_token=
 *    Form Body: s="${title} ${artist}", type="1", offset="0", limit="1"
 *    Extract id from result.songs[0].id
 * 2. Fetch LRC/YRC: GET https://music.163.com/api/song/lyric?id={id}&lv=1&kv=1&tv=-1&yv=1
 *    Extract syllable-level YRC string from yrc.lyric, klyric.lyric, or lrc.lyric
 * 3. Return: Synced lines (with word-level timings if available), otherwise Unavailable.
 */
@Singleton
open class NetEaseLyricsProvider @Inject constructor(
    okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    // Fast-fail client (capped at 4s timeout so waterfall does not hang UI)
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

    constructor(okHttpClient: OkHttpClient, gson: Gson) : this(
        okHttpClient = okHttpClient,
        gson = gson,
        ioDispatcher = Dispatchers.IO
    )

    internal var searchBaseUrl: String = DEFAULT_SEARCH_URL
    internal var lyricBaseUrl: String = DEFAULT_LYRIC_URL

    companion object {
        const val DEFAULT_SEARCH_URL = "https://music.163.com/api/search/get/web?csrf_token="
        const val FALLBACK_SEARCH_URL = "https://music.163.com/api/search/get"
        const val DEFAULT_LYRIC_URL = "https://music.163.com/api/song/lyric"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val REFERER = "https://music.163.com"
        private const val COOKIE = "appver=1.5.0.75771;"

        private val TIMESTAMP_REGEX = Regex("""\[(\d+):(\d{2})(?:\.(\d+))?\]""")
        private val WORD_TAG_REGEX = Regex("""<(\d+):(\d{2})(?:\.(\d+))?>""")
        private val METADATA_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*\]$""")
        private val OFFSET_TAG_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)

        // NetEase YRC syllable line format: [14250,3120] or [14250,3120](14250,500,0)word...
        private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)\](.*)$""")
        private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+)(?:,\d+)?\)([^\(\[\r\n]*)""")
    }

    /**
     * Resolves synchronized lyrics for [track] using title and artist metadata.
     */
    open suspend fun getLyrics(track: ProviderTrack): LyricsState =
        getLyrics(title = track.title, artist = track.artist)

    /**
     * Resolves synchronized lyrics for [title] and [artist] via the 2-step NetEase API flow.
     */
    open suspend fun getLyrics(title: String, artist: String): LyricsState = withContext(ioDispatcher) {
        val trimmedTitle = title.trim()
        val trimmedArtist = artist.trim()
        if (trimmedTitle.isEmpty() && trimmedArtist.isEmpty()) {
            return@withContext LyricsState.Unavailable
        }

        try {
            // Step 1 (Search): Find NetEase song id
            val query = if (trimmedArtist.isNotEmpty() && trimmedTitle.isNotEmpty()) {
                "$trimmedTitle $trimmedArtist"
            } else {
                trimmedTitle.ifEmpty { trimmedArtist }
            }

            val songId = searchSongId(query) ?: return@withContext LyricsState.Unavailable

            // Step 2 (Fetch LRC/YRC): Retrieve raw lyric string
            val lrcContent = fetchLrcContent(songId) ?: return@withContext LyricsState.Unavailable

            // Step 3: Parse and validate timestamps
            val syncedLines = parseLrc(lrcContent)
            if (syncedLines.isNotEmpty()) {
                LyricsState.Synced(syncedLines)
            } else {
                LyricsState.Unavailable
            }
        } catch (_: IOException) {
            LyricsState.Unavailable
        } catch (_: HttpException) {
            LyricsState.Unavailable
        } catch (_: Exception) {
            LyricsState.Unavailable
        }
    }

    private fun searchSongId(query: String): Long? {
        val formBody = FormBody.Builder()
            .add("s", query)
            .add("type", "1")
            .add("offset", "0")
            .add("limit", "1")
            .build()

        val request = Request.Builder()
            .url(searchBaseUrl)
            .post(formBody)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER)
            .header("Cookie", COOKIE)
            .build()

        val primaryResult = try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bodyString = response.body?.string() ?: return null
                val root = gson.fromJson(bodyString, JsonObject::class.java) ?: return null
                extractSongId(root)
            }
        } catch (_: IOException) {
            null
        } catch (_: HttpException) {
            null
        } catch (_: Exception) {
            null
        }

        if (primaryResult != null) return primaryResult

        // If primary URL didn't return song ID (e.g. encrypted result string abroad), query fallback
        if (searchBaseUrl != FALLBACK_SEARCH_URL) {
            val fallbackRequest = Request.Builder()
                .url(FALLBACK_SEARCH_URL)
                .post(formBody)
                .header("User-Agent", USER_AGENT)
                .header("Referer", REFERER)
                .header("Cookie", COOKIE)
                .build()

            return try {
                client.newCall(fallbackRequest).execute().use { response ->
                    if (!response.isSuccessful) return null
                    val bodyString = response.body?.string() ?: return null
                    val root = gson.fromJson(bodyString, JsonObject::class.java) ?: return null
                    extractSongId(root)
                }
            } catch (_: Exception) {
                null
            }
        }

        return null
    }

    internal fun extractSongId(root: JsonObject): Long? {
        val result = root.getAsJsonObject("result") ?: return null
        val songs = result.getAsJsonArray("songs") ?: return null
        if (songs.size() == 0) return null
        val firstSong = songs[0].asJsonObject ?: return null
        val idElem = firstSong.get("id") ?: return null
        return if (idElem.isJsonPrimitive) {
            idElem.asLong
        } else {
            null
        }
    }

    private fun fetchLrcContent(songId: Long): String? {
        val url = lyricBaseUrl.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("id", songId.toString())
            ?.addQueryParameter("lv", "1")
            ?.addQueryParameter("kv", "1")
            ?.addQueryParameter("tv", "-1")
            ?.addQueryParameter("yv", "1")
            ?.build() ?: return null

        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER)
            .header("Cookie", COOKIE)
            .get()
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bodyString = response.body?.string() ?: return null
                val root = gson.fromJson(bodyString, JsonObject::class.java) ?: return null
                extractLrc(root)
            }
        } catch (_: IOException) {
            null
        } catch (_: HttpException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractLrc(root: JsonObject): String? {
        val yrc = root.getAsJsonObject("yrc")?.get("lyric")
        if (yrc != null && yrc.isJsonPrimitive && yrc.asJsonPrimitive.isString) {
            val yrcStr = yrc.asString
            if (yrcStr.isNotBlank()) return yrcStr
        }

        val klyric = root.getAsJsonObject("klyric")?.get("lyric")
        if (klyric != null && klyric.isJsonPrimitive && klyric.asJsonPrimitive.isString) {
            val klyricStr = klyric.asString
            if (klyricStr.isNotBlank()) return klyricStr
        }

        val lrc = root.getAsJsonObject("lrc")?.get("lyric")
        if (lrc != null && lrc.isJsonPrimitive && lrc.asJsonPrimitive.isString) {
            val lrcStr = lrc.asString
            if (lrcStr.isNotBlank()) return lrcStr
        }

        return null
    }

    /**
     * Parses raw LRC/YRC content into a sorted list of [SyncedLine]s.
     * Supports:
     * - YRC syllable lines: [14250,3120](14250,500,0)Hello (14750,800,0)world
     * - Enhanced LRC syllable lines: [00:15.30] <00:15.30> Hello <00:15.80> there
     * - Standard LRC timestamp lines: [00:15.30] Hello there
     * - Multi-timestamp lines: [00:15.30][00:25.30] Hello there
     * - Global offset tags: [offset:+/-ms]
     */
    fun parseLrc(lrcContent: String?): List<SyncedLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()

        var globalOffsetMs = 0L
        OFFSET_TAG_REGEX.findAll(lrcContent).forEach { match ->
            match.groupValues[1].toLongOrNull()?.let { globalOffsetMs = it }
        }

        val parsedLines = mutableListOf<SyncedLine>()
        val lines = lrcContent.lineSequence()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (OFFSET_TAG_REGEX.containsMatchIn(line)) continue
            if (METADATA_TAG_REGEX.matches(line)) continue

            // 1. Check for YRC format line: [lineStartMs,lineDurationMs]...
            val yrcMatch = YRC_LINE_REGEX.matchEntire(line)
            if (yrcMatch != null) {
                val lineStartMs = (yrcMatch.groupValues[1].toLongOrNull() ?: continue) + globalOffsetMs
                val lineBody = yrcMatch.groupValues[3].trim()
                if (lineBody.isEmpty()) continue

                val wordMatches = YRC_WORD_REGEX.findAll(lineBody).toList()
                if (wordMatches.isNotEmpty()) {
                    val words = mutableListOf<LyricsWord>()
                    val textBuilder = StringBuilder()

                    for (wMatch in wordMatches) {
                        val wStart = (wMatch.groupValues[1].toLongOrNull() ?: continue) + globalOffsetMs
                        val wDuration = wMatch.groupValues[2].toLongOrNull() ?: 0L
                        val rawWord = wMatch.groupValues[3]
                        val cleanWord = rawWord.trim()

                        if (cleanWord.isNotEmpty()) {
                            words.add(LyricWord(text = cleanWord, startOffsetMs = maxOf(0L, wStart), durationMs = maxOf(0L, wDuration)))
                            if (textBuilder.isNotEmpty()) textBuilder.append(" ")
                            textBuilder.append(cleanWord)
                        }
                    }

                    val fullText = textBuilder.toString().ifEmpty { lineBody.replace(YRC_WORD_REGEX, "").trim() }
                    if (fullText.isNotEmpty()) {
                        parsedLines.add(SyncedLine(timeMs = maxOf(0L, lineStartMs), text = fullText, words = words))
                    }
                } else {
                    // YRC line without word tags
                    val cleanText = lineBody.trim()
                    if (cleanText.isNotEmpty()) {
                        parsedLines.add(SyncedLine(timeMs = maxOf(0L, lineStartMs), text = cleanText, words = emptyList()))
                    }
                }
                continue
            }

            // 2. Check for Standard / Enhanced LRC: [mm:ss.xx]
            val timestampMatches = TIMESTAMP_REGEX.findAll(line).toList()
            if (timestampMatches.isEmpty()) continue

            val remainder = line.replace(TIMESTAMP_REGEX, "").trim()
            if (remainder.isEmpty()) continue

            // Parse words if enhanced LRC tags (<mm:ss.xx>) exist
            val (cleanText, words) = parseEnhancedWords(remainder, globalOffsetMs)
            if (cleanText.isEmpty()) continue

            for (match in timestampMatches) {
                val timeMs = parseTimestampToMs(match, globalOffsetMs) ?: continue
                parsedLines.add(SyncedLine(timeMs = timeMs, text = cleanText, words = words))
            }
        }

        return parsedLines.sortedBy { it.timeMs }
    }

    private fun parseEnhancedWords(content: String, globalOffsetMs: Long): Pair<String, List<LyricsWord>> {
        val matches = WORD_TAG_REGEX.findAll(content).toList()
        if (matches.isEmpty()) {
            val text = content.replace(Regex("""\s+"""), " ").trim()
            return Pair(text, emptyList())
        }

        val cleanText = content.replace(WORD_TAG_REGEX, "").replace(Regex("""\s+"""), " ").trim()
        val words = mutableListOf<LyricsWord>()

        for (i in matches.indices) {
            val currentMatch = matches[i]
            val nextMatch = matches.getOrNull(i + 1)
            val segmentEnd = nextMatch?.range?.first ?: content.length
            val segmentText = content.substring(currentMatch.range.last + 1, segmentEnd)
            val wordText = segmentText.trim()

            if (wordText.isNotEmpty()) {
                val startMs = parseTimestampToMs(currentMatch, globalOffsetMs) ?: continue
                val endMs = if (nextMatch != null) {
                    parseTimestampToMs(nextMatch, globalOffsetMs) ?: (startMs + 300L)
                } else {
                    startMs + 300L
                }
                words.add(LyricWord(text = wordText, startOffsetMs = startMs, durationMs = maxOf(0L, endMs - startMs)))
            }
        }

        return Pair(cleanText, words)
    }

    private fun parseTimestampToMs(match: MatchResult, globalOffsetMs: Long): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        val fractionStr = match.groups[3]?.value
        val fractionMs = parseFractionToMs(fractionStr)

        val totalMs = minutes * 60_000L + seconds * 1_000L + fractionMs + globalOffsetMs
        return totalMs.coerceAtLeast(0L)
    }

    private fun parseFractionToMs(fractionStr: String?): Long {
        if (fractionStr.isNullOrEmpty()) return 0L
        return when (fractionStr.length) {
            1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
            3 -> fractionStr.toLongOrNull() ?: 0L
            else -> fractionStr.take(3).toLongOrNull() ?: 0L
        }
    }
}
