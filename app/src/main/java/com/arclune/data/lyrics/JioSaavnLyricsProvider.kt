package com.arclune.data.lyrics

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.discovery.jiosaavn.DesDecoderUtil
import com.arclune.domain.model.LyricsState
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native fallback lyrics provider for JioSaavn.
 *
 * Primary: Queries the wrapper endpoint (e.g., /lyrics?id={providerTrackId}).
 * Fallback: Direct JioSaavn API query (__call=lyrics.getLyrics).
 * Always returns [LyricsState.Plain] or [LyricsState.Unavailable].
 */
@Singleton
open class JioSaavnLyricsProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : LyricsProvider {

    override val id: String = ID

    // Secondary test constructors
    constructor() : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build(),
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    constructor(gson: Gson, ioDispatcher: CoroutineDispatcher) : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build(),
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    internal var wrapperBaseUrl: String = DEFAULT_WRAPPER_BASE_URL
    internal var nativeBaseUrl: String = DEFAULT_NATIVE_BASE_URL

    companion object {
        const val ID = "jiosaavn"
        const val DEFAULT_WRAPPER_BASE_URL = "http://10.0.2.2:8080"
        const val DEFAULT_NATIVE_BASE_URL = "https://www.jiosaavn.com/api.php"
        private const val USER_AGENT = "Arclune/1.0"
    }

    /**
     * Resolves plain lyrics for the given JioSaavn [providerTrackId].
     */
    open suspend fun getLyrics(providerTrackId: String): LyricsState = withContext(ioDispatcher) {
        val trimmedId = providerTrackId.trim()
        if (trimmedId.isEmpty()) {
            return@withContext LyricsState.Unavailable
        }

        // 1. Try querying wrapper endpoint: /lyrics?id={providerTrackId}
        val wrapperLyrics = queryWrapperEndpoint(trimmedId)
        if (wrapperLyrics != null) {
            return@withContext LyricsState.Plain(wrapperLyrics)
        }

        // 2. Fallback to direct JioSaavn API if wrapper is unavailable or returns no lyrics
        val nativeLyrics = queryNativeJioSaavnApi(trimmedId)
        if (nativeLyrics != null) {
            return@withContext LyricsState.Plain(nativeLyrics)
        }

        LyricsState.Unavailable
    }

    /**
     * Exact-ID candidate lookup. Only fires when the track carries a
     * JioSaavn provider id (search optimization); never a blind text search.
     *
     * Phase 1.4: the provider gate is strict — a null/foreign provider never
     * reaches the lyrics API. Otherwise any non-blank track id (e.g. a device
     * song id) would query lyrics for an unrelated id, and the echoed
     * identity would validate vacuously as the requested song.
     */
    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
        return try {
            val trackId = metadata.providerTrackId?.takeIf { it.isNotBlank() }
                ?: return emptyList()
            if (!metadata.provider.equals("jiosaavn", ignoreCase = true) &&
                !metadata.provider.equals("jio", ignoreCase = true)
            ) return emptyList()
            val state = getLyrics(trackId)
            state.toCandidates(
                providerId = id,
                title = metadata.title,
                artist = metadata.artist,
                durationMs = metadata.durationMs,
                providerTrackId = trackId,
                providerConfidence = 0.7f
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun queryWrapperEndpoint(trackId: String): String? {
        return try {
            val urlBuilder = wrapperBaseUrl.toHttpUrlOrNull()?.newBuilder() ?: return null
            val url = urlBuilder
                .addPathSegment("lyrics")
                .addQueryParameter("id", trackId)
                .build()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json, text/plain, */*")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string()?.trim() ?: return null
                if (body.isEmpty()) return null

                // Attempt JSON extraction first
                try {
                    val json = gson.fromJson(body, JsonObject::class.java)
                    if (json != null) {
                        val rawLyrics = when {
                            json.has("lyrics") -> json.get("lyrics")?.asString
                            json.has("data") -> {
                                val dataElem = json.get("data")
                                if (dataElem != null && dataElem.isJsonObject) {
                                    dataElem.asJsonObject.get("lyrics")?.asString
                                } else {
                                    dataElem?.asString
                                }
                            }
                            else -> null
                        }
                        if (!rawLyrics.isNullOrBlank()) {
                            return cleanLyricsText(rawLyrics)
                        }
                    }
                } catch (_: Exception) {
                    // Not valid JSON, treat as raw plain text
                }

                // If not JSON or no lyrics field found, check if body is plain text
                if (!body.startsWith("{") && !body.startsWith("<")) {
                    cleanLyricsText(body)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun queryNativeJioSaavnApi(trackId: String): String? {
        return try {
            val urlBuilder = nativeBaseUrl.toHttpUrlOrNull()?.newBuilder() ?: return null
            val url = urlBuilder
                .addQueryParameter("__call", "lyrics.getLyrics")
                .addQueryParameter("lyrics_id", trackId)
                .addQueryParameter("_format", "json")
                .addQueryParameter("api_version", "4")
                .addQueryParameter("ctx", "web6dot0")
                .build()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) return null
                val body = resp.body?.string() ?: return null
                val json = gson.fromJson(body, JsonObject::class.java) ?: return null
                val rawLyrics = json.get("lyrics")?.asString ?: return null
                cleanLyricsText(rawLyrics)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun cleanLyricsText(raw: String): String? {
        val sanitized = raw
            .replace("<br>", "\n")
            .replace("<br/>", "\n")
            .replace("<br />", "\n")
        val decoded = try {
            DesDecoderUtil.decodeHtmlEntities(sanitized)
        } catch (_: Exception) {
            sanitized
        }
        return decoded.trim().takeIf { it.isNotBlank() }
    }
}
