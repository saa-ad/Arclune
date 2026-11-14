package com.arclune.domain.search

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class SearchRankingIntegrationTest {

    private lateinit var mockRepository: DiscoveryRepository
    private lateinit var searchDiscoveryUseCase: SearchDiscoveryUseCase

    @Before
    fun setUp() {
        mockRepository = mock()
        searchDiscoveryUseCase = SearchDiscoveryUseCase(
            discoveryRepository = mockRepository
        )
    }

    @Test
    fun useCase_ranksRawRepositoryResultsByRelevance() = runTest {
        val noisyResults = listOf(
            DiscoveryItem(provider = "jamendo", providerItemId = "1", title = "Taare Zameen Par", artist = "Shankar"),
            DiscoveryItem(provider = "mp3pm", providerItemId = "2", title = "Taare", artist = "Banjaree"),
            DiscoveryItem(provider = "internet_archive", providerItemId = "3", title = "Tera Taare", artist = "Folk")
        )

        whenever(mockRepository.search("Taare")).thenReturn(Result.Success(noisyResults))

        val result = searchDiscoveryUseCase("Taare")
        assertThat(result).isInstanceOf(Result.Success::class.java)

        val ranked = (result as Result.Success).data
        assertThat(ranked).hasSize(3)
        // Exact match must be first
        assertThat(ranked[0].title).isEqualTo("Taare")
        assertThat(ranked[0].artist).isEqualTo("Banjaree")
    }

    @Test
    fun useCase_returnsMergedResultsFromAllProvidersUnfiltered() = runTest {
        // Discover aggregates every source into one list with no provider
        // scoping: all merged items (including alternate-provider extras)
        // are returned together.
        val mergedItem = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "jam_1",
            title = "Taare",
            artist = "Banjaree",
            extra = mapOf("alternateProviders" to "jamendo,mp3pm")
        )
        whenever(mockRepository.search("Taare")).thenReturn(Result.Success(listOf(mergedItem)))

        val result = searchDiscoveryUseCase("Taare")
        assertThat(result).isInstanceOf(Result.Success::class.java)

        val ranked = (result as Result.Success).data
        assertThat(ranked).containsExactly(mergedItem)
    }
}
