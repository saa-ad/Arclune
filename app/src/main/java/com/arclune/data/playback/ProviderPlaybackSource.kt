package com.arclune.data.playback

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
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

    override suspend fun getCapability(item: DiscoveryItem): PlaybackCapability {
        // Fast path: if streamUri, streamUrl, or audioUrl already in extra, return FullPlayback directly
        val immediateStream = item.extra["streamUri"] ?: item.extra["streamUrl"] ?: item.extra["audioUrl"]
        if (!immediateStream.isNullOrBlank()) {
            return PlaybackCapability.FullPlayback(immediateStream)
        }

        // Fast path for NetEase VIP / restricted tracks (fee != 0 cannot be streamed for free)
        if (item.provider.equals("netease", ignoreCase = true) && item.extra["fee"] != null && item.extra["fee"] != "0") {
            val preview = item.previewUrl ?: item.extra["itunesPreviewUrl"]
            return if (!preview.isNullOrBlank()) {
                PlaybackCapability.PreviewOnly(preview)
            } else {
                PlaybackCapability.NotPlayable
            }
        }

        // Fast path for iTunes: preview only
        if (item.provider.equals("itunes", ignoreCase = true) && !item.previewUrl.isNullOrBlank()) {
            return PlaybackCapability.PreviewOnly(item.previewUrl)
        }

        val provider = findProvider(item.provider)
            ?: item.extra["alternateProviders"]?.split(",")?.map { it.trim() }?.firstNotNullOfOrNull { alt ->
                findProvider(alt)
            }

        if (provider == null) {
            val preview = item.previewUrl ?: item.extra["itunesPreviewUrl"]
            return if (!preview.isNullOrBlank()) {
                PlaybackCapability.PreviewOnly(preview)
            } else {
                PlaybackCapability.NotPlayable
            }
        }

        // Try to get the track from the provider to resolve full capability
        val trackResult = provider.getTrack(item.providerItemId)
        val fallbackPreview = item.previewUrl ?: item.extra["itunesPreviewUrl"]
        return when (trackResult) {
            is com.arclune.core.common.Result.Success -> {
                trackResult.data?.let { track ->
                    val capability = provider.getPlaybackCapability(track)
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
            provider.providerId.equals(providerId, ignoreCase = true) ||
            (provider.providerId.equals("internet_archive", ignoreCase = true) &&
                (providerId.equals("archiveorg", ignoreCase = true) || providerId.equals("archive", ignoreCase = true))) ||
            (provider.providerId.equals("netease", ignoreCase = true) && providerId.equals("163", ignoreCase = true))
        }
    }
}