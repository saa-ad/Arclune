package com.arclune.data.curated

import android.content.Context
import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderFormatter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Curated playlist data source providing authoritative developer-gift playlists
 * synced with the Arclune Web Application.
 *
 * Source of truth: web/src/services/storage/DeveloperGiftPlaylists.ts
 * Assets: playlists/curated_playlists.json
 */
@Singleton
class CuratedPlaylistDataSource private constructor(
    private val context: Context?,
    private val gson: Gson,
    private val empty: Boolean,
    @Suppress("UNUSED_PARAMETER") marker: Unit?
) {
    @Inject
    constructor(@ApplicationContext context: Context, gson: Gson) : this(context, gson, false, null)

    constructor() : this(null, Gson(), false, null)

    constructor(gson: Gson) : this(null, gson, false, null)

    data class CuratedTrackDto(
        val id: String,
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val artworkUrl: String?,
        val provider: String,
        val providerTrackId: String,
        val playbackType: String?,
        val capabilities: List<String>?
    )

    data class CuratedPlaylistDto(
        val id: String,
        val title: String,
        val subtitle: String?,
        val description: String?,
        val coverUrl: String?,
        val isPinned: Boolean,
        val isCurated: Boolean,
        val createdAt: Long,
        val updatedAt: Long,
        val tracks: List<CuratedTrackDto>
    )

    companion object {
        const val CURATED_DIL_SE_ID: Long = -101L
        const val CURATED_SOMEWHERE_BETWEEN_ID: Long = -102L

        const val CURATED_DIL_SE_WEB_ID: String = "dev-gift-dil-se"
        const val CURATED_SOMEWHERE_BETWEEN_WEB_ID: String = "dev-gift-somewhere-between"

        val CURATED_PLAYLIST_IDS: Set<Long> = setOf(CURATED_DIL_SE_ID, CURATED_SOMEWHERE_BETWEEN_ID)
        val CURATED_WEB_IDS: Set<String> = setOf(CURATED_DIL_SE_WEB_ID, CURATED_SOMEWHERE_BETWEEN_WEB_ID)

        fun isCurated(id: Long): Boolean = id in CURATED_PLAYLIST_IDS
        fun isCurated(id: String): Boolean = id in CURATED_WEB_IDS

        fun empty(): CuratedPlaylistDataSource =
            CuratedPlaylistDataSource(null, Gson(), true, null)
    }

    private val cachedPlaylists: List<CuratedPlaylistDto> by lazy {
        if (empty) return@lazy emptyList()
        loadCuratedPlaylists()
    }

    private fun loadCuratedPlaylists(): List<CuratedPlaylistDto> {
        val stream = openJsonStream() ?: return emptyList()
        return try {
            InputStreamReader(stream, StandardCharsets.UTF_8).use { reader ->
                val type = object : TypeToken<List<CuratedPlaylistDto>>() {}.type
                gson.fromJson<List<CuratedPlaylistDto>>(reader, type) ?: emptyList()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun openJsonStream(): InputStream? {
        // 1. Android AssetManager (runtime on device/emulator)
        if (context != null) {
            try {
                val stream = context.assets?.open("playlists/curated_playlists.json")
                if (stream != null) return stream
            } catch (_: Throwable) {}
        }

        // 2. ClassLoader resource (JVM unit test classpath)
        try {
            val stream = javaClass.classLoader?.getResourceAsStream("playlists/curated_playlists.json")
            if (stream != null) return stream
        } catch (_: Throwable) {}

        // 3. Direct filesystem fallback (development / Gradle test environments)
        val candidatePaths = listOf(
            "app/src/main/assets/playlists/curated_playlists.json",
            "../app/src/main/assets/playlists/curated_playlists.json",
            "src/main/assets/playlists/curated_playlists.json",
            "app/src/main/resources/playlists/curated_playlists.json",
            "../app/src/main/resources/playlists/curated_playlists.json"
        )
        for (path in candidatePaths) {
            val file = File(path)
            if (file.exists() && file.isFile) {
                return file.inputStream()
            }
        }
        return null
    }

    /**
     * Returns the 2 curated playlists with identical web metadata and ordering:
     * 1. Dil Se, For You (ID: -101)
     * 2. Somewhere Between (ID: -102)
     */
    fun getCuratedPlaylists(): List<Playlist> {
        return cachedPlaylists.map { dto ->
            val numericId = when (dto.id) {
                CURATED_DIL_SE_WEB_ID -> CURATED_DIL_SE_ID
                CURATED_SOMEWHERE_BETWEEN_WEB_ID -> CURATED_SOMEWHERE_BETWEEN_ID
                else -> dto.id.hashCode().toLong()
            }
            Playlist(
                id = numericId,
                name = dto.title,
                songCount = dto.tracks.size,
                createdAt = dto.createdAt,
                coverPath = dto.coverUrl,
                description = dto.description,
                subtitle = dto.subtitle,
                isCurated = true,
                curatedId = dto.id
            )
        }.sortedBy {
            // Dil Se always first, Somewhere Between always second
            if (it.id == CURATED_DIL_SE_ID) -2 else if (it.id == CURATED_SOMEWHERE_BETWEEN_ID) -1 else 0
        }
    }

    fun getCuratedPlaylist(id: Long): Playlist? =
        getCuratedPlaylists().find { it.id == id }

    fun getCuratedPlaylistByWebId(webId: String): Playlist? =
        getCuratedPlaylists().find { it.curatedId == webId }

    /**
     * Returns the complete ordered track list for a curated playlist.
     */
    fun getCuratedTracks(playlistId: Long): List<Song> {
        val webId = when (playlistId) {
            CURATED_DIL_SE_ID -> CURATED_DIL_SE_WEB_ID
            CURATED_SOMEWHERE_BETWEEN_ID -> CURATED_SOMEWHERE_BETWEEN_WEB_ID
            else -> return emptyList()
        }
        val playlistDto = cachedPlaylists.find { it.id == webId } ?: return emptyList()

        return playlistDto.tracks.mapIndexed { index, trackDto ->
            Song(
                id = MediaId(trackDto.id),
                title = trackDto.title,
                artist = trackDto.artist,
                album = trackDto.album,
                durationMs = trackDto.durationMs,
                source = SongSource.ARCLUNE_DOWNLOAD,
                uri = Uri.EMPTY,
                artworkUri = trackDto.artworkUrl?.let { Uri.parse(it) },
                lyricsUri = null,
                trackNumber = index + 1,
                year = 0,
                dateAdded = playlistDto.createdAt,
                sizeBytes = 0L,
                displayName = trackDto.title,
                relativePath = null,
                providerId = trackDto.provider,
                providerTrackId = trackDto.providerTrackId
            )
        }
    }

    /**
     * All tracks across all curated playlists.
     */
    fun getAllCuratedTracks(): List<Song> =
        getCuratedPlaylists().flatMap { getCuratedTracks(it.id) }

    /**
     * Finds a curated track by exact MediaId, provider composite key (`provider:providerTrackId`),
     * or providerTrackId.
     */
    fun findCuratedTrack(songId: String): Song? {
        val needle = songId.trim()
        val canonicalNeedleKey = if (needle.contains(':')) {
            val pid = ProviderFormatter.canonicalProviderId(needle.substringBefore(':'))
            val tid = needle.substringAfter(':')
            if (pid.isNotEmpty() && tid.isNotEmpty()) "$pid:$tid" else null
        } else null
        return getAllCuratedTracks().find { track ->
            val trackPid = ProviderFormatter.canonicalProviderId(track.providerId)
            track.id.value.equals(needle, ignoreCase = true) ||
                (trackPid.isNotEmpty() && track.providerTrackId != null && (
                    "$trackPid:${track.providerTrackId}".equals(needle, ignoreCase = true) ||
                        (canonicalNeedleKey != null && "$trackPid:${track.providerTrackId}".equals(canonicalNeedleKey, ignoreCase = true))
                    )) ||
                (track.providerTrackId != null && track.providerTrackId.equals(needle, ignoreCase = true))
        }
    }
}
