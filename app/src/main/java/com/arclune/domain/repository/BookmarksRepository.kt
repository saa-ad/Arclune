package com.arclune.domain.repository

import com.arclune.core.model.MediaId
import com.arclune.domain.model.BookmarkCounts
import com.arclune.domain.model.BookmarkItem
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import kotlinx.coroutines.flow.Flow

/**
 * Canonical single source of truth for all saved/bookmarked music items
 * across Songs, Albums, Artists, and Playlists.
 */
interface BookmarksRepository {
    fun observeBookmarks(): Flow<List<BookmarkItem>>
    fun observeCounts(): Flow<BookmarkCounts>
    fun observeBookmarkedSongIds(): Flow<Set<MediaId>>
    fun observeIsPlaylistBookmarked(playlistId: Long): Flow<Boolean>
    fun observeIsSongBookmarked(song: Song): Flow<Boolean>
    fun observeIsBookmarkKeySaved(bookmarkKey: String): Flow<Boolean>

    suspend fun toggleSongBookmark(song: Song): Boolean
    suspend fun toggleSongBookmarkById(songId: MediaId): Boolean
    suspend fun toggleAlbumBookmark(target: AlbumSaveTarget): Boolean
    suspend fun toggleArtistBookmark(target: ArtistFollowTarget): Boolean
    suspend fun togglePlaylistBookmark(playlist: Playlist, fallbackArtworkUrl: String? = null): Boolean
    suspend fun removeBookmark(bookmarkKey: String)
}
