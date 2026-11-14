package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.core.util.ActivityPeriodUtils
import com.arclune.data.db.AppUsageSessionDao
import com.arclune.data.db.AppUsageSessionEntity
import com.arclune.data.db.PlaybackSessionDao
import com.arclune.data.db.PlaybackSessionEntity
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.ListeningInsights
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.TopArtistItem
import com.arclune.domain.model.TopPlaylistItem
import com.arclune.domain.model.TopSongItem
import com.arclune.domain.repository.ActivityStatsRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ActivityStatsRepositoryImpl @Inject constructor(
    private val playbackSessionDao: PlaybackSessionDao,
    private val appUsageSessionDao: AppUsageSessionDao,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO
) : ActivityStatsRepository {

    override fun observeInsights(period: ActivityPeriod): Flow<ListeningInsights> {
        val range = ActivityPeriodUtils.calculateDateRange(period)
        val start = range.startMs
        val end = range.endMs

        val listeningTimeFlow = playbackSessionDao.observeTotalListeningTimeMs(start, end)
        val appUsageTimeFlow = appUsageSessionDao.observeTotalUsageDurationMs(start, end)
        val topSongsFlow = playbackSessionDao.observeTopSongs(start, end, limit = 3)
        val topArtistsFlow = playbackSessionDao.observeTopArtists(start, end, limit = 3)
        val topPlaylistsFlow = playbackSessionDao.observeTopPlaylists(start, end, limit = 3)

        return combine(
            listeningTimeFlow,
            appUsageTimeFlow,
            topSongsFlow,
            topArtistsFlow,
            topPlaylistsFlow
        ) { listeningTime, appUsageTime, topSongs, topArtists, topPlaylists ->
            ListeningInsights(
                listeningTimeMs = listeningTime ?: 0L,
                appUsageTimeMs = appUsageTime ?: 0L,
                topSongs = topSongs.mapIndexed { index, stat ->
                    TopSongItem(
                        rank = index + 1,
                        song = Song(
                            id = MediaId(stat.songId),
                            title = stat.title,
                            artist = stat.artist,
                            album = stat.album,
                            durationMs = if (stat.totalListenedMs > 0) stat.totalListenedMs else 180_000L,
                            source = SongSource.DEVICE,
                            uri = Uri.EMPTY,
                            artworkUri = stat.artworkUri?.let { Uri.parse(it) }
                        ),
                        playCount = stat.playCount,
                        totalListenedMs = stat.totalListenedMs
                    )
                },
                topArtists = topArtists.mapIndexed { index, stat ->
                    TopArtistItem(
                        rank = index + 1,
                        artistName = stat.artist,
                        artworkUri = stat.artworkUri,
                        playCount = stat.playCount,
                        totalListenedMs = stat.totalListenedMs
                    )
                },
                topPlaylists = topPlaylists.mapIndexed { index, stat ->
                    TopPlaylistItem(
                        rank = index + 1,
                        playlistId = stat.playlistId,
                        playlistName = stat.playlistName,
                        coverPath = stat.coverPath,
                        playCount = stat.playCount,
                        totalListenedMs = stat.totalListenedMs
                    )
                }
            )
        }.flowOn(ioDispatcher)
    }

    override suspend fun recordPlaybackSession(session: PlaybackSessionEntity): Long = withContext(ioDispatcher) {
        playbackSessionDao.insert(session)
    }

    override suspend fun recordAppUsageSession(session: AppUsageSessionEntity): Long = withContext(ioDispatcher) {
        appUsageSessionDao.insert(session)
    }
}
