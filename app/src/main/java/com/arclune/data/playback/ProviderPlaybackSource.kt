package com.arclune.data.playback

import com.arclune.domain.catalog.toProviderTrack
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.provider.TypedStreamResolutionCapable
import java.util.LinkedHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adapter that resolves playback capability via [MusicProvider] implementations.
 * Delegates to the provider that matches the item's provider ID.
 */
@Singleton
class ProviderPlaybackSource @Inject constructor(
    private val providers: List<@JvmSuppressWildcards MusicProvider>
) : AuthorizedPlaybackSource {

    private data class CachedCapability(
        val capability: PlaybackCapability,
        val cachedAtMs: Long,
        val ttlMs: Long
    ) {
        fun isFresh(nowMs: Long): Boolean = (nowMs - cachedAtMs) <= ttlMs
    }

    private val cacheLock = Any()
    private val capabilityCache = object : LinkedHashMap<String, CachedCapability>(MAX_CACHE_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedCapability>?): Boolean {
            return size > MAX_CACHE_ENTRIES
        }
    }

    fun invalidate(item: DiscoveryItem) {
        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
            .ifBlank { item.provider.lowercase() }
        val cacheKey = "$canonicalPid:${item.providerItemId}"
        synchronized(cacheLock) {
            capabilityCache.remove(cacheKey)
        }
    }

    override suspend fun getCapability(item: DiscoveryItem): PlaybackCapability {
        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
            .ifBlank { item.provider.lowercase() }
        val cacheKey = "$canonicalPid:${item.providerItemId}"
        val nowMs = System.currentTimeMillis()
        synchronized(cacheLock) {
            val cached = capabilityCache[cacheKey]
            if (cached != null) {
                if (cached.isFresh(nowMs)) {
                    return cached.capability
                }
                capabilityCache.remove(cacheKey)
            }
        }

        val resolved = resolveCapability(item)
        // Never cache transient NotPlayable states or short-lived expiring stream URLs.
        val isTransientProvider = canonicalPid in setOf("ytm", "netease", "kugou")
        if (resolved !is PlaybackCapability.NotPlayable && !isTransientProvider) {
            val ttlMs = when (resolved) {
                is PlaybackCapability.FullPlayback -> FULL_PLAYBACK_TTL_MS
                is PlaybackCapability.PreviewOnly -> PREVIEW_TTL_MS
                is PlaybackCapability.NotPlayable -> 0L
            }
            synchronized(cacheLock) {
                capabilityCache[cacheKey] = CachedCapability(
                    capability = resolved,
                    cachedAtMs = System.currentTimeMillis(),
                    ttlMs = ttlMs
                )
            }
        }
        return resolved
    }

    private suspend fun resolveCapability(item: DiscoveryItem): PlaybackCapability {
        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)

        // iTunes is strictly preview-only: never use stream fallback or escalate to FullPlayback.
        if (canonicalPid == "itunes") {
            return if (!item.previewUrl.isNullOrBlank()) {
                PlaybackCapability.PreviewOnly(item.previewUrl)
            } else {
                PlaybackCapability.NotPlayable
            }
        }

        // Fast path for NetEase VIP / restricted tracks (fee != 0) MUST run before immediateStream fast path.
        if (canonicalPid == "netease" && item.extra["fee"] != null && item.extra["fee"] != "0") {
            val preview = item.previewUrl ?: item.extra["previewUrl"]
            if (!preview.isNullOrBlank()) {
                return PlaybackCapability.PreviewOnly(preview)
            }
            val provider = findProvider(item.provider)
            val trackResult = provider?.getTrack(item.providerItemId)
            if (trackResult is com.arclune.core.common.Result.Success && trackResult.data != null) {
                val cap = provider.getPlaybackCapability(trackResult.data)
                if (cap !is PlaybackCapability.NotPlayable) {
                    return cap
                }
            }
            return PlaybackCapability.NotPlayable
        }

        // Fast path: if streamUri, streamUrl, audioUrl, or resourceUrl already in extra, return FullPlayback directly.
        val immediateStream = (item.extra["streamUri"]
            ?: item.extra["streamUrl"]
            ?: item.extra["audioUrl"]
            ?: item.extra["resourceUrl"])
            ?.trim()
            ?.takeIf {
                it.isNotBlank() &&
                    !it.contains("itunes.apple.com", ignoreCase = true) &&
                    !it.equals(item.extra["itunesPreviewUrl"], ignoreCase = true) &&
                    // YTM transient streams resolve via ytm:<videoId> or fresh getPlaybackCapability.
                    canonicalPid != "ytm"
            }
        if (!immediateStream.isNullOrBlank()) {
            return PlaybackCapability.FullPlayback(immediateStream)
        }

        val provider = findProvider(item.provider)
        if (provider == null) {
            val preview = item.previewUrl
            return if (!preview.isNullOrBlank()) {
                PlaybackCapability.PreviewOnly(preview)
            } else {
                PlaybackCapability.NotPlayable
            }
        }

        // For TypedStreamResolutionCapable providers (e.g. ytm, netease, kugou), attempt
        // direct stream resolution from item identity even if getTrack() fails or returns null,
        // so tracks are never marked unavailable before stream resolution is attempted.
        if (provider is TypedStreamResolutionCapable) {
            val directTrack = item.toProviderTrack()
            val directOutcome = provider.resolvePlaybackCapability(directTrack)
            android.util.Log.i(
                "ARCLUNE_PLAYBACK_TRACE",
                "ProviderPlaybackSource directResolve provider=$canonicalPid trackId=${item.providerItemId} outcome=${directOutcome::class.simpleName}"
            )
            when (directOutcome) {
                is StreamResolutionResult.Success -> return directOutcome.capability
                is StreamResolutionResult.PreviewOnly -> return directOutcome.capability
                is StreamResolutionResult.RetryableError,
                StreamResolutionResult.Unavailable -> Unit
            }
        }

        // Try to get the track from the provider to resolve full capability
        val trackResult = provider.getTrack(item.providerItemId)
        val fallbackPreview = item.previewUrl
        return when (trackResult) {
            is com.arclune.core.common.Result.Success -> {
                trackResult.data?.let { track ->
                    val capability = provider.getPlaybackCapability(track)
                    android.util.Log.i(
                        "ARCLUNE_PLAYBACK_TRACE",
                        "ProviderPlaybackSource hydratedResolve provider=$canonicalPid trackId=${item.providerItemId} capability=${capability::class.simpleName}"
                    )
                    if (capability !is PlaybackCapability.NotPlayable) {
                        capability
                    } else {
                        val fallbackStream = track.streamUri
                            ?: track.extra["streamUri"]
                            ?: track.extra["streamUrl"]
                            ?: track.extra["audioUrl"]
                        if (!fallbackStream.isNullOrBlank()) {
                            PlaybackCapability.FullPlayback(fallbackStream)
                        } else if (!track.previewUrl.isNullOrBlank()) {
                            PlaybackCapability.PreviewOnly(track.previewUrl)
                        } else if (!fallbackPreview.isNullOrBlank()) {
                            PlaybackCapability.PreviewOnly(fallbackPreview)
                        } else {
                            PlaybackCapability.NotPlayable
                        }
                    }
                } ?: if (!fallbackPreview.isNullOrBlank()) PlaybackCapability.PreviewOnly(fallbackPreview) else PlaybackCapability.NotPlayable
            }
            is com.arclune.core.common.Result.Error -> {
                if (!fallbackPreview.isNullOrBlank()) PlaybackCapability.PreviewOnly(fallbackPreview) else PlaybackCapability.NotPlayable
            }
            else -> {
                if (!fallbackPreview.isNullOrBlank()) PlaybackCapability.PreviewOnly(fallbackPreview) else PlaybackCapability.NotPlayable
            }
        }
    }

    private fun findProvider(providerId: String): MusicProvider? {
        return providers.find { provider ->
            ProviderFormatter.isSameProvider(provider.providerId, providerId)
        }
    }

    private companion object {
        const val MAX_CACHE_ENTRIES = 256
        const val FULL_PLAYBACK_TTL_MS = 10 * 60 * 1000L
        const val PREVIEW_TTL_MS = 30 * 60 * 1000L
    }
}