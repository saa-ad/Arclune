package com.arclune.data.sources

import com.arclune.core.model.MediaId
import com.arclune.data.media.MediaStoreDataSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.Song
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    override suspend fun getSongs(): List<Song> = getSongs(forceRefresh = false)

    suspend fun getSongs(forceRefresh: Boolean = false): List<Song> = mutex.withLock {
        if (!forceRefresh && cachedSongs != null) {
            return@withLock cachedSongs!!
        }
        val songs = mediaStoreDataSource?.querySongs().orEmpty()
        cachedSongs = songs
        songs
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
