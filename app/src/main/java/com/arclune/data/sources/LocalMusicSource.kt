package com.arclune.data.sources

import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.data.media.MediaStoreDataSource
import com.arclune.data.media.MediaStoreObserver
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(FlowPreview::class)
@Singleton
class LocalMusicSource internal constructor(
    private val mediaStoreDataSource: MediaStoreDataSource?,
    initialSongs: List<Song>? = null,
    private val mediaStoreObserver: MediaStoreObserver? = null,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val observerDebounceMs: Long = DEFAULT_OBSERVER_DEBOUNCE_MS
) : MusicSource {

    @Inject
    constructor(
        mediaStoreDataSource: MediaStoreDataSource,
        mediaStoreObserver: MediaStoreObserver,
        @Dispatcher(ArcluneDispatchers.IO) ioDispatcher: CoroutineDispatcher
    ) : this(
        mediaStoreDataSource = mediaStoreDataSource,
        initialSongs = null,
        mediaStoreObserver = mediaStoreObserver,
        ioDispatcher = ioDispatcher,
        observerDebounceMs = DEFAULT_OBSERVER_DEBOUNCE_MS
    )

    constructor(mediaStoreDataSource: MediaStoreDataSource) : this(mediaStoreDataSource, null, null)

    internal constructor(initialSongs: List<Song>) : this(null, initialSongs, null)

    private val mutex = Mutex()
    @Volatile
    private var cachedSongs: List<Song>? = initialSongs
    private val cacheGeneration = AtomicLong(0L)
    private val refreshTrigger = MutableStateFlow(0L)
    private val observerScope = CoroutineScope(SupervisorJob() + ioDispatcher)

    private val externalChangesFlow: Flow<Unit>? = mediaStoreObserver?.let { observer ->
        observer.observeAudioChanges()
            .conflate()
            .debounce(observerDebounceMs)
            .onEach { clearCache() }
            .shareIn(
                scope = observerScope,
                started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 0L),
                replay = 0
            )
    }

    override suspend fun getSongs(): List<Song> = getSongs(forceRefresh = false)

    // Phase 1.1 (Threading & ANR hardening): File.exists() probes below perform
    // filesystem syscalls, so the whole read path is confined to IO.
    suspend fun getSongs(forceRefresh: Boolean = false): List<Song> = withContext(ioDispatcher) {
        mutex.withLock {
            if (!forceRefresh && cachedSongs != null) {
                return@withLock cachedSongs!!
            }
            val loadGen = cacheGeneration.get()
            val songs = try {
                mediaStoreDataSource?.querySongs().orEmpty()
            } catch (_: SecurityException) {
                return@withLock emptyList()
            }
            val filtered = filterExistingFiles(songs)
            if (cacheGeneration.get() == loadGen) {
                cachedSongs = filtered
            }
            filtered
        }
    }

    fun observeSongs(): Flow<List<Song>> {
        val baseFlow = refreshTrigger
            .map { getSongs(forceRefresh = false) }
            .distinctUntilChanged()
            .flowOn(ioDispatcher)

        val sharedObserver = externalChangesFlow ?: return baseFlow
        return channelFlow {
            val observerJob = launch {
                sharedObserver.collect { }
            }
            try {
                baseFlow.collect { send(it) }
            } finally {
                observerJob.cancel()
            }
        }
    }

    private fun filterExistingFiles(songs: List<Song>): List<Song> {
        return songs.filter { song ->
            if (song.uri.scheme == "file") {
                val path = song.uri.path
                path != null && java.io.File(path).exists()
            } else {
                val rel = song.relativePath
                val name = song.displayName
                if (!rel.isNullOrBlank() && !name.isNullOrBlank()) {
                    val candidate = java.io.File(rel, name)
                    if (candidate.isAbsolute && !candidate.exists()) {
                        false
                    } else {
                        true
                    }
                } else {
                    true
                }
            }
        }
    }

    override suspend fun getAlbums(): List<Album> {
        val songs = getSongs()
        return deriveAlbums(songs)
    }

    override suspend fun getArtists(): List<Artist> {
        val songs = getSongs()
        return deriveArtists(songs)
    }

    override suspend fun search(query: String): List<Song> {
        return searchSongs(getSongs(), query)
    }

    fun clearCache() {
        cacheGeneration.incrementAndGet()
        cachedSongs = null
        refreshTrigger.update { it + 1L }
    }

    companion object {
        const val DEFAULT_OBSERVER_DEBOUNCE_MS = 500L
        private val COLLAPSE_WHITESPACE_REGEX = Regex("\\s+")

        /**
         * Normalizes metadata display values by trimming and collapsing whitespace,
         * mapping blank or unknown-tag placeholders cleanly to [fallback].
         */
        fun normalizeMetadataName(raw: String?, fallback: String): String {
            if (raw.isNullOrBlank()) return fallback
            val collapsed = raw.trim().replace(COLLAPSE_WHITESPACE_REGEX, " ")
            if (collapsed.isBlank() ||
                collapsed.equals("<unknown>", ignoreCase = true) ||
                collapsed.equals("unknown", ignoreCase = true) ||
                collapsed.equals("unknown artist", ignoreCase = true) ||
                collapsed.equals("unknown album", ignoreCase = true)
            ) {
                return fallback
            }
            return collapsed
        }

        /**
         * Resolves the canonical artist display name for a raw artist tag.
         */
        fun normalizeArtistDisplay(rawArtist: String?): String =
            normalizeMetadataName(rawArtist, "Unknown Artist")

        /**
         * Resolves the canonical owner artist for album grouping: prefers explicit [Song.albumArtist]
         * when non-blank/valid, falling back deterministically to [Song.artist].
         */
        fun resolveAlbumOwnerDisplay(song: Song): String {
            val cleanedAlbumArtist = normalizeMetadataName(song.albumArtist, "")
            return if (cleanedAlbumArtist.isNotBlank()) cleanedAlbumArtist
            else normalizeArtistDisplay(song.artist)
        }

        /**
         * Deterministic canonical MediaId for an artist across data-source derivation and UI lookup.
         */
        fun canonicalArtistId(rawArtist: String?): MediaId {
            val normKey = normalizeArtistDisplay(rawArtist).lowercase()
            return MediaId("artist_${stableHashHex16(normKey)}")
        }

        /**
         * Deterministic canonical MediaId for an album across data-source derivation and UI lookup.
         * Combines normalized album title + normalized owner artist so identical album titles
         * across different artists remain distinct, while case/whitespace variants merge cleanly.
         */
        fun canonicalAlbumId(song: Song): MediaId {
            val normAlbum = normalizeMetadataName(song.album, "Unknown Album").lowercase()
            val normOwner = resolveAlbumOwnerDisplay(song).lowercase()
            return MediaId("album_${stableHashHex16("$normAlbum\u0000$normOwner")}")
        }

        private fun stableHashHex16(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(input.toByteArray(StandardCharsets.UTF_8))
            val hex = StringBuilder(16)
            for (i in 0 until 8) {
                val b = digest[i].toInt() and 0xFF
                hex.append(Character.forDigit((b ushr 4) and 0xF, 16))
                hex.append(Character.forDigit(b and 0xF, 16))
            }
            return hex.toString()
        }

        fun sortAlbumSongs(songs: List<Song>): List<Song> {
            return songs.sortedWith(
                compareBy<Song>(
                    { if (it.discNumber > 0) 0 else 1 },
                    { if (it.discNumber > 0) it.discNumber else 0 },
                    { if (it.trackNumber > 0) 0 else 1 },
                    { if (it.trackNumber > 0) it.trackNumber else 0 },
                    { normalizeMetadataName(it.title, "Unknown Track").lowercase() },
                    { it.id.value }
                )
            )
        }

        fun sortArtistSongs(songs: List<Song>): List<Song> {
            return songs.sortedWith(
                compareBy<Song>(
                    { normalizeMetadataName(it.album, "Unknown Album").lowercase() },
                    { if (it.discNumber > 0) 0 else 1 },
                    { if (it.discNumber > 0) it.discNumber else 0 },
                    { if (it.trackNumber > 0) 0 else 1 },
                    { if (it.trackNumber > 0) it.trackNumber else 0 },
                    { normalizeMetadataName(it.title, "Unknown Track").lowercase() },
                    { it.id.value }
                )
            )
        }

        /**
         * Groups [songs] by canonical [Album.id] value with deterministic album track ordering.
         */
        fun groupSongsByAlbumId(songs: List<Song>): Map<String, List<Song>> {
            if (songs.isEmpty()) return emptyMap()
            return songs
                .groupBy { canonicalAlbumId(it).value }
                .mapValues { (_, group) -> sortAlbumSongs(group) }
        }

        /**
         * Groups [songs] by canonical [Artist.id] value with deterministic track ordering.
         */
        fun groupSongsByArtistId(songs: List<Song>): Map<String, List<Song>> {
            if (songs.isEmpty()) return emptyMap()
            return songs
                .groupBy { canonicalArtistId(it.artist).value }
                .mapValues { (_, group) -> sortArtistSongs(group) }
        }

        fun searchSongs(songs: List<Song>, query: String): List<Song> {
            if (query.isBlank()) return emptyList()
            val normalized = query.trim().lowercase()
            return songs.filter { song ->
                song.title.contains(normalized, ignoreCase = true) ||
                    song.artist.contains(normalized, ignoreCase = true) ||
                    song.album.contains(normalized, ignoreCase = true)
            }
        }

        fun deriveAlbums(songs: List<Song>): List<Album> {
            return groupSongsByAlbumId(songs)
                .map { (albumIdValue, orderedSongs) ->
                    val displayTitle = orderedSongs
                        .firstNotNullOfOrNull { s ->
                            normalizeMetadataName(s.album, "").takeIf { it.isNotBlank() }
                        } ?: "Unknown Album"
                    val displayArtist = resolveAlbumOwnerDisplay(orderedSongs.first())
                    val artworkUri = orderedSongs.firstNotNullOfOrNull { it.artworkUri }
                    Album(
                        id = MediaId(albumIdValue),
                        title = displayTitle,
                        artist = displayArtist,
                        songCount = orderedSongs.size,
                        artworkUri = artworkUri,
                        year = orderedSongs.maxOfOrNull { it.year } ?: 0
                    )
                }
                .sortedWith(
                    compareBy<Album>(
                        { it.title.lowercase() },
                        { it.artist.lowercase() },
                        { it.id.value }
                    )
                )
        }

        fun deriveArtists(songs: List<Song>): List<Artist> {
            return groupSongsByArtistId(songs)
                .map { (artistIdValue, orderedSongs) ->
                    val displayName = orderedSongs
                        .firstNotNullOfOrNull { s ->
                            normalizeMetadataName(s.artist, "").takeIf { it.isNotBlank() }
                        } ?: "Unknown Artist"
                    val albumCount = orderedSongs.map { canonicalAlbumId(it).value }.distinct().size
                    Artist(
                        id = MediaId(artistIdValue),
                        name = displayName,
                        songCount = orderedSongs.size,
                        albumCount = albumCount
                    )
                }
                .sortedWith(
                    compareBy<Artist>(
                        { it.name.lowercase() },
                        { it.id.value }
                    )
                )
        }
    }
}
