package com.arclune.domain.usecase

import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.ConfigurableCatalogProvider
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase4DiscoverFeedTest {

    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun getDiscoverFeed_loadsSectionsIndependently_gatesUnconfiguredJamendo_usesTrendingAndCaches20Min() =
        runTest(testDispatcher) {
            val trendingCalls = AtomicInteger(0)
            val jamendoCalls = AtomicInteger(0)

            val audius = object : MusicProvider {
                override val providerId = "audius"
                override val providerName = "Audius"
                override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
                override suspend fun getTrending(limit: Int): Result<List<ProviderTrack>> {
                    trendingCalls.incrementAndGet()
                    return Result.Success(
                        listOf(ProviderTrack("audius", "au_trend_1", "Trending Beat", "Indie Producer"))
                    )
                }
                override suspend fun getTrack(providerTrackId: String) = Result.Success(null)
                override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
                override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
                override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
                override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
            }
            val unconfiguredOpenverse = object : MusicProvider, ConfigurableCatalogProvider {
                override val providerId = "openverse"
                override val providerName = "Openverse"
                override fun isProviderConfigured() = false
                override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
                    jamendoCalls.incrementAndGet()
                    return Result.Success(emptyList())
                }
                override suspend fun getTrending(limit: Int): Result<List<ProviderTrack>> {
                    jamendoCalls.incrementAndGet()
                    return Result.Success(emptyList())
                }
                override suspend fun getTrack(providerTrackId: String) = Result.Success(null)
                override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
                override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
                override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
                override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
            }
            val jiosaavn = object : MusicProvider {
                override val providerId = "jiosaavn"
                override val providerName = "JioSaavn"
                override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
                override suspend fun getTrack(providerTrackId: String) = Result.Success(null)
                override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
                override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
                override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
                override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
            }

            val discoveryRepo = object : DiscoveryRepository {
                override suspend fun search(query: String) = Result.Success(emptyList<DiscoveryItem>())
                override suspend fun search(query: String, providerFilter: String?): Result<List<DiscoveryItem>> {
                    return when {
                        providerFilter == "jiosaavn" -> Result.Success(
                            listOf(DiscoveryItem("jiosaavn", "js_1", "Tum Hi Ho", query, durationMs = 250_000L))
                        )
                        providerFilter == "audius" -> Result.Error(IOException("Audius search timeout"))
                        else -> Result.Success(
                            listOf(DiscoveryItem("ytm", "yt_${query.hashCode()}", "Faasle", query, durationMs = 240_000L))
                        )
                    }
                }
            }

            val musicRepo: MusicRepository = mock()
            whenever(musicRepo.getPlaylists()).thenReturn(
                flowOf(listOf(Playlist(id = 1L, name = "Dil Se, For You", songCount = 12, isCurated = true)))
            )
            whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))

            var nowMs = 1_000_000L
            val useCase = GetDiscoverFeedUseCase(
                providers = listOf(audius, unconfiguredOpenverse, jiosaavn),
                discoveryRepository = discoveryRepo,
                musicRepository = musicRepo,
                ioDispatcher = testDispatcher
            ).apply {
                clockMs = { nowMs }
            }

            // 1. First load: Trending + Curated succeed; removed recommendation sections are not loaded
            val first = useCase()
            assertThat(first.fromCache).isFalse()
            assertThat(trendingCalls.get()).isEqualTo(1)
            assertThat(jamendoCalls.get()).isEqualTo(0)
            assertThat(first.sections.map { it.type }).containsExactly(
                DiscoverFeedSectionType.TRENDING
            )
            assertThat(first.curatedCollections).hasSize(1)

            // 2. Within 20-min TTL: returns cached without re-querying providers
            nowMs += 5 * 60 * 1000L
            val cached = useCase()
            assertThat(cached.fromCache).isTrue()
            assertThat(trendingCalls.get()).isEqualTo(1)

            // 3. After 20-min TTL: refreshes
            nowMs += 20 * 60 * 1000L
            val refreshed = useCase()
            assertThat(refreshed.fromCache).isFalse()
            assertThat(trendingCalls.get()).isEqualTo(2)
        }

    @Test
    fun getDiscoverFeed_excludesRemovedRecommendationSections() = runTest(testDispatcher) {
        val discoveryRepo = object : DiscoveryRepository {
            override suspend fun search(query: String) = Result.Success(emptyList<DiscoveryItem>())
            override suspend fun search(query: String, providerFilter: String?): Result<List<DiscoveryItem>> {
                return Result.Success(
                    listOf(
                        DiscoveryItem("ytm", "yt_fresh", "Fresh Unplayed Song", "Kaavish")
                    )
                )
            }
        }
        val musicRepo: MusicRepository = mock()
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))
        whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(
            flowOf(
                listOf(
                    Song(
                        id = MediaId("s1"),
                        title = "Already Played Song",
                        artist = "Kaavish",
                        album = "Gunkali",
                        durationMs = 200_000L,
                        uri = android.net.Uri.EMPTY,
                        source = SongSource.DEVICE
                    )
                )
            )
        )

        val useCase = GetDiscoverFeedUseCase(
            providers = emptyList(),
            discoveryRepository = discoveryRepo,
            musicRepository = musicRepo,
            ioDispatcher = testDispatcher
        )

        val feed = useCase()
        assertThat(feed.sections).isEmpty()
    }
}
