package com.arclune.data.media

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaStoreDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    private val artworkDataSource: ArtworkDataSource
) {

    suspend fun querySongs(): List<Song> = withContext(ioDispatcher) {
        val songs = mutableListOf<Song>()
        val contentResolver: ContentResolver = context.contentResolver

        val projectionList = mutableListOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.TRACK,
            MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DISPLAY_NAME
        )
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            projectionList.add(MediaStore.Audio.Media.RELATIVE_PATH)
        } else {
            @Suppress("DEPRECATION")
            projectionList.add(MediaStore.Audio.Media.DATA)
        }
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            projectionList.add(MediaStore.Audio.Media.ALBUM_ARTIST)
            projectionList.add(MediaStore.Audio.Media.GENRE)
        }
        val projection = projectionList.toTypedArray()

        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sortOrder = "${MediaStore.Audio.Media.TITLE} COLLATE NOCASE ASC"

        try {
            contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val trackCol = cursor.getColumnIndex(MediaStore.Audio.Media.TRACK)
                val yearCol = cursor.getColumnIndex(MediaStore.Audio.Media.YEAR)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)
                val sizeCol = cursor.getColumnIndex(MediaStore.Audio.Media.SIZE)
                val displayNameCol = cursor.getColumnIndex(MediaStore.Audio.Media.DISPLAY_NAME)
                val relativePathCol = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.RELATIVE_PATH)
                } else {
                    -1
                }
                val albumArtistCol = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ARTIST)
                } else {
                    -1
                }
                val genreCol = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                    cursor.getColumnIndex(MediaStore.Audio.Media.GENRE)
                } else {
                    -1
                }

                while (cursor.moveToNext()) {
                    try {
                        val id = cursor.getLong(idCol)
                        val rawTitle = if (titleCol != -1) cursor.getString(titleCol) else null
                        val rawArtist = if (artistCol != -1) cursor.getString(artistCol) else null
                        val rawAlbum = if (albumCol != -1) cursor.getString(albumCol) else null
                        val rawAlbumArtist = if (albumArtistCol != -1) cursor.getString(albumArtistCol) else null
                        val rawGenre = if (genreCol != -1) cursor.getString(genreCol) else null
                        val albumId = if (albumIdCol != -1) cursor.getLong(albumIdCol) else -1L
                        val duration = if (durationCol != -1) cursor.getLong(durationCol) else 0L
                        val rawTrack = if (trackCol != -1) cursor.getInt(trackCol) else 0
                        val decodedTrack = decodeTrackAndDisc(rawTrack)
                        val year = if (yearCol != -1) cursor.getInt(yearCol) else 0
                        val dateAdded = if (dateAddedCol != -1) cursor.getLong(dateAddedCol) else 0L
                        val size = if (sizeCol != -1) cursor.getLong(sizeCol) else 0L
                        val displayName = if (displayNameCol != -1) cursor.getString(displayNameCol) else null
                        val relativePath = if (relativePathCol != -1) cursor.getString(relativePathCol) else null

                        val title = cleanMetadata(rawTitle)
                            ?: sanitizeDisplayName(displayName)
                            ?: "Unknown Track"
                        val artist = cleanMetadata(rawArtist) ?: "Unknown Artist"
                        val album = cleanMetadata(rawAlbum) ?: "Unknown Album"
                        val albumArtist = cleanMetadata(rawAlbumArtist)
                        val parsedGenres = parseGenreValues(rawGenre)

                        val contentUri = ContentUris.withAppendedId(
                            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                            id
                        )
                        val artworkUri = artworkDataSource.getArtworkUriForAlbum(albumId)

                        songs.add(
                            Song(
                                id = MediaId(id.toString()),
                                title = title,
                                artist = artist,
                                album = album,
                                durationMs = duration,
                                source = SongSource.DEVICE,
                                uri = contentUri,
                                artworkUri = artworkUri,
                                lyricsUri = null,
                                trackNumber = decodedTrack.trackNumber,
                                year = year,
                                dateAdded = dateAdded,
                                sizeBytes = size,
                                displayName = displayName,
                                relativePath = relativePath,
                                albumArtist = albumArtist,
                                discNumber = decodedTrack.discNumber,
                                genre = parsedGenres.firstOrNull(),
                                genres = parsedGenres
                            )
                        )
                    } catch (e: Exception) {
                        // Corrupted individual row is skipped so entire library remains accessible
                        continue
                    }
                }
            }

            if (songs.isNotEmpty() && (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.R || songs.any { it.genre == null })) {
                val genresByAudioId = queryMediaStoreGenreMap(contentResolver)
                if (genresByAudioId.isNotEmpty()) {
                    for (i in songs.indices) {
                        val song = songs[i]
                        val audioId = song.id.value.toLongOrNull() ?: continue
                        val tableGenres = genresByAudioId[audioId].orEmpty()
                        if (tableGenres.isNotEmpty()) {
                            val merged = (song.genres + tableGenres).distinctBy { it.lowercase() }
                            songs[i] = song.copy(
                                genre = merged.firstOrNull(),
                                genres = merged
                            )
                        }
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw e
        } catch (e: Exception) {
            return@withContext emptyList()
        }

        songs
    }

    private fun queryMediaStoreGenreMap(contentResolver: ContentResolver): Map<Long, List<String>> {
        val out = HashMap<Long, MutableList<String>>()
        try {
            contentResolver.query(
                MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Genres._ID, MediaStore.Audio.Genres.NAME),
                null,
                null,
                null
            )?.use { genreCursor ->
                val genreIdCol = genreCursor.getColumnIndex(MediaStore.Audio.Genres._ID)
                val genreNameCol = genreCursor.getColumnIndex(MediaStore.Audio.Genres.NAME)
                if (genreIdCol == -1 || genreNameCol == -1) return emptyMap()

                while (genreCursor.moveToNext()) {
                    val genreId = genreCursor.getLong(genreIdCol)
                    val genreValues = parseGenreValues(genreCursor.getString(genreNameCol))
                    if (genreId <= 0L || genreValues.isEmpty()) continue

                    try {
                        val membersUri = MediaStore.Audio.Genres.Members.getContentUri("external", genreId)
                        contentResolver.query(
                            membersUri,
                            arrayOf(MediaStore.Audio.Genres.Members.AUDIO_ID),
                            null,
                            null,
                            null
                        )?.use { memberCursor ->
                            val audioIdCol = memberCursor.getColumnIndex(MediaStore.Audio.Genres.Members.AUDIO_ID)
                            if (audioIdCol != -1) {
                                while (memberCursor.moveToNext()) {
                                    val audioId = memberCursor.getLong(audioIdCol)
                                    val list = out.getOrPut(audioId) { mutableListOf() }
                                    for (g in genreValues) {
                                        if (list.none { it.equals(g, ignoreCase = true) }) {
                                            list.add(g)
                                        }
                                    }
                                }
                            }
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: SecurityException) {
                        throw e
                    } catch (_: Exception) {
                        // Ignore malformed individual genre member queries
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            throw e
        } catch (_: Exception) {
            return emptyMap()
        }
        return out
    }

    data class DecodedTrackNumber(
        val discNumber: Int,
        val trackNumber: Int
    )

    companion object {
        /**
         * Decodes Android's `MediaStore.Audio.Media.TRACK` field where multi-disc
         * tracks encode `disc * 1000 + track` (e.g., 2005 -> disc 2, track 5).
         * Missing, negative, zero, or malformed values degrade safely to 0.
         */
        fun decodeTrackAndDisc(rawTrack: Int): DecodedTrackNumber {
            if (rawTrack <= 0) return DecodedTrackNumber(discNumber = 0, trackNumber = 0)
            if (rawTrack < 1000) return DecodedTrackNumber(discNumber = 0, trackNumber = rawTrack)
            return DecodedTrackNumber(
                discNumber = rawTrack / 1000,
                trackNumber = rawTrack % 1000
            )
        }

        fun cleanMetadata(value: String?): String? {
            if (value.isNullOrBlank()) return null
            val trimmed = value.trim()
            if (trimmed.equals("<unknown>", ignoreCase = true) ||
                trimmed.equals("unknown", ignoreCase = true)
            ) {
                return null
            }
            return trimmed
        }

        fun parseGenreValues(rawGenre: String?): List<String> {
            val cleaned = cleanMetadata(rawGenre) ?: return emptyList()
            val seen = linkedSetOf<String>()
            val out = mutableListOf<String>()
            for (part in cleaned.split(',', ';', '/', '|')) {
                val token = cleanMetadata(part) ?: continue
                if (token.equals("unknown genre", ignoreCase = true) ||
                    token.equals("other", ignoreCase = true)
                ) {
                    continue
                }
                if (seen.add(token.lowercase())) {
                    out.add(token)
                }
            }
            return out
        }

        fun sanitizeDisplayName(displayName: String?): String? {
            if (displayName.isNullOrBlank()) return null
            val dotIndex = displayName.lastIndexOf('.')
            return if (dotIndex > 0) displayName.substring(0, dotIndex).trim() else displayName.trim()
        }
    }
}
