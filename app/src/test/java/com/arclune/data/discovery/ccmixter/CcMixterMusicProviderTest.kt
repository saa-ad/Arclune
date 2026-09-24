package com.arclune.data.discovery.ccmixter

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * Unit tests for [CcMixterMusicProvider].
 *
 * Rules under test:
 *   - ccMixter exposes direct licensed audio file URLs — a playable file makes a
 *     track FullPlayback + Downloadable with the real extension and byte size.
 *   - Duration is parsed from the "M:SS" playback string ("ps").
 *   - License metadata is preserved on the track.
 *   - Blank queries short-circuit without a network call.
 */
class CcMixterMusicProviderTest {

    private lateinit var api: CcMixterApiService
    private lateinit var provider: CcMixterMusicProvider

    @Before
    fun setUp() {
        api = Mockito.mock(CcMixterApiService::class.java)
        provider = CcMixterMusicProvider(api)
    }

    private fun upload(
        uploadId: Long = 42L,
        files: List<CcMixterFile> = listOf(defaultFile()),
        interleavedLicenseUrl: String? = "https://creativecommons.org/licenses/by-nc/4.0/"
    ) = CcMixterUpload(
        uploadId = uploadId,
        uploadName = "Sunlit Rain",
        uploadExtra = CcMixterUploadExtra(userTags = "chill, synth"),
        userName = "ccuser",
        userRealName = "Ada Composer",
        licenseUrl = interleavedLicenseUrl,
        licenseName = "Attribution Noncommercial (4.0)",
        filePageUrl = "https://ccmixter.org/files/ccuser/42",
        files = files
    )

    private companion object {
        fun defaultFile() = CcMixterFile(
            fileName = "sunlit-rain.mp3",
            fileNicname = "mp3",
            fileFormatInfo = CcMixterFileFormatInfo(ps = "4:54", defaultExt = "mp3", mimeType = "audio/mpeg"),
            downloadUrl = "https://ccmixter.org/content/ccuser/sunlit-rain.mp3",
            fileRawSize = 5_000_000L
        )
    }

    @Test
    fun search_mapsFullMetadata() = runTest {
        whenever(api.query(any(), any(), any())).thenReturn(listOf(upload()))

        val result = provider.search("sunlit", 25)
        val track = ((result as Result.Success).data).first()

        assertThat(track.providerId).isEqualTo("ccmixter")
        assertThat(track.providerTrackId).isEqualTo("42")
        assertThat(track.title).isEqualTo("Sunlit Rain")
        assertThat(track.artist).isEqualTo("Ada Composer")
        assertThat(track.durationMs).isEqualTo((4 * 60 + 54) * 1000L)
        assertThat(track.licenseUrl).isEqualTo("https://creativecommons.org/licenses/by-nc/4.0/")
        assertThat(track.genres).containsExactly("chill", "synth")
        assertThat(track.artworkUrl).isNull()
        assertThat(track.extra["audioUrl"]).isEqualTo("https://ccmixter.org/content/ccuser/sunlit-rain.mp3")
        assertThat(track.extra["fileSizeBytes"]).isEqualTo("5000000")
    }

    @Test
    fun playableFile_yieldsFullPlaybackAndDownloadable() = runTest {
        whenever(api.query(any(), any(), any())).thenReturn(listOf(upload()))
        val track = ((provider.search("x", 25) as Result.Success).data).first()

        val playback = provider.getPlaybackCapability(track)
        assertThat(playback).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        (playback as PlaybackCapability.FullPlayback).streamUrl?.let {
            assertThat(it).startsWith("https://ccmixter.org/content/")
        }

        val download = provider.getDownloadCapability(track)
        assertThat(download).isInstanceOf(DownloadCapability.Downloadable::class.java)
        (download as DownloadCapability.Downloadable).let {
            assertThat(it.sourceUrl).isEqualTo("https://ccmixter.org/content/ccuser/sunlit-rain.mp3")
            assertThat(it.fileName).isEqualTo("Ada Composer - Sunlit Rain.mp3")
            assertThat(it.totalBytes).isEqualTo(5_000_000L)
        }

        val info = provider.getDownloadInfo(track)
        assertThat((info as Result.Success).data!!.format).isEqualTo("audio/mpeg")
    }

    @Test
    fun nonPlayableFile_isNotPlayableOrDownloadable() = runTest {
        val archiveOnly = upload(
            files = listOf(
                CcMixterFile(
                    fileName = "source.zip",
                    fileNicname = "zip",
                    fileFormatInfo = CcMixterFileFormatInfo(ps = null, defaultExt = "zip", mimeType = "application/zip"),
                    downloadUrl = "https://ccmixter.org/content/ccuser/source.zip",
                    fileRawSize = 999L
                )
            )
        )
        whenever(api.query(any(), any(), any())).thenReturn(listOf(archiveOnly))
        val track = ((provider.search("x", 25) as Result.Success).data).first()

        assertThat(provider.getPlaybackCapability(track)).isEqualTo(PlaybackCapability.NotPlayable)
        assertThat(provider.getDownloadCapability(track)).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun blankQuery_returnsEmptyWithoutNetworkCall() = runTest {
        val result = provider.search("   ", 25)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
        verify(api, Mockito.never()).query(any(), any(), any())
    }

    @Test
    fun getTrack_looksUpById() = runTest {
        whenever(api.getById(any(), any())).thenReturn(listOf(upload()))

        val result = provider.getTrack("42")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data!!.providerTrackId).isEqualTo("42")
    }
}