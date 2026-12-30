package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.data.db.BookmarkDao
import com.arclune.data.db.BookmarkEntity
import com.arclune.data.db.DownloadEntity
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.FavoriteEntity
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.HistoryEntity
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistEntity
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.BookmarkKeyResolver
import com.arclune.domain.model.BookmarkType
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.MusicRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Unified music repository.
 *
 * The local unified library is:
 *   [LocalMusicSource] (MediaStore device songs, SongSource.DEVICE)
 *     UNION
 *   [DownloadedMediaDataSource] (completed ARCLUNE downloads, SongSource.ARCLUNE_DOWNLOAD)
 *     UNION
 *   [SavedProviderTrackDataSource] (saved provider tracks, SongSource.ARCLUNE_DOWNLOAD)
 *
 * MediaStore remains source of truth for device-owned music.
 * ARCLUNE download records remain source of truth for ARCLUNE-owned downloads.
 * Saved provider tracks remain source of truth for saved catalog entries.
 * Songs are never duplicated between sources: each source owns its identity space.
 */
@Singleton
class MusicRepositoryImpl internal constructor(
    private val localMusicSource: LocalMusicSource,
    private val downloadedMediaDataSource: DownloadedMediaDataSource,
    private val savedProviderTrackDataSource: SavedProviderTrackDataSource,
    private val favoriteDao: FavoriteDao,
    private val playlistDao: PlaylistDao,
    private val playlistSongDao: PlaylistSongDao,
    private val historyDao: HistoryDao,
    private val curatedSource: CuratedPlaylistDataSource,
    private val bookmarkDao: BookmarkDao?,
    @Dispatcher(ArcluneDispatchers.Default) private val defaultDispatcher: CoroutineDispatcher,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    private val settingsRepository: com.arclune.domain.repository.SettingsRepository?,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : MusicRepository {

    @Inject
    constructor(
        localMusicSource: LocalMusicSource,
        downloadedMediaDataSource: DownloadedMediaDataSource,
        savedProviderTrackDataSource: SavedProviderTrackDataSource,
        favoriteDao: FavoriteDao,
        playlistDao: PlaylistDao,
        playlistSongDao: PlaylistSongDao,
        historyDao: HistoryDao,
        curatedSource: CuratedPlaylistDataSource,
        bookmarkDao: BookmarkDao,
        settingsRepository: com.arclune.domain.repository.SettingsRepository,
        @Dispatcher(ArcluneDispatchers.Default) defaultDispatcher: CoroutineDispatcher,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ) : this(
        localMusicSource = localMusicSource,
        downloadedMediaDataSource = downloadedMediaDataSource,
        savedProviderTrackDataSource = savedProviderTrackDataSource,
        favoriteDao = favoriteDao,
        playlistDao = playlistDao,
        playlistSongDao = playlistSongDao,
        historyDao = historyDao,
        curatedSource = curatedSource,
        bookmarkDao = bookmarkDao as BookmarkDao?,
        defaultDispatcher = defaultDispatcher,
        ioDispatcher = ioDispatcher,
        settingsRepository = settingsRepository,
        marker = Unit
    )

    constructor(
        localMusicSource: LocalMusicSource,
        downloadedMediaDataSource: DownloadedMediaDataSource,
        savedProviderTrackDataSource: SavedProviderTrackDataSource,
        favoriteDao: FavoriteDao,
        playlistDao: PlaylistDao,
        playlistSongDao: PlaylistSongDao,
        historyDao: HistoryDao,
        curatedSource: CuratedPlaylistDataSource,
        defaultDispatcher: CoroutineDispatcher,
        ioDispatcher: CoroutineDispatcher
    ) : this(
        localMusicSource,
        downloadedMediaDataSource,
        savedProviderTrackDataSource,
        favoriteDao,
        playlistDao,
        playlistSongDao,
        historyDao,
        curatedSource,
        null,
        defaultDispatcher,
        ioDispatcher,
        null,
        Unit
    )

    constructor(
        localMusicSource: LocalMusicSource,
        downloadedMediaDataSource: DownloadedMediaDataSource,
        savedProviderTrackDataSource: SavedProviderTrackDataSource,
        favoriteDao: FavoriteDao,
        playlistDao: PlaylistDao,
        playlistSongDao: PlaylistSongDao,
        historyDao: HistoryDao,
        curatedSource: CuratedPlaylistDataSource
    ) : this(
        localMusicSource,
        downloadedMediaDataSource,
        savedProviderTrackDataSource,
        favoriteDao,
        playlistDao,
        playlistSongDao,
        historyDao,
        curatedSource,
        null,
        Dispatchers.Default,
        Dispatchers.IO,
        null,
        Unit
    )

    constructor(
        localMusicSource: LocalMusicSource,
        downloadedMediaDataSource: DownloadedMediaDataSource,
        savedProviderTrackDataSource: SavedProviderTrackDataSource,
        favoriteDao: FavoriteDao,
        playlistDao: PlaylistDao,
        playlistSongDao: PlaylistSongDao,
        historyDao: HistoryDao
    ) : this(
        localMusicSource,
        downloadedMediaDataSource,
        savedProviderTrackDataSource,
        favoriteDao,
        playlistDao,
        playlistSongDao,
        historyDao,
        CuratedPlaylistDataSource.empty(),
        null,
        Dispatchers.Default,
        Dispatchers.IO,
        null,
        Unit
    )

    // ── Unified song list (device + downloaded + saved provider tracks) ────────────

    /**
     * Reactive flow that emits the merged union of device songs, completed
     * ARCLUNE downloads, and saved provider tracks. Re-emits whenever any source changes.
     * Aggressively deduplicates local duplicates so they merge into a single UI item.
     */
    // Phase 1.1: the aggressive O(n²) dedupe runs per union emission. All
    // collectors are Main (stateIn(viewModelScope)), so without flowOn every
    // MediaStore/download/save change would sort the whole library on the UI
    // thread. Upstream sources already confine their own I/O to IO; the union
    // transform itself is CPU-bound and belongs on Default.
    override fun getSongs(): Flow<List<Song>> =
        combine(
            localMusicSource.observeSongs().catch { e ->
                if (e is SecurityException) emit(emptyList()) else throw e
            },
            downloadedMediaDataSource.observeDownloadedSongs(),
            savedProviderTrackDataSource.observeSavedTracks()
        ) { deviceSongs, downloadedSongs, savedTracks ->
            DownloadedMediaDataSource.deduplicateLibrarySongs(deviceSongs + downloadedSongs + savedTracks)
        }
            .distinctUntilChanged()
            .flowOn(defaultDispatcher)

    override fun getAlbums(): Flow<List<Album>> =
        getSongs()
            .map { songs -> LocalMusicSource.deriveAlbums(songs) }
            .distinctUntilChanged()
            .flowOn(defaultDispatcher)

    override fun getArtists(): Flow<List<Artist>> =
        getSongs()
            .map { songs -> LocalMusicSource.deriveArtists(songs) }
            .distinctUntilChanged()
            .flowOn(defaultDispatcher)

    override fun searchSongs(query: String): Flow<List<Song>> =
        getSongs()
            .map { songs -> LocalMusicSource.searchSongs(songs, query) }
            .distinctUntilChanged()
            .flowOn(defaultDispatcher)

    override fun getPlaylists(): Flow<List<Playlist>> {
        val dismissedFlow = settingsRepository?.dismissedCuratedPlaylistIds
            ?: kotlinx.coroutines.flow.flowOf(emptySet())
        return combine(
            playlistDao.observePlaylistsWithCounts(),
            dismissedFlow
        ) { list, dismissedCuratedIds ->
            val userPlaylists = list
                .filter { row -> !CuratedPlaylistDataSource.isCurated(row.id) }
                .map { e ->
                    Playlist(
                        id = e.id,
                        name = e.name,
                        songCount = e.songCount,
                        createdAt = e.createdAt,
                        coverPath = e.coverPath
                    )
                }
            val visibleCurated = curatedSource.getCuratedPlaylists().filter { curated ->
                val webId = curated.curatedId ?: CuratedPlaylistDataSource.curatedWebIdFor(curated.id)
                webId == null || webId !in dismissedCuratedIds
            }
            visibleCurated + userPlaylists
        }.flowOn(Dispatchers.Default)
    }

    override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = getPlaylists()

    override fun getFavoriteSongIds(): Flow<Set<MediaId>> {
        val dao = bookmarkDao ?: return favoriteDao.observeFavoriteIds().map { list -> list.map { MediaId(it) }.toSet() }
        return dao.observeByType(BookmarkType.SONG.storageValue).map { entities ->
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
    }

    /**
     * Recently played songs, resolved against the unified library so that
     * ARCLUNE downloads and saved provider tracks appear correctly in history surfaces.
     *
     * Streamed playback records stable `saved_<id>` rows (see
     * PersistStreamedSongUseCase). When that song is later downloaded, the
     * library dedupe prefers the download representative and the raw
     * `saved_<id>` no longer hits the id map — the provider-identity
     * fallback below resolves it to the surviving representative instead,
     * so the same logical song stays in history across stream → download.
     */
    // Phase 1.1: this map performs snapshot I/O (device/download/saved) plus a
    // full-library dedupe per history emission (i.e. on every played track).
    // Confined to IO so Main collectors never orchestrate that fan-in.
    override fun getRecentlyPlayedSongs(): Flow<List<Song>> =
        historyDao.observeRecentSongIds(50).map { ids ->
            if (ids.isEmpty()) emptyList()
            else {
                val device = try { localMusicSource.getSongs() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                val downloaded = try { downloadedMediaDataSource.getDownloadedSongs() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                val saved = try { savedProviderTrackDataSource.getSavedTracks() } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                val allSongs = DownloadedMediaDataSource.deduplicateLibrarySongs(device + downloaded + saved)
                val map = allSongs.associateBy { it.id.value }
                val byProvider = mutableMapOf<String, Song>()
                for (song in allSongs) {
                    val provider = ProviderFormatter.canonicalProviderId(song.providerId)
                        .takeIf { it.isNotBlank() } ?: continue
                    val track = song.providerTrackId?.takeIf { it.isNotBlank() } ?: continue
                    byProvider.putIfAbsent("$provider:$track", song)
                }
                ids.mapNotNull { id ->
                    map[id] ?: resolveStreamedIdentity(id)?.let { byProvider[it] }
                }.distinctBy { it.id.value }
            }
        }.flowOn(Dispatchers.IO)


    private suspend fun getCanonicalProviderKey(rawId: String): String? {
        if (rawId.isBlank()) return null
        for (prefix in listOf("full:", "online:", "preview:")) {
            if (rawId.startsWith(prefix)) {
                val rest = rawId.removePrefix(prefix)
                val provider = ProviderFormatter.canonicalProviderId(rest.substringBefore(":"))
                val track = rest.substringAfter(":", "")
                if (provider.isNotBlank() && track.isNotBlank()) return "$provider:$track"
            }
        }
        if (rawId.startsWith("saved_")) {
            val dbId = rawId.removePrefix("saved_").toLongOrNull() ?: return null
            return try {
                val saved = savedProviderTrackDataSource.getSavedTrackById(dbId) ?: return null
                val provider = ProviderFormatter.canonicalProviderId(saved.providerId)
                    .takeIf { it.isNotBlank() } ?: return null
                val track = saved.providerTrackId?.takeIf { it.isNotBlank() } ?: return null
                "$provider:$track"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (rawId.startsWith("download_")) {
            val downloadId = DownloadedMediaDataSource.downloadIdFromSongId(MediaId(rawId)) ?: return null
            return try {
                val entity = downloadedMediaDataSource.getDownloadEntity(downloadId) ?: return null
                val provider = ProviderFormatter.canonicalProviderId(entity.provider)
                    .takeIf { it.isNotBlank() } ?: return null
                val track = entity.providerItemId.takeIf { it.isNotBlank() } ?: return null
                "$provider:$track"
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }
        if (rawId.contains(":") && !rawId.startsWith("file:") && !rawId.startsWith("content:") && !rawId.startsWith("http:") && !rawId.startsWith("https:")) {
            val provider = ProviderFormatter.canonicalProviderId(rawId.substringBefore(":"))
            val track = rawId.substringAfter(":")
            if (provider.isNotBlank() && track.isNotBlank()) return "$provider:$track"
        }
        val curated = curatedSource.findCuratedTrack(rawId)
        if (curated != null && !curated.providerId.isNullOrBlank() && !curated.providerTrackId.isNullOrBlank()) {
            val canonicalPid = ProviderFormatter.canonicalProviderId(curated.providerId)
                .ifBlank { curated.providerId.lowercase() }
            return "$canonicalPid:${curated.providerTrackId}"
        }
        return null
    }

    override suspend fun getEquivalentSongIds(songId: MediaId): Set<String> =
        getEquivalentSongIds(songId.value)

    private suspend fun getEquivalentSongIds(rawId: String): Set<String> {
        val out = mutableSetOf(rawId)
        val providerKey = getCanonicalProviderKey(rawId) ?: return out
        out.add(providerKey)
        val provider = providerKey.substringBefore(":")
        val trackId = providerKey.substringAfter(":")

        curatedSource.findCuratedTrack(providerKey)?.let {
            out.add(it.id.value)
        }

        try {
            savedProviderTrackDataSource.getSavedEntity(provider, trackId)?.let {
                out.add("saved_${it.id}")
            }
        } catch (_: Exception) {}

        try {
            downloadedMediaDataSource.getDownloadEntityByProvider(provider, trackId)?.let {
                out.add("download_${it.id}")
            }
        } catch (_: Exception) {}

        return out
    }

    /**
     * Maps a history row recorded for stream playback to the logical
     * provider identity (`provider:track`, lowercase provider) used by
     * [getRecentlyPlayedSongs]' fallback index. Returns null for plain
     * library ids, which resolve directly.
     */
    private suspend fun resolveStreamedIdentity(historyId: String): String? =
        getCanonicalProviderKey(historyId)

    override suspend fun toggleFavorite(songId: MediaId): Boolean {
        val ids = getEquivalentSongIds(songId.value)
        val providerKey = getCanonicalProviderKey(songId.value)
        val pid = providerKey?.substringBefore(":")?.takeIf { it.isNotBlank() }
        val remote = providerKey?.substringAfter(":", "")?.takeIf { it.isNotBlank() }
        val bDao = bookmarkDao
        if (bDao != null) {
            val canonicalKey = BookmarkKeyResolver.songKey(songId.value, pid, remote)
            val isSaved = bDao.isBookmarked(
                entityType = BookmarkType.SONG.storageValue,
                bookmarkKey = canonicalKey,
                localId = songId.value,
                providerId = pid,
                providerItemId = remote
            ) || ids.any { favoriteDao.isFavorite(it) }
            return if (isSaved) {
                bDao.deleteMatching(
                    entityType = BookmarkType.SONG.storageValue,
                    bookmarkKey = canonicalKey,
                    localId = songId.value,
                    providerId = pid,
                    providerItemId = remote
                )
                ids.forEach {
                    bDao.deleteByKey(BookmarkKeyResolver.songKey(it))
                    bDao.deleteByKey("song:local:$it")
                    favoriteDao.delete(it)
                }
                false
            } else {
                val hydratedSong = try {
                    getSongs().first().find { it.id == songId || it.id.value in ids }
                } catch (_: Exception) {
                    null
                } ?: curatedSource.findCuratedTrack(songId.value)
                bDao.upsert(
                    BookmarkEntity(
                        bookmarkKey = canonicalKey,
                        entityType = BookmarkType.SONG.storageValue,
                        canonicalId = if (pid != null && remote != null) "$pid:$remote" else songId.value,
                        localId = hydratedSong?.id?.value ?: songId.value,
                        providerId = pid,
                        providerItemId = remote,
                        routeToken = hydratedSong?.id?.value ?: songId.value,
                        title = hydratedSong?.title.orEmpty(),
                        subtitle = hydratedSong?.artist.orEmpty(),
                        artworkUrl = hydratedSong?.artworkUri?.toString()?.takeIf { it.isNotBlank() },
                        year = hydratedSong?.year ?: 0,
                        durationMs = hydratedSong?.durationMs ?: 0L,
                        createdAt = System.currentTimeMillis()
                    )
                )
                favoriteDao.insert(FavoriteEntity(songId = songId.value))
                true
            }
        }
        val isFav = ids.any { favoriteDao.isFavorite(it) }
        return if (isFav) {
            ids.forEach { favoriteDao.delete(it) }
            false
        } else {
            favoriteDao.insert(FavoriteEntity(songId = songId.value))
            true
        }
    }

    override suspend fun createPlaylist(name: String): Long {
        val trimmed = name.trim()
        require(trimmed.isNotBlank()) { "Playlist name cannot be blank" }
        return playlistDao.insert(PlaylistEntity(name = trimmed))
    }

    override suspend fun renamePlaylist(playlistId: Long, newName: String) {
        if (CuratedPlaylistDataSource.isCurated(playlistId)) {
            android.util.Log.w("MusicRepositoryImpl", "Cannot rename curated playlist $playlistId")
            return
        }
        val trimmed = newName.trim()
        require(trimmed.isNotBlank()) { "Playlist name cannot be blank" }
        playlistDao.rename(playlistId, trimmed, System.currentTimeMillis())
        val updated = playlistDao.getPlaylistWithCount(playlistId)
        if (updated != null) {
            bookmarkDao?.updatePlaylistSnapshot(
                playlistId = playlistId.toString(),
                title = updated.name,
                trackCount = updated.songCount,
                artworkUrl = updated.coverPath
            )
        }
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        if (CuratedPlaylistDataSource.isCurated(playlistId)) {
            val webId = CuratedPlaylistDataSource.curatedWebIdFor(playlistId)
            if (webId != null) {
                settingsRepository?.dismissCuratedPlaylist(webId)
            }
            bookmarkDao?.deletePlaylistBookmark(playlistId.toString())
            return
        }
        playlistDao.delete(playlistId)
        bookmarkDao?.deletePlaylistBookmark(playlistId.toString())
    }

    override suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?) {
        if (CuratedPlaylistDataSource.isCurated(playlistId)) {
            android.util.Log.w("MusicRepositoryImpl", "Cannot update cover of curated playlist $playlistId")
            return
        }
        playlistDao.updateCoverPath(playlistId, coverPath, System.currentTimeMillis())
        val updated = playlistDao.getPlaylistWithCount(playlistId)
        if (updated != null) {
            bookmarkDao?.updatePlaylistSnapshot(
                playlistId = playlistId.toString(),
                title = updated.name,
                trackCount = updated.songCount,
                artworkUrl = updated.coverPath
            )
        }
    }

    /**
     * Playlist songs resolved against the unified library (device + downloaded + saved provider tracks).
     *
     * PLAYLIST MEMBERSHIP != DOWNLOAD STATE: a playlist item is representable whether the
     * track was never downloaded (saved provider metadata), is downloaded (local file), or
     * was downloaded and the local file is gone (download record retained → streaming
     * fallback via the stable provider identity). Rows are never deleted merely because a
     * local file is absent; only references with no recoverable metadata at all
     * (deleted device file, removed download record) are dropped from the hydrated view —
     * the `playlist_songs` row itself is retained.
     */
    // Phase 1.1: map-building plus suspend stale-ref hydration per emission.
    // The inner DAO calls already hop to IO internally; flowOn keeps the
    // orchestration itself off the Main collector.
    override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> =
        if (CuratedPlaylistDataSource.isCurated(playlistId)) {
            val baseTracks = curatedSource.getCuratedTracks(playlistId)
            getSongs().map { allSongs ->
                val mapByComposite = allSongs.filter { !it.providerId.isNullOrBlank() && !it.providerTrackId.isNullOrBlank() }
                    .associateBy {
                        val canonicalPid = ProviderFormatter.canonicalProviderId(it.providerId)
                            .ifBlank { it.providerId!!.lowercase() }
                        "$canonicalPid:${it.providerTrackId}"
                    }
                val mapByMediaId = allSongs.associateBy { it.id.value }
                val seenIds = HashSet<String>(baseTracks.size)

                baseTracks.mapNotNull { curated ->
                    val canonicalPid = ProviderFormatter.canonicalProviderId(curated.providerId)
                        .ifBlank { curated.providerId?.lowercase().orEmpty() }
                    val compositeKey = if (canonicalPid.isNotBlank() && !curated.providerTrackId.isNullOrBlank()) {
                        "$canonicalPid:${curated.providerTrackId}"
                    } else null
                    val resolved = (compositeKey?.let { mapByComposite[it] })
                        ?: mapByMediaId[curated.id.value]
                        ?: curated
                    if (seenIds.add(resolved.id.value)) resolved else null
                }
            }.distinctUntilChanged().flowOn(Dispatchers.Default)
        } else {
            combine(
                playlistSongDao.observeSongs(playlistId),
                getSongs()
            ) { playlistEntities, allSongs ->
                if (playlistEntities.isEmpty()) emptyList()
                else {
                    val map = allSongs.associateBy { it.id.value }
                    val providerCompositeMap = HashMap<String, Song>(allSongs.size)
                    for (s in allSongs) {
                        val pid = s.providerId?.takeIf { it.isNotBlank() } ?: continue
                        val ptid = s.providerTrackId?.takeIf { it.isNotBlank() } ?: continue
                        val canonicalPid = ProviderFormatter.canonicalProviderId(pid)
                            .ifBlank { pid.lowercase() }
                        providerCompositeMap.putIfAbsent("$canonicalPid:$ptid", s)
                    }
                    val seenResolvedIds = HashSet<String>(playlistEntities.size)
                    playlistEntities.mapNotNull { entity ->
                        val canonicalKey = if (entity.songId.contains(":") && !entity.songId.startsWith("file:") && !entity.songId.startsWith("content:")) {
                            val canonicalPid = ProviderFormatter.canonicalProviderId(entity.songId.substringBefore(":"))
                                .ifBlank { entity.songId.substringBefore(":").lowercase() }
                            "$canonicalPid:${entity.songId.substringAfter(":")}"
                        } else entity.songId
                        val resolved = map[entity.songId]
                            ?: providerCompositeMap[canonicalKey]
                            ?: providerCompositeMap[entity.songId]
                            ?: resolveStalePlaylistRef(entity.songId)
                        if (resolved != null && seenResolvedIds.add(resolved.id.value)) resolved else null
                    }
                }
            }.distinctUntilChanged().flowOn(Dispatchers.IO)
        }

    /**
     * Recovers a playlist reference that is absent from the live unified library.
     *
     * - `saved_<id>`: saved provider track reachable directly (flow-timing safety net).
     * - `download_<id>`: download record exists but the file is gone/incomplete →
     *   streaming placeholder built from the retained download metadata, carrying the
     *   stable provider identity with [Uri.EMPTY] so the playback resolver streams it
     *   and the UI never reports it as downloaded.
     * - Curated tracks: resolved via [CuratedPlaylistDataSource].
     *
     * Returns null only when no metadata survives (row deleted); the playlist row itself
     * is left untouched.
     */
    private suspend fun resolveStalePlaylistRef(songId: String): Song? {
        return try {
            when {
                songId.startsWith("saved_") -> {
                    val savedId = songId.removePrefix("saved_").toLongOrNull() ?: return null
                    savedProviderTrackDataSource.getSavedTrackById(savedId)
                }
                songId.startsWith("download_") -> {
                    val downloadId =
                        DownloadedMediaDataSource.downloadIdFromSongId(MediaId(songId)) ?: return null
                    val entity = downloadedMediaDataSource.getDownloadEntity(downloadId) ?: return null
                    entity.toStreamingFallback()
                }
                else -> {
                    curatedSource.findCuratedTrack(songId)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun DownloadEntity.toStreamingFallback(): Song {
        val artUri = artworkUrl?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
            ?: localArtworkUri?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }
        val parsedGenres = DownloadedMediaDataSource.parseGenres(genres)
        val canonicalPid = ProviderFormatter.canonicalProviderId(provider)
            .ifBlank { provider }
        return Song(
            id = MediaId("download_$id"),
            title = title.ifBlank { "Unknown Title" },
            artist = artist.ifBlank { "Unknown Artist" },
            album = album?.takeIf { it.isNotBlank() } ?: "Unknown Album",
            durationMs = durationMs,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY, // No valid local file: resolver falls back to provider streaming.
            artworkUri = artUri,
            lyricsUri = null,
            trackNumber = trackNumber,
            year = year,
            dateAdded = createdAt,
            sizeBytes = 0L,
            displayName = title,
            relativePath = null,
            providerId = canonicalPid.takeIf { it.isNotBlank() },
            providerTrackId = providerItemId.takeIf { it.isNotBlank() },
            discNumber = discNumber,
            genre = parsedGenres.firstOrNull(),
            language = language?.takeIf { it.isNotBlank() },
            providerAlbumId = providerAlbumId?.takeIf { it.isNotBlank() },
            providerArtistId = providerArtistId?.takeIf { it.isNotBlank() },
            genres = parsedGenres
        )
    }

    suspend fun getPlaylistSongIds(playlistId: Long): List<String> =
        playlistSongDao.getSongs(playlistId).map { it.songId }

    override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
        if (CuratedPlaylistDataSource.isCurated(playlistId)) {
            android.util.Log.w("MusicRepositoryImpl", "Cannot add song to curated playlist $playlistId")
            return
        }
        val existingSongs = playlistSongDao.getSongs(playlistId)
        val equivalentIds = getEquivalentSongIds(songId.value)
        if (existingSongs.any { it.songId in equivalentIds }) {
            return
        }
        playlistSongDao.insertWithPosition(playlistId, songId.value)
    }

    override suspend fun addSongsToPlaylist(playlistId: Long, songIds: List<MediaId>) {
        if (CuratedPlaylistDataSource.isCurated(playlistId) || songIds.isEmpty()) return
        val existingIds = playlistSongDao.getSongs(playlistId).mapTo(HashSet()) { it.songId }
        val toInsert = ArrayList<String>(songIds.size)
        for (songId in songIds) {
            val rawId = songId.value
            if (rawId in existingIds) continue
            val equivalentIds = getEquivalentSongIds(rawId)
            if (equivalentIds.any { it in existingIds }) continue
            existingIds.add(rawId)
            existingIds.addAll(equivalentIds)
            toInsert.add(rawId)
        }
        if (toInsert.isNotEmpty()) {
            playlistSongDao.insertAllWithPositions(playlistId, toInsert)
        }
    }

    override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {
        if (CuratedPlaylistDataSource.isCurated(playlistId)) {
            android.util.Log.w("MusicRepositoryImpl", "Cannot remove song from curated playlist $playlistId")
            return
        }
        val equivalentIds = getEquivalentSongIds(songId.value)
        for (id in equivalentIds) {
            playlistSongDao.delete(playlistId, id)
        }
    }

    override suspend fun reorderPlaylistSongs(playlistId: Long, orderedSongIds: List<MediaId>) {
        if (CuratedPlaylistDataSource.isCurated(playlistId)) {
            android.util.Log.w("MusicRepositoryImpl", "Cannot reorder curated playlist $playlistId")
            return
        }
        playlistSongDao.reorderSongs(playlistId, orderedSongIds.map { it.value })
    }

    override suspend fun recordRecentlyPlayed(songId: MediaId) {
        historyDao.insert(HistoryEntity(songId = songId.value, playedAt = System.currentTimeMillis()))
    }

    override suspend fun clearHistory() {
        historyDao.clear()
    }

    override suspend fun isFavorite(songId: MediaId): Boolean {
        val ids = getEquivalentSongIds(songId.value)
        val bDao = bookmarkDao
        if (bDao != null) {
            val providerKey = getCanonicalProviderKey(songId.value)
            val pid = providerKey?.substringBefore(":")?.takeIf { it.isNotBlank() }
            val remote = providerKey?.substringAfter(":", "")?.takeIf { it.isNotBlank() }
            val canonicalKey = BookmarkKeyResolver.songKey(songId.value, pid, remote)
            if (bDao.isBookmarked(BookmarkType.SONG.storageValue, canonicalKey, songId.value, pid, remote)) {
                return true
            }
        }
        return ids.any { favoriteDao.isFavorite(it) }
    }

    override fun observeIsFavorite(songId: MediaId): Flow<Boolean> {
        val bDao = bookmarkDao ?: return favoriteDao.observeFavoriteIds().map { allFavs ->
            val favSet = allFavs.toSet()
            val ids = getEquivalentSongIds(songId.value)
            ids.any { it in favSet }
        }.flowOn(Dispatchers.IO)
        return bDao.observeByType(BookmarkType.SONG.storageValue).map { entities ->
            val ids = getEquivalentSongIds(songId.value)
            val providerKey = getCanonicalProviderKey(songId.value)
            val canonicalKey = BookmarkKeyResolver.songKey(
                songId.value,
                providerKey?.substringBefore(":"),
                providerKey?.substringAfter(":", "")
            )
            entities.any { entity ->
                entity.bookmarkKey == canonicalKey ||
                    entity.localId in ids ||
                    entity.routeToken in ids ||
                    entity.canonicalId in ids ||
                    (providerKey != null && entity.providerId != null && entity.providerItemId != null &&
                        "${entity.providerId}:${entity.providerItemId}" == providerKey)
            }
        }.flowOn(Dispatchers.IO)
    }

    override suspend fun deleteLocalSong(song: Song): Boolean = withContext(Dispatchers.IO) {
        try {
            // 1. Resolve local file path
            var targetFile: File? = null

            // Try uri if file:// scheme
            if (song.uri.scheme == "file") {
                song.uri.path?.let { p ->
                    val f = File(p)
                    if (f.exists()) targetFile = f
                }
            }

            // Try relativePath + displayName
            val dName = song.displayName
            if (targetFile == null && !dName.isNullOrBlank()) {
                val rel = song.relativePath
                if (!rel.isNullOrBlank()) {
                    val f = File(rel, dName)
                    if (f.exists()) targetFile = f
                }
            }

            // Try downloadedMediaDataSource destination
            if (targetFile == null) {
                targetFile = downloadedMediaDataSource.getDownloadDestinationFile(song.id)
            }

            val lyricsPath = if (song.lyricsUri?.scheme == "file") song.lyricsUri?.path else null

            // Extract IDs for downloads and saved provider tracks
            val downloadId = DownloadedMediaDataSource.downloadIdFromSongId(song.id)
            val savedTrackId = if (song.id.value.startsWith("saved_")) {
                song.id.value.removePrefix("saved_").toLongOrNull()
            } else {
                null
            }

            // 2. Room transaction covers: Song database row, Playlist-to-song relationships, Favorite relationships, History, and local File deletion
            playlistSongDao.deleteSongTransaction(
                songId = song.id.value,
                downloadId = downloadId,
                savedTrackId = savedTrackId,
                filePath = targetFile?.absolutePath,
                lyricsPath = lyricsPath
            )

            // Clear local music source cache so reactive Flow immediately reflects the deletion
            localMusicSource.clearCache()
            true
        } catch (e: Exception) {
            android.util.Log.e("MusicRepositoryImpl", "Failed to delete song ${song.id.value}", e)
            false
        }
    }
}
