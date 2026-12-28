package com.arclune.data.discovery.kugou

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native serverless Kotlin [MusicProvider] for KuGou Music.
 *
 * Executes client-side HTTP calls via [OkHttpClient] and resolves audio streams natively
 * using KuGou mobile gateway and song info endpoints.
 *
 * Direct CDN streams are resolved and formatted for immediate consumption
 * by AndroidX Media3 / ExoPlayer.
 */
@Singleton
class KuGouMusicProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : MusicProvider, PagedTrackSearchCapable, TypedStreamResolutionCapable {

    override val providerId: String = PROVIDER_ID
    override val providerName: String = "KuGou Music"

    internal var searchBaseUrl: String = SEARCH_API_URL
    internal var searchFallbackUrl: String = SEARCH_FALLBACK_URL
    internal var songInfoBaseUrl: String = SONG_INFO_API_URL
    internal var songInfoFallbackUrl: String = SONG_INFO_FALLBACK_URL

    // Secondary constructors for testing convenience
    constructor() : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build(),
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    constructor(gson: Gson, ioDispatcher: CoroutineDispatcher) : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build(),
        gson = gson,
        ioDispatcher = ioDispatcher
    )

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
        val boundedLimit = limit.coerceIn(1, 50)
        val pageNumber = when (cursor) {
            null -> 1
            is CatalogCursor.Page -> cursor.page.coerceAtLeast(1)
            is CatalogCursor.Offset -> (cursor.offset.coerceAtLeast(0) / boundedLimit) + 1
            else -> return CatalogResult.Unsupported(providerId, "searchTracksPage")
        }
        val trimmedQuery = query.trim()
        if (trimmedQuery.isEmpty()) return CatalogResult.Success(CatalogPage(emptyList()))

        return withContext(ioDispatcher) {
            try {
                val encoded = try {
                    URLEncoder.encode(trimmedQuery, StandardCharsets.UTF_8.name())
                } catch (_: Exception) {
                    trimmedQuery
                }

                val primaryUrl = "$searchBaseUrl?format=json&keyword=$encoded&page=$pageNumber&pagesize=$boundedLimit&showtype=1"
                var outcome = executeGetOutcome(primaryUrl)

                if (outcome !is KuGouHttpOutcome.Success && searchFallbackUrl.isNotBlank()) {
                    val fallbackUrl = "$searchFallbackUrl?format=json&keyword=$encoded&page=$pageNumber&pagesize=$boundedLimit&showtype=1"
                    outcome = executeGetOutcome(fallbackUrl)
                }

                val bodyString = when (outcome) {
                    is KuGouHttpOutcome.Success -> outcome.body
                    is KuGouHttpOutcome.Error -> return@withContext CatalogResult.Error(
                        providerId,
                        outcome.reason ?: "KuGou search failed"
                    )
                }

                if (bodyString.isBlank()) {
                    return@withContext CatalogResult.Success(CatalogPage(emptyList()))
                }

                val jsonRoot = gson.fromJson(bodyString, JsonObject::class.java)
                val dataObj = jsonRoot?.getAsJsonObject("data")
                val total = dataObj?.get("total")?.takeIf { !it.isJsonNull }?.asInt
                val infoArray = dataObj?.getAsJsonArray("info")
                    ?: return@withContext CatalogResult.Success(CatalogPage(emptyList()))

                val rawCount = infoArray.size()
                val tracks = mutableListOf<ProviderTrack>()
                for (i in 0 until rawCount) {
                    val itemElement = infoArray.get(i)
                    if (itemElement.isJsonObject) {
                        mapSearchSongToTrack(itemElement.asJsonObject)?.let { track ->
                            tracks.add(track)
                        }
                    }
                }

                val fetchedSoFar = (pageNumber - 1) * boundedLimit + rawCount
                val hasMore = rawCount > 0 && if (total != null && total > 0) {
                    fetchedSoFar < total
                } else {
                    rawCount >= boundedLimit
                }
                CatalogResult.Success(
                    CatalogPage(
                        items = tracks,
                        nextCursor = if (hasMore) CatalogCursor.Page(pageNumber + 1) else null,
                        totalCount = total?.takeIf { it > 0 },
                        hasMore = hasMore
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CatalogResult.Error(providerId, e.message ?: "KuGou search failed", e)
            }
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        val trimmedId = providerTrackId.trim()
        if (trimmedId.isEmpty()) {
            return Result.Success(null)
        }

        return withContext(ioDispatcher) {
            try {
                val primaryUrl = "$songInfoBaseUrl?cmd=playInfo&hash=$trimmedId"
                var outcome = executeGetOutcome(primaryUrl)

                if (outcome !is KuGouHttpOutcome.Success && songInfoFallbackUrl.isNotBlank()) {
                    val fallbackUrl = "$songInfoFallbackUrl?cmd=playInfo&hash=$trimmedId"
                    outcome = executeGetOutcome(fallbackUrl)
                }

                val bodyString = when (outcome) {
                    is KuGouHttpOutcome.Success -> outcome.body
                    is KuGouHttpOutcome.Error -> return@withContext Result.Error(
                        java.io.IOException(outcome.reason ?: "KuGou getTrack failed")
                    )
                }

                if (bodyString.isBlank()) {
                    return@withContext Result.Success(null)
                }

                val root = gson.fromJson(bodyString, JsonObject::class.java)
                val errCode = root?.optInt("errcode", -1) ?: -1
                if (errCode != 0) {
                    return@withContext Result.Success(null)
                }

                val title = root.optString("songName")?.trim()
                    ?: root.optString("fileName")?.trim()
                    ?: "Unknown Title"

                val artist = root.optString("singerName")?.trim()
                    ?: root.optString("author_name")?.trim()
                    ?: "Unknown Artist"

                val album = root.optString("album_name")?.takeIf { it.isNotBlank() }
                val albumId = (root.optString("albumid") ?: root.optString("req_albumid"))
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && it != "0" }
                val artistId = (root.optString("singerId")
                    ?: root.optString("singerid")
                    ?: root.optString("author_id")
                    ?: root.optString("AuthorId"))
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && it != "0" }

                val rawImg = root.optString("album_img") ?: root.optString("imgUrl")
                val artworkUrl = formatArtworkUrl(rawImg)

                val durationSec = root.optLong("timeLength", 0L)
                val durationMs = durationSec * 1000L

                val directUrl = root.optString("url")?.takeIf { it.isNotBlank() }
                var streamUrl = directUrl?.let { upgradeToHttps(it) }

                if (streamUrl.isNullOrBlank()) {
                    val backupArray = root.getAsJsonArray("backup_url")
                    if (backupArray != null && backupArray.size() > 0) {
                        for (j in 0 until backupArray.size()) {
                            val candidate = backupArray.get(j)?.asString
                            if (!candidate.isNullOrBlank()) {
                                streamUrl = upgradeToHttps(candidate)
                                break
                            }
                        }
                    }
                }

                val isPlayable = !streamUrl.isNullOrBlank()
                val capabilities = if (isPlayable) {
                    listOf("SEARCH", "METADATA", "STREAM")
                } else {
                    listOf("SEARCH", "METADATA")
                }

                val extra = buildMap {
                    streamUrl?.let {
                        put("streamUri", it)
                        put("streamUrl", it)
                        put("audioUrl", it)
                    }
                    albumId?.let {
                        put("albumId", it)
                        put("album_id", it)
                    }
                    artistId?.let {
                        put("artistId", it)
                        put("artist_id", it)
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
                    streamUri = streamUrl,
                    capabilities = capabilities,
                    providerAlbumId = albumId,
                    providerArtistId = artistId
                )

                Result.Success(track)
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
        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]

        if (!stream.isNullOrBlank()) {
            return StreamResolutionResult.Success(PlaybackCapability.FullPlayback(stream))
        }

        return when (val outcome = resolveStreamUrlOutcome(track.providerTrackId)) {
            is KuGouStreamOutcome.Resolved ->
                StreamResolutionResult.Success(PlaybackCapability.FullPlayback(outcome.url))
            KuGouStreamOutcome.Unavailable -> StreamResolutionResult.Unavailable
            is KuGouStreamOutcome.RetryableError ->
                StreamResolutionResult.RetryableError(outcome.reason, outcome.httpCode)
        }
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]
            ?: resolveStreamUrl(track.providerTrackId)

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
            ?: resolveStreamUrl(track.providerTrackId)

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
     * Resolves the direct audio stream URL for a KuGou track hash.
     * Returns null if song is unavailable, VIP restricted without free distribution, or error.
     */
    internal sealed interface KuGouStreamOutcome {
        data class Resolved(val url: String) : KuGouStreamOutcome
        data object Unavailable : KuGouStreamOutcome
        data class RetryableError(val reason: String? = null, val httpCode: Int? = null) : KuGouStreamOutcome
    }

    internal suspend fun resolveStreamUrl(hash: String): String? =
        (resolveStreamUrlOutcome(hash) as? KuGouStreamOutcome.Resolved)?.url

    internal suspend fun resolveStreamUrlOutcome(hash: String): KuGouStreamOutcome {
        val trimmed = hash.trim()
        if (trimmed.isEmpty()) return KuGouStreamOutcome.Unavailable

        return withContext(ioDispatcher) {
            try {
                val primaryUrl = "$songInfoBaseUrl?cmd=playInfo&hash=$trimmed"
                var outcome = executeGetOutcome(primaryUrl)

                if (outcome !is KuGouHttpOutcome.Success && songInfoFallbackUrl.isNotBlank()) {
                    val fallbackUrl = "$songInfoFallbackUrl?cmd=playInfo&hash=$trimmed"
                    outcome = executeGetOutcome(fallbackUrl)
                }

                val bodyString = when (outcome) {
                    is KuGouHttpOutcome.Success -> outcome.body
                    is KuGouHttpOutcome.Error -> return@withContext KuGouStreamOutcome.RetryableError(
                        reason = outcome.reason,
                        httpCode = outcome.httpCode
                    )
                }

                if (bodyString.isBlank()) return@withContext KuGouStreamOutcome.Unavailable

                val root = gson.fromJson(bodyString, JsonObject::class.java)
                val errCode = root?.optInt("errcode", -1) ?: -1
                if (errCode != 0) return@withContext KuGouStreamOutcome.Unavailable

                val direct = root.optString("url")?.takeIf { it.isNotBlank() }
                var chosenUrl = direct?.let { upgradeToHttps(it) }

                if (chosenUrl.isNullOrBlank()) {
                    val backupArray = root.getAsJsonArray("backup_url")
                    if (backupArray != null && backupArray.size() > 0) {
                        for (j in 0 until backupArray.size()) {
                            val candidate = backupArray.get(j)?.asString
                            if (!candidate.isNullOrBlank()) {
                                chosenUrl = upgradeToHttps(candidate)
                                break
                            }
                        }
                    }
                }

                if (!chosenUrl.isNullOrBlank()) {
                    KuGouStreamOutcome.Resolved(chosenUrl)
                } else {
                    KuGouStreamOutcome.Unavailable
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                KuGouStreamOutcome.RetryableError(reason = e.message)
            }
        }
    }

    /**
     * Maps KuGou search song JsonObject to unified [ProviderTrack].
     * If the main hash is VIP, scans `group` for an alternative free version.
     */
    fun mapSearchSongToTrack(json: JsonObject): ProviderTrack? {
        val mainHash = json.optString("hash")?.trim() ?: return null
        if (mainHash.isEmpty()) return null

        val name = json.optString("songname")?.trim()?.ifBlank { "Unknown Title" } ?: "Unknown Title"
        val singer = json.optString("singername")?.trim()?.ifBlank { "Unknown Artist" } ?: "Unknown Artist"
        val albumName = json.optString("album_name")?.takeIf { it.isNotBlank() }
        val albumId = json.optString("album_id")?.trim()?.takeIf { it.isNotBlank() && it != "0" }
        val artistId = (json.optString("singerid")
            ?: json.optString("singerId")
            ?: json.optString("author_id")
            ?: json.optString("AuthorId"))
            ?.trim()
            ?.takeIf { it.isNotBlank() && it != "0" }
        val durationSec = json.optLong("duration", 0L)

        val privilege = json.optInt("privilege", 0)
        val payType = json.optInt("pay_type", 0)

        var chosenHash = mainHash
        var isPlayable = (privilege == 0 && payType == 0)

        // Check group array for a free alternative if main hit is VIP restricted
        if (!isPlayable) {
            val groupArray = json.getAsJsonArray("group")
            if (groupArray != null && groupArray.size() > 0) {
                for (i in 0 until groupArray.size()) {
                    val el = groupArray.get(i)
                    if (el.isJsonObject) {
                        val gObj = el.asJsonObject
                        val gPriv = gObj.optInt("privilege", -1)
                        val gPay = gObj.optInt("pay_type", -1)
                        val gHash = gObj.optString("hash")?.trim()
                        if (!gHash.isNullOrBlank() && (gPriv == 0 || gPay == 0)) {
                            chosenHash = gHash
                            isPlayable = true
                            break
                        }
                    }
                }
            }
        }

        val rawCover = json.getAsJsonObject("trans_param")?.optString("union_cover")
        val artworkUrl = formatArtworkUrl(rawCover)

        val capabilities = if (isPlayable) {
            listOf("SEARCH", "METADATA", "STREAM")
        } else {
            listOf("SEARCH", "METADATA")
        }

        val extra = buildMap {
            put("privilege", privilege.toString())
            put("payType", payType.toString())
            put("mainHash", mainHash)
            albumId?.let {
                put("albumId", it)
                put("album_id", it)
            }
            artistId?.let {
                put("artistId", it)
                put("artist_id", it)
            }
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = chosenHash,
            title = name,
            artist = singer,
            album = albumName,
            artworkUrl = artworkUrl,
            durationMs = durationSec * 1000L,
            previewUrl = null,
            extra = extra,
            streamUri = null,
            capabilities = capabilities,
            providerAlbumId = albumId,
            providerArtistId = artistId
        )
    }

    private sealed interface KuGouHttpOutcome {
        data class Success(val body: String) : KuGouHttpOutcome
        data class Error(val reason: String? = null, val httpCode: Int? = null) : KuGouHttpOutcome
    }

    private fun executeGetOutcome(url: String): KuGouHttpOutcome {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .get()
            .build()

        return try {
            okHttpClient.newCall(request).execute().use { resp ->
                if (resp.isSuccessful) {
                    KuGouHttpOutcome.Success(resp.body?.string().orEmpty())
                } else {
                    KuGouHttpOutcome.Error("KuGou HTTP ${resp.code}", resp.code)
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            KuGouHttpOutcome.Error(e.message)
        }
    }

    companion object {
        const val PROVIDER_ID = "kugou"

        private const val SEARCH_API_URL = "https://mobileservice.kugou.com/api/v3/search/song"
        private const val SEARCH_FALLBACK_URL = "http://mobilecdn.kugou.com/api/v3/search/song"
        private const val SONG_INFO_API_URL = "https://m.kugou.com/app/i/getSongInfo.php"
        private const val SONG_INFO_FALLBACK_URL = "http://m.kugou.com/app/i/getSongInfo.php"

        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 12; Pixel 6) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"

        fun formatArtworkUrl(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val formatted = raw.replace("{size}", "400")
            return upgradeToHttps(formatted)
        }

        fun upgradeToHttps(url: String?): String? {
            if (url.isNullOrBlank()) return null
            return if (url.startsWith("http://")) {
                url.replaceFirst("http://", "https://")
            } else {
                url
            }
        }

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
