package com.arclune.data.recommendation

import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.recommendation.PlaylistContextAnalyzer
import com.arclune.domain.recommendation.RecommendationCandidateRequest
import com.arclune.domain.recommendation.RecommendationTestData
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogProviderFailure
import com.arclune.domain.repository.CatalogRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CatalogPlaylistRecommendationCandidateSourceTest {

    private val analyzer = PlaylistContextAnalyzer()

    private fun track(
        providerId: String = "jiosaavn",
        providerTrackId: String,
        title: String,
        artist: String,
        album: String = "Album",
        durationMs: Long = 200_000L,
        year: Int = 0,
        genres: List<String> = emptyList(),
        availability: TrackAvailability = TrackAvailability.Streamable(true)
    ) = CatalogTrack(
        providerId = providerId,
        providerTrackId = providerTrackId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        year = year,
        genres = genres,
        availability = availability
    )

    @Test
    fun coherentContext_executesBoundedRelatedAndTwoSearchCalls_andFiltersUnplayableItems() = runTest {
        val catalog = mock(CatalogRepository::class.java)
        val source = CatalogPlaylistRecommendationCandidateSource(catalog)
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song(
                    id = "seed",
                    title = "Seed Rock",
                    artist = "Artist A",
                    genres = listOf("rock"),
                    year = 2000,
                    providerId = "jiosaavn",
                    providerTrackId = "seed1"
                )
            )
        )
        val relatedTrack = track(
            providerTrackId = "rel1",
            title = "Related Song",
            artist = "Artist A",
            genres = listOf("rock")
        )
        val searchTrack = track(
            providerTrackId = "search1",
            title = "Search Song",
            artist = "Artist B",
            genres = listOf("rock")
        )
        val metadataOnly = track(
            providerTrackId = "meta1",
            title = "Metadata Only",
            artist = "Artist C",
            availability = TrackAvailability.MetadataOnly
        )
        val previewOnly = track(
            providerTrackId = "prev1",
            title = "Preview Only",
            artist = "Artist D",
            availability = TrackAvailability.PreviewAvailable("https://preview.example/song.mp3")
        )

        whenever(catalog.getRelatedTracks("jiosaavn", "seed1", 12, 0)).thenReturn(
            CatalogResult.Success(listOf(relatedTrack))
        )
        whenever(
            catalog.searchTracks("artist a", 12, 0, null)
        ).thenReturn(
            CatalogBatchResult(items = listOf(searchTrack, metadataOnly, previewOnly))
        )
        whenever(
            catalog.searchTracks("rock", 12, 0, null)
        ).thenReturn(CatalogBatchResult(items = emptyList()))

        val result = source.retrieveCandidates(
            RecommendationCandidateRequest(context = context, limit = 24)
        )

        assertThat(result.queries).containsExactly("artist a", "rock").inOrder()
        assertThat(result.relatedTracksSeedKey).isEqualTo("jiosaavn:seed1")
        assertThat(result.songs.map { it.providerTrackId })
            .containsExactly("rel1", "search1").inOrder()
        assertThat(result.songs.none { it.isPreviewOnly }).isTrue()
        assertThat(result.songs.all { it.providerId == "jiosaavn" }).isTrue()
        assertThat(result.songs.first().id.value).isEqualTo("online:jiosaavn:rel1")
        assertThat(result.songs.first().genres).containsExactly("rock")

        verify(catalog).getRelatedTracks("jiosaavn", "seed1", 12, 0)
        verify(catalog).searchTracks("artist a", 12, 0, null)
        verify(catalog).searchTracks("rock", 12, 0, null)
        verifyNoMoreInteractions(catalog)
    }

    @Test
    fun mixedContext_searchesLeadingGenreClustersInsteadOfSingleArtist() = runTest {
        val catalog = mock(CatalogRepository::class.java)
        val source = CatalogPlaylistRecommendationCandidateSource(catalog)
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song(
                    id = "seed1",
                    title = "Rock Seed",
                    artist = "Artist A",
                    genres = listOf("rock"),
                    providerId = "jiosaavn",
                    providerTrackId = "mix1"
                ),
                RecommendationTestData.song(
                    id = "seed2",
                    title = "Jazz Seed",
                    artist = "Artist B",
                    genres = listOf("jazz"),
                    providerId = "jiosaavn",
                    providerTrackId = "mix2"
                )
            )
        )
        whenever(catalog.getRelatedTracks("jiosaavn", "mix1", 12, 0))
            .thenReturn(CatalogResult.Unsupported("jiosaavn", "getRelatedTracks"))
        whenever(catalog.searchTracks("rock", 12, 0, null)).thenReturn(CatalogBatchResult(emptyList()))
        whenever(catalog.searchTracks("jazz", 12, 0, null)).thenReturn(CatalogBatchResult(emptyList()))

        val result = source.retrieveCandidates(
            RecommendationCandidateRequest(context = context, limit = 24)
        )

        assertThat(context.identity).isEqualTo(com.arclune.domain.recommendation.PlaylistIdentity.MIXED)
        assertThat(result.queries).containsExactly("rock", "jazz").inOrder()
        verify(catalog).getRelatedTracks("jiosaavn", "mix1", 12, 0)
        verify(catalog).searchTracks("rock", 12, 0, null)
        verify(catalog).searchTracks("jazz", 12, 0, null)
        verifyNoMoreInteractions(catalog)
    }

    @Test
    fun sparseMetadata_fallsBackToSeedTitleKeywords() = runTest {
        val catalog = mock(CatalogRepository::class.java)
        val source = CatalogPlaylistRecommendationCandidateSource(catalog)
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song(
                    id = "seed",
                    title = "Midnight Rain",
                    artist = "Unknown Artist",
                    album = "Unknown Album",
                    providerId = "jiosaavn",
                    providerTrackId = "sparse1"
                )
            )
        )
        whenever(catalog.getRelatedTracks("jiosaavn", "sparse1", 12, 0)).thenReturn(
            CatalogResult.Unsupported("jiosaavn", "getRelatedTracks")
        )
        whenever(catalog.searchTracks("midnight rain", 12, 0, null)).thenReturn(
            CatalogBatchResult(
                items = listOf(
                    track(
                        providerTrackId = "result1",
                        title = "Midnight Rain",
                        artist = "Unknown Artist"
                    )
                )
            )
        )

        val result = source.retrieveCandidates(
            RecommendationCandidateRequest(context = context, limit = 24)
        )

        assertThat(result.queries).containsExactly("midnight rain")
        assertThat(result.songs.map { it.providerTrackId }).containsExactly("result1")
        verify(catalog).searchTracks("midnight rain", 12, 0, null)
    }

    @Test
    fun providerFailuresAreIsolatedWhilePartialCandidatesSurvive() = runTest {
        val catalog = mock(CatalogRepository::class.java)
        val source = CatalogPlaylistRecommendationCandidateSource(catalog)
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song(
                    id = "seed",
                    title = "Seed Rock",
                    artist = "Artist A",
                    genres = listOf("rock"),
                    providerId = "jiosaavn",
                    providerTrackId = "seed1"
                )
            )
        )
        val partialTrack = track(
            providerTrackId = "partial1",
            title = "Partial Song",
            artist = "Artist B",
            genres = listOf("rock")
        )

        whenever(catalog.getRelatedTracks("jiosaavn", "seed1", 12, 0))
            .thenThrow(RuntimeException("related down"))
        whenever(catalog.searchTracks("artist a", 12, 0, null)).thenReturn(
            CatalogBatchResult(
                items = listOf(partialTrack),
                failedProviders = mapOf("itunes" to CatalogProviderFailure("itunes", "timeout"))
            )
        )
        whenever(catalog.searchTracks("rock", 12, 0, null))
            .thenThrow(RuntimeException("search down"))

        val result = source.retrieveCandidates(
            RecommendationCandidateRequest(context = context, limit = 24)
        )

        assertThat(result.songs.map { it.providerTrackId }).containsExactly("partial1")
        assertThat(result.queries).containsExactly("artist a", "rock").inOrder()
        assertThat(result.failures.keys).containsAtLeast(
            "related:jiosaavn:seed1",
            "search:artist a:itunes",
            "search:rock"
        )
    }

    @Test
    fun respectsRequestedCandidateLimitAndStopsQueryingWhenFilled() = runTest {
        val catalog = mock(CatalogRepository::class.java)
        val source = CatalogPlaylistRecommendationCandidateSource(catalog)
        val context = analyzer.analyze(
            listOf(
                RecommendationTestData.song(
                    id = "seed",
                    title = "Seed Rock",
                    artist = "Artist A",
                    genres = listOf("rock"),
                    providerId = "jiosaavn",
                    providerTrackId = "seed1"
                )
            )
        )
        whenever(catalog.getRelatedTracks("jiosaavn", "seed1", 1, 0)).thenReturn(
            CatalogResult.Success(
                listOf(
                    track(providerTrackId = "r1", title = "One", artist = "A"),
                    track(providerTrackId = "r2", title = "Two", artist = "B")
                )
            )
        )

        val result = source.retrieveCandidates(
            RecommendationCandidateRequest(context = context, limit = 2)
        )

        assertThat(result.songs).hasSize(2)
        assertThat(result.songs.map { it.providerTrackId }).containsExactly("r1", "r2").inOrder()
        verify(catalog).getRelatedTracks("jiosaavn", "seed1", 1, 0)
        verifyNoMoreInteractions(catalog)
    }
}
