package com.arclune.stabilization

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.discovery.CompositeDiscoveryDataSource
import com.arclune.data.discovery.archiveorg.AbstractArchiveOrgMusicProvider
import com.arclune.data.discovery.archiveorg.ArchiveOrgApiService
import com.arclune.data.discovery.archiveorg.ArchiveOrgFile
import com.arclune.data.discovery.archiveorg.ArchiveOrgMetadataResponse
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.lyrics.LyricsCandidate
import com.arclune.data.lyrics.LyricsCandidateFormat
import com.arclune.data.lyrics.LyricsCandidateResolver
import com.arclune.data.lyrics.LyricsProvider
import com.arclune.data.lyrics.LyricsTrackMetadata
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.resolution.PlaybackResolutionCoordinator
import com.arclune.ui.library.CollectionDetailSupport
import com.arclune.ui.navigation.Screen
import com.arclune.ui.player.PlayerSheetState
import com.arclune.ui.player.PlayerSheetValue
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PerformanceAndStabilizationRegressionTest {

    // 1. ArchiveOrg does not permanently cache errors, caches successes, and rethrows CancellationException
    @Test
    fun archiveOrg_doesNotCacheErrors_andPropagatesCancellation() = runTest {
        val api = Mockito.mock(ArchiveOrgApiService::class.java)
        val calls = AtomicInteger(0)
        whenever(api.getMetadata("track_1")).thenAnswer {
            if (calls.incrementAndGet() == 1) {
                throw IOException("transient failure")
            }
            ArchiveOrgMetadataResponse(
                metadata = null,
                files = listOf(ArchiveOrgFile(name = "song.mp3", format = "VBR MP3", length = "180"))
            )
        }
        val provider = object : AbstractArchiveOrgMusicProvider(api, "internet_archive", "Internet Archive", null) {}

        val first = provider.getTrack("track_1")
        assertThat(first).isInstanceOf(Result.Error::class.java)

        val second = provider.getTrack("track_1")
        assertThat(second).isInstanceOf(Result.Success::class.java)

        val third = provider.getTrack("track_1")
        assertThat(third).isInstanceOf(Result.Success::class.java)
        assertThat(calls.get()).isEqualTo(2) // retried after error, cached after success

        whenever(api.getMetadata("track_cancel")).thenAnswer { throw CancellationException("cancelled") }
        var cancelled = false
        try {
            provider.getTrack("track_cancel")
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertThat(cancelled).isTrue()
    }

    // 2. CompositeDiscoveryDataSource caches partial successes and coalesces concurrent identical queries
    @Test
    fun compositeDiscovery_cachesPartialResults_andCoalescesConcurrentSearches() = runTest {
        val itunes = Mockito.mock(ItunesDiscoveryDataSource::class.java)
        whenever(itunes.search(any(), any())).thenReturn(emptyList())

        val okCalls = AtomicInteger(0)
        val okProvider = object : MusicProvider {
            override val providerId = "jiosaavn"
            override val providerName = "JioSaavn"
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
                okCalls.incrementAndGet()
                delay(30)
                return Result.Success(listOf(ProviderTrack("jiosaavn", "js1", "Echo", "Artist")))
            }
            override suspend fun getTrack(providerTrackId: String) = Result.Success(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success(null)
        }
        val failingProvider = object : MusicProvider {
            override val providerId = "audius"
            override val providerName = "Audius"
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
                Result.Error(IOException("upstream down"))
            override suspend fun getTrack(providerTrackId: String) = Result.Success(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success(null)
        }

        val composite = CompositeDiscoveryDataSource(itunes, listOf(okProvider, failingProvider))

        val concurrent = listOf(
            async { composite.search("echo", 10) },
            async { composite.search("echo", 10) }
        ).awaitAll()

        assertThat(concurrent[0]).hasSize(1)
        assertThat(concurrent[1]).hasSize(1)
        assertThat(okCalls.get()).isEqualTo(1)

        // Third immediate call hits the short-TTL partial cache
        val cached = composite.search("echo", 10)
        assertThat(cached).hasSize(1)
        assertThat(okCalls.get()).isEqualTo(1)
    }

    // 3. LyricsCandidateResolver skips retries once another provider has returned synced lyrics
    @Test
    fun lyricsResolver_skipsRetries_afterSyncedWinnerArrives() = runTest {
        val syncedProvider = object : LyricsProvider {
            override val id = "fast_synced"
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> =
                listOf(
                    LyricsCandidate(
                        providerId = id,
                        title = metadata.title,
                        artist = metadata.artist,
                        durationMs = metadata.durationMs,
                        rawLyrics = "[00:01.00] hello",
                        format = LyricsCandidateFormat.SYNCED_LINE
                    )
                )
        }
        val failingAttempts = AtomicInteger(0)
        val slowFailingProvider = object : LyricsProvider {
            override val id = "slow_fail"
            override suspend fun search(metadata: LyricsTrackMetadata): List<LyricsCandidate> {
                failingAttempts.incrementAndGet()
                delay(50)
                throw IOException("timeout")
            }
        }

        val resolver = LyricsCandidateResolver(listOf(syncedProvider, slowFailingProvider), perProviderTimeoutMs = 1_000L)
        val result = resolver.discoverParallel(
            LyricsTrackMetadata(
                title = "Song",
                normalizedTitle = "song",
                artist = "Artist",
                normalizedArtist = "artist",
                durationMs = 180_000L
            )
        )

        assertThat(result).hasSize(1)
        assertThat(failingAttempts.get()).isEqualTo(1)
    }

    // 4 & 5. Route encoding preserves literal '+' and avoids double decoding
    @Test
    fun routeEncodingAndDecode_preserveLiteralPlusAndSpaces() {
        val queryRoute = Screen.Discover.routeFor("A+B Live")
        assertThat(queryRoute).isEqualTo("discover?query=A%2BB%20Live")

        val albumRoute = Screen.AlbumDetail.routeFor("alb+1/2")
        assertThat(albumRoute).isEqualTo("album_detail/alb%2B1%2F2")

        assertThat(CollectionDetailSupport.decodeRouteArg("A+B Live")).isEqualTo("A+B Live")
        assertThat(CollectionDetailSupport.decodeRouteArg("alb%2B1%2F2")).isEqualTo("alb+1/2")
        assertThat(CollectionDetailSupport.decodeRouteArg("plain_id")).isEqualTo("plain_id")
    }

    // 6. CollectionDetailSupport cancels obsolete async resolution on rapid track switching
    @Test
    fun collectionDetailSupport_cancelsPreviousPlayResolution_onRapidSwitch() = runTest {
        val played = mutableListOf<String>()
        val controller = object : PlaybackController {
            override val playbackState: StateFlow<com.arclune.domain.model.PlaybackState> =
                MutableStateFlow(com.arclune.domain.model.PlaybackState())
            override suspend fun play(song: Song) { played.add(song.id.value) }
            override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
                played.add(songs[startIndex].id.value)
            }
            override fun pause() {}
            override fun resume() {}
            override fun seekTo(positionMs: Long) {}
            override fun skipNext() {}
            override fun skipPrevious() {}
            override fun toggleShuffle() {}
            override fun cycleRepeatMode() {}
        }
        val useCase = PlaySongUseCase(controller)
        val slowYtm = Song(
            id = MediaId("ytm:slow"),
            title = "Slow",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "ytm",
            providerTrackId = "slow"
        )
        val fastLocal = Song(
            id = MediaId("local:fast"),
            title = "Fast",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("file:///tmp/fast.mp3")
        )
        val coordinator = Mockito.mock(PlaybackResolutionCoordinator::class.java)
        whenever(coordinator.resolveForPlayback(any(), any())).thenAnswer {
            Thread.sleep(10)
            com.arclune.domain.playback.PlaybackResolutionOutcome.NotFound(providersChecked = 1)
        }

        CollectionDetailSupport.launchCollectionSongPlay(this, useCase, slowYtm, listOf(slowYtm), coordinator)
        CollectionDetailSupport.launchCollectionSongPlay(this, useCase, fastLocal, listOf(fastLocal), coordinator)
        advanceUntilIdle()

        assertThat(played).containsExactly("local:fast")
    }

    // 7. PlayerSheetState keeps targetValue/initialized when isReducedMotion changes
    @Test
    fun playerSheetState_preservesExpansion_whenReducedMotionToggles() = runTest {
        val state = PlayerSheetState(coroutineScope = this, initialExpanded = true, isReducedMotion = false)
        state.isReducedMotion = true
        assertThat(state.targetValue).isEqualTo(PlayerSheetValue.EXPANDED)
        assertThat(state.isReducedMotion).isTrue()
    }

    // 8. DownloadedMediaDataSource observes narrow observeCompleted() query instead of observeAll()
    @Test
    fun downloadedMediaDataSource_usesObserveCompletedQuery() = runTest {
        val dao = Mockito.mock(DownloadDao::class.java)
        whenever(dao.observeCompleted()).thenReturn(flowOf(emptyList()))
        val ds = DownloadedMediaDataSource(dao, StandardTestDispatcher(testScheduler))

        val emitted = ds.observeDownloadedSongs().first()
        assertThat(emitted).isEmpty()
        verify(dao).observeCompleted()
        verify(dao, never()).observeAll()
    }

    // 9. Screen.bottomNavRoutes is cached and matches bottomNavItems
    @Test
    fun screenBottomNavRoutes_containsFourPrimaryDestinations() {
        assertThat(Screen.bottomNavRoutes).containsExactly("home", "discover", "library", "activity")
        assertThat(Screen.bottomNavItems.map { it.route }).containsExactlyElementsIn(Screen.bottomNavRoutes).inOrder()
    }
}
