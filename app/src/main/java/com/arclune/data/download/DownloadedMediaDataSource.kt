package com.arclune.data.download

import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.db.findByCanonicalProviderItem
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderFormatter
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.text.Normalizer
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves completed, valid ARCLUNE-owned downloads into first-class [Song] objects
 * with [SongSource.ARCLUNE_DOWNLOAD].
 *
 * Identity mapping (stable across restarts):
 *   [Song.id] = MediaId("download_${DownloadEntity.id}")
 *
 * Only [DownloadStatus.COMPLETED] entities whose destination file exists on disk are
 * emitted. All other statuses (QUEUED, DOWNLOADING, PAUSED, FAILED, CANCELLED) and
 * completed entries whose file has been deleted are excluded.
 *
 * No filesystem scan is performed; only the ARCLUNE-known download directory
 * (recorded in [DownloadEntity.destinationPath]) is checked.
 *
 * Network access is never required.
 */
@Singleton
class DownloadedMediaDataSource @Inject constructor(
    private val downloadDao: DownloadDao,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    /**
     * Reactive stream of currently valid downloaded songs.
     *
     * Progress-only updates on QUEUED/DOWNLOADING/PAUSED/FAILED/CANCELLED rows
     * (and volatile byte/timestamp columns on COMPLETED rows when duration is already
     * known) are filtered before resolving files or running library deduplication so
     * download ticks never trigger redundant library scans or downstream recomputations.
     */
    fun observeDownloadedSongs(): Flow<List<Song>> =
        downloadDao.observeCompleted()
            .map { entities -> entities.filter { it.status == DownloadStatus.COMPLETED.name } }
            .distinctUntilChanged { old, new ->
                hasSameLibrarySignatures(old, new)
            }
            .map { completedEntities ->
                completedEntities.mapNotNull { it.toSong() }.deduplicateSongs()
            }
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

    /**
     * One-shot snapshot of currently valid downloaded songs.
     * Used for synchronous repository operations (search, album/artist derivation).
     */
    suspend fun getDownloadedSongs(): List<Song> = withContext(ioDispatcher) {
        val completed = downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name))
        completed.mapNotNull { it.toSong() }.deduplicateSongs()
    }

    suspend fun getDownloadDestinationFile(songId: MediaId): File? = withContext(ioDispatcher) {
        val downloadId = downloadIdFromSongId(songId) ?: return@withContext null
        val entity = downloadDao.getById(downloadId) ?: return@withContext null
        (com.arclune.core.util.FileUtils.resolveToFile(entity.destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(entity.localAudioUri))?.takeIf { it.exists() }
    }

    /**
     * Returns the raw [DownloadEntity] for a download id, even when the local
     * file is missing or the status is not COMPLETED. Used by playlist/favorites
     * hydration to keep the item visible (with streaming fallback) instead of
     * silently dropping it. Membership and download state are independent.
     */
    suspend fun getDownloadEntity(downloadId: Long): DownloadEntity? = withContext(ioDispatcher) {
        downloadDao.getById(downloadId)
    }

    suspend fun getDownloadEntityByProvider(provider: String, providerItemId: String): DownloadEntity? = withContext(ioDispatcher) {
        downloadDao.findByCanonicalProviderItem(provider, providerItemId)
    }

    suspend fun removeDownload(songId: MediaId, destinationPath: String? = null) = withContext(ioDispatcher) {
        val downloadId = downloadIdFromSongId(songId)
        if (downloadId != null) {
            downloadDao.delete(downloadId)
        } else if (destinationPath != null) {
            val all = downloadDao.getByStatuses(
                listOf("COMPLETED", "FAILED", "QUEUED", "DOWNLOADING", "PAUSED", "CANCELLED")
            )
            all.firstOrNull { it.destinationPath == destinationPath }?.let {
                downloadDao.delete(it.id)
            }
        }
    }

    /**
     * Presentation deduplication only: groups downloaded songs by aggressive normalized title and artist,
     * rendering only one representative Song object without modifying underlying physical files.
     */
    private fun List<Song>.deduplicateSongs(): List<Song> = deduplicateLibrarySongs(this)

    /**
     * Resolves a single [DownloadEntity] to a [Song], or null if:
     * - status is not COMPLETED
     * - destinationPath and localAudioUri are unresolvable
     * - the file does not exist on disk
     */
    private fun DownloadEntity.toSong(): Song? {
        // Only COMPLETED downloads enter the playable library
        if (status != DownloadStatus.COMPLETED.name) return null
        val file = com.arclune.core.util.FileUtils.resolveToFile(destinationPath)
            ?: com.arclune.core.util.FileUtils.resolveToFile(localAudioUri)
            ?: return null
        // Phase 1.3: a zero-byte file satisfies exists()/isFile but is never
        // playable — same bar the worker enforces before recording COMPLETED.
        if (!file.exists() || !file.isFile || file.length() <= 0L) return null

        // Stable identity: "download_${entity.id}" is deterministic across restarts
        val songId = MediaId("download_$id")
        val fileUri = localAudioUri?.let { Uri.parse(it) } ?: Uri.fromFile(file)
        val artUri = localArtworkUri?.let { Uri.parse(it) }
            ?: run {
                val coversDir = generateSequence(file.parentFile) { it.parentFile }
                    .map { File(it, "covers") }
                    .firstOrNull { it.exists() && it.isDirectory }
                coversDir?.let { DownloadIntegrity.resolveExistingCoverFile(it, provider, providerItemId) }
                    ?.let { Uri.fromFile(it) }
            }
            ?: artworkUrl?.let { Uri.parse(it) }

        val parsedGenres = parseGenres(genres)
        val canonicalProvider = ProviderFormatter.canonicalProviderId(provider)
            .ifBlank { provider }

        return Song(
            id = songId,
            title = title.ifBlank { file.nameWithoutExtension },
            artist = artist.ifBlank { "Unknown Artist" },
            album = album?.takeIf { it.isNotBlank() } ?: "Unknown Album",
            durationMs = if (durationMs > 0) durationMs else (totalBytes?.let { estimateDurationMs(it) } ?: 0L),
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = fileUri,
            artworkUri = artUri,
            lyricsUri = null,  // Phase 5 sidecar resolution would apply if a sidecar exists
            trackNumber = trackNumber,
            year = year,
            dateAdded = createdAt,
            sizeBytes = file.length(),
            displayName = file.name,
            relativePath = file.parent,
            // Retain canonical provider identity so the track stays the same logical song across
            // Discover/Save/Favorites/Playlists. The uri is a local file (not Uri.EMPTY),
            // so SongResolver never re-resolves a network stream for a downloaded track.
            providerId = canonicalProvider.takeIf { it.isNotBlank() },
            providerTrackId = providerItemId.takeIf { it.isNotBlank() },
            discNumber = discNumber,
            genre = parsedGenres.firstOrNull(),
            language = language?.takeIf { it.isNotBlank() },
            providerAlbumId = providerAlbumId?.takeIf { it.isNotBlank() },
            providerArtistId = providerArtistId?.takeIf { it.isNotBlank() },
            genres = parsedGenres
        )
    }

    companion object {
        private val PARENTHESIZED_TAG_REGEX = Regex("\\(([^)]*)\\)|\\[([^\\]]*)\\]|\\{([^}]*)\\}")
        private val NOISE_TAG_CONTENT_REGEX = Regex(
            "^\\s*(?:official(?:\\s+.*)?|lyric(?:s)?(?:\\s+.*)?|audio|video|music\\s+video|" +
                "visualizer|visualiser|full\\s+(?:song|audio|video)|hd|hq|4k|uhd|" +
                "\\d{2,3}\\s*kbps|mp3|m4a|flac|remaster(?:ed)?(?:\\s+.*)?|" +
                "radio\\s+edit|explicit|clean|(?:feat|ft|featuring|with|prod)\\.?\\b.*)$",
            RegexOption.IGNORE_CASE
        )
        private val TRAILING_DASH_NOISE_REGEX = Regex(
            "\\s+[-–—]\\s+(?:official(?:\\s+.*)?|lyric(?:s)?(?:\\s+.*)?|audio|video|" +
                "remaster(?:ed)?.*|(?:feat|ft|featuring)\\.?\\b.*|explicit|clean|radio\\s+edit)\\s*$",
            RegexOption.IGNORE_CASE
        )
        private val COLLAPSE_WHITESPACE_REGEX = Regex("\\s+")
        private val ARTIST_COLLAB_SPLIT_REGEX = Regex(
            "\\s+(?:feat\\.?|ft\\.?|featuring|with|x)\\s+|\\s*[,&/;]\\s*",
            RegexOption.IGNORE_CASE
        )

        private data class ArtistKeys(
            val fullKey: String,
            val primaryKey: String,
            val isUnknown: Boolean,
            val isSolo: Boolean
        )

        private fun hasSameLibrarySignatures(
            old: List<DownloadEntity>,
            new: List<DownloadEntity>
        ): Boolean {
            if (old.size != new.size) return false
            for (i in old.indices) {
                if (!old[i].matchesLibraryFields(new[i])) return false
            }
            return true
        }

        private fun DownloadEntity.matchesLibraryFields(other: DownloadEntity): Boolean {
            if (id != other.id) return false
            if (status != other.status) return false
            if (isDownloaded != other.isDownloaded) return false
            if (provider != other.provider || providerItemId != other.providerItemId) return false
            if (title != other.title || artist != other.artist || album != other.album) return false
            if (durationMs != other.durationMs) return false
            if (durationMs <= 0L && totalBytes != other.totalBytes) return false
            if (createdAt != other.createdAt) return false
            if (destinationPath != other.destinationPath) return false
            if (localAudioUri != other.localAudioUri) return false
            if (localArtworkUri != other.localArtworkUri) return false
            if (artworkUrl != other.artworkUrl) return false
            if (providerAlbumId != other.providerAlbumId) return false
            if (providerArtistId != other.providerArtistId) return false
            if (trackNumber != other.trackNumber) return false
            if (discNumber != other.discNumber) return false
            if (year != other.year) return false
            if (genres != other.genres) return false
            if (language != other.language) return false
            return true
        }

        private val sharedGson = com.google.gson.Gson()

        fun parseGenres(raw: String): List<String> {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return emptyList()
            if (trimmed.startsWith("[")) {
                try {
                    val parsed = sharedGson.fromJson(trimmed, Array<String>::class.java)
                    if (parsed != null) {
                        return parsed.mapNotNull { it.trim().takeIf { g -> g.isNotBlank() } }
                            .distinctBy { it.lowercase() }
                    }
                } catch (_: Exception) {
                }
            }
            return trimmed.split(",", ";", "/", "|")
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
        }

        /**
         * Aggressive normalization: converts to lowercase and strips ALL non-alphanumeric characters.
         * Example: "Barsaat (Official)" becomes "barsaatofficial".
         */
        fun aggressiveNormalize(input: String): String {
            return input.lowercase().filter { it.isLetterOrDigit() }
        }

        private fun foldLatinDiacritics(input: String): String {
            val decomposed = Normalizer.normalize(input, Normalizer.Form.NFD)
            val sb = StringBuilder(decomposed.length)
            for (ch in decomposed) {
                if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt() ||
                    ch !in '\u0300'..'\u036F'
                ) {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        internal fun canonicalTitleKey(rawTitle: String): String {
            val folded = foldLatinDiacritics(rawTitle).trim()
            val withoutNoiseTags = PARENTHESIZED_TAG_REGEX.replace(folded) { match ->
                val inner = match.groupValues.drop(1).firstOrNull { it.isNotEmpty() }.orEmpty()
                if (NOISE_TAG_CONTENT_REGEX.matches(inner)) " " else match.value
            }
            val withoutDashNoise = TRAILING_DASH_NOISE_REGEX.replace(withoutNoiseTags, "")
                .replace(COLLAPSE_WHITESPACE_REGEX, " ")
                .trim()
            val candidateBase = withoutDashNoise.ifBlank { folded }
            val alphaNum = aggressiveNormalize(candidateBase)
            return if (alphaNum.isNotEmpty()) alphaNum else candidateBase.lowercase()
        }

        internal fun canonicalPrimaryArtistKey(rawArtist: String): String =
            canonicalArtistKeys(rawArtist).primaryKey

        private fun canonicalArtistKeys(rawArtist: String): ArtistKeys {
            val collapsed = foldLatinDiacritics(rawArtist)
                .trim()
                .replace(COLLAPSE_WHITESPACE_REGEX, " ")
            if (collapsed.isBlank() ||
                collapsed.equals("unknown", ignoreCase = true) ||
                collapsed.equals("<unknown>", ignoreCase = true) ||
                collapsed.equals("unknown artist", ignoreCase = true)
            ) {
                return ArtistKeys(fullKey = "", primaryKey = "", isUnknown = true, isSolo = true)
            }
            val fullKey = aggressiveNormalize(collapsed).ifEmpty { collapsed.lowercase() }
            val primaryRaw = ARTIST_COLLAB_SPLIT_REGEX.split(collapsed).firstOrNull().orEmpty().trim()
            val primaryKey = aggressiveNormalize(primaryRaw).ifEmpty { fullKey }
            return ArtistKeys(
                fullKey = fullKey,
                primaryKey = primaryKey,
                isUnknown = false,
                isSolo = fullKey == primaryKey
            )
        }

        private fun Song.canonicalProviderKey(): String? {
            val pid = ProviderFormatter.canonicalProviderId(providerId).takeIf { it.isNotEmpty() } ?: return null
            val tid = providerTrackId?.trim()?.takeIf { it.isNotEmpty() }?.lowercase() ?: return null
            return "$pid\u0000$tid"
        }

        private fun sourcePriority(song: Song): Int = when {
            isDownloadedSongId(song.id) ||
                (song.source == SongSource.ARCLUNE_DOWNLOAD && song.localAudioUri != null) -> 3
            song.source == SongSource.ARCLUNE_DOWNLOAD -> 2
            song.source == SongSource.DEVICE -> 1
            else -> 0
        }

        private fun isBetterRepresentative(candidate: Song, existing: Song): Boolean {
            val candidateTier = sourcePriority(candidate)
            val existingTier = sourcePriority(existing)
            if (candidateTier != existingTier) return candidateTier > existingTier

            val candidateHasArt = candidate.artworkUri != null
            val existingHasArt = existing.artworkUri != null
            if (candidateHasArt != existingHasArt) return candidateHasArt

            val candidateHasDuration = candidate.durationMs > 0L
            val existingHasDuration = existing.durationMs > 0L
            if (candidateHasDuration != existingHasDuration) return candidateHasDuration

            return false
        }

        /**
         * Linear-time deterministic library deduplication using normalized metadata keys and
         * O(1) candidate bucketing.
         *
         * Preserves stable output ordering and source priority (`ARCLUNE_DOWNLOAD` local files
         * > saved provider tracks > device tracks) while eliminating quadratic pairwise scans and
         * substring collisions such as "Run" vs "Runaway".
         */
        fun deduplicateLibrarySongs(songs: List<Song>): List<Song> {
            if (songs.size <= 1) return songs

            val result = ArrayList<Song>(songs.size)
            val resultArtists = ArrayList<ArtistKeys>(songs.size)
            val byProvider = HashMap<String, Int>(songs.size)
            val byExactArtist = HashMap<Pair<String, String>, Int>(songs.size)
            val bySoloPrimary = HashMap<Pair<String, String>, Int>(songs.size)
            val byMultiPrimary = HashMap<Pair<String, String>, Int>(songs.size)
            val byUnknownArtist = HashMap<String, Int>()
            val firstByTitle = HashMap<String, Int>(songs.size)

            fun registerBuckets(idx: Int, titleKey: String, artist: ArtistKeys, providerKey: String?) {
                firstByTitle.putIfAbsent(titleKey, idx)
                if (providerKey != null) byProvider.putIfAbsent(providerKey, idx)
                if (artist.isUnknown) {
                    byUnknownArtist.putIfAbsent(titleKey, idx)
                } else {
                    byExactArtist.putIfAbsent(titleKey to artist.fullKey, idx)
                    if (artist.isSolo) {
                        bySoloPrimary.putIfAbsent(titleKey to artist.primaryKey, idx)
                    } else {
                        byMultiPrimary.putIfAbsent(titleKey to artist.primaryKey, idx)
                    }
                }
            }

            fun findMatchIndex(titleKey: String, artist: ArtistKeys, providerKey: String?): Int {
                if (providerKey != null) {
                    byProvider[providerKey]?.let { return it }
                }
                if (artist.isUnknown) {
                    byUnknownArtist[titleKey]?.let { return it }
                    firstByTitle[titleKey]?.let { return it }
                    return -1
                }
                byExactArtist[titleKey to artist.fullKey]?.let { return it }
                if (artist.isSolo) {
                    byMultiPrimary[titleKey to artist.primaryKey]?.let { return it }
                } else {
                    bySoloPrimary[titleKey to artist.primaryKey]?.let { return it }
                }
                byUnknownArtist[titleKey]?.let { return it }
                return -1
            }

            for (song in songs) {
                val titleKey = canonicalTitleKey(song.title)
                val artist = canonicalArtistKeys(song.artist)
                val providerKey = song.canonicalProviderKey()

                val matchIndex = findMatchIndex(titleKey, artist, providerKey)
                if (matchIndex == -1) {
                    val newIndex = result.size
                    result.add(song)
                    resultArtists.add(artist)
                    registerBuckets(newIndex, titleKey, artist, providerKey)
                } else {
                    val existing = result[matchIndex]
                    if (isBetterRepresentative(song, existing)) {
                        val oldArtist = resultArtists[matchIndex]
                        val merged = mergeDuplicateMetadata(winner = song, loser = existing)
                        result[matchIndex] = merged
                        resultArtists[matchIndex] = artist
                        if (oldArtist.isUnknown && !artist.isUnknown && byUnknownArtist[titleKey] == matchIndex) {
                            byUnknownArtist.remove(titleKey)
                        }
                        registerBuckets(matchIndex, titleKey, artist, merged.canonicalProviderKey())
                    } else {
                        val merged = mergeDuplicateMetadata(winner = existing, loser = song)
                        if (merged != existing) {
                            result[matchIndex] = merged
                        }
                        if (providerKey != null) {
                            byProvider.putIfAbsent(providerKey, matchIndex)
                        }
                    }
                }
            }
            return result
        }

        private fun mergeDuplicateMetadata(winner: Song, loser: Song): Song {
            val mergedAlbum = if (winner.album.isBlank() || winner.album == "Unknown Album") {
                loser.album.takeIf { it.isNotBlank() && it != "Unknown Album" } ?: winner.album
            } else {
                winner.album
            }
            val mergedGenres = winner.effectiveGenres().ifEmpty { loser.effectiveGenres() }
            val canCopyProviderCollectionIds = winner.source != SongSource.DEVICE &&
                loser.source != SongSource.DEVICE &&
                ProviderFormatter.isSameProvider(winner.providerId, loser.providerId)

            val mergedProviderAlbumId = winner.providerAlbumId?.takeIf { it.isNotBlank() }
                ?: if (canCopyProviderCollectionIds) loser.providerAlbumId?.takeIf { it.isNotBlank() } else null
            val mergedProviderArtistId = winner.providerArtistId?.takeIf { it.isNotBlank() }
                ?: if (canCopyProviderCollectionIds) loser.providerArtistId?.takeIf { it.isNotBlank() } else null

            return winner.copy(
                album = mergedAlbum,
                artworkUri = winner.artworkUri ?: loser.artworkUri,
                lyricsUri = winner.lyricsUri ?: loser.lyricsUri,
                durationMs = if (winner.durationMs > 0L) winner.durationMs else loser.durationMs,
                trackNumber = if (winner.trackNumber > 0) winner.trackNumber else loser.trackNumber,
                discNumber = if (winner.discNumber > 0) winner.discNumber else loser.discNumber,
                year = if (winner.year > 0) winner.year else loser.year,
                albumArtist = winner.albumArtist ?: loser.albumArtist,
                genre = winner.genre?.takeIf { it.isNotBlank() } ?: mergedGenres.firstOrNull(),
                genres = mergedGenres,
                language = winner.language?.takeIf { it.isNotBlank() } ?: loser.language?.takeIf { it.isNotBlank() },
                providerAlbumId = mergedProviderAlbumId,
                providerArtistId = mergedProviderArtistId
            )
        }

        /**
         * Derives the stable [MediaId] for a downloaded song from its download DB id.
         * Use this wherever the identity relationship between DownloadEntity and Song is needed.
         */
        fun songIdForDownload(downloadId: Long): MediaId = MediaId("download_$downloadId")

        /**
         * Checks whether a [Song.id] belongs to a downloaded song.
         */
        fun isDownloadedSongId(id: MediaId): Boolean = id.value.startsWith("download_")

        /**
         * Extracts the download DB id from a downloaded song's [MediaId], or null if
         * the id does not follow the download convention.
         */
        fun downloadIdFromSongId(id: MediaId): Long? =
            if (id.value.startsWith("download_")) id.value.removePrefix("download_").toLongOrNull()
            else null

        /**
         * Very rough heuristic for duration when the download record has no duration metadata.
         * A null or negative result returns 0 (unknown duration).
         * This is only used when embedded metadata is unavailable.
         */
        private fun estimateDurationMs(fileSizeBytes: Long): Long {
            // 128 kbps mp3 ≈ 16000 bytes/sec — rough fallback only
            val bitsPerSecond = 128_000L
            val bytesPerSecond = bitsPerSecond / 8
            return if (fileSizeBytes > 0) (fileSizeBytes * 1000L) / bytesPerSecond else 0L
        }
    }
}
