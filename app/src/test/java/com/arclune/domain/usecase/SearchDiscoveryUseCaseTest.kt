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

    private val sampleItem = DiscoveryItem("iTunes", "1", "Title", "Artist")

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
    fun allProviders_sortsByFixedPriority_preservingIntraProviderOrder() = runTest {
        val archiveTrack1 = DiscoveryItem("internet_archive", "ia1", "Hello Live", "Adele")
        val itunesTrack1 = DiscoveryItem("itunes", "it1", "Hello Acoustic", "Adele")
        val jamendoTrack1 = DiscoveryItem("jamendo", "ja1", "Hello CC", "Adele")
        val jioTrack1 = DiscoveryItem("jiosaavn", "js1", "Hello", "Adele")
        val jioTrack2 = DiscoveryItem("jiosaavn", "js2", "Hello Remix", "Adele")
        val neteaseTrack1 = DiscoveryItem("netease", "ne1", "Hello 163", "Adele")

        val rawItems = listOf(archiveTrack1, neteaseTrack1, itunesTrack1, jamendoTrack1, jioTrack1, jioTrack2)
        whenever(repository.search("Hello")).thenReturn(Result.Success(rawItems))

        val result = useCase("Hello")
        assertThat(result).isInstanceOf(Result.Success::class.java)
        val sorted = (result as Result.Success).data

        // JioSaavn (priority 1)
        assertThat(sorted[0].provider).isEqualTo("jiosaavn")
        assertThat(sorted[1].provider).isEqualTo("jiosaavn")

        // Jamendo (priority 2)
        assertThat(sorted[2].provider).isEqualTo("jamendo")

        // iTunes (priority 3)
        assertThat(sorted[3].provider).isEqualTo("itunes")

        // Internet Archive (priority 4)
        assertThat(sorted[4].provider).isEqualTo("internet_archive")

        // NetEase (priority 5 fallback)
        assertThat(sorted[5].provider).isEqualTo("netease")
    }
}
