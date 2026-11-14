package com.arclune.data.lyrics

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.LyricsState
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.Gson
import com.google.gson.JsonObject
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
 * Fallback lyrics provider that queries the public Lyrics.ovh API.
 *
 * Endpoint: GET https://api.lyrics.ovh/v1/{artist}/{title}
 * Returns [LyricsState.Plain] on success, or [LyricsState.Unavailable] on 404 or network failure.
 */
@Singleton
open class OvhLyricsProvider @Inject constructor(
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

    internal var baseUrl: String = DEFAULT_BASE_URL

    companion object {
        const val ID = "ovh"
        const val DEFAULT_BASE_URL = "https://api.lyrics.ovh/v1"
        private const val USER_AGENT = "Arclune/1.0"
    }

    /**
     * Resolves plain lyrics for [track] using artist and title metadata.
     */
    open suspend fun getLyrics(track: ProviderTrack): LyricsState =
        getLyrics(artist = track.artist, title = track.title)

    /**
     * Resolves plain lyrics for the given [artist] and [title].
     */
    open suspend fun getLyrics(artist: String, title: String): LyricsState = withContext(ioDispatcher) {
        val trimmedArtist = artist.trim()
        val trimmedTitle = title.trim()

        if (trimmedArtist.isEmpty() || trimmedTitle.isEmpty()) {
            return@withContext LyricsState.Unavailable
        }

        try {
            val encodedArtist = URLEncoder.encode(trimmedArtist, StandardCharsets.UTF_8.name())
                .replace("+", "%20")
            val encodedTitle = URLEncoder.encode(trimmedTitle, StandardCharsets.UTF_8.name())
                .replace("+", "%20")
            val url = "$baseUrl/$encodedArtist/$encodedTitle"

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext LyricsState.Unavailable
                }

                val bodyString = response.body?.string() ?: return@withContext LyricsState.Unavailable
                val json = try {
                    gson.fromJson(bodyString, JsonObject::class.java)
                } catch (_: Exception) {
                    null
                } ?: return@withContext LyricsState.Unavailable

                val lyricsText = json.get("lyrics")?.takeIf { it.isJsonPrimitive }?.asString
                if (!lyricsText.isNullOrBlank()) {
                    LyricsState.Plain(lyricsText.replace("\r\n", "\n").trim())
                } else {
                    LyricsState.Unavailable
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            LyricsState.Unavailable
        }
    }

    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
        return try {
            val variants = metadata.searchVariants().take(2)
            for ((t, a) in variants) {
                val state = getLyrics(artist = a, title = t)
                // lyrics.ovh returns only a "lyrics" string: no track title,
                // artist, or duration. Never echo the query as the result's
                // identity (see YouTubeMusicSearchLyricsProvider.search).
                val candidates = state.toCandidates(
                    providerId = id,
                    title = "",
                    artist = "",
                    durationMs = 0L,
                    providerConfidence = 0.45f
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
}
