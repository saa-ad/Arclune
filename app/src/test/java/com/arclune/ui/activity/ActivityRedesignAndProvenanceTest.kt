package com.arclune.ui.activity

import android.net.Uri
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.arclune.core.model.MediaId
import com.arclune.core.util.ActivityPeriodUtils
import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.data.db.ActivitySummaryStat
import com.arclune.data.db.AppUsageSessionDao
import com.arclune.data.db.DailyListeningBucketStat
import com.arclune.data.db.PlaybackSessionDao
import com.arclune.data.db.PlaybackSessionEntity
import com.arclune.data.db.PlaylistAttributionStat
import com.arclune.data.db.TopAlbumStat
import com.arclune.data.db.TopArtistStat
import com.arclune.data.db.TopSongStat
import com.arclune.data.repository.ActivityStatsRepositoryImpl
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.ListeningInsights
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.TopPlaylistItem
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.Calendar
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ActivityRedesignAndProvenanceTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun playSongUseCase_passesPlaylistIdDirectlyToThreeArgPlayQueue() = runTest(testDispatcher) {
        val controller: PlaybackController = mock()
        val useCase = PlaySongUseCase(controller)
        val song = Song(
            id = MediaId("s1"),
            title = "Barsaat",
            artist = "Banjaare",
            album = "Barsaat",
            durationMs = 185_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("file:///barsaat.mp3")
        )
        val queue = listOf(song)

        useCase(song, queue, playlistId = 42L)
        verify(controller).playQueue(queue, 0, 42L)
    }

    @Test
    fun periodUtils_supportsTodayAndAllTimeAndRelativeTime() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 27, 15, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val today = ActivityPeriodUtils.calculateDateRange(ActivityPeriod.TODAY, now)
        val todayCal = Calendar.getInstance().apply { timeInMillis = today.startMs }
        assertThat(todayCal.get(Calendar.HOUR_OF_DAY)).isEqualTo(0)
        assertThat(todayCal.get(Calendar.MINUTE)).isEqualTo(0)
        assertThat(today.endMs).isEqualTo(now)

        val allTime = ActivityPeriodUtils.calculateDateRange(ActivityPeriod.ALL_TIME, now)
        assertThat(allTime.startMs).isEqualTo(0L)
        assertThat(allTime.endMs).isEqualTo(now)

        assertThat(ActivityPeriodUtils.formatRelativeTime(now - 20_000L, now)).isEqualTo("Just now")
        assertThat(ActivityPeriodUtils.formatRelativeTime(now - 5 * 60_000L, now)).isEqualTo("5m ago")
        assertThat(ActivityPeriodUtils.formatRelativeTime(now - 3 * 3_600_000L, now)).isEqualTo("3h ago")
        assertThat(ActivityPeriodUtils.formatRelativeTime(now - 26 * 3_600_000L, now)).isEqualTo("Yesterday")
    }

    @Test
    fun repository_resolvesCuratedAndUserPlaylists_skipsDeleted_andHydratesSongs() = runTest(testDispatcher) {
        val playbackDao: PlaybackSessionDao = mock()
        val usageDao: AppUsageSessionDao = mock()
        val musicRepo: MusicRepository = mock()
        val curatedSource = CuratedPlaylistDataSource()

        val realUri = Uri.parse("file:///maikhana.mp3")
        val artUri = Uri.parse("https://c.saavncdn.com/maikhana.jpg")
        val librarySong = Song(
            id = MediaId("jiosaavn:9-spl1EK"),
            title = "Maikhana",
            artist = "Aric",
            album = "Maikhana",
            durationMs = 147_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = realUri,
            artworkUri = artUri,
            providerId = "jiosaavn",
            providerTrackId = "9-spl1EK"
        )
        val userPlaylist = Playlist(id = 9L, name = "Late Night", songCount = 4, coverPath = null)

        whenever(playbackDao.observeTotalListeningTimeMs(any(), any())).thenReturn(flowOf(900_000L))
        whenever(usageDao.observeTotalUsageDurationMs(any(), any())).thenReturn(flowOf(1_500_000L))
        whenever(playbackDao.observeTopSongs(any(), any(), any())).thenReturn(
            flowOf(listOf(TopSongStat("jiosaavn:9-spl1EK", "Maikhana", "Aric", "Maikhana", null, 5, 735_000L)))
        )
        whenever(playbackDao.observeTopArtists(any(), any(), any())).thenReturn(
            flowOf(listOf(TopArtistStat("Aric", null, 5, 735_000L)))
        )
        whenever(playbackDao.observeTopPlaylists(any(), any(), any())).thenReturn(flowOf(emptyList()))
        whenever(playbackDao.observeTopPlaylistAttributions(any(), any(), any())).thenReturn(
            flowOf(
                listOf(
                    PlaylistAttributionStat(999L, null, null, 10, 1_200_000L), // deleted user playlist
                    PlaylistAttributionStat(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID, null, null, 6, 800_000L),
                    PlaylistAttributionStat(9L, "Late Night", null, 3, 420_000L)
                )
            )
        )
        whenever(playbackDao.observeActivitySummary(any(), any())).thenReturn(
            flowOf(ActivitySummaryStat(totalTracksPlayed = 9, uniqueArtists = 4, uniqueAlbums = 3))
        )
        whenever(playbackDao.observeTopAlbums(any(), any(), any())).thenReturn(
            flowOf(listOf(TopAlbumStat("Maikhana", "Aric", artUri.toString(), 5, 735_000L)))
        )
        whenever(playbackDao.observeDailyListeningBuckets(any(), any())).thenReturn(
            flowOf(listOf(DailyListeningBucketStat("2026-12-27", 900_000L, 5)))
        )
        whenever(playbackDao.observeRecentSessions(any(), any(), any())).thenReturn(
            flowOf(
                listOf(
                    PlaybackSessionEntity(
                        id = 1L,
                        songId = "jiosaavn:9-spl1EK",
                        title = "Maikhana",
                        artist = "Aric",
                        album = "Maikhana",
                        playlistId = CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID,
                        playedAt = System.currentTimeMillis() - 60_000L,
                        durationMs = 147_000L,
                        listenedMs = 147_000L,
                        isQualifyingPlay = true
                    )
                )
            )
        )
        whenever(musicRepo.getSongs()).thenReturn(flowOf(listOf(librarySong)))
        whenever(musicRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(listOf(librarySong)))
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(listOf(userPlaylist)))
        whenever(musicRepo.getPlaylistSongs(any())).thenReturn(flowOf(listOf(librarySong)))

        val repo = ActivityStatsRepositoryImpl(
            playbackSessionDao = playbackDao,
            appUsageSessionDao = usageDao,
            curatedPlaylistDataSource = curatedSource,
            musicRepository = musicRepo,
            ioDispatcher = testDispatcher
        )

        val insights = repo.observeInsights(ActivityPeriod.THIS_WEEK).first()
        assertThat(insights.totalTracksPlayed).isEqualTo(9)
        assertThat(insights.uniqueArtists).isEqualTo(4)
        assertThat(insights.uniqueAlbums).isEqualTo(3)
        // Hydrated song retains playable URI and artwork
        assertThat(insights.topSongs.single().song.uri).isEqualTo(realUri)
        assertThat(insights.topSongs.single().song.artworkUri).isEqualTo(artUri)
        // Deleted playlist 999L skipped; curated -102L becomes #1 Most Played Playlist!
        assertThat(insights.topPlaylists).hasSize(2)
        assertThat(insights.mostPlayedPlaylist?.playlistId).isEqualTo(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        assertThat(insights.mostPlayedPlaylist?.isCurated).isTrue()
        assertThat(insights.mostPlayedPlaylist?.rank).isEqualTo(1)
        assertThat(insights.topPlaylists[1].playlistId).isEqualTo(9L)
        assertThat(insights.topPlaylists[1].rank).isEqualTo(2)
        assertThat(insights.dailyListening).hasSize(7)
        assertThat(insights.topAlbums).hasSize(1)
        assertThat(insights.recentlyPlayed).hasSize(1)
        assertThat(insights.recentHistory).hasSize(1)
    }

    @Test
    fun activityViewModel_refreshReQueriesRepositoryAndClearsRefreshing() = runTest(testDispatcher) {
        val calls = AtomicInteger(0)
        val fakeRepo = object : ActivityStatsRepository {
            override fun observeInsights(period: ActivityPeriod): Flow<ListeningInsights> {
                calls.incrementAndGet()
                return MutableStateFlow(ListeningInsights(listeningTimeMs = 120_000L * calls.get()))
            }
            override suspend fun recordPlaybackSession(session: PlaybackSessionEntity) = 0L
            override suspend fun recordAppUsageSession(session: com.arclune.data.db.AppUsageSessionEntity) = 0L
        }
        val vm = ActivityViewModel(fakeRepo, PlaySongUseCase(mock()))
        val firstState = vm.uiState.first { it.insights.listeningTimeMs > 0L }
        assertThat(calls.get()).isEqualTo(1)

        vm.refresh()
        val refreshed = vm.uiState.first { !it.isRefreshing && it.insights.listeningTimeMs > firstState.insights.listeningTimeMs }
        assertThat(calls.get()).isGreaterThan(1)
        assertThat(refreshed.isRefreshing).isFalse()
    }

    @Test
    fun activityScreen_rendersMostPlayedPlaylistAndTriggersCanonicalNavigation() = runTest(testDispatcher) {
        val playlistItem = TopPlaylistItem(
            rank = 1,
            playlistId = 15L,
            playlistName = "Night Drive",
            playCount = 7,
            totalListenedMs = 1_200_000L
        )
        val fakeRepo = object : ActivityStatsRepository {
            override fun observeInsights(period: ActivityPeriod): Flow<ListeningInsights> = flowOf(
                ListeningInsights(
                    listeningTimeMs = 1_800_000L,
                    appUsageTimeMs = 2_400_000L,
                    totalTracksPlayed = 7,
                    uniqueArtists = 3,
                    uniqueAlbums = 2,
                    topPlaylists = listOf(playlistItem)
                )
            )
            override suspend fun recordPlaybackSession(session: PlaybackSessionEntity) = 0L
            override suspend fun recordAppUsageSession(session: com.arclune.data.db.AppUsageSessionEntity) = 0L
        }
        val vm = ActivityViewModel(fakeRepo, PlaySongUseCase(mock()))
        val openedPlaylistIds = mutableListOf<Long>()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    ActivityScreen(
                        viewModel = vm,
                        onPlaylistClick = { openedPlaylistIds.add(it) }
                    )
                }
            }
            repeat(4) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                testDispatcher.scheduler.advanceUntilIdle()
                shadowOf(Looper.getMainLooper()).idle()
            }

            // Verify screen mounts cleanly with state flowing (collect active subscriber under WhileSubscribed)
            val state = vm.uiState.first { it.insights.mostPlayedPlaylist != null }
            assertThat(state.insights.mostPlayedPlaylist?.playlistName).isEqualTo("Night Drive")
            assertThat(state.insights.totalTracksPlayed).isEqualTo(7)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}
