package com.arclune.data.discovery.netease

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.PagedTrackSearchCapable
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.provider.TypedStreamResolutionCapable
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

data class NetEaseStreamResult(
    val url: String,
    val isFreeTrial: Boolean
)

/**
 * Native serverless Kotlin [MusicProvider] for the NetEase Cloud Music catalog.
 *
 * Executes client-side HTTP calls via [OkHttpClient] and resolves audio streams natively
 * using NetEase EAPI player endpoint with AES-128-ECB PKCS5 encryption via [NetEaseCryptoUtil].
 *
 * Direct CDN streams are resolved and formatted for immediate volatile consumption
 * by AndroidX Media3 [androidx.media3.datasource.DefaultHttpDataSource].
 */
@Singleton
class NetEaseMusicProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : MusicProvider, PagedTrackSearchCapable, TypedStreamResolutionCapable {

    override val providerId: String = "netease"
    override val providerName: String = "NetEase Cloud Music"

    private data class CachedNetEaseTrack(
        val track: ProviderTrack,
        val expiresAtMs: Long
    )

    private val trackCache = ConcurrentHashMap<String, CachedNetEaseTrack>()

    fun invalidateTrack(songId: String?) {
        val clean = songId?.trim()?.takeIf { it.isNotBlank() } ?: return
        trackCache.remove(clean)
    }

    internal var searchBaseUrl: String = SEARCH_API_URL
    internal var songDetailBaseUrl: String = SONG_DETAIL_API_URL
    internal var eapiBaseUrl: String = EAPI_PLAYER_URL

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
        when (val page = searchTracksPage(query, limit, null)) {
            is CatalogResult.Success -> Result.Success(page.data.items)
            is CatalogResult.Error -> Result.Error(
                page.cause ?: IllegalStateException(page.message),
                page.message
            )
            is CatalogResult.NotFound, is CatalogResult.Unsupported -> Result.Success(emptyList())
        }

    override suspend fun searchTracksPage(
        query: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<ProviderTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "searchTracksPage")
        }
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return CatalogResult.Success(CatalogPage(emptyList()))

        val boundedLimit = limit.coerceIn(1, 50)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0

        return withContext(ioDispatcher) {
            try {
                val formBody = FormBody.Builder()
                    .add("s", trimmedQuery)
                    .add("type", "1")
                    .add("offset", boundedOffset.toString())
                    .add("limit", boundedLimit.toString())
                    .build()

                val request = Request.Builder()
                    .url(searchBaseUrl)
                    .post(formBody)
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://music.163.com")
                    .header("Cookie", "appver=1.5.0.75771;")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext CatalogResult.Error(
                            providerId,
                            "Upstream NetEase search returned HTTP ${resp.code}"
                        )
                    }

                    val bodyString = resp.body?.string() ?: ""
                    if (bodyString.isBlank()) {
                        return@withContext CatalogResult.Success(CatalogPage(emptyList()))
                    }

                    val jsonRoot = gson.fromJson(bodyString, JsonObject::class.java)
                    val resultObj = jsonRoot?.getAsJsonObject("result")
                    val songCount = resultObj?.get("songCount")?.takeIf { !it.isJsonNull }?.asInt
                    val songsArray = resultObj?.getAsJsonArray("songs")
                        ?: return@withContext CatalogResult.Success(CatalogPage(emptyList()))

                    val rawCount = songsArray.size()
                    val tracks = mutableListOf<ProviderTrack>()
                    for (i in 0 until rawCount) {
                        val itemElement = songsArray.get(i)
                        if (itemElement.isJsonObject) {
                            mapSearchSongToTrack(itemElement.asJsonObject)?.let { track ->
                                tracks.add(track)
                            }
                        }
                    }

                    val hasMore = rawCount > 0 && if (songCount != null && songCount > 0) {
                        (boundedOffset + rawCount) < songCount
                    } else {
                        rawCount >= boundedLimit
                    }
                    CatalogResult.Success(
                        CatalogPage(
                            items = tracks,
                            nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                            totalCount = songCount?.takeIf { it > 0 },
                            hasMore = hasMore
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CatalogResult.Error(providerId, e.message ?: "NetEase search failed", e)
            }
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        val trimmedId = providerTrackId.trim()
        if (trimmedId.isEmpty()) {
            return Result.Success(null)
        }

        val now = System.currentTimeMillis()
        trackCache[trimmedId]?.let { cached ->
            if (now < cached.expiresAtMs) {
                return Result.Success(cached.track)
            }
            trackCache.remove(trimmedId)
        }

        return withContext(ioDispatcher) {
            try {
                // 1. Fetch metadata & artwork from song detail
                val detailUrl = "$songDetailBaseUrl?id=$trimmedId&ids=[$trimmedId]"
                val detailRequest = Request.Builder()
                    .url(detailUrl)
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://music.163.com")
                    .build()

                var title = "Unknown Title"
                var artist = "Unknown Artist"
                var album: String? = null
                var providerAlbumId: String? = null
                var providerArtistId: String? = null
                var artworkUrl: String? = null
                var durationMs = 0L
                var fee = 0

                val detailResponse = okHttpClient.newCall(detailRequest).execute()
                detailResponse.use { resp ->
                    if (resp.isSuccessful) {
                        val body = resp.body?.string() ?: ""
                        if (body.isNotBlank()) {
                            val root = gson.fromJson(body, JsonObject::class.java)
                            val songs = root?.getAsJsonArray("songs")
                            if (songs != null && songs.size() > 0 && songs.get(0).isJsonObject) {
                                val s = songs.get(0).asJsonObject
                                title = s.optString("name")?.trim()?.ifBlank { "Unknown Title" } ?: "Unknown Title"

                                val artists = s.getAsJsonArray("artists")
                                if (artists != null && artists.size() > 0) {
                                    val names = mutableListOf<String>()
                                    for (a in artists) {
                                        if (a.isJsonObject) {
                                            val artistObj = a.asJsonObject
                                            if (providerArtistId == null) {
                                                providerArtistId = artistObj.optString("id")?.trim()
                                                    ?.takeIf { it.isNotBlank() && it != "0" }
                                            }
                                            artistObj.optString("name")?.takeIf { it.isNotBlank() }?.let { names.add(it) }
                                        }
                                    }
                                    if (names.isNotEmpty()) {
                                        artist = names.joinToString(", ")
                                    }
                                }

                                val albumObj = s.getAsJsonObject("album")
                                album = albumObj?.optString("name")?.takeIf { it.isNotBlank() }
                                providerAlbumId = albumObj?.optString("id")?.trim()
                                    ?.takeIf { it.isNotBlank() && it != "0" }
                                val rawPic = albumObj?.optString("picUrl")
                                artworkUrl = NetEaseCryptoUtil.upgradeArtworkUrl(rawPic)
                                durationMs = s.optLong("duration", 0L)
                                fee = s.optInt("fee", 0)
                            } else {
                                // Track not found upstream
                                return@withContext Result.Success(null)
                            }
                        }
                    }
                }

                // 2. Resolve audio stream URL via EAPI player endpoint
                val streamResult = resolveStream(trimmedId)
                val isFreeTrial = streamResult?.isFreeTrial == true
                val streamUrl = streamResult?.url

                val capabilities = when {
                    streamResult != null && !isFreeTrial -> listOf("SEARCH", "METADATA", "STREAM")
                    streamResult != null && isFreeTrial -> listOf("SEARCH", "METADATA", "PREVIEW")
                    else -> listOf("SEARCH", "METADATA")
                }

                val extra = buildMap {
                    put("fee", fee.toString())
                    providerAlbumId?.let {
                        put("albumId", it)
                        put("album_id", it)
                    }
                    providerArtistId?.let {
                        put("artistId", it)
                        put("artist_id", it)
                    }
                    streamUrl?.let {
                        if (!isFreeTrial) {
                            put("streamUri", it)
                            put("streamUrl", it)
                            put("audioUrl", it)
                        } else {
                            put("previewUrl", it)
                            put("isFreeTrial", "true")
                        }
                    }
                }

                val track = ProviderTrack(
                    providerId = providerId,
                    providerTrackId = trimmedId,
                    title = title,
                    artist = artist,
                    album = album,
                    artworkUrl = artworkUrl,
                    durationMs = durationMs,
                    previewUrl = streamUrl,
                    extra = extra,
                    streamUri = if (!isFreeTrial) streamUrl else null,
                    capabilities = capabilities,
                    providerAlbumId = providerAlbumId,
                    providerArtistId = providerArtistId
                )

                if (trackCache.size >= MAX_TRACK_CACHE_SIZE) {
                    val nowMs = System.currentTimeMillis()
                    trackCache.entries.removeIf { it.value.expiresAtMs <= nowMs }
                    if (trackCache.size >= MAX_TRACK_CACHE_SIZE) {
                        trackCache.clear()
                    }
                }
                trackCache[trimmedId] = CachedNetEaseTrack(
                    track = track,
                    expiresAtMs = System.currentTimeMillis() + TRACK_CACHE_TTL_MS
                )
                Result.Success(track)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.Error(e)
            }
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        return when (val outcome = resolvePlaybackCapability(track)) {
            is StreamResolutionResult.Success -> outcome.capability
            is StreamResolutionResult.PreviewOnly -> outcome.capability
            StreamResolutionResult.Unavailable,
            is StreamResolutionResult.RetryableError -> PlaybackCapability.NotPlayable
        }
    }

    override suspend fun resolvePlaybackCapability(track: ProviderTrack): StreamResolutionResult {
        if (track.extra["isFreeTrial"] == "true") {
            val preview = track.previewUrl ?: track.extra["previewUrl"] ?: track.extra["streamUri"]
            return if (!preview.isNullOrBlank()) {
                StreamResolutionResult.PreviewOnly(PlaybackCapability.PreviewOnly(preview))
            } else {
                StreamResolutionResult.Unavailable
            }
        }

        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]

        if (!stream.isNullOrBlank()) {
            return StreamResolutionResult.Success(PlaybackCapability.FullPlayback(stream))
        }

        return when (val streamOutcome = resolveStreamOutcome(track.providerTrackId)) {
            is NetEaseStreamOutcome.Resolved -> {
                if (streamOutcome.result.isFreeTrial) {
                    StreamResolutionResult.PreviewOnly(PlaybackCapability.PreviewOnly(streamOutcome.result.url))
                } else {
                    StreamResolutionResult.Success(PlaybackCapability.FullPlayback(streamOutcome.result.url))
                }
            }
            NetEaseStreamOutcome.Unavailable -> {
                val preview = track.previewUrl ?: track.extra["previewUrl"]
                if (!preview.isNullOrBlank()) {
                    StreamResolutionResult.PreviewOnly(PlaybackCapability.PreviewOnly(preview))
                } else {
                    StreamResolutionResult.Unavailable
                }
            }
            is NetEaseStreamOutcome.RetryableError -> {
                StreamResolutionResult.RetryableError(streamOutcome.reason, streamOutcome.httpCode)
            }
        }
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        // Free trial tracks must NEVER be downloadable
        if (track.extra["isFreeTrial"] == "true") {
            return DownloadCapability.NotDownloadable
        }

        val fee = track.extra["fee"]?.toIntOrNull() ?: 0
        if (fee != 0) {
            return DownloadCapability.NotDownloadable
        }

        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]
            ?: resolveStream(track.providerTrackId)?.takeUnless { it.isFreeTrial }?.url

        if (stream.isNullOrBlank()) {
            return DownloadCapability.NotDownloadable
        }

        val artist = track.artist.trim().ifBlank { "Unknown Artist" }
        val title = track.title.trim().ifBlank { track.providerTrackId }
        val fileName = "$artist - $title.mp3"

        return DownloadCapability.Downloadable(
            sourceUrl = stream,
            fileName = fileName,
            totalBytes = null
        )
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]
            ?: resolveStream(track.providerTrackId)?.takeUnless { it.isFreeTrial }?.url

        return Result.Success(stream?.takeIf { it.isNotBlank() })
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> {
        val capability = getDownloadCapability(track)
        return when (capability) {
            is DownloadCapability.Downloadable -> Result.Success(
                DownloadInfo(
                    sourceUrl = capability.sourceUrl,
                    fileName = capability.fileName,
                    totalBytes = capability.totalBytes,
                    format = "audio/mpeg"
                )
            )
            else -> Result.Success(null)
        }
    }

    /**
     * Calls NetEase EAPI player endpoint to resolve direct CDN stream info.
     * Returns null if song is unavailable, VIP restricted without free distribution, or 404.
     */
    internal sealed interface NetEaseStreamOutcome {
        data class Resolved(val result: NetEaseStreamResult) : NetEaseStreamOutcome
        data object Unavailable : NetEaseStreamOutcome
        data class RetryableError(val reason: String? = null, val httpCode: Int? = null) : NetEaseStreamOutcome
    }

    internal suspend fun resolveStream(songId: String): NetEaseStreamResult? =
        (resolveStreamOutcome(songId) as? NetEaseStreamOutcome.Resolved)?.result

    internal suspend fun resolveStreamOutcome(songId: String): NetEaseStreamOutcome {
        return withContext(ioDispatcher) {
            try {
                val path = "/api/song/enhance/player/url/v1"
                val payloadJson = """{"ids":"[$songId]","level":"standard","encodeType":"mp3"}"""
                val encryptedHex = NetEaseCryptoUtil.buildEapiParams(path, payloadJson)

                val formBody = FormBody.Builder()
                    .add("params", encryptedHex)
                    .build()

                val request = Request.Builder()
                    .url(eapiBaseUrl)
                    .post(formBody)
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://music.163.com")
                    .header("Cookie", "os=pc; appver=2.9.7; osver=Microsoft-Windows-10; channel=netease;")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext if (resp.code == 403 || resp.code == 429 || resp.code >= 500) {
                            NetEaseStreamOutcome.RetryableError("NetEase HTTP ${resp.code}", resp.code)
                        } else {
                            NetEaseStreamOutcome.Unavailable
                        }
                    }
                    val respBytes = resp.body?.bytes()
                        ?: return@withContext NetEaseStreamOutcome.Unavailable
                    val decryptedJson = NetEaseCryptoUtil.decryptEapiResponse(respBytes)
                    if (decryptedJson.isBlank()) return@withContext NetEaseStreamOutcome.Unavailable

                    val root = gson.fromJson(decryptedJson, JsonObject::class.java)
                    val dataArray = root?.getAsJsonArray("data")
                        ?: return@withContext NetEaseStreamOutcome.Unavailable
                    if (dataArray.size() == 0 || !dataArray.get(0).isJsonObject) {
                        return@withContext NetEaseStreamOutcome.Unavailable
                    }

                    val item = dataArray.get(0).asJsonObject
                    val code = item.optInt("code", 0)
                    if (code != 200) return@withContext NetEaseStreamOutcome.Unavailable

                    val freeTrial = item.get("freeTrialInfo")
                    if (freeTrial != null && !freeTrial.isJsonNull) {
                        return@withContext NetEaseStreamOutcome.Unavailable
                    }

                    val url = item.optString("url")?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                        ?: return@withContext NetEaseStreamOutcome.Unavailable

                    NetEaseStreamOutcome.Resolved(NetEaseStreamResult(url = url, isFreeTrial = false))
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                NetEaseStreamOutcome.RetryableError(e.message)
            }
        }
    }

    internal suspend fun resolveStreamUrl(songId: String): String? {
        return resolveStream(songId)?.takeUnless { it.isFreeTrial }?.url
    }

    /**
     * Maps NetEase search song JsonObject to unified [ProviderTrack].
     */
    fun mapSearchSongToTrack(json: JsonObject): ProviderTrack? {
        val id = json.optString("id")?.trim() ?: return null
        if (id.isEmpty()) return null

        val name = json.optString("name")?.trim()?.ifBlank { "Unknown Title" } ?: "Unknown Title"

        var artist = "Unknown Artist"
        var providerArtistId: String? = null
        val artistsArray = json.getAsJsonArray("artists")
        if (artistsArray != null && artistsArray.size() > 0) {
            val names = mutableListOf<String>()
            for (i in 0 until artistsArray.size()) {
                val a = artistsArray.get(i)
                if (a.isJsonObject) {
                    val artistObj = a.asJsonObject
                    if (providerArtistId == null) {
                        providerArtistId = artistObj.optString("id")?.trim()
                            ?.takeIf { it.isNotBlank() && it != "0" }
                    }
                    artistObj.optString("name")?.takeIf { it.isNotBlank() }?.let { names.add(it) }
                }
            }
            if (names.isNotEmpty()) {
                artist = names.joinToString(", ")
            }
        }

        val albumObj = json.getAsJsonObject("album")
        val album = albumObj?.optString("name")?.takeIf { it.isNotBlank() }
        val providerAlbumId = albumObj?.optString("id")?.trim()
            ?.takeIf { it.isNotBlank() && it != "0" }
        val rawArtwork = albumObj?.optString("picUrl")
            ?: albumObj?.getAsJsonObject("artist")?.optString("img1v1Url")
        val artworkUrl = NetEaseCryptoUtil.upgradeArtworkUrl(rawArtwork)

        val durationMs = json.optLong("duration", 0L)
        val fee = json.optInt("fee", 0)

        val capabilities = if (fee == 0) {
            listOf("SEARCH", "METADATA", "STREAM")
        } else {
            listOf("SEARCH", "METADATA")
        }

        val extra = buildMap {
            put("fee", fee.toString())
            providerAlbumId?.let {
                put("albumId", it)
                put("album_id", it)
            }
            providerArtistId?.let {
                put("artistId", it)
                put("artist_id", it)
            }
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = id,
            title = name,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            previewUrl = null,
            extra = extra,
            streamUri = null,
            capabilities = capabilities,
            providerAlbumId = providerAlbumId,
            providerArtistId = providerArtistId
        )
    }

    companion object {
        private const val SEARCH_API_URL = "https://music.163.com/api/search/get"
        private const val SONG_DETAIL_API_URL = "https://music.163.com/api/song/detail"
        private const val EAPI_PLAYER_URL = "https://interface3.music.163.com/eapi/song/enhance/player/url/v1"
        private const val TRACK_CACHE_TTL_MS = 10 * 60 * 1000L
        private const val MAX_TRACK_CACHE_SIZE = 128
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        private fun JsonObject.optString(key: String): String? {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull) elem.asString else null
        }

        private fun JsonObject.optLong(key: String, default: Long = 0L): Long {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull) elem.asLong else default
        }

        private fun JsonObject.optInt(key: String, default: Int = 0): Int {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull) elem.asInt else default
        }
    }
}
