package com.arclune.domain.usecase

import com.arclune.data.db.HistoryDao
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.domain.model.InteractedPlaylist
import com.arclune.domain.model.Playlist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

/**
 * Returns the user's most interacted-with playlists (default top 3).
 *
 * Interaction = local playback history rows whose song id belongs to the
 * playlist (downloaded, streamed, device alike — history records the stable
 * library song id at play time). Frequency is preserved because each
 * meaningful playback inserts its own history row.
 *
 * Purely local: [HistoryDao] + [PlaylistSongDao] + [PlaylistDao]. No
 * analytics, no telemetry, no network. No schema change — query composition
 * only. Playlists with zero plays are omitted; an empty result means the
 * section should stay hidden rather than show fake content.
 */
class GetMostInteractedPlaylistsUseCase @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val playlistSongDao: PlaylistSongDao,
    private val historyDao: HistoryDao
) {
    operator fun invoke(limit: Int = MAX_PLAYLISTS): Flow<List<InteractedPlaylist>> =
        combine(
            playlistDao.observePlaylistsWithCounts(),
            historyDao.observeRecentSongIds(HISTORY_WINDOW),
            playlistSongDao.observeAll()
        ) { playlists, _, memberships ->
            if (playlists.isEmpty() || memberships.isEmpty()) {
                emptyList()
            } else {
                // Frequency-preserving history (one row per playback).
                val plays = try {
                    historyDao.getRecent(HISTORY_WINDOW)
                } catch (_: Exception) {
                    emptyList()
                }
                if (plays.isEmpty()) {
                    emptyList()
                } else {
                    val countBySong = plays.groupingBy { it.songId }.eachCount()
                    val memberIdsByPlaylist = memberships.groupBy(
                        keySelector = { it.playlistId },
                        valueTransform = { it.songId }
                    )
                    playlists.mapNotNull { row ->
                        val playCount = memberIdsByPlaylist[row.id].orEmpty()
                            .sumOf { songId -> countBySong[songId] ?: 0 }
                        if (playCount > 0) {
                            InteractedPlaylist(
                                playlist = Playlist(
                                    id = row.id,
                                    name = row.name,
                                    songCount = row.songCount,
                                    createdAt = row.createdAt,
                                    coverPath = row.coverPath
                                ),
                                playCount = playCount
                            )
                        } else {
                            null
                        }
                    }
                        .sortedByDescending { it.playCount }
                        .take(limit.coerceAtLeast(0))
                }
            }
        }.flowOn(Dispatchers.IO)

    companion object {
        const val MAX_PLAYLISTS = 3
        const val HISTORY_WINDOW = 500
    }
}
