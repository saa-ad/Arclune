package com.arclune.data.repository

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.data.db.BookmarkDao
import com.arclune.data.db.BookmarkEntity
import com.arclune.data.db.FollowedArtistDao
import com.arclune.data.db.FollowedArtistEntity
import com.arclune.data.db.SavedAlbumDao
import com.arclune.data.db.SavedAlbumEntity
import com.arclune.domain.model.BookmarkKeyResolver
import com.arclune.domain.model.BookmarkType
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.repository.AlbumSaveTarget
import com.arclune.domain.repository.ArtistFollowTarget
import com.arclune.domain.repository.CollectionLibraryRepository
import com.arclune.domain.repository.FollowedArtistRecord
import com.arclune.domain.repository.SavedAlbumRecord
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class CollectionLibraryRepositoryImpl internal constructor(
    private val savedAlbumDao: SavedAlbumDao,
    private val followedArtistDao: FollowedArtistDao,
    private val bookmarkDao: BookmarkDao?,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    @Suppress("UNUSED_PARAMETER") marker: Unit
) : CollectionLibraryRepository {

    @Inject
    constructor(
        savedAlbumDao: SavedAlbumDao,
        followedArtistDao: FollowedArtistDao,
        bookmarkDao: BookmarkDao,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ) : this(
        savedAlbumDao = savedAlbumDao,
        followedArtistDao = followedArtistDao,
        bookmarkDao = bookmarkDao as BookmarkDao?,
        ioDispatcher = ioDispatcher,
        marker = Unit
    )

    // Backward-compatible constructor for existing persistence tests
    constructor(
        savedAlbumDao: SavedAlbumDao,
        followedArtistDao: FollowedArtistDao,
        ioDispatcher: CoroutineDispatcher
    ) : this(
        savedAlbumDao = savedAlbumDao,
        followedArtistDao = followedArtistDao,
        bookmarkDao = null,
        ioDispatcher = ioDispatcher,
        marker = Unit
    )

    override fun observeSavedAlbums(): Flow<List<SavedAlbumRecord>> {
        val dao = bookmarkDao
        return if (dao != null) {
            dao.observeByType(BookmarkType.ALBUM.storageValue)
                .map { entities -> entities.map { it.toSavedAlbumRecord() } }
                .flowOn(ioDispatcher)
        } else {
            savedAlbumDao.observeAll()
                .map { entities -> entities.map { it.toRecord() } }
                .flowOn(ioDispatcher)
        }
    }

    override fun observeFollowedArtists(): Flow<List<FollowedArtistRecord>> {
        val dao = bookmarkDao
        return if (dao != null) {
            dao.observeByType(BookmarkType.ARTIST.storageValue)
                .map { entities -> entities.map { it.toFollowedArtistRecord() } }
                .flowOn(ioDispatcher)
        } else {
            followedArtistDao.observeAll()
                .map { entities -> entities.map { it.toRecord() } }
                .flowOn(ioDispatcher)
        }
    }

    override fun observeIsAlbumSaved(target: AlbumSaveTarget): Flow<Boolean> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(target.providerId).takeIf { it.isNotBlank() }
        val cleanRemoteId = target.providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
        val dao = bookmarkDao
        return if (dao != null) {
            dao.observeIsBookmarked(
                entityType = BookmarkType.ALBUM.storageValue,
                bookmarkKey = BookmarkKeyResolver.albumKey(target),
                localId = target.localAlbumId?.takeIf { it.isNotBlank() },
                providerId = canonicalPid,
                providerItemId = cleanRemoteId
            ).flowOn(ioDispatcher)
        } else {
            savedAlbumDao.observeIsSaved(
                albumKey = target.stableKey,
                localAlbumId = target.localAlbumId?.takeIf { it.isNotBlank() },
                providerId = canonicalPid,
                providerAlbumId = cleanRemoteId
            ).flowOn(ioDispatcher)
        }
    }

    override suspend fun toggleSaveAlbum(target: AlbumSaveTarget): Boolean = withContext(ioDispatcher) {
        val canonicalPid = ProviderFormatter.canonicalProviderId(target.providerId).takeIf { it.isNotBlank() }
        val cleanRemoteId = target.providerAlbumId?.trim()?.takeIf { it.isNotBlank() }
        val cleanLocal = target.localAlbumId?.takeIf { it.isNotBlank() }
        val dao = bookmarkDao
        if (dao != null) {
            val key = BookmarkKeyResolver.albumKey(target)
            val isCurrentlySaved = dao.isBookmarked(
                entityType = BookmarkType.ALBUM.storageValue,
                bookmarkKey = key,
                localId = cleanLocal,
                providerId = canonicalPid,
                providerItemId = cleanRemoteId
            )
            if (isCurrentlySaved) {
                dao.deleteMatching(
                    entityType = BookmarkType.ALBUM.storageValue,
                    bookmarkKey = key,
                    localId = cleanLocal,
                    providerId = canonicalPid,
                    providerItemId = cleanRemoteId
                )
                try {
                    savedAlbumDao.deleteMatching(
                        albumKey = target.stableKey,
                        localAlbumId = cleanLocal,
                        providerId = canonicalPid,
                        providerAlbumId = cleanRemoteId
                    )
                } catch (_: Exception) {}
                false
            } else {
                val now = System.currentTimeMillis()
                dao.upsert(
                    BookmarkEntity(
                        bookmarkKey = key,
                        entityType = BookmarkType.ALBUM.storageValue,
                        canonicalId = target.canonicalReleaseId?.takeIf { it.isNotBlank() } ?: target.stableKey,
                        localId = cleanLocal,
                        providerId = canonicalPid,
                        providerItemId = cleanRemoteId,
                        routeToken = target.routeToken,
                        title = target.title,
                        subtitle = target.artistName,
                        artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                        year = target.year,
                        trackCount = target.trackCount,
                        editionTag = target.editionTag?.takeIf { it.isNotBlank() },
                        releaseType = target.releaseType?.takeIf { it.isNotBlank() },
                        createdAt = now
                    )
                )
                try {
                    savedAlbumDao.upsert(
                        SavedAlbumEntity(
                            albumKey = target.stableKey,
                            canonicalReleaseId = target.canonicalReleaseId?.takeIf { it.isNotBlank() },
                            localAlbumId = cleanLocal,
                            providerId = canonicalPid,
                            providerAlbumId = cleanRemoteId,
                            routeToken = target.routeToken,
                            title = target.title,
                            artistName = target.artistName,
                            artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                            year = target.year,
                            trackCount = target.trackCount,
                            editionTag = target.editionTag?.takeIf { it.isNotBlank() },
                            releaseType = target.releaseType?.takeIf { it.isNotBlank() },
                            savedAt = now
                        )
                    )
                } catch (_: Exception) {}
                true
            }
        } else {
            val isCurrentlySaved = savedAlbumDao.observeIsSaved(
                albumKey = target.stableKey,
                localAlbumId = cleanLocal,
                providerId = canonicalPid,
                providerAlbumId = cleanRemoteId
            ).first()

            if (isCurrentlySaved) {
                savedAlbumDao.deleteMatching(
                    albumKey = target.stableKey,
                    localAlbumId = cleanLocal,
                    providerId = canonicalPid,
                    providerAlbumId = cleanRemoteId
                )
                false
            } else {
                savedAlbumDao.upsert(
                    SavedAlbumEntity(
                        albumKey = target.stableKey,
                        canonicalReleaseId = target.canonicalReleaseId?.takeIf { it.isNotBlank() },
                        localAlbumId = cleanLocal,
                        providerId = canonicalPid,
                        providerAlbumId = cleanRemoteId,
                        routeToken = target.routeToken,
                        title = target.title,
                        artistName = target.artistName,
                        artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                        year = target.year,
                        trackCount = target.trackCount,
                        editionTag = target.editionTag?.takeIf { it.isNotBlank() },
                        releaseType = target.releaseType?.takeIf { it.isNotBlank() },
                        savedAt = System.currentTimeMillis()
                    )
                )
                true
            }
        }
    }

    override fun observeIsArtistFollowed(target: ArtistFollowTarget): Flow<Boolean> {
        val canonicalPid = ProviderFormatter.canonicalProviderId(target.providerId).takeIf { it.isNotBlank() }
        val cleanRemoteId = target.providerArtistId?.trim()?.takeIf { it.isNotBlank() }
        val dao = bookmarkDao
        return if (dao != null) {
            dao.observeIsBookmarked(
                entityType = BookmarkType.ARTIST.storageValue,
                bookmarkKey = BookmarkKeyResolver.artistKey(target),
                localId = target.localArtistId?.takeIf { it.isNotBlank() },
                providerId = canonicalPid,
                providerItemId = cleanRemoteId
            ).flowOn(ioDispatcher)
        } else {
            followedArtistDao.observeIsFollowed(
                artistKey = target.stableKey,
                localArtistId = target.localArtistId?.takeIf { it.isNotBlank() },
                providerId = canonicalPid,
                providerArtistId = cleanRemoteId
            ).flowOn(ioDispatcher)
        }
    }

    override suspend fun toggleFollowArtist(target: ArtistFollowTarget): Boolean = withContext(ioDispatcher) {
        val canonicalPid = ProviderFormatter.canonicalProviderId(target.providerId).takeIf { it.isNotBlank() }
        val cleanRemoteId = target.providerArtistId?.trim()?.takeIf { it.isNotBlank() }
        val cleanLocal = target.localArtistId?.takeIf { it.isNotBlank() }
        val dao = bookmarkDao
        if (dao != null) {
            val key = BookmarkKeyResolver.artistKey(target)
            val isCurrentlyFollowed = dao.isBookmarked(
                entityType = BookmarkType.ARTIST.storageValue,
                bookmarkKey = key,
                localId = cleanLocal,
                providerId = canonicalPid,
                providerItemId = cleanRemoteId
            )
            if (isCurrentlyFollowed) {
                dao.deleteMatching(
                    entityType = BookmarkType.ARTIST.storageValue,
                    bookmarkKey = key,
                    localId = cleanLocal,
                    providerId = canonicalPid,
                    providerItemId = cleanRemoteId
                )
                try {
                    followedArtistDao.deleteMatching(
                        artistKey = target.stableKey,
                        localArtistId = cleanLocal,
                        providerId = canonicalPid,
                        providerArtistId = cleanRemoteId
                    )
                } catch (_: Exception) {}
                false
            } else {
                val now = System.currentTimeMillis()
                dao.upsert(
                    BookmarkEntity(
                        bookmarkKey = key,
                        entityType = BookmarkType.ARTIST.storageValue,
                        canonicalId = target.canonicalArtistId?.takeIf { it.isNotBlank() } ?: target.stableKey,
                        localId = cleanLocal,
                        providerId = canonicalPid,
                        providerItemId = cleanRemoteId,
                        routeToken = target.routeToken,
                        title = target.name,
                        subtitle = ProviderFormatter.format(canonicalPid).takeIf { canonicalPid != null } ?: "Artist",
                        artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                        createdAt = now
                    )
                )
                try {
                    followedArtistDao.upsert(
                        FollowedArtistEntity(
                            artistKey = target.stableKey,
                            canonicalArtistId = target.canonicalArtistId?.takeIf { it.isNotBlank() },
                            localArtistId = cleanLocal,
                            providerId = canonicalPid,
                            providerArtistId = cleanRemoteId,
                            routeToken = target.routeToken,
                            name = target.name,
                            artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                            followedAt = now
                        )
                    )
                } catch (_: Exception) {}
                true
            }
        } else {
            val isCurrentlyFollowed = followedArtistDao.observeIsFollowed(
                artistKey = target.stableKey,
                localArtistId = cleanLocal,
                providerId = canonicalPid,
                providerArtistId = cleanRemoteId
            ).first()

            if (isCurrentlyFollowed) {
                followedArtistDao.deleteMatching(
                    artistKey = target.stableKey,
                    localArtistId = cleanLocal,
                    providerId = canonicalPid,
                    providerArtistId = cleanRemoteId
                )
                false
            } else {
                followedArtistDao.upsert(
                    FollowedArtistEntity(
                        artistKey = target.stableKey,
                        canonicalArtistId = target.canonicalArtistId?.takeIf { it.isNotBlank() },
                        localArtistId = cleanLocal,
                        providerId = canonicalPid,
                        providerArtistId = cleanRemoteId,
                        routeToken = target.routeToken,
                        name = target.name,
                        artworkUrl = target.artworkUrl?.takeIf { it.isNotBlank() },
                        followedAt = System.currentTimeMillis()
                    )
                )
                true
            }
        }
    }

    private fun BookmarkEntity.toSavedAlbumRecord() = SavedAlbumRecord(
        albumKey = bookmarkKey.removePrefix("album:"),
        canonicalReleaseId = canonicalId.takeIf { it != bookmarkKey.removePrefix("album:") },
        localAlbumId = localId,
        providerId = providerId,
        providerAlbumId = providerItemId,
        routeToken = routeToken,
        title = title,
        artistName = subtitle,
        artworkUrl = artworkUrl,
        year = year,
        trackCount = trackCount,
        editionTag = editionTag,
        releaseType = releaseType,
        savedAt = createdAt
    )

    private fun BookmarkEntity.toFollowedArtistRecord() = FollowedArtistRecord(
        artistKey = bookmarkKey.removePrefix("artist:"),
        canonicalArtistId = canonicalId.takeIf { it != bookmarkKey.removePrefix("artist:") },
        localArtistId = localId,
        providerId = providerId,
        providerArtistId = providerItemId,
        routeToken = routeToken,
        name = title,
        artworkUrl = artworkUrl,
        followedAt = createdAt
    )

    private fun SavedAlbumEntity.toRecord() = SavedAlbumRecord(
        albumKey = albumKey,
        canonicalReleaseId = canonicalReleaseId,
        localAlbumId = localAlbumId,
        providerId = providerId,
        providerAlbumId = providerAlbumId,
        routeToken = routeToken,
        title = title,
        artistName = artistName,
        artworkUrl = artworkUrl,
        year = year,
        trackCount = trackCount,
        editionTag = editionTag,
        releaseType = releaseType,
        savedAt = savedAt
    )

    private fun FollowedArtistEntity.toRecord() = FollowedArtistRecord(
        artistKey = artistKey,
        canonicalArtistId = canonicalArtistId,
        localArtistId = localArtistId,
        providerId = providerId,
        providerArtistId = providerArtistId,
        routeToken = routeToken,
        name = name,
        artworkUrl = artworkUrl,
        followedAt = followedAt
    )
}
