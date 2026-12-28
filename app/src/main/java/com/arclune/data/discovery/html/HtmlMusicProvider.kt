package com.arclune.data.discovery.html

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Generic [MusicProvider] implementation that consumes HTML search result pages.
 *
 * Responsibilities:
 * - Constructs search requests using external [HtmlMusicProviderConfig].
 * - Executes requests with shared [OkHttpClient].
 * - Parses results via [HtmlMusicParser].
 * - Converts results into domain [ProviderTrack] models with stable identity.
 * - Enforces authorized capability semantics (streaming vs. downloading).
 * - Isolates failures without throwing unhandled exceptions.
 */
class HtmlMusicProvider @Inject constructor(
    val config: HtmlMusicProviderConfig,
    private val okHttpClient: OkHttpClient,
    private val parser: HtmlMusicParser,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : MusicProvider {

    override val providerId: String = config.providerId
    override val providerName: String = config.providerName

    /** Bounded LRU in-memory track cache per session to resolve [getTrack] */
    private val trackCache: MutableMap<String, ProviderTrack> = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, ProviderTrack>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProviderTrack>?): Boolean =
                size > MAX_TRACK_CACHE_ENTRIES
        }
    )

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> = withContext(ioDispatcher) {
        try {
            val urlBuilder = config.searchUrl.newBuilder()
            config.defaultQueryParams.forEach { (key, value) ->
                urlBuilder.addQueryParameter(key, value)
            }
            urlBuilder.addQueryParameter(config.queryParameterName, query)
            val requestUrl = urlBuilder.build()
            android.util.Log.d(TAG, "Search query received: '$query' -> URL: $requestUrl")

            val requestBuilder = Request.Builder()
                .url(requestUrl)
                .header("User-Agent", USER_AGENT)
                .get()

            config.customHeaders.forEach { (key, value) ->
                requestBuilder.header(key, value)
            }

            val request = requestBuilder.build()

            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.Error(
                        IOException("HTML provider search failed: HTTP ${response.code} ${response.message}")
                    )
                }

                val body = response.body?.string()
                if (body.isNullOrBlank()) {
                    return@withContext Result.Success(emptyList())
                }

                val parsedResults = parser.parse(body, config)
                val tracks = parsedResults.take(limit).map { parsed ->
                    val trackId = parsed.providerTrackId
                        ?: computeStableId(parsed.resourceUrl ?: "${parsed.artist}:${parsed.title}")

                    val extra = buildMap {
                        parsed.resourceUrl?.let {
                            put("resourceUrl", it)
                            if (config.allowStreaming) {
                                put("streamUri", it)
                                put("streamUrl", it)
                                put("audioUrl", it)
                            }
                        }
                        parsed.detailUrl?.let { put("detailUrl", it) }
                    }

                    ProviderTrack(
                        providerId = config.providerId,
                        providerTrackId = trackId,
                        title = parsed.title,
                        artist = parsed.artist ?: "Unknown Artist",
                        album = parsed.album,
                        artworkUrl = parsed.artworkUrl,
                        durationMs = parsed.durationMs ?: 0L,
                        previewUrl = if (config.allowStreaming) parsed.resourceUrl else null,
                        extra = extra,
                        streamUri = if (config.allowStreaming) parsed.resourceUrl else null,
                        capabilities = if (config.allowStreaming && parsed.resourceUrl != null) {
                            listOf("SEARCH", "METADATA", "STREAM")
                        } else {
                            listOf("SEARCH", "METADATA")
                        }
                    )
                }

                // Cache tracks for getTrack resolution
                tracks.forEach { trackCache[it.providerTrackId] = it }

                Result.Success(tracks)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Error(e)
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = withContext(ioDispatcher) {
        Result.Success(trackCache[providerTrackId])
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        if (!config.allowStreaming) {
            return PlaybackCapability.NotPlayable
        }
        val resourceUrl = track.extra["resourceUrl"]
        return if (!resourceUrl.isNullOrBlank()) {
            PlaybackCapability.FullPlayback(resourceUrl)
        } else {
            PlaybackCapability.NotPlayable
        }
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        // Enforce Phase 5 & Phase 12 semantics:
        // A discovered media resource URL is NEVER automatically authorized for downloading.
        // Downloading is only enabled if explicitly configured and permitted by the provider contract.
        if (!config.allowDownloading) {
            return DownloadCapability.NotDownloadable
        }
        val resourceUrl = track.extra["resourceUrl"]
        return if (!resourceUrl.isNullOrBlank()) {
            DownloadCapability.Downloadable(
                sourceUrl = resourceUrl,
                fileName = "${track.artist} - ${track.title}.mp3"
            )
        } else {
            DownloadCapability.NotDownloadable
        }
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = withContext(ioDispatcher) {
        if (!config.allowStreaming) {
            return@withContext Result.Success(null)
        }
        Result.Success(track.extra["resourceUrl"])
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> = withContext(ioDispatcher) {
        if (!config.allowDownloading) {
            return@withContext Result.Success(null)
        }
        val resourceUrl = track.extra["resourceUrl"]
        if (resourceUrl.isNullOrBlank()) {
            return@withContext Result.Success(null)
        }
        Result.Success(
            DownloadInfo(
                sourceUrl = resourceUrl,
                fileName = "${track.artist} - ${track.title}.mp3"
            )
        )
    }

    private fun computeStableId(seed: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(seed.toByteArray(StandardCharsets.UTF_8))
            hash.joinToString("") { "%02x".format(it) }.take(16)
        } catch (_: Exception) {
            seed.hashCode().toString()
        }
    }

    companion object {
        private const val MAX_TRACK_CACHE_ENTRIES = 256
        private const val TAG = "HtmlMusicProvider"
        private const val USER_AGENT = "Arclune/1.0 (Android; Offline-First Audio)"
    }
}
