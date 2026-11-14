package com.arclune.data.discovery.audius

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
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native serverless Kotlin [MusicProvider] for the Audius decentralized catalog.
 *
 * Provides legal, open-access streaming and downloading of independent music
 * via Audius Discovery Node REST endpoints without requiring paid backend infrastructure.
 */
@Singleton
class AudiusMusicProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : MusicProvider {

    override val providerId: String = "audius"
    override val providerName: String = "Audius"

    private val trackCache = ConcurrentHashMap<String, ProviderTrack>()

    internal var baseApiUrl: String = BASE_API_URL

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.Success(emptyList())

        return withContext(ioDispatcher) {
            try {
                val boundedLimit = limit.coerceIn(1, 50)
                val encodedQuery = URLEncoder.encode(trimmed, StandardCharsets.UTF_8.name())
                val url = "$baseApiUrl/tracks/search?query=$encodedQuery&app_name=$APP_NAME"

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.Error(
                            IllegalStateException("Audius search failed: HTTP ${response.code}")
                        )
                    }

                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return@withContext Result.Success(emptyList())

                    val root = gson.fromJson(body, JsonObject::class.java)
                    val dataArray = root.getAsJsonArray("data") ?: return@withContext Result.Success(emptyList())

                    val tracks = mutableListOf<ProviderTrack>()
                    for (i in 0 until minOf(dataArray.size(), boundedLimit)) {
                        val elem = dataArray.get(i)
                        if (elem.isJsonObject) {
                            mapToProviderTrack(elem.asJsonObject)?.let { track ->
                                tracks.add(track)
                                trackCache[track.providerTrackId] = track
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

    override suspend fun getTrending(limit: Int): Result<List<ProviderTrack>> {
        return withContext(ioDispatcher) {
            try {
                val boundedLimit = limit.coerceIn(1, 50)
                val url = "$baseApiUrl/tracks/trending?app_name=$APP_NAME&limit=$boundedLimit"

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        return@withContext Result.Error(
                            IllegalStateException("Audius trending failed: HTTP ${response.code}")
                        )
                    }

                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return@withContext Result.Success(emptyList())

                    val root = gson.fromJson(body, JsonObject::class.java)
                    val dataArray = root.getAsJsonArray("data") ?: return@withContext Result.Success(emptyList())

                    val tracks = mutableListOf<ProviderTrack>()
                    for (i in 0 until dataArray.size()) {
                        val elem = dataArray.get(i)
                        if (elem.isJsonObject) {
                            mapToProviderTrack(elem.asJsonObject)?.let { track ->
                                tracks.add(track)
                                trackCache[track.providerTrackId] = track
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
        val trimmed = providerTrackId.trim()
        if (trimmed.isEmpty()) return Result.Success(null)

        trackCache[trimmed]?.let { return Result.Success(it) }

        return withContext(ioDispatcher) {
            try {
                val url = "$baseApiUrl/tracks/$trimmed?app_name=$APP_NAME"
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withContext Result.Success(null)
                    val body = response.body?.string().orEmpty()
                    if (body.isBlank()) return@withContext Result.Success(null)

                    val root = gson.fromJson(body, JsonObject::class.java)
                    val dataObj = root.getAsJsonObject("data") ?: return@withContext Result.Success(null)

                    val track = mapToProviderTrack(dataObj)
                    if (track != null) {
                        trackCache[track.providerTrackId] = track
                    }
                    Result.Success(track)
                }
            } catch (e: Exception) {
                Result.Error(e)
            }
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: "$baseApiUrl/tracks/${track.providerTrackId}/stream?app_name=$APP_NAME"

        return PlaybackCapability.FullPlayback(stream)
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        val isDownloadable = track.extra["isDownloadable"]?.toBooleanStrictOrNull() ?: true
        if (!isDownloadable) return DownloadCapability.NotDownloadable

        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: "$baseApiUrl/tracks/${track.providerTrackId}/stream?app_name=$APP_NAME"

        val artist = track.artist.trim().ifBlank { "Audius Artist" }
        val title = track.title.trim().ifBlank { track.providerTrackId }

        return DownloadCapability.Downloadable(
            sourceUrl = stream,
            fileName = "$artist - $title.mp3",
            totalBytes = null
        )
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        val stream = track.streamUri
            ?: track.extra["streamUri"]
            ?: "$baseApiUrl/tracks/${track.providerTrackId}/stream?app_name=$APP_NAME"
        return Result.Success(stream)
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> {
        val cap = getDownloadCapability(track)
        return if (cap is DownloadCapability.Downloadable) {
            Result.Success(
                DownloadInfo(
                    sourceUrl = cap.sourceUrl,
                    fileName = cap.fileName,
                    totalBytes = cap.totalBytes,
                    format = "audio/mpeg"
                )
            )
        } else {
            Result.Success(null)
        }
    }

    fun mapToProviderTrack(json: JsonObject): ProviderTrack? {
        val id = json.optString("id") ?: json.optLong("track_id", 0L).takeIf { it > 0 }?.toString() ?: return null
        val title = json.optString("title")?.trim()?.ifBlank { "Unknown Title" } ?: "Unknown Title"

        val userObj = json.getAsJsonObject("user")
        val artist = userObj?.optString("name")?.trim()?.ifBlank {
            userObj.optString("handle")?.trim()
        } ?: "Unknown Artist"

        val durationSec = json.optLong("duration", 0L)
        val durationMs = durationSec * 1000L

        val artworkObj = json.getAsJsonObject("artwork")
        val artworkUrl = artworkObj?.optString("480x480")
            ?: artworkObj?.optString("1000x1000")
            ?: artworkObj?.optString("150x150")

        val streamUrl = "$baseApiUrl/tracks/$id/stream?app_name=$APP_NAME"
        val isDownloadable = json.optBoolean("is_downloadable", true)
        val genre = json.optString("genre")
        val license = json.optString("license")

        val extra = buildMap {
            put("streamUri", streamUrl)
            put("streamUrl", streamUrl)
            put("audioUrl", streamUrl)
            put("isDownloadable", isDownloadable.toString())
            genre?.let { put("genre", it) }
            license?.let { put("license", it) }
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = id,
            title = title,
            artist = artist,
            album = genre,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            previewUrl = streamUrl,
            extra = extra,
            streamUri = streamUrl,
            capabilities = listOf("SEARCH", "METADATA", "STREAM")
        )
    }

    companion object {
        private const val BASE_API_URL = "https://discoveryprovider.audius.co/v1"
        private const val APP_NAME = "Arclune"
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12) Arclune/1.0"

        private fun JsonObject.optString(key: String): String? {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull) elem.asString else null
        }

        private fun JsonObject.optLong(key: String, default: Long = 0L): Long {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull) elem.asLong else default
        }

        private fun JsonObject.optBoolean(key: String, default: Boolean = false): Boolean {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull) elem.asBoolean else default
        }
    }
}
