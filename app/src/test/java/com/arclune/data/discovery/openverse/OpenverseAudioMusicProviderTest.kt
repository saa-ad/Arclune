package com.arclune.data.discovery.openverse

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

/**
 * Unit tests for [OpenverseMusicProvider].
 *
 * Rules under test:
 *   - Openverse results index upstream sources; items sourced from Jamendo are
 *     dropped because a dedicated Jamendo provider already covers that catalog.
 *   - A direct audio `url` makes a track FullPlayback + Downloadable.
 *   - License URL / thumbnail / duration are preserved.
 */
class OpenverseAudioMusicProviderTest {

    private lateinit var api: OpenverseApiService
    private lateinit var provider: OpenverseMusicProvider

    @Before
    fun setUp() {
        api = Mockito.mock(OpenverseApiService::class.java)
        provider = OpenverseMusicProvider(
            api = api,
            clientProvider = OpenverseOkHttpClientProvider(
                baseClient = Mockito.mock(OkHttpClient::class.java),
                authService = Mockito.mock(OpenverseAuthService::class.java),
                clientId = "",
                clientSecret = ""
            )
        )
    }

    private fun audioResult(
        id: String = "abc123",
        title: String = "Open Track",
        creator: String = "Open Artist",
        url: String? = "https://files.example.org/open-track.mp3",
        source: String? = "wikimedia_audio",
        licenseUrl: String? = "https://creativecommons.org/licenses/by/4.0/",
        filetype: String = "mp3",
        filesize: Long = 2_500_000L,
        duration: Long = 187_000L
    ) = OpenverseAudioResult(
        id = id,
        title = title,
        creator = creator,
        url = url,
        license = "by",
        licenseVersion = "4.0",
        licenseUrl = licenseUrl,
        provider = source,
        source = source,
        category = "music",
        genres = listOf("electronic"),
        filesize = filesize,
        filetype = filetype,
        thumbnail = "https://api.openverse.org/v1/audio/abc123/thumb/",
        duration = duration,
        audioSet = OpenverseAudioSet(title = "Open Album"),
        foreignLandingUrl = "https://openverse.org/audio/abc123"
    )

    @Test
    fun search_mapsFullMetadata() = runTest {
        whenever(api.searchAudio("open", 20, 1)).thenReturn(
            OpenverseAudioSearchResponse(results = listOf(audioResult()))
        )

        val result = provider.search("open", 25)
        val track = ((result as Result.Success).data).first()

        assertThat(track.providerId).isEqualTo("openverse")
        assertThat(track.providerTrackId).isEqualTo("abc123")
        assertThat(track.title).isEqualTo("Open Track")
        assertThat(track.artist).isEqualTo("Open Artist")
        assertThat(track.album).isEqualTo("Open Album")
        assertThat(track.durationMs).isEqualTo(187_000L)
        assertThat(track.licenseUrl).isEqualTo("https://creativecommons.org/licenses/by/4.0/")
        assertThat(track.artworkUrl).isEqualTo("https://api.openverse.org/v1/audio/abc123/thumb/")
        assertThat(track.genres).containsExactly("electronic")
        assertThat(track.extra["audioUrl"]).isEqualTo("https://files.example.org/open-track.mp3")
        assertThat(track.extra["fileSizeBytes"]).isEqualTo("2500000")
        assertThat(track.extra["landingPageUrl"]).isEqualTo("https://openverse.org/audio/abc123")
    }

    @Test
    fun search_dropsJamendoSourcedItems() = runTest {
        val jamendo = audioResult(id = "jam-1", source = "jamendo")
        val other = audioResult(id = "keep-1", title = "Keep Me")
        whenever(api.searchAudio("x", 20, 1)).thenReturn(
            OpenverseAudioSearchResponse(results = listOf(jamendo, other))
        )

        val tracks = ((provider.search("x", 25) as Result.Success).data)

        assertThat(tracks.map { it.providerTrackId }).containsExactly("keep-1")
    }

    @Test
    fun directAudioUrl_yieldsFullPlaybackAndDownloadable() = runTest {
        whenever(api.searchAudio("open", 20, 1)).thenReturn(
            OpenverseAudioSearchResponse(results = listOf(audioResult()))
        )
        val track = ((provider.search("open", 25) as Result.Success).data).first()

        val playback = provider.getPlaybackCapability(track)
        assertThat(playback).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        (playback as PlaybackCapability.FullPlayback).streamUrl?.let {
            assertThat(it).isEqualTo("https://files.example.org/open-track.mp3")
        }

        val download = provider.getDownloadCapability(track)
        assertThat(download).isInstanceOf(DownloadCapability.Downloadable::class.java)
        (download as DownloadCapability.Downloadable).let {
            assertThat(it.sourceUrl).isEqualTo("https://files.example.org/open-track.mp3")
            assertThat(it.fileName).isEqualTo("Open Artist - Open Track.mp3")
            assertThat(it.totalBytes).isEqualTo(2_500_000L)
        }
    }

    @Test
    fun noUrl_isNotPlayableOrDownloadable() = runTest {
        whenever(api.searchAudio("x", 20, 1)).thenReturn(
            OpenverseAudioSearchResponse(
                results = listOf(audioResult(url = null, filetype = "mp3"))
            )
        )
        val track = ((provider.search("x", 25) as Result.Success).data).first()

        assertThat(provider.getPlaybackCapability(track)).isEqualTo(PlaybackCapability.NotPlayable)
        assertThat(provider.getDownloadCapability(track)).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun blankQuery_returnsEmptyList() = runTest {
        val result = provider.search("   ", 25)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
    }

    @Test
    fun searchTracksPage_advancesPageCursorEvenWhenJamendoResultsFiltered() = runTest {
        val jamendo = audioResult(id = "jam-1", source = "jamendo")
        val kept = audioResult(id = "keep-1", title = "Keep Me")
        val page2Item = audioResult(id = "keep-2", title = "Second Page")
        whenever(api.searchAudio("synth", 2, 1)).thenReturn(
            OpenverseAudioSearchResponse(resultCount = 3, page = 1, pageSize = 2, results = listOf(jamendo, kept))
        )
        whenever(api.searchAudio("synth", 2, 2)).thenReturn(
            OpenverseAudioSearchResponse(resultCount = 3, page = 2, pageSize = 2, results = listOf(page2Item))
        )

        val page1 = (provider.searchTracksPage("synth", limit = 2, cursor = null)
            as com.arclune.domain.catalog.CatalogResult.Success).data
        assertThat(page1.items.map { it.providerTrackId }).containsExactly("keep-1")
        assertThat(page1.hasMore).isTrue()
        assertThat(page1.nextCursor).isEqualTo(com.arclune.domain.catalog.CatalogCursor.Page(2))

        val page2 = (provider.searchTracksPage("synth", limit = 2, cursor = page1.nextCursor)
            as com.arclune.domain.catalog.CatalogResult.Success).data
        assertThat(page2.items.map { it.providerTrackId }).containsExactly("keep-2")
        assertThat(page2.hasMore).isFalse()
    }
}