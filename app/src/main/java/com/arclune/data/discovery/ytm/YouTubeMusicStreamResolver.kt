package com.arclune.data.discovery.ytm

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages transient, expiry-aware audio stream URL resolution for YouTube Music tracks (`ytm:<videoId>`).
 *
 * Expiring `googlevideo.com` URLs live strictly in bounded memory with an expiry margin and are
 * refreshed automatically on expiry or HTTP 403/410 failure via Media3 [ResolvingDataSource].
 * Stream URLs are never persisted to Room or catalogue storage.
 */
@Singleton
class YouTubeMusicStreamResolver @Inject constructor(
    private val client: YouTubeMusicClient
) {
    private val cache = ConcurrentHashMap<String, YtmResolvedStream>()

    suspend fun resolveStream(videoId: String, forceRefresh: Boolean = false): YtmResolvedStream? =
        (resolveStreamOutcome(videoId, forceRefresh) as? YouTubeMusicClient.YtmStreamOutcome.Resolved)?.stream

    internal suspend fun resolveStreamOutcome(
        videoId: String,
        forceRefresh: Boolean = false
    ): YouTubeMusicClient.YtmStreamOutcome {
        val cleanId = videoId.trim()
        if (cleanId.isEmpty()) return YouTubeMusicClient.YtmStreamOutcome.Unavailable

        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cache[cleanId]?.let { cached ->
                if (now < cached.expiresAtMs) {
                    return YouTubeMusicClient.YtmStreamOutcome.Resolved(cached)
                }
                cache.remove(cleanId)
            }
        } else {
            cache.remove(cleanId)
        }

        val outcome = try {
            client.resolveDirectAudioStreamOutcome(cleanId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            YouTubeMusicClient.YtmStreamOutcome.RetryableError(reason = e.message)
        }

        if (outcome is YouTubeMusicClient.YtmStreamOutcome.Resolved) {
            if (cache.size > MAX_TRANSIENT_STREAM_CACHE) {
                pruneExpired(now)
            }
            cache[cleanId] = outcome.stream
        }
        return outcome
    }

    /**
     * Blocking variant invoked by Media3's [androidx.media3.datasource.ResolvingDataSource]
     * on ExoPlayer's background IO loader thread.
     */
    fun resolveBlocking(videoId: String, forceRefresh: Boolean = false): YtmResolvedStream? =
        runBlocking { resolveStream(videoId, forceRefresh) }

    fun invalidate(videoId: String?) {
        val clean = videoId?.trim()?.takeIf { it.isNotBlank() } ?: return
        cache.remove(clean)
    }

    fun clear() {
        cache.clear()
    }

    fun parseVideoId(uri: Uri?): String? {
        if (uri == null || !uri.scheme.equals(YTM_SCHEME, ignoreCase = true)) return null
        val specific = uri.schemeSpecificPart?.removePrefix("//")?.trim().orEmpty()
        val candidate = specific.substringAfterLast('/')
        return candidate.takeIf { it.isNotBlank() }
    }

    private fun pruneExpired(nowMs: Long) {
        val it = cache.entries.iterator()
        while (it.hasNext()) {
            if (nowMs >= it.next().value.expiresAtMs || cache.size > MAX_TRANSIENT_STREAM_CACHE) {
                it.remove()
            }
        }
    }

    companion object {
        const val YTM_SCHEME = "ytm"
        private const val MAX_TRANSIENT_STREAM_CACHE = 64

        fun buildLazyUriString(videoId: String): String = "$YTM_SCHEME:${videoId.trim()}"
    }
}
