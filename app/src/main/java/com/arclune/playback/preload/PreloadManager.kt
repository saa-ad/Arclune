package com.arclune.playback.preload

import android.content.Context
import android.util.Log
import coil.Coil
import coil.request.ImageRequest
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import com.arclune.playback.SongResolver
import com.arclune.ui.components.ARTWORK_CAROUSEL_SIZE_PX
import com.arclune.ui.components.ARTWORK_THUMBNAIL_SIZE_PX
import com.arclune.ui.components.artworkMemoryCacheKey
import com.arclune.ui.theme.ArtworkPaletteExtractor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "ARCLUNE_PLAYBACK_TRACE"
private const val MAX_PRELOADED_TRACKS = 3

/**
 * Manages bounded, 3-track ahead preloading for gapless and instant transitions (Phase 10E).
 *
 * Requirements:
 * 1. Prioritizes N+1: Resolves stream URI for the immediate upcoming track first off Main thread.
 * 2. Bounded concurrency for N+2 and N+3: Concurrent background preparation bounded by Semaphore(2).
 * 3. Bounded memory: maximum 3 upcoming preloaded tracks in memory at any time.
 * 4. Deduplicates and cancels stale in-flight jobs on queue mutations (shuffle, reorder, skip).
 */
@Singleton
class PreloadManager private constructor(
    private val songResolver: SongResolver,
    private val ioDispatcher: CoroutineDispatcher,
    private val context: Context?,
    private val streamCacheManager: com.arclune.playback.cache.PlaybackStreamCacheManager?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) {
    @Inject
    constructor(
        songResolver: SongResolver,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher,
        @ApplicationContext context: Context,
        streamCacheManager: com.arclune.playback.cache.PlaybackStreamCacheManager
    ) : this(songResolver, ioDispatcher, context, streamCacheManager as com.arclune.playback.cache.PlaybackStreamCacheManager?, Unit)

    constructor(
        songResolver: SongResolver,
        ioDispatcher: CoroutineDispatcher,
        context: Context
    ) : this(songResolver, ioDispatcher, context, null, Unit)

    constructor(
        songResolver: SongResolver,
        ioDispatcher: CoroutineDispatcher
    ) : this(songResolver, ioDispatcher, null, null, Unit)

    private data class PreloadedEntry(
        val song: Song,
        val expiresAtMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var activePreloadJob: Job? = null
    private var activeArtworkPreloadJob: Job? = null
    private val resolvedCache = ConcurrentHashMap<String, PreloadedEntry>()
    private val inFlightResolutions = ConcurrentHashMap<String, kotlinx.coroutines.Deferred<Song>>()

    /**
     * Schedules resolution of the next up to [MAX_PRELOADED_TRACKS] tracks following [currentIndex].
     * Track N+1 is prioritized synchronously before N+2 and N+3 are prepared concurrently.
     * Also schedules thumbnail artwork preloading for the rolling window or small queue.
     */
    fun schedulePreload(
        queue: List<Song>,
        currentIndex: Int,
        repeatMode: RepeatMode = RepeatMode.OFF
    ) {
        scheduleArtworkPreload(queue, currentIndex)
        activePreloadJob?.cancel()
        if (queue.isEmpty() || currentIndex < 0 || currentIndex >= queue.size) return

        val upcomingIndices = mutableListOf<Int>()
        if (repeatMode != RepeatMode.REPEAT_ONE) {
            for (offset in 1..MAX_PRELOADED_TRACKS) {
                val rawIdx = currentIndex + offset
                val resolvedIdx = when {
                    rawIdx < queue.size -> rawIdx
                    repeatMode == RepeatMode.REPEAT_ALL && queue.size > 1 -> rawIdx % queue.size
                    else -> -1
                }
                if (resolvedIdx >= 0 && resolvedIdx != currentIndex && resolvedIdx !in upcomingIndices) {
                    upcomingIndices.add(resolvedIdx)
                }
            }
        }

        // Bounded memory & active work: cancel stale in-flight resolutions not in current window
        val currentId = queue[currentIndex].id.value
        val retainedIds = upcomingIndices.map { queue[it].id.value }.toSet() + currentId
        resolvedCache.keys.retainAll(retainedIds)
        val staleInFlight = inFlightResolutions.keys.filter { it !in retainedIds }
        for (staleKey in staleInFlight) {
            inFlightResolutions.remove(staleKey)?.cancel()
        }

        if (upcomingIndices.isEmpty()) return

        activePreloadJob = scope.launch {
            // 1. High priority: Resolve N+1 immediately for instant transition readiness
            val nextTrackIdx = upcomingIndices.first()
            val nextSong = queue[nextTrackIdx]
            val nextCached = getFreshCachedEntry(nextSong.id.value)?.song
            if (nextCached == null) {
                try {
                    val resolved = resolveCoalesced(nextSong)
                    if (isActive && resolved.uri != android.net.Uri.EMPTY) {
                        Log.i(TAG, "PRELOAD_PRIORITY_COMPLETED index=$nextTrackIdx title=\"${resolved.title}\" id=${resolved.id.value}")
                        if (!resolved.isPreviewOnly && streamCacheManager != null) {
                            runCatching {
                                streamCacheManager.prefetchStreamHead(
                                    streamUri = resolved.uri,
                                    cacheKey = resolved.id.value.takeIf { it.isNotBlank() }
                                )
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Priority preload failed for track: ${nextSong.title}", e)
                }
            } else if (!nextCached.isPreviewOnly && nextCached.uri != android.net.Uri.EMPTY && streamCacheManager != null) {
                runCatching {
                    streamCacheManager.prefetchStreamHead(
                        streamUri = nextCached.uri,
                        cacheKey = nextCached.id.value.takeIf { it.isNotBlank() }
                    )
                }
            }

            // 2. Secondary: Bounded concurrent resolution of N+2 and N+3
            val subsequentIndices = upcomingIndices.drop(1)
            if (subsequentIndices.isNotEmpty() && isActive) {
                coroutineScope {
                    val semaphore = Semaphore(2)
                    subsequentIndices.map { idx ->
                        async {
                            if (!isActive) return@async
                            val song = queue[idx]
                            if (getFreshCachedEntry(song.id.value) != null) return@async

                            semaphore.withPermit {
                                if (!isActive) return@withPermit
                                try {
                                    val resolved = resolveCoalesced(song)
                                    if (isActive && resolved.uri != android.net.Uri.EMPTY) {
                                        Log.i(TAG, "PRELOAD_CONCURRENT_COMPLETED index=$idx title=\"${resolved.title}\" id=${resolved.id.value}")
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Log.w(TAG, "Concurrent preload failed for track: ${song.title}", e)
                                }
                            }
                        }
                    }.awaitAll()
                }
            }
        }
    }

    /**
     * Schedules non-blocking thumbnail prefetching for roulette and queue peek covers.
     * Computes eager window for <10 tracks and rolling window [N-2..N+3] for >=10 tracks.
     */
    fun scheduleArtworkPreload(queue: List<Song>, currentIndex: Int) {
        activeArtworkPreloadJob?.cancel()
        val ctx = context ?: return
        if (queue.isEmpty() || currentIndex !in queue.indices) return

        activeArtworkPreloadJob = scope.launch {
            val targetIndices = computeArtworkPrefetchWindow(queue.size, currentIndex)
            val imageLoader = Coil.imageLoader(ctx)
            val uncachedPaletteUris = mutableListOf<android.net.Uri>()
            // Prioritize adjacent upcoming/previous tracks for palette extraction
            val prioritizedIndices = buildList {
                if (currentIndex + 1 in targetIndices) add(currentIndex + 1)
                if (currentIndex - 1 in targetIndices) add(currentIndex - 1)
                for (idx in targetIndices) {
                    if (idx != currentIndex + 1 && idx != currentIndex - 1) add(idx)
                }
            }
            for (idx in prioritizedIndices) {
                if (!isActive) break
                val artworkUri = queue[idx].artworkUri
                if (artworkUri != null && artworkUri != android.net.Uri.EMPTY) {
                    val thumbRequest = ImageRequest.Builder(ctx)
                        .data(artworkUri)
                        .size(ARTWORK_THUMBNAIL_SIZE_PX, ARTWORK_THUMBNAIL_SIZE_PX)
                        .memoryCacheKey(artworkMemoryCacheKey(artworkUri, ARTWORK_THUMBNAIL_SIZE_PX))
                        .build()
                    imageLoader.enqueue(thumbRequest)
                    val carouselRequest = ImageRequest.Builder(ctx)
                        .data(artworkUri)
                        .size(ARTWORK_CAROUSEL_SIZE_PX, ARTWORK_CAROUSEL_SIZE_PX)
                        .memoryCacheKey(artworkMemoryCacheKey(artworkUri, ARTWORK_CAROUSEL_SIZE_PX))
                        .build()
                    imageLoader.enqueue(carouselRequest)
                    if (ArtworkPaletteExtractor.getCached(artworkUri.toString()) == null) {
                        uncachedPaletteUris.add(artworkUri)
                    }
                }
            }
            for (uri in uncachedPaletteUris) {
                if (!isActive) break
                ArtworkPaletteExtractor.extract(ctx, uri)
            }
        }
    }

    /**
     * Returns the preloaded song if resolved and not expired; otherwise the song itself.
     */
    fun getResolved(song: Song): Song {
        return getFreshCachedEntry(song.id.value)?.song ?: song
    }

    /**
     * Resolves [song] once across concurrent callers (e.g. PreloadManager and queue resolution)
     * so duplicate provider network lookups are eliminated.
     */
    suspend fun getOrResolve(song: Song): Song {
        getFreshCachedEntry(song.id.value)?.let { return it.song }
        return resolveCoalesced(song)
    }

    /**
     * Awaits an already-in-flight resolution for [songId] if one exists, returning null otherwise.
     * Lets direct playback initiation coalesce with background preloading instead of issuing
     * duplicate provider network calls.
     */
    suspend fun awaitInFlightIfAny(songId: String): Song? {
        val pending = inFlightResolutions[songId] ?: return null
        return try {
            pending.await().takeIf { it.uri != android.net.Uri.EMPTY }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun resolveCoalesced(song: Song): Song {
        val key = song.id.value
        val created = scope.async(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val resolved = songResolver.resolve(song)
                if (resolved.uri != android.net.Uri.EMPTY) {
                    resolvedCache[key] = PreloadedEntry(
                        song = resolved,
                        expiresAtMs = System.currentTimeMillis() + ttlForSong(resolved)
                    )
                }
                resolved
            } finally {
                inFlightResolutions.remove(key)
            }
        }
        val active = inFlightResolutions.putIfAbsent(key, created) ?: created.also { it.start() }
        return active.await()
    }

    fun invalidate(songId: String?) {
        val clean = songId?.trim()?.takeIf { it.isNotBlank() } ?: return
        resolvedCache.remove(clean)
        inFlightResolutions.remove(clean)?.cancel()
    }

    private fun getFreshCachedEntry(songId: String): PreloadedEntry? {
        val entry = resolvedCache[songId] ?: return null
        if (System.currentTimeMillis() >= entry.expiresAtMs) {
            resolvedCache.remove(songId, entry)
            return null
        }
        return entry
    }

    private fun ttlForSong(song: Song): Long {
        val pid = song.providerId?.trim()?.lowercase()
        return when (pid) {
            "ytm", "netease", "jiosaavn", "kugou" -> EXPIRING_STREAM_TTL_MS
            else -> DEFAULT_STREAM_TTL_MS
        }
    }

    /**
     * Invalidates all preloading jobs and prunes cached items.
     */
    fun invalidate() {
        activePreloadJob?.cancel()
        activeArtworkPreloadJob?.cancel()
        inFlightResolutions.values.forEach { it.cancel() }
        inFlightResolutions.clear()
        resolvedCache.clear()
    }

    companion object {
        private const val EXPIRING_STREAM_TTL_MS = 10 * 60 * 1000L
        private const val DEFAULT_STREAM_TTL_MS = 30 * 60 * 1000L

        /**
         * Pure window policy helper for artwork prefetching.
         * For queues < 10 tracks, eager prefetch of all queue artwork is computed.
         * For queues >= 10 tracks, a bounded rolling window [N-2, N-1, N, N+1, N+2, N+3] is computed.
         */
        fun computeArtworkPrefetchWindow(queueSize: Int, currentIndex: Int): List<Int> {
            if (queueSize <= 0 || currentIndex !in 0 until queueSize) return emptyList()
            return if (queueSize < 10) {
                (0 until queueSize).toList()
            } else {
                val start = (currentIndex - 2).coerceAtLeast(0)
                val end = (currentIndex + 3).coerceAtMost(queueSize - 1)
                (start..end).toList()
            }
        }
    }
}
