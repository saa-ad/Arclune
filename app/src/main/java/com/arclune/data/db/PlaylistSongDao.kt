package com.arclune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistSongDao {

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    fun observeSongs(playlistId: Long): Flow<List<PlaylistSongEntity>>

    @Query("SELECT * FROM playlist_songs WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getSongs(playlistId: Long): List<PlaylistSongEntity>

    /**
     * Reactive view of all memberships (no schema change — query only).
     * Lets interaction ranking observe membership edits without polling.
     */
    @Query("SELECT * FROM playlist_songs")
    fun observeAll(): Flow<List<PlaylistSongEntity>>

    @Query("SELECT COUNT(*) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun count(playlistId: Long): Int

    @Query("SELECT MAX(position) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entity: PlaylistSongEntity): Long

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(entities: List<PlaylistSongEntity>): List<Long>

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun delete(playlistId: Long, songId: String): Int

    @Query("UPDATE playlist_songs SET position = :position WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun updatePosition(playlistId: Long, songId: String, position: Int): Int

    @Transaction
    suspend fun reorderSongs(playlistId: Long, orderedSongIds: List<String>) {
        orderedSongIds.forEachIndexed { index, songId ->
            updatePosition(playlistId, songId, index)
        }
    }

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun deleteAllForPlaylist(playlistId: Long)

    @Query("DELETE FROM playlist_songs WHERE songId = :songId")
    suspend fun deleteSongFromAllPlaylists(songId: String): Int

    @Query("SELECT EXISTS(SELECT 1 FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId)")
    suspend fun exists(playlistId: Long, songId: String): Boolean

    @Query("DELETE FROM favorites WHERE songId = :songId")
    suspend fun deleteFavorite(songId: String): Int

    @Query("DELETE FROM playback_history WHERE songId = :songId")
    suspend fun deleteHistory(songId: String): Int

    @Query("DELETE FROM downloads WHERE id = :downloadId")
    suspend fun deleteDownload(downloadId: Long): Int

    @Query("DELETE FROM downloads WHERE destinationPath = :path")
    suspend fun deleteDownloadByPath(path: String): Int

    @Query("DELETE FROM saved_provider_tracks WHERE id = :savedTrackId")
    suspend fun deleteSavedTrack(savedTrackId: Long): Int

    @Transaction
    suspend fun insertWithPosition(playlistId: Long, songId: String) {
        if (exists(playlistId, songId)) return
        val max = maxPosition(playlistId) ?: -1
        insert(PlaylistSongEntity(playlistId = playlistId, songId = songId, position = max + 1))
    }

    @Transaction
    suspend fun insertAllWithPositions(playlistId: Long, songIds: List<String>) {
        if (songIds.isEmpty()) return
        val existingIds = getSongs(playlistId).mapTo(HashSet()) { it.songId }
        var nextPos = (maxPosition(playlistId) ?: -1) + 1
        val toInsert = ArrayList<PlaylistSongEntity>(songIds.size)
        for (songId in songIds) {
            if (existingIds.add(songId)) {
                toInsert.add(
                    PlaylistSongEntity(
                        playlistId = playlistId,
                        songId = songId,
                        position = nextPos++
                    )
                )
            }
        }
        if (toInsert.isNotEmpty()) {
            insertAll(toInsert)
        }
    }

    /**
     * Database-only cascade delete. Kept in a single Room transaction so the
     * row removals stay atomic; filesystem deletes intentionally live outside
     * the transaction (see [deleteSongTransaction]).
     */
    @Transaction
    suspend fun deleteSongRecords(
        songId: String,
        downloadId: Long? = null,
        savedTrackId: Long? = null,
        filePath: String? = null
    ) {
        deleteSongFromAllPlaylists(songId)
        deleteFavorite(songId)
        deleteHistory(songId)
        if (downloadId != null) {
            deleteDownload(downloadId)
        }
        if (savedTrackId != null) {
            deleteSavedTrack(savedTrackId)
        }
        if (!filePath.isNullOrBlank()) {
            deleteDownloadByPath(filePath)
        }
    }

    /**
     * Full song deletion: database cascade plus owned-file cleanup.
     *
     * Phase 1.1: file I/O used to run *inside* the Room `@Transaction`,
     * holding the SQLite transaction and Room's single-threaded executor
     * across blocking filesystem deletes. The DB cascade above stays atomic;
     * the file deletes now run after commit. Same observable behavior —
     * rows and files are both removed — without stalling concurrent DAO
     * writers while scoped storage completes the deletes.
     */
    suspend fun deleteSongTransaction(
        songId: String,
        downloadId: Long? = null,
        savedTrackId: Long? = null,
        filePath: String? = null,
        lyricsPath: String? = null
    ) {
        deleteSongRecords(
            songId = songId,
            downloadId = downloadId,
            savedTrackId = savedTrackId,
            filePath = filePath
        )
        if (!filePath.isNullOrBlank()) {
            val file = java.io.File(filePath)
            if (file.exists()) {
                file.delete()
                val parent = file.parentFile
                if (parent != null) {
                    val base = file.nameWithoutExtension
                    java.io.File(parent, "${file.name}.tmp").delete()
                    java.io.File(parent, "$base.lrc").delete()
                    java.io.File(parent, "$base.json").delete()
                }
            }
        }
        if (!lyricsPath.isNullOrBlank()) {
            val lyricsFile = java.io.File(lyricsPath)
            if (lyricsFile.exists()) {
                lyricsFile.delete()
            }
        }
    }

    @Query("SELECT COUNT(*) FROM playlist_songs")
    suspend fun totalCount(): Int
}
