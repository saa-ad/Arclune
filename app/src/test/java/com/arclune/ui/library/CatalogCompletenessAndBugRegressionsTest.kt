package com.arclune.ui.library

import android.app.Application
import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.playback.ProviderPlaybackSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogEnrichmentStatus
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.navigation.Screen
import com.arclune.ui.theme.ReducedMotionPolicy
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogCompletenessAndBugRegressionsTest {

    private val testDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun sortCatalogTracksForAlbum_sortsSingleDiscAndMultiDiscAlbumsStrictly() {
        val tracks = listOf(
            CatalogTrack("itunes", "t3", "Track Three", "Artist", discNumber = 1, trackNumber = 3, availability = TrackAvailability.MetadataOnly),
            CatalogTrack("itunes", "t1", "Track One", "Artist", discNumber = 1, trackNumber = 1, availability = TrackAvailability.MetadataOnly),
            CatalogTrack("itunes", "d2_1", "Disc 2 Track 1", "Artist", discNumber = 2, trackNumber = 1, availability = TrackAvailability.MetadataOnly),
            CatalogTrack("itunes", "t2", "Track Two", "Artist", discNumber = 1, trackNumber = 2, availability = TrackAvailability.MetadataOnly)
        )
        val sortedSingleDisc = CollectionDetailSupport.sortCatalogTracksForAlbum(tracks.filter { it.discNumber == 1 })
        assertThat(sortedSingleDisc.map { it.trackNumber }).containsExactly(1, 2, 3).inOrder()

        val sortedMultiDisc = CollectionDetailSupport.sortCatalogTracksForAlbum(tracks)
        assertThat(sortedMultiDisc.map { "${it.discNumber}-${it.trackNumber}" })
            .containsExactly("1-1", "1-2", "1-3", "2-1").inOrder()
    }

    @Test
    fun rankPopularTracks_prefersPlayableStudioOriginalsAndDeduplicatesTitles() {
        val entries = listOf(
            AlbumDetailTrackEntry(key = "1", title = "Song A (Karaoke Version)", artist = "Artist", trackNumber = 1, discNumber = 1, durationMs = 180_000L, isPlayable = true, isPreviewOnly = true),
            AlbumDetailTrackEntry(key = "2", title = "Song B (Remix)", artist = "Artist", trackNumber = 2, discNumber = 1, durationMs = 200_000L, isPlayable = true, isPreviewOnly = false),
            AlbumDetailTrackEntry(key = "3", title = "Song A", artist = "Artist", trackNumber = 3, discNumber = 1, durationMs = 185_000L, isPlayable = true, isPreviewOnly = false),
            AlbumDetailTrackEntry(key = "4", title = "Song A", artist = "Artist", trackNumber = 4, discNumber = 1, durationMs = 185_000L, isPlayable = true, isPreviewOnly = true)
        )
        val ranked = CollectionDetailSupport.rankPopularTracks(entries, limit = 10)
        // Song A studio original must outrank Karaoke Song A, and duplicates don't crowd the top slots
        assertThat(ranked.first().key).isEqualTo("3")
    }

    @Test
    fun localArtistAndLocalAlbum_enrichFromRemoteCatalogueAndPreserveEditionBoundaries() = runTest {
        val localSong = Song(
            id = MediaId("local_1"),
            title = "Track One",
            artist = "The Midnight",
            album = "Endless Summer",
            durationMs = 210_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("file:///music/track1.mp3"),
            trackNumber = 1
        )
        val musicRepo = Mockito.mock(MusicRepository::class.java)
        Mockito.`when`(musicRepo.getSongs()).thenReturn(flowOf(listOf(localSong)))
        Mockito.`when`(musicRepo.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        Mockito.`when`(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))
        val context = ApplicationProvider.getApplicationContext<Application>()
        val perm = PermissionManager(context)
        val controller = Mockito.mock(PlaybackController::class.java)

        val remoteDeluxe = CatalogAlbum("itunes", "alb_dlx", "Endless Summer (Deluxe)", "The Midnight", trackCount = 14)
        val remoteStandard = CatalogAlbum(
            providerId = "itunes",
            providerAlbumId = "alb_std",
            title = "Endless Summer",
            artist = "The Midnight",
            providerArtistId = "art_mid",
            trackCount = 3,
            tracks = listOf(
                CatalogTrack("itunes", "rt2", "Jason", "The Midnight", "Endless Summer", 250_000L, trackNumber = 2, discNumber = 1, availability = TrackAvailability.PreviewAvailable("https://p2")),
                CatalogTrack("itunes", "rt1", "Track One", "The Midnight", "Endless Summer", 210_000L, trackNumber = 1, discNumber = 1, availability = TrackAvailability.PreviewAvailable("https://p1")),
                CatalogTrack("itunes", "rt3", "Sunset", "The Midnight", "Endless Summer", 270_000L, trackNumber = 3, discNumber = 1, availability = TrackAvailability.PreviewAvailable("https://p3"))
            )
        )
        val fakeCatalogRepo = Mockito.mock(CatalogRepository::class.java)
        Mockito.`when`(fakeCatalogRepo.supportsAlbumDetail(org.mockito.kotlin.any())).thenReturn(true)
        Mockito.`when`(fakeCatalogRepo.supportsArtistDetail(org.mockito.kotlin.any())).thenReturn(true)
        Mockito.`when`(fakeCatalogRepo.searchAlbums(org.mockito.kotlin.any(), org.mockito.kotlin.any(), org.mockito.kotlin.any(), org.mockito.kotlin.anyOrNull()))
            .thenReturn(CatalogBatchResult(items = listOf(remoteDeluxe, remoteStandard)))
        Mockito.`when`(fakeCatalogRepo.getAlbum("itunes", "alb_std"))
            .thenReturn(CatalogResult.Success(remoteStandard))
        Mockito.`when`(fakeCatalogRepo.searchArtists(org.mockito.kotlin.any(), org.mockito.kotlin.any(), org.mockito.kotlin.any(), org.mockito.kotlin.anyOrNull()))
            .thenReturn(CatalogBatchResult(items = listOf(CatalogArtist("itunes", "art_mid", "The Midnight"))))
        Mockito.`when`(fakeCatalogRepo.getArtist("itunes", "art_mid"))
            .thenReturn(
                CatalogResult.Success(
                    CatalogArtistResolution(
                        artist = CatalogArtist(
                            providerId = "itunes",
                            providerArtistId = "art_mid",
                            name = "The Midnight",
                            albums = listOf(remoteStandard, remoteDeluxe),
                            topTracks = remoteStandard.tracks
                        ),
                        albumsStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false),
                        tracksStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false)
                    )
                )
            )

        // 1. Local Album -> fetches complete remote Standard edition tracklist in sorted order (NOT Deluxe, NOT limited to 1 local track)
        val localAlbumId = LocalMusicSource.canonicalAlbumId(localSong).value
        val albumVm = AlbumDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to localAlbumId)),
            getSongsUseCase = GetSongsUseCase(musicRepo),
            permissionManager = perm,
            playSongUseCase = PlaySongUseCase(controller),
            defaultDispatcher = testDispatcher,
            actionDependencies = CollectionDetailSongActionDependencies.Empty,
            catalogRepository = fakeCatalogRepo
        )
        advanceUntilIdle()

        val loadedAlbum = albumVm.uiState.value.contentState as AlbumDetailContentState.Loaded
        assertThat(loadedAlbum.isRemoteCatalog).isTrue()
        assertThat(loadedAlbum.album.title).isEqualTo("Endless Summer")
        assertThat(loadedAlbum.tracks.map { it.title }).containsExactly("Track One", "Jason", "Sunset").inOrder()

        // 2. Local Artist -> populates actual remote discography + all tracks (not just the 1 local song)
        val localArtistId = LocalMusicSource.canonicalArtistId("The Midnight").value
        val artistVm = ArtistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to localArtistId)),
            getSongsUseCase = GetSongsUseCase(musicRepo),
            permissionManager = perm,
            playSongUseCase = PlaySongUseCase(controller),
            defaultDispatcher = testDispatcher,
            actionDependencies = CollectionDetailSongActionDependencies.Empty,
            catalogRepository = fakeCatalogRepo
        )
        advanceUntilIdle()

        val loadedArtist = artistVm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(loadedArtist.isRemoteCatalog).isTrue()
        assertThat(loadedArtist.albums).hasSize(2)
        assertThat(loadedArtist.tracks).hasSize(3)
    }

    @Test
    fun providerPlaybackSource_neverCachesNotPlayableAndRespectsNeteaseFeeOrder() = runTest {
        var calls = 0
        val flakyProvider = object : MusicProvider {
            override val providerId: String = "audius"
            override val providerName: String = "Audius"
            override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrack(trackId: String): Result<ProviderTrack?> {
                calls++
                return if (calls == 1) Result.Error(IOException("transient")) else Result.Success(
                    ProviderTrack(providerId = "audius", providerTrackId = trackId, title = "X", artist = "Y", streamUri = "https://stream/ok.mp3")
                )
            }
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.FullPlayback("https://stream/ok.mp3")
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success("https://stream/ok.mp3")
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success(null as DownloadInfo?)
        }

        val source = ProviderPlaybackSource(listOf(flakyProvider))
        val item = DiscoveryItem(provider = "audius", providerItemId = "a1", title = "X", artist = "Y")
        assertThat(source.getCapability(item)).isEqualTo(PlaybackCapability.NotPlayable)
        // Transient NotPlayable was NOT cached, so retry succeeds
        assertThat(source.getCapability(item)).isEqualTo(PlaybackCapability.FullPlayback("https://stream/ok.mp3"))

        // NetEase fee != 0 with stale streamUri extra MUST NOT bypass fee check
        val restrictedNetease = DiscoveryItem(
            provider = "netease",
            providerItemId = "n1",
            title = "VIP Track",
            artist = "Artist",
            previewUrl = "https://netease/trial.mp3",
            extra = mapOf("fee" to "1", "streamUri" to "https://stale.example/blocked.mp3")
        )
        assertThat(source.getCapability(restrictedNetease)).isEqualTo(PlaybackCapability.PreviewOnly("https://netease/trial.mp3"))
    }

    @Test
    fun artworkAmbienceMotion_dissolvesSmoothlyWhilePreservingGradientFloorAndReducedMotion() {
        val rest = ReducedMotionPolicy.resolveHeroCollapseMotion(0, 0f, 200f, isReducedMotion = false)
        val mid = ReducedMotionPolicy.resolveHeroCollapseMotion(0, 100f, 200f, isReducedMotion = false)
        val end = ReducedMotionPolicy.resolveHeroCollapseMotion(0, 200f, 200f, isReducedMotion = false)

        assertThat(rest.artworkAmbienceAlpha).isGreaterThan(0.5f)
        assertThat(mid.artworkAmbienceAlpha).isLessThan(rest.artworkAmbienceAlpha)
        assertThat(end.artworkAmbienceAlpha).isEqualTo(0f)
        // Normal gradient remains visually appealing instead of disappearing near 0
        assertThat(end.backdropAlpha).isAtLeast(0.58f)

        val reducedRest = ReducedMotionPolicy.resolveHeroCollapseMotion(0, 0f, 200f, isReducedMotion = true)
        val reducedEnd = ReducedMotionPolicy.resolveHeroCollapseMotion(0, 200f, 200f, isReducedMotion = true)
        assertThat(reducedRest.artworkAmbienceAlpha).isGreaterThan(0f)
        assertThat(reducedEnd.artworkAmbienceAlpha).isEqualTo(0f)
        assertThat(reducedEnd.backdropTranslationPx).isEqualTo(0f)
    }
}
