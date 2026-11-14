package com.arclune.data.sources

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.db.SavedProviderTrackDao
import com.arclune.data.db.SavedProviderTrackEntity
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves saved provider tracks into playable [Song] objects.
 * Delegates to the appropriate [MusicProvider] for stream URL resolution.
 */
@Singleton
class SavedProviderTrackDataSource @Inject constructor(
    private val savedTrackDao: SavedProviderTrackDao,
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    /**
     * Reactive stream of currently valid saved provider tracks as playable Songs.
     * Emits a new list whenever the saved tracks table changes.
     */
    // Phase 1.1: keep mapping off the Main collector for consistency with the
    // sibling download/media sources (Uri parsing per row, per emission).
    fun observeSavedTracks(): Flow<List<Song>> =
        savedTrackDao.observeAll().map { entities ->
            entities.mapNotNull { it.toSong(providers) }
        }.flowOn(ioDispatcher)

    /**
     * One-shot snapshot of currently valid saved provider tracks as playable Songs.
     */
    suspend fun getSavedTracks(): List<Song> = withContext(ioDispatcher) {
        val entities = savedTrackDao.observeAll().first()
        entities.mapNotNull { it.toSong(providers) }
    }

    /**
     * Save a provider track to the local library.
     * Returns the saved entity ID.
     */
    suspend fun saveTrack(track: ProviderTrack): Long = withContext(ioDispatcher) {
        val existing = savedTrackDao.findByProviderTrack(track.providerId, track.providerTrackId)
        if (existing != null) {
            return@withContext existing.id
        }

        val entity = track.toEntity()
        val insertedId = savedTrackDao.insert(entity)
        if (insertedId > 0) insertedId else (savedTrackDao.findByProviderTrack(track.providerId, track.providerTrackId)?.id ?: insertedId)
    }

    /**
     * Get saved entity by provider and provider track id.
     */
    suspend fun getSavedEntity(provider: String, providerTrackId: String): SavedProviderTrackEntity? = withContext(ioDispatcher) {
        savedTrackDao.findByProviderTrack(provider, providerTrackId)
    }

    /**
     * Remove a saved track from the library.
     */
    suspend fun removeTrack(provider: String, providerTrackId: String) = withContext(ioDispatcher) {
        val existing = savedTrackDao.findByProviderTrack(provider, providerTrackId)
        existing?.let { savedTrackDao.delete(it.id) }
    }

    /**
     * Check if a provider track is saved.
     */
    suspend fun isSaved(provider: String, providerTrackId: String): Boolean = withContext(ioDispatcher) {
        savedTrackDao.findByProviderTrack(provider, providerTrackId) != null
    }

    /**
     * Get saved track by ID for playback resolution.
     */
    suspend fun getSavedTrackById(id: Long): Song? = withContext(ioDispatcher) {
        val entity = savedTrackDao.getById(id)
        entity?.toSong(providers)
    }

    private fun SavedProviderTrackEntity.toSong(providers: List<MusicProvider>): Song? {
        val musicProvider = providers.find {
            it.providerId.equals(this.provider, ignoreCase = true) ||
            (it.providerId.equals("internet_archive", ignoreCase = true) &&
                (this.provider.equals("archiveorg", ignoreCase = true) || this.provider.equals("archive", ignoreCase = true))) ||
            (it.providerId.equals("netease", ignoreCase = true) && this.provider.equals("163", ignoreCase = true))
        }
        val effectiveProviderId = musicProvider?.providerId ?: this.provider

        // Stable identity: "saved_${entity.id}" is deterministic across restarts
        val songId = MediaId("saved_$id")
        val artworkUri = artworkUrl?.let { Uri.parse(it) }

        // Only iTunes uses the 30s previewUrl as an initial URI; full-stream providers must have
        // Uri.EMPTY so isSavedProviderTrack triggers full-stream resolution at playback time.
        val initialUri = if (effectiveProviderId.equals("itunes", ignoreCase = true)) {
            previewUrl?.let { Uri.parse(it) } ?: Uri.EMPTY
        } else {
            Uri.EMPTY
        }

        return Song(
            id = songId,
            title = title,
            artist = artist,
            album = album?.takeIf { it.isNotBlank() } ?: "Unknown Album",
            durationMs = durationMs,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = initialUri,
            artworkUri = artworkUri,
            lyricsUri = null,
            trackNumber = 0,
            year = releaseDate?.take(4)?.toIntOrNull() ?: 0,
            dateAdded = savedAt,
            sizeBytes = 0L,
            displayName = title,
            relativePath = null,
            providerId = effectiveProviderId,
            providerTrackId = providerTrackId
        )
    }
}

private fun ProviderTrack.toEntity(): SavedProviderTrackEntity {
    val gson = Gson()
    return SavedProviderTrackEntity(
        provider = providerId,
        providerTrackId = providerTrackId,
        title = title,
        artist = artist,
        album = album,
        artworkUrl = artworkUrl,
        durationMs = durationMs,
        previewUrl = previewUrl,
        genres = gson.toJson(genres),
        releaseDate = releaseDate,
        licenseUrl = licenseUrl,
        extraMetadata = gson.toJson(extra),
        savedAt = System.currentTimeMillis()
    )
}