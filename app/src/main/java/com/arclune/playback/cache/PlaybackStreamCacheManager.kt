package com.arclune.playback.cache

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.SimpleCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

private const val TAG = "PlaybackStreamCacheMgr"

/**
 * Single safe coordinator around Media3's `playback_stream_cache` [SimpleCache].
 *
 * Architectural guarantees:
 * 1. User-downloaded offline files live under `filesDir/downloads` — completely separate
 *    from `cacheDir/playback_stream_cache`. Clearing or evicting stream cache can NEVER
 *    delete downloaded offline tracks.
 * 2. When [ArclunePlaybackService] is alive, clearing cache uses [SimpleCache.removeResource]
 *    under lock instead of deleting SQLite index files out from under an open handle.
 * 3. Upcoming stream prefetch writes only a bounded head segment into [SimpleCache] and
 *    never creates or mutates any Room download record.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Singleton
class PlaybackStreamCacheManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    data class ResolvedStreamTarget(
        val uri: Uri,
        val cacheKey: String,
        val headers: Map<String, String> = emptyMap()
    )

    private val lock = Any()

    @Volatile
    private var activeCache: Any? = null

    @Volatile
    private var prefetchCacheFactory: Any? = null

    @Volatile
    private var ytmPrefetchResolver: ((Uri) -> ResolvedStreamTarget?)? = null

    fun attachYtmPrefetchResolver(resolver: (Uri) -> ResolvedStreamTarget?) {
        synchronized(lock) {
            ytmPrefetchResolver = resolver
        }
    }

    fun detachYtmPrefetchResolver() {
        synchronized(lock) {
            ytmPrefetchResolver = null
        }
    }

    val streamCacheDir: File
        get() = File(context.cacheDir, CACHE_DIR_NAME)

    @UnstableApi
    fun attach(
        cache: SimpleCache,
        cacheDataSourceFactory: CacheDataSource.Factory
    ) {
        synchronized(lock) {
            activeCache = cache
            prefetchCacheFactory = cacheDataSourceFactory
        }
    }

    @UnstableApi
    fun detach(cache: SimpleCache) {
        synchronized(lock) {
            if (activeCache === cache) {
                activeCache = null
                prefetchCacheFactory = null
            }
        }
    }

    /**
     * Authoritative byte footprint of temporary streaming cache (`playback_stream_cache`).
     */
    suspend fun getStreamCacheBytes(): Long = withContext(Dispatchers.IO) {
        val liveCache = synchronized(lock) { activeCache as? SimpleCache }
        if (liveCache != null) {
            val reported = runCatching { liveCache.cacheSpace }.getOrDefault(-1L)
            if (reported >= 0L) return@withContext reported
        }
        directorySizeBytes(streamCacheDir)
    }

    /**
     * Safely clears all cached streaming audio chunks without corrupting an active
     * [SimpleCache] index and without touching `filesDir/downloads`.
     */
    suspend fun clearStreamCache(): Long = withContext(Dispatchers.IO) {
        val liveCache = synchronized(lock) { activeCache as? SimpleCache }
        if (liveCache != null) {
            val before = runCatching { liveCache.cacheSpace.coerceAtLeast(0L) }.getOrDefault(0L)
            val keys = runCatching { liveCache.keys.toList() }.getOrDefault(emptyList())
            for (key in keys) {
                runCatching { liveCache.removeResource(key) }
                    .onFailure { Log.w(TAG, "Failed to evict stream cache key=$key", it) }
            }
            return@withContext before
        }
        val dir = streamCacheDir
        val before = directorySizeBytes(dir)
        runCatching {
            dir.listFiles()?.forEach { it.deleteRecursively() }
        }
        before
    }

    /**
     * Prefetches up to [maxBytes] of an HTTP/HTTPS stream into [SimpleCache] so upcoming
     * queue transitions start audibly with minimal buffering. Never touches Downloads.
     */
    suspend fun prefetchStreamHead(
        streamUri: Uri,
        cacheKey: String? = null,
        requestHeaders: Map<String, String> = emptyMap(),
        maxBytes: Long = DEFAULT_PREFETCH_BYTES
    ): Boolean = withContext(Dispatchers.IO) {
        val rawScheme = streamUri.scheme?.lowercase().orEmpty()
        val (effectiveUri, resolvedKey, effectiveHeaders) = if (rawScheme == "ytm") {
            val resolver = synchronized(lock) { ytmPrefetchResolver } ?: return@withContext false
            val target = runCatching { resolver(streamUri) }.getOrNull() ?: return@withContext false
            Triple(target.uri, target.cacheKey, requestHeaders + target.headers)
        } else {
            Triple(streamUri, cacheKey?.takeIf { it.isNotBlank() } ?: streamUri.toString(), requestHeaders)
        }

        val scheme = effectiveUri.scheme?.lowercase().orEmpty()
        if (scheme != "http" && scheme != "https") return@withContext false
        val uriText = effectiveUri.toString()
        if (uriText.isBlank() || uriText.contains("itunes.apple.com", ignoreCase = true)) {
            return@withContext false
        }

        val (liveCache, factory) = synchronized(lock) {
            (activeCache as? SimpleCache) to (prefetchCacheFactory as? CacheDataSource.Factory)
        }
        if (liveCache == null || factory == null) return@withContext false

        val alreadyCached = runCatching {
            liveCache.getCachedBytes(resolvedKey, 0L, maxBytes)
        }.getOrDefault(0L)
        if (alreadyCached >= maxBytes / 2L) return@withContext true

        val specBuilder = DataSpec.Builder()
            .setUri(effectiveUri)
            .setKey(resolvedKey)
            .setPosition(0L)
            .setLength(maxBytes)
        if (effectiveHeaders.isNotEmpty()) {
            specBuilder.setHttpRequestHeaders(effectiveHeaders)
        }
        val dataSpec = specBuilder.build()

        val cacheDataSource = factory.createDataSource()
        val writer = CacheWriter(cacheDataSource, dataSpec, null, null)
        try {
            coroutineContext.ensureActive()
            writer.cache()
            true
        } catch (e: CancellationException) {
            runCatching { writer.cancel() }
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Stream prefetch skipped for key=$resolvedKey: ${e.javaClass.simpleName}")
            false
        }
    }

    companion object {
        const val CACHE_DIR_NAME = "playback_stream_cache"
        const val DEFAULT_PREFETCH_BYTES = 512L * 1024L

        fun directorySizeBytes(dir: File): Long {
            if (!dir.exists()) return 0L
            return runCatching {
                dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            }.getOrDefault(0L)
        }
    }
}
