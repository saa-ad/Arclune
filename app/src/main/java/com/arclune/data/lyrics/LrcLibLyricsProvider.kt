package com.arclune.data.lyrics

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.provider.ProviderTrack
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
 * Primary lyrics provider for synchronized lyrics via the LRCLIB API.
 *
 * Endpoint: GET https://lrclib.net/api/get
 * Required Header: User-Agent: Arclune/1.0
 */
@Singleton
open class LrcLibLyricsProvider @Inject constructor(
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

    internal var baseUrl: String = BASE_URL

    companion object {
        const val ID = "lrclib"
        const val BASE_URL = "https://lrclib.net/api/get"
        const val USER_AGENT = "Arclune/1.0"

        private val TIMESTAMP_REGEX = Regex("""\[(\d+):(\d{2})(?:\.(\d+))?\]""")
        private val METADATA_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*\]$""")
        private val OFFSET_TAG_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
        /**
         * Ground truth for word-level synchronization: an actual inline word
         * timestamp tag (`<mm:ss.xx>`), not merely the presence of angle
         * brackets anywhere in lyric text (e.g. "<3", "a < b").
         */
        private val WORD_TAG_REGEX = Regex("""<\d+:\d{2}(?:\.\d+)?>""")
    }

    internal data class LrcLibResponse(
        @SerializedName("id") val id: Long? = null,
        @SerializedName("trackName") val trackName: String? = null,
        @SerializedName("artistName") val artistName: String? = null,
        @SerializedName("albumName") val albumName: String? = null,
        @SerializedName("duration") val duration: Double? = null,
        @SerializedName("instrumental") val instrumental: Boolean? = null,
        /**
         * Provider-authoritative word-sync flag. LRCLIB serves ordinary
         * line-timestamp LRC with `hasWordSync: false`; word-level
         * synchronization must never be inferred from `syncedLyrics` alone.
         */
        @SerializedName("hasWordSync") val hasWordSync: Boolean? = null,
        @SerializedName("plainLyrics") val plainLyrics: String? = null,
        @SerializedName("syncedLyrics") val syncedLyrics: String? = null
    )

    /**
     * Resolves lyrics for the given [track] from LRCLIB.
     */
    open suspend fun getLyrics(track: ProviderTrack): LyricsState {        val durationSeconds = if (track.durationMs > 0L) {
            (track.durationMs / 1000L).toInt()
        } else {
            null
        }
        return getLyrics(
            trackName = track.title,
            artistName = track.artist,
            albumName = track.album,
            durationSeconds = durationSeconds
        )
    }

    /**
     * Resolves lyrics with individual metadata fields.
     */
    open suspend fun getLyrics(
        trackName: String,
        artistName: String,
        albumName: String? = null,
        durationSeconds: Int? = null
    ): LyricsState = withContext(ioDispatcher) {
        if (trackName.isBlank() || artistName.isBlank()) {
            return@withContext LyricsState.Unavailable
        }

        try {
            val lrcResponse = fetchResponse(trackName, artistName, albumName, durationSeconds)
                ?: return@withContext LyricsState.Unavailable

            // 1. Prioritize synchronized lyrics
            val syncedRaw = lrcResponse.syncedLyrics
            if (!syncedRaw.isNullOrBlank()) {
                val syncedLines = parseLrc(syncedRaw)
                if (syncedLines.isNotEmpty()) {
                    return@withContext LyricsState.Synced(syncedLines)
                }
            }

            // 2. Fall back to plain lyrics if syncedLyrics is null/empty
            val plainRaw = lrcResponse.plainLyrics
            if (!plainRaw.isNullOrBlank()) {
                return@withContext LyricsState.Plain(plainRaw.trim())
            }

            LyricsState.Unavailable
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            LyricsState.Unavailable
        }
    }

    /**
     * Raw LRCLIB response fetch shared by [getLyrics] and [search].
     * Returns null on any miss; never throws except for cancellation.
     */
    internal suspend fun fetchResponse(
        trackName: String,
        artistName: String,
        albumName: String? = null,
        durationSeconds: Int? = null
    ): LrcLibResponse? = withContext(ioDispatcher) {
        try {
            val urlBuilder = baseUrl.toHttpUrlOrNull()?.newBuilder() ?: return@withContext null

            urlBuilder.addQueryParameter("track_name", trackName.trim())
            urlBuilder.addQueryParameter("artist_name", artistName.trim())

            if (!albumName.isNullOrBlank()) {
                urlBuilder.addQueryParameter("album_name", albumName.trim())
            }

            if (durationSeconds != null && durationSeconds > 0) {
                urlBuilder.addQueryParameter("duration", durationSeconds.toString())
            }

            val request = Request.Builder()
                .url(urlBuilder.build())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            val response = client.newCall(request).execute()
            response.use { resp ->
                if (!resp.isSuccessful) return@withContext null
                val body = resp.body?.string() ?: return@withContext null
                gson.fromJson(body, LrcLibResponse::class.java)
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
        return try {
            val variants = metadata.searchVariants().take(2)
            for ((t, a) in variants) {
                val response = fetchResponse(
                    trackName = t,
                    artistName = a,
                    albumName = metadata.album,
                    durationSeconds = if (metadata.durationMs > 0L) (metadata.durationMs / 1000L).toInt() else null
                ) ?: continue
                // Candidate carries the PROVIDER-REPORTED identity (not the query),
                // so validation can reject wrong-song responses instead of
                // vacuously comparing the query against itself.
                val respTitle = response.trackName?.trim().takeIf { !it.isNullOrBlank() } ?: t
                val respArtist = response.artistName?.trim().takeIf { !it.isNullOrBlank() } ?: a
                val respDurationMs = response.duration
                    ?.takeIf { it > 0 }
                    ?.let { (it * 1000L).toLong() }
                    ?: metadata.durationMs
                val out = mutableListOf<LyricsCandidate>()
                val syncedRaw = response.syncedLyrics
                if (!syncedRaw.isNullOrBlank() && parseLrc(syncedRaw).isNotEmpty()) {
                    // Word sync requires BOTH the provider flag AND actually
                    // parsable inline word tags. Ordinary line LRC (the common
                    // LRCLIB case, hasWordSync=false) stays SYNCED_LINE.
                    val hasWordTags = WORD_TAG_REGEX.containsMatchIn(syncedRaw)
                    val isWordSynced = response.hasWordSync == true && hasWordTags
                    out.add(
                        LyricsCandidate(
                            providerId = id,
                            providerTrackId = response.id?.toString(),
                            title = respTitle,
                            artist = respArtist,
                            album = response.albumName?.trim()?.takeIf { it.isNotBlank() },
                            durationMs = respDurationMs,
                            rawLyrics = syncedRaw,
                            format = if (isWordSynced) LyricsCandidateFormat.SYNCED_WORD
                            else LyricsCandidateFormat.SYNCED_LINE,
                            providerConfidence = 0.8f,
                            diagnostics = mapOf(
                                "lrclib_id" to (response.id?.toString() ?: ""),
                                "hasWordSync" to (response.hasWordSync?.toString() ?: "unknown")
                            )
                        )
                    )
                }
                val plainRaw = response.plainLyrics?.trim()
                if (!plainRaw.isNullOrBlank()) {
                    out.add(
                        LyricsCandidate(
                            providerId = id,
                            title = respTitle,
                            artist = respArtist,
                            album = response.albumName?.trim()?.takeIf { it.isNotBlank() },
                            durationMs = respDurationMs,
                            rawLyrics = plainRaw,
                            format = LyricsCandidateFormat.PLAIN,
                            providerConfidence = 0.6f
                        )
                    )
                }
                if (out.isNotEmpty()) return out
            }
            emptyList()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Parses raw LRC content into a sorted list of [SyncedLine]s.
     * Supports [mm:ss.xx], [mm:ss.xxx], [mm:ss], multiple timestamp tags per line,
     * and optional [offset:+/-ms] tag.
     */
    fun parseLrc(lrcContent: String?): List<SyncedLine> {
        if (lrcContent.isNullOrBlank()) return emptyList()

        // Extract global offset if present
        var globalOffsetMs = 0L
        OFFSET_TAG_REGEX.findAll(lrcContent).forEach { match ->
            match.groupValues[1].toLongOrNull()?.let { globalOffsetMs = it }
        }

        val parsedLines = mutableListOf<SyncedLine>()
        val lines = lrcContent.lineSequence()

        for (rawLine in lines) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue

            // Skip offset tag line
            if (OFFSET_TAG_REGEX.containsMatchIn(line)) continue

            // Skip ID3/LRC metadata headers (e.g. [ar:Artist], [ti:Title])
            if (METADATA_TAG_REGEX.matches(line)) continue

            val timestampMatches = TIMESTAMP_REGEX.findAll(line).toList()
            if (timestampMatches.isEmpty()) continue

            // Clean line text by stripping timestamp tags
            val text = line.replace(TIMESTAMP_REGEX, "").trim()
            if (text.isEmpty()) continue

            for (match in timestampMatches) {
                val timeMs = parseTimestampToMs(match, globalOffsetMs) ?: continue
                parsedLines.add(SyncedLine(timeMs = timeMs, text = text))
            }
        }

        return parsedLines.sortedBy { it.timeMs }
    }

    private fun parseTimestampToMs(match: MatchResult, globalOffsetMs: Long): Long? {
        val minutes = match.groupValues[1].toLongOrNull() ?: return null
        val seconds = match.groupValues[2].toLongOrNull() ?: return null
        val fractionStr = match.groups[3]?.value
        val fractionMs = parseFractionToMs(fractionStr)

        val totalMs = minutes * 60_000L + seconds * 1_000L + fractionMs + globalOffsetMs
        return totalMs.coerceAtLeast(0L)
    }

    private fun parseFractionToMs(fractionStr: String?): Long {
        if (fractionStr.isNullOrEmpty()) return 0L
        return when (fractionStr.length) {
            1 -> (fractionStr.toLongOrNull() ?: 0L) * 100L
            2 -> (fractionStr.toLongOrNull() ?: 0L) * 10L
            3 -> fractionStr.toLongOrNull() ?: 0L
            else -> fractionStr.take(3).toLongOrNull() ?: 0L
        }
    }
}
