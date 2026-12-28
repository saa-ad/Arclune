package com.arclune.domain.usecase

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.DiscoveryRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever

class SearchDiscoveryUseCaseTest {

    private lateinit var repository: DiscoveryRepository
    private lateinit var useCase: SearchDiscoveryUseCase

    private val sampleItem = DiscoveryItem(
        provider = "iTunes",
        providerItemId = "1",
        title = "Title",
        artist = "Artist",
        previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
    )

    @Before
    fun setUp() {
        repository = Mockito.mock(DiscoveryRepository::class.java)
        useCase = SearchDiscoveryUseCase(repository)
    }

    @Test
    fun blankQuery_returnsEmptyWithoutCallingRepository() = runTest {
        val result = useCase("   ")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
        Mockito.verify(repository, Mockito.never()).search(Mockito.anyString())
    }

    @Test
    fun emptyQuery_returnsEmpty() = runTest {
        val result = useCase("")

        assertThat((result as Result.Success).data).isEmpty()
    }

    @Test
    fun trimmedQuery_isUsed() = runTest {
        whenever(repository.search("hello")).thenReturn(Result.Success(listOf(sampleItem)))

        val result = useCase("  hello  ")

        assertThat((result as Result.Success).data).containsExactly(sampleItem)
        Mockito.verify(repository).search("hello")
    }

    @Test
    fun validQuery_delegatesToRepository() = runTest {
        whenever(repository.search("test")).thenReturn(Result.Success(listOf(sampleItem)))

        val result = useCase("test")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).hasSize(1)
    }

    @Test
    fun errorPropagation_returnsError() = runTest {
        val ex = RuntimeException("fail")
        whenever(repository.search("fail")).thenReturn(Result.Error(ex))

        val result = useCase("fail")

        assertThat(result).isInstanceOf(Result.Error::class.java)
    }

    @Test
    fun allProviders_ranksTextualRelevanceFirst_andUsesProviderPriorityOnlyAsTieBreaker() = runTest {
        // Relevance test: an exact match from a lower-priority provider MUST beat weak/noisy
        // matches from a higher-priority provider (e.g. JioSaavn weak remix vs iTunes exact title).
        val exactItunes = DiscoveryItem(
            "itunes", "it1", "Darshan", "Darshan Raval",
            previewUrl = "https://audio-ssl.itunes.apple.com/darshan.m4a"
        )
        val prefixJamendo = DiscoveryItem("jamendo", "ja1", "Darshan Live Set", "Artist")
        val weakJio = DiscoveryItem("jiosaavn", "js_weak", "Old Darshan Acoustic Mix", "Tribute")

        whenever(repository.search("Darshan")).thenReturn(
            Result.Success(listOf(weakJio, prefixJamendo, exactItunes))
        )

        val relevanceResult = (useCase("Darshan") as Result.Success).data
        assertThat(relevanceResult.map { it.providerItemId })
            .containsExactly("it1", "ja1", "js_weak")
            .inOrder()

        // Secondary tie-breaker test: when distinct providers have equivalent relevance scores,
        // canonical provider priority (ytm < jiosaavn < jamendo/others < internet_archive < netease < itunes)
        // breaks ties so full-track sources outrank preview-only Apple Music.
        val archiveEq = DiscoveryItem("internet_archive", "ia1", "Hello", "Artist A")
        val itunesEq = DiscoveryItem(
            "itunes", "it2", "Hello", "Artist B",
            previewUrl = "https://audio-ssl.itunes.apple.com/hello.m4a"
        )
        val jamendoEq = DiscoveryItem("jamendo", "ja2", "Hello", "Artist C", extra = mapOf("capabilities" to "STREAM"))
        val jioEq = DiscoveryItem("jiosaavn", "js1", "Hello", "Artist D", extra = mapOf("capabilities" to "STREAM"))
        val neteaseEq = DiscoveryItem("netease", "ne1", "Hello", "Artist E", extra = mapOf("capabilities" to "STREAM"))
        val ytmEq = DiscoveryItem("ytm", "yt1", "Hello", "Artist F", extra = mapOf("capabilities" to "STREAM,DOWNLOAD"))

        whenever(repository.search("Hello")).thenReturn(
            Result.Success(listOf(archiveEq, neteaseEq, itunesEq, jamendoEq, jioEq, ytmEq))
        )

        val sorted = (useCase("Hello") as Result.Success).data
        assertThat(sorted.map { it.provider })
            .containsExactly("ytm", "jiosaavn", "jamendo", "internet_archive", "netease", "itunes")
            .inOrder()
    }
}
