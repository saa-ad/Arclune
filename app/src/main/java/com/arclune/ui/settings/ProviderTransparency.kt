package com.arclune.ui.settings

/**
 * User-facing transparency data for Settings → About and Sources & Diagnostics.
 *
 * Capabilities reflect ARCLUNE's real, active integrations; anything conditional
 * is worded accurately.
 */
data class ProviderInfo(
    /** Internal provider id (e.g. "jiosaavn"). */
    val id: String,
    val name: String,
    val capabilities: String
)

object ProviderTransparency {

    val services: List<ProviderInfo> = listOf(
        ProviderInfo(
            id = "jiosaavn",
            name = "JioSaavn",
            capabilities = "Search · Streaming · Offline downloads"
        ),
        ProviderInfo(
            id = "itunes",
            name = "Apple iTunes Search",
            capabilities = "Search · Metadata · 30-second previews"
        ),
        ProviderInfo(
            id = "musopen",
            name = "Musopen",
            capabilities = "Search · Streaming · Classical & public domain"
        ),
        ProviderInfo(
            id = "ccmixter",
            name = "ccMixter",
            capabilities = "Search · Streaming · Community remixes"
        ),
        ProviderInfo(
            id = "openverse",
            name = "Openverse",
            capabilities = "Search · Metadata · Open-license audio index"
        ),
        ProviderInfo(
            id = "netease",
            name = "NetEase Cloud Music",
            capabilities = "Search · Streaming · Available catalog playback"
        ),
        ProviderInfo(
            id = "kugou",
            name = "KuGou Music",
            capabilities = "Search · Streaming · Available catalog playback"
        ),
        ProviderInfo(
            id = "ytm",
            name = "YouTube Music",
            capabilities = "Search · Catalog metadata · Streaming & downloads where non-DRM streams are available"
        ),
        ProviderInfo(
            id = "lyrics",
            name = "Lyrics services",
            capabilities = "Lyrics retrieval (synchronized & plain lyrics where available)"
        ),
        ProviderInfo(
            id = "device",
            name = "On-device library",
            capabilities = "Local audio files · Embedded artwork & lyrics (offline)"
        )
    )

    const val LEGAL_TITLE = "Sources, Attribution & Licensing"

    /**
     * Clear, factual attribution and licensing summary.
     */
    val legalParagraphs: List<String> = listOf(
        "ARCLUNE does not own or claim authorship of third-party catalogs, recordings, artwork, metadata, or lyrics. All external media belongs to its respective rights holders and services.",
        "Service and product names listed here are trademarks of their respective owners and are shown solely to identify and attribute integrated sources, not to imply endorsement or affiliation.",
        "Access to any external service remains subject to that service's own terms and applicable licenses, including Creative Commons terms where relevant.",
        "Open-source libraries credited under Technology Stack remain governed by their respective open-source licenses."
    )
}
