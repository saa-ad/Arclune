package com.arclune.data.repository

import com.arclune.core.common.Result
import com.arclune.data.discovery.DiscoveryDataSource
import com.arclune.domain.model.DiscoveryItem
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import java.io.IOException

class DiscoveryRepositoryTest {

    private lateinit var dataSource: DiscoveryDataSource
    private lateinit var repository: DiscoveryRepositoryImpl

    private val sampleItem = DiscoveryItem(
        provider = "iTunes",
        providerItemId = "1",
        title = "Title",
        artist = "Artist",
        album = "Album",
        artworkUrl = "https://example.com/art.jpg",
        durationMs = 200000
    )

    @Before
    fun setUp() {
        dataSource = Mockito.mock(DiscoveryDataSource::class.java)
        repository = DiscoveryRepositoryImpl(dataSource)
    }

    @Test
    fun search_successful_returnsSuccess() = runTest {
        whenever(dataSource.search("hello")).thenReturn(listOf(sampleItem))

        val result = repository.search("hello")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).containsExactly(sampleItem)
    }

    @Test
    fun search_emptyResult_returnsSuccessEmpty() = runTest {
        whenever(dataSource.search("nothing")).thenReturn(emptyList())

        val result = repository.search("nothing")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
    }

    @Test
    fun search_providerFailure_returnsError() = runTest {
        whenever(dataSource.search("fail")).thenAnswer { throw RuntimeException("500") }

        val result = repository.search("fail")

        assertThat(result).isInstanceOf(Result.Error::class.java)
        assertThat((result as Result.Error).message).contains("500")
    }

    @Test
    fun search_networkFailure_returnsErrorWithIOException() = runTest {
        whenever(dataSource.search("offline")).thenAnswer { throw IOException("No internet") }

        val result = repository.search("offline")

        assertThat(result).isInstanceOf(Result.Error::class.java)
        val error = result as Result.Error
        assertThat(error.exception).isInstanceOf(IOException::class.java)
        assertThat(error.message).contains("No internet")
    }

    @Test
    fun search_cancellation_propagates() = runTest {
        whenever(dataSource.search("cancel")).thenAnswer { throw kotlinx.coroutines.CancellationException("cancel") }

        var threw = false
        try {
            repository.search("cancel")
        } catch (e: kotlinx.coroutines.CancellationException) {
            threw = true
        }
        assertThat(threw).isTrue()
    }

    @Test
    fun search_mappingCorrectness() = runTest {
        val item2 = sampleItem.copy(providerItemId = "2", title = "Other")
        whenever(dataSource.search("test")).thenReturn(listOf(sampleItem, item2))

        val result = repository.search("test") as Result.Success

        assertThat(result.data).hasSize(2)
        assertThat(result.data[0].provider).isEqualTo("iTunes")
        assertThat(result.data[1].providerItemId).isEqualTo("2")
    }

    @Test
    fun compositeDiscovery_excludedInternetArchive_skipsArchiveWithoutDisablingNormalSearch() = runTest {
        val itunes = Mockito.mock(com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource::class.java)
        whenever(itunes.search("ambient", 25)).thenReturn(emptyList())

        var archiveSearchCount = 0
        fun fakeProvider(
            id: String,
            name: String,
            onSearch: suspend (String, Int) -> Result<List<com.arclune.domain.provider.ProviderTrack>>
        ) = object : com.arclune.domain.provider.MusicProvider {
            override val providerId = id
            override val providerName = name
            override suspend fun search(query: String, limit: Int) = onSearch(query, limit)
            override suspend fun getTrack(providerTrackId: String): Result<com.arclune.domain.provider.ProviderTrack?> =
                Result.Success(null)
            override suspend fun getPlaybackCapability(track: com.arclune.domain.provider.ProviderTrack) =
                com.arclune.domain.model.PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: com.arclune.domain.provider.ProviderTrack) =
                com.arclune.domain.model.DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: com.arclune.domain.provider.ProviderTrack): Result<String?> =
                Result.Success(null)
            override suspend fun getDownloadInfo(track: com.arclune.domain.provider.ProviderTrack): Result<com.arclune.domain.provider.DownloadInfo?> =
                Result.Success(null)
        }

        val archiveProvider = fakeProvider("internet_archive", "Internet Archive") { _, _ ->
            archiveSearchCount++
            Result.Success(
                listOf(
                    com.arclune.domain.provider.ProviderTrack(
                        providerId = "internet_archive",
                        providerTrackId = "ia-1",
                        title = "Spoken Archive",
                        artist = "Archivist",
                        album = "Logs"
                    )
                )
            )
        }
        val audiusProvider = fakeProvider("audius", "Audius") { _, _ ->
            Result.Success(
                listOf(
                    com.arclune.domain.provider.ProviderTrack(
                        providerId = "audius",
                        providerTrackId = "au-1",
                        title = "Ambient Pulse",
                        artist = "Producer",
                        album = "Pulse"
                    )
                )
            )
        }

        val composite = com.arclune.data.discovery.CompositeDiscoveryDataSource(
            itunes = itunes,
            providers = listOf(archiveProvider, audiusProvider)
        )
        val compositeRepo = DiscoveryRepositoryImpl(composite)

        // Home-style excluded call skips Internet Archive completely (separate cache key)
        val excluded = compositeRepo.search(
            query = "ambient",
            providerFilter = null,
            excludedProviders = setOf("internet_archive")
        ) as Result.Success
        assertThat(excluded.data.map { it.provider }).containsExactly("audius")
        assertThat(archiveSearchCount).isEqualTo(0)

        // Normal Search / Discover call still returns Internet Archive cleanly
        val unfiltered = compositeRepo.search("ambient") as Result.Success
        assertThat(unfiltered.data.map { it.provider }).containsExactly("internet_archive", "audius")
        assertThat(archiveSearchCount).isEqualTo(1)
    }
}
