/*
 * Copyright (C) 2026 Arclune Contributors
 * InnerTube client profiles, visitorData rotation, format selection, and stream validation
 * adapted from BeatWave v6.1.1 (https://github.com/vortexapps67/BeatWave) & vivi-music (GPL-3.0).
 * Licensed under the GNU General Public License v3.0 (GPL-3.0).
 */
package com.arclune.data.discovery.ytm

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Pure Kotlin 2.0-native YouTube Music InnerTube HTTP/JSON client built on Arclune's
 * existing OkHttp + Gson stack.
 *
 * Implements the `WEB_REMIX` catalogue/search/browse protocol for metadata and
 * non-ciphered InnerTube player endpoints (`ANDROID_MUSIC`, `ANDROID_VR`, `WEB_REMIX`)
 * for authorized ExoPlayer stream resolution (AAC MP4 / Opus WebM) without DRM bypass.
 */
@Singleton
class YouTubeMusicClient @Inject constructor(
    okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {
    constructor() : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build(),
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    internal var musicBaseUrl: String = DEFAULT_MUSIC_BASE_URL
    internal var playerBaseUrl: String = DEFAULT_MUSIC_BASE_URL
    internal var validateCandidateUrls: Boolean = true

    private val client: OkHttpClient = okHttpClient.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    private var cachedVisitorData: String? = null
    private val visitorDataMutex = Mutex()

    internal suspend fun searchSongs(query: String, limit: Int = 20): List<YtmTrackItem> =
        withContext(ioDispatcher) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val body = mapOf(
                "context" to webRemixContext(),
                "query" to trimmed,
                "params" to PARAMS_SONGS
            )
            val root = postJson("${musicBaseUrl.trimEnd('/')}/youtubei/v1/search?prettyPrint=false", body, WEB_REMIX_PROFILE)
                ?: return@withContext emptyList()
            extractSearchSongs(root).take(limit.coerceAtLeast(1))
        }

    internal suspend fun searchAlbums(query: String, limit: Int = 20): List<YtmAlbumItem> =
        withContext(ioDispatcher) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val body = mapOf(
                "context" to webRemixContext(),
                "query" to trimmed,
                "params" to PARAMS_ALBUMS
            )
            val root = postJson("${musicBaseUrl.trimEnd('/')}/youtubei/v1/search?prettyPrint=false", body, WEB_REMIX_PROFILE)
                ?: return@withContext emptyList()
            extractSearchAlbums(root).take(limit.coerceAtLeast(1))
        }

    internal suspend fun searchArtists(query: String, limit: Int = 20): List<YtmArtistItem> =
        withContext(ioDispatcher) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) return@withContext emptyList()
            val body = mapOf(
                "context" to webRemixContext(),
                "query" to trimmed,
                "params" to PARAMS_ARTISTS
            )
            val root = postJson("${musicBaseUrl.trimEnd('/')}/youtubei/v1/search?prettyPrint=false", body, WEB_REMIX_PROFILE)
                ?: return@withContext emptyList()
            extractSearchArtists(root).take(limit.coerceAtLeast(1))
        }

    internal suspend fun getTrackMetadata(videoId: String): YtmTrackItem? = withContext(ioDispatcher) {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty()) return@withContext null
        val body = mapOf(
            "context" to webRemixContext(),
            "videoId" to cleanId
        )
        val root = postJson("${musicBaseUrl.trimEnd('/')}/youtubei/v1/player?prettyPrint=false", body, WEB_REMIX_PROFILE)
            ?: return@withContext null
        val details = root.obj("videoDetails") ?: return@withContext null
        val vid = details.str("videoId") ?: cleanId
        val title = details.str("title") ?: return@withContext null
        val author = details.str("author") ?: "Unknown Artist"
        val durationSec = details.str("lengthSeconds")?.toLongOrNull() ?: 0L
        val thumbs = details.obj("thumbnail")?.arr("thumbnails")
        val art = bestThumbnailUrl(thumbs)
        YtmTrackItem(
            videoId = vid,
            title = title,
            artist = author,
            artworkUrl = art,
            durationMs = durationSec * 1000L
        )
    }

    internal suspend fun getAlbumDetail(
        browseId: String,
        continuationToken: String? = null
    ): YtmAlbumDetail? = withContext(ioDispatcher) {
        val cleanId = browseId.trim()
        if (cleanId.isEmpty() && continuationToken.isNullOrBlank()) return@withContext null

        val url = if (!continuationToken.isNullOrBlank()) {
            "${musicBaseUrl.trimEnd('/')}/youtubei/v1/browse?continuation=${encodeParam(continuationToken)}&type=next&prettyPrint=false"
        } else {
            "${musicBaseUrl.trimEnd('/')}/youtubei/v1/browse?prettyPrint=false"
        }
        val body = buildMap<String, Any> {
            put("context", webRemixContext())
            if (continuationToken.isNullOrBlank()) {
                put("browseId", normalizeAlbumBrowseId(cleanId))
            }
        }
        val root = postJson(url, body, WEB_REMIX_PROFILE) ?: return@withContext null
        extractAlbumDetail(cleanId, root)
    }

    internal suspend fun getArtistDetail(browseId: String): YtmArtistDetail? = withContext(ioDispatcher) {
        val cleanId = browseId.trim()
        if (cleanId.isEmpty()) return@withContext null
        val root = postJson(
            "${musicBaseUrl.trimEnd('/')}/youtubei/v1/browse?prettyPrint=false",
            mapOf("context" to webRemixContext(), "browseId" to cleanId),
            WEB_REMIX_PROFILE
        ) ?: return@withContext null
        extractArtistDetail(cleanId, root)
    }

    internal suspend fun getBrowseTracksPage(
        browseId: String,
        params: String? = null,
        continuationToken: String? = null
    ): YtmPage<YtmTrackItem> = withContext(ioDispatcher) {
        val url = if (!continuationToken.isNullOrBlank()) {
            "${musicBaseUrl.trimEnd('/')}/youtubei/v1/browse?continuation=${encodeParam(continuationToken)}&type=next&prettyPrint=false"
        } else {
            "${musicBaseUrl.trimEnd('/')}/youtubei/v1/browse?prettyPrint=false"
        }
        val body = buildMap<String, Any> {
            put("context", webRemixContext())
            if (continuationToken.isNullOrBlank()) {
                put("browseId", browseId)
                params?.takeIf { it.isNotBlank() }?.let { put("params", it) }
            }
        }
        val root = postJson(url, body, WEB_REMIX_PROFILE) ?: return@withContext YtmPage(emptyList())
        val items = mutableListOf<YtmTrackItem>()
        collectTracksFromElement(root, fallbackArtist = null, fallbackAlbum = null, fallbackArt = null, out = items)
        val nextToken = findContinuationToken(root)
        YtmPage(items = items.distinctBy { it.videoId }, continuationToken = nextToken)
    }

    internal sealed interface YtmStreamOutcome {
        data class Resolved(val stream: YtmResolvedStream) : YtmStreamOutcome
        data object Unavailable : YtmStreamOutcome
        data class RetryableError(val reason: String? = null, val httpCode: Int? = null) : YtmStreamOutcome
    }

    /**
     * Resolves a direct-URL audio stream (`audio/mp4` AAC or `audio/webm` Opus) for [videoId].
     * Returns null cleanly if only ciphered/DRM streams or non-OK playability are returned.
     */
    internal suspend fun resolveDirectAudioStream(videoId: String): YtmResolvedStream? =
        (resolveDirectAudioStreamOutcome(videoId) as? YtmStreamOutcome.Resolved)?.stream

    internal suspend fun resolveDirectAudioStreamOutcome(videoId: String): YtmStreamOutcome = withContext(ioDispatcher) {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty()) return@withContext YtmStreamOutcome.Unavailable

        ensureVisitorDataSeeded()
        val firstAttempt = resolveAcrossProfiles(cleanId)
        if (firstAttempt is YtmStreamOutcome.Resolved) {
            return@withContext firstAttempt
        }

        // If guest visitorData may have been bot-flagged, rotate visitorData once (preserving locale) and retry.
        if (firstAttempt is YtmStreamOutcome.RetryableError || firstAttempt == YtmStreamOutcome.Unavailable) {
            val rotated = rotateVisitorData()
            if (rotated) {
                val retryAttempt = resolveAcrossProfiles(cleanId)
                if (retryAttempt is YtmStreamOutcome.Resolved || retryAttempt is YtmStreamOutcome.RetryableError) {
                    return@withContext retryAttempt
                }
            }
        }
        firstAttempt
    }

    private suspend fun resolveAcrossProfiles(cleanId: String): YtmStreamOutcome {
        val candidateProfiles = listOf(
            ANDROID_VR_1_43_32_PROFILE,
            VISIONOS_PROFILE,
            IOS_PROFILE,
            ANDROID_VR_1_61_48_PROFILE,
            ANDROID_NO_SDK_PROFILE,
            ANDROID_CREATOR_PROFILE,
            TVHTML5_EMBEDDED_PROFILE,
            WEB_REMIX_PROFILE
        )
        var sawHttpOrIoFailure = false
        var sawValidationTransientError = false
        var sawCleanResponse = false
        var lastErrorMessage: String? = null
        var lastHttpCode: Int? = null

        for (profile in candidateProfiles) {
            val base = playerBaseUrl.ifBlank { musicBaseUrl }
            val url = "${base.trimEnd('/')}/youtubei/v1/player?prettyPrint=false"
            val contextMap = clientContextFor(profile).toMutableMap()
            if (profile.isEmbedded) {
                contextMap["thirdParty"] = mapOf(
                    "embedUrl" to "https://www.youtube.com/watch?v=$cleanId"
                )
            }
            val body = mapOf(
                "context" to contextMap,
                "videoId" to cleanId,
                "contentCheckOk" to true,
                "racyCheckOk" to true
            )
            val root = try {
                postJson(url, body, profile)
            } catch (e: CancellationException) {
                throw e
            } catch (e: InnerTubeHttpException) {
                android.util.Log.i(
                    "ARCLUNE_PLAYBACK_TRACE",
                    "YTM player profile=${profile.clientName} videoId=$cleanId httpError=${e.code}"
                )
                if (e.code == 403 || e.code == 429 || e.code >= 500) {
                    sawHttpOrIoFailure = true
                    lastHttpCode = e.code
                    lastErrorMessage = e.message
                } else {
                    sawCleanResponse = true
                }
                null
            } catch (e: Exception) {
                android.util.Log.i(
                    "ARCLUNE_PLAYBACK_TRACE",
                    "YTM player profile=${profile.clientName} videoId=$cleanId ioError=${e.javaClass.simpleName}"
                )
                sawHttpOrIoFailure = true
                lastErrorMessage = e.message
                null
            } ?: continue

            val status = root.obj("playabilityStatus")?.str("status").orEmpty()
            if (status != "OK" && status.isNotBlank()) {
                android.util.Log.i(
                    "ARCLUNE_PLAYBACK_TRACE",
                    "YTM player profile=${profile.clientName} videoId=$cleanId playabilityStatus=$status"
                )
                if (status == "UNPLAYABLE" || status == "ERROR") {
                    sawCleanResponse = true
                }
                continue
            }

            val streamingData = root.obj("streamingData") ?: continue
            val expiresInSeconds = streamingData.str("expiresInSeconds")?.toLongOrNull() ?: DEFAULT_EXPIRES_SEC
            val formats = buildList {
                streamingData.arr("adaptiveFormats")?.forEach { if (it.isJsonObject) add(it.asJsonObject) }
                streamingData.arr("formats")?.forEach { if (it.isJsonObject) add(it.asJsonObject) }
            }
            if (formats.isNotEmpty()) {
                sawCleanResponse = true
            }

            // Select playable direct audio format (prefer original track + Opus WebM, matching BeatWave's findFormat).
            val audioFormats = formats.filter { fmt ->
                fmt.str("mimeType").orEmpty().startsWith("audio/", ignoreCase = true) &&
                    !fmt.str("url").isNullOrBlank()
            }
            val originalAudio = audioFormats.filter { fmt ->
                val audioTrack = fmt.obj("audioTrack")
                audioTrack == null || audioTrack.bool("audioIsDefault") == true
            }
            val candidateFormats = originalAudio.ifEmpty { audioFormats }
            val rankedAudioFormats = candidateFormats
                .asSequence()
                .mapNotNull { fmt ->
                    val mime = fmt.str("mimeType").orEmpty()
                    val directUrl = fmt.str("url")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val bitrate = fmt.num("bitrate") ?: fmt.num("averageBitrate") ?: 0
                    val isWebm = mime.startsWith("audio/webm", ignoreCase = true)
                    val score = bitrate + if (isWebm) 10_240 else 0
                    Triple(directUrl, mime to bitrate, score)
                }
                .sortedByDescending { it.third }
                .toList()

            android.util.Log.i(
                "ARCLUNE_PLAYBACK_TRACE",
                "YTM player profile=${profile.clientName} videoId=$cleanId status=$status totalFormats=${formats.size} directAudioCandidates=${rankedAudioFormats.size}"
            )

            for (candidate in rankedAudioFormats) {
                val streamUrl = candidate.first
                val isValid = !validateCandidateUrls || validateStreamUrl(streamUrl, profile.userAgent)
                if (!isValid) {
                    android.util.Log.i(
                        "ARCLUNE_PLAYBACK_TRACE",
                        "YTM player profile=${profile.clientName} videoId=$cleanId streamValidation=failed bitrate=${candidate.second.second}"
                    )
                    sawHttpOrIoFailure = true
                    sawValidationTransientError = true
                    continue
                }
                val safeExpiryMs = System.currentTimeMillis() +
                    ((expiresInSeconds - EXPIRY_SAFETY_MARGIN_SEC).coerceAtLeast(30L) * 1000L)
                return YtmStreamOutcome.Resolved(
                    YtmResolvedStream(
                        videoId = cleanId,
                        url = streamUrl,
                        mimeType = candidate.second.first,
                        bitrate = candidate.second.second,
                        expiresAtMs = safeExpiryMs,
                        userAgent = profile.userAgent,
                        clientName = profile.clientName
                    )
                )
            }
        }
        return if (sawValidationTransientError || (sawHttpOrIoFailure && !sawCleanResponse)) {
            YtmStreamOutcome.RetryableError(reason = lastErrorMessage, httpCode = lastHttpCode)
        } else {
            YtmStreamOutcome.Unavailable
        }
    }

    private suspend fun ensureVisitorDataSeeded() {
        if (!cachedVisitorData.isNullOrBlank()) return
        visitorDataMutex.withLock {
            if (!cachedVisitorData.isNullOrBlank()) return
            fetchFreshVisitorData()
        }
    }

    internal suspend fun rotateVisitorData(): Boolean = visitorDataMutex.withLock {
        cachedVisitorData = null
        fetchFreshVisitorData()
    }

    private fun fetchFreshVisitorData(): Boolean {
        return try {
            val url = "${musicBaseUrl.trimEnd('/')}/youtubei/v1/visitor_id?prettyPrint=false"
            val body = mapOf("context" to clientContextFor(WEB_REMIX_PROFILE))
            val obj = postJson(url, body, WEB_REMIX_PROFILE)
            val vid = obj?.obj("responseContext")?.str("visitorData")?.takeIf { it.isNotBlank() }
                ?: obj?.str("visitorData")?.takeIf { it.isNotBlank() }
            if (vid != null) {
                cachedVisitorData = vid
                true
            } else {
                false
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    internal fun validateStreamUrl(
        url: String,
        userAgent: String = WEB_REMIX_PROFILE.userAgent
    ): Boolean {
        return try {
            val headReq = Request.Builder()
                .head()
                .url(url)
                .header("User-Agent", userAgent)
                .build()
            val headResult = client.newCall(headReq).execute().use { res ->
                when {
                    res.isSuccessful -> true
                    res.code == 400 || res.code == 403 || res.code == 405 || res.code == 501 -> null
                    else -> false
                }
            }
            if (headResult != null) return headResult

            // Some direct audio CDNs reject HEAD even when ranged GET succeeds with the matching profile UA.
            val probeReq = Request.Builder()
                .get()
                .url(url)
                .header("User-Agent", userAgent)
                .header("Range", "bytes=0-0")
                .build()
            client.newCall(probeReq).execute().use { res ->
                val contentType = res.header("Content-Type")?.lowercase().orEmpty()
                val looksLikeNonAudio = contentType.startsWith("text/") ||
                    contentType.contains("application/json") ||
                    contentType.contains("application/xml") ||
                    contentType.contains("application/xhtml+xml")
                (res.code == 200 || res.code == 206) && !looksLikeNonAudio
            }
        } catch (_: Exception) {
            false
        }
    }

    private class InnerTubeHttpException(val code: Int, url: String) :
        IOException("InnerTube HTTP $code for $url")

    private fun postJson(
        url: String,
        body: Any,
        profile: InnerTubeClientProfile
    ): JsonObject? {
        val payload = gson.toJson(body).toRequestBody(JSON_MEDIA_TYPE)
        val reqBuilder = Request.Builder()
            .url(url)
            .post(payload)
            .header("Content-Type", "application/json")
            .header("X-Goog-Api-Format-Version", "1")
            .header("User-Agent", profile.userAgent)
            .header("X-YouTube-Client-Name", profile.clientIdHeader)
            .header("X-YouTube-Client-Version", profile.clientVersion)
            .header("X-Origin", ORIGIN_YOUTUBE_MUSIC)
            .header("Referer", REFERER_YOUTUBE_MUSIC)
        cachedVisitorData?.takeIf { it.isNotBlank() }?.let {
            reqBuilder.header("X-Goog-Visitor-Id", it)
        }

        val response = client.newCall(reqBuilder.build()).execute()
        response.use { res ->
            if (!res.isSuccessful) {
                throw InnerTubeHttpException(res.code, url)
            }
            val raw = res.body?.string().orEmpty()
            if (raw.isBlank()) return null
            val obj = JsonParser.parseString(raw).asJsonObject
            obj.obj("responseContext")?.str("visitorData")?.takeIf { it.isNotBlank() }?.let {
                cachedVisitorData = it
            }
            return obj
        }
    }

    // ── JSON Extraction Helpers ───────────────────────────────────────────────

    private fun extractSearchSongs(root: JsonObject): List<YtmTrackItem> {
        val out = mutableListOf<YtmTrackItem>()
        collectTracksFromElement(root, null, null, null, out)
        return out.distinctBy { it.videoId }
    }

    private fun extractSearchAlbums(root: JsonObject): List<YtmAlbumItem> {
        val out = mutableListOf<YtmAlbumItem>()
        visitJson(root) { obj ->
            val renderer = obj.obj("musicResponsiveListItemRenderer") ?: return@visitJson
            parseResponsiveAlbumRow(renderer, fallbackArtist = null, fallbackArtistId = null)?.let(out::add)
        }
        return out.distinctBy { it.browseId }
    }

    private fun extractSearchArtists(root: JsonObject): List<YtmArtistItem> {
        val out = mutableListOf<YtmArtistItem>()
        visitJson(root) { obj ->
            val renderer = obj.obj("musicResponsiveListItemRenderer") ?: return@visitJson
            val browseId = renderer.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
                ?.takeIf { it.startsWith("UC") } ?: return@visitJson
            val flexCols = renderer.arr("flexColumns") ?: return@visitJson
            val name = columnText(flexCols, 0) ?: return@visitJson
            val subtitle = columnText(flexCols, 1)
            val art = bestThumbnailUrl(renderer.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails"))
            out.add(YtmArtistItem(browseId = browseId, name = name, artworkUrl = art, subscriberCountText = subtitle))
        }
        return out.distinctBy { it.browseId }
    }

    private fun extractAlbumDetail(requestedBrowseId: String, root: JsonObject): YtmAlbumDetail? {
        val header = findFirstObject(root, "musicResponsiveHeaderRenderer")
            ?: findFirstObject(root, "musicDetailHeaderRenderer")
        val title = header?.let { extractRunsText(it.obj("title")) } ?: ""
        val strapline = header?.let { extractRunsText(it.obj("straplineTextOne") ?: it.obj("subtitle")) }
        val artistRuns = header?.obj("straplineTextOne")?.arr("runs") ?: header?.obj("subtitle")?.arr("runs")
        val artistName = artistRuns?.mapNotNull { it.asJsonObjectOrNull()?.str("text")?.trim() }
            ?.firstOrNull { it.isNotBlank() && it !in listOf("Album", "Single", "EP", "•", " • ") }
            ?: strapline?.split("•")?.firstOrNull()?.trim()
            ?: "Unknown Artist"
        val artistId = artistRuns?.firstNotNullOfOrNull { run ->
            run.asJsonObjectOrNull()?.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
        }
        val subtitleText = header?.let { extractRunsText(it.obj("subtitle")) }.orEmpty()
        val year = YEAR_REGEX.find(subtitleText)?.value?.toIntOrNull() ?: 0
        val art = header?.let {
            bestThumbnailUrl(
                it.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails")
                    ?: it.obj("thumbnail")?.obj("croppedSquareThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails")
            )
        }

        val tracks = mutableListOf<YtmTrackItem>()
        collectTracksFromElement(
            root = root,
            fallbackArtist = artistName,
            fallbackAlbum = title.takeIf { it.isNotBlank() },
            fallbackArt = art,
            out = tracks
        )

        val continuation = findContinuationToken(root)
        val playlistId = findFirstObject(root, "watchPlaylistEndpoint")?.str("playlistId")
        val normalizedBrowse = normalizeAlbumBrowseId(requestedBrowseId)
        val albumItem = YtmAlbumItem(
            browseId = normalizedBrowse.ifBlank { requestedBrowseId },
            playlistId = playlistId,
            title = title.ifBlank { tracks.firstOrNull()?.album ?: "Album" },
            artist = artistName,
            artistBrowseId = artistId,
            artworkUrl = art,
            year = year,
            collectionType = inferCollectionType(subtitleText, tracks.size)
        )
        return YtmAlbumDetail(
            album = albumItem,
            tracks = tracks.mapIndexed { idx, t ->
                if (t.trackNumber > 0) t else t.copy(trackNumber = idx + 1, discNumber = if (t.discNumber > 0) t.discNumber else 1)
            },
            continuationToken = continuation
        )
    }

    private fun extractArtistDetail(browseId: String, root: JsonObject): YtmArtistDetail? {
        val header = findFirstObject(root, "musicImmersiveHeaderRenderer")
            ?: findFirstObject(root, "musicVisualHeaderRenderer")
            ?: findFirstObject(root, "musicHeaderRenderer")
        val name = header?.let { extractRunsText(it.obj("title")) } ?: return null
        val bio = header.let { extractRunsText(it.obj("description")) }
        val art = bestThumbnailUrl(
            header.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails")
                ?: header.obj("foregroundThumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails")
        )

        val topTracks = mutableListOf<YtmTrackItem>()
        val albums = mutableListOf<YtmAlbumItem>()
        val singles = mutableListOf<YtmAlbumItem>()
        var allSongsBrowseId: String? = null
        var allSongsParams: String? = null

        visitJson(root) { obj ->
            obj.obj("musicShelfRenderer")?.let { shelf ->
                val shelfTitle = extractRunsText(shelf.obj("title")).orEmpty().lowercase()
                shelf.obj("bottomEndpoint")?.obj("browseEndpoint")?.let { ep ->
                    if (shelfTitle.contains("song")) {
                        allSongsBrowseId = ep.str("browseId")
                        allSongsParams = ep.str("params")
                    }
                }
                shelf.arr("contents")?.forEach { el ->
                    el.asJsonObjectOrNull()?.obj("musicResponsiveListItemRenderer")?.let { item ->
                        parseResponsiveSongRow(item, fallbackArtist = name, fallbackAlbum = null, fallbackArt = art, indexFallback = topTracks.size + 1)
                            ?.let(topTracks::add)
                    }
                }
            }
            obj.obj("musicCarouselShelfRenderer")?.let { carousel ->
                val shelfTitle = extractRunsText(
                    carousel.obj("header")?.obj("musicCarouselShelfBasicHeaderRenderer")?.obj("title")
                ).orEmpty().lowercase()
                carousel.arr("contents")?.forEach { el ->
                    el.asJsonObjectOrNull()?.obj("musicTwoRowItemRenderer")?.let { twoRow ->
                        parseTwoRowAlbum(twoRow, fallbackArtist = name, fallbackArtistId = browseId, isSingleHint = shelfTitle.contains("single"))
                            ?.let { album ->
                                if (album.collectionType.equals("Single", ignoreCase = true) ||
                                    album.collectionType.equals("EP", ignoreCase = true) ||
                                    shelfTitle.contains("single")
                                ) {
                                    singles.add(album)
                                } else {
                                    albums.add(album)
                                }
                            }
                    }
                }
            }
        }

        return YtmArtistDetail(
            artist = YtmArtistItem(browseId = browseId, name = name, artworkUrl = art),
            bio = bio,
            topTracks = topTracks.distinctBy { it.videoId },
            albums = albums.distinctBy { it.browseId },
            singles = singles.distinctBy { it.browseId },
            allSongsBrowseId = allSongsBrowseId,
            allSongsParams = allSongsParams
        )
    }

    private fun collectTracksFromElement(
        root: JsonElement,
        fallbackArtist: String?,
        fallbackAlbum: String?,
        fallbackArt: String?,
        out: MutableList<YtmTrackItem>
    ) {
        var indexCounter = out.size
        visitJson(root) { obj ->
            val renderer = obj.obj("musicResponsiveListItemRenderer") ?: return@visitJson
            indexCounter++
            parseResponsiveSongRow(renderer, fallbackArtist, fallbackAlbum, fallbackArt, indexCounter)
                ?.let(out::add)
        }
    }

    private fun parseResponsiveSongRow(
        renderer: JsonObject,
        fallbackArtist: String?,
        fallbackAlbum: String?,
        fallbackArt: String?,
        indexFallback: Int
    ): YtmTrackItem? {
        val videoId = renderer.obj("playlistItemData")?.str("videoId")
            ?: renderer.obj("overlay")?.obj("musicItemThumbnailOverlayRenderer")
                ?.obj("content")?.obj("musicPlayButtonRenderer")
                ?.obj("playNavigationEndpoint")?.obj("watchEndpoint")?.str("videoId")
            ?: findWatchVideoIdInFlexColumns(renderer)
            ?: return null

        val flexCols = renderer.arr("flexColumns") ?: return null
        val title = columnText(flexCols, 0)?.takeIf { it.isNotBlank() } ?: return null
        val secondaryRuns = columnRuns(flexCols, 1)
        val parsedArtist = secondaryRuns.firstOrNull { run ->
            val txt = run.str("text")?.trim().orEmpty()
            txt.isNotBlank() && txt != "•" && txt != "Song" && !DURATION_REGEX.matches(txt)
        }?.str("text")?.trim() ?: fallbackArtist ?: "Unknown Artist"

        val artistId = secondaryRuns.firstNotNullOfOrNull { run ->
            run.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
                ?.takeIf { it.startsWith("UC") }
        }
        val albumRun = secondaryRuns.firstOrNull { run ->
            val bid = run.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId").orEmpty()
            bid.startsWith("MPREb") || bid.startsWith("FEmusic")
        }
        val albumName = albumRun?.str("text")?.trim() ?: fallbackAlbum
        val albumId = albumRun?.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")

        val fixedCols = renderer.arr("fixedColumns")
        val durationText = fixedCols?.let { columnText(it, 0) }
            ?: secondaryRuns.lastOrNull {
                val cleaned = it.str("text")?.trim()?.trimStart('•', ' ', '\u2022').orEmpty()
                DURATION_REGEX.matches(cleaned)
            }?.str("text")?.trim()?.trimStart('•', ' ', '\u2022')
        val durationMs = parseDurationMs(durationText)
        val trackNum = renderer.obj("index")?.let { extractRunsText(it) }?.toIntOrNull() ?: indexFallback
        val art = bestThumbnailUrl(renderer.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails"))
            ?: fallbackArt

        return YtmTrackItem(
            videoId = videoId,
            title = title,
            artist = parsedArtist,
            album = albumName,
            artworkUrl = art,
            durationMs = durationMs,
            albumBrowseId = albumId,
            artistBrowseId = artistId,
            trackNumber = trackNum,
            discNumber = if (trackNum > 0) 1 else 0
        )
    }

    private fun parseResponsiveAlbumRow(
        renderer: JsonObject,
        fallbackArtist: String?,
        fallbackArtistId: String?
    ): YtmAlbumItem? {
        val browseId = renderer.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
            ?.takeIf { it.startsWith("MPREb") || it.startsWith("OLAK") } ?: return null
        val flexCols = renderer.arr("flexColumns") ?: return null
        val title = columnText(flexCols, 0)?.takeIf { it.isNotBlank() } ?: return null
        val subRuns = columnRuns(flexCols, 1)
        val subtitleText = subRuns.joinToString("") { it.str("text").orEmpty() }
        val artistName = subRuns.mapNotNull { run ->
            val text = run.str("text")?.trim().orEmpty()
            if (text.isBlank() || text == "•" || text in ALBUM_TYPE_LABELS || YEAR_REGEX.matches(text)) null else text
        }.firstOrNull() ?: fallbackArtist ?: "Unknown Artist"
        val artistId = subRuns.firstNotNullOfOrNull { run ->
            run.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")?.takeIf { it.startsWith("UC") }
        } ?: fallbackArtistId
        val year = YEAR_REGEX.find(subtitleText)?.value?.toIntOrNull() ?: 0
        val art = bestThumbnailUrl(renderer.obj("thumbnail")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails"))
        return YtmAlbumItem(
            browseId = browseId,
            title = title,
            artist = artistName,
            artistBrowseId = artistId,
            artworkUrl = art,
            year = year,
            collectionType = inferCollectionType(subtitleText, trackCountHint = null)
        )
    }

    private fun parseTwoRowAlbum(
        renderer: JsonObject,
        fallbackArtist: String,
        fallbackArtistId: String?,
        isSingleHint: Boolean
    ): YtmAlbumItem? {
        val browseId = renderer.obj("navigationEndpoint")?.obj("browseEndpoint")?.str("browseId")
            ?.takeIf { it.startsWith("MPREb") || it.startsWith("OLAK") } ?: return null
        val title = extractRunsText(renderer.obj("title")) ?: return null
        val sub = extractRunsText(renderer.obj("subtitle")).orEmpty()
        val year = YEAR_REGEX.find(sub)?.value?.toIntOrNull() ?: 0
        val art = bestThumbnailUrl(renderer.obj("thumbnailRenderer")?.obj("musicThumbnailRenderer")?.obj("thumbnail")?.arr("thumbnails"))
        val typeLabel = when {
            isSingleHint -> if (sub.contains("EP", ignoreCase = true)) "EP" else "Single"
            else -> inferCollectionType(sub, null)
        }
        return YtmAlbumItem(
            browseId = browseId,
            title = title,
            artist = fallbackArtist,
            artistBrowseId = fallbackArtistId,
            artworkUrl = art,
            year = year,
            collectionType = typeLabel
        )
    }

    private fun findWatchVideoIdInFlexColumns(renderer: JsonObject): String? {
        val cols = renderer.arr("flexColumns") ?: return null
        for (col in cols) {
            val runs = col.asJsonObjectOrNull()?.obj("musicResponsiveListItemFlexColumnRenderer")?.obj("text")?.arr("runs") ?: continue
            for (run in runs) {
                val vid = run.asJsonObjectOrNull()?.obj("navigationEndpoint")?.obj("watchEndpoint")?.str("videoId")
                if (!vid.isNullOrBlank()) return vid
            }
        }
        return null
    }

    private fun inferCollectionType(subtitle: String, trackCountHint: Int?): String = when {
        subtitle.contains("single", ignoreCase = true) -> "Single"
        subtitle.contains("ep", ignoreCase = true) -> "EP"
        subtitle.contains("compilation", ignoreCase = true) -> "Compilation"
        trackCountHint == 1 -> "Single"
        else -> "Album"
    }

    private fun normalizeAlbumBrowseId(rawId: String): String {
        val clean = rawId.trim()
        return if (clean.startsWith("OLAK")) "MPREb_$clean" else clean
    }

    private fun parseDurationMs(text: String?): Long {
        if (text.isNullOrBlank()) return 0L
        val parts = text.trim().split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    private fun bestThumbnailUrl(thumbnails: JsonArray?): String? {
        if (thumbnails == null || thumbnails.size() == 0) return null
        var bestUrl: String? = null
        var bestWidth = -1
        for (el in thumbnails) {
            val obj = el.asJsonObjectOrNull() ?: continue
            val w = obj.num("width") ?: 0
            val u = obj.str("url")?.takeIf { it.isNotBlank() } ?: continue
            if (w >= bestWidth) {
                bestWidth = w
                bestUrl = u
            }
        }
        return bestUrl?.replace(Regex("=w\\d+-h\\d+"), "=w600-h600")
    }

    private fun columnText(cols: JsonArray, index: Int): String? {
        val runs = columnRuns(cols, index)
        if (runs.isEmpty()) return null
        return runs.joinToString("") { it.str("text").orEmpty() }.trim().takeIf { it.isNotBlank() }
    }

    private fun columnRuns(cols: JsonArray, index: Int): List<JsonObject> {
        val col = cols.getOrNull(index)?.asJsonObjectOrNull() ?: return emptyList()
        val inner = col.obj("musicResponsiveListItemFlexColumnRenderer")
            ?: col.obj("musicResponsiveListItemFixedColumnRenderer")
            ?: return emptyList()
        val runs = inner.obj("text")?.arr("runs") ?: return emptyList()
        return runs.mapNotNull { it.asJsonObjectOrNull() }
    }

    private fun extractRunsText(obj: JsonObject?): String? {
        if (obj == null) return null
        obj.str("simpleText")?.takeIf { it.isNotBlank() }?.let { return it }
        val runs = obj.arr("runs") ?: return null
        return runs.joinToString("") { it.asJsonObjectOrNull()?.str("text").orEmpty() }
            .trim()
            .takeIf { it.isNotBlank() }
    }

    private fun findContinuationToken(root: JsonElement): String? {
        var token: String? = null
        visitJson(root) { obj ->
            if (token != null) return@visitJson
            obj.obj("nextContinuationData")?.str("continuation")?.takeIf { it.isNotBlank() }?.let {
                token = it
                return@visitJson
            }
            obj.obj("continuationEndpoint")?.obj("continuationCommand")?.str("token")?.takeIf { it.isNotBlank() }?.let {
                token = it
            }
        }
        return token
    }

    private fun findFirstObject(root: JsonElement, key: String): JsonObject? {
        var found: JsonObject? = null
        visitJson(root) { obj ->
            if (found != null) return@visitJson
            obj.obj(key)?.let { found = it }
        }
        return found
    }

    private fun visitJson(el: JsonElement, visitor: (JsonObject) -> Unit) {
        when {
            el.isJsonObject -> {
                val obj = el.asJsonObject
                visitor(obj)
                for ((_, value) in obj.entrySet()) {
                    visitJson(value, visitor)
                }
            }
            el.isJsonArray -> {
                for (child in el.asJsonArray) {
                    visitJson(child, visitor)
                }
            }
        }
    }

    private fun webRemixContext(): Map<String, Any> = clientContextFor(WEB_REMIX_PROFILE)

    private fun clientContextFor(profile: InnerTubeClientProfile): Map<String, Any> {
        val locale = java.util.Locale.getDefault()
        val hl = locale.language?.trim()?.lowercase()?.takeIf { it.length == 2 } ?: "en"
        val gl = locale.country?.trim()?.uppercase()?.takeIf { it.length == 2 } ?: "US"
        val clientMap = buildMap<String, Any> {
            put("clientName", profile.clientName)
            put("clientVersion", profile.clientVersion)
            put("hl", hl)
            put("gl", gl)
            profile.osName?.let { put("osName", it) }
            profile.osVersion?.let { put("osVersion", it) }
            profile.deviceMake?.let { put("deviceMake", it) }
            profile.deviceModel?.let { put("deviceModel", it) }
            profile.androidSdkVersion?.let { put("androidSdkVersion", it) }
            cachedVisitorData?.takeIf { it.isNotBlank() }?.let { put("visitorData", it) }
        }
        return mapOf("client" to clientMap)
    }

    private fun encodeParam(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun JsonElement?.asJsonObjectOrNull(): JsonObject? =
        if (this != null && isJsonObject) asJsonObject else null

    private fun JsonObject.obj(key: String): JsonObject? =
        get(key)?.takeIf { it.isJsonObject }?.asJsonObject

    private fun JsonObject.arr(key: String): JsonArray? =
        get(key)?.takeIf { it.isJsonArray }?.asJsonArray

    private fun JsonObject.str(key: String): String? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString

    private fun JsonObject.num(key: String): Int? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asInt

    private fun JsonObject.bool(key: String): Boolean? =
        get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean

    private fun JsonArray.getOrNull(index: Int): JsonElement? =
        if (index in 0 until size()) get(index) else null
}

private const val DEFAULT_MUSIC_BASE_URL = "https://music.youtube.com"
private const val DEFAULT_PLAYER_BASE_URL = "https://youtubei.googleapis.com"
private const val ORIGIN_YOUTUBE_MUSIC = "https://music.youtube.com"
private const val REFERER_YOUTUBE_MUSIC = "https://music.youtube.com/"
private const val PARAMS_SONGS = "EgWKAQIIAWoKEAMQBBAJEAoQBQ%3D%3D"
private const val PARAMS_ALBUMS = "EgWKAQIYAWoKEAMQBBAJEAoQBQ%3D%3D"
private const val PARAMS_ARTISTS = "EgWKAQIgAWoKEAMQBBAJEAoQBQ%3D%3D"
private const val DEFAULT_EXPIRES_SEC = 21_540L
private const val EXPIRY_SAFETY_MARGIN_SEC = 90L

private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
private val YEAR_REGEX = Regex("""\b(19\d{2}|20\d{2})\b""")
private val DURATION_REGEX = Regex("""^\d+:\d{2}(:\d{2})?$""")
private val ALBUM_TYPE_LABELS = setOf("Album", "Single", "EP")

private val WEB_REMIX_PROFILE = InnerTubeClientProfile(
    clientName = "WEB_REMIX",
    clientVersion = "1.20260213.01.00",
    clientIdHeader = "67",
    userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
)

private val ANDROID_VR_1_43_32_PROFILE = InnerTubeClientProfile(
    clientName = "ANDROID_VR",
    clientVersion = "1.43.32",
    clientIdHeader = "28",
    userAgent = "com.google.android.apps.youtube.vr.oculus/1.43.32 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/107.0.5284.2)",
    osName = "Android",
    osVersion = "12",
    deviceMake = "Oculus",
    deviceModel = "Quest 3",
    androidSdkVersion = 32
)

private val ANDROID_VR_1_61_48_PROFILE = InnerTubeClientProfile(
    clientName = "ANDROID_VR",
    clientVersion = "1.61.48",
    clientIdHeader = "28",
    userAgent = "com.google.android.apps.youtube.vr.oculus/1.61.48 (Linux; U; Android 12; en_US; Quest 3; Build/SQ3A.220605.009.A1; Cronet/132.0.6808.3)",
    osName = "Android",
    osVersion = "12",
    deviceMake = "Oculus",
    deviceModel = "Quest 3",
    androidSdkVersion = 32
)

private val VISIONOS_PROFILE = InnerTubeClientProfile(
    clientName = "VISIONOS",
    clientVersion = "0.1",
    clientIdHeader = "101",
    userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
    osName = "visionOS",
    osVersion = "1.3.21O771",
    deviceMake = "Apple",
    deviceModel = "RealityDevice14,1"
)

private val IOS_PROFILE = InnerTubeClientProfile(
    clientName = "IOS",
    clientVersion = "21.03.1",
    clientIdHeader = "5",
    userAgent = "com.google.ios.youtube/21.03.1 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)",
    osVersion = "18.2.22C152"
)

private val ANDROID_NO_SDK_PROFILE = InnerTubeClientProfile(
    clientName = "ANDROID",
    clientVersion = "21.03.38",
    clientIdHeader = "3",
    userAgent = "com.google.android.youtube/21.03.38 (Linux; U; Android 14) gzip"
)

private val ANDROID_CREATOR_PROFILE = InnerTubeClientProfile(
    clientName = "ANDROID_CREATOR",
    clientVersion = "25.03.101",
    clientIdHeader = "14",
    userAgent = "com.google.android.apps.youtube.creator/25.03.101 (Linux; U; Android 15; en_US; Pixel 9 Pro Fold; Build/AP3A.241005.015.A2; Cronet/132.0.6779.0)",
    osName = "Android",
    osVersion = "15",
    deviceMake = "Google",
    deviceModel = "Pixel 9 Pro Fold",
    androidSdkVersion = 35
)

private val TVHTML5_EMBEDDED_PROFILE = InnerTubeClientProfile(
    clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
    clientVersion = "2.0",
    clientIdHeader = "85",
    userAgent = "Mozilla/5.0 (PlayStation; PlayStation 4/12.02) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.4 Safari/605.1.15",
    isEmbedded = true
)
