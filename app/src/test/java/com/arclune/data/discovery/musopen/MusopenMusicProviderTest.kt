package com.arclune.data.discovery.musopen

import com.arclune.core.common.Result
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.provider.ProviderTrack
import com.arclune.data.discovery.archiveorg.ArchiveOrgApiService
import com.arclune.data.discovery.archiveorg.ArchiveOrgDoc
import com.arclune.data.discovery.archiveorg.ArchiveOrgSearchBody
import com.arclune.data.discovery.archiveorg.ArchiveOrgSearchResponse
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever

/**
 * Unit tests for [MusopenMusicProvider].
 *
 * Musopen has no public API; the provider is backed by the curated Musopen
 * collection on the Internet Archive (`collection:musopen`) and MUST scope
 * its search query to that collection.
 */
class MusopenMusicProviderTest {

    private lateinit var api: ArchiveOrgApiService
    private lateinit var provider: MusopenMusicProvider

    @Before
    fun setUp() {
        api = Mockito.mock(ArchiveOrgApiService::class.java)
        provider = MusopenMusicProvider(api)
    }

    @Test
    fun search_scopesQueryToMusopenCollection() = runTest {
        var capturedQuery: String? = null
        whenever(api.search(any(), any(), any(), any(), any())).thenAnswer { invocation ->
            capturedQuery = invocation.getArgument(0)
            ArchiveOrgSearchResponse(ArchiveOrgSearchBody(docs = emptyList()))
        }

        provider.search("mozart", 25)

        assertThat(capturedQuery).isNotNull()
        assertThat(capturedQuery).contains("collection:musopen")
        assertThat(capturedQuery).contains("mediatype:audio")
        assertThat(capturedQuery).contains("mozart")
    }

    @Test
    fun search_mapsResultsToMusopenIdentity() = runTest {
        whenever(
            api.search(any(), any(), any(), any(), any())
        ).thenReturn(
            ArchiveOrgSearchResponse(
                ArchiveOrgSearchBody(
                    docs = listOf(
                        ArchiveOrgDoc(
                            identifier = "musopen-mozart-k421",
                            title = "Mozart: Quartet in D Minor K421",
                            mediatype = "audio"
                        )
                    )
                )
            )
        )

        val result = provider.search("mozart", 25)

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val tracks = (result as Result.Success).data
        assertThat(tracks).hasSize(1)
        assertThat(tracks.first().providerId).isEqualTo("musopen")
        assertThat(tracks.first().providerTrackId).isEqualTo("musopen-mozart-k421")
    }

    @Test
    fun emptyResults_returnsEmptyList() = runTest {
        whenever(api.search(any(), any(), any(), any(), any()))
            .thenReturn(ArchiveOrgSearchResponse(ArchiveOrgSearchBody(docs = emptyList())))

        val result = provider.search("nothing", 25)

        assertThat((result as Result.Success).data).isEmpty()
    }

    @Test
    fun capability_withoutResolvedFile_isNotDownloadable() = runTest {
        val track = ProviderTrack(
            providerId = "musopen",
            providerTrackId = "no-file",
            title = "X",
            artist = "Y"
        )
        whenever(api.getMetadata("no-file")).thenThrow(RuntimeException("no metadata"))

        assertThat(provider.getDownloadCapability(track)).isEqualTo(DownloadCapability.NotDownloadable)
    }
}