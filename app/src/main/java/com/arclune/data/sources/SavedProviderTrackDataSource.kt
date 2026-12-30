package com.arclune.data.sources

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.db.SavedProviderTrackDao
import com.arclune.data.db.SavedProviderTrackEntity
import com.arclune.data.db.findByCanonicalProviderTrack
import com.arclune.domain.catalog.extractCatalogProvenance
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderFormatter
import com.arclune.domain.provider.ProviderTrack
import com.google.gson.Gson
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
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
        savedTrackDao.observeAll()
            .map { entities -> entities.mapNotNull { it.toSong(providers) } }
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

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
        val canonicalPid = ProviderFormatter.canonicalProviderId(track.providerId)
            .ifBlank { track.providerId.trim().lowercase() }
        val existing = savedTrackDao.findByCanonicalProviderTrack(canonicalPid, track.providerTrackId)
        if (existing != null) {
            backfillMissingMetadata(existing, track)
            return@withContext existing.id
        }

        val entity = track.copy(providerId = canonicalPid).toEntity()
        val insertedId = savedTrackDao.insert(entity)
        if (insertedId > 0) {
            insertedId
        } else {
            val raced = savedTrackDao.findByCanonicalProviderTrack(canonicalPid, track.providerTrackId)
            if (raced != null) {
                backfillMissingMetadata(raced, track)
                raced.id
            } else {
                insertedId
            }
        }
    }

    /**
     * Get saved entity by provider and provider track id (case- and alias-tolerant).
     */
    suspend fun getSavedEntity(provider: String, providerTrackId: String): SavedProviderTrackEntity? = withContext(ioDispatcher) {
        savedTrackDao.findByCanonicalProviderTrack(provider, providerTrackId)
    }

    /**
     * Remove a saved track from the library.
     */
    suspend fun removeTrack(provider: String, providerTrackId: String) = withContext(ioDispatcher) {
        val existing = savedTrackDao.findByCanonicalProviderTrack(provider, providerTrackId)
        existing?.let { savedTrackDao.delete(it.id) }
    }

    /**
     * Check if a provider track is saved.
     */
    suspend fun isSaved(provider: String, providerTrackId: String): Boolean = withContext(ioDispatcher) {
        savedTrackDao.findByCanonicalProviderTrack(provider, providerTrackId) != null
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
            ProviderFormatter.isSameProvider(it.providerId, this.provider)
        }
        val effectiveProviderId = ProviderFormatter.canonicalProviderId(musicProvider?.providerId ?: this.provider)
            .ifBlank { this.provider }

        // Stable identity: "saved_${entity.id}" is deterministic across restarts
        val songId = MediaId("saved_$id")
        val artworkUri = artworkUrl?.let { Uri.parse(it) }
        val extraMap = parseExtraMap(extraMetadata)
        val immediateStream = (
            extraMap["streamUri"]
                ?: extraMap["streamUrl"]
                ?: extraMap["audioUrl"]
                ?: extraMap["resourceUrl"]
            )?.trim()?.takeIf { it.isNotBlank() && it != previewUrl?.trim() }

        // Full-stream providers resolve via SongResolver (uri = Uri.EMPTY).
        // Standalone iTunes rows without a registered full-stream provider or full stream URL
        // must never masquerade as full tracks (SongSource.ARCLUNE_DOWNLOAD) when only a 30s
        // previewUrl is available.
        val isExplicitPreviewOnly = extraMap["is_preview_only"].equals("true", ignoreCase = true)
        val effectivePreviewUrl = previewUrl?.takeIf { it.isNotBlank() }
            ?: extraMap["previewUrl"]?.takeIf { it.isNotBlank() }
        val isItunes = ProviderFormatter.canonicalProviderId(effectiveProviderId) == "itunes"
        val (resolvedSource, initialUri) = when {
            isExplicitPreviewOnly && !effectivePreviewUrl.isNullOrBlank() ->
                SongSource.PREVIEW to Uri.parse(effectivePreviewUrl)
            !isItunes -> SongSource.ARCLUNE_DOWNLOAD to Uri.EMPTY
            musicProvider != null -> SongSource.ARCLUNE_DOWNLOAD to Uri.EMPTY
            immediateStream != null -> SongSource.ARCLUNE_DOWNLOAD to Uri.parse(immediateStream)
            !effectivePreviewUrl.isNullOrBlank() -> SongSource.PREVIEW to Uri.parse(effectivePreviewUrl)
            else -> SongSource.ARCLUNE_DOWNLOAD to Uri.EMPTY
        }

        val parsedIsrc = extraMap["isrc"]?.trim()?.takeIf { it.isNotBlank() }
        val parsedGenres = parseGenres(genres)
        val primaryGenre = parsedGenres.firstOrNull()
        val provenance = extraMap.extractCatalogProvenance(
            fallbackProviderId = effectiveProviderId,
            fallbackTrackId = providerTrackId,
            fallbackAlbumId = providerAlbumId,
            fallbackArtistId = providerArtistId
        )

        return Song(
            id = songId,
            title = title,
            artist = artist,
            album = album?.takeIf { it.isNotBlank() } ?: "Unknown Album",
            durationMs = durationMs,
            source = resolvedSource,
            uri = initialUri,
            artworkUri = artworkUri,
            lyricsUri = null,
            trackNumber = trackNumber,
            year = releaseDate?.take(4)?.toIntOrNull() ?: 0,
            dateAdded = savedAt,
            sizeBytes = 0L,
            displayName = title,
            relativePath = null,
            providerId = effectiveProviderId,
            providerTrackId = providerTrackId,
            discNumber = discNumber,
            genre = primaryGenre,
            language = language?.takeIf { it.isNotBlank() },
            providerAlbumId = providerAlbumId?.takeIf { it.isNotBlank() },
            providerArtistId = providerArtistId?.takeIf { it.isNotBlank() },
            genres = parsedGenres,
            metadataProviderId = provenance.metadataProviderId,
            metadataTrackId = provenance.metadataTrackId,
            metadataAlbumId = provenance.metadataAlbumId,
            metadataArtistId = provenance.metadataArtistId,
            metadataProvenance = provenance,
            isrc = parsedIsrc
        )
    }

    private suspend fun backfillMissingMetadata(existing: SavedProviderTrackEntity, track: ProviderTrack) {
        val incomingGenres = track.genres.map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
        val existingGenres = parseGenres(existing.genres)
        val nextGenresJson = if (existingGenres.isNotEmpty() || incomingGenres.isEmpty()) {
            existing.genres
        } else {
            sharedGson.toJson(incomingGenres)
        }

        val existingExtra = parseExtraMap(existing.extraMetadata)
        val incomingIsrc = track.isrc?.trim()?.takeIf { it.isNotBlank() }
        val mergedExtraMap = if (track.extra.isEmpty() && incomingIsrc == null) {
            existingExtra
        } else {
            existingExtra.toMutableMap().apply {
                incomingIsrc?.let { putIfAbsent("isrc", it) }
                track.extra.forEach { (k, v) ->
                    if (v.isNotBlank()) putIfAbsent(k, v)
                }
            }
        }
        val nextExtraJson = if (mergedExtraMap == existingExtra && existing.extraMetadata.isNotBlank()) {
            existing.extraMetadata
        } else {
            sharedGson.toJson(mergedExtraMap)
        }

        val nextAlbum = existing.album?.takeIf { it.isNotBlank() } ?: track.album?.takeIf { it.isNotBlank() }
        val nextArtwork = existing.artworkUrl?.takeIf { it.isNotBlank() } ?: track.artworkUrl?.takeIf { it.isNotBlank() }
        val nextDuration = if (existing.durationMs > 0L) existing.durationMs else track.durationMs.coerceAtLeast(0L)
        val nextPreview = existing.previewUrl?.takeIf { it.isNotBlank() } ?: track.previewUrl?.takeIf { it.isNotBlank() }
        val nextReleaseDate = existing.releaseDate?.takeIf { it.isNotBlank() } ?: track.releaseDate?.takeIf { it.isNotBlank() }
        val nextLicense = existing.licenseUrl?.takeIf { it.isNotBlank() } ?: track.licenseUrl?.takeIf { it.isNotBlank() }
        val nextTrackNum = if (existing.trackNumber > 0) existing.trackNumber else track.trackNumber.coerceAtLeast(0)
        val nextDiscNum = if (existing.discNumber > 0) existing.discNumber else track.discNumber.coerceAtLeast(0)
        val nextLanguage = existing.language?.takeIf { it.isNotBlank() } ?: track.language?.takeIf { it.isNotBlank() }
        val nextAlbumId = existing.providerAlbumId?.takeIf { it.isNotBlank() } ?: track.providerAlbumId?.takeIf { it.isNotBlank() }
        val nextArtistId = existing.providerArtistId?.takeIf { it.isNotBlank() } ?: track.providerArtistId?.takeIf { it.isNotBlank() }

        val changed = nextAlbum != existing.album ||
            nextArtwork != existing.artworkUrl ||
            nextDuration != existing.durationMs ||
            nextPreview != existing.previewUrl ||
            nextGenresJson != existing.genres ||
            nextReleaseDate != existing.releaseDate ||
            nextLicense != existing.licenseUrl ||
            nextExtraJson != existing.extraMetadata ||
            nextTrackNum != existing.trackNumber ||
            nextDiscNum != existing.discNumber ||
            nextLanguage != existing.language ||
            nextAlbumId != existing.providerAlbumId ||
            nextArtistId != existing.providerArtistId

        if (changed) {
            savedTrackDao.updateMetadata(
                id = existing.id,
                album = nextAlbum,
                artworkUrl = nextArtwork,
                durationMs = nextDuration,
                previewUrl = nextPreview,
                genres = nextGenresJson,
                releaseDate = nextReleaseDate,
                licenseUrl = nextLicense,
                extraMetadata = nextExtraJson,
                trackNumber = nextTrackNum,
                discNumber = nextDiscNum,
                language = nextLanguage,
                providerAlbumId = nextAlbumId,
                providerArtistId = nextArtistId
            )
        }
    }

    internal companion object {
        internal val sharedGson = Gson()

        fun parseGenres(genresJson: String): List<String> {
            if (genresJson.isBlank()) return emptyList()
            return try {
                val parsed = sharedGson.fromJson(genresJson, Array<String>::class.java)
                parsed?.mapNotNull { it.trim().takeIf { g -> g.isNotBlank() } }
                    ?.distinctBy { it.lowercase() }
                    ?: emptyList()
            } catch (_: Exception) {
                emptyList()
            }
        }

        fun parseExtraMap(extraJson: String): Map<String, String> {
            if (extraJson.isBlank()) return emptyMap()
            return try {
                @Suppress("UNCHECKED_CAST")
                val parsed = sharedGson.fromJson(extraJson, Map::class.java) as? Map<*, *>
                parsed?.entries?.mapNotNull { (k, v) ->
                    val key = k?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val value = v?.toString()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    key to value
                }?.toMap() ?: emptyMap()
            } catch (_: Exception) {
                emptyMap()
            }
        }
    }
}

private fun ProviderTrack.toEntity(): SavedProviderTrackEntity {
    val gson = SavedProviderTrackDataSource.sharedGson
    val canonicalPid = ProviderFormatter.canonicalProviderId(providerId)
        .ifBlank { providerId.trim().lowercase() }
    val normalizedIsrc = isrc?.trim()?.takeIf { it.isNotBlank() }
    val enrichedExtra = if (normalizedIsrc != null && extra["isrc"].isNullOrBlank()) {
        extra.toMutableMap().apply { put("isrc", normalizedIsrc) }
    } else {
        extra
    }
    return SavedProviderTrackEntity(
        provider = canonicalPid,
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
        extraMetadata = gson.toJson(enrichedExtra),
        savedAt = System.currentTimeMillis(),
        trackNumber = trackNumber,
        discNumber = discNumber,
        language = language?.takeIf { it.isNotBlank() },
        providerAlbumId = providerAlbumId?.takeIf { it.isNotBlank() },
        providerArtistId = providerArtistId?.takeIf { it.isNotBlank() }
    )
}