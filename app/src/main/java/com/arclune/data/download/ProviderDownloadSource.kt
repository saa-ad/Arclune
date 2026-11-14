package com.arclune.data.download

import com.arclune.data.lyrics.BundledLyricsResolver
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Adapter that resolves download capability via [MusicProvider] implementations.
 * Delegates to the provider that matches the item's provider ID.
 */
@Singleton
class ProviderDownloadSource @Inject constructor(
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    private val bundledLyricsResolver: BundledLyricsResolver? = null
) : AuthorizedDownloadSource {

    private val capabilityCache = ConcurrentHashMap<String, DownloadCapability>()

    override suspend fun getCapability(item: DiscoveryItem): DownloadCapability {
        val cacheKey = "${item.provider.lowercase()}:${item.providerItemId}"
        capabilityCache[cacheKey]?.let { return it }

        val resolved = resolveCapability(item)
        capabilityCache[cacheKey] = resolved
        return resolved
    }

    private suspend fun resolveCapability(item: DiscoveryItem): DownloadCapability {
        val immediateStream = item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]

        // Enforce strict provider download authorization rules:
        // 1. Standalone iTunes preview items are never downloadable
        if (item.provider.equals("itunes", ignoreCase = true) && immediateStream.isNullOrBlank()) {
            return DownloadCapability.NotDownloadable
        }

        // 2. MP3.pm streams are not authorized for downloading
        if (item.provider.equals("mp3pm", ignoreCase = true)) {
            return DownloadCapability.NotDownloadable
        }

        // 3. NetEase VIP/paid tracks (fee != 0) are copyright-restricted and cannot be downloaded
        if (item.provider.equals("netease", ignoreCase = true) && item.extra["fee"] != null && item.extra["fee"] != "0") {
            return DownloadCapability.NotDownloadable
        }

        val provider = providers.find { it.providerId.equals(item.provider, ignoreCase = true) }
            ?: item.extra["alternateProviders"]?.split(",")?.map { it.trim() }?.firstNotNullOfOrNull { alt ->
                providers.find { it.providerId.equals(alt, ignoreCase = true) }
            }
        if (!immediateStream.isNullOrBlank()) {
            val extension = if (immediateStream.contains("audio%2Fwebm") || immediateStream.contains(".webm")) ".webm" else ".mp4"
            val artist = item.artist.trim().ifBlank { provider?.providerName ?: item.provider }
            val title = item.title.trim().ifBlank { item.providerItemId }

            var lrcContent = item.extra["lyricsLrcContent"] ?: item.extra["lyricsLrc"] ?: item.extra["lrcContent"]
            var jsonContent = item.extra["lyricsJsonContent"] ?: item.extra["lyricsJson"] ?: item.extra["jsonContent"]
            val lrcUrl = item.extra["lyricsLrcUrl"] ?: item.extra["lyricsUrl"]
            val jsonUrl = item.extra["lyricsJsonUrl"]
            val lrcPath = item.extra["lyricsLrcPath"] ?: item.extra["lyricsPath"]
            val jsonPath = item.extra["lyricsJsonPath"]

            // If lyrics metadata not yet populated, resolve via bundled canonical resolver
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

        if (provider == null) {
            return DownloadCapability.NotDownloadable
        }

        // Try to get the track from the provider to resolve full capability
        val trackResult = provider.getTrack(item.providerItemId)
        return when (trackResult) {
            is com.arclune.core.common.Result.Success -> {
                trackResult.data?.let { track ->
                    val cap = provider.getDownloadCapability(track)
                    if (cap is DownloadCapability.Downloadable) {
                        var lrcContent = cap.lyricsLrcContent ?: track.extra["lyricsLrcContent"] ?: track.extra["lyricsLrc"] ?: item.extra["lyricsLrcContent"] ?: item.extra["lyricsLrc"]
                        var jsonContent = cap.lyricsJsonContent ?: track.extra["lyricsJsonContent"] ?: track.extra["lyricsJson"] ?: item.extra["lyricsJsonContent"] ?: item.extra["lyricsJson"]
                        if (lrcContent == null && jsonContent == null && cap.lyricsLrcUrl == null && cap.lyricsLrcPath == null) {
                            val bundled = bundledLyricsResolver?.resolveLyrics(item.title, item.artist)
                            if (bundled != null) {
                                lrcContent = bundled.lrcContent
                                jsonContent = bundled.jsonContent
                            }
                        }
                        cap.copy(
                            lyricsLrcUrl = cap.lyricsLrcUrl ?: track.extra["lyricsLrcUrl"] ?: item.extra["lyricsLrcUrl"] ?: item.extra["lyricsUrl"],
                            lyricsJsonUrl = cap.lyricsJsonUrl ?: track.extra["lyricsJsonUrl"] ?: item.extra["lyricsJsonUrl"],
                            lyricsLrcContent = lrcContent,
                            lyricsJsonContent = jsonContent,
                            lyricsLrcPath = cap.lyricsLrcPath ?: track.extra["lyricsLrcPath"] ?: item.extra["lyricsLrcPath"] ?: item.extra["lyricsPath"],
                            lyricsJsonPath = cap.lyricsJsonPath ?: track.extra["lyricsJsonPath"] ?: item.extra["lyricsJsonPath"]
                        )
                    } else {
                        cap
                    }
                } ?: DownloadCapability.NotDownloadable
            }
            is com.arclune.core.common.Result.Error -> DownloadCapability.NotDownloadable
            else -> DownloadCapability.NotDownloadable
        }
    }
}