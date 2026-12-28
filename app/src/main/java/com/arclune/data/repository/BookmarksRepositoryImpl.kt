package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.data.db.BookmarkDao
import com.arclune.data.db.BookmarkEntity
import com.arclune.data.db.FavoriteDao
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.domain.model.BookmarkCounts
import com.arclune.domain.model.BookmarkItem
import com.arclune.domain.model.BookmarkKeyResolver
import com.arclune.domain.model.BookmarkType
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.AlbumSaveTarget
import com.arclune.domain.repository.ArtistFollowTarget
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class BookmarksRepositoryImpl @Inject constructor(
    private val bookmarkDao: BookmarkDao,
    private val favoriteDao: FavoriteDao,
    private val musicRepository: MusicRepository,
    private val curatedSource: CuratedPlaylistDataSource,
    private val savedProviderTrackDataSource: SavedProviderTrackDataSource,
    private val downloadedMediaDataSource: DownloadedMediaDataSource,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : BookmarksRepository {

    override fun observeBookmarks(): Flow<List<BookmarkItem>> =
        combine(
            bookmarkDao.observeAll(),
            musicRepository.getSongs().catch { emit(emptyList()) },
            musicRepository.getPlaylists().catch { emit(emptyList()) }
        ) { entities, librarySongs, playlists ->
            hydrateAndDeduplicate(entities, librarySongs, playlists)
        }
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    override fun observeCounts(): Flow<BookmarkCounts> =
        observeBookmarks()
            .map { BookmarkKeyResolver.computeCounts(it) }
            .distinctUntilChanged()

    override fun observeBookmarkedSongIds(): Flow<Set<MediaId>> =
        bookmarkDao.observeByType(BookmarkType.SONG.storageValue)
            .map { entities ->
                buildSet {
                    for (entity in entities) {
                        add(MediaId(entity.canonicalId))
                        entity.localId?.takeIf { it.isNotBlank() }?.let { add(MediaId(it)) }
                        entity.routeToken.takeIf { it.isNotBlank() }?.let { add(MediaId(it)) }
                        val pid = entity.providerId?.takeIf { it.isNotBlank() }
                        val remote = entity.providerItemId?.takeIf { it.isNotBlank() }
                        if (pid != null && remote != null) {
                            add(MediaId("$pid:$remote"))
                            add(MediaId(remote))
                        }
                    }
                }
            }
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    override fun observeIsPlaylistBookmarked(playlistId: Long): Flow<Boolean> =
        bookmarkDao.observeExistsByKey(BookmarkKeyResolver.playlistKey(playlistId))
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    override fun observeIsSongBookmarked(song: Song): Flow<Boolean> {
        val canonicalKey = BookmarkKeyResolver.songKey(song.id.value, song.providerId, song.providerTrackId)
        val pid = ProviderFormatter.canonicalProviderId(song.providerId).takeIf { it.isNotBlank() }
        val remote = song.providerTrackId?.trim()?.takeIf { it.isNotBlank() }
        return bookmarkDao.observeIsBookmarked(
            entityType = BookmarkType.SONG.storageValue,
            bookmarkKey = canonicalKey,
            localId = song.id.value,
            providerId = pid,
            providerItemId = remote
        )
            .distinctUntilChanged()
            .flowOn(ioDispatcher)
    }

    override fun observeIsBookmarkKeySaved(bookmarkKey: String): Flow<Boolean> =
        bookmarkDao.observeExistsByKey(bookmarkKey)
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    override suspend fun toggleSongBookmark(song: Song): Boolean = withContext(ioDispatcher) {
        val pid = ProviderFormatter.canonicalProviderId(song.providerId).takeIf { it.isNotBlank() }
        val remote = song.providerTrackId?.trim()?.takeIf { it.isNotBlank() }
        val canonicalKey = BookmarkKeyResolver.songKey(song.id.value, pid, remote)
        val isSaved = bookmarkDao.isBookmarked(
            entityType = BookmarkType.SONG.storageValue,
            bookmarkKey = canonicalKey,
            localId = song.id.value,
            providerId = pid,
            providerItemId = remote
        )
        val equivalentIds = musicRepository.getEquivalentSongIds(song.id)
        if (isSaved) {
            bookmarkDao.deleteMatching(
                entityType = BookmarkType.SONG.storageValue,
                bookmarkKey = canonicalKey,
                localId = song.id.value,
                providerId = pid,
                providerItemId = remote
            )
            for (id in equivalentIds) {
                bookmarkDao.deleteByKey(BookmarkKeyResolver.songKey(id))
                bookmarkDao.deleteByKey("song:local:$id")
                try { favoriteDao.delete(id) } catch (_: Exception) {}
            }
            false
        } else {
            val canonicalId = if (pid != null && remote != null) "$pid:$remote" else song.id.value
            val artwork = song.artworkUri?.toString()?.takeIf { it.isNotBlank() }
            bookmarkDao.upsert(
                BookmarkEntity(
                    bookmarkKey = canonicalKey,
                    entityType = BookmarkType.SONG.storageValue,
                    canonicalId = canonicalId,
                    localId = song.id.value,
                    providerId = pid,
                    providerItemId = remote,
                    routeToken = song.id.value,
                    title = song.title,
                    subtitle = song.artist,
                    artworkUrl = artwork,
                    year = song.year,
                    durationMs = song.durationMs,
                    createdAt = System.currentTimeMillis()
                )
            )
            try { favoriteDao.insert(com.arclune.data.db.FavoriteEntity(songId = song.id.value)) } catch (_: Exception) {}
            true
        }
    }

    override suspend fun toggleSongBookmarkById(songId: MediaId): Boolean = withContext(ioDispatcher) {
        val rawId = songId.value
        val librarySong = try {
            musicRepository.getSongs().first().find { it.id == songId }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: curatedSource.findCuratedTrack(rawId)

        if (librarySong != null) {
            return@withContext toggleSongBookmark(librarySong)
        }

        val resolvedPair = resolveProviderIdentity(rawId)
        val pid = resolvedPair?.first
        val remote = resolvedPair?.second
        val canonicalKey = BookmarkKeyResolver.songKey(rawId, pid, remote)
        val isSaved = bookmarkDao.isBookmarked(
            entityType = BookmarkType.SONG.storageValue,
            bookmarkKey = canonicalKey,
            localId = rawId,
            providerId = pid,
            providerItemId = remote
        )
        if (isSaved) {
            bookmarkDao.deleteMatching(
                entityType = BookmarkType.SONG.storageValue,
                bookmarkKey = canonicalKey,
                localId = rawId,
                providerId = pid,
                providerItemId = remote
            )
            try { favoriteDao.delete(rawId) } catch (_: Exception) {}
            false
        } else {
            val savedSnapshot = if (rawId.startsWith("saved_")) {
                rawId.removePrefix("saved_").toLongOrNull()?.let { id ->
                    try { savedProviderTrackDataSource.getSavedTrackById(id) } catch (_: Exception) { null }
                }
            } else null
            bookmarkDao.upsert(
                BookmarkEntity(
                    bookmarkKey = canonicalKey,
                    entityType = BookmarkType.SONG.storageValue,
                    canonicalId = if (pid != null && remote != null) "$pid:$remote" else rawId,
                    localId = rawId,
                    providerId = pid,
                    providerItemId = remote,
                    routeToken = rawId,
                    title = savedSnapshot?.title ?: "",
                    subtitle = savedSnapshot?.artist ?: "",
                    artworkUrl = savedSnapshot?.artworkUri?.toString()?.takeIf { it.isNotBlank() },
                    durationMs = savedSnapshot?.durationMs ?: 0L,
                    createdAt = System.currentTimeMillis()
                )
            )
            try { favoriteDao.insert(com.arclune.data.db.FavoriteEntity(songId = rawId)) } catch (_: Exception) {}
            true
        }
    }

    override suspend fun toggleAlbumBookmark(target: AlbumSaveTarget): Boolean = withContext(ioDispatcher) {
        val canonicalPid = ProviderFormatter.canonicalProviderId(target.providerId).takeIf { it.isNotBlank() }
        val cleanRemote = target.providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
        val cleanLocal = target.localAlbumId?.trim()?.takeIf { it.isNotBlank() }
        val key = BookmarkKeyResolver.albumKey(target)
        val isSaved = bookmarkDao.isBookmarked(
            entityType = BookmarkType.ALBUM.storageValue,
            bookmarkKey = key,
            localId = cleanLocal,
            providerId = canonicalPid,
            providerItemId = cleanRemote
        )
        if (isSaved) {
            bookmarkDao.deleteMatching(
                entityType = BookmarkType.ALBUM.storageValue,
                bookmarkKey = key,
                localId = cleanLocal,
                providerId = canonicalPid,
                providerItemId = cleanRemote
            )
            false
        } else {
            bookmarkDao.upsert(
                BookmarkEntity(
                    bookmarkKey = key,
                    entityType = BookmarkType.ALBUM.storageValue,
                    canonicalId = target.canonicalReleaseId?.takeIf { it.isNotBlank() } ?: target.stableKey,
                    localId = cleanLocal,
                    providerId = canonicalPid,
                    providerItemId = cleanRemote,
                    routeToken = target.routeToken,
                    title = target.title,
                    subtitle = target.artistName,
                    artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                    year = target.year,
                    trackCount = target.trackCount,
                    editionTag = target.editionTag?.takeIf { it.isNotBlank() },
                    releaseType = target.releaseType?.takeIf { it.isNotBlank() },
                    createdAt = System.currentTimeMillis()
                )
            )
            true
        }
    }

    override suspend fun toggleArtistBookmark(target: ArtistFollowTarget): Boolean = withContext(ioDispatcher) {
        val canonicalPid = ProviderFormatter.canonicalProviderId(target.providerId).takeIf { it.isNotBlank() }
        val cleanRemote = target.providerArtistId?.trim()?.takeIf { it.isNotBlank() }
        val cleanLocal = target.localArtistId?.trim()?.takeIf { it.isNotBlank() }
        val key = BookmarkKeyResolver.artistKey(target)
        val isSaved = bookmarkDao.isBookmarked(
            entityType = BookmarkType.ARTIST.storageValue,
            bookmarkKey = key,
            localId = cleanLocal,
            providerId = canonicalPid,
            providerItemId = cleanRemote
        )
        if (isSaved) {
            bookmarkDao.deleteMatching(
                entityType = BookmarkType.ARTIST.storageValue,
                bookmarkKey = key,
                localId = cleanLocal,
                providerId = canonicalPid,
                providerItemId = cleanRemote
            )
            false
        } else {
            bookmarkDao.upsert(
                BookmarkEntity(
                    bookmarkKey = key,
                    entityType = BookmarkType.ARTIST.storageValue,
                    canonicalId = target.canonicalArtistId?.takeIf { it.isNotBlank() } ?: target.stableKey,
                    localId = cleanLocal,
                    providerId = canonicalPid,
                    providerItemId = cleanRemote,
                    routeToken = target.routeToken,
                    title = target.name,
                    subtitle = ProviderFormatter.format(canonicalPid).takeIf { canonicalPid != null } ?: "Artist",
                    artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                    createdAt = System.currentTimeMillis()
                )
            )
            true
        }
    }

    override suspend fun togglePlaylistBookmark(
        playlist: Playlist,
        fallbackArtworkUrl: String?
    ): Boolean = withContext(ioDispatcher) {
        val key = BookmarkKeyResolver.playlistKey(playlist.id)
        val isSaved = bookmarkDao.existsByKey(key)
        if (isSaved) {
            bookmarkDao.deleteByKey(key)
            false
        } else {
            bookmarkDao.upsert(
                BookmarkEntity(
                    bookmarkKey = key,
                    entityType = BookmarkType.PLAYLIST.storageValue,
                    canonicalId = playlist.id.toString(),
                    localId = playlist.id.toString(),
                    providerId = if (playlist.isCurated) "arclune_curated" else "local",
                    providerItemId = playlist.id.toString(),
                    routeToken = playlist.id.toString(),
                    title = playlist.name,
                    subtitle = playlist.subtitle?.takeIf { it.isNotBlank() }
                        ?: if (playlist.isCurated) "Featured Collection" else "Playlist",
                    artworkUrl = playlist.coverPath?.takeIf { it.isNotBlank() }
                        ?: fallbackArtworkUrl?.takeIf { it.isNotBlank() },
                    trackCount = playlist.songCount,
                    createdAt = System.currentTimeMillis()
                )
            )
            true
        }
    }

    override suspend fun removeBookmark(bookmarkKey: String) = withContext(ioDispatcher) {
        val existing = bookmarkDao.getByKey(bookmarkKey)
        bookmarkDao.deleteByKey(bookmarkKey)
        if (existing != null && existing.entityType == BookmarkType.SONG.storageValue) {
            existing.localId?.let { try { favoriteDao.delete(it) } catch (_: Exception) {} }
            try { favoriteDao.delete(existing.canonicalId) } catch (_: Exception) {}
            try { favoriteDao.delete(existing.routeToken) } catch (_: Exception) {}
        }
    }

    private fun hydrateAndDeduplicate(
        entities: List<BookmarkEntity>,
        librarySongs: List<Song>,
        playlists: List<Playlist>
    ): List<BookmarkItem> {
        val libraryById = librarySongs.associateBy { it.id.value }
        val libraryByProviderKey = librarySongs
            .mapNotNull { song ->
                val pid = ProviderFormatter.canonicalProviderId(song.providerId).takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val remote = song.providerTrackId?.trim()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                "$pid:$remote" to song
            }
            .toMap()
        val curatedTracks = curatedSource.getAllCuratedTracks()
        val curatedById = curatedTracks.associateBy { it.id.value }
        val curatedByProviderKey = curatedTracks
            .mapNotNull { song ->
                val pid = ProviderFormatter.canonicalProviderId(song.providerId).takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                val remote = song.providerTrackId?.trim()?.takeIf { it.isNotBlank() }
                    ?: return@mapNotNull null
                "$pid:$remote" to song
            }
            .toMap()
        val playlistsById = playlists.associateBy { it.id }

        val deduped = LinkedHashMap<String, BookmarkItem>()
        for (entity in entities) {
            val type = BookmarkType.fromStorage(entity.entityType) ?: continue
            val item = when (type) {
                BookmarkType.SONG -> hydrateSongBookmark(
                    entity = entity,
                    libraryById = libraryById,
                    libraryByProviderKey = libraryByProviderKey,
                    curatedById = curatedById,
                    curatedByProviderKey = curatedByProviderKey
                )
                BookmarkType.PLAYLIST -> hydratePlaylistBookmark(entity, playlistsById)
                BookmarkType.ALBUM, BookmarkType.ARTIST -> BookmarkItem(
                    bookmarkKey = entity.bookmarkKey,
                    type = type,
                    canonicalId = entity.canonicalId,
                    localId = entity.localId,
                    providerId = entity.providerId,
                    providerItemId = entity.providerItemId,
                    routeToken = entity.routeToken,
                    title = entity.title.ifBlank { if (type == BookmarkType.ALBUM) "Saved Album" else "Saved Artist" },
                    subtitle = entity.subtitle,
                    artworkUrl = entity.artworkUrl,
                    year = entity.year,
                    releaseDate = entity.releaseDate,
                    trackCount = entity.trackCount,
                    durationMs = entity.durationMs,
                    editionTag = entity.editionTag,
                    releaseType = entity.releaseType,
                    createdAt = entity.createdAt,
                    isAvailable = true
                )
            }
            val existing = deduped[item.bookmarkKey]
            if (existing == null || item.createdAt > existing.createdAt) {
                deduped[item.bookmarkKey] = item
            }
        }
        return deduped.values.sortedByDescending { it.createdAt }
    }

    private fun hydrateSongBookmark(
        entity: BookmarkEntity,
        libraryById: Map<String, Song>,
        libraryByProviderKey: Map<String, Song>,
        curatedById: Map<String, Song>,
        curatedByProviderKey: Map<String, Song>
    ): BookmarkItem {
        val pid = ProviderFormatter.canonicalProviderId(entity.providerId).takeIf { it.isNotBlank() }
        val remote = entity.providerItemId?.trim()?.takeIf { it.isNotBlank() }
        val providerKey = if (pid != null && remote != null) "$pid:$remote" else null

        val song = entity.localId?.let { libraryById[it] }
            ?: libraryById[entity.routeToken]
            ?: libraryById[entity.canonicalId]
            ?: providerKey?.let { libraryByProviderKey[it] }
            ?: entity.localId?.let { curatedById[it] }
            ?: curatedById[entity.routeToken]
            ?: curatedById[entity.canonicalId]
            ?: providerKey?.let { curatedByProviderKey[it] }
            ?: curatedSource.findCuratedTrack(entity.routeToken)

        val effectiveKey = if (song != null) {
            BookmarkKeyResolver.songKey(song.id.value, song.providerId, song.providerTrackId)
        } else {
            BookmarkKeyResolver.songKey(entity.localId ?: entity.routeToken, pid, remote)
        }

        val resolvedArtwork = song?.artworkUri?.toString()?.takeIf { it.isNotBlank() }
            ?: entity.artworkUrl?.takeIf { it.isNotBlank() }
        val resolvedTitle = song?.title?.takeIf { it.isNotBlank() }
            ?: entity.title.takeIf { it.isNotBlank() }
            ?: "Saved Track"
        val resolvedSubtitle = song?.artist?.takeIf { it.isNotBlank() }
            ?: entity.subtitle.takeIf { it.isNotBlank() }
            ?: "Currently unavailable"

        return BookmarkItem(
            bookmarkKey = effectiveKey,
            type = BookmarkType.SONG,
            canonicalId = if (song?.providerId != null && song.providerTrackId != null) {
                "${ProviderFormatter.canonicalProviderId(song.providerId)}:${song.providerTrackId}"
            } else {
                song?.id?.value ?: entity.canonicalId
            },
            localId = song?.id?.value ?: entity.localId,
            providerId = ProviderFormatter.canonicalProviderId(song?.providerId ?: pid).takeIf { it.isNotBlank() },
            providerItemId = song?.providerTrackId ?: remote,
            routeToken = song?.id?.value ?: entity.routeToken,
            title = resolvedTitle,
            subtitle = resolvedSubtitle,
            artworkUrl = resolvedArtwork,
            year = song?.year?.takeIf { it > 0 } ?: entity.year,
            releaseDate = entity.releaseDate,
            durationMs = song?.durationMs?.takeIf { it > 0L } ?: entity.durationMs,
            createdAt = entity.createdAt,
            isAvailable = song != null,
            hydratedSong = song
        )
    }

    private fun hydratePlaylistBookmark(
        entity: BookmarkEntity,
        playlistsById: Map<Long, Playlist>
    ): BookmarkItem {
        val playlistId = entity.localId?.toLongOrNull() ?: entity.routeToken.toLongOrNull()
        val live = playlistId?.let { playlistsById[it] }
        return BookmarkItem(
            bookmarkKey = entity.bookmarkKey,
            type = BookmarkType.PLAYLIST,
            canonicalId = live?.id?.toString() ?: entity.canonicalId,
            localId = live?.id?.toString() ?: entity.localId,
            providerId = entity.providerId,
            providerItemId = entity.providerItemId,
            routeToken = live?.id?.toString() ?: entity.routeToken,
            title = live?.name?.takeIf { it.isNotBlank() } ?: entity.title.ifBlank { "Saved Playlist" },
            subtitle = live?.subtitle?.takeIf { it.isNotBlank() }
                ?: if (live?.isCurated == true) "Featured Collection" else entity.subtitle.ifBlank { "Playlist" },
            artworkUrl = live?.coverPath?.takeIf { it.isNotBlank() } ?: entity.artworkUrl,
            trackCount = live?.songCount ?: entity.trackCount,
            createdAt = entity.createdAt,
            isAvailable = live != null,
            hydratedPlaylist = live
        )
    }

    private suspend fun resolveProviderIdentity(rawId: String): Pair<String, String>? {
        BookmarkKeyResolver.parseProviderPairFromSongId(rawId)?.let { return it }
        if (rawId.startsWith("saved_")) {
            val id = rawId.removePrefix("saved_").toLongOrNull() ?: return null
            val saved = try { savedProviderTrackDataSource.getSavedTrackById(id) } catch (_: Exception) { null }
                ?: return null
            val pid = ProviderFormatter.canonicalProviderId(saved.providerId).takeIf { it.isNotBlank() } ?: return null
            val remote = saved.providerTrackId?.trim()?.takeIf { it.isNotBlank() } ?: return null
            return pid to remote
        }
        if (rawId.startsWith("download_")) {
            val id = DownloadedMediaDataSource.downloadIdFromSongId(MediaId(rawId)) ?: return null
            val dl = try { downloadedMediaDataSource.getDownloadEntity(id) } catch (_: Exception) { null }
                ?: return null
            val pid = ProviderFormatter.canonicalProviderId(dl.provider).takeIf { it.isNotBlank() } ?: return null
            val remote = dl.providerItemId.trim().takeIf { it.isNotBlank() } ?: return null
            return pid to remote
        }
        curatedSource.findCuratedTrack(rawId)?.let { track ->
            val pid = ProviderFormatter.canonicalProviderId(track.providerId).takeIf { it.isNotBlank() } ?: return@let
            val remote = track.providerTrackId?.trim()?.takeIf { it.isNotBlank() } ?: return@let
            return pid to remote
        }
        return null
    }
}
