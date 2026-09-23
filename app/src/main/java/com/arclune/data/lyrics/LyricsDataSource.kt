package com.arclune.data.lyrics

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.Song
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.charset.StandardCharsets
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads raw LRC file content for a given [Song] using scoped-storage compliant APIs.
 *
 * Discovery strategy (lazy — resolved per-song, no full-device scan):
 *
 * 1. If [Song.lyricsUri] is explicitly set, open that content URI directly via
 *    [ContentResolver.openInputStream].
 * 2. Otherwise, lazily discover a sidecar `.lrc` through MediaStore:
 *    a) Resolve the audio's [Song.displayName] / [Song.relativePath] — either from the
 *       already-populated Song fields (preferred) or by querying [Song.uri] for
 *       [MediaStore.MediaColumns.DISPLAY_NAME] / [MediaStore.MediaColumns.RELATIVE_PATH].
 *    b) Derive the expected lyrics display name: `<baseName>.lrc`
 *       (e.g. `track.mp3` → `track.lrc`).
 *    c) Query [MediaStore.Files.getContentUri] for `DISPLAY_NAME = lrcName`
 *       plus `RELATIVE_PATH = audioRelativePath` when available. The query is
 *       scoped to the audio's directory, so different albums with same filename
 *       do not collide.
 *    d) If a matching row is found, open it via [ContentResolver.openInputStream]
 *       using the discovered content URI — never via [java.io.File] or
 *       [MediaStore.Audio.Media.DATA].
 *
 * All file I/O runs on the IO dispatcher. All failures return null gracefully.
 * No broad storage permissions (MANAGE_EXTERNAL_STORAGE) required — only the
 * already-declared READ_MEDIA_AUDIO / READ_EXTERNAL_STORAGE.
 */
@Singleton
class LyricsDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    // Test hook — overridden in JVM tests to avoid mocking static ContentUris/MediaStore
    internal var contentUriBuilder: (base: Uri, id: Long) -> Uri =
        { base, id -> ContentUris.withAppendedId(base, id) }

    internal var filesUriProvider: () -> Uri =
        { MediaStore.Files.getContentUri("external") ?: Uri.parse("content://media/external/file") }

    /**
     * Returns the raw text content of the LRC file associated with [song],
     * or null if no lyrics file is found or readable.
     */
    suspend fun readLrcContent(song: Song): String? = withContext(ioDispatcher) {
        // Strategy 1: explicit lyricsUri on the Song
        song.lyricsUri?.let { uri ->
            return@withContext try {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    stream.bufferedReader(Charsets.UTF_8).readText()
                }
            } catch (_: Exception) {
                null
            }
        }

        // Strategy 2: ARCLUNE_DOWNLOAD — private filesystem sidecar discovery
        // Must run before MediaStore lookup since ARCLUNE_DOWNLOAD songs are not in MediaStore
        if (song.source == com.arclune.domain.model.SongSource.ARCLUNE_DOWNLOAD) {
            return@withContext findDownloadedSidecarLrc(song)
        }

        // Strategy 3: MediaStore sidecar discovery (DEVICE songs only)
        // Use the song's exact MediaStore URI to resolve the exact audio row,
        // then derive the adjacent LRC. This avoids duplicate-file collisions.
        val (displayName, relativePath) = resolveAudioDisplayInfo(song)
            ?: return@withContext null

        if (displayName.isNullOrBlank()) return@withContext null

        // Derive expected .lrc file name (case-insensitive match follows)
        val dotIndex = displayName.lastIndexOf('.')
        val baseName = if (dotIndex > 0) displayName.substring(0, dotIndex) else displayName
        if (baseName.isBlank()) return@withContext null
        val lrcDisplayName = "$baseName.lrc"

        val lrcUri = findSidecarLrcUri(lrcDisplayName, relativePath) ?: return@withContext null

        return@withContext try {
            context.contentResolver.openInputStream(lrcUri)?.use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Finds a sidecar .lrc file for an ARCLUNE_DOWNLOAD song in the app-private downloads directory.
     * The song.uri is a file:// URI pointing to the audio file.
     * The .lrc file is expected in the same directory with the same base name.
     */
    private fun findDownloadedSidecarLrc(song: Song): String? {
        val audioFile = try {
            // song.uri is a file:// URI for downloaded songs
            if (song.uri.scheme != "file") return null
            File(song.uri.path!!)
        } catch (_: Exception) {
            return null
        }

        if (!audioFile.exists() || !audioFile.isFile) return null

        val parentDir = audioFile.parentFile ?: return null
        val baseName = audioFile.nameWithoutExtension
        if (baseName.isBlank()) return null

        val lrcFile = File(parentDir, "$baseName.lrc")
        if (!lrcFile.exists() || !lrcFile.isFile) return null

        return try {
            lrcFile.readText(StandardCharsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Resolves the audio file's DISPLAY_NAME and RELATIVE_PATH by querying
     * the exact MediaStore row identified by [song.uri].
     * This ensures the correct row is used even when duplicate filenames exist
     * in different directories.
     *
     * Returns null if the URI is not a MediaStore URI or the query fails.
     */
    private fun resolveAudioDisplayInfo(song: Song): Pair<String?, String?>? {
        // Only handle MediaStore content URIs
        if (!isMediaStoreAudioUri(song.uri)) {
            return null
        }

        return try {
            context.contentResolver.query(
                song.uri,
                arrayOf(
                    MediaStore.MediaColumns.DISPLAY_NAME,
                    MediaStore.MediaColumns.RELATIVE_PATH
                ),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return null
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                val path = if (pathCol >= 0) cursor.getString(pathCol) else null
                if (name.isNullOrBlank()) null else Pair(name, path)
            }
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Checks if the URI is a MediaStore audio content URI.
     */
    private fun isMediaStoreAudioUri(uri: Uri): Boolean {
        return uri.scheme == "content" &&
            uri.authority != null &&
            (uri.authority!!.contains("media") || uri.authority!!.contains("MediaStore")) &&
            uri.path != null &&
            uri.path!!.contains("audio")
    }

    /**
     * Queries [MediaStore.Files] for a file with display name [lrcDisplayName]
     * in [audioRelativePath]. Uses an exact RELATIVE_PATH match when available
     * (API 29+), otherwise falls back to a display-name-only match.
     *
     * Returns the content URI of the .lrc file, or null if not found.
     */
    private fun findSidecarLrcUri(
        lrcDisplayName: String,
        audioRelativePath: String?
    ): Uri? {
        val filesUri = filesUriProvider()
        val useRelativePath = !audioRelativePath.isNullOrBlank()

        return try {
            if (useRelativePath) {
                // Scoped query: DISPLAY_NAME + RELATIVE_PATH
                // Note: RELATIVE_PATH values from MediaStore end with '/' — match exactly.
                // On pre-Q devices where column does not exist, query will throw and we fall back to null
                // (caller treats null as not found, which is scoped-storage safe).
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
                val args = arrayOf(lrcDisplayName, audioRelativePath)
                context.contentResolver.query(
                    filesUri,
                    arrayOf(MediaStore.MediaColumns._ID),
                    selection,
                    args,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                        if (idCol >= 0) {
                            val id = cursor.getLong(idCol)
                            return contentUriBuilder(filesUri, id)
                        }
                    }
                    null
                } ?: run {
                    // No match in same directory — treat as not found (do not fall back to global
                    // display-name-only to avoid cross-directory collisions).
                    null
                }
            } else {
                // Fallback: DISPLAY_NAME only (unknown relative path)
                // Still not a filesystem scan — exact filename match via MediaStore index.
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=?"
                val args = arrayOf(lrcDisplayName)
                context.contentResolver.query(
                    filesUri,
                    arrayOf(MediaStore.MediaColumns._ID),
                    selection,
                    args,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                        if (idCol >= 0) {
                            val id = cursor.getLong(idCol)
                            return contentUriBuilder(filesUri, id)
                        }
                    }
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
