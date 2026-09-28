package com.arclune.data.discovery.html

import okhttp3.HttpUrl
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Generic, configurable HTML music catalog parser powered by JSoup.
 *
 * Designed to extract structured [ParsedHtmlMusicResult] entries from arbitrary
 * authorized HTML music search result pages without hardcoding site-specific selectors.
 */
@Singleton
class HtmlMusicParser @Inject constructor() {

    /**
     * Parses the given [html] document according to [config] into a list of [ParsedHtmlMusicResult].
     * Malformed individual result items are safely skipped so that one broken element does not
     * fail the entire result set.
     */
    fun parse(html: String?, config: HtmlMusicProviderConfig): List<ParsedHtmlMusicResult> {
        if (html.isNullOrBlank()) return emptyList()

        return try {
            val doc = Jsoup.parse(html, config.baseUrl.toString())
            val elements = doc.select(config.resultSelector)
            val results = mutableListOf<ParsedHtmlMusicResult>()

            for (elem in elements) {
                val parsed = parseSingleElement(elem, config)
                if (parsed != null) {
                    results.add(parsed)
                }
            }
            results
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseSingleElement(element: Element, config: HtmlMusicProviderConfig): ParsedHtmlMusicResult? {
        return try {
            // 1. Title extraction — mandatory field; if absent or blank, item is invalid
            val rawTitle = extractField(element, config.titleSelector, config.titleAttribute)
            val title = normalizeText(rawTitle) ?: return null

            // 2. Track ID extraction
            val rawTrackId = if (config.trackIdSelector != null) {
                extractField(element, config.trackIdSelector, config.trackIdAttribute)
            } else if (config.trackIdAttribute != null) {
                element.attr(config.trackIdAttribute).takeIf { it.isNotBlank() }
            } else null
            val trackId = normalizeText(rawTrackId)

            // 3. Artist extraction
            val rawArtist = config.artistSelector?.let { extractField(element, it, config.artistAttribute) }
            val artist = normalizeText(rawArtist)

            // 4. Album extraction
            val rawAlbum = config.albumSelector?.let { extractField(element, it, config.albumAttribute) }
            val album = normalizeText(rawAlbum)

            // 5. Duration extraction
            val rawDuration = config.durationSelector?.let { extractField(element, it, config.durationAttribute) }
            val durationMs = HtmlDurationParser.parseToMs(rawDuration)

            // 6. Artwork URL extraction
            val rawArtwork = config.artworkSelector?.let { extractField(element, it, config.artworkAttribute) }
            val artworkUrl = resolveSafeHttpUrl(rawArtwork, config.baseUrl)

            // 7. Resource URL extraction (stream / preview)
            val rawResourceUrl = if (config.resourceUrlSelector != null) {
                extractField(element, config.resourceUrlSelector, config.resourceUrlAttribute)
            } else if (config.resourceUrlAttribute != null) {
                element.attr(config.resourceUrlAttribute).takeIf { it.isNotBlank() }
            } else null
            val resourceUrl = resolveSafeHttpUrl(rawResourceUrl, config.baseUrl)

            // 8. Detail / Page link extraction
            val rawDetailUrl = if (config.detailUrlSelector != null) {
                extractField(element, config.detailUrlSelector, config.detailUrlAttribute)
            } else if (config.detailUrlAttribute != null) {
                element.attr(config.detailUrlAttribute).takeIf { it.isNotBlank() }
            } else null
            val detailUrl = resolveSafeHttpUrl(rawDetailUrl, config.baseUrl)

            ParsedHtmlMusicResult(
                providerTrackId = trackId,
                title = title,
                artist = artist,
                album = album,
                artworkUrl = artworkUrl,
                durationMs = durationMs,
                resourceUrl = resourceUrl,
                detailUrl = detailUrl
            )
        } catch (_: Exception) {
            // Malformed node or attribute access: drop gracefully without crashing
            null
        }
    }

    private fun extractField(container: Element, selector: String, attribute: String?): String? {
        val target = container.selectFirst(selector) ?: return null
        return if (!attribute.isNullOrBlank()) {
            target.attr(attribute).takeIf { it.isNotBlank() }
        } else {
            // Jsoup .text() decodes HTML entities automatically (e.g. &amp;, &quot;)
            target.text().takeIf { it.isNotBlank() }
        }
    }

    private fun normalizeText(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        return raw.replace(Regex("\\s+"), " ").trim().takeIf { it.isNotEmpty() }
    }

    /**
     * Resolves relative or absolute URLs against [baseUrl] using OkHttp's HttpUrl parser.
     * Enforces http/https schemes and rejects dangerous or unsupported schemes
     * (e.g., javascript:, data:, file:, content:, blob:).
     */
    fun resolveSafeHttpUrl(rawUrl: String?, baseUrl: HttpUrl): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        val resolved = baseUrl.resolve(trimmed) ?: return null
        return if (resolved.scheme == "http" || resolved.scheme == "https") {
            resolved.toString()
        } else {
            null
        }
    }
}
