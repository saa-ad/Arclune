package com.arclune.domain.search

import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.provider.ProviderFormatter

/**
 * Classifies playability for search/discovery items without performing network calls.
 *
 * Distinguishes confirmed-unplayable / invalid entries (excluded from user-facing
 * results) from full-track playable, preview-only playable, lazy on-demand resolvable
 * items, and unknown/unhydrated items (retained so transient issues or missing
 * hydration never hide legitimate tracks).
 */
enum class DiscoveryPlayabilityState {
    FULL_TRACK_PLAYABLE,
    PREVIEW_ONLY_PLAYABLE,
    RESOLVABLE_ON_DEMAND,
    UNKNOWN,
    CONFIRMED_UNPLAYABLE,
    INVALID
}

object SearchPlayabilityFilter {

    private val LAZY_FULL_STREAM_PROVIDERS = setOf(
        "ytm",
        "internet_archive",
        "musopen"
    )

    fun classify(item: DiscoveryItem): DiscoveryPlayabilityState {
        val canonicalPid = ProviderFormatter.canonicalProviderId(item.provider)
        val cleanItemId = item.providerItemId.trim()
        if (canonicalPid.isBlank() ||
            cleanItemId.isBlank() ||
            cleanItemId.equals("null", ignoreCase = true) ||
            item.title.isBlank()
        ) {
            return DiscoveryPlayabilityState.INVALID
        }

        val explicitlyUnplayable =
            item.extra["unplayable"]?.equals("true", ignoreCase = true) == true ||
                item.extra["isPlayable"]?.equals("false", ignoreCase = true) == true
        if (explicitlyUnplayable) {
            return DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE
        }

        val rawStream = (item.extra["streamUri"]
            ?: item.extra["streamUrl"]
            ?: item.extra["audioUrl"]
            ?: item.extra["resourceUrl"])
            ?.trim()
        val hasValidStream = isPlayableHttpUrl(rawStream) ||
            (canonicalPid == "ytm" && rawStream?.startsWith("ytm:", ignoreCase = true) == true && rawStream.length > 4)
        val hasValidPreview = isPlayableHttpUrl(item.previewUrl)

        // Apple Music / iTunes is strictly preview-only: without a valid preview URL it cannot play.
        if (canonicalPid == "itunes") {
            return if (hasValidPreview) {
                DiscoveryPlayabilityState.PREVIEW_ONLY_PLAYABLE
            } else {
                DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE
            }
        }

        // NetEase VIP / fee-restricted entries are unplayable unless they carry a trial preview URL.
        if (canonicalPid == "netease" && item.extra["fee"] != null && item.extra["fee"] != "0") {
            return if (hasValidPreview) {
                DiscoveryPlayabilityState.PREVIEW_ONLY_PLAYABLE
            } else {
                DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE
            }
        }

        // Audius tracks explicitly marked non-streamable cannot play unless a preview URL exists.
        if (canonicalPid == "audius" && item.extra["isStreamable"]?.equals("false", ignoreCase = true) == true) {
            return if (hasValidPreview) {
                DiscoveryPlayabilityState.PREVIEW_ONLY_PLAYABLE
            } else {
                DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE
            }
        }

        if (hasValidStream) {
            return DiscoveryPlayabilityState.FULL_TRACK_PLAYABLE
        }

        if (canonicalPid in LAZY_FULL_STREAM_PROVIDERS) {
            return DiscoveryPlayabilityState.RESOLVABLE_ON_DEMAND
        }

        val hasCapabilitiesKey = item.extra.containsKey("capabilities")
        val caps = item.extra["capabilities"]
            ?.split(",")
            ?.map { it.trim().uppercase() }
            ?.filter { it.isNotBlank() }
            .orEmpty()

        if ("STREAM" in caps) {
            return DiscoveryPlayabilityState.RESOLVABLE_ON_DEMAND
        }

        if (hasValidPreview) {
            return DiscoveryPlayabilityState.PREVIEW_ONLY_PLAYABLE
        }

        // Explicit metadata-only capabilities with no stream, no preview, and non-lazy provider.
        if (hasCapabilitiesKey) {
            return DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE
        }

        return DiscoveryPlayabilityState.UNKNOWN
    }

    fun isEligibleForSearchResults(item: DiscoveryItem): Boolean = when (classify(item)) {
        DiscoveryPlayabilityState.FULL_TRACK_PLAYABLE,
        DiscoveryPlayabilityState.PREVIEW_ONLY_PLAYABLE,
        DiscoveryPlayabilityState.RESOLVABLE_ON_DEMAND,
        DiscoveryPlayabilityState.UNKNOWN -> true
        DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE,
        DiscoveryPlayabilityState.INVALID -> false
    }

    fun filterPlayable(items: List<DiscoveryItem>): List<DiscoveryItem> =
        items.filter(::isEligibleForSearchResults)

    fun isPlayableHttpUrl(raw: String?): Boolean {
        val trimmed = raw?.trim() ?: return false
        if (trimmed.isEmpty() || trimmed.equals("null", ignoreCase = true)) return false
        val lower = trimmed.lowercase()
        val hasScheme = lower.startsWith("https://") || lower.startsWith("http://")
        if (!hasScheme) return false
        val schemeEnd = trimmed.indexOf("://") + 3
        return trimmed.length > schemeEnd && !trimmed.substring(schemeEnd).startsWith(" ")
    }
}
