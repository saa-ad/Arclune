package com.arclune.data.discovery.html

import com.google.common.truth.Truth.assertThat
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Before
import org.junit.Test

/**
 * Unit tests for [HtmlMusicParser] verifying extraction of structured music results
 * against an HTML fixture adhering to the MP3.pm structure described in the specification.
 *
 * All tests run locally without making live network requests.
 */
class HtmlMusicParserTest {

    private lateinit var parser: HtmlMusicParser
    private val baseUrl = "https://example.com/search".toHttpUrl()

    // Configured for the MP3.pm HTML structure fixture
    private val mp3PmFixtureConfig = HtmlMusicProviderConfig(
        providerId = "fixture_provider",
        providerName = "Fixture Provider",
        searchUrl = baseUrl,
        resultSelector = ".cplayer-sound-item",
        trackIdAttribute = "data-sound-id",
        titleSelector = ".cplayer-data-sound-title",
        artistSelector = ".cplayer-data-sound-author",
        durationSelector = ".cplayer-data-sound-time",
        resourceUrlAttribute = "data-sound-url",
        detailUrlSelector = ".mp3list-btn-download",
        detailUrlAttribute = "href",
        baseUrl = baseUrl
    )

    @Before
    fun setUp() {
        parser = HtmlMusicParser()
    }

    @Test
    fun parse_validFixture_extractsMultipleResultsWithAllFields() {
        val html = """
            <ul class="sound-list">
                <li class="cplayer-sound-item"
                    data-sound-id="77040035"
                    data-sound-url="https://audio.example.com/77040035.mp3">
                    <div class="mp3list-btns">
                        <a class="mp3list-btn-play cplayer-ui-play" href="javascript:void(0);"></a>
                        <a class="mp3list-btn-download cplayer-ui-download" href="/download/77040035"></a>
                    </div>
                    <h4>
                        <a><i class="cplayer-data-sound-author">Dua Lipa</i></a>
                        <a><b class="cplayer-data-sound-title">Lost In Your Light (feat. Miguel)</b></a>
                    </h4>
                    <em class="cplayer-data-sound-time">03:23</em>
                </li>
                <li class="cplayer-sound-item"
                    data-sound-id="88123456"
                    data-sound-url="https://audio.example.com/88123456.mp3">
                    <div class="mp3list-btns">
                        <a class="mp3list-btn-play cplayer-ui-play" href="javascript:void(0);"></a>
                        <a class="mp3list-btn-download cplayer-ui-download" href="https://example.com/track/88123456"></a>
                    </div>
                    <h4>
                        <a><i class="cplayer-data-sound-author">Paul Damixie</i></a>
                        <a><b class="cplayer-data-sound-title">Get Lost (Deejay Paris Remix Extended)</b></a>
                    </h4>
                    <em class="cplayer-data-sound-time">03:16</em>
                </li>
            </ul>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(2)

        // Result 1: Dua Lipa
        val r1 = results[0]
        assertThat(r1.providerTrackId).isEqualTo("77040035")
        assertThat(r1.artist).isEqualTo("Dua Lipa")
        assertThat(r1.title).isEqualTo("Lost In Your Light (feat. Miguel)")
        assertThat(r1.durationMs).isEqualTo(203_000L) // 03:23
        assertThat(r1.resourceUrl).isEqualTo("https://audio.example.com/77040035.mp3")
        assertThat(r1.detailUrl).isEqualTo("https://example.com/download/77040035")

        // Result 2: Paul Damixie
        val r2 = results[1]
        assertThat(r2.providerTrackId).isEqualTo("88123456")
        assertThat(r2.artist).isEqualTo("Paul Damixie")
        assertThat(r2.title).isEqualTo("Get Lost (Deejay Paris Remix Extended)")
        assertThat(r2.durationMs).isEqualTo(196_000L) // 03:16
        assertThat(r2.resourceUrl).isEqualTo("https://audio.example.com/88123456.mp3")
        assertThat(r2.detailUrl).isEqualTo("https://example.com/track/88123456")
    }

    @Test
    fun parse_relativeUrls_resolvedCorrectlyAgainstBaseUrl() {
        val html = """
            <li class="cplayer-sound-item" data-sound-id="123" data-sound-url="/media/stream/123.mp3">
                <a class="mp3list-btn-download" href="files/123.html"></a>
                <i class="cplayer-data-sound-author">Artist</i>
                <b class="cplayer-data-sound-title">Song Title</b>
            </li>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].resourceUrl).isEqualTo("https://example.com/media/stream/123.mp3")
        assertThat(results[0].detailUrl).isEqualTo("https://example.com/files/123.html")
    }

    @Test
    fun parse_htmlEntitiesInArtistAndTitle_decodedCorrectly() {
        val html = """
            <li class="cplayer-sound-item" data-sound-id="999" data-sound-url="https://audio.example.com/song.mp3">
                <i class="cplayer-data-sound-author">Simon &amp; Garfunkel</i>
                <b class="cplayer-data-sound-title">&quot;The Sound of Silence&quot; &#39;64</b>
            </li>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].artist).isEqualTo("Simon & Garfunkel")
        assertThat(results[0].title).isEqualTo("\"The Sound of Silence\" '64")
    }

    @Test
    fun parse_unsupportedUrlSchemes_rejected() {
        val html = """
            <li class="cplayer-sound-item" data-sound-id="1" data-sound-url="javascript:alert(1);">
                <a class="mp3list-btn-download" href="data:text/html;base64,AAA"></a>
                <i class="cplayer-data-sound-author">Artist</i>
                <b class="cplayer-data-sound-title">Bad Schemes</b>
            </li>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].resourceUrl).isNull()
        assertThat(results[0].detailUrl).isNull()
    }

    @Test
    fun parse_missingOptionalFields_gracefullyHandled() {
        val html = """
            <li class="cplayer-sound-item">
                <b class="cplayer-data-sound-title">Only Title Here</b>
            </li>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].title).isEqualTo("Only Title Here")
        assertThat(results[0].providerTrackId).isNull()
        assertThat(results[0].artist).isNull()
        assertThat(results[0].durationMs).isNull()
        assertThat(results[0].resourceUrl).isNull()
    }

    @Test
    fun parse_malformedItemWithoutTitle_droppedWithoutCrashing() {
        val html = """
            <ul>
                <li class="cplayer-sound-item">
                    <i class="cplayer-data-sound-author">No Title</i>
                </li>
                <li class="cplayer-sound-item" data-sound-id="2" data-sound-url="https://example.com/2.mp3">
                    <b class="cplayer-data-sound-title">Valid Title</b>
                </li>
            </ul>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].title).isEqualTo("Valid Title")
    }

    @Test
    fun parse_emptyOrBlankHtml_returnsEmptyList() {
        assertThat(parser.parse("", mp3PmFixtureConfig)).isEmpty()
        assertThat(parser.parse(null, mp3PmFixtureConfig)).isEmpty()
        assertThat(parser.parse("<html><body>No results</body></html>", mp3PmFixtureConfig)).isEmpty()
    }

    @Test
    fun parse_whitespaceNormalization_cleansExcessiveWhitespace() {
        val html = """
            <li class="cplayer-sound-item">
                <i class="cplayer-data-sound-author">   Paramore
                   </i>
                <b class="cplayer-data-sound-title">   Hard     Times   </b>
            </li>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].artist).isEqualTo("Paramore")
        assertThat(results[0].title).isEqualTo("Hard Times")
    }

    @Test
    fun parse_veryLongTitle_handledWithoutClippingOrCrashing() {
        val longTitle = "A".repeat(500)
        val html = """
            <li class="cplayer-sound-item">
                <b class="cplayer-data-sound-title">$longTitle</b>
            </li>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].title).isEqualTo(longTitle)
    }

    @Test
    fun parse_invalidDuration_returnsNullDuration() {
        val html = """
            <li class="cplayer-sound-item">
                <b class="cplayer-data-sound-title">Song</b>
                <em class="cplayer-data-sound-time">not-a-time</em>
            </li>
        """.trimIndent()

        val results = parser.parse(html, mp3PmFixtureConfig)
        assertThat(results).hasSize(1)
        assertThat(results[0].durationMs).isNull()
    }
}
