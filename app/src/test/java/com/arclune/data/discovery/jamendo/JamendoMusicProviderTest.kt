package com.arclune.data.discovery.jamendo

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.provider.ProviderTrack
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

/**
 * Unit tests for [JamendoMusicProvider] download capability resolution.
 *
 * The rules under test (from the paid/licensed Jamendo API arrangement):
 *   - Downloadable requires BOTH audiodownload_allowed == true AND a valid
 *     https/http audiodownload URL supplied by Jamendo.
 *   - audiodownload_allowed == false is never overridden.
 *   - No download URL is ever synthesized from the streaming (audio) URL.
 */
class JamendoMusicProviderTest {

    private lateinit var api: JamendoApiService
    private lateinit var provider: JamendoMusicProvider

    @Before
    fun setUp() {
        api = Mockito.mock(JamendoApiService::class.java)
        provider = JamendoMusicProvider(api, "test-client-id")
    }

    private fun track(
        extra: Map<String, String> = emptyMap()
    ): ProviderTrack = ProviderTrack(
        providerId = "jamendo",
        providerTrackId = "12345",
        title = "Test Track",
        artist = "Test Artist",
        album = "Test Album",
        durationMs = 180_000L,
        extra = extra
    )

    @Test
    fun downloadCapability_allowedWithValidUrl_returnsDownloadable() = runTest {
        val cap = provider.getDownloadCapability(
            track(extra = mapOf(
                "audioDownloadAllowed" to "true",
                "audioDownloadUrl" to "https://cdns.jamendo.com/download/track/12345/mp32"
            ))
        )

        assertThat(cap).isInstanceOf(DownloadCapability.Downloadable::class.java)
        cap as DownloadCapability.Downloadable
        assertThat(cap.sourceUrl).isEqualTo("https://cdns.jamendo.com/download/track/12345/mp32")
        assertThat(cap.fileName).isEqualTo("Test Artist - Test Track.mp3")
    }

    @Test
    fun downloadCapability_disallowed_neverOverridden() = runTest {
        val cap = provider.getDownloadCapability(
            track(extra = mapOf(
                "audioDownloadAllowed" to "false",
                "audioDownloadUrl" to "https://cdns.jamendo.com/download/track/12345/mp32"
            ))
        )

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun downloadCapability_missingUrl_returnsNotDownloadable() = runTest {
        val cap = provider.getDownloadCapability(
            track(extra = mapOf("audioDownloadAllowed" to "true"))
        )

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun downloadCapability_blankUrl_returnsNotDownloadable() = runTest {
        val cap = provider.getDownloadCapability(
            track(extra = mapOf(
                "audioDownloadAllowed" to "true",
                "audioDownloadUrl" to "  "
            ))
        )

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun downloadCapability_nonHttpScheme_returnsNotDownloadable() = runTest {
        val cap = provider.getDownloadCapability(
            track(extra = mapOf(
                "audioDownloadAllowed" to "true",
                "audioDownloadUrl" to "ftp://example.com/track.mp3"
            ))
        )

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun downloadCapability_streamingUrlAlone_isNotDownloadable() = runTest {
        // Only the streaming (audio) URL is present — never converted into a download.
        val cap = provider.getDownloadCapability(
            track(extra = mapOf(
                "audioDownloadAllowed" to "true",
                "audioUrl" to "https://cdns.jamendo.com/stream/track/12345/mp32"
            ))
        )

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun downloadCapability_missingAllowedFlag_returnsNotDownloadable() = runTest {
        val cap = provider.getDownloadCapability(
            track(extra = mapOf(
                "audioDownloadUrl" to "https://cdns.jamendo.com/download/track/12345/mp32"
            ))
        )

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun downloadInfo_matchesDownloadableCapability() = runTest {
        val info = provider.getDownloadInfo(
            track(extra = mapOf(
                "audioDownloadAllowed" to "true",
                "audioDownloadUrl" to "https://cdns.jamendo.com/download/track/12345/mp32"
            ))
        )

        assertThat(info).isInstanceOf(Result.Success::class.java)
        (info as Result.Success).data?.let {
            assertThat(it.sourceUrl).isEqualTo("https://cdns.jamendo.com/download/track/12345/mp32")
            assertThat(it.fileName).isEqualTo("Test Artist - Test Track.mp3")
            assertThat(it.format).isEqualTo("audio/mpeg")
        } ?: throw AssertionError("Expected DownloadInfo for a downloadable track")
    }

    @Test
    fun downloadInfo_notDownloadable_returnsNull() = runTest {
        val info = provider.getDownloadInfo(track(extra = mapOf("audioDownloadAllowed" to "false")))

        assertThat(info).isInstanceOf(Result.Success::class.java)
        (info as Result.Success).data?.let {
            throw AssertionError("Expected null DownloadInfo for a non-downloadable track")
        }
    }

    @Test
    fun search_mapsDownloadFieldsIntoExtra() = runTest {
        val response = JamendoSearchResponse(
            headers = JamendoHeaders("OK", 0, "", "", 1),
            results = listOf(
                JamendoTrackDto(
                    id = "track-1",
                    name = "Mapped Song",
                    duration = 180,
                    artistId = "artist-1",
                    artistName = "Mapped Artist",
                    artistIdStr = "artist",
                    albumName = "Albums",
                    albumId = "album-1",
                    licenseCcurl = "https://creativecommons.org/licenses/by/3.0/",
                    position = 1,
                    releaseDate = "2020-01-01",
                    albumImage = "https://img.jamendo.com/album.jpg",
                    audio = "https://cdns.jamendo.com/stream/track-1/mp32",
                    audioDownload = "https://cdns.jamendo.com/download/track-1/mp32",
                    proUrl = null,
                    shortUrl = null,
                    shareUrl = null,
                    waveform = null,
                    image = null,
                    musicInfo = null,
                    audioDownloadAllowed = true,
                    contentIdFree = true
                )
            )
        )
        whenever(
            api.search(
                Mockito.anyString(),
                Mockito.anyString(),
                Mockito.anyInt(),
                Mockito.anyString(),
                Mockito.anyString(),
                Mockito.anyString(),
                Mockito.anyInt(),
                Mockito.anyString()
            )
        ).thenReturn(response)

        val result = provider.search("query", 25)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        (result as Result.Success).data.let { tracks ->
            assertThat(tracks).hasSize(1)
            val track = tracks.first()
            assertThat(track.providerId).isEqualTo("jamendo")
            assertThat(track.providerTrackId).isEqualTo("track-1")
            assertThat(track.extra["audioDownloadAllowed"]).isEqualTo("true")
            assertThat(track.extra["audioDownloadUrl"]).isEqualTo("https://cdns.jamendo.com/download/track-1/mp32")
            assertThat(track.extra["audioUrl"]).isEqualTo("https://cdns.jamendo.com/stream/track-1/mp32")

            // The track mapped from search must resolve as download-capable.
            val cap = provider.getDownloadCapability(track)
            assertThat(cap).isInstanceOf(DownloadCapability.Downloadable::class.java)
        }
    }

    @Test
    fun search_disallowsDownloadWhenFlagMissing() = runTest {
        val response = JamendoSearchResponse(
            headers = JamendoHeaders("OK", 0, "", "", 1),
            results = listOf(
                JamendoTrackDto(
                    id = "track-2",
                    name = "Locked Song",
                    duration = 200,
                    artistId = "artist-2",
                    artistName = "Locked Artist",
                    artistIdStr = "artist",
                    albumName = null,
                    albumId = null,
                    licenseCcurl = null,
                    position = 1,
                    releaseDate = null,
                    albumImage = null,
                    audio = "https://cdns.jamendo.com/stream/track-2/mp32",
                    audioDownload = "https://cdns.jamendo.com/download/track-2/mp32",
                    proUrl = null,
                    shortUrl = null,
                    shareUrl = null,
                    waveform = null,
                    image = null,
                    musicInfo = null,
                    audioDownloadAllowed = null,
                    contentIdFree = false
                )
            )
        )
        whenever(
            api.search(
                Mockito.anyString(),
                Mockito.anyString(),
                Mockito.anyInt(),
                Mockito.anyString(),
                Mockito.anyString(),
                Mockito.anyString(),
                Mockito.anyInt(),
                Mockito.anyString()
            )
        ).thenReturn(response)

        val result = provider.search("query", 25)
        val track = (result as Result.Success).data.first()
        val cap = provider.getDownloadCapability(track)

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }
}