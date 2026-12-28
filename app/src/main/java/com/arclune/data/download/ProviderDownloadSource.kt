package com.arclune.data.download

import com.arclune.data.lyrics.BundledLyricsResolver
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Collections
import java.util.LinkedHashMap
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adapter that resolves download capability via [MusicProvider] implementations.
 * Checks the item's own provider first; when that provider cannot supply a
 * downloadable source, delegates to [AuthorizedDownloadFallbackResolver] to find
 * a verified matching recording on an eligible alternate downloadable provider.
 */
@Singleton
class ProviderDownloadSource @Inject constructor(
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val bundledLyricsResolver: BundledLyricsResolver? = null,
    private val fallbackResolver: AuthorizedDownloadFallbackResolver? =
        AuthorizedDownloadFallbackResolver(providers, RecordingIdentityMatcher())
) : DetailedAuthorizedDownloadSource {

    private data class CachedDownloadCapability(
        val resolution: DownloadCapabilityResolution,
        val expiresAtMs: Long
    )

    private val capabilityCache = Collections.synchronizedMap(
        object : LinkedHashMap<String, CachedDownloadCapability>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedDownloadCapability>?): Boolean {
                return size > MAX_CACHE_ENTRIES
            }
        }
    )

    private val resolveLocks = ConcurrentHashMap<String, Mutex>()

    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability =
        resolveCapabilityWithDetails(item).capability

    override suspend fun resolveCapabilityWithDetails(
        item: DiscoveryItem,
        onStatusUpdate: ((String) -> Unit)?
    ): DownloadCapabilityResolution {
        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
            .ifBlank { item.provider.lowercase() }
        val cacheKey = "$canonicalPid:${item.providerItemId}"
        val now = System.currentTimeMillis()
        capabilityCache[cacheKey]?.let { cached ->
            if (now < cached.expiresAtMs) return cached.resolution
            capabilityCache.remove(cacheKey)
        }

        val mutex = resolveLocks.computeIfAbsent(cacheKey) { Mutex() }
        return try {
            mutex.withLock {
                val lockedNow = System.currentTimeMillis()
                capabilityCache[cacheKey]?.let { cached ->
                    if (lockedNow < cached.expiresAtMs) return@withLock cached.resolution
                    capabilityCache.remove(cacheKey)
                }

                val resolved = resolveCapability(item, onStatusUpdate)
                val shouldCache = when {
                    canonicalPid == "ytm" && resolved.capability is DownloadCapability.NotDownloadable -> false
                    resolved.searchedAlternates && resolved.capability is DownloadCapability.NotDownloadable -> false
                    else -> true
                }
                if (shouldCache) {
                    capabilityCache[cacheKey] = CachedDownloadCapability(resolved, lockedNow + CACHE_TTL_MS)
                }
                resolved
            }
        } finally {
            if (!mutex.isLocked) {
                resolveLocks.remove(cacheKey, mutex)
            }
        }
    }

    private suspend fun resolveCapability(
        item: DiscoveryItem,
        onStatusUpdate: ((String) -> Unit)?
    ): DownloadCapabilityResolution {
        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
        val immediateStream = item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]

        // MP3.pm streams are explicitly unauthorized for downloading (no fallback bypass).
        if (canonicalPid == "mp3pm") {
            return DownloadCapabilityResolution(
                capability = DownloadCapability.NotDownloadable,
                userMessage = "This source is not authorized for offline download."
            )
        }

        val ownProvider = providers.find {
            val raw: String? = try { it.providerId } catch (_: Exception) { null }
            !raw.isNullOrBlank() && ProviderFormatter.isSameProvider(raw, item.provider)
        }

        val isNetEaseRestricted = canonicalPid == "netease" &&
            ((item.extra["fee"] != null && item.extra["fee"] != "0") || item.extra["isFreeTrial"] == "true")

        // Preserve fast-path when an authorized immediate stream URL was already merged onto the item
        // (e.g. deduplicated iTunes metadata item backed by an alternate provider's direct stream).
        // Never allow NetEase VIP / free-trial preview streams through this fast path.
        if (ownProvider == null && !immediateStream.isNullOrBlank() && !isNetEaseRestricted) {
            return DownloadCapabilityResolution(
                capability = buildImmediateStreamCapability(item, immediateStream)
            )
        }

        // Check primary provider rules before calling it.
        val primaryBlocked =
            (canonicalPid == "itunes" && immediateStream.isNullOrBlank()) || isNetEaseRestricted

        if (!primaryBlocked && ownProvider != null) {
            val directCapability = resolveFromProvider(ownProvider, canonicalPid, item)
            if (directCapability is DownloadCapability.Downloadable) {
                return DownloadCapabilityResolution(capability = directCapability)
            }
        }

        // Primary provider unavailable, blocked, or returned NotDownloadable — attempt authorized fallback.
        val resolver = fallbackResolver ?: return DownloadCapabilityResolution(
            capability = DownloadCapability.NotDownloadable
        )
        return when (val outcome = resolver.findDownloadableFallback(item, canonicalPid, onStatusUpdate)) {
            is FallbackResolutionOutcome.Found -> {
                val enriched = enrichLyricsMetadata(outcome.capability, null, item)
                val sourceLabel = ProviderFormatter.format(outcome.sourceProvider)
                DownloadCapabilityResolution(
                    capability = enriched,
                    userMessage = "Original source unavailable — downloading verified match from $sourceLabel.",
                    searchedAlternates = true,
                    fallbackSourceProvider = outcome.sourceProvider,
                    fallbackSourceTrackId = outcome.sourceTrackId,
                    matchConfidence = outcome.confidence,
                    isrcMatched = outcome.isrcMatched
                )
            }
            is FallbackResolutionOutcome.NoMatch -> DownloadCapabilityResolution(
                capability = DownloadCapability.NotDownloadable,
                userMessage = outcome.userMessage,
                searchedAlternates = outcome.searchedProviders.isNotEmpty()
            )
        }
    }

    private fun buildImmediateStreamCapability(
        item: DiscoveryItem,
        immediateStream: String
    ): DownloadCapability.Downloadable {
        val extension = if (immediateStream.contains("audio%2Fwebm") || immediateStream.contains(".webm")) ".webm" else ".mp4"
        val artist = item.artist.trim().ifBlank { item.provider }
        val title = item.title.trim().ifBlank { item.providerItemId }

        var lrcContent = item.extra["lyricsLrcContent"] ?: item.extra["lyricsLrc"] ?: item.extra["lrcContent"]
        var jsonContent = item.extra["lyricsJsonContent"] ?: item.extra["lyricsJson"] ?: item.extra["jsonContent"]
        val lrcUrl = item.extra["lyricsLrcUrl"] ?: item.extra["lyricsUrl"]
        val jsonUrl = item.extra["lyricsJsonUrl"]
        val lrcPath = item.extra["lyricsLrcPath"] ?: item.extra["lyricsPath"]
        val jsonPath = item.extra["lyricsJsonPath"]

        if (lrcContent == null && jsonContent == null && lrcUrl == null && lrcPath == null) {
            val bundled = bundledLyricsResolver?.resolveLyrics(title, artist)
            if (bundled != null) {
                lrcContent = bundled.lrcContent
                jsonContent = bundled.jsonContent
            }
        }

        return DownloadCapability.Downloadable(
            sourceUrl = immediateStream,
            fileName = "$artist - $title$extension",
            totalBytes = null,
            lyricsLrcUrl = lrcUrl,
            lyricsJsonUrl = jsonUrl,
            lyricsLrcContent = lrcContent,
            lyricsJsonContent = jsonContent,
            lyricsLrcPath = lrcPath,
            lyricsJsonPath = jsonPath
        )
    }

    private suspend fun resolveFromProvider(
        provider: MusicProvider,
        canonicalPid: String,
        item: DiscoveryItem
    ): DownloadCapability {
        // Skip redundant getTrack() round-trip for YTM when title/artist are already known;
        // getDownloadCapability() resolves the live playable stream directly.
        val resolvedTrack: ProviderTrack? = if (canonicalPid == "ytm" && item.title.isNotBlank() && item.artist.isNotBlank()) {
            ProviderTrack(
                providerId = canonicalPid,
                providerTrackId = item.providerItemId,
                title = item.title,
                artist = item.artist,
                album = item.album,
                artworkUrl = item.artworkUrl,
                durationMs = item.durationMs,
                extra = item.extra
            )
        } else {
            val trackResult = try {
                provider.getTrack(item.providerItemId)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                com.arclune.core.common.Result.Error(e)
            }
            when (trackResult) {
                is com.arclune.core.common.Result.Success -> trackResult.data
                is com.arclune.core.common.Result.Error -> null
                else -> null
            } ?: if (canonicalPid == "ytm") {
                ProviderTrack(
                    providerId = canonicalPid,
                    providerTrackId = item.providerItemId,
                    title = item.title,
                    artist = item.artist,
                    album = item.album,
                    artworkUrl = item.artworkUrl,
                    durationMs = item.durationMs,
                    extra = item.extra
                )
            } else {
                null
            }
        }

        val track = resolvedTrack ?: return DownloadCapability.NotDownloadable
        val cap = provider.getDownloadCapability(track)
        return if (cap is DownloadCapability.Downloadable) {
            enrichLyricsMetadata(cap, track, item)
        } else {
            cap
        }
    }

    private fun enrichLyricsMetadata(
        cap: DownloadCapability.Downloadable,
        track: ProviderTrack?,
        item: DiscoveryItem
    ): DownloadCapability.Downloadable {
        var lrcContent = cap.lyricsLrcContent ?: track?.extra?.get("lyricsLrcContent") ?: track?.extra?.get("lyricsLrc") ?: item.extra["lyricsLrcContent"] ?: item.extra["lyricsLrc"]
        var jsonContent = cap.lyricsJsonContent ?: track?.extra?.get("lyricsJsonContent") ?: track?.extra?.get("lyricsJson") ?: item.extra["lyricsJsonContent"] ?: item.extra["lyricsJson"]
        if (lrcContent == null && jsonContent == null && cap.lyricsLrcUrl == null && cap.lyricsLrcPath == null) {
            val bundled = bundledLyricsResolver?.resolveLyrics(item.title, item.artist)
            if (bundled != null) {
                lrcContent = bundled.lrcContent
                jsonContent = bundled.jsonContent
            }
        }
        return cap.copy(
            lyricsLrcUrl = cap.lyricsLrcUrl ?: track?.extra?.get("lyricsLrcUrl") ?: item.extra["lyricsLrcUrl"] ?: item.extra["lyricsUrl"],
            lyricsJsonUrl = cap.lyricsJsonUrl ?: track?.extra?.get("lyricsJsonUrl") ?: item.extra["lyricsJsonUrl"],
            lyricsLrcContent = lrcContent,
            lyricsJsonContent = jsonContent,
            lyricsLrcPath = cap.lyricsLrcPath ?: track?.extra?.get("lyricsLrcPath") ?: item.extra["lyricsLrcPath"] ?: item.extra["lyricsPath"],
            lyricsJsonPath = cap.lyricsJsonPath ?: track?.extra?.get("lyricsJsonPath") ?: item.extra["lyricsJsonPath"]
        )
    }

    private companion object {
        const val MAX_CACHE_ENTRIES = 256
        const val CACHE_TTL_MS = 10 * 60 * 1000L
    }
}