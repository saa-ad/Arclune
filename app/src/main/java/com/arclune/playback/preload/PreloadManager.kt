package com.arclune.playback.preload

import android.util.Log
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.Song
import com.arclune.playback.SongResolver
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
class PreloadManager @Inject constructor(
    private val songResolver: SongResolver,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {
    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private var activePreloadJob: Job? = null
    private val resolvedCache = ConcurrentHashMap<String, Song>()

    /**
     * Schedules resolution of the next up to [MAX_PRELOADED_TRACKS] tracks following [currentIndex].
     * Track N+1 is prioritized synchronously before N+2 and N+3 are prepared concurrently.
     */
    fun schedulePreload(queue: List<Song>, currentIndex: Int) {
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
            if (!resolvedCache.containsKey(nextSong.id.value)) {
                try {
                    val resolved = songResolver.resolve(nextSong)
                    if (isActive && resolved.uri != android.net.Uri.EMPTY) {
                        resolvedCache[nextSong.id.value] = resolved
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
                            if (resolvedCache.containsKey(song.id.value)) return@async

                            semaphore.withPermit {
                                if (!isActive) return@withPermit
                                try {
                                    val resolved = songResolver.resolve(song)
                                    if (isActive && resolved.uri != android.net.Uri.EMPTY) {
                                        resolvedCache[song.id.value] = resolved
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
     * Returns the preloaded song if resolved; otherwise the song itself.
     */
    fun getResolved(song: Song): Song {
        return resolvedCache[song.id.value] ?: song
    }

    /**
     * Invalidates all preloading jobs and prunes cached items.
     */
    fun invalidate() {
        activePreloadJob?.cancel()
        resolvedCache.clear()
    }
}
