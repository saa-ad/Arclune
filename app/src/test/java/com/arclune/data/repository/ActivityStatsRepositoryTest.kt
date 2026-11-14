package com.arclune.data.repository

import com.arclune.core.util.ActivityPeriodUtils
import com.arclune.data.db.AppUsageSessionDao
import com.arclune.data.db.AppUsageSessionEntity
import com.arclune.data.db.TopArtistStat
import com.arclune.data.db.PlaybackSessionDao
import com.arclune.data.db.PlaybackSessionEntity
import com.arclune.data.db.TopPlaylistStat
import com.arclune.data.db.TopSongStat
import com.arclune.domain.model.ActivityPeriod
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.util.Calendar

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class ActivityStatsRepositoryTest {

    private lateinit var playbackSessionDao: PlaybackSessionDao
    private lateinit var appUsageSessionDao: AppUsageSessionDao
    private lateinit var repository: ActivityStatsRepositoryImpl

    @Before
    fun setUp() {
        playbackSessionDao = Mockito.mock(PlaybackSessionDao::class.java)
        appUsageSessionDao = Mockito.mock(AppUsageSessionDao::class.java)
        repository = ActivityStatsRepositoryImpl(
            playbackSessionDao = playbackSessionDao,
            appUsageSessionDao = appUsageSessionDao,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )
    }

    @Test
    fun periodUtils_calendarBoundaries_areConsistent() {
        val weekRange = ActivityPeriodUtils.calculateDateRange(ActivityPeriod.THIS_WEEK)
        val monthRange = ActivityPeriodUtils.calculateDateRange(ActivityPeriod.THIS_MONTH)
        val yearRange = ActivityPeriodUtils.calculateDateRange(ActivityPeriod.THIS_YEAR)

        assertThat(weekRange.startMs).isLessThan(weekRange.endMs)
        assertThat(monthRange.startMs).isLessThan(monthRange.endMs)
        assertThat(yearRange.startMs).isLessThan(yearRange.endMs)

        // Verify week starts on Monday
        val cal = Calendar.getInstance()
        cal.timeInMillis = weekRange.startMs
        assertThat(cal.get(Calendar.DAY_OF_WEEK)).isEqualTo(Calendar.MONDAY)
        assertThat(cal.get(Calendar.HOUR_OF_DAY)).isEqualTo(0)
        assertThat(cal.get(Calendar.MINUTE)).isEqualTo(0)

        // Verify month starts on day 1
        cal.timeInMillis = monthRange.startMs
        assertThat(cal.get(Calendar.DAY_OF_MONTH)).isEqualTo(1)

        // Verify year starts on Jan 1
        cal.timeInMillis = yearRange.startMs
        assertThat(cal.get(Calendar.DAY_OF_YEAR)).isEqualTo(1)
    }

    @Test
    fun periodUtils_durationFormatter() {
        assertThat(ActivityPeriodUtils.formatDuration(0L)).isEqualTo("0m")
        assertThat(ActivityPeriodUtils.formatDuration(45_000L)).isEqualTo("1m")
        assertThat(ActivityPeriodUtils.formatDuration(150_000L)).isEqualTo("2m")
        assertThat(ActivityPeriodUtils.formatDuration(3_720_000L)).isEqualTo("1h 2m")
        assertThat(ActivityPeriodUtils.formatDuration(7_200_000L)).isEqualTo("2h")
    }

    @Test
    fun observeInsights_separatesListeningTimeAndAppUsage() = runTest {
        whenever(playbackSessionDao.observeTotalListeningTimeMs(any(), any())).thenReturn(flowOf(120_000L))
        whenever(appUsageSessionDao.observeTotalUsageDurationMs(any(), any())).thenReturn(flowOf(300_000L))
        whenever(playbackSessionDao.observeTopSongs(any(), any(), any())).thenReturn(flowOf(emptyList()))
        whenever(playbackSessionDao.observeTopArtists(any(), any(), any())).thenReturn(flowOf(emptyList()))
        whenever(playbackSessionDao.observeTopPlaylists(any(), any(), any())).thenReturn(flowOf(emptyList()))

        val insights = repository.observeInsights(ActivityPeriod.THIS_WEEK).first()

        assertThat(insights.listeningTimeMs).isEqualTo(120_000L)
        assertThat(insights.appUsageTimeMs).isEqualTo(300_000L)
    }

    @Test
    fun observeInsights_mapsPodiumRanksCorrectly() = runTest {
        val songStats = listOf(
            TopSongStat("s1", "Song 1", "Artist A", "Album X", null, 10, 600_000L),
            TopSongStat("s2", "Song 2", "Artist B", "Album Y", null, 5, 300_000L),
            TopSongStat("s3", "Song 3", "Artist C", "Album Z", null, 2, 100_000L)
        )
        val artistStats = listOf(
            TopArtistStat("Artist A", null, 12, 700_000L),
            TopArtistStat("Artist B", null, 6, 350_000L)
        )
        val playlistStats = listOf(
            TopPlaylistStat(1L, "Favorites", null, 8, 500_000L)
        )

        whenever(playbackSessionDao.observeTotalListeningTimeMs(any(), any())).thenReturn(flowOf(1_000_000L))
        whenever(appUsageSessionDao.observeTotalUsageDurationMs(any(), any())).thenReturn(flowOf(1_200_000L))
        whenever(playbackSessionDao.observeTopSongs(any(), any(), any())).thenReturn(flowOf(songStats))
        whenever(playbackSessionDao.observeTopArtists(any(), any(), any())).thenReturn(flowOf(artistStats))
        whenever(playbackSessionDao.observeTopPlaylists(any(), any(), any())).thenReturn(flowOf(playlistStats))

        val insights = repository.observeInsights(ActivityPeriod.THIS_MONTH).first()

        assertThat(insights.topSongs).hasSize(3)
        assertThat(insights.topSongs[0].rank).isEqualTo(1)
        assertThat(insights.topSongs[0].song.title).isEqualTo("Song 1")
        assertThat(insights.topSongs[1].rank).isEqualTo(2)
        assertThat(insights.topSongs[2].rank).isEqualTo(3)

        // Artists has 2 items (partial podium)
        assertThat(insights.topArtists).hasSize(2)
        assertThat(insights.topArtists[0].rank).isEqualTo(1)
        assertThat(insights.topArtists[1].rank).isEqualTo(2)

        // Playlists has 1 item
        assertThat(insights.topPlaylists).hasSize(1)
        assertThat(insights.topPlaylists[0].rank).isEqualTo(1)
        assertThat(insights.topPlaylists[0].playlistName).isEqualTo("Favorites")
    }

    @Test
    fun recordPlaybackSession_delegatesToDao() = runTest {
        val entity = PlaybackSessionEntity(
            songId = "s1",
            title = "Title",
            artist = "Artist",
            album = "Album",
            playedAt = 1000L,
            durationMs = 5000L,
            listenedMs = 4000L,
            isQualifyingPlay = false
        )
        whenever(playbackSessionDao.insert(entity)).thenReturn(42L)

        val id = repository.recordPlaybackSession(entity)
        assertThat(id).isEqualTo(42L)
    }

    @Test
    fun recordAppUsageSession_delegatesToDao() = runTest {
        val entity = AppUsageSessionEntity(
            startTime = 1000L,
            endTime = 5000L,
            durationMs = 4000L
        )
        whenever(appUsageSessionDao.insert(entity)).thenReturn(7L)

        val id = repository.recordAppUsageSession(entity)
        assertThat(id).isEqualTo(7L)
    }
}
