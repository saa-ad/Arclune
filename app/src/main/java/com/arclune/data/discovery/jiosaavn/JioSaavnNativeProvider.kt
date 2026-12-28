package com.arclune.data.discovery.jiosaavn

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
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Native serverless Kotlin [MusicProvider] for the JioSaavn catalog.
 *
 * Executes client-side HTTP calls via [OkHttpClient] and decrypts media URLs natively on device
 * using [DesDecoderUtil] (DES-ECB / PKCS5Padding with key "38346591").
 *
 * Direct CDN streams are resolved at 320kbps and formatted for immediate volatile consumption
 * by AndroidX Media3 [androidx.media3.datasource.DefaultHttpDataSource].
 */
import com.arclune.data.lyrics.BundledLyricsResolver

@Singleton
class JioSaavnNativeProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    private val bundledLyricsResolver: BundledLyricsResolver? = null
) : MusicProvider, PagedTrackSearchCapable {

    override val providerId: String = "jiosaavn"
    override val providerName: String = "JioSaavn"

    internal var baseUrl: String = BASE_API_URL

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
                val urlBuilder = baseUrl.toHttpUrlOrNull()?.newBuilder()
                    ?: return@withContext CatalogResult.Error(providerId, "Invalid base API URL")

                val url = urlBuilder
                    .addQueryParameter("__call", "search.getResults")
                    .addQueryParameter("_format", "json")
                    .addQueryParameter("_marker", "0")
                    .addQueryParameter("api_version", "4")
                    .addQueryParameter("ctx", "web6dot0")
                    .addQueryParameter("n", boundedLimit.toString())
                    .addQueryParameter("p", pageNumber.toString())
                    .addQueryParameter("q", trimmedQuery)
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json, text/plain, */*")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext CatalogResult.Error(
                            providerId,
                            "Upstream JioSaavn search returned HTTP ${resp.code}"
                        )
                    }

                    val bodyString = resp.body?.string() ?: ""
                    if (bodyString.isBlank()) {
                        return@withContext CatalogResult.Success(CatalogPage(emptyList()))
                    }

                    val jsonRoot = gson.fromJson(bodyString, JsonObject::class.java)
                    val total = jsonRoot.get("total")?.takeIf { !it.isJsonNull }?.asInt
                    val resultsArray = jsonRoot.getAsJsonArray("results")
                        ?: return@withContext CatalogResult.Success(CatalogPage(emptyList()))

                    val rawCount = resultsArray.size()
                    val tracks = mutableListOf<ProviderTrack>()
                    for (i in 0 until rawCount) {
                        val itemElement = resultsArray.get(i)
                        if (itemElement.isJsonObject) {
                            mapToProviderTrack(itemElement.asJsonObject)?.let { track ->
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
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CatalogResult.Error(providerId, e.message ?: "JioSaavn search failed", e)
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
                val urlBuilder = baseUrl.toHttpUrlOrNull()?.newBuilder()
                    ?: return@withContext Result.Error(IllegalStateException("Invalid base API URL"))

                val url = urlBuilder
                    .addQueryParameter("__call", "song.getDetails")
                    .addQueryParameter("pids", trimmedId)
                    .addQueryParameter("_format", "json")
                    .addQueryParameter("_marker", "0")
                    .addQueryParameter("api_version", "4")
                    .addQueryParameter("ctx", "web6dot0")
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json, text/plain, */*")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                response.use { resp ->
                    if (!resp.isSuccessful) {
                        return@withContext Result.Error(
                            IllegalStateException("Upstream JioSaavn song.getDetails returned HTTP ${resp.code}")
                        )
                    }

                    val bodyString = resp.body?.string() ?: ""
                    if (bodyString.isBlank()) {
                        return@withContext Result.Success(null)
                    }

                    val jsonRoot = gson.fromJson(bodyString, JsonObject::class.java)

                    var songObj: JsonObject? = null
                    val songsArray = jsonRoot.getAsJsonArray("songs")
                    if (songsArray != null && songsArray.size() > 0 && songsArray.get(0).isJsonObject) {
                        songObj = songsArray.get(0).asJsonObject
                    } else if (jsonRoot.has(trimmedId) && jsonRoot.get(trimmedId).isJsonObject) {
                        songObj = jsonRoot.getAsJsonObject(trimmedId)
                    }

                    val track = songObj?.let { mapToProviderTrack(it) }
                    Result.Success(track)
                }
            } catch (e: Exception) {
                Result.Error(e)
            }
        }
    }

    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
        val streamUrl = track.streamUri
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]
            ?: track.previewUrl

        return if (!streamUrl.isNullOrBlank()) {
            PlaybackCapability.FullPlayback(streamUrl)
        } else {
            PlaybackCapability.NotPlayable
        }
    }

    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
        val resolvedTrack = if (track.streamUri.isNullOrBlank()) {
            val result = getTrack(track.providerTrackId)
            if (result is Result.Success) result.data ?: track else track
        } else {
            track
        }

        val streamUrl = resolvedTrack.streamUri
            ?: resolvedTrack.extra["streamUrl"]
            ?: resolvedTrack.extra["audioUrl"]
            ?: resolvedTrack.previewUrl

        if (streamUrl.isNullOrBlank()) {
            return DownloadCapability.NotDownloadable
        }

        var lrcContent = resolvedTrack.extra["lyricsLrcContent"]
            ?: resolvedTrack.extra["lyricsLrc"]
            ?: resolvedTrack.extra["lrcContent"]
        var jsonContent = resolvedTrack.extra["lyricsJsonContent"]
            ?: resolvedTrack.extra["lyricsJson"]
            ?: resolvedTrack.extra["jsonContent"]
        val lrcUrl = resolvedTrack.extra["lyricsLrcUrl"] ?: resolvedTrack.extra["lyricsUrl"]
        val jsonUrl = resolvedTrack.extra["lyricsJsonUrl"]

        // 1. Check bundled / canonical lyrics fallback (Option C)
        if (lrcContent == null && jsonContent == null && lrcUrl == null) {
            val bundled = bundledLyricsResolver?.resolveLyrics(resolvedTrack.title, resolvedTrack.artist)
            if (bundled != null) {
                lrcContent = bundled.lrcContent
                jsonContent = bundled.jsonContent
            }
        }

        // 2. Check upstream JioSaavn API lyrics if indicated (Option B)
        if (lrcContent == null && (resolvedTrack.extra["hasLyrics"] == "true" || resolvedTrack.capabilities.contains("LYRICS"))) {
            val fetched = fetchLyrics(resolvedTrack.providerTrackId)
            if (fetched != null) {
                lrcContent = fetched
            }
        }

        return DownloadCapability.Downloadable(
            sourceUrl = streamUrl,
            fileName = buildDownloadFileName(resolvedTrack),
            totalBytes = null,
            lyricsLrcContent = lrcContent,
            lyricsJsonContent = jsonContent,
            lyricsLrcUrl = lrcUrl,
            lyricsJsonUrl = jsonUrl
        )
    }

    /**
     * Attempts to fetch raw lyrics from JioSaavn API (__call=lyrics.getLyrics).
     */
    suspend fun fetchLyrics(trackId: String): String? {
        val trimmedId = trackId.trim()
        if (trimmedId.isEmpty()) return null

        return withContext(ioDispatcher) {
            try {
                val urlBuilder = baseUrl.toHttpUrlOrNull()?.newBuilder() ?: return@withContext null
                val url = urlBuilder
                    .addQueryParameter("__call", "lyrics.getLyrics")
                    .addQueryParameter("lyrics_id", trimmedId)
                    .addQueryParameter("_format", "json")
                    .addQueryParameter("api_version", "4")
                    .addQueryParameter("ctx", "web6dot0")
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json, text/plain, */*")
                    .build()

                val response = okHttpClient.newCall(request).execute()
                response.use { resp ->
                    if (!resp.isSuccessful) return@withContext null
                    val body = resp.body?.string() ?: return@withContext null
                    val json = gson.fromJson(body, JsonObject::class.java) ?: return@withContext null
                    val rawLyrics = json.get("lyrics")?.asString ?: return@withContext null
                    val decoded = DesDecoderUtil.decodeHtmlEntities(
                        rawLyrics.replace("<br>", "\n").replace("<br/>", "\n").replace("<br />", "\n")
                    )
                    decoded.trim().takeIf { it.isNotBlank() }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> {
        val streamUrl = track.streamUri
            ?: track.extra["streamUrl"]
            ?: track.extra["audioUrl"]
            ?: track.previewUrl

        return Result.Success(streamUrl?.takeIf { it.isNotBlank() })
    }

    override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> {
        val capability = getDownloadCapability(track)
        return when (capability) {
            is DownloadCapability.Downloadable -> Result.Success(
                DownloadInfo(
                    sourceUrl = capability.sourceUrl,
                    fileName = capability.fileName,
                    totalBytes = capability.totalBytes,
                    format = "audio/mp4"
                )
            )
            else -> Result.Success(null)
        }
    }

    private fun buildDownloadFileName(track: ProviderTrack): String {
        val artist = track.artist.trim().ifBlank { "Unknown Artist" }
        val title = track.title.trim().ifBlank { track.providerTrackId }
        return "$artist - $title.mp4"
    }

    /**
     * Maps raw JioSaavn song JsonObject to the unified [ProviderTrack] data model.
     */
    fun mapToProviderTrack(json: JsonObject): ProviderTrack? {
        val trackId = json.get("id")?.asString?.trim() ?: return null
        if (trackId.isEmpty()) return null

        val moreInfo = json.getAsJsonObject("more_info") ?: JsonObject()

        // 1. Decoded title
        val rawTitle = json.optCleanString("title") ?: ""
        val title = DesDecoderUtil.decodeHtmlEntities(rawTitle).ifBlank { "Unknown Title" }

        // 2. Artist extraction: prefer primary_artists, fallback to music, fallback to subtitle
        var artist = ""
        var providerArtistId: String? = null
        val artistMap = moreInfo.get("artistMap")?.takeIf { it.isJsonObject }?.asJsonObject
        val primaryArtists = artistMap?.get("primary_artists")?.takeIf { it.isJsonArray }?.asJsonArray
        if (primaryArtists != null && primaryArtists.size() > 0) {
            val names = mutableListOf<String>()
            for (i in 0 until primaryArtists.size()) {
                val aElem = primaryArtists.get(i)
                if (aElem != null && aElem.isJsonObject) {
                    val artistObj = aElem.asJsonObject
                    if (providerArtistId == null) {
                        providerArtistId = artistObj.optCleanString("id")
                    }
                    val name = artistObj.optCleanString("name")
                    if (!name.isNullOrBlank()) {
                        names.add(DesDecoderUtil.decodeHtmlEntities(name))
                    }
                }
            }
            if (names.isNotEmpty()) {
                artist = names.joinToString(", ")
            }
        }
        if (providerArtistId == null) {
            providerArtistId = moreInfo.optCleanString("artist_id") ?: json.optCleanString("artist_id")
        }
        if (artist.isBlank()) {
            moreInfo.optCleanString("music")?.let {
                artist = DesDecoderUtil.decodeHtmlEntities(it)
            }
        }
        if (artist.isBlank()) {
            json.optCleanString("subtitle")?.let { subtitle ->
                val parts = subtitle.split(" - ")
                artist = DesDecoderUtil.decodeHtmlEntities(parts[0])
            }
        }
        if (artist.isBlank()) {
            artist = "Unknown Artist"
        }

        // 3. Album & optional catalogue metadata
        val rawAlbum = moreInfo.optCleanString("album") ?: json.optCleanString("album")
        val album = rawAlbum?.let { DesDecoderUtil.decodeHtmlEntities(it) }?.takeIf { it.isNotBlank() }
        val providerAlbumId = moreInfo.optCleanString("album_id") ?: json.optCleanString("album_id")
        val language = json.optCleanString("language") ?: moreInfo.optCleanString("language")
        val releaseDate = moreInfo.optCleanString("release_date")
            ?: json.optCleanString("release_date")
            ?: moreInfo.optCleanString("year")
            ?: json.optCleanString("year")
        val trackNumber = moreInfo.optPositiveInt("track_number")
            ?: json.optPositiveInt("track_number")
            ?: moreInfo.optPositiveInt("position")
            ?: json.optPositiveInt("position")
            ?: 0
        val genre = moreInfo.optCleanString("genre") ?: json.optCleanString("genre")
        val genres = listOfNotNull(genre?.let { DesDecoderUtil.decodeHtmlEntities(it).takeIf { g -> g.isNotBlank() } })

        // 4. Duration in ms
        val durationSeconds = moreInfo.optCleanString("duration")?.toLongOrNull() ?: 0L
        val durationMs = durationSeconds * 1000L

        // 5. Upgraded artwork (500x500)
        val rawImage = json.optCleanString("image")
        val artworkUrl = DesDecoderUtil.upgradeArtworkUrl(rawImage)

        // 6. Direct CDN stream resolution via native DES-ECB decryption & 320kbps upgrade
        val encryptedMediaUrl = moreInfo.optCleanString("encrypted_media_url")
        val decryptedUrl = DesDecoderUtil.decryptMediaUrl(encryptedMediaUrl)
        val has320 = moreInfo.optCleanString("320kbps").equals("true", ignoreCase = true) ||
                (moreInfo.get("320kbps")?.isJsonPrimitive == true &&
                        moreInfo.get("320kbps")?.asJsonPrimitive?.isBoolean == true &&
                        moreInfo.get("320kbps")?.asBoolean == true)
        val streamUri = DesDecoderUtil.selectBitrateUrl(decryptedUrl, has320Kbps = has320, targetBitrate = 320)

        // 7. Strict unified capabilities array — only claim STREAM when a stream URL decrypted cleanly.
        val capabilities = if (!streamUri.isNullOrBlank()) {
            listOf("SEARCH", "METADATA", "STREAM", "LYRICS")
        } else {
            listOf("SEARCH", "METADATA", "LYRICS")
        }

        // 8. Extra metadata
        val extra = buildMap {
            streamUri?.let {
                put("streamUri", it)
                put("streamUrl", it)
                put("audioUrl", it)
            }
            val hasLyrics = moreInfo.optCleanString("has_lyrics").equals("true", ignoreCase = true)
            put("hasLyrics", hasLyrics.toString())

            moreInfo.optCleanString("lyrics_snippet")?.let {
                put("lyricsSnippet", DesDecoderUtil.decodeHtmlEntities(it))
            }
            json.optCleanString("perma_url")?.let {
                put("permaUrl", it)
            }
            providerAlbumId?.let { put("album_id", it) }
            providerArtistId?.let { put("artist_id", it) }
            language?.let { put("language", it) }
            releaseDate?.let { put("release_date", it) }
            if (trackNumber > 0) put("track_number", trackNumber.toString())
            genres.firstOrNull()?.let { put("genre", it) }

            // Populate bundled / canonical lyrics if available
            val bundled = bundledLyricsResolver?.resolveLyrics(title, artist)
            if (bundled?.lrcContent != null) {
                put("lyricsLrc", bundled.lrcContent)
                put("lyricsLrcContent", bundled.lrcContent)
                put("lrcContent", bundled.lrcContent)
                put("hasLyrics", "true")
            }
            if (bundled?.jsonContent != null) {
                put("lyricsJson", bundled.jsonContent)
                put("lyricsJsonContent", bundled.jsonContent)
                put("jsonContent", bundled.jsonContent)
                put("hasLyrics", "true")
            }
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = trackId,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            previewUrl = streamUri,
            genres = genres,
            releaseDate = releaseDate,
            extra = extra,
            streamUri = streamUri,
            capabilities = capabilities,
            trackNumber = trackNumber,
            language = language,
            providerAlbumId = providerAlbumId,
            providerArtistId = providerArtistId
        )
    }

    companion object {
        private const val BASE_API_URL = "https://www.jiosaavn.com/api.php"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36"

        private fun JsonObject.optCleanString(key: String): String? {
            val elem = get(key) ?: return null
            if (elem.isJsonNull || !elem.isJsonPrimitive) return null
            return elem.asString.trim().takeIf { it.isNotBlank() }
        }

        private fun JsonObject.optPositiveInt(key: String): Int? {
            val elem = get(key) ?: return null
            if (elem.isJsonNull || !elem.isJsonPrimitive) return null
            return elem.asString.trim().toIntOrNull()?.takeIf { it > 0 }
        }
    }
}
