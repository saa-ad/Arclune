package com.arclune.data.discovery.archiveorg

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.google.common.truth.Truth.assertThat
import com.google.gson.JsonArray
import com.google.gson.JsonParser
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever

/**
 * Unit tests for [ArchiveOrgMusicProvider].
 *
 * Rules under test:
 *   - Search maps items generically (creator may be a string OR an array).
 *   - Playback/download capability is resolved lazily via the metadata endpoint.
 *   - A playable audio file must exist in the item's file list; the provider
 *     prefers a streaming-friendly format (MP3 > Ogg > M4A > FLAC > WAV).
 *   - Download capability is only offered when a real audio file URL exists.
 */
class InternetArchiveMusicProviderTest {

    private lateinit var api: ArchiveOrgApiService
    private lateinit var provider: ArchiveOrgMusicProvider

    @Before
    fun setUp() {
        api = Mockito.mock(ArchiveOrgApiService::class.java)
        provider = ArchiveOrgMusicProvider(api)
    }

    private suspend fun stubSearch(docs: List<ArchiveOrgDoc>) {
        whenever(
            api.search(any(), any(), any(), any(), any())
        ).thenReturn(ArchiveOrgSearchResponse(ArchiveOrgSearchBody(numFound = docs.size, docs = docs)))
    }

    @Test
    fun search_mapsDocsToProviderTracks() = runTest {
        stubSearch(
            listOf(
                ArchiveOrgDoc(
                    identifier = "full-moon-radio",
                    title = "Full Moon Radio",
                    creator = JsonParser.parseString("\"Some Creator\""),
                    mediatype = "audio",
                    year = JsonParser.parseString("\"2020\""),
                    licenseurl = "https://creativecommons.org/licenses/by/3.0/"
                )
            )
        )

        val result = provider.search("moon", 25)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val tracks = (result as Result.Success).data
        assertThat(tracks).hasSize(1)
        val track = tracks.first()
        assertThat(track.providerId).isEqualTo("internet_archive")
        assertThat(track.providerTrackId).isEqualTo("full-moon-radio")
        assertThat(track.title).isEqualTo("Full Moon Radio")
        assertThat(track.artist).isEqualTo("Some Creator")
        assertThat(track.licenseUrl).isEqualTo("https://creativecommons.org/licenses/by/3.0/")
        assertThat(track.releaseDate).isEqualTo("2020")
        assertThat(track.artworkUrl).isEqualTo("https://archive.org/services/img/full-moon-radio")
    }

    @Test
    fun search_creatorArray_usesFirstElement() = runTest {
        val creatorArray = JsonArray().apply {
            add(JsonParser.parseString("\"First Creator\""))
            add(JsonParser.parseString("\"Second Creator\""))
        }
        stubSearch(listOf(ArchiveOrgDoc(identifier = "i1", title = "T", creator = creatorArray, mediatype = "audio")))

        val track = ((provider.search("query", 25) as Result.Success).data).first()

        assertThat(track.artist).isEqualTo("First Creator")
    }

    @Test
    fun search_emptyResults_returnsEmptyList() = runTest {
        stubSearch(emptyList())

        val result = provider.search("nothing", 25)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
    }

    @Test
    fun getTrack_withPlayableMp3_resolvesFullPlaybackAndDownload() = runTest {
        val identifier = "item-1"
        whenever(api.getMetadata(identifier)).thenReturn(
            ArchiveOrgMetadataResponse(
                metadata = ArchiveOrgMetadata(
                    identifier = identifier,
                    title = "Item One",
                    creator = JsonParser.parseString("\"Artist One\""),
                    mediatype = "audio"
                ),
                files = listOf(
                    ArchiveOrgFile(name = "cover.jpg", format = "JPEG"),
                    ArchiveOrgFile(
                        name = "track.mp3",
                        format = "VBR MP3",
                        length = "240",
                        size = "1234567"
                    )
                )
            )
        )

        val track = (provider.getTrack(identifier) as Result.Success).data!!

        assertThat(track.durationMs).isEqualTo(240_000L)
        assertThat(track.extra["audioUrl"]).isEqualTo("https://archive.org/download/item-1/track.mp3")
        assertThat(track.extra["fileSizeBytes"]).isEqualTo("1234567")

        val playback = provider.getPlaybackCapability(track)
        assertThat(playback).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        (playback as PlaybackCapability.FullPlayback).streamUrl?.let {
            assertThat(it).isEqualTo("https://archive.org/download/item-1/track.mp3")
        }

        val download = provider.getDownloadCapability(track)
        assertThat(download).isInstanceOf(DownloadCapability.Downloadable::class.java)
        (download as DownloadCapability.Downloadable).let {
            assertThat(it.sourceUrl).isEqualTo("https://archive.org/download/item-1/track.mp3")
            assertThat(it.fileName).isEqualTo("Artist One - Item One.mp3")
            assertThat(it.totalBytes).isEqualTo(1234567L)
        }
    }

    @Test
    fun getTrack_shouldPreferMp3OverFlac() = runTest {
        val identifier = "item-2"
        whenever(api.getMetadata(identifier)).thenReturn(
            ArchiveOrgMetadataResponse(
                metadata = ArchiveOrgMetadata(
                    identifier = identifier,
                    title = "Mixed Formats",
                    creator = JsonParser.parseString("\"Artist\""),
                    mediatype = "audio"
                ),
                files = listOf(
                    ArchiveOrgFile(name = "song.flac", format = "Flac", length = "200", size = "9000000"),
                    ArchiveOrgFile(name = "song.mp3", format = "128Kbps MP3", length = "200", size = "3200000")
                )
            )
        )

        val track = (provider.getTrack(identifier) as Result.Success).data!!

        assertThat(track.extra["audioUrl"]).isEqualTo("https://archive.org/download/item-2/song.mp3")
        assertThat(track.extra["format"]).isEqualTo("128Kbps MP3")
    }

    @Test
    fun getTrack_noPlayableFile_returnsNull() = runTest {
        whenever(api.getMetadata("empty-item")).thenReturn(
            ArchiveOrgMetadataResponse(
                metadata = ArchiveOrgMetadata(identifier = "empty-item", title = "No Audio", mediatype = "audio"),
                files = listOf(ArchiveOrgFile(name = "README.txt", format = "Text"))
            )
        )

        val result = provider.getTrack("empty-item")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isNull()
    }

    @Test
    fun searchTrack_isEnrichedThroughMetadataForCapabilities() = runTest {
        stubSearch(listOf(ArchiveOrgDoc(identifier = "item-3", title = "Lazy Track", mediatype = "audio")))
        whenever(api.getMetadata("item-3")).thenReturn(
            ArchiveOrgMetadataResponse(
                metadata = ArchiveOrgMetadata(
                    identifier = "item-3",
                    title = "Lazy Track",
                    creator = JsonParser.parseString("\"Lazy Artist\"")
                ),
                files = listOf(ArchiveOrgFile(name = "audio.ogg", format = "Ogg Vorbis", length = "60", size = "500000"))
            )
        )

        val track = ((provider.search("lazy", 25) as Result.Success).data).first()
        assertThat(track.extra).doesNotContainKey("audioUrl")

        val download = provider.getDownloadCapability(track)

        assertThat(download).isInstanceOf(DownloadCapability.Downloadable::class.java)
        (download as DownloadCapability.Downloadable).let {
            assertThat(it.sourceUrl).isEqualTo("https://archive.org/download/item-3/audio.ogg")
            assertThat(it.fileName).isEqualTo("Lazy Artist - Lazy Track.ogg")
        }
    }

    @Test
    fun downloadCapability_unresolvableTrack_NotDownloadable() = runTest {
        val track = com.arclune.domain.provider.ProviderTrack(
            providerId = "internet_archive",
            providerTrackId = "missing",
            title = "X",
            artist = "Y"
        )
        whenever(api.getMetadata("missing")).thenThrow(RuntimeException("network down"))

        val cap = provider.getDownloadCapability(track)

        assertThat(cap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun trending_requestsMostDownloadedAudioInOrder() = runTest {
        whenever(
            api.trending(any(), any(), any(), any(), any())
        ).thenReturn(
            ArchiveOrgSearchResponse(
                ArchiveOrgSearchBody(
                    numFound = 2,
                    docs = listOf(
                        ArchiveOrgDoc(identifier = "hot-1", title = "Hot One", mediatype = "audio"),
                        ArchiveOrgDoc(identifier = "hot-2", title = "Hot Two", mediatype = "audio")
                    )
                )
            )
        )

        val result = provider.getTrending(10)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val tracks = (result as Result.Success).data
        assertThat(tracks.map { it.providerTrackId }).containsExactly("hot-1", "hot-2").inOrder()
        assertThat(tracks.map { it.providerId }).containsExactly("internet_archive", "internet_archive")
        // Real charts ordering requested (sort[] downloads desc, audio scope).
        Mockito.verify(api).trending(
            org.mockito.kotlin.eq("mediatype:audio"),
            any(), org.mockito.kotlin.eq(10), org.mockito.kotlin.eq("downloads desc"), any()
        )
    }

    @Test
    fun trending_emptyResponse_returnsEmptyList() = runTest {
        whenever(api.trending(any(), any(), any(), any(), any())).thenReturn(
            ArchiveOrgSearchResponse(ArchiveOrgSearchBody(numFound = 0, docs = emptyList()))
        )

        val result = provider.getTrending(10)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
    }

    @Test
    fun trending_networkFailure_returnsError() = runTest {
        whenever(api.trending(any(), any(), any(), any(), any())).thenThrow(RuntimeException("offline"))

        val result = provider.getTrending(10)

        assertThat(result).isInstanceOf(Result.Error::class.java)
    }
}