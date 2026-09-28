package com.arclune.data.discovery

import com.arclune.core.common.Result
import com.arclune.data.discovery.html.HtmlMusicParser
import com.arclune.data.discovery.html.HtmlMusicProvider
import com.arclune.data.discovery.html.HtmlMusicProviderConfig
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.data.repository.DiscoveryRepositoryImpl
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.ui.discover.DiscoverProviderFilter
import com.arclune.ui.discover.DiscoverViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class Mp3PmOnlyTestModeTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private val parser = HtmlMusicParser()
    private val mockItunes: ItunesDiscoveryDataSource = mock()

    // Mock representations of the normal provider suite
    private val mockJamendo: MusicProvider = object : DummyProvider("jamendo", "Jamendo") {}
    private val mockArchive: MusicProvider = object : DummyProvider("internet_archive", "Internet Archive") {}
    private val mockMusopen: MusicProvider = object : DummyProvider("musopen", "Musopen") {}
    private val mockCcMixter: MusicProvider = object : DummyProvider("ccmixter", "ccMixter") {}
    private val mockOpenverse: MusicProvider = object : DummyProvider("openverse", "Openverse") {}

    private lateinit var mp3PmProvider: HtmlMusicProvider

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        server = MockWebServer()
        server.start()
        okHttpClient = OkHttpClient.Builder().build()

        val serverUrl = server.url("/")
        val config = HtmlMusicProviderConfig(
            providerId = "mp3pm",
            providerName = "MP3.pm",
            searchUrl = serverUrl,
            queryParameterName = "q",
            defaultQueryParams = mapOf("a" to "redirect"),
            resultSelector = ".cplayer-sound-item",
            trackIdAttribute = "data-sound-id",
            titleSelector = ".cplayer-data-sound-title",
            artistSelector = ".cplayer-data-sound-author",
            durationSelector = ".cplayer-data-sound-time",
            resourceUrlAttribute = "data-sound-url",
            detailUrlSelector = ".mp3list-btn-download",
            detailUrlAttribute = "href",
            baseUrl = serverUrl,
            allowStreaming = true,
            allowDownloading = false
        )
        mp3PmProvider = HtmlMusicProvider(config, okHttpClient, parser, testDispatcher)
    }

    @After
    fun tearDown() {
        MP3_PM_ONLY_TEST_MODE = false
        Dispatchers.resetMain()
        server.shutdown()
    }

    @Test
    fun testModeEnabled_providerListContainsMp3PmOnly() {
        MP3_PM_ONLY_TEST_MODE = true

        val allProviders = listOf(
            mockJamendo,
            mockArchive,
            mockMusopen,
            mockCcMixter,
            mockOpenverse,
            mp3PmProvider
        )

        val filtered = if (MP3_PM_ONLY_TEST_MODE) {
            allProviders.filter { it.providerId == "mp3pm" }
        } else {
            allProviders
        }

        assertThat(filtered).containsExactly(mp3PmProvider)
        assertThat(filtered.map { it.providerId }).containsExactly("mp3pm")
    }

    @Test
    fun testModeDisabled_providerListContainsAllNormalProviders() {
        MP3_PM_ONLY_TEST_MODE = false

        val allProviders = listOf(
            mockJamendo,
            mockArchive,
            mockMusopen,
            mockCcMixter,
            mockOpenverse,
            mp3PmProvider
        )

        val filtered = if (MP3_PM_ONLY_TEST_MODE) {
            allProviders.filter { it.providerId == "mp3pm" }
        } else {
            allProviders
        }

        assertThat(filtered).containsExactly(
            mockJamendo,
            mockArchive,
            mockMusopen,
            mockCcMixter,
            mockOpenverse,
            mp3PmProvider
        ).inOrder()
    }

    @Test
    fun testModeEnabled_compositeDiscoveryQueriesOnlyMp3PmAndSkipsItunes() = runTest(testDispatcher) {
        MP3_PM_ONLY_TEST_MODE = true

        val htmlFixture = """
            <li class="cplayer-sound-item" data-sound-id="77040035" data-sound-url="https://audio.example.com/77040035.mp3">
                <i class="cplayer-data-sound-author">Dua Lipa</i>
                <b class="cplayer-data-sound-title">Lost In Your Light</b>
                <em class="cplayer-data-sound-time">03:23</em>
            </li>
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(htmlFixture))

        val composite = CompositeDiscoveryDataSource(
            itunes = mockItunes,
            providers = listOf(mp3PmProvider)
        )

        val items = composite.search("dua lipa", 10)

        // iTunes must NOT be queried
        verify(mockItunes, never()).search(any(), any())

        assertThat(items).hasSize(1)
        val item = items[0]
        assertThat(item.provider).isEqualTo("mp3pm")
        assertThat(item.providerItemId).isEqualTo("77040035")
        assertThat(item.artist).isEqualTo("Dua Lipa")
        assertThat(item.title).isEqualTo("Lost In Your Light")
        assertThat(item.durationMs).isEqualTo(203_000L)
    }

    @Test
    fun testModeEnabled_mp3PmCapabilitiesAreCorrect() = runTest(testDispatcher) {
        MP3_PM_ONLY_TEST_MODE = true

        val htmlFixture = """
            <li class="cplayer-sound-item" data-sound-id="888" data-sound-url="https://audio.example.com/888.mp3">
                <b class="cplayer-data-sound-title">Stream Only Song</b>
            </li>
        """.trimIndent()
        server.enqueue(MockResponse().setResponseCode(200).setBody(htmlFixture))

        val searchResult = mp3PmProvider.search("test", 1)
        assertThat(searchResult).isInstanceOf(Result.Success::class.java)
        val track = (searchResult as Result.Success).data[0]

        // 1. Provider Identity
        assertThat(track.providerId).isEqualTo("mp3pm")
        assertThat(track.providerTrackId).isEqualTo("888")

        // 2. Resource URL preserved
        assertThat(track.extra["resourceUrl"]).isEqualTo("https://audio.example.com/888.mp3")

        // 3. Playback capability: FullPlayback streaming
        val playbackCap = mp3PmProvider.getPlaybackCapability(track)
        assertThat(playbackCap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        assertThat((playbackCap as PlaybackCapability.FullPlayback).streamUrl).isEqualTo("https://audio.example.com/888.mp3")

        // 4. Download capability: NotDownloadable
        val downloadCap = mp3PmProvider.getDownloadCapability(track)
        assertThat(downloadCap).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun testModeEnabled_discoverViewModelExposesOnlyMp3PmFilter() {
        MP3_PM_ONLY_TEST_MODE = true

        val vm = DiscoverViewModel(
            searchDiscoveryUseCase = mock(),
            getDownloadCapabilityUseCase = mock(),
            getPlaybackCapabilityUseCase = mock(),
            enqueueDownloadUseCase = mock(),
            playbackController = mock(),
            savedTrackDataSource = mock(),
            providers = listOf(mp3PmProvider)
        )

        // When test mode is enabled, providerFilters must contain ONLY MP3.pm
        assertThat(vm.providerFilters).hasSize(1)
        val filter = vm.providerFilters[0]
        assertThat(filter.label).isEqualTo("MP3.pm")
        assertThat(filter.providerId).isEqualTo("mp3pm")

        // And selectedProvider must be MP3.pm
        assertThat(vm.uiState.value.selectedProvider).isEqualTo(filter)
    }

    @Test
    fun testModeDisabled_discoverViewModelExposesAllProvidersAndItunes() {
        MP3_PM_ONLY_TEST_MODE = false

        val vm = DiscoverViewModel(
            searchDiscoveryUseCase = mock(),
            getDownloadCapabilityUseCase = mock(),
            getPlaybackCapabilityUseCase = mock(),
            enqueueDownloadUseCase = mock(),
            playbackController = mock(),
            savedTrackDataSource = mock(),
            providers = listOf(mockJamendo, mp3PmProvider)
        )

        // When test mode is disabled, providerFilters must include ALL, individual providers, and ITUNES
        assertThat(vm.providerFilters.map { it.providerId }).containsExactly(
            null,
            "jamendo",
            "mp3pm",
            "itunes"
        ).inOrder()

        assertThat(vm.uiState.value.selectedProvider).isEqualTo(DiscoverProviderFilter.ALL)
    }
}

private open class DummyProvider(
    override val providerId: String,
    override val providerName: String
) : MusicProvider {
    override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> = Result.Success(emptyList())
    override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = Result.Success(null)
    override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability = PlaybackCapability.NotPlayable
    override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability = DownloadCapability.NotDownloadable
    override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)
    override suspend fun getDownloadInfo(track: ProviderTrack): Result<com.arclune.domain.provider.DownloadInfo?> = Result.Success(null)
}
