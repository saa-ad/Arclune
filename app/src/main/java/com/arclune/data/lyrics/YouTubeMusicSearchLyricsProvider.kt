package com.arclune.data.lyrics

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Metadata-based search-to-lyrics provider using the YouTube Music (Innertube) WEB_REMIX client.
 *
 * Executes a 3-step waterfall:
 * 1. Search: POST https://music.youtube.com/youtubei/v1/search -> extracts videoId of the top result
 * 2. Next: POST https://music.youtube.com/youtubei/v1/next -> extracts browseId from lyricsEndpoint
 * 3. Browse: POST https://music.youtube.com/youtubei/v1/browse -> parses musicNext (synced) or musicDescriptionShelfRenderer (plain)
 */
@Singleton
open class YouTubeMusicSearchLyricsProvider @Inject constructor(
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

    internal var searchBaseUrl: String = DEFAULT_SEARCH_URL
    internal var nextBaseUrl: String = DEFAULT_NEXT_URL
    internal var browseBaseUrl: String = DEFAULT_BROWSE_URL

    companion object {
        const val ID = "ytm"
        const val DEFAULT_SEARCH_URL = "https://music.youtube.com/youtubei/v1/search"
        const val DEFAULT_NEXT_URL = "https://music.youtube.com/youtubei/v1/next"
        const val DEFAULT_BROWSE_URL = "https://music.youtube.com/youtubei/v1/browse"

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"
        private const val ORIGIN = "https://music.youtube.com"
        private const val REFERER = "https://music.youtube.com/"
        private const val CLIENT_NAME = "WEB_REMIX"
        private const val CLIENT_VERSION = "1.20230810.01.00"

        private val LRC_TIMESTAMP_REGEX = Regex("""\[(\d+):(\d{2})(?:\.(\d+))?\]""")
    }

    /**
     * Resolves lyrics using [ProviderTrack] metadata.
     */
    open suspend fun getLyrics(track: ProviderTrack): LyricsState =
        getLyrics(title = track.title, artist = track.artist)

    /**
     * Resolves lyrics using [title] and [artist] via the 3-step YouTube Music flow.
     */
    open suspend fun getLyrics(title: String, artist: String): LyricsState = withContext(ioDispatcher) {
        val trimmedTitle = title.trim()
        val trimmedArtist = artist.trim()
        if (trimmedTitle.isEmpty() && trimmedArtist.isEmpty()) {
            return@withContext LyricsState.Unavailable
        }

        try {
            // ── Step 1 (Search): Find top videoId ─────────────────────────────
            val query = if (trimmedArtist.isNotEmpty()) "$trimmedTitle $trimmedArtist" else trimmedTitle
            val videoId = searchTopVideoId(query) ?: return@withContext LyricsState.Unavailable

            // ── Step 2 (Next/Player): Extract browseId from lyricsEndpoint ────
            val browseId = fetchLyricsBrowseId(videoId) ?: return@withContext LyricsState.Unavailable

            // ── Step 3 (Browse): Parse lyrics from browse endpoint ────────────
            val lyricsResult = fetchLyricsFromBrowse(browseId)
            return@withContext lyricsResult
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            LyricsState.Unavailable
        }
    }

    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
        return try {
            val variants = metadata.searchVariants().take(1)
            for ((t, a) in variants) {
                val state = getLyrics(title = t, artist = a)
                // The YTM browse payload carries NO track identity (no title,
                // artist, or duration of the returned lyrics). The candidate
                // must NOT echo the query as its identity: that would make
                // validation compare the query against itself and accept a
                // wrong-song/desynchronized LRC trivially. Identity stays
                // blank (unverified) and duration unknown; the validator caps
                // such candidates so they lose to verified lyrics and serve
                // as fallback only. Confidence is unchanged so the pinned
                // YTM-before-OVH order among unverified fallbacks is kept.
                val candidates = state.toCandidates(
                    providerId = id,
                    title = "",
                    artist = "",
                    durationMs = 0L,
                    providerConfidence = 0.55f
                ).map { it.copy(diagnostics = it.diagnostics + ("identity" to "unverified")) }
                if (candidates.isNotEmpty()) return candidates
            }
            emptyList()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    // ── Step 1: Search Implementation ──────────────────────────────────────────

    private fun searchTopVideoId(query: String): String? {
        val requestBody = JsonObject().apply {
            add("context", createClientContext())
            addProperty("query", query)
        }
        val request = buildPostRequest(searchBaseUrl, requestBody)

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bodyString = response.body?.string() ?: return null
                val root = gson.fromJson(bodyString, JsonObject::class.java) ?: return null
                extractVideoIdFromSearch(root)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractVideoIdFromSearch(root: JsonElement): String? {
        if (root !is JsonObject) return null

        // 1. Structured traversal for tabs / sectionListRenderer / musicResponsiveListItemRenderer
        try {
            val contents = root.getAsJsonObject("contents") ?: root
            val tabs = contents.getAsJsonObject("tabbedSearchResultsRenderer")?.getAsJsonArray("tabs")
            val firstTab = tabs?.firstOrNull()?.asJsonObject
            val sections = firstTab?.getAsJsonObject("tabRenderer")
                ?.getAsJsonObject("content")
                ?.getAsJsonObject("sectionListRenderer")
                ?.getAsJsonArray("contents")
                ?: contents.getAsJsonObject("sectionListRenderer")?.getAsJsonArray("contents")

            if (sections != null) {
                for (section in sections) {
                    val secObj = section.asJsonObject
                    // Top card result
                    secObj.getAsJsonObject("musicCardShelfRenderer")?.let { card ->
                        findVideoIdInSubtree(card)?.let { return it }
                    }
                    // List of results
                    secObj.getAsJsonObject("musicShelfRenderer")?.getAsJsonArray("contents")?.let { items ->
                        for (item in items) {
                            findVideoIdInSubtree(item)?.let { return it }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            // Fall back to general recursive search
        }

        // 2. Fallback general recursive search for first non-blank videoId
        return findFirstVideoId(root)
    }

    private fun findVideoIdInSubtree(element: JsonElement): String? {
        if (element !is JsonObject) return null
        element.getAsJsonObject("playlistItemData")?.get("videoId")?.asString?.takeIf { it.isNotBlank() }
            ?.let { return it }
        element.getAsJsonObject("navigationEndpoint")?.getAsJsonObject("watchEndpoint")?.get("videoId")?.asString
            ?.takeIf { it.isNotBlank() }?.let { return it }
        element.getAsJsonObject("onTap")?.getAsJsonObject("watchEndpoint")?.get("videoId")?.asString
            ?.takeIf { it.isNotBlank() }?.let { return it }
        return findFirstVideoId(element)
    }

    private fun findFirstVideoId(element: JsonElement): String? {
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            if (obj.has("videoId")) {
                val vId = obj.get("videoId")?.takeIf { it.isJsonPrimitive }?.asString
                if (!vId.isNullOrBlank()) return vId
            }
            for ((_, child) in obj.entrySet()) {
                val found = findFirstVideoId(child)
                if (found != null) return found
            }
        } else if (element.isJsonArray) {
            for (child in element.asJsonArray) {
                val found = findFirstVideoId(child)
                if (found != null) return found
            }
        }
        return null
    }

    // ── Step 2: Next Implementation ────────────────────────────────────────────

    private fun fetchLyricsBrowseId(videoId: String): String? {
        val requestBody = JsonObject().apply {
            add("context", createClientContext())
            addProperty("videoId", videoId)
        }
        val request = buildPostRequest(nextBaseUrl, requestBody)

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val bodyString = response.body?.string() ?: return null
                val root = gson.fromJson(bodyString, JsonObject::class.java) ?: return null
                extractBrowseIdFromNext(root)
            }
        } catch (_: Exception) {
            null
        }
    }

    internal fun extractBrowseIdFromNext(root: JsonElement): String? {
        if (root !is JsonObject) return null

        // 1. Recursive check for lyricsEndpoint node explicitly
        val fromLyricsEndpoint = findInLyricsEndpoint(root)
        if (!fromLyricsEndpoint.isNullOrBlank()) return fromLyricsEndpoint

        // 2. Structured check for tabs with title "Lyrics"
        try {
            val contents = root.getAsJsonObject("contents")
                ?.getAsJsonObject("singleColumnMusicWatchNextResultsRenderer")
                ?.getAsJsonObject("tabbedRenderer")
                ?.getAsJsonObject("watchNextTabbedResultsRenderer")
            val tabs = contents?.getAsJsonArray("tabs")
            if (tabs != null) {
                for (tab in tabs) {
                    val tabRenderer = tab.asJsonObject.getAsJsonObject("tabRenderer") ?: continue
                    val title = tabRenderer.getAsJsonObject("title")?.getAsJsonArray("runs")?.firstOrNull()
                        ?.asJsonObject?.get("text")?.asString
                        ?: tabRenderer.get("title")?.asString
                    val endpoint = tabRenderer.getAsJsonObject("endpoint")
                    val browseId = endpoint?.getAsJsonObject("browseEndpoint")?.get("browseId")?.asString
                        ?: endpoint?.getAsJsonObject("lyricsEndpoint")?.get("browseId")?.asString
                    if (title?.equals("Lyrics", ignoreCase = true) == true && !browseId.isNullOrBlank()) {
                        return browseId
                    }
                    if (browseId?.startsWith("MPLY") == true) {
                        return browseId
                    }
                }
            }
        } catch (_: Exception) {}

        // 3. Fallback: find any browseId starting with "MPLY"
        return findMplyBrowseId(root)
    }

    private fun findInLyricsEndpoint(element: JsonElement): String? {
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            if (obj.has("lyricsEndpoint")) {
                val lep = obj.get("lyricsEndpoint")
                if (lep.isJsonObject) {
                    val lepObj = lep.asJsonObject
                    val bId = lepObj.get("browseId")?.takeIf { it.isJsonPrimitive }?.asString
                    if (!bId.isNullOrBlank()) return bId
                    val nestedBId = lepObj.getAsJsonObject("browseEndpoint")?.get("browseId")?.asString
                    if (!nestedBId.isNullOrBlank()) return nestedBId
                }
            }
            for ((_, child) in obj.entrySet()) {
                val found = findInLyricsEndpoint(child)
                if (found != null) return found
            }
        } else if (element.isJsonArray) {
            for (child in element.asJsonArray) {
                val found = findInLyricsEndpoint(child)
                if (found != null) return found
            }
        }
        return null
    }

    private fun findMplyBrowseId(element: JsonElement): String? {
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            if (obj.has("browseId")) {
                val bId = obj.get("browseId")?.takeIf { it.isJsonPrimitive }?.asString
                if (bId?.startsWith("MPLY") == true) return bId
            }
            for ((_, child) in obj.entrySet()) {
                val found = findMplyBrowseId(child)
                if (found != null) return found
            }
        } else if (element.isJsonArray) {
            for (child in element.asJsonArray) {
                val found = findMplyBrowseId(child)
                if (found != null) return found
            }
        }
        return null
    }

    // ── Step 3: Browse Implementation ──────────────────────────────────────────

    private fun fetchLyricsFromBrowse(browseId: String): LyricsState {
        val requestBody = JsonObject().apply {
            add("context", createClientContext())
            addProperty("browseId", browseId)
        }
        val request = buildPostRequest(browseBaseUrl, requestBody)

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return LyricsState.Unavailable
                val bodyString = response.body?.string() ?: return LyricsState.Unavailable
                val root = gson.fromJson(bodyString, JsonObject::class.java) ?: return LyricsState.Unavailable
                parseBrowseResponse(root)
            }
        } catch (_: Exception) {
            LyricsState.Unavailable
        }
    }

    internal fun parseBrowseResponse(root: JsonElement): LyricsState {
        if (root !is JsonObject) return LyricsState.Unavailable

        // 1. Check musicNext / timed lyrics first for synced lines
        val syncedFromMusicNext = extractSyncedFromMusicNext(root)
        if (syncedFromMusicNext != null && syncedFromMusicNext.lines.isNotEmpty()) {
            return syncedFromMusicNext
        }

        // 2. Check musicDescriptionShelfRenderer (could be plain or synced LRC)
        val fromShelf = extractFromDescriptionShelf(root)
        if (fromShelf != null) {
            return fromShelf
        }

        // 3. Fallback: check if root or any child has plain lyrics or LRC text
        val fallbackPlain = extractFallbackPlain(root)
        if (!fallbackPlain.isNullOrBlank()) {
            val lrcLines = parseLrcText(fallbackPlain)
            return if (lrcLines.isNotEmpty()) {
                LyricsState.Synced(lrcLines)
            } else {
                LyricsState.Plain(fallbackPlain)
            }
        }

        return LyricsState.Unavailable
    }

    private fun extractSyncedFromMusicNext(root: JsonObject): LyricsState.Synced? {
        val musicNext = findNode(root, "musicNext")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null

        val linesArray = musicNext.getAsJsonArray("lines")
            ?: musicNext.getAsJsonArray("lyrics")
            ?: musicNext.getAsJsonArray("timedLyrics")
            ?: musicNext.getAsJsonArray("items")

        if (linesArray != null && linesArray.size() > 0) {
            val syncedLines = mutableListOf<SyncedLine>()
            for (item in linesArray) {
                if (!item.isJsonObject) continue
                val itemObj = item.asJsonObject
                val text = itemObj.get("text")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: itemObj.get("line")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: itemObj.get("lineText")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: itemObj.get("words")?.takeIf { it.isJsonPrimitive }?.asString
                    ?: continue

                val timeMs = parseTimeMs(itemObj)
                if (timeMs != null) {
                    syncedLines.add(SyncedLine(timeMs, text.trim()))
                }
            }
            if (syncedLines.isNotEmpty()) {
                return LyricsState.Synced(syncedLines.sortedBy { it.timeMs })
            }
        }

        // Check for LRC string inside musicNext
        for ((_, value) in musicNext.entrySet()) {
            if (value.isJsonPrimitive && value.asJsonPrimitive.isString) {
                val text = value.asString
                val lrcLines = parseLrcText(text)
                if (lrcLines.isNotEmpty()) {
                    return LyricsState.Synced(lrcLines)
                }
            }
        }

        return null
    }

    private fun extractFromDescriptionShelf(root: JsonObject): LyricsState? {
        val shelf = findNode(root, "musicDescriptionShelfRenderer")?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return null

        val desc = shelf.getAsJsonObject("description")
        val text = if (desc != null) {
            val runs = desc.getAsJsonArray("runs")
            if (runs != null && runs.size() > 0) {
                runs.mapNotNull { it.asJsonObject.get("text")?.asString }.joinToString("")
            } else {
                desc.get("simpleText")?.asString ?: ""
            }
        } else {
            shelf.get("description")?.takeIf { it.isJsonPrimitive }?.asString ?: ""
        }

        val trimmed = text.replace("\r\n", "\n").trim()
        if (trimmed.isEmpty()) return null

        // Check if description has LRC timestamps
        val syncedLines = parseLrcText(trimmed)
        return if (syncedLines.isNotEmpty()) {
            LyricsState.Synced(syncedLines)
        } else {
            LyricsState.Plain(trimmed)
        }
    }

    private fun extractFallbackPlain(element: JsonElement): String? {
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            val directLyrics = obj.get("lyrics")?.takeIf { it.isJsonPrimitive }?.asString
            if (!directLyrics.isNullOrBlank()) return directLyrics.trim()

            val directPlain = obj.get("plainLyrics")?.takeIf { it.isJsonPrimitive }?.asString
            if (!directPlain.isNullOrBlank()) return directPlain.trim()
        }
        return null
    }

    private fun parseTimeMs(itemObj: JsonObject): Long? {
        val rawTime = itemObj.get("startTimeMs")
            ?: itemObj.get("startMs")
            ?: itemObj.get("timeMs")
            ?: itemObj.get("beginTime")
            ?: itemObj.get("beginTimeMs")

        if (rawTime == null) return null

        if (rawTime.isJsonPrimitive) {
            val prim = rawTime.asJsonPrimitive
            if (prim.isNumber) {
                return prim.asLong
            } else if (prim.isString) {
                val str = prim.asString.trim()
                str.toLongOrNull()?.let { return it }
                // Try parsing timestamp format like "00:15.30"
                val match = LRC_TIMESTAMP_REGEX.matchEntire("[$str]")
                if (match != null) {
                    val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                    val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                    val fractionStr = match.groupValues[3]
                    val fractionMs = when (fractionStr.length) {
                        0 -> 0L
                        1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
                        2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
                        3 -> fractionStr.toLongOrNull() ?: 0L
                        else -> fractionStr.take(3).toLongOrNull() ?: 0L
                    }
                    return (minutes * 60 + seconds) * 1000L + fractionMs
                }
            }
        }
        return null
    }

    private fun parseLrcText(lrc: String): List<SyncedLine> {
        val lines = mutableListOf<SyncedLine>()
        for (rawLine in lrc.lines()) {
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("[ti:") || line.startsWith("[ar:") || line.startsWith("[al:")) continue
            val matches = LRC_TIMESTAMP_REGEX.findAll(line).toList()
            if (matches.isEmpty()) continue
            val lyricText = LRC_TIMESTAMP_REGEX.replace(line, "").trim()
            for (match in matches) {
                val minutes = match.groupValues[1].toLongOrNull() ?: 0L
                val seconds = match.groupValues[2].toLongOrNull() ?: 0L
                val fractionStr = match.groupValues[3]
                val fractionMs = when (fractionStr.length) {
                    0 -> 0L
                    1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
                    2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
                    3 -> fractionStr.toLongOrNull() ?: 0L
                    else -> fractionStr.take(3).toLongOrNull() ?: 0L
                }
                val timeMs = (minutes * 60 + seconds) * 1000L + fractionMs
                lines.add(SyncedLine(timeMs, lyricText))
            }
        }
        return lines.sortedBy { it.timeMs }
    }

    private fun findNode(element: JsonElement, targetKey: String): JsonElement? {
        if (element.isJsonObject) {
            val obj = element.asJsonObject
            if (obj.has(targetKey)) {
                return obj.get(targetKey)
            }
            for ((_, child) in obj.entrySet()) {
                val found = findNode(child, targetKey)
                if (found != null) return found
            }
        } else if (element.isJsonArray) {
            for (child in element.asJsonArray) {
                val found = findNode(child, targetKey)
                if (found != null) return found
            }
        }
        return null
    }

    // ── Request Construction Helper ────────────────────────────────────────────

    private fun createClientContext(): JsonObject {
        val client = JsonObject().apply {
            addProperty("clientName", CLIENT_NAME)
            addProperty("clientVersion", CLIENT_VERSION)
            addProperty("hl", "en")
            addProperty("gl", "US")
        }
        return JsonObject().apply {
            add("client", client)
        }
    }

    private fun buildPostRequest(url: String, jsonBody: JsonObject): Request {
        val body = jsonBody.toString().toRequestBody(JSON_MEDIA_TYPE)
        return Request.Builder()
            .url(url)
            .post(body)
            .header("User-Agent", USER_AGENT)
            .header("Referer", REFERER)
            .header("Origin", ORIGIN)
            .header("X-YouTube-Client-Name", "67")
            .header("X-YouTube-Client-Version", CLIENT_VERSION)
            .header("Content-Type", "application/json")
            .build()
    }
}
