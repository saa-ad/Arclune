package com.arclune.playback.resolution

import com.arclune.domain.model.Song
import com.arclune.domain.playback.RecordingIdentity
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.search.SearchQueryNormalizer
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bounded LRU in-memory cache with per-provider TTL for resolved full-track recordings.
 * Never persists expiring stream URLs to Room/disk, and allows smart Retry without repeating
 * provider lookups that already returned a clean non-matching response.
 */
@Singleton
class PlaybackResolutionCache @Inject constructor() {

    private data class CachedResolutionEntry(
        val song: Song,
        val confidence: Double,
        val playbackProviderId: String,
        val cachedAtMs: Long,
        val ttlMs: Long
    ) {
        fun isFresh(nowMs: Long): Boolean = (nowMs - cachedAtMs) <= ttlMs
    }

    private data class ProviderMissEntry(
        val failedProviders: Set<String>,
        val cleanMissProviders: Set<String>,
        val cachedAtMs: Long
    ) {
        fun isFresh(nowMs: Long): Boolean = (nowMs - cachedAtMs) <= MISS_STATE_TTL_MS
    }

    private val lock = Any()

    private val resolvedCache = object : LinkedHashMap<String, CachedResolutionEntry>(MAX_RESOLVED_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedResolutionEntry>?): Boolean =
            size > MAX_RESOLVED_ENTRIES
    }

    private val missCache = object : LinkedHashMap<String, ProviderMissEntry>(MAX_MISS_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ProviderMissEntry>?): Boolean =
            size > MAX_MISS_ENTRIES
    }

    fun getResolved(identity: RecordingIdentity, nowMs: Long = System.currentTimeMillis()): Pair<Song, Double>? {
        val key = cacheKey(identity)
        synchronized(lock) {
            val entry = resolvedCache[key] ?: return null
            if (!entry.isFresh(nowMs)) {
                resolvedCache.remove(key)
                return null
            }
            return entry.song to entry.confidence
        }
    }

    fun putResolved(
        identity: RecordingIdentity,
        song: Song,
        confidence: Double,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val key = cacheKey(identity)
        val pid = ProviderFormatter.canonicalProviderId(song.providerId)
            .ifBlank { song.providerId.orEmpty().lowercase() }
        val ttlMs = ttlForProvider(pid)
        synchronized(lock) {
            resolvedCache[key] = CachedResolutionEntry(
                song = song,
                confidence = confidence,
                playbackProviderId = pid,
                cachedAtMs = nowMs,
                ttlMs = ttlMs
            )
            missCache.remove(key)
        }
    }

    fun recordAttemptSummary(
        identity: RecordingIdentity,
        cleanMissProviders: Set<String>,
        failedProviders: Set<String>,
        nowMs: Long = System.currentTimeMillis()
    ) {
        val key = cacheKey(identity)
        synchronized(lock) {
            missCache[key] = ProviderMissEntry(
                failedProviders = failedProviders,
                cleanMissProviders = cleanMissProviders,
                cachedAtMs = nowMs
            )
        }
    }

    /**
     * When retrying, returns the subset of providers that should be re-queried (e.g., previously failed/timed-out providers),
     * skipping providers that cleanly confirmed no match during the fresh miss window.
     */
    fun getProvidersToSkipOnRetry(
        identity: RecordingIdentity,
        nowMs: Long = System.currentTimeMillis()
    ): Set<String> {
        val key = cacheKey(identity)
        synchronized(lock) {
            val entry = missCache[key] ?: return emptySet()
            if (!entry.isFresh(nowMs)) {
                missCache.remove(key)
                return emptySet()
            }
            return entry.cleanMissProviders
        }
    }

    fun invalidateResolved(identity: RecordingIdentity) {
        val key = cacheKey(identity)
        synchronized(lock) {
            resolvedCache.remove(key)
        }
    }

    fun invalidate(identity: RecordingIdentity) {
        val key = cacheKey(identity)
        synchronized(lock) {
            resolvedCache.remove(key)
            missCache.remove(key)
        }
    }

    fun clear() {
        synchronized(lock) {
            resolvedCache.clear()
            missCache.clear()
        }
    }

    private fun cacheKey(identity: RecordingIdentity): String {
        val normTitle = SearchQueryNormalizer.normalizeString(identity.title)
        val normArtist = SearchQueryNormalizer.normalizeString(identity.mainArtist)
        return "${identity.metadataProviderId}:${identity.metadataTrackId}|$normTitle|$normArtist"
    }

    private fun ttlForProvider(canonicalPid: String): Long = when (canonicalPid) {
        "ytm", "netease", "jiosaavn", "kugou" -> TRANSIENT_PROVIDER_TTL_MS
        else -> STABLE_PROVIDER_TTL_MS
    }

    private companion object {
        const val MAX_RESOLVED_ENTRIES = 128
        const val MAX_MISS_ENTRIES = 64
        const val TRANSIENT_PROVIDER_TTL_MS = 10 * 60 * 1000L
        const val STABLE_PROVIDER_TTL_MS = 30 * 60 * 1000L
        const val MISS_STATE_TTL_MS = 3 * 60 * 1000L
    }
}
