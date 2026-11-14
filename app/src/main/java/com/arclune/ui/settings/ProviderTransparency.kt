package com.arclune.ui.settings

/**
 * User-facing transparency data for Settings → About.
 *
 * Rendered by [AboutScreen] as the Providers section and the legal /
 * attribution section. Informational only: provider architecture, IDs,
 * priority and behavior are untouched elsewhere — this file only decides
 * what ordinary users are told, and where.
 *
 * Capabilities below mirror the repository's own integration claims
 * (provider interfaces, authorized-download/preview support, lyrics
 * pipeline); anything conditional is worded conditionally.
 */
data class ProviderInfo(
    /** Internal provider id (e.g. "jiosaavn") — shown for transparency. */
    val id: String,
    val name: String,
    val capabilities: String
)

object ProviderTransparency {

    val services: List<ProviderInfo> = listOf(
        ProviderInfo(
            id = "jiosaavn",
            name = "JioSaavn",
            capabilities = "Search · Streaming · Downloads"
        ),
        ProviderInfo(
            id = "jamendo",
            name = "Jamendo",
            capabilities = "Search · Streaming · Authorized downloads"
        ),
        ProviderInfo(
            id = "itunes",
            name = "Apple iTunes Search",
            capabilities = "Search · Metadata · 30-second previews"
        ),
        ProviderInfo(
            id = "internet_archive",
            name = "Internet Archive",
            capabilities = "Search · Streaming where available"
        ),
        ProviderInfo(
            id = "musopen",
            name = "Musopen",
            capabilities = "Search · Streaming · Classical and public domain"
        ),
        ProviderInfo(
            id = "ccmixter",
            name = "ccMixter",
            capabilities = "Search · Streaming · Community remixes"
        ),
        ProviderInfo(
            id = "openverse",
            name = "Openverse",
            capabilities = "Search · Metadata · Open-license index"
        ),
        ProviderInfo(
            id = "netease",
            name = "NetEase Cloud Music",
            capabilities = "Search · Streaming · Free catalog playback"
        ),
        ProviderInfo(
            id = "kugou",
            name = "KuGou Music",
            capabilities = "Search · Streaming · Free catalog playback"
        ),
        ProviderInfo(
            id = "lyrics",
            name = "Lyrics services",
            capabilities = "Lyrics retrieval (LRCLIB, AMLL, NetEase, QQ Music, KuGou, JioSaavn, Jamendo, Lyrics.ovh, YouTube Music)"
        ),
        ProviderInfo(
            id = "device",
            name = "On-device library",
            capabilities = "Your files · Artwork · Embedded lyrics (no service involved)"
        )
    )

    const val LEGAL_TITLE = "Pls Don't Sue Me"

    /**
     * Factual attribution summary. This is transparency, not legal advice,
     * and it grants no rights: it states ownership, trademarks, and where
     * the authoritative terms live.
     */
    val legalParagraphs: List<String> = listOf(
        "Arclune does not own the third-party catalogs, tracks, artwork, metadata, or lyrics it can access. All external content belongs to its respective owners and services.",
        "Service and product names named here are trademarks of their respective owners. They appear only to identify and attribute the services involved — not to claim endorsement or affiliation.",
        "Use of each service is subject to that service's own terms and licensing, including Creative Commons licenses where applicable. For the authoritative rules, see each service's official site.",
        "Open-source libraries used by Arclune are credited under Technology Stack and remain licensed under their own licenses.",
        "This page is attribution and transparency, not legal advice, and it does not change anyone's rights or obligations."
    )
}
