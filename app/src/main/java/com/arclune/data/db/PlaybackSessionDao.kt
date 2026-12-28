package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class TopSongStat(
    val songId: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artworkUri: String? = null,
    val playCount: Int = 0,
    val totalListenedMs: Long = 0L
)

data class TopArtistStat(
    val artist: String,
    val artworkUri: String? = null,
    val playCount: Int = 0,
    val totalListenedMs: Long = 0L
)

data class TopPlaylistStat(
    val playlistId: Long,
    val playlistName: String,
    val coverPath: String? = null,
    val playCount: Int = 0,
    val totalListenedMs: Long = 0L
)

data class PlaylistAttributionStat(
    val playlistId: Long,
    val playlistName: String? = null,
    val coverPath: String? = null,
    val playCount: Int = 0,
    val totalListenedMs: Long = 0L
)

data class TopAlbumStat(
    val album: String,
    val artist: String,
    val artworkUri: String? = null,
    val playCount: Int = 0,
    val totalListenedMs: Long = 0L
)

data class ActivitySummaryStat(
    val totalTracksPlayed: Int = 0,
    val uniqueArtists: Int = 0,
    val uniqueAlbums: Int = 0
)

data class DailyListeningBucketStat(
    val dayKey: String,
    val totalListenedMs: Long = 0L,
    val playCount: Int = 0
)

data class SongPlaybackSignal(
    val songId: String,
    val artist: String,
    val album: String = "",
    val playCount: Int = 0,
    val qualifyingPlayCount: Int = 0,
    val totalListenedMs: Long = 0L,
    val lastPlayedAt: Long = 0L
)

@Dao
interface PlaybackSessionDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PlaybackSessionEntity): Long

    @Update
    suspend fun update(entity: PlaybackSessionEntity)

    @Query("SELECT SUM(listenedMs) FROM playback_sessions WHERE playedAt >= :startTime AND playedAt <= :endTime")
    fun observeTotalListeningTimeMs(startTime: Long, endTime: Long): Flow<Long?>

    @Query("SELECT SUM(listenedMs) FROM playback_sessions WHERE playedAt >= :startTime AND playedAt <= :endTime")
    suspend fun getTotalListeningTimeMs(startTime: Long, endTime: Long): Long?

    @Query("""
        SELECT songId, title, artist, album, artworkUri, COUNT(*) as playCount, SUM(listenedMs) as totalListenedMs
        FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND isQualifyingPlay = 1
        GROUP BY songId
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    fun observeTopSongs(startTime: Long, endTime: Long, limit: Int = 3): Flow<List<TopSongStat>>

    @Query("""
        SELECT songId, title, artist, album, artworkUri, COUNT(*) as playCount, SUM(listenedMs) as totalListenedMs
        FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND isQualifyingPlay = 1
        GROUP BY songId
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    suspend fun getTopSongs(startTime: Long, endTime: Long, limit: Int = 3): List<TopSongStat>

    @Query("""
        SELECT artist, MAX(artworkUri) as artworkUri, COUNT(*) as playCount, SUM(listenedMs) as totalListenedMs
        FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND isQualifyingPlay = 1 AND artist != ''
        GROUP BY artist
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    fun observeTopArtists(startTime: Long, endTime: Long, limit: Int = 3): Flow<List<TopArtistStat>>

    @Query("""
        SELECT artist, MAX(artworkUri) as artworkUri, COUNT(*) as playCount, SUM(listenedMs) as totalListenedMs
        FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND isQualifyingPlay = 1 AND artist != ''
        GROUP BY artist
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    suspend fun getTopArtists(startTime: Long, endTime: Long, limit: Int = 3): List<TopArtistStat>

    @Query("""
        SELECT ps.playlistId as playlistId, p.name as playlistName, p.coverPath as coverPath,
               COUNT(*) as playCount, SUM(ps.listenedMs) as totalListenedMs
        FROM playback_sessions ps
        JOIN playlists p ON ps.playlistId = p.id
        WHERE ps.playedAt >= :startTime AND ps.playedAt <= :endTime AND ps.isQualifyingPlay = 1 AND ps.playlistId IS NOT NULL
        GROUP BY ps.playlistId
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    fun observeTopPlaylists(startTime: Long, endTime: Long, limit: Int = 3): Flow<List<TopPlaylistStat>>

    @Query("""
        SELECT ps.playlistId as playlistId, p.name as playlistName, p.coverPath as coverPath,
               COUNT(*) as playCount, SUM(ps.listenedMs) as totalListenedMs
        FROM playback_sessions ps
        JOIN playlists p ON ps.playlistId = p.id
        WHERE ps.playedAt >= :startTime AND ps.playedAt <= :endTime AND ps.isQualifyingPlay = 1 AND ps.playlistId IS NOT NULL
        GROUP BY ps.playlistId
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    suspend fun getTopPlaylists(startTime: Long, endTime: Long, limit: Int = 3): List<TopPlaylistStat>

    @Query("""
        SELECT ps.playlistId as playlistId, p.name as playlistName, p.coverPath as coverPath,
               COUNT(*) as playCount, SUM(ps.listenedMs) as totalListenedMs
        FROM playback_sessions ps
        LEFT JOIN playlists p ON ps.playlistId = p.id
        WHERE ps.playedAt >= :startTime AND ps.playedAt <= :endTime AND ps.isQualifyingPlay = 1 AND ps.playlistId IS NOT NULL
        GROUP BY ps.playlistId
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    fun observeTopPlaylistAttributions(startTime: Long, endTime: Long, limit: Int = 5): Flow<List<PlaylistAttributionStat>>

    @Query("""
        SELECT album, MAX(artist) as artist, MAX(artworkUri) as artworkUri,
               COUNT(*) as playCount, SUM(listenedMs) as totalListenedMs
        FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND isQualifyingPlay = 1 AND album != ''
        GROUP BY album, artist
        ORDER BY playCount DESC, totalListenedMs DESC
        LIMIT :limit
    """)
    fun observeTopAlbums(startTime: Long, endTime: Long, limit: Int = 6): Flow<List<TopAlbumStat>>

    @Query("""
        SELECT COUNT(*) as totalTracksPlayed,
               COUNT(DISTINCT NULLIF(artist, '')) as uniqueArtists,
               COUNT(DISTINCT NULLIF(album, '')) as uniqueAlbums
        FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND isQualifyingPlay = 1
    """)
    fun observeActivitySummary(startTime: Long, endTime: Long): Flow<ActivitySummaryStat?>

    @Query("""
        SELECT strftime('%Y-%m-%d', playedAt / 1000, 'unixepoch', 'localtime') as dayKey,
               SUM(listenedMs) as totalListenedMs,
               SUM(CASE WHEN isQualifyingPlay = 1 THEN 1 ELSE 0 END) as playCount
        FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND listenedMs >= 1000
        GROUP BY dayKey
        ORDER BY dayKey ASC
    """)
    fun observeDailyListeningBuckets(startTime: Long, endTime: Long): Flow<List<DailyListeningBucketStat>>

    @Query("""
        SELECT * FROM playback_sessions
        WHERE playedAt >= :startTime AND playedAt <= :endTime AND listenedMs >= 1000
        ORDER BY playedAt DESC
        LIMIT :limit
    """)
    fun observeRecentSessions(startTime: Long, endTime: Long, limit: Int = 8): Flow<List<PlaybackSessionEntity>>

    @Query("SELECT COUNT(*) FROM playback_sessions WHERE isQualifyingPlay = 1")
    suspend fun countQualifyingPlays(): Int

    @Query("""
        SELECT songId, MAX(artist) as artist, MAX(album) as album,
               COUNT(*) as playCount,
               SUM(CASE WHEN isQualifyingPlay = 1 THEN 1 ELSE 0 END) as qualifyingPlayCount,
               SUM(listenedMs) as totalListenedMs,
               MAX(playedAt) as lastPlayedAt
        FROM playback_sessions
        GROUP BY songId
        ORDER BY lastPlayedAt DESC
        LIMIT :limit
    """)
    fun observeSongPlaybackSignals(limit: Int = 200): Flow<List<SongPlaybackSignal>>

    @Query("DELETE FROM playback_sessions")
    suspend fun clear()
}
