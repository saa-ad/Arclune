package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.core.util.ActivityPeriodUtils
import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.data.db.ActivitySummaryStat
import com.arclune.data.db.AppUsageSessionDao
import com.arclune.data.db.AppUsageSessionEntity
import com.arclune.data.db.DailyListeningBucketStat
import com.arclune.data.db.PlaybackSessionDao
import com.arclune.data.db.PlaybackSessionEntity
import com.arclune.data.db.PlaylistAttributionStat
import com.arclune.data.db.TopAlbumStat
import com.arclune.data.db.TopArtistStat
import com.arclune.data.db.TopPlaylistStat
import com.arclune.data.db.TopSongStat
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.DailyListeningPoint
import com.arclune.domain.model.ListeningHistoryEntry
import com.arclune.domain.model.ListeningInsights
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.TopAlbumItem
import com.arclune.domain.model.TopArtistItem
import com.arclune.domain.model.TopPlaylistItem
import com.arclune.domain.model.TopSongItem
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ActivityStatsRepositoryImpl private constructor(
    private val playbackSessionDao: PlaybackSessionDao,
    private val appUsageSessionDao: AppUsageSessionDao,
    private val curatedPlaylistDataSource: CuratedPlaylistDataSource,
    private val musicRepository: MusicRepository?,
    private val ioDispatcher: CoroutineDispatcher,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : ActivityStatsRepository {

    @Inject
    constructor(
        playbackSessionDao: PlaybackSessionDao,
        appUsageSessionDao: AppUsageSessionDao,
        curatedPlaylistDataSource: CuratedPlaylistDataSource,
        musicRepository: MusicRepository,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        playbackSessionDao = playbackSessionDao,
        appUsageSessionDao = appUsageSessionDao,
        curatedPlaylistDataSource = curatedPlaylistDataSource,
        musicRepository = musicRepository,
        ioDispatcher = ioDispatcher,
        marker = Unit
    )

    // Backward-compatible constructor for existing unit tests.
    constructor(
        playbackSessionDao: PlaybackSessionDao,
        appUsageSessionDao: AppUsageSessionDao,
        ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    ) : this(
        playbackSessionDao = playbackSessionDao,
        appUsageSessionDao = appUsageSessionDao,
        curatedPlaylistDataSource = CuratedPlaylistDataSource.empty(),
        musicRepository = null,
        ioDispatcher = ioDispatcher,
        marker = Unit
    )

    private data class CoreStatsSnapshot(
        val listeningTimeMs: Long,
        val appUsageTimeMs: Long,
        val topSongs: List<TopSongStat>,
        val topArtists: List<TopArtistStat>,
        val playlistAttributions: List<PlaylistAttributionStat>
    )

    private data class ExtendedStatsSnapshot(
        val summary: ActivitySummaryStat,
        val topAlbums: List<TopAlbumStat>,
        val dailyBuckets: List<DailyListeningBucketStat>,
        val recentSessions: List<PlaybackSessionEntity>
    )

    private data class LibrarySnapshot(
        val songs: List<Song>,
        val recentlyPlayed: List<Song>,
        val playlists: List<Playlist>
    )

    override fun observeInsights(period: ActivityPeriod): Flow<ListeningInsights> {
        val range = ActivityPeriodUtils.calculateDateRange(period)
        val start = range.startMs
        val end = range.endMs

        val listeningTimeFlow: Flow<Long?> = safeFlow(
            playbackSessionDao.observeTotalListeningTimeMs(start, end),
            null
        )
        val appUsageTimeFlow: Flow<Long?> = safeFlow(
            appUsageSessionDao.observeTotalUsageDurationMs(start, end),
            null
        )
        val topSongsFlow: Flow<List<TopSongStat>> = safeFlow(
            playbackSessionDao.observeTopSongs(start, end, limit = TOP_ITEMS_LIMIT),
            emptyList()
        )
        val topArtistsFlow: Flow<List<TopArtistStat>> = safeFlow(
            playbackSessionDao.observeTopArtists(start, end, limit = TOP_ITEMS_LIMIT),
            emptyList()
        )
        // Prefer LEFT JOIN attribution query (includes curated playlists -101/-102);
        // fall back cleanly to inner-join observeTopPlaylists when mocked in legacy unit tests.
        val legacyTopPlaylistsFlow: Flow<List<TopPlaylistStat>> = safeFlow(
            playbackSessionDao.observeTopPlaylists(start, end, limit = TOP_ITEMS_LIMIT),
            emptyList()
        )
        val rawAttributionFlow: Flow<List<PlaylistAttributionStat>>? =
            playbackSessionDao.observeTopPlaylistAttributions(
                start,
                end,
                limit = TOP_ITEMS_LIMIT
            )
        val topPlaylistsFlow: Flow<List<PlaylistAttributionStat>> = if (rawAttributionFlow != null) {
            rawAttributionFlow.catch { emit(emptyList()) }
        } else {
            legacyTopPlaylistsFlow.combine(flowOf(Unit)) { list, _ ->
                list.map {
                    PlaylistAttributionStat(
                        playlistId = it.playlistId,
                        playlistName = it.playlistName,
                        coverPath = it.coverPath,
                        playCount = it.playCount,
                        totalListenedMs = it.totalListenedMs
                    )
                }
            }
        }

        val summaryFlow: Flow<ActivitySummaryStat?> = safeFlow(
            playbackSessionDao.observeActivitySummary(start, end),
            null
        )
        val topAlbumsFlow: Flow<List<TopAlbumStat>> = safeFlow(
            playbackSessionDao.observeTopAlbums(start, end, limit = TOP_ALBUMS_LIMIT),
            emptyList()
        )
        val dailyBucketsFlow: Flow<List<DailyListeningBucketStat>> = safeFlow(
            playbackSessionDao.observeDailyListeningBuckets(start, end),
            emptyList()
        )
        val recentSessionsFlow: Flow<List<PlaybackSessionEntity>> = safeFlow(
            playbackSessionDao.observeRecentSessions(start, end, limit = RECENT_SESSIONS_LIMIT),
            emptyList()
        )

        val coreFlow = combine(
            listeningTimeFlow,
            appUsageTimeFlow,
            topSongsFlow,
            topArtistsFlow,
            topPlaylistsFlow
        ) { listeningTime, appUsageTime, topSongs, topArtists, playlistAttributions ->
            CoreStatsSnapshot(
                listeningTimeMs = listeningTime ?: 0L,
                appUsageTimeMs = appUsageTime ?: 0L,
                topSongs = topSongs,
                topArtists = topArtists,
                playlistAttributions = playlistAttributions
            )
        }

        val extendedFlow = combine(
            summaryFlow,
            topAlbumsFlow,
            dailyBucketsFlow,
            recentSessionsFlow
        ) { summary, topAlbums, dailyBuckets, recentSessions ->
            ExtendedStatsSnapshot(
                summary = summary ?: ActivitySummaryStat(),
                topAlbums = topAlbums,
                dailyBuckets = dailyBuckets,
                recentSessions = recentSessions
            )
        }

        val repo = musicRepository
        val libraryFlow = if (repo != null) {
            combine(
                safeFlow(repo.getSongs(), emptyList()),
                safeFlow(repo.getRecentlyPlayedSongs(), emptyList()),
                safeFlow(repo.getPlaylists(), emptyList())
            ) { songs, recent, playlists ->
                LibrarySnapshot(songs = songs, recentlyPlayed = recent, playlists = playlists)
            }
        } else {
            flowOf(LibrarySnapshot(emptyList(), emptyList(), emptyList()))
        }

        return combine(coreFlow, extendedFlow, libraryFlow) { core, extended, library ->
            val songsById = library.songs.associateBy { it.id.value }
            val playlistsById = library.playlists.associateBy { it.id }

            val hydratedTopSongs = core.topSongs.mapIndexed { index, stat ->
                val resolvedSong = songsById[stat.songId] ?: Song(
                    id = MediaId(stat.songId),
                    title = stat.title,
                    artist = stat.artist,
                    album = stat.album,
                    durationMs = if (stat.totalListenedMs > 0L) stat.totalListenedMs else 0L,
                    source = SongSource.DEVICE,
                    uri = Uri.EMPTY,
                    artworkUri = stat.artworkUri?.let(Uri::parse)
                )
                TopSongItem(
                    rank = index + 1,
                    song = resolvedSong,
                    playCount = stat.playCount,
                    totalListenedMs = stat.totalListenedMs
                )
            }

            val topArtists = core.topArtists.mapIndexed { index, stat ->
                val fallbackArt = stat.artworkUri ?: library.songs.firstOrNull {
                    it.artist.equals(stat.artist, ignoreCase = true) && it.artworkUri != null
                }?.artworkUri?.toString()
                TopArtistItem(
                    rank = index + 1,
                    artistName = stat.artist,
                    artworkUri = fallbackArt,
                    playCount = stat.playCount,
                    totalListenedMs = stat.totalListenedMs
                )
            }

            val resolvedTopPlaylists = core.playlistAttributions.mapNotNull { stat ->
                val curated = curatedPlaylistDataSource.getCuratedPlaylist(stat.playlistId)
                val libraryPlaylist = playlistsById[stat.playlistId]
                val name = libraryPlaylist?.name?.takeIf { it.isNotBlank() }
                    ?: curated?.name?.takeIf { it.isNotBlank() }
                    ?: stat.playlistName?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null // Deleted user playlist with no surviving record
                val cover = libraryPlaylist?.coverPath?.takeIf { it.isNotBlank() }
                    ?: curated?.coverPath?.takeIf { it.isNotBlank() }
                    ?: stat.coverPath?.takeIf { it.isNotBlank() }
                val count = libraryPlaylist?.songCount ?: curated?.songCount ?: 0
                val isCurated = curated != null || libraryPlaylist?.isCurated == true
                TopPlaylistItem(
                    rank = 0, // assigned below after skipping deleted rows
                    playlistId = stat.playlistId,
                    playlistName = name,
                    coverPath = cover,
                    playCount = stat.playCount,
                    totalListenedMs = stat.totalListenedMs,
                    trackCount = count,
                    isCurated = isCurated
                )
            }.mapIndexed { idx, item -> item.copy(rank = idx + 1) }

            val playlistCovers = if (repo != null && resolvedTopPlaylists.isNotEmpty()) {
                buildMap<Long, List<String>> {
                    for (pl in resolvedTopPlaylists.take(TOP_ITEMS_LIMIT)) {
                        val uris = try {
                            safeFlow(repo.getPlaylistSongs(pl.playlistId), emptyList())
                                .first()
                                .mapNotNull { it.artworkUri?.toString()?.takeIf(String::isNotBlank) }
                                .distinct()
                                .take(4)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            emptyList()
                        }
                        if (uris.isNotEmpty()) {
                            put(pl.playlistId, uris)
                        }
                    }
                }
            } else {
                emptyMap()
            }

            val topAlbums = extended.topAlbums.mapIndexed { index, stat ->
                val fallbackArt = stat.artworkUri ?: library.songs.firstOrNull {
                    it.album.equals(stat.album, ignoreCase = true) && it.artworkUri != null
                }?.artworkUri?.toString()
                TopAlbumItem(
                    rank = index + 1,
                    albumName = stat.album,
                    artistName = stat.artist,
                    artworkUri = fallbackArt,
                    playCount = stat.playCount,
                    totalListenedMs = stat.totalListenedMs
                )
            }

            val recentHistory = extended.recentSessions.map { session ->
                val resolvedSong = songsById[session.songId] ?: Song(
                    id = MediaId(session.songId),
                    title = session.title,
                    artist = session.artist,
                    album = session.album,
                    durationMs = session.durationMs.coerceAtLeast(0L),
                    source = SongSource.DEVICE,
                    uri = Uri.EMPTY,
                    artworkUri = session.artworkUri?.let(Uri::parse)
                )
                ListeningHistoryEntry(
                    sessionId = session.id,
                    song = resolvedSong,
                    playedAt = session.playedAt,
                    listenedMs = session.listenedMs,
                    isQualifyingPlay = session.isQualifyingPlay,
                    playlistId = session.playlistId
                )
            }

            val dailyPoints = buildDailyListeningPoints(period, extended.dailyBuckets, end)

            ListeningInsights(
                listeningTimeMs = core.listeningTimeMs,
                appUsageTimeMs = core.appUsageTimeMs,
                totalTracksPlayed = extended.summary.totalTracksPlayed,
                uniqueArtists = extended.summary.uniqueArtists,
                uniqueAlbums = extended.summary.uniqueAlbums,
                topSongs = hydratedTopSongs,
                topArtists = topArtists,
                topPlaylists = resolvedTopPlaylists,
                topAlbums = topAlbums,
                dailyListening = dailyPoints,
                recentlyPlayed = library.recentlyPlayed.take(RECENTLY_PLAYED_LIMIT),
                recentHistory = recentHistory,
                playlistCoversById = playlistCovers
            )
        }.flowOn(ioDispatcher)
    }

    override suspend fun recordPlaybackSession(session: PlaybackSessionEntity): Long = withContext(ioDispatcher) {
        playbackSessionDao.insert(session)
    }

    override suspend fun recordAppUsageSession(session: AppUsageSessionEntity): Long = withContext(ioDispatcher) {
        appUsageSessionDao.insert(session)
    }

    private fun <T> safeFlow(flow: Flow<T>?, fallback: T): Flow<T> =
        if (flow == null) {
            flowOf(fallback)
        } else {
            flow.catch { e ->
                if (e is CancellationException) throw e
                emit(fallback)
            }
        }

    private fun buildDailyListeningPoints(
        period: ActivityPeriod,
        buckets: List<DailyListeningBucketStat>,
        endMs: Long
    ): List<DailyListeningPoint> {
        if (buckets.isEmpty()) return emptyList()
        val keyFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayShortFormat = SimpleDateFormat("EEE", Locale.US)
        val dateShortFormat = SimpleDateFormat("d MMM", Locale.US)

        if (period == ActivityPeriod.THIS_WEEK) {
            val byKey = buckets.associateBy { it.dayKey }
            val cal = Calendar.getInstance().apply {
                timeInMillis = endMs
                firstDayOfWeek = Calendar.MONDAY
                set(Calendar.DAY_OF_WEEK, Calendar.MONDAY)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis > endMs) {
                    add(Calendar.WEEK_OF_YEAR, -1)
                }
            }
            return List(7) {
                val key = keyFormat.format(cal.time)
                val label = dayShortFormat.format(cal.time)
                val bucket = byKey[key]
                cal.add(Calendar.DAY_OF_YEAR, 1)
                DailyListeningPoint(
                    dayKey = key,
                    label = label,
                    listenedMs = bucket?.totalListenedMs ?: 0L,
                    playCount = bucket?.playCount ?: 0
                )
            }
        }

        return buckets.takeLast(7).map { bucket ->
            val parsedDate = runCatching { keyFormat.parse(bucket.dayKey) }.getOrNull()
            val label = if (parsedDate != null) dateShortFormat.format(parsedDate) else bucket.dayKey
            DailyListeningPoint(
                dayKey = bucket.dayKey,
                label = label,
                listenedMs = bucket.totalListenedMs,
                playCount = bucket.playCount
            )
        }
    }

    private companion object {
        const val TOP_ITEMS_LIMIT = 5
        const val TOP_ALBUMS_LIMIT = 6
        const val RECENT_SESSIONS_LIMIT = 8
        const val RECENTLY_PLAYED_LIMIT = 10
    }
}
