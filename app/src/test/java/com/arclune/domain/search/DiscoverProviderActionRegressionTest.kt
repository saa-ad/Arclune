package com.arclune.domain.search

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.download.ProviderDownloadSource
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
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.SongResolver
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.discover.identityKey
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DiscoverProviderActionRegressionTest {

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

    // ── Part 1: Playback identity preservation & Deduplication ──────────────────

    @Test
    fun deduplicator_preservesInternetArchiveAudio_whenMatchedWithItunes() {
        val archiveItem = DiscoveryItem(
            provider = "internet_archive",
            providerItemId = "archive_song_123",
            title = "Clocks",
            artist = "Coldplay",
            album = "A Rush of Blood to the Head",
            durationMs = 307000L,
            extra = mapOf(
                "streamUri" to "https://archive.org/download/clocks.mp3",
                "capabilities" to "STREAM,DOWNLOAD"
            )
        )

        val itunesItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_song_456",
            title = "Clocks (Official)",
            artist = "Coldplay",
            album = "A Rush of Blood to the Head (Remastered)",
            artworkUrl = "https://is1-ssl.mzstatic.com/image/thumb/clocks.jpg",
            durationMs = 307000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/clocks_preview.m4a"
        )

        val normArchive = resultNormalizer.normalize(archiveItem)
        val normItunes = resultNormalizer.normalize(itunesItem)

        val deduped = deduplicator.deduplicate(listOf(normArchive, normItunes))
        assertThat(deduped).hasSize(1)

        val merged = deduped.first().originalItem

        // Playable identity must be Internet Archive (which carries real audio), NOT metadata-only iTunes
        assertThat(merged.provider).isEqualTo("internet_archive")
        assertThat(merged.providerItemId).isEqualTo("archive_song_123")
        assertThat(merged.extra["streamUri"]).isEqualTo("https://archive.org/download/clocks.mp3")

        // Rich metadata from iTunes must be preserved
        assertThat(merged.artworkUrl).isEqualTo("https://is1-ssl.mzstatic.com/image/thumb/clocks.jpg")
        assertThat(merged.extra["alternateProviders"]).contains("iTunes")
    }

    @Test
    fun deduplicator_preservesJioSaavnAudio_whenMatchedWithItunes() {
        val jiosaavnItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_123",
            title = "Fix You",
            artist = "Coldplay",
            durationMs = 295000L,
            extra = mapOf("streamUri" to "https://aac.saavncdn.com/fixyou.mp4")
        )

        val itunesItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_789",
            title = "Fix You",
            artist = "Coldplay",
            artworkUrl = "https://mzstatic.com/fixyou.jpg",
            durationMs = 295000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/fixyou_preview.m4a"
        )

        val normJs = resultNormalizer.normalize(jiosaavnItem)
        val normItunes = resultNormalizer.normalize(itunesItem)

        val deduped = deduplicator.deduplicate(listOf(normJs, normItunes))
        assertThat(deduped).hasSize(1)

        val merged = deduped.first().originalItem
        assertThat(merged.provider).isEqualTo("jiosaavn")
        assertThat(merged.extra["streamUri"]).isEqualTo("https://aac.saavncdn.com/fixyou.mp4")
        assertThat(merged.artworkUrl).isEqualTo("https://mzstatic.com/fixyou.jpg")
    }

    // ── Part 2: Bookmark Actions across Providers ──────────────────────────────

    @Test
    fun discoverViewModel_marksAppleMusicItemAsSaveable() = runTest(testDispatcher) {
        val appleMusicItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_999",
            title = "Midnight City",
            artist = "M83",
            album = "Hurry Up, We're Dreaming",
            artworkUrl = "https://mzstatic.com/midnight.jpg",
            durationMs = 243000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/midnight_preview.m4a"
        )

        val repo = mock<DiscoveryRepository>()
        whenever(repo.search("Midnight City")).thenReturn(Result.Success(listOf(appleMusicItem)))

        val searchUseCase = SearchDiscoveryUseCase(repo, ranker, testDispatcher)
        val downloadRepo = mock<DownloadRepository>()
        val playbackRepo = mock<PlaybackCapabilityRepository>()
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()
        val providers = emptyList<MusicProvider>()

        val viewModel = DiscoverViewModel(
            searchUseCase,
            GetDownloadCapabilityUseCase(downloadRepo),
            GetPlaybackCapabilityUseCase(playbackRepo),
            EnqueueDownloadUseCase(downloadRepo),
            playbackController,
            savedTrackDataSource,
            providers
        )
        viewModel.uriParser = { Uri.EMPTY }

        viewModel.search("Midnight City")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertThat(state.items).containsExactly(appleMusicItem)
        // Must be saveable!
        assertThat(state.saveableIds).contains(appleMusicItem.identityKey)
        assertThat(viewModel.canSave(appleMusicItem)).isTrue()
    }

    // ── Part 3: Download Capability Resolution ──────────────────────────────────

    @Test
    fun providerDownloadSource_returnsDownloadable_whenImmediateStreamPresent() = runTest {
        val providers = listOf(mock<MusicProvider>())
        val downloadSource = ProviderDownloadSource(providers)

        val deduplicatedAppleMusicItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_888",
            title = "Yellow",
            artist = "Coldplay",
            extra = mapOf(
                "streamUri" to "https://archive.org/download/yellow.mp3",
                "alternateProviders" to "iTunes,internet_archive"
            )
        )

        val capability = downloadSource.getCapability(deduplicatedAppleMusicItem)
        assertThat(capability).isInstanceOf(DownloadCapability.Downloadable::class.java)
        val downloadable = capability as DownloadCapability.Downloadable
        assertThat(downloadable.sourceUrl).isEqualTo("https://archive.org/download/yellow.mp3")
    }

    @Test
    fun providerDownloadSource_returnsNotDownloadable_forStandaloneItunesWithoutStream() = runTest {
        val providers = listOf(mock<MusicProvider>())
        val downloadSource = ProviderDownloadSource(providers)

        val standaloneItunesItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_777",
            title = "Viva La Vida",
            artist = "Coldplay",
            previewUrl = "https://audio-ssl.itunes.apple.com/viva.m4a"
        )

        val capability = downloadSource.getCapability(standaloneItunesItem)
        assertThat(capability).isEqualTo(DownloadCapability.NotDownloadable)
    }

    // ── Part 4: Direct Search and Playback Resolution Regression ────────────────

    @Test
    fun songResolver_resolvesStreamUri_caseInsensitively() = runTest(testDispatcher) {
        val provider = mock<MusicProvider>()
        whenever(provider.providerId).thenReturn("jamendo")
        val track = mock<ProviderTrack>()
        whenever(provider.getTrack("jam_101")).thenReturn(Result.Success(track))
        whenever(provider.getPlaybackCapability(track)).thenReturn(
            PlaybackCapability.FullPlayback("https://jamendo.com/stream/101.mp3")
        )

        val resolver = SongResolver(listOf(provider), testDispatcher)

        // Song has "Jamendo" (capitalized) in providerId
        val song = Song(
            id = MediaId("saved_101"),
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 180000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "Jamendo",
            providerTrackId = "jam_101"
        )

        val resolved = resolver.resolve(song)
        assertThat(resolved.uri.toString()).isEqualTo("https://jamendo.com/stream/101.mp3")
    }

    @Test
    fun songResolver_preservesPreviewUri_forSavedItunesTrackWithoutProvider() = runTest(testDispatcher) {
        val resolver = SongResolver(emptyList(), testDispatcher)

        // Saved iTunes track with preview URL as URI
        val previewUri = Uri.parse("https://audio-ssl.itunes.apple.com/preview.m4a")
        val song = Song(
            id = MediaId("saved_itunes_1"),
            title = "Track",
            artist = "Artist",
            album = "Album",
            durationMs = 30000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = previewUri,
            providerId = "iTunes",
            providerTrackId = "itunes_1"
        )

        val resolved = resolver.resolve(song)
        // Returned as-is with valid preview URI so ExoPlayer plays directly
        assertThat(resolved.uri).isEqualTo(previewUri)
    }

    // ── Part 5: Full Playback & Fallback in DiscoverViewModel ───────────────────

    @Test
    fun discoverViewModel_playFull_delegatesToTogglePreview_whenPreviewOnly() = runTest(testDispatcher) {
        val appleMusicItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "itunes_555",
            title = "Song",
            artist = "Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/song.m4a"
        )

        val repo = mock<DiscoveryRepository>()
        whenever(repo.search("Song")).thenReturn(Result.Success(listOf(appleMusicItem)))

        val searchUseCase = SearchDiscoveryUseCase(repo, ranker, testDispatcher)
        val downloadRepo = mock<DownloadRepository>()
        val playbackRepo = mock<PlaybackCapabilityRepository>()
        whenever(playbackRepo.getPlaybackCapability(appleMusicItem)).thenReturn(
            PlaybackCapability.PreviewOnly("https://audio-ssl.itunes.apple.com/song.m4a")
        )
        val playbackController = mock<PlaybackController>()
        val savedTrackDataSource = mock<SavedProviderTrackDataSource>()

        val viewModel = DiscoverViewModel(
            searchUseCase,
            GetDownloadCapabilityUseCase(downloadRepo),
            GetPlaybackCapabilityUseCase(playbackRepo),
            EnqueueDownloadUseCase(downloadRepo),
            playbackController,
            savedTrackDataSource,
            emptyList()
        )
        viewModel.uriParser = { Uri.EMPTY }

        viewModel.playFull(appleMusicItem)
        advanceUntilIdle()

        // Phase 1: explicit full-track request must never silently downgrade to preview playback
        assertThat(viewModel.uiState.value.previewingId).isNull()
        assertThat(viewModel.uiState.value.playbackErrorMessage).isNotNull()
        verify(playbackController, org.mockito.kotlin.never()).play(any())
    }
}
