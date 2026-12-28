package com.arclune.domain.search

import com.arclune.core.common.Result
import com.arclune.data.discovery.audius.AudiusMusicProvider
import com.arclune.data.discovery.jiosaavn.JioSaavnNativeProvider
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Playlist
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.GetDiscoverFeedUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SearchRankingAndPlayabilityRegressionTest {

    private lateinit var ranker: SearchRanker
    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        val norm = SearchQueryNormalizer()
        ranker = SearchRanker(
            queryNormalizer = norm,
            resultNormalizer = SearchResultNormalizer(norm),
            deduplicator = SearchDeduplicator(),
            scorer = SearchRelevanceScorer()
        )
    }

    @Test
    fun providerPriority_ytmBeatsJioSaavnAndApplePreview_forComparableMatches() {
        // Different artists so they remain distinct (not deduplicated) while matching the query equally strongly.
        val applePreview = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_1",
            title = "Kesariya",
            artist = "Apple Singer",
            durationMs = 268_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/kesariya.m4a"
        )
        val jioFull = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_1",
            title = "Kesariya",
            artist = "Jio Singer",
            durationMs = 268_000L,
            extra = mapOf(
                "streamUri" to "https://aac.saavncdn.com/kesariya.mp4",
                "capabilities" to "SEARCH,METADATA,STREAM"
            )
        )
        // YTM carries presentation noise "(Official Video)" which used to lose 15-pt CLEAN_STUDIO_TITLE_BONUS.
        val ytmFull = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_1",
            title = "Kesariya (Official Video)",
            artist = "YTM Singer",
            durationMs = 268_000L,
            extra = mapOf("capabilities" to "STREAM,DOWNLOAD")
        )

        val ranked = ranker.rank(
            rawQuery = "Kesariya",
            items = listOf(applePreview, jioFull, ytmFull),
            providerPrioritySelector = SearchRanker::defaultTrackProviderPriority,
            filterUnplayable = true
        )

        assertThat(ranked.map { it.provider })
            .containsExactly("ytm", "jiosaavn", "itunes")
            .inOrder()
    }

    @Test
    fun relevance_stillBeatsProviderPriority_whenPreferredProviderIsUnrelated() {
        val exactApplePreview = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_exact",
            title = "Obscure Track",
            artist = "Indie Artist",
            durationMs = 200_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/obscure.m4a"
        )
        val unrelatedYtm = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_other",
            title = "Completely Different Hit",
            artist = "Pop Star",
            durationMs = 210_000L,
            extra = mapOf("capabilities" to "STREAM,DOWNLOAD")
        )

        val ranked = ranker.rank(
            rawQuery = "Obscure Track",
            items = listOf(unrelatedYtm, exactApplePreview),
            providerPrioritySelector = SearchRanker::defaultTrackProviderPriority,
            filterUnplayable = true
        )

        assertThat(ranked.first().providerItemId).isEqualTo("it_exact")
    }

    @Test
    fun playabilityFilter_excludesConfirmedUnplayableAndRetainsValidOrUnknown() {
        val validYtm = DiscoveryItem("ytm", "yt_1", "Song YTM", "A", extra = mapOf("capabilities" to "STREAM,DOWNLOAD"))
        val validJio = DiscoveryItem(
            "jiosaavn",
            "js_1",
            "Song Jio",
            "B",
            extra = mapOf("streamUri" to "https://aac.saavncdn.com/song.mp4", "capabilities" to "SEARCH,METADATA,STREAM")
        )
        val validItunesPreview = DiscoveryItem(
            "itunes",
            "it_ok",
            "Song Preview",
            "C",
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )
        val unknownUnresolved = DiscoveryItem("mp3pm", "mp_1", "Song Unknown", "D")

        val badItunesNoPreview = DiscoveryItem("itunes", "it_dead", "Dead Apple", "E", previewUrl = null)
        val badNeteaseVip = DiscoveryItem(
            "netease",
            "ne_vip",
            "VIP Track",
            "F",
            extra = mapOf("fee" to "8", "capabilities" to "SEARCH,METADATA")
        )
        val badAudiusDisallowed = DiscoveryItem(
            "audius",
            "au_off",
            "Disabled Track",
            "G",
            extra = mapOf("isStreamable" to "false", "capabilities" to "SEARCH,METADATA")
        )
        val badMetadataOnly = DiscoveryItem(
            "kugou",
            "kg_meta",
            "Metadata Only",
            "H",
            extra = mapOf("capabilities" to "SEARCH,METADATA")
        )
        val badBlankId = DiscoveryItem("jiosaavn", "  ", "No ID", "I")

        assertThat(SearchPlayabilityFilter.classify(validYtm)).isEqualTo(DiscoveryPlayabilityState.RESOLVABLE_ON_DEMAND)
        assertThat(SearchPlayabilityFilter.classify(validJio)).isEqualTo(DiscoveryPlayabilityState.FULL_TRACK_PLAYABLE)
        assertThat(SearchPlayabilityFilter.classify(validItunesPreview)).isEqualTo(DiscoveryPlayabilityState.PREVIEW_ONLY_PLAYABLE)
        assertThat(SearchPlayabilityFilter.classify(unknownUnresolved)).isEqualTo(DiscoveryPlayabilityState.UNKNOWN)

        assertThat(SearchPlayabilityFilter.classify(badItunesNoPreview)).isEqualTo(DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE)
        assertThat(SearchPlayabilityFilter.classify(badNeteaseVip)).isEqualTo(DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE)
        assertThat(SearchPlayabilityFilter.classify(badAudiusDisallowed)).isEqualTo(DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE)
        assertThat(SearchPlayabilityFilter.classify(badMetadataOnly)).isEqualTo(DiscoveryPlayabilityState.CONFIRMED_UNPLAYABLE)
        assertThat(SearchPlayabilityFilter.classify(badBlankId)).isEqualTo(DiscoveryPlayabilityState.INVALID)

        val filtered = SearchPlayabilityFilter.filterPlayable(
            listOf(validYtm, badItunesNoPreview, validJio, badNeteaseVip, validItunesPreview, badAudiusDisallowed, badMetadataOnly, unknownUnresolved, badBlankId)
        )
        assertThat(filtered.map { it.providerItemId })
            .containsExactly("yt_1", "js_1", "it_ok", "mp_1")
    }

    @Test
    fun deduplication_stillEnrichesPlayableTrackFromPreviewlessItunes_beforeFiltering() {
        val ytm = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_99",
            title = "Echoes",
            artist = "Band X",
            artworkUrl = null,
            durationMs = 200_000L,
            extra = mapOf("capabilities" to "STREAM,DOWNLOAD")
        )
        val itunesNoPreview = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_99",
            title = "Echoes",
            artist = "Band X",
            album = "Official Album",
            artworkUrl = "https://is1-ssl.mzstatic.com/art.jpg",
            durationMs = 200_000L,
            previewUrl = null
        )

        val ranked = ranker.rank(
            rawQuery = "Echoes",
            items = listOf(itunesNoPreview, ytm),
            providerPrioritySelector = SearchRanker::defaultTrackProviderPriority,
            filterUnplayable = true
        )

        assertThat(ranked).hasSize(1)
        assertThat(ranked.single().provider).isEqualTo("ytm")
        assertThat(ranked.single().artworkUrl).isEqualTo("https://is1-ssl.mzstatic.com/art.jpg")
        assertThat(ranked.single().album).isEqualTo("Official Album")
    }

    @Test
    fun searchDiscoveryUseCase_filtersUnplayableAndPrioritizesYtmThenJioSaavnThenAppleMusic() = runTest(testDispatcher) {
        val repo: DiscoveryRepository = mock()
        whenever(repo.search("Horizon")).thenReturn(
            Result.Success(
                listOf(
                    DiscoveryItem("itunes", "it_dead", "Horizon", "Dead Artist", previewUrl = null),
                    DiscoveryItem("itunes", "it_prev", "Horizon", "Artist One", previewUrl = "https://audio-ssl.itunes.apple.com/h.m4a"),
                    DiscoveryItem("jiosaavn", "js_1", "Horizon", "Artist Two", extra = mapOf("streamUri" to "https://aac.saavncdn.com/h.mp4", "capabilities" to "STREAM")),
                    DiscoveryItem("ytm", "yt_1", "Horizon (Official Audio)", "Artist Three", extra = mapOf("capabilities" to "STREAM,DOWNLOAD"))
                )
            )
        )
        val useCase = SearchDiscoveryUseCase(repo, ranker, testDispatcher)
        val result = useCase("Horizon") as Result.Success
        assertThat(result.data.map { it.providerItemId })
            .containsExactly("yt_1", "js_1", "it_prev")
            .inOrder()
    }

    @Test
    fun jiosaavnAndAudius_doNotAdvertiseStreamCapabilityWhenUnstreamable() {
        val jioProvider = JioSaavnNativeProvider(OkHttpClient(), Gson(), testDispatcher)
        val jioNoEncrypted = JsonObject().apply {
            addProperty("id", "js_empty")
            addProperty("title", "No Stream")
            add("more_info", JsonObject())
        }
        val jioTrack = jioProvider.mapToProviderTrack(jioNoEncrypted)!!
        assertThat(jioTrack.streamUri).isNull()
        assertThat(jioTrack.capabilities).doesNotContain("STREAM")

        val audiusProvider = AudiusMusicProvider(OkHttpClient(), Gson(), testDispatcher)
        val audiusBlocked = JsonObject().apply {
            addProperty("id", "au_blocked")
            addProperty("title", "Gated")
            addProperty("is_streamable", false)
        }
        val audiusTrack = audiusProvider.mapToProviderTrack(audiusBlocked)!!
        assertThat(audiusTrack.streamUri).isNull()
        assertThat(audiusTrack.capabilities).doesNotContain("STREAM")
        assertThat(audiusTrack.extra["isStreamable"]).isEqualTo("false")
    }

    @Test
    fun getDiscoverFeed_separatesOrdinaryUserPlaylistsFromCuratedCollections() = runTest(testDispatcher) {
        val userPl = Playlist(id = 42L, name = "Gym Mix", songCount = 5, isCurated = false)
        val curatedPl = Playlist(id = -101L, name = "Dil Se, For You", songCount = 12, isCurated = true)

        val musicRepo: MusicRepository = mock()
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(listOf(userPl, curatedPl)))

        val useCase = GetDiscoverFeedUseCase(
            providers = emptyList<MusicProvider>(),
            discoveryRepository = mock(),
            musicRepository = musicRepo,
            ioDispatcher = testDispatcher
        )

        val feed = useCase()
        assertThat(feed.userPlaylists.map { it.id }).containsExactly(42L)
        assertThat(feed.curatedCollections.map { it.id }).containsExactly(-101L)
    }
}
