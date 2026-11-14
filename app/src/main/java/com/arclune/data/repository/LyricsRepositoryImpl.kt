package com.arclune.data.repository

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.db.LyricsDao
import com.arclune.data.db.LyricsEntity
import com.arclune.data.lyrics.AmllLyricsProvider
import com.arclune.data.lyrics.EnhancedLrcParser
import com.arclune.data.lyrics.EnhancedLrcSerializer
import com.arclune.data.lyrics.JamendoLyricsProvider
import com.arclune.data.lyrics.JioSaavnLyricsProvider
import com.arclune.data.lyrics.JsonLyricsParser
import com.arclune.data.lyrics.KuGouLyricsProvider
import com.arclune.data.lyrics.LrcLibLyricsProvider
import com.arclune.data.lyrics.LrcParser
import com.arclune.data.lyrics.LyricsCandidate
import com.arclune.data.lyrics.LyricsCandidateFormat
import com.arclune.data.lyrics.LyricsCandidateRanker
import com.arclune.data.lyrics.LyricsCandidateResolver
import com.arclune.data.lyrics.LyricsDataSource
import com.arclune.data.lyrics.LyricsJsonParser
import com.arclune.data.lyrics.LyricsProvider
import com.arclune.data.lyrics.LyricsProviderNames
import com.arclune.data.lyrics.LyricsProviderPreferenceStore
import com.arclune.data.lyrics.LyricsTrackMetadata
import com.arclune.data.lyrics.InMemoryLyricsProviderPreferenceStore
import com.arclune.data.lyrics.MetadataSanitizer
import com.arclune.data.lyrics.NetEaseLyricsProvider
import com.arclune.data.lyrics.OvhLyricsProvider
import com.arclune.data.lyrics.QqMusicLyricsProvider
import com.arclune.data.lyrics.YouTubeMusicSearchLyricsProvider
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsSourceOption
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.Song
import com.arclune.domain.model.SyncedLine
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.LyricsRepository
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Production-ready [LyricsRepository] implementing offline local sidecar parsing,
 * candidate-based multi-provider resolution, and Room persistence.
 *
 * Resolution strategy (source-agnostic candidate pipeline):
 * 1. Room Cache (deterministic trackId / MD5 hash)
 * 2. Local sidecars via [getLyrics] (JSON word-sync, then LRC) — authoritative
 * 3. Parallel candidate discovery across LRCLIB, NetEase, QQ, KuGou,
 *    YouTube Music, OVH, JioSaavn/Jamendo exact-ID
 * 4. Parsing -> validation -> centralized ranking -> best valid lyrics
 * 5. Unavailable (never cached)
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
    private val qqMusicLyricsProvider: QqMusicLyricsProvider?,
    private val kuGouLyricsProvider: KuGouLyricsProvider?,
    private val amllLyricsProvider: AmllLyricsProvider? = null,
    private val preferenceStore: LyricsProviderPreferenceStore = InMemoryLyricsProviderPreferenceStore(),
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
        qqMusicLyricsProvider: QqMusicLyricsProvider,
        kuGouLyricsProvider: KuGouLyricsProvider,
        jioSaavnLyricsProvider: JioSaavnLyricsProvider,
        jamendoLyricsProvider: JamendoLyricsProvider,
        amllLyricsProvider: AmllLyricsProvider,
        lyricsDao: LyricsDao,
        gson: Gson,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher,
        preferenceStore: LyricsProviderPreferenceStore
    ) : this(
        lrcContentProvider = { song -> lyricsDataSource.readLrcContent(song) },
        jsonContentProvider = { song -> lyricsDataSource.readJsonContent(song) },
        lrcParser = lrcParser,
        jsonParser = LyricsJsonParser(),
        lrcLibLyricsProvider = lrcLibLyricsProvider,
        netEaseLyricsProvider = netEaseLyricsProvider,
        youTubeMusicSearchLyricsProvider = youTubeMusicSearchLyricsProvider,
        ovhLyricsProvider = ovhLyricsProvider,
        jioSaavnLyricsProvider = jioSaavnLyricsProvider,
        jamendoLyricsProvider = jamendoLyricsProvider,
        qqMusicLyricsProvider = qqMusicLyricsProvider,
        kuGouLyricsProvider = kuGouLyricsProvider,
        amllLyricsProvider = amllLyricsProvider,
        lyricsDao = lyricsDao,
        gson = gson,
        ioDispatcher = ioDispatcher,
        preferenceStore = preferenceStore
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
        qqMusicLyricsProvider = null,
        kuGouLyricsProvider = null,
        lyricsDao = null,
        gson = Gson(),
        ioDispatcher = Dispatchers.IO
    )

    // Legacy 4-parameter test constructor for word-level JSON tests.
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
        qqMusicLyricsProvider = null,
        kuGouLyricsProvider = null,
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
        qqMusicLyricsProvider = null,
        kuGouLyricsProvider = null,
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
        qqMusicLyricsProvider = null,
        kuGouLyricsProvider = null,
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
        qqMusicLyricsProvider = null,
        kuGouLyricsProvider = null,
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
        qqMusicLyricsProvider = null,
        kuGouLyricsProvider = null,
        lyricsDao = lyricsDao,
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    /**
     * Full candidate-pipeline constructor (tests + future DI): every provider
     * participates as a [LyricsProvider] and the resolver ranks winners.
     */
    constructor(
        lrcLibLyricsProvider: LrcLibLyricsProvider?,
        netEaseLyricsProvider: NetEaseLyricsProvider?,
        youTubeMusicSearchLyricsProvider: YouTubeMusicSearchLyricsProvider?,
        ovhLyricsProvider: OvhLyricsProvider?,
        jioSaavnLyricsProvider: JioSaavnLyricsProvider?,
        jamendoLyricsProvider: JamendoLyricsProvider?,
        qqMusicLyricsProvider: QqMusicLyricsProvider?,
        kuGouLyricsProvider: KuGouLyricsProvider?,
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
        jioSaavnLyricsProvider = jioSaavnLyricsProvider,
        jamendoLyricsProvider = jamendoLyricsProvider,
        qqMusicLyricsProvider = qqMusicLyricsProvider,
        kuGouLyricsProvider = kuGouLyricsProvider,
        lyricsDao = lyricsDao,
        gson = gson,
        ioDispatcher = ioDispatcher
    )

    // Reactive flow for current playback lyrics
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val _lyricsState = MutableStateFlow<LyricsState>(LyricsState.Unavailable)
    override val lyricsState: StateFlow<LyricsState> = _lyricsState.asStateFlow()

    // Choose-lyrics surface: validated usable options + active provider id.
    // Published authority-gated alongside lyricsState; same source of truth.
    private val _lyricsOptions = MutableStateFlow<List<LyricsSourceOption>>(emptyList())
    override val lyricsOptions: StateFlow<List<LyricsSourceOption>> = _lyricsOptions.asStateFlow()

    private val _activeLyricsProviderId = MutableStateFlow<String?>(null)
    override val activeLyricsProviderId: StateFlow<String?> = _activeLyricsProviderId.asStateFlow()

    /**
     * Last completed network resolution, retained so Choose lyrics can apply
     * an already-validated candidate without re-hitting the network, and so a
     * manual selection can be re-checked when the track context matches.
     */
    private data class LastResolution(
        val cacheKey: String,
        val metadata: LyricsTrackMetadata,
        val scored: List<LyricsCandidateRanker.ScoredCandidate>,
        val winnerId: String?
    )

    private var lastResolution: LastResolution? = null

    /**
     * In-flight network discoveries keyed by normalized track identity.
     *
     * A single track change currently triggers two automatic resolutions for
     * the same track (the ViewModel's direct resolve plus GetLyricsUseCase's
     * internal resolve). Without coalescing, every track change would sweep
     * all providers twice. Each caller keeps its own authority generation and
     * post-processing; only the expensive network+scoring sweep is shared.
     * One waiter's cancellation never cancels the shared work for the others:
     * a waiter whose scope is still alive takes over ownership on failure.
     */
    private val inFlightLock = Any()
    private val inFlightDiscoveries =
        mutableMapOf<String, CompletableDeferred<LyricsCandidateResolver.ResolveResult?>>()

    /**
     * Result-authority guard for the shared [lyricsState] flow.
     *
     * Multiple resolutions can be in flight at once (per-song duplicate
     * launches, rapid track changes). Every [resolveLyrics]/[forceRefreshLyrics]
     * call claims a generation synchronously at call time; only the latest
     * generation may publish to [lyricsState]. Older completions still RETURN
     * their result to their own caller (so `getLyrics` conversion is unaffected)
     * but can never overwrite newer shared state. In particular a stale
     * Unavailable/Plain can never erase a current Synced, and a previous
     * track's result can never mutate the current track's state.
     */
    private val authorityLock = Any()
    private var resolutionGeneration: Long = 0L

    override fun clearLyrics() {
        synchronized(authorityLock) {
            resolutionGeneration += 1
            _lyricsState.value = LyricsState.Unavailable
            _lyricsOptions.value = emptyList()
            _activeLyricsProviderId.value = null
            lastResolution = null
        }
    }

    /** Claims the next generation for a new resolution request. Call-time ordered. */
    private fun claimResolution(): Long = synchronized(authorityLock) {
        resolutionGeneration += 1
        resolutionGeneration
    }

    /** Returns true if [generation] is still the latest request. */
    private fun isCurrentResolution(generation: Long): Boolean = synchronized(authorityLock) {
        generation == resolutionGeneration
    }

    /** Publishes [state] only if [generation] is still the latest request. */
    private fun publishIfCurrent(generation: Long, state: LyricsState) {
        if (isCurrentResolution(generation)) {
            _lyricsState.value = state
        }
    }

    /**
     * Drops a previous track's retained candidate set when the current track
     * is served from a local hit (Room cache or sidecar) that carries no
     * validated candidates. Without this, Choose lyrics would keep listing
     * the PREVIOUS track's providers with a wrong active checkmark.
     * Authority-gated like all publishes; a superseded request clears nothing.
     */
    private fun clearStaleOptionsIfKeyChanged(
        generation: Long,
        cacheKey: String,
        metadata: LyricsTrackMetadata
    ) {
        if (generation >= 0L && !isCurrentResolution(generation)) return
        val current = synchronized(authorityLock) { lastResolution }
        if (current?.cacheKey == cacheKey) return
        lastResolution = LastResolution(
            cacheKey = cacheKey,
            metadata = metadata,
            scored = emptyList(),
            winnerId = null
        )
        publishOptionsIfCurrent(generation, lastResolution)
    }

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
        durationMs: Long,
        provider: String?
    ): LyricsState {
        // Claim authority synchronously at call time so overlapping requests
        // are ordered exactly as observed by callers (track-change order).
        val generation = claimResolution()
        return withContext(ioDispatcher) {
            val trimmedTitle = title.trim()
            val trimmedArtist = artist.trim()
            val cacheKey = LyricsEntity.getDeterministicId(trackId, trimmedTitle, trimmedArtist)

            if (cacheKey.isEmpty() && trimmedTitle.isEmpty() && trimmedArtist.isEmpty()) {
                val terminal = LyricsState.Unavailable
                publishIfCurrent(generation, terminal)
                return@withContext terminal
            }

        // 1. Room Cache: (Lookup by deterministic trackId/hash)
        val cachedEntity = try {
            lyricsDao?.getLyricsByTrackId(cacheKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        if (cachedEntity != null) {
            val cachedState = try {
                entityToLyricsState(cachedEntity)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (cachedState is LyricsState.Synced || cachedState is LyricsState.Plain) {
                // Structural revalidation: a cached payload that is no longer
                // structurally plausible (non-monotonic, absurd timeline vs the
                // current track duration) is treated as a miss, evicted, and
                // re-resolved — a stale bad candidate must not pin the track.
                // Semantic wrong-song detection is not possible from cache
                // alone; use Choose lyrics / Reload lyrics to escape it.
                val structurallyValid = when (cachedState) {
                    is LyricsState.Synced ->
                        isCachedSyncedStructurallyValid(cachedState.lines, durationMs)
                    is LyricsState.Plain -> cachedState.text.isNotBlank()
                    else -> false
                }
                if (structurallyValid) {
                    clearStaleOptionsIfKeyChanged(
                        generation,
                        cacheKey,
                        LyricsTrackMetadata.from(
                            title = trimmedTitle,
                            artist = trimmedArtist,
                            durationMs = durationMs
                        )
                    )
                    publishIfCurrent(generation, cachedState)

                    // Phase 10D: If cache hit is only Plain text, attempt background discovery for Synced lyrics
                    if (cachedState is LyricsState.Plain) {
                        scope.launch {
                            try {
                                val sanitizedMeta = MetadataSanitizer.sanitize(trimmedTitle, trimmedArtist)
                                val upgraded = executeNetworkWaterfall(
                                    cacheKey = cacheKey,
                                    searchTitle = sanitizedMeta.title.ifEmpty { trimmedTitle },
                                    searchArtist = sanitizedMeta.artist.ifEmpty { trimmedArtist },
                                    durationMs = durationMs,
                                    savedOffsetMs = cachedEntity.offsetMs,
                                    trackId = trackId,
                                    generation = generation,
                                    provider = provider
                                )
                                if (upgraded is LyricsState.Synced) {
                                    publishIfCurrent(generation, upgraded)
                                }
                            } catch (_: Exception) {}
                        }
                    }

                    return@withContext cachedState
                }
            }
            // Deserialization failure or structural invalidity: treat as empty
            // cache and proceed to network. Evict so the bad entry cannot pin.
            try {
                lyricsDao?.deleteLyrics(cacheKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {}
        }

        // Retrieve saved offset for this track if user previously adjusted it
        val savedOffsetMs = try {
            lyricsDao?.getLyricsOffsetMs(cacheKey) ?: offsetCache[cacheKey] ?: 0L
        } catch (e: CancellationException) {
            throw e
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
            generation = generation,
            // Phase 1.4: genuine provider identity so exact-ID providers only
            // fire for ids that actually belong to them.
            provider = provider
        )

        // Terminal result for THIS request: a stale completion (older track or
        // superseded duplicate) returns to its caller but never publishes.
        publishIfCurrent(generation, networkResult)
        return@withContext networkResult
        }
    }

    override suspend fun forceRefreshLyrics(
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long,
        filePath: String?,
        provider: String?
    ): LyricsState {
        // Explicit user intent: invalidates any in-flight automatic resolution.
        val generation = claimResolution()
        return withContext(ioDispatcher) {
            val trimmedTitle = title.trim()
            val trimmedArtist = artist.trim()
        val cacheKey = LyricsEntity.getDeterministicId(trackId, trimmedTitle, trimmedArtist)

        // 4. Immediately trigger a fresh network fetch traversing the provider waterfall (NetEase -> LRCLIB -> OVH)
        val sanitized = MetadataSanitizer.sanitize(trimmedTitle, trimmedArtist)
        val searchTitle = sanitized.title.ifEmpty { trimmedTitle }
        val searchArtist = sanitized.artist.ifEmpty { trimmedArtist }

        // Resolve FIRST, evict only on confirmed replacement: a failed refresh
        // must never destroy previously useful lyrics (Room, memory, or disk).
        val freshState = executeNetworkWaterfall(
            cacheKey = cacheKey.ifEmpty { trackId },
            searchTitle = searchTitle,
            searchArtist = searchArtist,
            durationMs = durationMs,
            savedOffsetMs = 0L,
            trackId = trackId,
            generation = generation,
            provider = provider
        )

        if (freshState is LyricsState.Synced || freshState is LyricsState.Plain) {
            // 1. Evict in-memory caches so stale state is never returned
            lyricsCache.remove(trackId)
            lyricsCache.remove(cacheKey)
            offsetCache.remove(cacheKey)
            offsetCache.remove(trackId)

            // 2. Delete the previous Room payload (already overwritten by
            // executeNetworkWaterfall's cacheAndEmit; delete any alias key).
            if (lyricsDao != null) {
                try {
                    if (trackId.isNotEmpty() && trackId != cacheKey) lyricsDao.deleteLyrics(trackId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {}
            }

            // 3. Delete shadowing $basePath.lrc/.json sidecars so the confirmed
            // replacement (not the stale file) wins future sidecar-first reads.
            if (!filePath.isNullOrBlank()) {
                try {
                    val cleanBase = if (filePath.contains(".")) filePath.substringBeforeLast(".") else filePath
                    java.io.File("$cleanBase.lrc").takeIf { it.exists() }?.delete()
                    java.io.File("$cleanBase.json").takeIf { it.exists() }?.delete()
                } catch (_: Exception) {}
            }
        }

        publishIfCurrent(generation, freshState)
        return@withContext freshState
        }
    }

    override suspend fun forceRefreshLyrics(providerTrackId: String): LyricsState =
        forceRefreshLyrics(
            trackId = providerTrackId,
            title = "",
            artist = "",
            durationMs = 0L,
            filePath = null
        )

    override suspend fun forceRefreshLyrics(song: Song): LyricsState {
        // Evict the panel memory entry keyed by song id as well: the
        // trackId/cacheKey eviction inside forceRefreshLyrics() alone would
        // leave a stale in-memory copy that re-entry would resurrect.
        lyricsCache.remove(song.id.value)
        return forceRefreshLyrics(
            trackId = song.providerTrackId ?: song.id.value,
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs,
            filePath = song.uri.path,
            provider = song.providerId
        )
    }

    private suspend fun executeNetworkWaterfall(
        cacheKey: String,
        searchTitle: String,
        searchArtist: String,
        durationMs: Long,
        savedOffsetMs: Long,
        trackId: String = "",
        generation: Long = -1L,
        provider: String? = null
    ): LyricsState {
        // Source-agnostic candidate pipeline: normalized metadata in, best
        // validated lyrics out. Provider identity is a search optimization only.
        val metadata = LyricsTrackMetadata.from(
            title = searchTitle,
            artist = searchArtist,
            durationMs = durationMs,
            provider = provider,
            providerTrackId = trackId.ifBlank { null }
        )
        val remotes = buildList<LyricsProvider> {
            lrcLibLyricsProvider?.let { add(it) }
            netEaseLyricsProvider?.let { add(it) }
            qqMusicLyricsProvider?.let { add(it) }
            kuGouLyricsProvider?.let { add(it) }
            amllLyricsProvider?.let { add(it) }
            youTubeMusicSearchLyricsProvider?.let { add(it) }
            ovhLyricsProvider?.let { add(it) }
            // Exact-ID native providers participate with the same contract;
            // their search() self-filters to matching provider ids.
            jioSaavnLyricsProvider?.let { add(it) }
            jamendoLyricsProvider?.let { add(it) }
        }
        // All providers resolve in parallel and centralized ranking picks the
        // best validated candidate; force-refresh differs by bypassing the
        // Room cache first, not by provider ordering.
        //
        // The sweep itself is coalesced across concurrent identical callers
        // (the automatic resolve plus GetLyricsUseCase's internal resolve for
        // one track change). Preference override, options publication, and
        // caching below stay per-caller under each caller's own authority
        // generation. A resolver is still needed per caller for the
        // winner-to-LyricsState conversion.
        val resolver = LyricsCandidateResolver(remoteProviders = remotes)
        publishIfCurrent(generation, LyricsState.Searching("Searching for lyrics..."))

        val outcome = try {
            sharedDiscovery(metadata, remotes) { providerId ->
                val name = LyricsProviderNames.displayName(providerId)
                publishIfCurrent(generation, LyricsState.TryingAnotherSource(name, "Trying $name..."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        // Manual preference override: a persisted per-track provider wins when
        // it still returns a VALID candidate; otherwise automatic ranking wins
        // and the stale preference is cleared so it cannot pin dead lyrics.
        val preferredId = try {
            preferenceStore.getPreferredProvider(cacheKey)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
        val autoWinner = outcome?.winner?.takeIf { it.validation.isUsable }
        val preferredWinner = outcome?.allScored
            ?.firstOrNull { it.candidate.providerId == preferredId && it.validation.isUsable }
        if (preferredId != null && preferredWinner == null) {
            try {
                preferenceStore.clearPreferredProvider(cacheKey)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
        val winner = preferredWinner ?: autoWinner
        // Retain the validated set as the single source of truth for Choose
        // lyrics (memory only; keyed data stays in Room keyed storage).
        // Gated like all publishes: a superseded resolution must not replace
        // the current track's candidate set.
        if (generation < 0L || isCurrentResolution(generation)) {
            lastResolution = LastResolution(
                cacheKey = cacheKey,
                metadata = metadata,
                scored = outcome?.allScored ?: emptyList(),
                winnerId = winner?.candidate?.providerId
            )
        }
        publishOptionsIfCurrent(generation, lastResolution)
        if (winner != null && winner.validation.isUsable) {
            val state = resolver.toLyricsState(winner, savedOffsetMs)
            // Never persist invalid candidates; only validated winners reach cache.
            if (state is LyricsState.Synced || state is LyricsState.Plain) {
                cacheAndEmit(cacheKey, state, generation)
                return state
            }
        }

        // Unavailable: Never cache in Room. Terminal for THIS request: publish
        // only if still current, but always return so the caller can convert.
        // A failed remote lookup never overwrites a previously valid cached result
        // with Unavailable (cache was already checked and missed above).
        val terminal = LyricsState.Unavailable
        publishIfCurrent(generation, terminal)
        publishOptionsIfCurrent(generation, lastResolution)
        return terminal
    }

    /**
     * Manual provider override for Choose lyrics.
     *
     * Applies the already-validated candidate for [providerId] immediately and
     * persists the preference. Falls back to automatic ranking (without
     * persisting) when that provider has no usable candidate, so the user is
     * never stuck with "selected → no lyrics forever".
     */
    override suspend fun chooseLyricsProvider(
        trackId: String,
        title: String,
        artist: String,
        durationMs: Long,
        providerId: String,
        provider: String?
    ): LyricsState {
        val requestedId = providerId.trim()
        // Manual intent invalidates in-flight automatic resolutions.
        val generation = claimResolution()
        return withContext(ioDispatcher) {
            val trimmedTitle = title.trim()
            val trimmedArtist = artist.trim()
            val cacheKey = LyricsEntity.getDeterministicId(trackId, trimmedTitle, trimmedArtist)
            if (requestedId.isEmpty() || cacheKey.isEmpty()) {
                val terminal = LyricsState.Unavailable
                publishIfCurrent(generation, terminal)
                return@withContext terminal
            }

            val savedOffsetMs = try {
                lyricsDao?.getLyricsOffsetMs(cacheKey) ?: offsetCache[cacheKey] ?: 0L
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                offsetCache[cacheKey] ?: 0L
            }

            // Prefer the retained validated set for this exact track; otherwise
            // re-resolve fresh (never apply a candidate blindly).
            var scored = synchronized(authorityLock) {
                lastResolution?.takeIf { it.cacheKey == cacheKey }?.scored
            }
            if (scored == null) {
                val sanitized = MetadataSanitizer.sanitize(trimmedTitle, trimmedArtist)
                val fresh = resolveCandidatesFresh(
                    cacheKey = cacheKey,
                    searchTitle = sanitized.title.ifEmpty { trimmedTitle },
                    searchArtist = sanitized.artist.ifEmpty { trimmedArtist },
                    durationMs = durationMs,
                    trackId = trackId,
                    provider = provider
                )
                scored = fresh?.scored
                if (fresh != null) {
                    lastResolution = fresh
                }
            }

            val chosen = scored?.firstOrNull {
                it.candidate.providerId == requestedId && it.validation.isUsable
            }
            if (chosen != null) {
                try {
                    preferenceStore.setPreferredProvider(cacheKey, requestedId)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                }
                val resolver = LyricsCandidateResolver()
                val state = resolver.toLyricsState(chosen, savedOffsetMs)
                if (state is LyricsState.Synced || state is LyricsState.Plain) {
                    // Keep the in-memory panel cache consistent with the manual
                    // choice so leaving and re-entering the track within this
                    // process does not resurrect the automatic winner.
                    val chosenLines = lyricsStateToLines(state)
                    if (chosenLines.isNotEmpty()) {
                        lyricsCache[cacheKey] = chosenLines
                        if (trackId.isNotEmpty()) lyricsCache[trackId] = chosenLines
                    }
                    lastResolution = lastResolution?.copy(winnerId = requestedId)
                    publishOptionsIfCurrent(generation, lastResolution)
                    cacheAndEmit(cacheKey, state, generation)
                    try {
                        if (isCurrentResolution(generation)) _activeLyricsProviderId.value = requestedId
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                    return@withContext state
                }
            }

            // Requested provider unusable right now: clear a matching stale
            // preference and fall back to automatic ranking on the valid set.
            try {
                if (preferenceStore.getPreferredProvider(cacheKey) == requestedId) {
                    preferenceStore.clearPreferredProvider(cacheKey)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
            val fallback = scored?.let { LyricsCandidateRanker.rank(it) }
            if (fallback != null && fallback.validation.isUsable) {
                val resolver = LyricsCandidateResolver()
                val state = resolver.toLyricsState(fallback, savedOffsetMs)
                if (state is LyricsState.Synced || state is LyricsState.Plain) {
                    val fallbackLines = lyricsStateToLines(state)
                    if (fallbackLines.isNotEmpty()) {
                        lyricsCache[cacheKey] = fallbackLines
                        if (trackId.isNotEmpty()) lyricsCache[trackId] = fallbackLines
                    }
                    lastResolution = lastResolution?.copy(winnerId = fallback.candidate.providerId)
                    publishOptionsIfCurrent(generation, lastResolution)
                    cacheAndEmit(cacheKey, state, generation)
                    try {
                        if (isCurrentResolution(generation)) {
                            _activeLyricsProviderId.value = fallback.candidate.providerId
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                    }
                    return@withContext state
                }
            }
            val terminal = LyricsState.Unavailable
            publishIfCurrent(generation, terminal)
            publishOptionsIfCurrent(generation, lastResolution)
            return@withContext terminal
        }
    }

    /**
     * Coalesced network discovery shared by concurrent identical automatic
     * resolutions. The first caller for a track identity becomes the owner
     * and runs the provider sweep; later callers await the same outcome.
     * If the owner is cancelled, a waiter whose own scope is still alive
     * takes over ownership instead of dying with the owner.
     */
    private suspend fun sharedDiscovery(
        metadata: LyricsTrackMetadata,
        remotes: List<LyricsProvider>,
        onProgress: ((String) -> Unit)? = null
    ): LyricsCandidateResolver.ResolveResult? {
        // Identity key for the discovery (not the Room cache key): two
        // automatic resolutions for one track change share title/artist/
        // duration/provider id exactly.
        val key = listOf(
            metadata.normalizedTitle,
            metadata.normalizedArtist,
            metadata.durationMs.toString(),
            metadata.providerTrackId.orEmpty(),
            // Phase 1.4: provider is now threaded into metadata; keep sweeps
            // from different provider scopes from coalescing together.
            metadata.provider.orEmpty()
        ).joinToString("")
        while (true) {
            var owned = false
            val deferred = synchronized(inFlightLock) {
                val existing = inFlightDiscoveries[key]
                if (existing != null) {
                    existing
                } else {
                    val created =
                        CompletableDeferred<LyricsCandidateResolver.ResolveResult?>()
                    inFlightDiscoveries[key] = created
                    owned = true
                    created
                }
            }
            if (!owned) {
                try {
                    return deferred.await()
                } catch (e: CancellationException) {
                    // The shared sweep died. If WE were cancelled too, obey it;
                    // otherwise loop and take over as the new owner.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }
            try {
                val resolver = LyricsCandidateResolver(remoteProviders = remotes)
                val outcome = try {
                    resolver.resolve(metadata, onProviderProgress = onProgress)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                deferred.complete(outcome)
                return outcome
            } catch (e: CancellationException) {
                try {
                    deferred.cancel(e)
                } catch (_: Exception) {
                }
                throw e
            } catch (e: Exception) {
                deferred.complete(null)
                return null
            } finally {
                synchronized(inFlightLock) {
                    if (inFlightDiscoveries[key] === deferred) {
                        inFlightDiscoveries.remove(key)
                    }
                }
            }
        }
    }

    /** Network-only candidate resolution without cache reads/writes. */
    private suspend fun resolveCandidatesFresh(
        cacheKey: String,
        searchTitle: String,
        searchArtist: String,
        durationMs: Long,
        trackId: String,
        provider: String? = null
    ): LastResolution? {
        val metadata = LyricsTrackMetadata.from(
            title = searchTitle,
            artist = searchArtist,
            durationMs = durationMs,
            provider = provider,
            providerTrackId = trackId.ifBlank { null }
        )
        val remotes = buildList<LyricsProvider> {
            lrcLibLyricsProvider?.let { add(it) }
            netEaseLyricsProvider?.let { add(it) }
            qqMusicLyricsProvider?.let { add(it) }
            kuGouLyricsProvider?.let { add(it) }
            amllLyricsProvider?.let { add(it) }
            youTubeMusicSearchLyricsProvider?.let { add(it) }
            ovhLyricsProvider?.let { add(it) }
            jioSaavnLyricsProvider?.let { add(it) }
            jamendoLyricsProvider?.let { add(it) }
        }
        val resolver = LyricsCandidateResolver(remoteProviders = remotes)
        return try {
            val outcome = resolver.resolve(metadata)
            LastResolution(
                cacheKey = cacheKey,
                metadata = metadata,
                scored = outcome.allScored,
                winnerId = outcome.winner?.candidate?.providerId
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun publishOptionsIfCurrent(generation: Long, resolution: LastResolution?) {
        if (generation >= 0L && !isCurrentResolution(generation)) return
        val options = (resolution?.scored ?: emptyList())
            .filter { it.validation.isUsable }
            .map {
                LyricsSourceOption(
                    providerId = it.candidate.providerId,
                    displayName = LyricsProviderNames.displayName(it.candidate.providerId),
                    isSynced = it.candidate.format.isSynced && it.parsedLines.isNotEmpty(),
                    isWordSynced = it.candidate.format == LyricsCandidateFormat.SYNCED_WORD &&
                        it.parsedLines.any { line -> line.words.isNotEmpty() }
                )
            }
            .distinctBy { it.providerId }
        _lyricsOptions.value = options
        _activeLyricsProviderId.value = resolution?.winnerId
    }

    override suspend fun resolveLyrics(track: ProviderTrack): LyricsState =
        resolveLyrics(
            trackId = track.providerTrackId,
            title = track.title,
            artist = track.artist,
            durationMs = track.durationMs,
            provider = track.providerId
        )

    /**
     * Observes lyrics cached in Room for a specific [trackId] reactively.
     */
    fun observeLyrics(trackId: String): Flow<LyricsState> {
        return lyricsDao?.observeLyricsByTrackId(trackId)?.map { entity ->
            if (entity != null) entityToLyricsState(entity) else LyricsState.Unavailable
        } ?: emptyFlow()
    }

    private suspend fun cacheAndEmit(trackId: String, state: LyricsState, generation: Long = -1L) {
        // Room persistence is keyed data: always safe to store, even for a
        // superseded request (a future lookup for this key stays correct).
        // The shared-flow publish is authority-gated: stale successes must
        // never overwrite the current request's state.
        if (generation < 0L || isCurrentResolution(generation)) {
            _lyricsState.value = state
        }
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
                is LyricsState.NotFound,
                is LyricsState.Searching,
                is LyricsState.TryingAnotherSource,
                is LyricsState.TemporarilyUnavailable -> null // NEVER cache Unavailable or in-flight in Room
            } ?: return

            try {
                lyricsDao.insertLyrics(entity)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Room cache failure must not affect runtime execution
            }
        }
    }

    /**
     * Structural (not semantic) sanity for a cached synced payload against the
     * CURRENT track duration. Catches corrupt/stale timelines without network.
     * Cannot detect a valid-LRC-for-the-wrong-song; that requires candidates.
     */
    internal fun isCachedSyncedStructurallyValid(
        lines: List<SyncedLine>,
        durationMs: Long
    ): Boolean {
        if (lines.isEmpty()) return false
        for (i in 1 until lines.size) {
            if (lines[i].timeMs < lines[i - 1].timeMs) return false
        }
        val last = lines.last().timeMs
        if (last < 0L) return false
        if (durationMs > 0L && last > durationMs + 60_000L) return false
        if (lines.any { it.text.isBlank() } && lines.count { it.text.isBlank() } > lines.size / 2) return false
        return true
    }

    private fun entityToLyricsState(entity: LyricsEntity): LyricsState {        return when (entity.lyricsType) {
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
        fun noteLocalHit() {
            val key = LyricsEntity.getDeterministicId(
                song.providerTrackId ?: song.id.value,
                song.title,
                song.artist
            )
            if (key.isEmpty()) return
            clearStaleOptionsIfKeyChanged(
                -1L,
                key,
                LyricsTrackMetadata.from(
                    title = song.title,
                    artist = song.artist,
                    durationMs = song.durationMs
                )
            )
        }

        lyricsCache[song.id.value]?.let {
            noteLocalHit()
            return@withContext it
        }

        // Strategy A: Word-level JSON sidecar
        val jsonContent = try {
            jsonContentProvider(song)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

        if (!jsonContent.isNullOrBlank()) {
            val jsonLyrics = jsonParser.parse(jsonContent)
            if (jsonLyrics.isNotEmpty()) {
                lyricsCache[song.id.value] = jsonLyrics
                noteLocalHit()
                val offset = getLyricsOffsetMs(LyricsEntity.getDeterministicId(song.providerTrackId ?: song.id.value, song.title, song.artist))
                val syncedLines = jsonLyrics.map { line ->
                    SyncedLine(
                        timeMs = line.timestampMs,
                        text = line.text,
                        words = line.words,
                        endMs = line.endTimestampMs
                    )
                }
                _lyricsState.value = LyricsState.Synced(lines = syncedLines, offsetMs = offset)
                return@withContext jsonLyrics
            }
        }

        // Strategy B: Standard LRC sidecar
        val content = lrcContentProvider(song)
        val lyrics = lrcParser.parse(content)
        if (lyrics.isNotEmpty()) {
            lyricsCache[song.id.value] = lyrics
            noteLocalHit()
            val offset = getLyricsOffsetMs(LyricsEntity.getDeterministicId(song.providerTrackId ?: song.id.value, song.title, song.artist))
            val syncedLines = lyrics.map { line ->
                SyncedLine(
                    timeMs = line.timestampMs,
                    text = line.text,
                    words = line.words,
                    endMs = line.endTimestampMs
                )
            }
            _lyricsState.value = LyricsState.Synced(lines = syncedLines, offsetMs = offset)
            return@withContext lyrics
        }

        // Strategy C: Universal waterfall resolution (covers local MP3s, downloads, and online streams)
        val onlineState = resolveLyrics(
            trackId = song.providerTrackId ?: song.id.value,
            title = song.title,
            artist = song.artist,
            durationMs = song.durationMs,
            // Phase 1.4: genuine provider identity so exact-ID providers only
            // fire for ids that actually belong to them (never a device id
            // masquerading as a provider track id).
            provider = song.providerId
        )
        val converted = lyricsStateToLines(onlineState)
        if (converted.isNotEmpty()) {
            lyricsCache[song.id.value] = converted
            return@withContext converted
        }

        emptyList()
    }

    /**
     * Single conversion from a resolved [LyricsState] to displayable
     * [LyricsLine]s, shared by [getLyrics] and [chooseLyricsProvider] so both
     * paths preserve word timings identically.
     */
    private fun lyricsStateToLines(state: LyricsState): List<LyricsLine> = when (state) {
        is LyricsState.Synced -> state.lines.map {
            LyricsLine(
                timestampMs = it.timeMs,
                text = it.text,
                endTimestampMs = it.words.lastOrNull()?.endMs,
                words = it.words
            )
        }
        is LyricsState.Plain -> {
            // Unsynchronized plain text mapped into structured lines with -1L sentinel timestamp
            state.text.lines()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .map { lineText ->
                    LyricsLine(
                        timestampMs = -1L,
                        text = lineText,
                        endTimestampMs = null,
                        words = emptyList()
                    )
                }
        }
        is LyricsState.Unavailable,
        is LyricsState.NotFound,
        is LyricsState.Searching,
        is LyricsState.TryingAnotherSource,
        is LyricsState.TemporarilyUnavailable -> emptyList()
    }

    override suspend fun getLyricsOffsetMs(songId: String): Long = withContext(ioDispatcher) {
        offsetCache[songId]?.let { return@withContext it }
        try {
            val fromDao = lyricsDao?.getLyricsOffsetMs(songId)
            if (fromDao != null) {
                offsetCache[songId] = fromDao
                return@withContext fromDao
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
        0L
    }

    override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) = withContext(ioDispatcher) {
        // Keyed persistence is always safe (a future lookup for this key stays
        // correct no matter which track is current right now).
        offsetCache[songId] = offsetMs
        try {
            lyricsDao?.updateLyricsOffsetMs(songId, offsetMs)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {}
        // Phase 1.4: the live display mutation is NOT keyed — a late/stale
        // persist (e.g. a debounced slider write landing after a track change)
        // must not rewrite whatever track is currently displayed. Only the
        // current track's own key may touch the shared state.
        val currentKey = synchronized(authorityLock) { lastResolution }?.cacheKey
        if (currentKey != null && currentKey != songId) return@withContext
        val currentState = _lyricsState.value
        if (currentState is LyricsState.Synced) {
            _lyricsState.value = currentState.copy(offsetMs = offsetMs)
        }
    }
}
