package com.arclune.data.playback

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Demo authorized playback source for testing and demonstrating the playback capability architecture.
 * Only items with provider == "Demo" or title == "Demo Playback" are considered to have full playback.
 * All iTunes items remain PreviewOnly (handled by [ItunesAuthorizedPlaybackSource]).
 *
 * The demo stream URL uses a small public file suitable for testing.
 * In production tests, MockWebServer provides the content.
 */
@Singleton
class DemoAuthorizedPlaybackSource @Inject constructor() : AuthorizedPlaybackSource {
    override suspend fun getCapability(item: DiscoveryItem): PlaybackCapability {
        val isDemo = item.provider.equals("Demo", ignoreCase = true) ||
            item.title.equals("Demo Playback", ignoreCase = true) ||
            item.providerItemId.startsWith("demo_")

        return if (isDemo) {
            val url = item.previewUrl ?: "https://www.w3.org/WAI/ER/tests/xhtml/testfiles/resources/pdf/dummy.pdf"
            PlaybackCapability.FullPlayback(url)
        } else {
            // Not a demo item - let iTunes source handle it
            PlaybackCapability.NotPlayable
        }
    }
}