package com.arclune.data.discovery.html

import com.arclune.core.common.Result
import com.arclune.data.discovery.CompositeDiscoveryDataSource
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.data.playback.ProviderPlaybackSource
import com.arclune.data.repository.DiscoveryRepositoryImpl
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class HtmlMusicProviderDiscoveryIntegrationTest {

    private lateinit var server: MockWebServer
    private lateinit var client: OkHttpClient
    private val testDispatcher = StandardTestDispatcher()
    private val parser = HtmlMusicParser()
    private val mockItunes: ItunesDiscoveryDataSource = mock()

    private var previousMp3PmOnlyTestMode: Boolean = false

    @Before
    fun setUp() {
        previousMp3PmOnlyTestMode = com.arclune.data.discovery.MP3_PM_ONLY_TEST_MODE
        com.arclune.data.discovery.MP3_PM_ONLY_TEST_MODE = false
        server = MockWebServer()
        server.start()
        client = OkHttpClient.Builder().build()
    }

    @After
    fun tearDown() {
        com.arclune.data.discovery.MP3_PM_ONLY_TEST_MODE = previousMp3PmOnlyTestMode
        server.shutdown()
    }

    @Test
    fun discoveryPipeline_searchesHtmlProviderAndMapsToDiscoveryItems() = runTest(testDispatcher) {
        val serverUrl = server.url("/search")
        val config = HtmlMusicProviderConfig(
            providerId = "html_catalog",
            providerName = "HTML Catalog",
            searchUrl = serverUrl,
            resultSelector = ".track-card",
            trackIdAttribute = "data-track-id",
            titleSelector = ".track-title",
            artistSelector = ".track-artist",
            resourceUrlAttribute = "data-audio",
            baseUrl = serverUrl
        )

        val htmlProvider = HtmlMusicProvider(config, client, parser, testDispatcher)

        val htmlContent = """
            <div class="track-card" data-track-id="901" data-audio="https://media.example.com/song901.mp3">
                <span class="track-artist">Adele</span>
                <span class="track-title">Easy On Me</span>
            </div>
        """.trimIndent()

        server.enqueue(MockResponse().setResponseCode(200).setBody(htmlContent))
        whenever(mockItunes.search(org.mockito.kotlin.eq("adele"), org.mockito.kotlin.any())).thenReturn(emptyList())

        // 1. Composite discovery with iTunes and our HTML provider
        val compositeDataSource = CompositeDiscoveryDataSource(
            itunes = mockItunes,
            providers = listOf(htmlProvider)
        )

        // 2. Discovery Repository
        val discoveryRepository = DiscoveryRepositoryImpl(compositeDataSource)

        // 3. Search Discovery Use Case
        val searchUseCase = SearchDiscoveryUseCase(discoveryRepository)

        // Execute search
        val result = searchUseCase("adele")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val items = (result as Result.Success).data
        assertThat(items).hasSize(1)

        val item = items[0]
        assertThat(item.provider).isEqualTo("html_catalog")
        assertThat(item.providerItemId).isEqualTo("901")
        assertThat(item.artist).isEqualTo("Adele")
        assertThat(item.title).isEqualTo("Easy On Me")

        // 4. Playback capability resolution via ProviderPlaybackSource
        val playbackSource = ProviderPlaybackSource(listOf(htmlProvider))
        val capability = playbackSource.getCapability(item)

        assertThat(capability).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        assertThat((capability as PlaybackCapability.FullPlayback).streamUrl)
            .isEqualTo("https://media.example.com/song901.mp3")
    }

    @Test
    fun discoveryPipeline_htmlProviderFailure_doesNotBreakOtherProviders() = runTest(testDispatcher) {
        val serverUrl = server.url("/search")
        val config = HtmlMusicProviderConfig(
            providerId = "failing_html_catalog",
            providerName = "Failing HTML Catalog",
            searchUrl = serverUrl,
            resultSelector = ".item",
            titleSelector = ".title",
            baseUrl = serverUrl
        )

        val htmlProvider = HtmlMusicProvider(config, client, parser, testDispatcher)

        // Enqueue server error 500 for HTML provider
        server.enqueue(MockResponse().setResponseCode(500))

        val itunesItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_1",
            title = "iTunes Track",
            artist = "iTunes Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/itunes_1.m4a"
        )
        whenever(mockItunes.search(org.mockito.kotlin.eq("test"), org.mockito.kotlin.any())).thenReturn(listOf(itunesItem))

        val compositeDataSource = CompositeDiscoveryDataSource(
            itunes = mockItunes,
            providers = listOf(htmlProvider)
        )

        val discoveryRepository = DiscoveryRepositoryImpl(compositeDataSource)
        val searchUseCase = SearchDiscoveryUseCase(discoveryRepository)

        val result = searchUseCase("test")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val items = (result as Result.Success).data
        assertThat(items).hasSize(1)
        assertThat(items[0].provider).isEqualTo("iTunes")
    }
}
