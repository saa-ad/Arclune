package com.arclune.data.repository

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.lyrics.EnhancedLrcParser
import com.arclune.data.lyrics.EnhancedLrcSerializer
import com.arclune.data.lyrics.JamendoLyricsProvider
import com.arclune.data.lyrics.JioSaavnLyricsProvider
import com.arclune.data.lyrics.JsonLyricsParser
import com.arclune.data.lyrics.LrcLibLyricsProvider
import com.arclune.data.lyrics.LrcParser
import com.arclune.data.lyrics.LyricsDataSource
import com.arclune.data.lyrics.LyricsJsonParser
import com.arclune.data.lyrics.MetadataSanitizer
import com.arclune.data.lyrics.NetEaseLyricsProvider
import com.arclune.data.lyrics.OvhLyricsProvider
import com.arclune.data.lyrics.YouTubeMusicSearchLyricsProvider
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.LyricsRepository
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production-ready [LyricsRepository] implementing offline local sidecar parsing,
 * online multi-provider waterfall resolution, and Room persistence.
 *
 * Universal waterfall resolution strategy:
 * 1. Room Cache (Lookup by deterministic trackId / MD5 hash)
 * 2. LRCLIB (Synced) (Using title/artist)
 * 3. NetEase (Synced) (NEW - Using title/artist)
 * 4. YouTube Music (Synced/Plain) (Using title/artist search flow)
 * 5. OVH API (Plain) (Using title/artist)
 * 6. LRCLIB (Plain) (Fallback from step 2)
 * 7. Unavailable (Cache and return)
 */
@Singleton
class LyricsRepositoryImpl internal constructor(
    private val lrcContentProvider: suspend (Song) -> String?,
    private val jsonContentProvider: suspend (Song) -> String?,
    private val lrcParser: LrcParser,
    private val jsonParser: LyricsJsonParser,
    private val lrcLibLyricsProvider: LrcLibLyricsProvider?,
    private val netEaseLyricsProvider: NetEaseLyricsProvider?,
    private val youTubeMusicSearchLyricsProvider: YouTubeMusicSearchLyricsProvider?,
    private val ovhLyricsProvider: OvhLyricsProvider?,
    private val jioSaavnLyricsProvider: JioSaavnLyricsProvider?,
    private val jamendoLyricsProvider: JamendoLyricsProvider?,
    private val lyricsDao: LyricsDao?,
    private val gson: Gson,
    private val ioDispatcher: CoroutineDispatcher
) : LyricsRepository {

    @Inject
    constructor(
        lyricsDataSource: LyricsDataSource,
        lrcParser: LrcParser,
        lrcLibLyricsProvider: LrcLibLyricsProvider,
        netEaseLyricsProvider: NetEaseLyricsProvider,
        youTubeMusicSearchLyricsProvider: YouTubeMusicSearchLyricsProvider,
        ovhLyricsProvider: OvhLyricsProvider,
        lyricsDao: LyricsDao,
        gson: Gson,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ) : this(
        lrcContentProvider = { song -> lyricsDataSource.readLrcContent(song) },
        jsonContentProvider = { song -> lyricsDataSource.readJsonContent(song) },
        lrcParser = lrcParser,
        jsonParser = LyricsJsonParser(),
        lrcLibLyricsProvider = lrcLibLyricsProvider,
        netEaseLyricsProvider = netEaseLyricsProvider,
        youTubeMusicSearchLyricsProvider = youTubeMusicSearchLyricsProvider,
        ovhLyricsProvider = ovhLyricsProvider,
        jioSaavnLyricsProvider = null,
        jamendoLyricsProvider = null,
        lyricsDao = lyricsDao,
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    // Legacy constructor for existing tests and offline-only scenarios
    constructor(
        lyricsDataSource: LyricsDataSource,
        lrcParser: LrcParser
    ) : this(
        lrcContentProvider = { song -> lyricsDataSource.readLrcContent(song) },
        jsonContentProvider = { song -> lyricsDataSource.readJsonContent(song) },
        lrcParser = lrcParser,
        jsonParser = LyricsJsonParser(),
        lrcLibLyricsProvider = null,
        netEaseLyricsProvider = null,
        youTubeMusicSearchLyricsProvider = null,
        ovhLyricsProvider = null,
        jioSaavnLyricsProvider = null,
        jamendoLyricsProvider = null,
        lyricsDao = null,
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    // Legacy 4-parameter test constructor for word-level JSON tests
    // Phase 1.1: accepts an overridable ioDispatcher (default real IO, as in
    // production) so virtual-time tests can inject their test dispatcher
    // instead of depending on getLyrics running inline on the caller.
    internal constructor(
        lrcContentProvider: suspend (Song) -> String?,
        jsonContentProvider: suspend (Song) -> String?,
        lrcParser: LrcParser,
        jsonParser: LyricsJsonParser,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        lrcContentProvider = lrcContentProvider,
        jsonContentProvider = jsonContentProvider,
        lrcParser = lrcParser,
        jsonParser = jsonParser,
        lrcLibLyricsProvider = null,
        netEaseLyricsProvider = null,
        youTubeMusicSearchLyricsProvider = null,
        ovhLyricsProvider = null,
        jioSaavnLyricsProvider = null,
        jamendoLyricsProvider = null,
        lyricsDao = null,
        gson = Gson(),
        ioDispatcher = ioDispatcher
    )

    // Secondary test constructor for backward compatibility with existing unit tests
    internal constructor(
        contentProvider: suspend (Song) -> String?,
        lrcParser: LrcParser
    ) : this(
        lrcContentProvider = contentProvider,
        jsonContentProvider = { null },
        lrcParser = lrcParser,
        jsonParser = LyricsJsonParser(),
        lrcLibLyricsProvider = null,
        netEaseLyricsProvider = null,
        youTubeMusicSearchLyricsProvider = null,
        ovhLyricsProvider = null,
        jioSaavnLyricsProvider = null,
        jamendoLyricsProvider = null,
        lyricsDao = null,
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    // Phase 8 constructor for testing online waterfall resolution
    constructor(
        lrcLibLyricsProvider: LrcLibLyricsProvider,
        jioSaavnLyricsProvider: JioSaavnLyricsProvider,
        jamendoLyricsProvider: JamendoLyricsProvider,
        lyricsDao: LyricsDao?,
        gson: Gson = Gson(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        lrcContentProvider = { null },
        jsonContentProvider = { null },
        lrcParser = LrcParser(),
        jsonParser = LyricsJsonParser(),
        lrcLibLyricsProvider = lrcLibLyricsProvider,
        netEaseLyricsProvider = null,
        youTubeMusicSearchLyricsProvider = null,
        ovhLyricsProvider = null,
        jioSaavnLyricsProvider = jioSaavnLyricsProvider,
        jamendoLyricsProvider = jamendoLyricsProvider,
        lyricsDao = lyricsDao,
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    // Phase 10 constructor for multi-provider waterfall
    constructor(
        lrcLibLyricsProvider: LrcLibLyricsProvider?,
        jioSaavnLyricsProvider: JioSaavnLyricsProvider?,
        jamendoLyricsProvider: JamendoLyricsProvider?,
        youTubeMusicSearchLyricsProvider: YouTubeMusicSearchLyricsProvider?,
        ovhLyricsProvider: OvhLyricsProvider?,
        lyricsDao: LyricsDao?,
        gson: Gson = Gson(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        lrcContentProvider = { null },
        jsonContentProvider = { null },
        lrcParser = LrcParser(),
        jsonParser = LyricsJsonParser(),
        lrcLibLyricsProvider = lrcLibLyricsProvider,
        netEaseLyricsProvider = null,
        youTubeMusicSearchLyricsProvider = youTubeMusicSearchLyricsProvider,
        ovhLyricsProvider = ovhLyricsProvider,
        jioSaavnLyricsProvider = jioSaavnLyricsProvider,
        jamendoLyricsProvider = jamendoLyricsProvider,
        lyricsDao = lyricsDao,
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    // Universal constructor for testing the full multi-provider waterfall with NetEase
    constructor(
        lrcLibLyricsProvider: LrcLibLyricsProvider?,
        netEaseLyricsProvider: NetEaseLyricsProvider?,
        youTubeMusicSearchLyricsProvider: YouTubeMusicSearchLyricsProvider?,
        ovhLyricsProvider: OvhLyricsProvider?,
        lyricsDao: LyricsDao?,
        gson: Gson = Gson(),
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        lrcContentProvider = { null },
        jsonContentProvider = { null },
        lrcParser = LrcParser(),
        jsonParser = LyricsJsonParser(),
        lrcLibLyricsProvider = lrcLibLyricsProvider,
        netEaseLyricsProvider = netEaseLyricsProvider,
        youTubeMusicSearchLyricsProvider = youTubeMusicSearchLyricsProvider,
        ovhLyricsProvider = ovhLyricsProvider,
        jioSaavnLyricsProvider = null,
        jamendoLyricsProvider = null,
        lyricsDao = lyricsDao,
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    // Reactive flow for current playback lyrics
    private val _lyricsState = MutableStateFlow<LyricsState>(LyricsState.Unavailable)
    override val lyricsState: StateFlow<LyricsState> = _lyricsState.asStateFlow()

    // In-memory cache for parsed local song lyrics.
    // Phase 1.1: ConcurrentHashMap — getLyrics used to run on the Main caller
    // while resolveLyrics/cacheAndEmit wrote from IO, racing on a plain map.
    private val lyricsCache = java.util.concurrent.ConcurrentHashMap<String, List<LyricsLine>>()
    // In-memory per-song playback offset adjustments (same cross-thread shape).
    private val offsetCache = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private val jsonLyricsParser = JsonLyricsParser()
    private val enhancedLrcParser = EnhancedLrcParser()

    /**
     * Resolves plain or synchronized lyrics universally using generic metadata.
     * Caches result locally in Room by deterministic ID. Runs strictly on [ioDispatcher].
     */
    override suspend fun resolveLyrics(
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long
    ): LyricsState = withContext(ioDispatcher) {
        val trimmedTitle = title.trim()
        val trimmedArtist = artist.trim()
        val cacheKey = LyricsEntity.getDeterministicId(trackId, trimmedTitle, trimmedArtist)

        if (cacheKey.isEmpty() && trimmedTitle.isEmpty() && trimmedArtist.isEmpty()) {
            _lyricsState.value = LyricsState.Unavailable
            return@withContext LyricsState.Unavailable
        }

        // 1. Room Cache: (Lookup by deterministic trackId/hash)
        val cachedEntity = try {
            lyricsDao?.getLyricsByTrackId(cacheKey)
        } catch (_: Exception) {
            null
        }

        if (cachedEntity != null) {
            val cachedState = try {
                entityToLyricsState(cachedEntity)
            } catch (_: Exception) {
                null
            }
            if (cachedState is LyricsState.Synced || cachedState is LyricsState.Plain) {
                _lyricsState.value = cachedState
                return@withContext cachedState
            } else {
                // If deserialization fails (because cached text is old/incompatible),
                // DO NOT return Unavailable or NotFound. Treat as empty cache and proceed down waterfall.
                try {
                    lyricsDao?.deleteLyrics(cacheKey)
                } catch (_: Exception) {}
            }
        }

        // Retrieve saved offset for this track if user previously adjusted it
        val savedOffsetMs = try {
            lyricsDao?.getLyricsOffsetMs(cacheKey) ?: offsetCache[cacheKey] ?: 0L
        } catch (_: Exception) {
            offsetCache[cacheKey] ?: 0L
        }

        // Pass ONLY the sanitized title and primary artist to the network waterfall
        val sanitized = MetadataSanitizer.sanitize(trimmedTitle, trimmedArtist)
        val searchTitle = sanitized.title.ifEmpty { trimmedTitle }
        val searchArtist = sanitized.artist.ifEmpty { trimmedArtist }

        val networkResult = executeNetworkWaterfall(
            cacheKey = cacheKey,
            searchTitle = searchTitle,
            searchArtist = searchArtist,
            durationMs = durationMs,
            savedOffsetMs = savedOffsetMs,
            trackId = trackId,
            prioritizeNetEase = false
        )

        _lyricsState.value = networkResult
        return@withContext networkResult
    }

    override suspend fun forceRefreshLyrics(
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long,
        filePath: String?
    ): LyricsState = withContext(ioDispatcher) {
        val trimmedTitle = title.trim()
        val trimmedArtist = artist.trim()
        val cacheKey = LyricsEntity.getDeterministicId(trackId, trimmedTitle, trimmedArtist)

        // 1. Evict in-memory caches so stale state is never returned
        lyricsCache.remove(trackId)
        lyricsCache.remove(cacheKey)
        offsetCache.remove(cacheKey)
        offsetCache.remove(trackId)

        // 2. Delete existing lyrics payload from Room database
        if (lyricsDao != null) {
            try {
                if (cacheKey.isNotEmpty()) lyricsDao.deleteLyrics(cacheKey)
                if (trackId.isNotEmpty() && trackId != cacheKey) lyricsDao.deleteLyrics(trackId)
            } catch (_: Exception) {}
        }

        // 3. Delete any existing $basePath.lrc or $basePath.json files for this track on disk
        if (!filePath.isNullOrBlank()) {
            try {
                val cleanBase = if (filePath.contains(".")) filePath.substringBeforeLast(".") else filePath
                java.io.File("$cleanBase.lrc").takeIf { it.exists() }?.delete()
                java.io.File("$cleanBase.json").takeIf { it.exists() }?.delete()
            } catch (_: Exception) {}
        }

        // 4. Immediately trigger a fresh network fetch traversing the provider waterfall (NetEase -> LRCLIB -> OVH)
        val sanitized = MetadataSanitizer.sanitize(trimmedTitle, trimmedArtist)
        val searchTitle = sanitized.title.ifEmpty { trimmedTitle }
        val searchArtist = sanitized.artist.ifEmpty { trimmedArtist }

        val freshState = executeNetworkWaterfall(
            cacheKey = cacheKey.ifEmpty { trackId },
            searchTitle = searchTitle,
            searchArtist = searchArtist,
            durationMs = durationMs,
            savedOffsetMs = 0L,
            trackId = trackId,
            prioritizeNetEase = true
        )

        _lyricsState.value = freshState
        freshState
    }

    override suspend fun forceRefreshLyrics(providerTrackId: String): LyricsState =
        forceRefreshLyrics(
            trackId = providerTrackId,
            title = "",
            artist = "",
            durationMs = 0L,
            filePath = null
        )

    override suspend fun forceRefreshLyrics(song: Song): LyricsState =
        forceRefreshLyrics(
            trackId = song.providerTrackId ?: song.id.value,
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs,
            filePath = song.uri.path
        )

    private suspend fun executeNetworkWaterfall(
        cacheKey: String,
        searchTitle: String,
        searchArtist: String,
        durationMs: Long,
        savedOffsetMs: Long,
        trackId: String = "",
        prioritizeNetEase: Boolean = false
    ): LyricsState {
        // Priority 1: NetEase if prioritized for word-level sync
        if (prioritizeNetEase) {
            val netEaseResult = fetchNetEase(searchTitle, searchArtist, savedOffsetMs)
            if (netEaseResult is LyricsState.Synced) {
                cacheAndEmit(cacheKey, netEaseResult)
                return netEaseResult
            }
        }

        // LRCLIB (Synced)
        val lrcResult = try {
            lrcLibLyricsProvider?.getLyrics(
                trackName = searchTitle,
                artistName = searchArtist,
                albumName = null,
                durationSeconds = if (durationMs > 0L) (durationMs / 1000L).toInt() else null
            ) ?: LyricsState.Unavailable
        } catch (_: IOException) {
            LyricsState.Unavailable
        } catch (_: HttpException) {
            LyricsState.Unavailable
        } catch (_: Exception) {
            LyricsState.Unavailable
        }

        val finalLrcResult = if (lrcResult is LyricsState.Synced && lrcResult.offsetMs == 0L && savedOffsetMs != 0L) {
            lrcResult.copy(offsetMs = savedOffsetMs)
        } else {
            lrcResult
        }

        if (finalLrcResult is LyricsState.Synced) {
            cacheAndEmit(cacheKey, finalLrcResult)
            return finalLrcResult
        }

        // NetEase (Synced) if not prioritized above
        if (!prioritizeNetEase) {
            val netEaseResult = fetchNetEase(searchTitle, searchArtist, savedOffsetMs)
            if (netEaseResult is LyricsState.Synced) {
                cacheAndEmit(cacheKey, netEaseResult)
                return netEaseResult
            }
        }

        // Native provider step (if present and trackId has provider ID)
        if (trackId.isNotBlank() && (jioSaavnLyricsProvider != null || jamendoLyricsProvider != null)) {
            val nativeResult = try {
                val jio = jioSaavnLyricsProvider?.getLyrics(trackId)
                if (jio is LyricsState.Synced || jio is LyricsState.Plain) {
                    jio
                } else {
                    jamendoLyricsProvider?.getLyrics(trackId) ?: LyricsState.Unavailable
                }
            } catch (_: IOException) {
                LyricsState.Unavailable
            } catch (_: HttpException) {
                LyricsState.Unavailable
            } catch (_: Exception) {
                LyricsState.Unavailable
            }

            val finalNativeResult = if (nativeResult is LyricsState.Synced && nativeResult.offsetMs == 0L && savedOffsetMs != 0L) {
                nativeResult.copy(offsetMs = savedOffsetMs)
            } else {
                nativeResult
            }

            if (finalNativeResult is LyricsState.Synced || finalNativeResult is LyricsState.Plain) {
                cacheAndEmit(cacheKey, finalNativeResult)
                return finalNativeResult
            }
        }

        // YouTube Music (Synced/Plain)
        val ytmResult = try {
            youTubeMusicSearchLyricsProvider?.getLyrics(
                title = searchTitle,
                artist = searchArtist
            ) ?: LyricsState.Unavailable
        } catch (_: IOException) {
            LyricsState.Unavailable
        } catch (_: HttpException) {
            LyricsState.Unavailable
        } catch (_: Exception) {
            LyricsState.Unavailable
        }

        val finalYtmResult = if (ytmResult is LyricsState.Synced && ytmResult.offsetMs == 0L && savedOffsetMs != 0L) {
            ytmResult.copy(offsetMs = savedOffsetMs)
        } else {
            ytmResult
        }

        if (finalYtmResult is LyricsState.Synced) {
            cacheAndEmit(cacheKey, finalYtmResult)
            return finalYtmResult
        }
        if (finalYtmResult is LyricsState.Plain) {
            cacheAndEmit(cacheKey, finalYtmResult)
            return finalYtmResult
        }

        // OVH API (Plain)
        val ovhResult = try {
            ovhLyricsProvider?.getLyrics(
                artist = searchArtist,
                title = searchTitle
            ) ?: LyricsState.Unavailable
        } catch (_: IOException) {
            LyricsState.Unavailable
        } catch (_: HttpException) {
            LyricsState.Unavailable
        } catch (_: Exception) {
            LyricsState.Unavailable
        }

        if (ovhResult is LyricsState.Plain) {
            cacheAndEmit(cacheKey, ovhResult)
            return ovhResult
        }

        // LRCLIB (Plain fallback)
        if (lrcResult is LyricsState.Plain) {
            cacheAndEmit(cacheKey, lrcResult)
            return lrcResult
        }

        // Unavailable: Never cache in Room, only emit and return
        _lyricsState.value = LyricsState.Unavailable
        return LyricsState.Unavailable
    }

    private suspend fun fetchNetEase(title: String, artist: String, savedOffsetMs: Long): LyricsState {
        val netEaseResult = try {
            netEaseLyricsProvider?.getLyrics(
                title = title,
                artist = artist
            ) ?: LyricsState.Unavailable
        } catch (_: IOException) {
            LyricsState.Unavailable
        } catch (_: HttpException) {
            LyricsState.Unavailable
        } catch (_: Exception) {
            LyricsState.Unavailable
        }

        return if (netEaseResult is LyricsState.Synced && netEaseResult.offsetMs == 0L && savedOffsetMs != 0L) {
            netEaseResult.copy(offsetMs = savedOffsetMs)
        } else {
            netEaseResult
        }
    }

    override suspend fun resolveLyrics(track: ProviderTrack): LyricsState =
        resolveLyrics(
            trackId = track.providerTrackId,
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs
        )

    /**
     * Observes lyrics cached in Room for a specific [trackId] reactively.
     */
    fun observeLyrics(trackId: String): Flow<LyricsState> {
        return lyricsDao?.observeLyricsByTrackId(trackId)?.map { entity ->
            if (entity != null) entityToLyricsState(entity) else LyricsState.Unavailable
        } ?: emptyFlow()
    }

    private suspend fun cacheAndEmit(trackId: String, state: LyricsState) {
        _lyricsState.value = state
        if (lyricsDao != null && trackId.isNotBlank()) {
            val entity = when (state) {
                is LyricsState.Synced -> LyricsEntity(
                    providerTrackId = trackId,
                    lyricsType = "SYNCED",
                    plainText = null,
                    syncedLyricsJson = EnhancedLrcSerializer.serialize(state.lines),
                    updatedAt = System.currentTimeMillis(),
                    offsetMs = state.offsetMs
                )
                is LyricsState.Plain -> LyricsEntity(
                    providerTrackId = trackId,
                    lyricsType = "PLAIN",
                    plainText = state.text,
                    syncedLyricsJson = null,
                    updatedAt = System.currentTimeMillis(),
                    offsetMs = 0L
                )
                is LyricsState.Unavailable,
                is LyricsState.NotFound -> null // NEVER cache Unavailable or NotFound in Room
            } ?: return

            try {
                lyricsDao.insertLyrics(entity)
            } catch (_: Exception) {
                // Room cache failure must not affect runtime execution
            }
        }
    }

    private fun entityToLyricsState(entity: LyricsEntity): LyricsState {
        return when (entity.lyricsType) {
            "SYNCED" -> {
                val content = entity.syncedLyricsJson
                if (!content.isNullOrBlank()) {
                    val trimmed = content.trim()
                    // If legacy JSON format (starts with '[' and contains '{' or starts with '{')
                    if ((trimmed.startsWith("[") && trimmed.contains("{")) || trimmed.startsWith("{")) {
                        try {
                            val type = object : TypeToken<List<SyncedLine>>() {}.type
                            val lines: List<SyncedLine>? = gson.fromJson(trimmed, type)
                            if (!lines.isNullOrEmpty()) {
                                LyricsState.Synced(lines = lines, offsetMs = entity.offsetMs)
                            } else {
                                val parsed = jsonLyricsParser.parse(trimmed)
                                if (parsed.isNotEmpty()) {
                                    LyricsState.Synced(lines = parsed, offsetMs = entity.offsetMs)
                                } else {
                                    LyricsState.Unavailable
                                }
                            }
                        } catch (_: Exception) {
                            val parsed = jsonLyricsParser.parse(trimmed)
                            if (parsed.isNotEmpty()) {
                                LyricsState.Synced(lines = parsed, offsetMs = entity.offsetMs)
                            } else {
                                LyricsState.Unavailable
                            }
                        }
                    } else {
                        // Canonical Enhanced LRC format
                        val parsed = enhancedLrcParser.parse(trimmed)
                        if (parsed.isNotEmpty()) {
                            LyricsState.Synced(lines = parsed, offsetMs = entity.offsetMs)
                        } else {
                            LyricsState.Unavailable
                        }
                    }
                } else {
                    LyricsState.Unavailable
                }
            }
            "PLAIN" -> {
                if (!entity.plainText.isNullOrBlank()) {
                    LyricsState.Plain(entity.plainText)
                } else {
                    LyricsState.Unavailable
                }
            }
            else -> LyricsState.Unavailable
        }
    }

    /**
     * Returns parsed lyrics for [song]. Results are cached; the file is read
     * and parsed at most once per song per process lifetime.
     *
     * Prioritizes word-level JSON sidecar when available; falls back to standard
     * line-level LRC when JSON is absent; and falls back to universal waterfall
     * resolution when local sidecars are absent.
     */
    override suspend fun getLyrics(song: Song): List<LyricsLine> = withContext(ioDispatcher) {
        // Phase 1.1: the JSON/LRC regex-heavy parsing below ran on the Main
        // caller (viewModelScope). Reads are already IO inside the providers;
        // the parse itself is CPU and belongs here with the rest of the repo.
        lyricsCache[song.id.value]?.let { return@withContext it }

        // Strategy A: Word-level JSON sidecar
        val jsonContent = try {
            jsonContentProvider(song)
        } catch (_: Exception) {
            null
        }

        if (!jsonContent.isNullOrBlank()) {
            val jsonLyrics = jsonParser.parse(jsonContent)
            if (jsonLyrics.isNotEmpty()) {
                lyricsCache[song.id.value] = jsonLyrics
                return@withContext jsonLyrics
            }
        }

        // Strategy B: Standard LRC sidecar
        val content = lrcContentProvider(song)
        val lyrics = lrcParser.parse(content)
        if (lyrics.isNotEmpty()) {
            lyricsCache[song.id.value] = lyrics
            return@withContext lyrics
        }

        // Strategy C: Universal waterfall resolution (covers local MP3s, downloads, and online streams)
        val onlineState = resolveLyrics(
            trackId = song.providerTrackId ?: "",
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs
        )
        val converted = when (onlineState) {
            is LyricsState.Synced -> onlineState.lines.map {
                LyricsLine(
                    timestampMs = it.timeMs,
                    text = it.text,
                    endTimestampMs = it.words.lastOrNull()?.endMs,
                    words = it.words
                )
            }
            is LyricsState.Plain -> {
                onlineState.text.lines()
                    .filter { it.isNotBlank() }
                    .mapIndexed { idx, line ->
                        LyricsLine(timestampMs = idx * 3000L, text = line)
                    }
            }
            is LyricsState.Unavailable,
            is LyricsState.NotFound -> emptyList()
        }
        if (converted.isNotEmpty()) {
            lyricsCache[song.id.value] = converted
            return@withContext converted
        }

        emptyList()
    }

    override suspend fun getLyricsOffsetMs(songId: String): Long = withContext(ioDispatcher) {
        offsetCache[songId]?.let { return@withContext it }
        try {
            val fromDao = lyricsDao?.getLyricsOffsetMs(songId)
            if (fromDao != null) {
                offsetCache[songId] = fromDao
                return@withContext fromDao
            }
        } catch (_: Exception) {}
        0L
    }

    override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) = withContext(ioDispatcher) {
        offsetCache[songId] = offsetMs
        try {
            lyricsDao?.updateLyricsOffsetMs(songId, offsetMs)
        } catch (_: Exception) {}
        val currentState = _lyricsState.value
        if (currentState is LyricsState.Synced) {
            _lyricsState.value = currentState.copy(offsetMs = offsetMs)
        }
    }
}
