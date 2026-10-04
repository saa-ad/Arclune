package com.arclune.data.sources

import com.arclune.core.model.MediaId
import com.arclune.data.media.MediaStoreDataSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalMusicSource internal constructor(
    private val mediaStoreDataSource: MediaStoreDataSource?,
    initialSongs: List<Song>? = null
) : MusicSource {

    @Inject
    constructor(mediaStoreDataSource: MediaStoreDataSource) : this(mediaStoreDataSource, null)

    internal constructor(initialSongs: List<Song>) : this(null, initialSongs)

    private val mutex = Mutex()
    private var cachedSongs: List<Song>? = initialSongs
    private val refreshTrigger = kotlinx.coroutines.flow.MutableStateFlow(0L)

    override suspend fun getSongs(): List<Song> = getSongs(forceRefresh = false)

    // Phase 1.1 (Threading & ANR hardening): File.exists() probes below perform
    // filesystem syscalls, so the whole read path is confined to Dispatchers.IO.
    // Collectors are viewModelScope (Main); without this, every library emission
    // would run N file stats on the UI thread.
    suspend fun getSongs(forceRefresh: Boolean = false): List<Song> = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!forceRefresh && cachedSongs != null) {
                return@withLock filterExistingFiles(cachedSongs!!)
            }
            val songs = mediaStoreDataSource?.querySongs().orEmpty()
            val filtered = filterExistingFiles(songs)
            cachedSongs = filtered
            filtered
        }
    }

    fun observeSongs(): kotlinx.coroutines.flow.Flow<List<Song>> = refreshTrigger.map {
        getSongs(forceRefresh = it > 0L)
    }.flowOn(Dispatchers.IO)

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
        cachedSongs = null
        refreshTrigger.update { System.currentTimeMillis() }
    }

    companion object {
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
            return songs
                .groupBy { it.album }
                .map { (albumTitle, songList) ->
                    val first = songList.first()
                    Album(
                        id = MediaId("album_${albumTitle.hashCode()}"),
                        title = albumTitle,
                        artist = first.artist,
                        songCount = songList.size,
                        artworkUri = first.artworkUri,
                        year = songList.maxOfOrNull { it.year } ?: 0
                    )
                }
                .sortedBy { it.title.lowercase() }
        }

        fun deriveArtists(songs: List<Song>): List<Artist> {
            return songs
                .groupBy { it.artist }
                .map { (artistName, songList) ->
                    val albumCount = songList.map { it.album }.distinct().size
                    Artist(
                        id = MediaId("artist_${artistName.hashCode()}"),
                        name = artistName,
                        songCount = songList.size,
                        albumCount = albumCount
                    )
                }
                .sortedBy { it.name.lowercase() }
        }
    }
}
