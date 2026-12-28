package com.arclune.playback.preload

import android.content.Context
import android.util.Log
import coil.Coil
import coil.request.ImageRequest
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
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
    @Suppress("UNUSED_PARAMETER") marker: Unit
) {
    @Inject
    constructor(
        songResolver: SongResolver,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher,
        @ApplicationContext context: Context
    ) : this(songResolver, ioDispatcher, context, Unit)

    constructor(
        songResolver: SongResolver,
        ioDispatcher: CoroutineDispatcher
    ) : this(songResolver, ioDispatcher, null, Unit)

    private data class PreloadedEntry(
        val song: Song,
        val expiresAtMs: Long
    )

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var activePreloadJob: Job? = null
    private var activeArtworkPreloadJob: Job? = null
    private val resolvedCache = ConcurrentHashMap<String, PreloadedEntry>()

    /**
     * Schedules resolution of the next up to [MAX_PRELOADED_TRACKS] tracks following [currentIndex].
     * Track N+1 is prioritized synchronously before N+2 and N+3 are prepared concurrently.
     * Also schedules thumbnail artwork preloading for the rolling window or small queue.
     */
    fun schedulePreload(queue: List<Song>, currentIndex: Int) {
        scheduleArtworkPreload(queue, currentIndex)
        activePreloadJob?.cancel()
        if (queue.isEmpty() || currentIndex < 0 || currentIndex >= queue.size) return

        activePreloadJob = scope.launch {
            val upcomingIndices = mutableListOf<Int>()
            for (offset in 1..MAX_PRELOADED_TRACKS) {
                val nextIndex = currentIndex + offset
                if (nextIndex < queue.size) {
                    upcomingIndices.add(nextIndex)
                }
            }

            if (upcomingIndices.isEmpty()) return@launch

            // Bounded memory: retain only currently playing song and upcoming targets
            val currentId = queue[currentIndex].id.value
            val upcomingIds = upcomingIndices.map { queue[it].id.value }.toSet()
            resolvedCache.keys.retainAll(upcomingIds + currentId)

            // 1. High priority: Resolve N+1 immediately for instant transition readiness
            val nextTrackIdx = upcomingIndices.first()
            val nextSong = queue[nextTrackIdx]
            if (getFreshCachedEntry(nextSong.id.value) == null) {
                try {
                    val resolved = songResolver.resolve(nextSong)
                    if (isActive && resolved.uri != android.net.Uri.EMPTY) {
                        resolvedCache[nextSong.id.value] = PreloadedEntry(
                            song = resolved,
                            expiresAtMs = System.currentTimeMillis() + ttlForSong(resolved)
                        )
                        Log.i(TAG, "PRELOAD_PRIORITY_COMPLETED index=$nextTrackIdx title=\"${resolved.title}\" id=${resolved.id.value}")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Priority preload failed for track: ${nextSong.title}", e)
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
                                    val resolved = songResolver.resolve(song)
                                    if (isActive && resolved.uri != android.net.Uri.EMPTY) {
                                        resolvedCache[song.id.value] = PreloadedEntry(
                                            song = resolved,
                                            expiresAtMs = System.currentTimeMillis() + ttlForSong(resolved)
                                        )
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
                    val request = ImageRequest.Builder(ctx)
                        .data(artworkUri)
                        .size(ARTWORK_CAROUSEL_SIZE_PX, ARTWORK_CAROUSEL_SIZE_PX)
                        .memoryCacheKey(artworkMemoryCacheKey(artworkUri, ARTWORK_CAROUSEL_SIZE_PX))
                        .build()
                    imageLoader.enqueue(request)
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

    fun invalidate(songId: String?) {
        val clean = songId?.trim()?.takeIf { it.isNotBlank() } ?: return
        resolvedCache.remove(clean)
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
