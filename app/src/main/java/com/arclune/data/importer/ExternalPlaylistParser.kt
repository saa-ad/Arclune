package com.arclune.data.importer

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.importer.ImportSourceType
import com.arclune.domain.importer.ImportedPlaylistDraft
import com.arclune.domain.importer.ImportedTrackInput
import com.arclune.domain.importer.PlaylistImportParseResult
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.IOException
import java.net.URI
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Parses public Spotify playlist links, public Apple Music playlist links, and
 * user-provided tracklists / M3U text using standard public HTML metadata.
 *
 * Does NOT perform authentication bypass, token spoofing, DRM circumvention,
 * or private-library scraping. Restricted/private playlists fail honestly and
 * recommend using the Tracklist paste mode.
 */
@Singleton
class ExternalPlaylistParser internal constructor(
    private val okHttpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) {
    @Inject
    constructor(
        okHttpClient: OkHttpClient,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ) : this(okHttpClient, ioDispatcher, Unit)

    constructor(okHttpClient: OkHttpClient) : this(okHttpClient, Dispatchers.IO, Unit)

    suspend fun fetchAndParse(
        rawInput: String,
        preferredTitle: String? = null
    ): PlaylistImportParseResult {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) {
            return PlaylistImportParseResult.InvalidInput("Paste a public Spotify or Apple Music playlist URL, or a tracklist.")
        }

        val spotifyUriId = extractSpotifyPlaylistIdFromUri(trimmed)
        if (spotifyUriId != null) {
            return fetchSpotifyPublicPlaylist("https://open.spotify.com/playlist/$spotifyUriId", preferredTitle)
        }

        val isUrl = trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)

        if (!isUrl) {
            return parseTracklistText(trimmed, preferredTitle?.trim()?.takeIf { it.isNotBlank() } ?: "Imported Playlist")
        }

        val source = detectUrlSource(trimmed)
            ?: return PlaylistImportParseResult.InvalidInput(
                "Unsupported link. Paste a public open.spotify.com/playlist/... or music.apple.com/.../playlist/... URL, or paste your tracklist directly."
            )

        return when (source) {
            ImportSourceType.SPOTIFY -> fetchSpotifyPublicPlaylist(trimmed, preferredTitle)
            ImportSourceType.APPLE_MUSIC -> fetchAppleMusicPublicPlaylist(trimmed, preferredTitle)
            ImportSourceType.TRACKLIST_TEXT -> parseTracklistText(trimmed, preferredTitle ?: "Imported Playlist")
        }
    }

    private suspend fun fetchSpotifyPublicPlaylist(
        rawUrl: String,
        preferredTitle: String?
    ): PlaylistImportParseResult {
        val playlistId = extractSpotifyPlaylistId(rawUrl)
            ?: return PlaylistImportParseResult.InvalidInput("Invalid Spotify playlist link.")

        val embedUrl = "https://open.spotify.com/embed/playlist/$playlistId"
        val html = try {
            fetchHtml(embedUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpStatusException) {
            return when (e.code) {
                401, 403, 404 -> PlaylistImportParseResult.UnsupportedOrRestricted(
                    "This Spotify playlist is private, removed, or unavailable publicly. Export or paste the tracklist instead.",
                    ImportSourceType.SPOTIFY
                )
                429 -> PlaylistImportParseResult.NetworkError(
                    "Spotify is rate-limiting requests right now. Wait a moment and retry, or paste the tracklist."
                )
                else -> PlaylistImportParseResult.NetworkError(
                    "Couldn't load playlist from Spotify (HTTP ${e.code})."
                )
            }
        } catch (_: IOException) {
            return PlaylistImportParseResult.NetworkError(
                "Network error while loading Spotify playlist. Check your connection and try again."
            )
        }

        val parsed = parseSpotifyEmbedHtml(html, rawUrl)
        return if (parsed is PlaylistImportParseResult.Success && !preferredTitle.isNullOrBlank()) {
            parsed.copy(draft = parsed.draft.copy(title = preferredTitle.trim()))
        } else {
            parsed
        }
    }

    private suspend fun fetchAppleMusicPublicPlaylist(
        rawUrl: String,
        preferredTitle: String?
    ): PlaylistImportParseResult {
        if (!isValidAppleMusicPlaylistUrl(rawUrl)) {
            return PlaylistImportParseResult.InvalidInput("Invalid Apple Music playlist link.")
        }

        val html = try {
            fetchHtml(rawUrl)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpStatusException) {
            return when (e.code) {
                401, 403, 404 -> PlaylistImportParseResult.UnsupportedOrRestricted(
                    "This Apple Music playlist is private, region-restricted, or unavailable publicly. Paste the tracklist instead.",
                    ImportSourceType.APPLE_MUSIC
                )
                429 -> PlaylistImportParseResult.NetworkError(
                    "Apple Music is rate-limiting requests right now. Wait a moment and retry, or paste the tracklist."
                )
                else -> PlaylistImportParseResult.NetworkError(
                    "Couldn't load playlist from Apple Music (HTTP ${e.code})."
                )
            }
        } catch (_: IOException) {
            return PlaylistImportParseResult.NetworkError(
                "Network error while loading Apple Music playlist. Check your connection and try again."
            )
        }

        val parsed = parseAppleMusicHtml(html, rawUrl)
        return if (parsed is PlaylistImportParseResult.Success && !preferredTitle.isNullOrBlank()) {
            parsed.copy(draft = parsed.draft.copy(title = preferredTitle.trim()))
        } else {
            parsed
        }
    }

    private suspend fun fetchHtml(url: String): String = withContext(ioDispatcher) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", PUBLIC_USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "en-US,en;q=0.9")
            .get()
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw HttpStatusException(response.code)
            }
            response.body?.string().orEmpty()
        }
    }

    fun parseSpotifyEmbedHtml(html: String, sourceUrl: String): PlaylistImportParseResult {
        if (html.isBlank()) {
            return PlaylistImportParseResult.UnsupportedOrRestricted(
                "Spotify did not expose playlist metadata for this link.",
                ImportSourceType.SPOTIFY
            )
        }
        return try {
            val doc = Jsoup.parse(html)
            val nextDataJson = doc.selectFirst("script#__NEXT_DATA__")?.data()?.trim()
            if (nextDataJson.isNullOrBlank()) {
                return PlaylistImportParseResult.UnsupportedOrRestricted(
                    "Spotify restricted public embed metadata for this playlist. Try pasting the tracklist instead.",
                    ImportSourceType.SPOTIFY
                )
            }
            val root = JsonParser.parseString(nextDataJson).asJsonObject
            val entity = root
                .obj("props")
                ?.obj("pageProps")
                ?.obj("state")
                ?.obj("data")
                ?.obj("entity")
                ?: return PlaylistImportParseResult.UnsupportedOrRestricted(
                    "This Spotify playlist appears private or unavailable publicly. Paste the tracklist instead.",
                    ImportSourceType.SPOTIFY
                )

            val playlistTitle = entity.str("name") ?: entity.str("title") ?: "Imported Spotify Playlist"
            val description = entity.str("subtitle") ?: entity.str("description")
            val trackList = entity.getAsJsonArray("trackList")
                ?: return PlaylistImportParseResult.UnsupportedOrRestricted(
                    "No public tracklist was exposed for this Spotify playlist.",
                    ImportSourceType.SPOTIFY
                )

            val tracks = mutableListOf<ImportedTrackInput>()
            trackList.forEachIndexed { idx, elem ->
                val item = elem.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEachIndexed
                val entityType = item.str("entityType")?.lowercase()
                val rawUri = item.str("uri")?.trim()
                if (entityType == "episode" || rawUri?.startsWith("spotify:episode:", ignoreCase = true) == true) {
                    return@forEachIndexed
                }
                val title = (item.str("title") ?: item.str("name"))
                    ?.normalizeWhitespace().orEmpty()
                val artist = (item.str("subtitle") ?: item.str("artist"))
                    ?.normalizeWhitespace().orEmpty()
                val durationMs = item.long("duration")?.coerceAtLeast(0L) ?: 0L
                val isExplicit = item.bool("isExplicit")
                val album = item.obj("album")?.str("name")?.normalizeWhitespace()
                    ?: item.str("albumName")?.normalizeWhitespace()
                val artworkUrl = item.obj("coverArt")
                    ?.getAsJsonArray("sources")
                    ?.firstOrNull()
                    ?.takeIf { it.isJsonObject }
                    ?.asJsonObject
                    ?.str("url")
                val sourceTrackId = rawUri
                    ?.takeIf { it.startsWith("spotify:track:", ignoreCase = true) }
                    ?.substringAfter("spotify:track:")
                    ?.takeIf { it.isNotBlank() }
                    ?: item.str("id")?.takeIf { it.isNotBlank() }
                if (title.isNotBlank()) {
                    tracks.add(
                        ImportedTrackInput(
                            title = title,
                            artist = artist.ifBlank { "Unknown Artist" },
                            album = album,
                            durationMs = durationMs,
                            position = idx,
                            sourceProviderId = "spotify",
                            sourceTrackId = sourceTrackId,
                            sourceUri = rawUri,
                            isExplicit = isExplicit,
                            artworkUrl = artworkUrl
                        )
                    )
                }
            }

            if (tracks.isEmpty()) {
                return PlaylistImportParseResult.Success(
                    ImportedPlaylistDraft(
                        title = playlistTitle,
                        description = description,
                        sourceType = ImportSourceType.SPOTIFY,
                        sourceUrl = sourceUrl,
                        tracks = emptyList(),
                        warnings = listOf("This playlist appears empty or contains no publicly exposed tracks.")
                    )
                )
            }

            val warnings = mutableListOf<String>()
            if (tracks.size >= 100) {
                warnings.add("Spotify's public embed view exposes up to 100 tracks. Paste the remaining tracks in Tracklist mode if needed.")
            }

            PlaylistImportParseResult.Success(
                ImportedPlaylistDraft(
                    title = playlistTitle,
                    description = description,
                    sourceType = ImportSourceType.SPOTIFY,
                    sourceUrl = sourceUrl,
                    tracks = tracks,
                    warnings = warnings
                )
            )
        } catch (_: Exception) {
            PlaylistImportParseResult.UnsupportedOrRestricted(
                "Couldn't parse Spotify playlist metadata. Format may have changed or playlist is restricted. Paste the tracklist instead.",
                ImportSourceType.SPOTIFY
            )
        }
    }

    fun parseAppleMusicHtml(html: String, sourceUrl: String): PlaylistImportParseResult {
        if (html.isBlank()) {
            return PlaylistImportParseResult.UnsupportedOrRestricted(
                "Apple Music did not expose playlist metadata for this link.",
                ImportSourceType.APPLE_MUSIC
            )
        }
        return try {
            val doc = Jsoup.parse(html)
            val fallbackTitle = doc.selectFirst("meta[property=og:title]")
                ?.attr("content")
                ?.replace(Regex("""\s+by\s+.+on\s+Apple\s+Music$""", RegexOption.IGNORE_CASE), "")
                ?.trim()
                ?.takeIf { it.isNotBlank() }
                ?: "Imported Apple Music Playlist"

            val tracks = mutableListOf<ImportedTrackInput>()
            var resolvedTitle = fallbackTitle
            var resolvedDescription: String? = null

            // 1. Standard schema.org JSON-LD (MusicPlaylist)
            for (script in doc.select("script[type=application/ld+json]")) {
                val raw = script.data().trim()
                if (raw.isBlank()) continue
                val elem = runCatching { JsonParser.parseString(raw) }.getOrNull() ?: continue
                extractAppleJsonLdPlaylist(elem, tracks)?.let { (t, d) ->
                    if (t.isNotBlank()) resolvedTitle = t
                    if (!d.isNullOrBlank()) resolvedDescription = d
                }
            }

            // 2. Fallback: Apple serialized server data JSON script if JSON-LD had no tracks
            if (tracks.isEmpty()) {
                val serverDataRaw = doc.selectFirst("script#serialized-server-data")?.data()?.trim()
                if (!serverDataRaw.isNullOrBlank()) {
                    val elem = runCatching { JsonParser.parseString(serverDataRaw) }.getOrNull()
                    if (elem != null) {
                        collectAppleSerializedTracks(elem, tracks)
                    }
                }
            }

            if (tracks.isEmpty()) {
                return PlaylistImportParseResult.UnsupportedOrRestricted(
                    "Apple Music did not expose public tracks for this playlist (it may be private, dynamic, or restricted). Copy & paste the tracklist instead.",
                    ImportSourceType.APPLE_MUSIC
                )
            }

            PlaylistImportParseResult.Success(
                ImportedPlaylistDraft(
                    title = resolvedTitle,
                    description = resolvedDescription,
                    sourceType = ImportSourceType.APPLE_MUSIC,
                    sourceUrl = sourceUrl,
                    tracks = tracks.mapIndexed { idx, t -> t.copy(position = idx) }
                )
            )
        } catch (_: Exception) {
            PlaylistImportParseResult.UnsupportedOrRestricted(
                "Couldn't parse Apple Music playlist metadata. Paste the tracklist instead.",
                ImportSourceType.APPLE_MUSIC
            )
        }
    }

    fun parseTracklistText(
        text: String,
        defaultTitle: String = "Imported Playlist"
    ): PlaylistImportParseResult {
        var playlistTitle = defaultTitle.trim().ifBlank { "Imported Playlist" }
        val tracks = mutableListOf<ImportedTrackInput>()
        val lines = text.lines()
        var pendingDurationMs = 0L

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isBlank()) continue
            if (line.equals("#EXTM3U", ignoreCase = true)) continue
            if (line.startsWith("#PLAYLIST:", ignoreCase = true)) {
                val headerTitle = line.substringAfter(":").trim()
                if (headerTitle.isNotBlank()) playlistTitle = headerTitle
                continue
            }
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val payload = line.substringAfter(":")
                val commaIdx = payload.indexOf(',')
                if (commaIdx >= 0) {
                    val sec = payload.substring(0, commaIdx).trim().toLongOrNull() ?: -1L
                    pendingDurationMs = if (sec > 0L) sec * 1000L else 0L
                    val label = payload.substring(commaIdx + 1).trim()
                    parseTrackLine(label, pendingDurationMs)?.let {
                        tracks.add(it.copy(position = tracks.size))
                        pendingDurationMs = 0L
                    }
                }
                continue
            }
            if (line.startsWith("#")) continue
            // Skip bare file paths after #EXTINF lines
            if (line.startsWith("/") || line.startsWith("http://", true) || line.startsWith("https://", true)) {
                continue
            }
            parseTrackLine(line, pendingDurationMs)?.let {
                tracks.add(it.copy(position = tracks.size))
                pendingDurationMs = 0L
            }
        }

        if (tracks.isEmpty()) {
            return PlaylistImportParseResult.InvalidInput(
                "No recognizable tracks found. Use one song per line, e.g. \"Artist - Title\" or \"Title by Artist\"."
            )
        }

        return PlaylistImportParseResult.Success(
            ImportedPlaylistDraft(
                title = playlistTitle,
                sourceType = ImportSourceType.TRACKLIST_TEXT,
                tracks = tracks
            )
        )
    }

    private fun parseTrackLine(rawLine: String, durationMs: Long): ImportedTrackInput? {
        // Strip leading numbering like "1. " or "02) "
        val cleaned = rawLine
            .replace(Regex("""^\d{1,4}[\.\)\-]\s+"""), "")
            .trim()
        if (cleaned.isBlank()) return null

        val dashSeparators = listOf(" — ", " – ", " - ", " | ")
        for (sep in dashSeparators) {
            val idx = cleaned.indexOf(sep)
            if (idx > 0 && idx + sep.length < cleaned.length) {
                val first = cleaned.substring(0, idx).trim()
                val second = cleaned.substring(idx + sep.length).trim()
                if (first.isNotBlank() && second.isNotBlank()) {
                    return ImportedTrackInput(
                        title = second,
                        artist = first,
                        durationMs = durationMs
                    )
                }
            }
        }

        val byIdx = cleaned.indexOf(" by ", ignoreCase = true)
        if (byIdx > 0 && byIdx + 4 < cleaned.length) {
            val title = cleaned.substring(0, byIdx).trim()
            val artist = cleaned.substring(byIdx + 4).trim()
            if (title.isNotBlank() && artist.isNotBlank()) {
                return ImportedTrackInput(title = title, artist = artist, durationMs = durationMs)
            }
        }

        if (cleaned.contains('\t')) {
            val parts = cleaned.split('\t').map { it.trim() }.filter { it.isNotBlank() }
            if (parts.size >= 2) {
                return ImportedTrackInput(
                    title = parts[0],
                    artist = parts[1],
                    album = parts.getOrNull(2),
                    durationMs = durationMs
                )
            }
        }

        return ImportedTrackInput(title = cleaned, artist = "Unknown Artist", durationMs = durationMs)
    }

    private fun extractAppleJsonLdPlaylist(
        elem: JsonElement,
        out: MutableList<ImportedTrackInput>
    ): Pair<String, String?>? {
        if (elem.isJsonArray) {
            elem.asJsonArray.forEach { child ->
                extractAppleJsonLdPlaylist(child, out)?.let { return it }
            }
            return null
        }
        if (!elem.isJsonObject) return null
        val obj = elem.asJsonObject
        val type = obj.str("@type")
        if (!type.equals("MusicPlaylist", ignoreCase = true)) return null
        val name = obj.str("name").orEmpty()
        val description = obj.str("description")
        val trackArray = obj.getAsJsonArray("track") ?: obj.getAsJsonArray("itemListElement")
        trackArray?.forEach { entry ->
            val trackObj = entry.takeIf { it.isJsonObject }?.asJsonObject ?: return@forEach
            val target = trackObj.obj("item") ?: trackObj
            val title = target.str("name")?.trim().orEmpty()
            val artist = when (val byArtist = target.get("byArtist")) {
                null -> ""
                else -> when {
                    byArtist.isJsonObject -> byArtist.asJsonObject.str("name").orEmpty()
                    byArtist.isJsonArray -> byArtist.asJsonArray
                        .mapNotNull { it.takeIf { el -> el.isJsonObject }?.asJsonObject?.str("name") }
                        .joinToString(", ")
                    byArtist.isJsonPrimitive -> byArtist.asString
                    else -> ""
                }
            }
            val durationMs = parseIsoDurationMs(target.str("duration"))
            if (title.isNotBlank()) {
                out.add(
                    ImportedTrackInput(
                        title = title,
                        artist = artist.ifBlank { "Unknown Artist" },
                        durationMs = durationMs
                    )
                )
            }
        }
        return name to description
    }

    private fun collectAppleSerializedTracks(
        elem: JsonElement,
        out: MutableList<ImportedTrackInput>,
        seenKeys: MutableSet<String> = HashSet()
    ) {
        if (out.size >= MAX_PARSED_TRACKS) return
        if (elem.isJsonArray) {
            elem.asJsonArray.forEach { collectAppleSerializedTracks(it, out, seenKeys) }
            return
        }
        if (!elem.isJsonObject) return
        val obj = elem.asJsonObject
        val type = obj.str("type")
        if (type == "songs" || type == "song") {
            val attrs = obj.obj("attributes") ?: obj
            val title = attrs.str("name")?.trim().orEmpty()
            val artist = attrs.str("artistName")?.trim().orEmpty()
            val album = attrs.str("albumName")?.trim()
            val isrc = attrs.str("isrc")?.trim()
            val durationMs = attrs.long("durationInMillis")?.coerceAtLeast(0L) ?: 0L
            if (title.isNotBlank() && artist.isNotBlank()) {
                val dedupeKey = "${title.lowercase()}|${artist.lowercase()}|${obj.str("id").orEmpty()}"
                if (seenKeys.add(dedupeKey)) {
                    out.add(
                        ImportedTrackInput(
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durationMs,
                            isrc = isrc
                        )
                    )
                }
            }
            return
        }
        for ((_, value) in obj.entrySet()) {
            collectAppleSerializedTracks(value, out, seenKeys)
        }
    }

    private fun parseIsoDurationMs(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val match = ISO_DURATION_REGEX.matchEntire(raw.trim()) ?: return 0L
        val hours = match.groupValues[1].toLongOrNull() ?: 0L
        val minutes = match.groupValues[2].toLongOrNull() ?: 0L
        val seconds = match.groupValues[3].toLongOrNull() ?: 0L
        return ((hours * 3600L) + (minutes * 60L) + seconds) * 1000L
    }

    private fun JsonObject.obj(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.str(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

    private fun JsonObject.long(key: String): Long? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asLong

    private fun JsonObject.bool(key: String): Boolean? =
        get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isBoolean }?.asBoolean

    private fun String.normalizeWhitespace(): String =
        replace('\u00A0', ' ').replace(Regex("\\s+"), " ").trim()

    private class HttpStatusException(val code: Int) : IOException("HTTP $code")

    companion object {
        private const val PUBLIC_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val MAX_PARSED_TRACKS = 300
        private val SPOTIFY_PLAYLIST_ID_REGEX =
            Regex("""^/(?:intl-[a-z]{2}(?:-[a-z]{2})?/)?(?:embed/)?playlist/([A-Za-z0-9]{10,40})/?$""")
        private val SPOTIFY_PLAYLIST_URI_REGEX =
            Regex("""^spotify:playlist:([A-Za-z0-9]{10,40})$""", RegexOption.IGNORE_CASE)
        private val ISO_DURATION_REGEX =
            Regex("""PT(?:(\d+)H)?(?:(\d+)M)?(?:(\d+)S)?""", RegexOption.IGNORE_CASE)

        fun extractSpotifyPlaylistIdFromUri(raw: String): String? =
            SPOTIFY_PLAYLIST_URI_REGEX.matchEntire(raw.trim())?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }

        fun detectUrlSource(rawUrl: String): ImportSourceType? {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            val path = uri.path.orEmpty()
            return when {
                (host == "open.spotify.com" || host == "play.spotify.com") &&
                    extractSpotifyPlaylistId(rawUrl) != null -> ImportSourceType.SPOTIFY
                host == "music.apple.com" && path.contains("/playlist/", ignoreCase = true) ->
                    ImportSourceType.APPLE_MUSIC
                else -> null
            }
        }

        fun extractSpotifyPlaylistId(rawUrl: String): String? {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return null
            val host = uri.host?.lowercase() ?: return null
            if (host != "open.spotify.com" && host != "play.spotify.com") return null
            val match = SPOTIFY_PLAYLIST_ID_REGEX.matchEntire(uri.path.orEmpty()) ?: return null
            return match.groupValues[1].takeIf { it.isNotBlank() }
        }

        fun isValidAppleMusicPlaylistUrl(rawUrl: String): Boolean {
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
            val host = uri.host?.lowercase() ?: return false
            return host == "music.apple.com" && uri.path.orEmpty().contains("/playlist/", ignoreCase = true)
        }
    }
}
