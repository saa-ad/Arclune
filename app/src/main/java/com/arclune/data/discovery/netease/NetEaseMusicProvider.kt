package com.arclune.data.discovery.netease

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.Gson
import com.google.gson.JsonObject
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
) : MusicProvider {

    override val providerId: String = "netease"
    override val providerName: String = "NetEase Cloud Music"

    private val trackCache = ConcurrentHashMap<String, ProviderTrack>()

    internal var searchBaseUrl: String = SEARCH_API_URL
    internal var songDetailBaseUrl: String = SONG_DETAIL_API_URL
    internal var eapiBaseUrl: String = EAPI_PLAYER_URL

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) {
            return Result.Success(emptyList())
        }

        return withContext(ioDispatcher) {
            try {
                val boundedLimit = limit.coerceIn(1, 50)
                val formBody = FormBody.Builder()
                    .add("s", trimmedQuery)
                    .add("type", "1")
                    .add("offset", "0")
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
                        return@withContext Result.Error(
                            IllegalStateException("Upstream NetEase search returned HTTP ${resp.code}")
                        )
                    }

                    val bodyString = resp.body?.string() ?: ""
                    if (bodyString.isBlank()) {
                        return@withContext Result.Success(emptyList())
                    }

                    val jsonRoot = gson.fromJson(bodyString, JsonObject::class.java)
                    val resultObj = jsonRoot?.getAsJsonObject("result")
                    val songsArray = resultObj?.getAsJsonArray("songs")
                        ?: return@withContext Result.Success(emptyList())

                    val tracks = mutableListOf<ProviderTrack>()
                    for (i in 0 until songsArray.size()) {
                        val itemElement = songsArray.get(i)
                        if (itemElement.isJsonObject) {
                            mapSearchSongToTrack(itemElement.asJsonObject)?.let { track ->
                                tracks.add(track)
                            }
                        }
                    }

                    Result.Success(tracks)
                }
            } catch (e: Exception) {
                Result.Error(e)
            }
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        val trimmedId = providerTrackId.trim()
        if (trimmedId.isEmpty()) {
            return Result.Success(null)
        }

        trackCache[trimmedId]?.let { return Result.Success(it) }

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
                                            a.asJsonObject.optString("name")?.takeIf { it.isNotBlank() }?.let { names.add(it) }
                                        }
                                    }
                                    if (names.isNotEmpty()) {
                                        artist = names.joinToString(", ")
                                    }
                                }

                                val albumObj = s.getAsJsonObject("album")
                                album = albumObj?.optString("name")?.takeIf { it.isNotBlank() }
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
                    capabilities = capabilities
                )

                trackCache[trimmedId] = track
                Result.Success(track)
            } catch (e: Exception) {
                Result.Error(e)
            }
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        if (track.extra["isFreeTrial"] == "true") {
            val preview = track.previewUrl ?: track.extra["previewUrl"] ?: track.extra["streamUri"]
            return if (!preview.isNullOrBlank()) PlaybackCapability.PreviewOnly(preview) else PlaybackCapability.NotPlayable
        }

        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]

        if (!stream.isNullOrBlank()) {
            return PlaybackCapability.FullPlayback(stream)
        }

        // Lazy resolution via EAPI if not yet resolved
        val streamResult = resolveStream(track.providerTrackId)
        return when {
            streamResult == null -> {
                val preview = track.previewUrl ?: track.extra["previewUrl"]
                if (!preview.isNullOrBlank()) PlaybackCapability.PreviewOnly(preview) else PlaybackCapability.NotPlayable
            }
            streamResult.isFreeTrial -> PlaybackCapability.PreviewOnly(streamResult.url)
            else -> PlaybackCapability.FullPlayback(streamResult.url)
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
    internal suspend fun resolveStream(songId: String): NetEaseStreamResult? {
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
                    if (!resp.isSuccessful) return@withContext null
                    val respBytes = resp.body?.bytes() ?: return@withContext null
                    val decryptedJson = NetEaseCryptoUtil.decryptEapiResponse(respBytes)
                    if (decryptedJson.isBlank()) return@withContext null

                    val root = gson.fromJson(decryptedJson, JsonObject::class.java)
                    val dataArray = root?.getAsJsonArray("data") ?: return@withContext null
                    if (dataArray.size() == 0 || !dataArray.get(0).isJsonObject) return@withContext null

                    val item = dataArray.get(0).asJsonObject
                    val code = item.optInt("code", 0)
                    if (code != 200) return@withContext null

                    val freeTrial = item.get("freeTrialInfo")
                    if (freeTrial != null && !freeTrial.isJsonNull) {
                        return@withContext null
                    }

                    val url = item.optString("url")?.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                        ?: return@withContext null

                    NetEaseStreamResult(url = url, isFreeTrial = false)
                }
            } catch (_: Exception) {
                null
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
        val artistsArray = json.getAsJsonArray("artists")
        if (artistsArray != null && artistsArray.size() > 0) {
            val names = mutableListOf<String>()
            for (i in 0 until artistsArray.size()) {
                val a = artistsArray.get(i)
                if (a.isJsonObject) {
                    a.asJsonObject.optString("name")?.takeIf { it.isNotBlank() }?.let { names.add(it) }
                }
            }
            if (names.isNotEmpty()) {
                artist = names.joinToString(", ")
            }
        }

        val albumObj = json.getAsJsonObject("album")
        val album = albumObj?.optString("name")?.takeIf { it.isNotBlank() }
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
            albumObj?.optString("id")?.let { put("albumId", it) }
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
            capabilities = capabilities
        )
    }

    companion object {
        private const val SEARCH_API_URL = "https://music.163.com/api/search/get"
        private const val SONG_DETAIL_API_URL = "https://music.163.com/api/song/detail"
        private const val EAPI_PLAYER_URL = "https://interface3.music.163.com/eapi/song/enhance/player/url/v1"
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
