package com.arclune.data.lyrics

import com.arclune.BuildConfig
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.LyricsState
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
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
 * Native fallback lyrics provider for Jamendo.
 *
 * Query: GET https://api.jamendo.com/v3.0/tracks/?client_id=YOUR_CLIENT_ID&id={providerTrackId}&format=json&include=lyrics
 * Extracts the lyrics string and returns [LyricsState.Plain].
 */
@Singleton
open class JamendoLyricsProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : LyricsProvider {

    override val id: String = ID

    // Test constructors
    constructor() : this(
        okHttpClient = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build(),
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    constructor(
        okHttpClient: OkHttpClient,
        gson: Gson,
        clientId: String,
        ioDispatcher: CoroutineDispatcher
    ) : this(okHttpClient, gson, ioDispatcher) {
        this.clientId = clientId
    }

    internal var clientId: String = BuildConfig.JAMENDO_CLIENT_ID
    internal var baseUrl: String = BASE_URL

    companion object {
        const val ID = "jamendo"
        const val BASE_URL = "https://api.jamendo.com/v3.0/tracks/"
        private const val USER_AGENT = "Arclune/1.0"
    }

    private data class JamendoResponse(
        @SerializedName("results") val results: List<JamendoTrackLyricsDto>? = null
    )

    private data class JamendoTrackLyricsDto(
        @SerializedName("id") val id: String? = null,
        @SerializedName("lyrics") val lyrics: String? = null
    )

    /**
     * Resolves plain lyrics for the given Jamendo [providerTrackId].
     */
    open suspend fun getLyrics(providerTrackId: String): LyricsState = withContext(ioDispatcher) {
        val trimmedId = providerTrackId.trim()
        if (trimmedId.isEmpty()) {
            return@withContext LyricsState.Unavailable
        }

        try {
            val urlBuilder = baseUrl.toHttpUrlOrNull()?.newBuilder()
                ?: return@withContext LyricsState.Unavailable

            val url = urlBuilder
                .addQueryParameter("client_id", clientId)
                .addQueryParameter("id", trimmedId)
                .addQueryParameter("format", "json")
                .addQueryParameter("include", "lyrics")
                .build()

            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            val response = okHttpClient.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext LyricsState.Unavailable
                }

                val body = resp.body?.string() ?: return@withContext LyricsState.Unavailable
                val parsed = gson.fromJson(body, JamendoResponse::class.java)
                    ?: return@withContext LyricsState.Unavailable

                val track = parsed.results?.firstOrNull()
                val lyricsText = track?.lyrics?.trim()

                if (!lyricsText.isNullOrBlank()) {
                    LyricsState.Plain(lyricsText)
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

    /**
     * Exact-ID candidate lookup for Jamendo tracks only.
     *
     * Phase 1.4: strict provider gate (see JioSaavnLyricsProvider) — a
     * null/foreign provider never reaches the tracks API, so a device song
     * id can never return (and validate as) another track's lyrics.
     */
    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
        return try {
            val trackId = metadata.providerTrackId?.takeIf { it.isNotBlank() }
                ?: return emptyList()
            if (!metadata.provider.equals("jamendo", ignoreCase = true)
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
}
