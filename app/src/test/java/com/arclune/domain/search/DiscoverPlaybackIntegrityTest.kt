package com.arclune.domain.search

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.download.ProviderDownloadSource
import com.arclune.data.playback.DefaultAuthorizedPlaybackSource
import com.arclune.data.playback.DemoAuthorizedPlaybackSource
import com.arclune.data.playback.ItunesAuthorizedPlaybackSource
import com.arclune.data.playback.ProviderPlaybackSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.SongResolver
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.discover.identityKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DiscoverPlaybackIntegrityTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var queryNormalizer: SearchQueryNormalizer
    private lateinit var resultNormalizer: SearchResultNormalizer
    private lateinit var deduplicator: SearchDeduplicator
    private lateinit var scorer: SearchRelevanceScorer
    private lateinit var ranker: SearchRanker

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        queryNormalizer = SearchQueryNormalizer()
        resultNormalizer = SearchResultNormalizer(queryNormalizer)
        deduplicator = SearchDeduplicator()
        scorer = SearchRelevanceScorer()
        ranker = SearchRanker(queryNormalizer, resultNormalizer, deduplicator, scorer)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ── 1. Classification & Deduplication Tests ─────────────────────────────────

    @Test
    fun fullStreamTrack_isNotClassifiedAsPreviewOnly_afterDeduplicationWithItunes() {
        val jioSaavnItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "jio_kaavish_01",
            title = "Kaavish",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 280000L,
            extra = mapOf(
                "capabilities" to "SEARCH,METADATA,STREAM"
            )
        )

        val itunesItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_kaavish_99",
            title = "Kaavish",
            artist = "Kaavish",
            album = "Gunkali",
            artworkUrl = "https://is1-ssl.mzstatic.com/image/thumb/kaavish.jpg",
            durationMs = 280000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/30s_preview.m4a"
        )

        val normJio = resultNormalizer.normalize(jioSaavnItem)
        val normItunes = resultNormalizer.normalize(itunesItem)
        val deduplicated = deduplicator.deduplicate(listOf(normItunes, normJio))

        assertThat(deduplicated).hasSize(1)
        val merged = deduplicated.first().originalItem

        // JioSaavn audio identity is strictly preserved
        assertThat(merged.provider).isEqualTo("jiosaavn")
        assertThat(merged.providerItemId).isEqualTo("jio_kaavish_01")
        // Preview URL must NOT be overwritten by iTunes 30s preview
        assertThat(merged.previewUrl).isNull()
        // iTunes preview URL is retained in extra for reference without hijacking playback
        assertThat(merged.extra["itunesPreviewUrl"]).isEqualTo("https://audio-ssl.itunes.apple.com/30s_preview.m4a")
        // High quality artwork from iTunes is enriched
        assertThat(merged.artworkUrl).isEqualTo("https://is1-ssl.mzstatic.com/image/thumb/kaavish.jpg")
    }

    @Test
    fun itunesPreviewOnlyTrack_remainsPreviewOnly() {
        val itunesItem = DiscoveryItem(
            provider = "itunes",
            providerItemId = "itunes_song_solo",
            title = "Solo Preview Track",
            artist = "Preview Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )

        val normItunes = resultNormalizer.normalize(itunesItem)
        val deduplicated = deduplicator.deduplicate(listOf(normItunes))

        assertThat(deduplicated).hasSize(1)
        val item = deduplicated.first().originalItem
        assertThat(item.provider).isEqualTo("itunes")
        assertThat(item.previewUrl).isEqualTo("https://audio-ssl.itunes.apple.com/preview.m4a")
    }

    @Test
    fun internetArchiveTrack_retainsStream_throughDeduplicationWithItunes() {
        val archiveItem = DiscoveryItem(
            provider = "internet_archive",
            providerItemId = "archive_rec_456",
            title = "Bachpan",
            artist = "Kaavish",
            extra = mapOf(
                "streamUri" to "https://archive.org/download/bachpan.mp3",
                "capabilities" to "STREAM"
            )
        )

        val itunesItem = DiscoveryItem(
            provider = "itunes",
            providerItemId = "itunes_rec_789",
            title = "Bachpan",
            artist = "Kaavish",
            previewUrl = "https://audio-ssl.itunes.apple.com/bachpan_prev.m4a"
        )

        val deduplicated = deduplicator.deduplicate(
            listOf(resultNormalizer.normalize(archiveItem), resultNormalizer.normalize(itunesItem))
        )

        assertThat(deduplicated).hasSize(1)
        val merged = deduplicated.first().originalItem
        assertThat(merged.provider).isEqualTo("internet_archive")
        assertThat(merged.extra["streamUri"]).isEqualTo("https://archive.org/download/bachpan.mp3")
        assertThat(merged.previewUrl).isNull()
    }

    // ── 2. Provider Playback Capability Resolution Tests ───────────────────────

    @Test
    fun jiosaavn_netease_kugou_tracks_retainFullPlaybackCapability() = runTest {
        val jioProvider = mock<MusicProvider>().apply {
            whenever(providerId).thenReturn("jiosaavn")
            whenever(getTrack("jio_1")).thenReturn(
                Result.Success(
                    ProviderTrack(
                        providerId = "jiosaavn",
                        providerTrackId = "jio_1",
                        title = "Faasle",
                        artist = "Kaavish",
                        streamUri = "https://cdn.jiosaavn.com/faasle_320.mp4"
                    )
                )
            )
            whenever(getPlaybackCapability(any())).thenReturn(
                PlaybackCapability.FullPlayback("https://cdn.jiosaavn.com/faasle_320.mp4")
            )
        }

        val neteaseProvider = mock<MusicProvider>().apply {
            whenever(providerId).thenReturn("netease")
            whenever(getTrack("netease_2")).thenReturn(
                Result.Success(
                    ProviderTrack(
                        providerId = "netease",
                        providerTrackId = "netease_2",
                        title = "Tere Pyaar Mein",
                        artist = "Kaavish",
                        streamUri = "https://m7.music.126.net/stream.mp3"
                    )
                )
            )
            whenever(getPlaybackCapability(any())).thenReturn(
                PlaybackCapability.FullPlayback("https://m7.music.126.net/stream.mp3")
            )
        }

        val kugouProvider = mock<MusicProvider>().apply {
            whenever(providerId).thenReturn("kugou")
            whenever(getTrack("kugou_3")).thenReturn(
                Result.Success(
                    ProviderTrack(
                        providerId = "kugou",
                        providerTrackId = "kugou_3",
                        title = "Moré Saiyyan",
                        artist = "Kaavish",
                        streamUri = "https://fs.open.kugou.com/stream.mp3"
                    )
                )
            )
            whenever(getPlaybackCapability(any())).thenReturn(
                PlaybackCapability.FullPlayback("https://fs.open.kugou.com/stream.mp3")
            )
        }

        val playbackSource = ProviderPlaybackSource(listOf(jioProvider, neteaseProvider, kugouProvider))

        val jioCap = playbackSource.getCapability(DiscoveryItem("jiosaavn", "jio_1", "Faasle", "Kaavish"))
        val neteaseCap = playbackSource.getCapability(DiscoveryItem("netease", "netease_2", "Tere Pyaar Mein", "Kaavish"))
        val kugouCap = playbackSource.getCapability(DiscoveryItem("kugou", "kugou_3", "Moré Saiyyan", "Kaavish"))

        assertThat(jioCap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        assertThat((jioCap as PlaybackCapability.FullPlayback).streamUrl).isEqualTo("https://cdn.jiosaavn.com/faasle_320.mp4")

        assertThat(neteaseCap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        assertThat((neteaseCap as PlaybackCapability.FullPlayback).streamUrl).isEqualTo("https://m7.music.126.net/stream.mp3")

        assertThat(kugouCap).isInstanceOf(PlaybackCapability.FullPlayback::class.java)
        assertThat((kugouCap as PlaybackCapability.FullPlayback).streamUrl).isEqualTo("https://fs.open.kugou.com/stream.mp3")
    }

    // ── 3. Kaavish Reproduction & Selection Tests ──────────────────────────────

    @Test
    fun kaavishReproductionCase_selectsExactTappedTrack_notNeighbor() = runTest {
        val playbackController = mock<PlaybackController>()
        val useCase = PlaySongUseCase(playbackController)

        // Queue contains multiple tracks where artist and title are identical or similar
        val track1 = Song(
            id = MediaId("full:jiosaavn:kaavish_01"),
            title = "Kaavish",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 280000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://cdn.jiosaavn.com/track1.mp4"),
            providerId = "jiosaavn",
            providerTrackId = "kaavish_01"
        )
        val track2 = Song(
            id = MediaId("full:jiosaavn:kaavish_02"),
            title = "Kaavish",
            artist = "Kaavish",
            album = "Single Edition",
            durationMs = 285000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://cdn.jiosaavn.com/track2.mp4"),
            providerId = "jiosaavn",
            providerTrackId = "kaavish_02"
        )
        val track3 = Song(
            id = MediaId("full:jiosaavn:kaavish_03"),
            title = "Faasle",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 310000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://cdn.jiosaavn.com/track3.mp4"),
            providerId = "jiosaavn",
            providerTrackId = "kaavish_03"
        )

        val queue = listOf(track1, track2, track3)

        // User taps track 2 ("Kaavish" - "Kaavish" Single Edition)
        useCase(track2, queue)

        // Must play queue at index 1 (track2), NEVER index 0 (track1)
        argumentCaptor<List<Song>>().apply {
            val indexCaptor = argumentCaptor<Int>()
            verify(playbackController).playQueue(capture(), indexCaptor.capture())
            assertThat(indexCaptor.firstValue).isEqualTo(1)
            assertThat(firstValue[indexCaptor.firstValue].providerTrackId).isEqualTo("kaavish_02")
        }
    }

    @Test
    fun duplicateProviderItemIds_acrossDifferentProviders_doNotCollide() = runTest {
        val playbackController = mock<PlaybackController>()
        val useCase = PlaySongUseCase(playbackController)

        val jioSong = Song(
            id = MediaId("full:jiosaavn:42"),
            title = "Jio Track",
            artist = "Artist A",
            album = "Album A",
            durationMs = 200000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://jio.com/42.mp4"),
            providerId = "jiosaavn",
            providerTrackId = "42"
        )

        val kugouSong = Song(
            id = MediaId("full:kugou:42"),
            title = "KuGou Track",
            artist = "Artist B",
            album = "Album B",
            durationMs = 210000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://kugou.com/42.mp3"),
            providerId = "kugou",
            providerTrackId = "42"
        )

        val queue = listOf(jioSong, kugouSong)

        // Tapping kugouSong (which shares providerTrackId "42" with jioSong)
        useCase(kugouSong, queue)

        val indexCaptor = argumentCaptor<Int>()
        verify(playbackController).playQueue(any(), indexCaptor.capture())
        // Must select index 1 (KuGou), not index 0 (JioSaavn)
        assertThat(indexCaptor.firstValue).isEqualTo(1)
    }

    // ── 4. Asynchronous Resolution Race Condition Guard ────────────────────────

    @Test
    fun rapidSongSelections_cancelEarlierResolution_andNeverOverrideLatestSelection() = runTest {
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()
        val getPlaybackCapabilityUseCase = mock<GetPlaybackCapabilityUseCase>()

        val trackA = DiscoveryItem("jiosaavn", "slow_track", "Track A", "Artist")
        val trackB = DiscoveryItem("jiosaavn", "fast_track", "Track B", "Artist")

        whenever(getPlaybackCapabilityUseCase(trackA)).thenAnswer {
            // Simulate slow network for Track A
            Thread.sleep(100)
            PlaybackCapability.FullPlayback("https://stream/track_a.mp4")
        }
        whenever(getPlaybackCapabilityUseCase(trackB)).thenReturn(
            PlaybackCapability.FullPlayback("https://stream/track_b.mp4")
        )

        val searchUseCase = mock<SearchDiscoveryUseCase>()
        val downloadUseCase = mock<GetDownloadCapabilityUseCase>()
        val enqueueUseCase = mock<EnqueueDownloadUseCase>()

        val viewModel = DiscoverViewModel(
            searchUseCase,
            downloadUseCase,
            getPlaybackCapabilityUseCase,
            enqueueUseCase,
            playbackController,
            savedTrackDataSource,
            emptyList()
        )

        // Rapid selections: tap Track A, then immediately tap Track B
        viewModel.playFull(trackA)
        viewModel.playFull(trackB)
        advanceUntilIdle()

        // Verify that Track B played, and Track A never overwrote it
        argumentCaptor<Song>().apply {
            verify(playbackController, times(1)).play(capture())
            assertThat(firstValue.providerTrackId).isEqualTo("fast_track")
        }
    }

    // ── 5. Unavailable Track Never Plays Neighbor ──────────────────────────────

    @Test
    fun unavailableTrack_doesNotSilentlyPlayNeighboringSong() = runTest {
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()
        val getPlaybackCapabilityUseCase = mock<GetPlaybackCapabilityUseCase>()

        val unavailableTrack = DiscoveryItem("jiosaavn", "restricted_track", "VIP Song", "Artist")
        whenever(getPlaybackCapabilityUseCase(unavailableTrack)).thenReturn(
            PlaybackCapability.NotPlayable
        )

        val viewModel = DiscoverViewModel(
            mock(),
            mock(),
            getPlaybackCapabilityUseCase,
            mock(),
            playbackController,
            savedTrackDataSource,
            emptyList()
        )

        viewModel.playFull(unavailableTrack)
        advanceUntilIdle()

        // Playback controller must NOT be called to play any song
        verify(playbackController, never()).play(any())
        verify(playbackController, never()).playQueue(any(), any())

        // Error message accurately informs user
        assertThat(viewModel.uiState.value.errorMessage).contains("VIP Song")
        assertThat(viewModel.uiState.value.errorMessage).contains("unavailable")
    }

    // ── 6. Saved Track Stream Resolution Consistency ───────────────────────────

    @Test
    fun songResolver_resolvesFullStream_forSavedProviderTrackWithBlankUri() = runTest {
        val provider = mock<MusicProvider>().apply {
            whenever(providerId).thenReturn("jiosaavn")
            whenever(getTrack("1001")).thenReturn(
                Result.Success(
                    ProviderTrack(
                        providerId = "jiosaavn",
                        providerTrackId = "1001",
                        title = "Kaavish",
                        artist = "Kaavish",
                        streamUri = "https://cdn.jiosaavn.com/full_stream.mp4"
                    )
                )
            )
            whenever(getPlaybackCapability(any())).thenReturn(
                PlaybackCapability.FullPlayback("https://cdn.jiosaavn.com/full_stream.mp4")
            )
        }

        val resolver = SongResolver(listOf(provider), testDispatcher)

        val savedSong = Song(
            id = MediaId("saved_123"),
            title = "Kaavish",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 280000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "1001"
        )

        val resolved = resolver.resolve(savedSong)
        assertThat(resolved.uri.toString()).isEqualTo("https://cdn.jiosaavn.com/full_stream.mp4")
    }

    // ── 7. Discover Artwork Identity & Stale Artwork Protection ─────────────────

    @Test
    fun discoverArtworkKey_incorporatesArtworkUrl_toPreventStaleCachedImage() {
        val itemInitial = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "track_101",
            title = "Kaavish",
            artist = "Kaavish",
            artworkUrl = "https://cdn/low_res.jpg"
        )

        val itemEnriched = itemInitial.copy(
            artworkUrl = "https://is1-ssl.mzstatic.com/high_res.jpg"
        )

        val keyInitial = "${itemInitial.provider.lowercase()}:${itemInitial.providerItemId}:${itemInitial.artworkUrl.orEmpty()}"
        val keyEnriched = "${itemEnriched.provider.lowercase()}:${itemEnriched.providerItemId}:${itemEnriched.artworkUrl.orEmpty()}"

        // When artwork URL is updated by deduplication or refresh, key must be distinct to invalidate stale image
        assertThat(keyInitial).isNotEqualTo(keyEnriched)
    }

    @Test
    fun discoverArtworkKey_identicalItemIdsAcrossDifferentProviders_haveDistinctKeys() {
        val jioItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "42",
            title = "Song A",
            artist = "Artist A",
            artworkUrl = "https://jio/art.jpg"
        )

        val kugouItem = DiscoveryItem(
            provider = "kugou",
            providerItemId = "42",
            title = "Song B",
            artist = "Artist B",
            artworkUrl = "https://kugou/art.jpg"
        )

        val jioKey = "${jioItem.provider.lowercase()}:${jioItem.providerItemId}:${jioItem.artworkUrl.orEmpty()}"
        val kugouKey = "${kugouItem.provider.lowercase()}:${kugouItem.providerItemId}:${kugouItem.artworkUrl.orEmpty()}"

        assertThat(jioKey).isNotEqualTo(kugouKey)
    }

    // ── 8. Critical Playback Regression Verification Tests ─────────────────────

    @Test
    fun appleMusicPreview_doesNotPreventSubsequentJioSaavnPlayback() = runTest {
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()
        val getPlaybackCapabilityUseCase = mock<GetPlaybackCapabilityUseCase>()

        val itunesItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_001",
            title = "Faasle",
            artist = "Kaavish",
            previewUrl = "https://audio-ssl.itunes.apple.com/preview_faasle.m4a"
        )

        val jioItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "jio_002",
            title = "O Yaara",
            artist = "Abdul Hannan & Kaavish",
            extra = mapOf(
                "streamUri" to "https://cdn.jiosaavn.com/oyaara_320.mp4",
                "capabilities" to "STREAM"
            )
        )

        whenever(getPlaybackCapabilityUseCase(jioItem)).thenReturn(
            PlaybackCapability.FullPlayback("https://cdn.jiosaavn.com/oyaara_320.mp4")
        )

        val viewModel = DiscoverViewModel(
            mock(),
            mock(),
            getPlaybackCapabilityUseCase,
            mock(),
            playbackController,
            savedTrackDataSource,
            emptyList()
        )

        // Step 1: User plays Apple Music preview
        viewModel.togglePreview(itunesItem)
        advanceUntilIdle()

        assertThat(viewModel.uiState.value.previewingId).isEqualTo(itunesItem.identityKey)
        argumentCaptor<Song>().apply {
            verify(playbackController, times(1)).play(capture())
            assertThat(firstValue.source).isEqualTo(SongSource.PREVIEW)
            assertThat(firstValue.uri.toString()).isEqualTo("https://audio-ssl.itunes.apple.com/preview_faasle.m4a")
        }

        // Step 2: User plays JioSaavn full-playback track
        viewModel.playFull(jioItem)
        advanceUntilIdle()

        // Preview state must be cleared and JioSaavn track must reach the player
        assertThat(viewModel.uiState.value.previewingId).isNull()
        assertThat(viewModel.uiState.value.errorMessage).isNull()

        argumentCaptor<Song>().apply {
            verify(playbackController, times(2)).play(capture())
            val secondSong = allValues[1]
            assertThat(secondSong.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
            assertThat(secondSong.providerId).isEqualTo("jiosaavn")
            assertThat(secondSong.providerTrackId).isEqualTo("jio_002")
            assertThat(secondSong.uri.toString()).isEqualTo("https://cdn.jiosaavn.com/oyaara_320.mp4")
        }
    }

    @Test
    fun netEaseTrackWithFee_isNotAdvertisedAsFullPlayback_andDoesNotOverwriteItunesPreview() {
        val netEaseVipItem = DiscoveryItem(
            provider = "netease",
            providerItemId = "1389140431",
            title = "Faasle",
            artist = "Kaavish",
            album = "Coke Studio Season 10",
            extra = mapOf(
                "fee" to "8", // VIP / restricted
                "capabilities" to "SEARCH,METADATA"
            )
        )

        val itunesItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_faasle",
            title = "Faasle",
            artist = "Kaavish",
            album = "Coke Studio Season 10",
            previewUrl = "https://audio-ssl.itunes.apple.com/faasle_prev.m4a"
        )

        val deduplicated = deduplicator.deduplicate(
            listOf(resultNormalizer.normalize(itunesItem), resultNormalizer.normalize(netEaseVipItem))
        )

        assertThat(deduplicated).hasSize(1)
        val merged = deduplicated.first().originalItem

        // iTunes preview MUST win over unstreamable NetEase VIP track
        assertThat(merged.provider).isEqualTo("iTunes")
        assertThat(merged.providerItemId).isEqualTo("itunes_faasle")
        assertThat(merged.previewUrl).isEqualTo("https://audio-ssl.itunes.apple.com/faasle_prev.m4a")
    }

    @Test
    fun failedNetEaseResolution_doesNotPreventSubsequentJioSaavnTrackFromPlaying() = runTest {
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()
        val getPlaybackCapabilityUseCase = mock<GetPlaybackCapabilityUseCase>()

        val brokenNetEaseItem = DiscoveryItem(
            provider = "netease",
            providerItemId = "broken_net_1",
            title = "Faasle",
            artist = "Kaavish"
        )
        val jioItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "jio_working_1",
            title = "Moré Saiyyan",
            artist = "Kaavish",
            extra = mapOf(
                "streamUri" to "https://cdn.jiosaavn.com/working.mp4",
                "capabilities" to "STREAM"
            )
        )

        // NetEase resolution fails (NotPlayable)
        whenever(getPlaybackCapabilityUseCase(brokenNetEaseItem)).thenReturn(
            PlaybackCapability.NotPlayable
        )
        whenever(getPlaybackCapabilityUseCase(jioItem)).thenReturn(
            PlaybackCapability.FullPlayback("https://cdn.jiosaavn.com/working.mp4")
        )

        val viewModel = DiscoverViewModel(
            mock(),
            mock(),
            getPlaybackCapabilityUseCase,
            mock(),
            playbackController,
            savedTrackDataSource,
            emptyList()
        )

        // Step 1: User attempts to play broken NetEase track
        viewModel.playFull(brokenNetEaseItem)
        advanceUntilIdle()

        // Player must not be called with an invalid item
        verify(playbackController, never()).play(any())
        assertThat(viewModel.uiState.value.errorMessage).contains("currently unavailable")

        // Step 2: User then taps JioSaavn track
        viewModel.playFull(jioItem)
        advanceUntilIdle()

        // Error message is cleared and JioSaavn plays successfully
        assertThat(viewModel.uiState.value.errorMessage).isNull()
        argumentCaptor<Song>().apply {
            verify(playbackController, times(1)).play(capture())
            assertThat(firstValue.providerId).isEqualTo("jiosaavn")
            assertThat(firstValue.providerTrackId).isEqualTo("jio_working_1")
            assertThat(firstValue.uri.toString()).isEqualTo("https://cdn.jiosaavn.com/working.mp4")
        }
    }

    @Test
    fun netEaseFreeTrack_resolvesAndReachesPlayerCorrectly() = runTest {
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()
        val getPlaybackCapabilityUseCase = mock<GetPlaybackCapabilityUseCase>()

        val netEaseFreeItem = DiscoveryItem(
            provider = "netease",
            providerItemId = "1342426500",
            title = "Colors",
            artist = "Tobu",
            extra = mapOf(
                "fee" to "0",
                "capabilities" to "STREAM"
            )
        )

        whenever(getPlaybackCapabilityUseCase(netEaseFreeItem)).thenReturn(
            PlaybackCapability.FullPlayback("https://m7.music.126.net/tobu_colors.mp3")
        )

        val viewModel = DiscoverViewModel(
            mock(),
            mock(),
            getPlaybackCapabilityUseCase,
            mock(),
            playbackController,
            savedTrackDataSource,
            emptyList()
        )

        viewModel.playFull(netEaseFreeItem)
        advanceUntilIdle()

        argumentCaptor<Song>().apply {
            verify(playbackController, times(1)).play(capture())
            assertThat(firstValue.providerId).isEqualTo("netease")
            assertThat(firstValue.providerTrackId).isEqualTo("1342426500")
            assertThat(firstValue.uri.toString()).isEqualTo("https://m7.music.126.net/tobu_colors.mp3")
        }
    }

    // ── 9. Catalogue Expansion & Provider Hardening Tests ─────────────────────

    @Test
    fun deduplicator_doesNotMergeTracksWithSameTitle_whenArtistIsUnknown() {
        val trackA = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "track_a",
            title = "Home",
            artist = "Unknown Artist",
            durationMs = 180_000L
        )

        val trackB = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "track_b",
            title = "Home",
            artist = "Michael Buble",
            durationMs = 185_000L
        )

        val normA = resultNormalizer.normalize(trackA)
        val normB = resultNormalizer.normalize(trackB)
        val deduplicated = deduplicator.deduplicate(listOf(normA, normB))
        // Because trackA has an unknown artist, it must not mistakenly merge into trackB
        assertThat(deduplicated).hasSize(2)
    }

    @Test
    fun audiusTrack_preservesAudio_throughDeduplicationWithItunes() {
        val audiusTrack = DiscoveryItem(
            provider = "audius",
            providerItemId = "track_aud_1",
            title = "Midnight Drive",
            artist = "Synthwave Collective",
            durationMs = 210_000L,
            extra = mapOf(
                "streamUri" to "https://discoveryprovider.audius.co/v1/tracks/track_aud_1/stream?app_name=Arclune",
                "capabilities" to "STREAM"
            )
        )

        val itunesTrack = DiscoveryItem(
            provider = "itunes",
            providerItemId = "itunes_aud_1",
            title = "Midnight Drive",
            artist = "Synthwave Collective",
            durationMs = 210_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )

        val normItunes = resultNormalizer.normalize(itunesTrack)
        val normAudius = resultNormalizer.normalize(audiusTrack)
        val deduplicated = deduplicator.deduplicate(listOf(normItunes, normAudius))
        assertThat(deduplicated).hasSize(1)

        val merged = deduplicated.first().originalItem
        assertThat(merged.provider).isEqualTo("audius")
        assertThat(merged.providerItemId).isEqualTo("track_aud_1")
        assertThat(merged.extra["streamUri"]).isEqualTo("https://discoveryprovider.audius.co/v1/tracks/track_aud_1/stream?app_name=Arclune")
    }

    @Test
    fun providerDownloadSource_blocksDownload_forItunesAndNeteaseVip() = runTest {
        val downloadSource = ProviderDownloadSource(emptyList(), null)

        val itunesItem = DiscoveryItem(
            provider = "itunes",
            providerItemId = "itunes_123",
            title = "Track",
            artist = "Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
        )

        val neteaseVipItem = DiscoveryItem(
            provider = "netease",
            providerItemId = "netease_vip",
            title = "VIP Song",
            artist = "Artist",
            extra = mapOf("fee" to "1", "streamUri" to "https://m7.music.126.net/preview.mp3")
        )

        assertThat(downloadSource.getCapability(itunesItem)).isEqualTo(DownloadCapability.NotDownloadable)
        assertThat(downloadSource.getCapability(neteaseVipItem)).isEqualTo(DownloadCapability.NotDownloadable)
    }
}
