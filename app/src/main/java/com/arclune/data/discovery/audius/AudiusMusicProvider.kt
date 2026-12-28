package com.arclune.data.discovery.audius

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.common.Result
import com.arclune.domain.catalog.AlbumDetailCapable
import com.arclune.domain.catalog.AlbumSearchCapable
import com.arclune.domain.catalog.ArtistAlbumsCapable
import com.arclune.domain.catalog.ArtistDetailCapable
import com.arclune.domain.catalog.ArtistSearchCapable
import com.arclune.domain.catalog.ArtistTracksCapable
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogCursor
import com.arclune.domain.catalog.CatalogPage
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.PagedTrackSearchCapable
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import kotlinx.coroutines.CancellationException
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
 * Native serverless Kotlin [MusicProvider] and catalogue browse provider
 * for the Audius decentralized catalog.
 *
 * Uses Audius Discovery Node REST v1 endpoints without modifying existing
 * playback/download resolution paths.
 */
@Singleton
class AudiusMusicProvider @Inject constructor(
    private val okHttpClient: OkHttpClient,
    private val gson: Gson,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : MusicProvider,
    PagedTrackSearchCapable,
    AlbumSearchCapable,
    AlbumDetailCapable,
    ArtistSearchCapable,
    ArtistDetailCapable,
    ArtistAlbumsCapable,
    ArtistTracksCapable {

    override val providerId: String = "audius"
    override val providerName: String = "Audius"

    private val trackCache: MutableMap<String, ProviderTrack> = java.util.Collections.synchronizedMap(
        object : java.util.LinkedHashMap<String, ProviderTrack>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProviderTrack>?): Boolean =
                size > MAX_TRACK_CACHE_ENTRIES
        }
    )

    internal var baseApiUrl: String = BASE_API_URL

    private sealed interface FetchOutcome {
        data class Ok(val root: JsonObject) : FetchOutcome
        data object NotFound : FetchOutcome
        data class Failure(val message: String, val cause: Throwable? = null) : FetchOutcome
    }

    private suspend fun fetchJsonObject(url: String): FetchOutcome = withContext(ioDispatcher) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            okHttpClient.newCall(request).execute().use { response ->
                if (response.code == 404) {
                    return@withContext FetchOutcome.NotFound
                }
                if (!response.isSuccessful) {
                    return@withContext FetchOutcome.Failure("Audius request failed: HTTP ${response.code}")
                }
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext FetchOutcome.Failure("Audius returned empty response body")
                }
                val root = gson.fromJson(body, JsonObject::class.java)
                    ?: return@withContext FetchOutcome.Failure("Audius returned null JSON root")
                FetchOutcome.Ok(root)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FetchOutcome.Failure(e.message ?: "Audius request failed", e)
        }
    }

    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return Result.Success(emptyList())

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val encodedQuery = encodeParam(trimmed)
        val url = "$baseApiUrl/tracks/search?query=$encodedQuery&limit=$boundedLimit&offset=0&app_name=$APP_NAME"

        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return Result.Success(emptyList())
                val tracks = mutableListOf<ProviderTrack>()
                for (i in 0 until minOf(dataArray.size(), boundedLimit)) {
                    val elem = dataArray.get(i)
                    if (elem != null && elem.isJsonObject) {
                        mapToProviderTrack(elem.asJsonObject)?.let { track ->
                            tracks.add(track)
                            trackCache[track.providerTrackId] = track
                        }
                    }
                }
                Result.Success(tracks)
            }
            FetchOutcome.NotFound -> Result.Success(emptyList())
            is FetchOutcome.Failure -> Result.Error(
                outcome.cause ?: IllegalStateException(outcome.message)
            )
        }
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
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return CatalogResult.Success(CatalogPage(emptyList()))

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val url = "$baseApiUrl/tracks/search?query=${encodeParam(trimmed)}&limit=$boundedLimit&offset=$boundedOffset&app_name=$APP_NAME"

        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return CatalogResult.Success(CatalogPage(emptyList()))
                val rawCount = dataArray.size()
                val tracks = mutableListOf<ProviderTrack>()
                for (i in 0 until rawCount) {
                    val elem = dataArray.get(i)
                    if (elem != null && elem.isJsonObject) {
                        mapToProviderTrack(elem.asJsonObject)?.let { track ->
                            tracks.add(track)
                            trackCache[track.providerTrackId] = track
                        }
                    }
                }
                val hasMore = rawCount >= boundedLimit
                CatalogResult.Success(
                    CatalogPage(
                        items = tracks,
                        nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                        hasMore = hasMore
                    )
                )
            }
            FetchOutcome.NotFound -> CatalogResult.Success(CatalogPage(emptyList()))
            is FetchOutcome.Failure -> CatalogResult.Error(providerId, outcome.message, outcome.cause)
        }
    }

    override suspend fun getTrending(limit: Int): Result<List<ProviderTrack>> {
        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val url = "$baseApiUrl/tracks/trending?app_name=$APP_NAME&limit=$boundedLimit"

        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return Result.Success(emptyList())
                val tracks = mutableListOf<ProviderTrack>()
                for (i in 0 until dataArray.size()) {
                    val elem = dataArray.get(i)
                    if (elem != null && elem.isJsonObject) {
                        mapToProviderTrack(elem.asJsonObject)?.let { track ->
                            tracks.add(track)
                            trackCache[track.providerTrackId] = track
                        }
                    }
                }
                Result.Success(tracks)
            }
            FetchOutcome.NotFound -> Result.Success(emptyList())
            is FetchOutcome.Failure -> Result.Error(
                outcome.cause ?: IllegalStateException(outcome.message)
            )
        }
    }

    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
        val trimmed = providerTrackId.trim()
        if (trimmed.isEmpty()) return Result.Success(null)

        trackCache[trimmed]?.let { return Result.Success(it) }

        val url = "$baseApiUrl/tracks/${encodeParam(trimmed)}?app_name=$APP_NAME"
        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataObj = outcome.root.extractDataObject()
                    ?: return Result.Success(null)
                val track = mapToProviderTrack(dataObj)
                if (track != null) {
                    trackCache[track.providerTrackId] = track
                }
                Result.Success(track)
            }
            FetchOutcome.NotFound -> Result.Success(null)
            is FetchOutcome.Failure -> Result.Error(
                outcome.cause ?: IllegalStateException(outcome.message)
            )
        }
    }

    override suspend fun searchAlbums(
        query: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogAlbum>> =
        when (val res = searchAlbumsPage(query, limit, CatalogCursor.Offset(offset.coerceAtLeast(0)))) {
            is CatalogResult.Success -> CatalogResult.Success(res.data.items)
            is CatalogResult.NotFound -> res
            is CatalogResult.Unsupported -> res
            is CatalogResult.Error -> res
        }

    override suspend fun searchAlbumsPage(
        query: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogAlbum>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "searchAlbumsPage")
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return CatalogResult.Success(CatalogPage(emptyList()))

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val url = "$baseApiUrl/playlists/search?query=${encodeParam(trimmed)}&limit=$boundedLimit&offset=$boundedOffset&app_name=$APP_NAME"

        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return CatalogResult.Success(CatalogPage(emptyList()))
                val rawCount = dataArray.size()
                val albums = mutableListOf<CatalogAlbum>()
                for (i in 0 until rawCount) {
                    val elem = dataArray.get(i)
                    if (elem != null && elem.isJsonObject) {
                        val obj = elem.asJsonObject
                        // Strictly filter out ordinary user playlists from album search results
                        if (obj.optBoolean("is_album", false)) {
                            mapPlaylistToCatalogAlbum(obj, requireAlbumFlag = true)?.let { albums.add(it) }
                        }
                    }
                }
                val hasMore = rawCount >= boundedLimit
                CatalogResult.Success(
                    CatalogPage(
                        items = albums,
                        nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                        hasMore = hasMore
                    )
                )
            }
            FetchOutcome.NotFound -> CatalogResult.Success(CatalogPage(emptyList()))
            is FetchOutcome.Failure -> CatalogResult.Error(providerId, outcome.message, outcome.cause)
        }
    }

    override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> {
        val trimmedId = providerAlbumId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerAlbumId)

        val encodedId = encodeParam(trimmedId)
        val headerUrl = "$baseApiUrl/playlists/$encodedId?app_name=$APP_NAME"
        val headerObj = when (val outcome = fetchJsonObject(headerUrl)) {
            is FetchOutcome.Ok -> outcome.root.extractDataObject()
                ?: return CatalogResult.NotFound(providerId, trimmedId)
            FetchOutcome.NotFound -> return CatalogResult.NotFound(providerId, trimmedId)
            is FetchOutcome.Failure -> return CatalogResult.Error(providerId, outcome.message, outcome.cause)
        }

        val isAlbum = headerObj.optBoolean("is_album", false)
        if (!isAlbum) {
            return CatalogResult.NotFound(providerId, trimmedId)
        }

        val baseAlbum = mapPlaylistToCatalogAlbum(headerObj, requireAlbumFlag = true)
            ?: return CatalogResult.NotFound(providerId, trimmedId)

        val embeddedTracks = headerObj.optJsonArray("tracks")
        val rawTrackObjects: List<JsonObject> = if (embeddedTracks != null && embeddedTracks.size() > 0) {
            embeddedTracks.mapNotNull { it?.takeIf(JsonElement::isJsonObject)?.asJsonObject }
        } else {
            val tracksUrl = "$baseApiUrl/playlists/$encodedId/tracks?app_name=$APP_NAME"
            when (val tracksOutcome = fetchJsonObject(tracksUrl)) {
                is FetchOutcome.Ok -> tracksOutcome.root.optJsonArray("data")
                    ?.mapNotNull { it?.takeIf(JsonElement::isJsonObject)?.asJsonObject }
                    ?: emptyList()
                FetchOutcome.NotFound -> emptyList()
                is FetchOutcome.Failure -> return CatalogResult.Error(
                    providerId,
                    tracksOutcome.message,
                    tracksOutcome.cause
                )
            }
        }

        val tracks = rawTrackObjects.mapIndexedNotNull { index, trackJson ->
            mapJsonToCatalogTrack(
                json = trackJson,
                fallbackAlbum = baseAlbum.title,
                fallbackAlbumId = baseAlbum.providerAlbumId,
                fallbackTrackNumber = index + 1
            )
        }

        return CatalogResult.Success(
            baseAlbum.copy(
                trackCount = baseAlbum.trackCount.takeIf { it > 0 } ?: tracks.size,
                tracks = tracks
            )
        )
    }

    override suspend fun getAlbumTracksPage(
        providerAlbumId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getAlbumTracksPage")
        }
        val trimmedId = providerAlbumId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerAlbumId)

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val tracksUrl = "$baseApiUrl/playlists/${encodeParam(trimmedId)}/tracks?limit=$boundedLimit&offset=$boundedOffset&app_name=$APP_NAME"
        return when (val outcome = fetchJsonObject(tracksUrl)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return CatalogResult.Success(CatalogPage(emptyList()))
                val rawCount = dataArray.size()
                val tracks = (0 until rawCount).mapNotNull { index ->
                    val trackJson = dataArray.get(index)?.takeIf(JsonElement::isJsonObject)?.asJsonObject
                        ?: return@mapNotNull null
                    mapJsonToCatalogTrack(
                        json = trackJson,
                        fallbackAlbum = "",
                        fallbackAlbumId = trimmedId,
                        fallbackTrackNumber = boundedOffset + index + 1
                    )
                }
                val hasMore = rawCount >= boundedLimit
                CatalogResult.Success(
                    CatalogPage(
                        items = tracks,
                        nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                        hasMore = hasMore
                    )
                )
            }
            FetchOutcome.NotFound -> if (boundedOffset == 0) {
                CatalogResult.NotFound(providerId, trimmedId)
            } else {
                CatalogResult.Success(CatalogPage(emptyList()))
            }
            is FetchOutcome.Failure -> CatalogResult.Error(providerId, outcome.message, outcome.cause)
        }
    }

    override suspend fun searchArtists(
        query: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogArtist>> =
        when (val res = searchArtistsPage(query, limit, CatalogCursor.Offset(offset.coerceAtLeast(0)))) {
            is CatalogResult.Success -> CatalogResult.Success(res.data.items)
            is CatalogResult.NotFound -> res
            is CatalogResult.Unsupported -> res
            is CatalogResult.Error -> res
        }

    override suspend fun searchArtistsPage(
        query: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogArtist>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "searchArtistsPage")
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return CatalogResult.Success(CatalogPage(emptyList()))

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val url = "$baseApiUrl/users/search?query=${encodeParam(trimmed)}&limit=$boundedLimit&offset=$boundedOffset&app_name=$APP_NAME"

        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return CatalogResult.Success(CatalogPage(emptyList()))
                val rawCount = dataArray.size()
                val artists = dataArray.mapNotNull { elem ->
                    elem?.takeIf(JsonElement::isJsonObject)?.asJsonObject?.let { mapUserToCatalogArtist(it) }
                }
                val hasMore = rawCount >= boundedLimit
                CatalogResult.Success(
                    CatalogPage(
                        items = artists,
                        nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                        hasMore = hasMore
                    )
                )
            }
            FetchOutcome.NotFound -> CatalogResult.Success(CatalogPage(emptyList()))
            is FetchOutcome.Failure -> CatalogResult.Error(providerId, outcome.message, outcome.cause)
        }
    }

    override suspend fun getArtist(providerArtistId: String): CatalogResult<CatalogArtist> {
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        val url = "$baseApiUrl/users/${encodeParam(trimmedId)}?app_name=$APP_NAME"
        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val userObj = outcome.root.extractDataObject()
                    ?: return CatalogResult.NotFound(providerId, trimmedId)
                val artist = mapUserToCatalogArtist(userObj)
                    ?: return CatalogResult.NotFound(providerId, trimmedId)
                CatalogResult.Success(artist)
            }
            FetchOutcome.NotFound -> CatalogResult.NotFound(providerId, trimmedId)
            is FetchOutcome.Failure -> CatalogResult.Error(providerId, outcome.message, outcome.cause)
        }
    }

    override suspend fun getArtistAlbums(
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogAlbum>> =
        when (val res = getArtistAlbumsPage(providerArtistId, limit, CatalogCursor.Offset(offset.coerceAtLeast(0)))) {
            is CatalogResult.Success -> CatalogResult.Success(res.data.items)
            is CatalogResult.NotFound -> res
            is CatalogResult.Unsupported -> res
            is CatalogResult.Error -> res
        }

    override suspend fun getArtistAlbumsPage(
        providerArtistId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogAlbum>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistAlbumsPage")
        }
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val url = "$baseApiUrl/users/${encodeParam(trimmedId)}/albums?limit=$boundedLimit&offset=$boundedOffset&app_name=$APP_NAME"

        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return CatalogResult.Success(CatalogPage(emptyList()))
                val rawCount = dataArray.size()
                val albums = dataArray.mapNotNull { elem ->
                    val obj = elem?.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@mapNotNull null
                    val hasAlbumFlag = obj.has("is_album")
                    if (hasAlbumFlag && !obj.optBoolean("is_album", true)) {
                        null
                    } else {
                        mapPlaylistToCatalogAlbum(obj, requireAlbumFlag = false)
                    }
                }
                val hasMore = rawCount >= boundedLimit
                CatalogResult.Success(
                    CatalogPage(
                        items = albums,
                        nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                        hasMore = hasMore
                    )
                )
            }
            FetchOutcome.NotFound -> CatalogResult.NotFound(providerId, trimmedId)
            is FetchOutcome.Failure -> CatalogResult.Error(providerId, outcome.message, outcome.cause)
        }
    }

    override suspend fun getArtistTracks(
        providerArtistId: String,
        limit: Int,
        offset: Int
    ): CatalogResult<List<CatalogTrack>> =
        when (val res = getArtistTracksPage(providerArtistId, limit, CatalogCursor.Offset(offset.coerceAtLeast(0)))) {
            is CatalogResult.Success -> CatalogResult.Success(res.data.items)
            is CatalogResult.NotFound -> res
            is CatalogResult.Unsupported -> res
            is CatalogResult.Error -> res
        }

    override suspend fun getArtistTracksPage(
        providerArtistId: String,
        limit: Int,
        cursor: CatalogCursor?
    ): CatalogResult<CatalogPage<CatalogTrack>> {
        if (cursor == CatalogCursor.End) return CatalogResult.Success(CatalogPage(emptyList()))
        if (cursor != null && cursor !is CatalogCursor.Offset) {
            return CatalogResult.Unsupported(providerId, "getArtistTracksPage")
        }
        val trimmedId = providerArtistId.trim()
        if (trimmedId.isEmpty()) return CatalogResult.NotFound(providerId, providerArtistId)

        val boundedLimit = limit.coerceIn(1, MAX_LIMIT)
        val boundedOffset = (cursor as? CatalogCursor.Offset)?.offset?.coerceAtLeast(0) ?: 0
        val url = "$baseApiUrl/users/${encodeParam(trimmedId)}/tracks?limit=$boundedLimit&offset=$boundedOffset&app_name=$APP_NAME"

        return when (val outcome = fetchJsonObject(url)) {
            is FetchOutcome.Ok -> {
                val dataArray = outcome.root.optJsonArray("data")
                    ?: return CatalogResult.Success(CatalogPage(emptyList()))
                val rawCount = dataArray.size()
                val tracks = dataArray.mapNotNull { elem ->
                    elem?.takeIf(JsonElement::isJsonObject)?.asJsonObject?.let {
                        mapJsonToCatalogTrack(it)
                    }
                }
                val hasMore = rawCount >= boundedLimit
                CatalogResult.Success(
                    CatalogPage(
                        items = tracks,
                        nextCursor = if (hasMore) CatalogCursor.Offset(boundedOffset + rawCount) else null,
                        hasMore = hasMore
                    )
                )
            }
            FetchOutcome.NotFound -> CatalogResult.NotFound(providerId, trimmedId)
            is FetchOutcome.Failure -> CatalogResult.Error(providerId, outcome.message, outcome.cause)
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
        val id = json.optString("id")?.trim()?.takeIf { it.isNotBlank() }
            ?: json.optLong("track_id", 0L).takeIf { it > 0 }?.toString()
            ?: return null
        val title = json.optString("title")?.trim()?.ifBlank { "Unknown Title" } ?: "Unknown Title"

        val userObj = json.optJsonObject("user")
        val providerArtistId = userObj?.optString("id")?.trim()?.takeIf { it.isNotBlank() }
        val artist = userObj?.optString("name")?.trim()?.ifBlank {
            userObj.optString("handle")?.trim()
        } ?: userObj?.optString("handle")?.trim()?.takeIf { it.isNotBlank() }
            ?: "Unknown Artist"

        val durationSec = json.optLong("duration", 0L)
        val durationMs = durationSec * 1000L

        val artworkUrl = resolveArtworkUrl(json.optJsonObject("artwork"))

        val streamableBool = json.optStrictBoolean("is_streamable")
        val isStreamableAllowed = streamableBool != false
        val streamUrl = if (isStreamableAllowed) {
            "$baseApiUrl/tracks/$id/stream?app_name=$APP_NAME"
        } else {
            null
        }
        val isDownloadable = isStreamableAllowed && json.optBoolean("is_downloadable", true)
        val genre = json.optString("genre")?.trim()?.takeIf { it.isNotBlank() }
        val genres = listOfNotNull(genre)
        val album = json.optString("album")?.trim()?.takeIf { it.isNotBlank() }
        val providerAlbumId = json.optString("album_id")?.trim()?.takeIf { it.isNotBlank() }
            ?: json.optString("playlist_id")?.trim()?.takeIf { it.isNotBlank() }
        val releaseDate = json.optString("release_date")?.trim()?.takeIf { it.isNotBlank() }
        val license = json.optString("license")?.trim()?.takeIf { it.isNotBlank() }
        val trackNumber = json.optLong("track_number", 0L).toInt().takeIf { it > 0 } ?: 0
        val playCount = json.optLong("play_count", 0L).takeIf { it > 0L }

        val extra = buildMap {
            streamUrl?.let {
                put("streamUri", it)
                put("streamUrl", it)
                put("audioUrl", it)
            }
            streamableBool?.let { put("isStreamable", it.toString()) }
            put("isDownloadable", isDownloadable.toString())
            genre?.let { put("genre", it) }
            license?.let { put("license", it) }
            providerAlbumId?.let { put("album_id", it) }
            providerArtistId?.let { put("artist_id", it) }
            releaseDate?.let { put("release_date", it) }
            playCount?.let { put("play_count", it.toString()) }
            if (trackNumber > 0) put("track_number", trackNumber.toString())
        }

        val capabilities = if (isStreamableAllowed) {
            listOf("SEARCH", "METADATA", "STREAM")
        } else {
            listOf("SEARCH", "METADATA")
        }

        return ProviderTrack(
            providerId = providerId,
            providerTrackId = id,
            title = title,
            artist = artist,
            album = album,
            artworkUrl = artworkUrl,
            durationMs = durationMs,
            previewUrl = streamUrl,
            genres = genres,
            releaseDate = releaseDate,
            extra = extra,
            streamUri = streamUrl,
            capabilities = capabilities,
            trackNumber = trackNumber,
            providerAlbumId = providerAlbumId,
            providerArtistId = providerArtistId
        )
    }

    private fun mapJsonToCatalogTrack(
        json: JsonObject,
        fallbackAlbum: String? = null,
        fallbackAlbumId: String? = null,
        fallbackTrackNumber: Int = 0
    ): CatalogTrack? {
        val base = mapToProviderTrack(json) ?: return null
        // Strict availability rule: only explicit boolean `is_streamable == true` qualifies as Streamable
        val streamableBool = json.optStrictBoolean("is_streamable")
        val availability = if (streamableBool == true) {
            TrackAvailability.Streamable(streamResolvable = true)
        } else {
            TrackAvailability.MetadataOnly
        }
        val explicitTrackNum = base.trackNumber.takeIf { it > 0 } ?: fallbackTrackNumber
        val albumName = base.album?.takeIf { it.isNotBlank() } ?: fallbackAlbum.orEmpty()
        val albumId = base.providerAlbumId ?: fallbackAlbumId
        val isDownloadable = streamableBool == true && (base.extra["isDownloadable"]?.toBooleanStrictOrNull() == true)

        return CatalogTrack(
            providerId = providerId,
            providerTrackId = base.providerTrackId,
            title = base.title,
            artist = base.artist,
            album = albumName,
            durationMs = base.durationMs,
            artworkUrl = base.artworkUrl,
            trackNumber = explicitTrackNum,
            discNumber = 0,
            year = base.releaseDate?.take(4)?.toIntOrNull() ?: 0,
            genres = base.genres,
            providerAlbumId = albumId,
            providerArtistId = base.providerArtistId,
            availability = availability,
            downloadSupported = isDownloadable
        )
    }

    private fun mapPlaylistToCatalogAlbum(
        json: JsonObject,
        requireAlbumFlag: Boolean
    ): CatalogAlbum? {
        if (requireAlbumFlag && !json.optBoolean("is_album", false)) return null
        val albumId = json.optString("id")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val title = json.optString("playlist_name")?.trim()?.takeIf { it.isNotBlank() }
            ?: json.optString("title")?.trim()?.takeIf { it.isNotBlank() }
            ?: return null

        val userObj = json.optJsonObject("user")
        val artistId = userObj?.optString("id")?.trim()?.takeIf { it.isNotBlank() }
        val artistName = userObj?.optString("name")?.trim()?.takeIf { it.isNotBlank() }
            ?: userObj?.optString("handle")?.trim()?.takeIf { it.isNotBlank() }
            ?: "Unknown Artist"

        val releaseDate = json.optString("release_date")?.trim()?.takeIf { it.isNotBlank() }
        val artworkUrl = resolveArtworkUrl(json.optJsonObject("artwork"))
        val trackCount = json.optLong("track_count", 0L).toInt().takeIf { it > 0 }
            ?: json.optJsonArray("playlist_contents")?.size()
            ?: json.optJsonArray("tracks")?.size()
            ?: 0

        return CatalogAlbum(
            providerId = providerId,
            providerAlbumId = albumId,
            title = title,
            artist = artistName,
            providerArtistId = artistId,
            artworkUrl = artworkUrl,
            year = releaseDate?.take(4)?.toIntOrNull() ?: 0,
            trackCount = trackCount,
            releaseDate = releaseDate,
            collectionType = if (json.optBoolean("is_album", false)) "album" else null
        )
    }

    private fun mapUserToCatalogArtist(json: JsonObject): CatalogArtist? {
        val id = json.optString("id")?.trim()?.takeIf { it.isNotBlank() } ?: return null
        val name = json.optString("name")?.trim()?.takeIf { it.isNotBlank() }
            ?: json.optString("handle")?.trim()?.takeIf { it.isNotBlank() }
            ?: return null
        val artworkUrl = resolveArtworkUrl(json.optJsonObject("profile_picture"))
        val bio = json.optString("bio")?.trim()?.takeIf { it.isNotBlank() }
        val isVerified = json.optBoolean("is_verified", false)

        return CatalogArtist(
            providerId = providerId,
            providerArtistId = id,
            name = name,
            artworkUrl = artworkUrl,
            bio = bio,
            isVerified = isVerified
        )
    }

    private fun resolveArtworkUrl(artworkObj: JsonObject?): String? {
        if (artworkObj == null) return null
        return artworkObj.optString("1000x1000")?.trim()?.takeIf { it.isNotBlank() }
            ?: artworkObj.optString("480x480")?.trim()?.takeIf { it.isNotBlank() }
            ?: artworkObj.optString("150x150")?.trim()?.takeIf { it.isNotBlank() }
    }

    companion object {
        private const val MAX_TRACK_CACHE_ENTRIES = 256
        private const val BASE_API_URL = "https://discoveryprovider.audius.co/v1"
        private const val APP_NAME = "Arclune"
        private const val USER_AGENT = "Mozilla/5.0 (Linux; Android 12) Arclune/1.0"
        private const val MAX_LIMIT = 50

        private fun encodeParam(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name())

        private fun JsonObject.extractDataObject(): JsonObject? {
            val dataElem = get("data") ?: return null
            if (dataElem.isJsonObject) return dataElem.asJsonObject
            if (dataElem.isJsonArray) {
                return dataElem.asJsonArray.firstOrNull()
                    ?.takeIf(JsonElement::isJsonObject)
                    ?.asJsonObject
            }
            return null
        }

        private fun JsonObject.optJsonObject(key: String): JsonObject? =
            get(key)?.takeIf { !it.isJsonNull && it.isJsonObject }?.asJsonObject

        private fun JsonObject.optJsonArray(key: String): JsonArray? =
            get(key)?.takeIf { !it.isJsonNull && it.isJsonArray }?.asJsonArray

        private fun JsonObject.optString(key: String): String? {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull && elem.isJsonPrimitive) elem.asString else null
        }

        private fun JsonObject.optLong(key: String, default: Long = 0L): Long {
            val elem = get(key)
            return if (elem != null && !elem.isJsonNull && elem.isJsonPrimitive) {
                elem.asString.toLongOrNull() ?: default
            } else default
        }

        private fun JsonObject.optBoolean(key: String, default: Boolean = false): Boolean {
            return optStrictBoolean(key) ?: default
        }

        private fun JsonObject.optStrictBoolean(key: String): Boolean? {
            val elem = get(key) ?: return null
            if (elem.isJsonNull || !elem.isJsonPrimitive) return null
            val primitive = elem.asJsonPrimitive
            return when {
                primitive.isBoolean -> primitive.asBoolean
                primitive.isString -> primitive.asString.trim().lowercase().let {
                    when (it) {
                        "true" -> true
                        "false" -> false
                        else -> null
                    }
                }
                else -> null
            }
        }
    }
}
