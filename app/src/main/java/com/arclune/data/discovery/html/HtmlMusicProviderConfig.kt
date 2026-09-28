package com.arclune.data.discovery.html

import okhttp3.HttpUrl

/**
 * Generic configuration defining how to query and parse an HTML music catalog.
 * No site-specific constants or selectors are hardcoded into the parser or provider.
 */
data class HtmlMusicProviderConfig(
    val providerId: String,
    val providerName: String,
    val searchUrl: HttpUrl,
    val queryParameterName: String = "q",
    val defaultQueryParams: Map<String, String> = emptyMap(),

    /** CSS selector identifying each result item container */
    val resultSelector: String,

    /** Optional child selector for the track ID element (if omitted, extracted from result container) */
    val trackIdSelector: String? = null,
    /** Attribute name holding the track ID */
    val trackIdAttribute: String? = null,

    /** CSS selector identifying the title element within the result item */
    val titleSelector: String,
    /** Optional attribute for title; if null, inner text is used */
    val titleAttribute: String? = null,

    /** CSS selector identifying the artist element within the result item */
    val artistSelector: String? = null,
    /** Optional attribute for artist; if null, inner text is used */
    val artistAttribute: String? = null,

    /** CSS selector identifying the album element within the result item */
    val albumSelector: String? = null,
    /** Optional attribute for album; if null, inner text is used */
    val albumAttribute: String? = null,

    /** CSS selector identifying the artwork image element within the result item */
    val artworkSelector: String? = null,
    /** Attribute holding the image URL (defaults to "src") */
    val artworkAttribute: String? = "src",

    /** CSS selector identifying the duration element within the result item */
    val durationSelector: String? = null,
    /** Optional attribute for duration; if null, inner text is used */
    val durationAttribute: String? = null,

    /** Optional child selector for the media resource element */
    val resourceUrlSelector: String? = null,
    /** Attribute holding the media resource URL (e.g. "data-sound-url" or "href") */
    val resourceUrlAttribute: String? = null,

    /** Optional child selector for the page / detail link element */
    val detailUrlSelector: String? = null,
    /** Attribute holding the detail link URL (defaults to "href") */
    val detailUrlAttribute: String? = "href",

    /** Base URL used to resolve relative URLs */
    val baseUrl: HttpUrl,

    /**
     * Whether playback streaming is authorized for resolved resource URLs.
     */
    val allowStreaming: Boolean = true,

    /**
     * Whether downloading is authorized for this provider.
     * Defaults to false to prevent unauthorized downloading or redistribution.
     */
    val allowDownloading: Boolean = false,

    /** Optional custom HTTP request headers */
    val customHeaders: Map<String, String> = emptyMap()
)
