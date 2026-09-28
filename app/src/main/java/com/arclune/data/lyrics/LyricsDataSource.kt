package com.arclune.data.lyrics

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import android.util.Log
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads raw LRC file content for a given [Song] using a robust, multi-strategy resolution:
 *
 * Strategy 1: Explicit [Song.lyricsUri] (if set, opened directly via ContentResolver).
 * Strategy 2: [SongSource.ARCLUNE_DOWNLOAD] (app-private download directory sidecar file).
 * Strategy 3: Filesystem sidecar resolution for pre-Q (API < 29, e.g. Android 7.1.2 / API 25):
 *             Resolves the exact audio file path from [MediaStore.Audio.Media.DATA] or file URI,
 *             then directly inspects the audio's parent directory for `<nameWithoutExtension>.lrc`
 *             or `<title>.lrc`. Avoids the pre-Q MediaScanner omission of .lrc files.
 * Strategy 4: Android 10+ (API 29+) Scoped Storage:
 *             Safely queries [MediaStore.MediaColumns.RELATIVE_PATH] only on Q+ devices and
 *             resolves the adjacent .lrc via [MediaStore.Files].
 *
 * Guarantees:
 * - NO API-29-only columns (RELATIVE_PATH) are ever queried on API < 29.
 * - Stale/fallback lyrics are never cross-pollinated between songs.
 * - All file I/O runs on the IO dispatcher.
 * - All failures return null gracefully; playback is never affected.
 */
@Singleton
class LyricsDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    // Test hooks — overridden in JVM tests to avoid mocking static ContentUris/MediaStore
    internal var contentUriBuilder: (base: Uri, id: Long) -> Uri =
        { base, id -> ContentUris.withAppendedId(base, id) }

    internal var filesUriProvider: () -> Uri =
        { MediaStore.Files.getContentUri("external") ?: Uri.parse("content://media/external/file") }

    internal var sdkIntProvider: () -> Int = { Build.VERSION.SDK_INT }

    internal var logger: (String) -> Unit = { msg ->
        try {
            Log.d("ArcluneLyrics", msg)
        } catch (_: Exception) {
            // JVM tests where android.util.Log is not mocked
        }
    }

    private fun computeSha256Fingerprint(content: String): String {
        return try {
            val digest = MessageDigest.getInstance("SHA-256")
            val hash = digest.digest(content.toByteArray(StandardCharsets.UTF_8))
            hash.joinToString("") { "%02x".format(it) }.take(12)
        } catch (_: Exception) {
            "unknown"
        }
    }

    /**
     * Returns the raw text content of the LRC file associated with [song],
     * or null if no lyrics file is found or readable.
     */
    suspend fun readLrcContent(song: Song): String? = readSidecarContent(song, "lrc")

    /**
     * Returns the raw text content of the word-level JSON file associated with [song],
     * or null if no JSON sidecar file is found or readable.
     */
    suspend fun readJsonContent(song: Song): String? = readSidecarContent(song, "json")

    /**
     * Resolves and reads a sidecar file with the specified [extension] (e.g. "lrc" or "json")
     * associated with [song], using the multi-strategy resolution:
     * 1. Explicit URI
     * 2. ARCLUNE_DOWNLOAD app-private directory
     * 3. Filesystem sidecar resolution (API < 29 or DATA column)
     * 4. MediaStore.Files query (API 29+)
     */
    suspend fun readSidecarContent(song: Song, extension: String): String? = withContext(ioDispatcher) {
        val extUpper = extension.uppercase()
        val extLower = extension.lowercase()
        logger("${extUpper}_RESOLVE trackId=${song.id.value} title=\"${song.title}\" audioUri=${song.uri} explicitLyricsUri=${song.lyricsUri}")

        // Strategy 1: Explicit lyricsUri on the Song
        song.lyricsUri?.let { uri ->
            val uriStr = uri.toString()
            val candidateUri = if (uriStr.endsWith(".$extLower", ignoreCase = true)) {
                uri
            } else if (extLower == "json" && uriStr.endsWith(".lrc", ignoreCase = true)) {
                Uri.parse(uriStr.dropLast(4) + ".json")
            } else if (extLower == "lrc" && uriStr.endsWith(".json", ignoreCase = true)) {
                Uri.parse(uriStr.dropLast(5) + ".lrc")
            } else if (extLower == "lrc") {
                uri
            } else {
                null
            }

            if (candidateUri != null) {
                logger("${extUpper}_CANDIDATE strategy=EXPLICIT uri=$candidateUri")
                val content = try {
                    context.contentResolver.openInputStream(candidateUri)?.use { stream ->
                        stream.bufferedReader(StandardCharsets.UTF_8).readText()
                    }
                } catch (_: Exception) {
                    null
                }
                if (content != null) {
                    logger("${extUpper}_SELECTED trackId=${song.id.value} source=EXPLICIT uri/path=$candidateUri")
                    logger("${extUpper}_CONTENT trackId=${song.id.value} fingerprint=${computeSha256Fingerprint(content)}")
                    return@withContext content
                }
            }
        }

        // Strategy 2: ARCLUNE_DOWNLOAD — private filesystem sidecar discovery
        if (song.source == SongSource.ARCLUNE_DOWNLOAD) {
            val content = findDownloadedSidecar(song, extLower)
            if (content != null) {
                logger("${extUpper}_SELECTED trackId=${song.id.value} source=APP_PRIVATE uri/path=${song.uri}")
                logger("${extUpper}_CONTENT trackId=${song.id.value} fingerprint=${computeSha256Fingerprint(content)}")
                return@withContext content
            }
        }

        // Strategy 3: Direct filesystem sidecar lookup (pre-Q / API < 29, or when DATA column exists)
        if (sdkIntProvider() < Build.VERSION_CODES.Q) {
            val fsFile = findFilesystemSidecar(song, extLower)
            if (fsFile != null) {
                logger("${extUpper}_SELECTED trackId=${song.id.value} source=DATA uri/path=${fsFile.first}")
                logger("${extUpper}_CONTENT trackId=${song.id.value} fingerprint=${computeSha256Fingerprint(fsFile.second)}")
                return@withContext fsFile.second
            }
        }

        // Strategy 4: Scoped-storage MediaStore sidecar discovery (API 29+ only)
        if (sdkIntProvider() >= Build.VERSION_CODES.Q) {
            val (displayName, relativePath) = resolveAudioDisplayInfoApi29(song)
            if (!displayName.isNullOrBlank()) {
                val dotIndex = displayName.lastIndexOf('.')
                val baseName = if (dotIndex > 0) displayName.substring(0, dotIndex) else displayName
                if (baseName.isNotBlank()) {
                    val sidecarDisplayName = "$baseName.$extLower"
                    val sidecarUri = findSidecarUriApi29(sidecarDisplayName, relativePath)
                    if (sidecarUri != null) {
                        val content = try {
                            context.contentResolver.openInputStream(sidecarUri)?.use { stream ->
                                stream.bufferedReader(StandardCharsets.UTF_8).readText()
                            }
                        } catch (_: Exception) {
                            null
                        }
                        if (content != null) {
                            logger("${extUpper}_SELECTED trackId=${song.id.value} source=MEDIASTORE uri/path=$sidecarUri")
                            logger("${extUpper}_CONTENT trackId=${song.id.value} fingerprint=${computeSha256Fingerprint(content)}")
                            return@withContext content
                        }
                    }
                }
            }

            // Filesystem fallback for Q+ if MediaStore does not index the sidecar (e.g. JSON files on Android 11+)
            val fsFile = findFilesystemSidecar(song, extLower)
            if (fsFile != null) {
                logger("${extUpper}_SELECTED trackId=${song.id.value} source=DATA_FALLBACK uri/path=${fsFile.first}")
                logger("${extUpper}_CONTENT trackId=${song.id.value} fingerprint=${computeSha256Fingerprint(fsFile.second)}")
                return@withContext fsFile.second
            }

            logger("${extUpper}_NOT_FOUND trackId=${song.id.value}")
            return@withContext null
        }

        logger("${extUpper}_NOT_FOUND trackId=${song.id.value}")
        null
    }

    /**
     * Strategy 2: Finds a sidecar file for an ARCLUNE_DOWNLOAD song in the app-private
     * downloads directory.
     */
    private fun findDownloadedSidecar(song: Song, ext: String): String? {
        val audioFile = try {
            com.arclune.core.util.FileUtils.resolveToFile(song.uri.toString())
                ?: if (song.uri.scheme == "file") File(song.uri.path ?: return null) else return null
        } catch (_: Exception) {
            return null
        }

        if (!audioFile.exists() || !audioFile.isFile) return null

        val parentDir = audioFile.parentFile ?: return null
        val baseName = audioFile.nameWithoutExtension
        if (baseName.isBlank()) return null

        return checkDirectoryForSidecar(parentDir, baseName, song.title, ext)?.second
    }

    /**
     * Strategy 3: Finds a sidecar file directly in the filesystem directory of the audio file.
     * Essential for API 25 / pre-Q where MediaScanner does not index sidecar files into MediaStore.Files.
     */
    private fun findFilesystemSidecar(song: Song, ext: String): Pair<String, String>? {
        val audioFile = try {
            when (song.uri.scheme) {
                "file" -> {
                    val path = song.uri.path ?: return null
                    File(path)
                }
                "content" -> {
                    if (!isMediaStoreAudioUri(song.uri)) return null
                    // Query DATA column — universally available on API < 29 and often populated on Q+
                    @Suppress("DEPRECATION")
                    val projection = arrayOf(MediaStore.Audio.Media.DATA)
                    context.contentResolver.query(song.uri, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            @Suppress("DEPRECATION")
                            val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                            if (dataCol >= 0) {
                                val path = cursor.getString(dataCol)
                                if (!path.isNullOrBlank()) File(path) else null
                            } else null
                        } else null
                    }
                }
                else -> null
            }
        } catch (_: Exception) {
            null
        } ?: return null

        if (!audioFile.exists() || !audioFile.isFile) return null
        val parentDir = audioFile.parentFile ?: return null
        val baseName = audioFile.nameWithoutExtension

        return checkDirectoryForSidecar(parentDir, baseName, song.title, ext)
    }

    /**
     * Inspects [parentDir] for a sidecar file corresponding to [baseName] or [title].
     */
    private fun checkDirectoryForSidecar(parentDir: File, baseName: String, title: String?, ext: String): Pair<String, String>? {
        if (!parentDir.exists() || !parentDir.isDirectory) return null

        // 1. Exact base name match (<nameWithoutExtension>.<ext>)
        val fileByBaseName = File(parentDir, "$baseName.$ext")
        logger("SIDECAR_CANDIDATE path=${fileByBaseName.absolutePath} exists=${fileByBaseName.exists()} size=${if (fileByBaseName.exists()) fileByBaseName.length() else 0}")
        if (fileByBaseName.exists() && fileByBaseName.isFile && fileByBaseName.canRead()) {
            return try {
                Pair(fileByBaseName.absolutePath, fileByBaseName.readText(StandardCharsets.UTF_8))
            } catch (_: Exception) {
                null
            }
        }

        // 2. Exact title match (<title>.<ext>)
        if (!title.isNullOrBlank()) {
            val fileByTitle = File(parentDir, "$title.$ext")
            logger("SIDECAR_CANDIDATE path=${fileByTitle.absolutePath} exists=${fileByTitle.exists()} size=${if (fileByTitle.exists()) fileByTitle.length() else 0}")
            if (fileByTitle.exists() && fileByTitle.isFile && fileByTitle.canRead()) {
                return try {
                    Pair(fileByTitle.absolutePath, fileByTitle.readText(StandardCharsets.UTF_8))
                } catch (_: Exception) {
                    null
                }
            }
        }

        // 3. Case-insensitive search within the same directory
        val candidates = parentDir.listFiles() ?: return null
        val expectedBase = "$baseName.$ext"
        val expectedTitle = if (!title.isNullOrBlank()) "$title.$ext" else null

        for (candidate in candidates) {
            if (candidate.isFile && candidate.canRead()) {
                if (candidate.name.equals(expectedBase, ignoreCase = true) ||
                    (expectedTitle != null && candidate.name.equals(expectedTitle, ignoreCase = true))
                ) {
                    logger("SIDECAR_CANDIDATE path=${candidate.absolutePath} exists=true size=${candidate.length()} (case-insensitive)")
                    return try {
                        Pair(candidate.absolutePath, candidate.readText(StandardCharsets.UTF_8))
                    } catch (_: Exception) {
                        null
                    }
                }
            }
        }

        return null
    }

    /**
     * Strategy 4: Resolves DISPLAY_NAME and RELATIVE_PATH on Android 10+ (API 29+).
     * Never executes on pre-Q devices.
     */
    private fun resolveAudioDisplayInfoApi29(song: Song): Pair<String?, String?> {
        if (!isMediaStoreAudioUri(song.uri)) {
            return Pair(null, null)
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
                if (!cursor.moveToFirst()) return Pair(null, null)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val pathCol = cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                val path = if (pathCol >= 0) cursor.getString(pathCol) else null
                Pair(name, path)
            } ?: Pair(null, null)
        } catch (_: Exception) {
            Pair(null, null)
        }
    }

    /**
     * Queries [MediaStore.Files] for a file with display name [sidecarDisplayName]
     * in [audioRelativePath] on API 29+.
     */
    private fun findSidecarUriApi29(
        sidecarDisplayName: String,
        audioRelativePath: String?
    ): Uri? {
        val filesUri = filesUriProvider()
        val useRelativePath = !audioRelativePath.isNullOrBlank()

        logger("LYRICS_CANDIDATE queryDisplayName=$sidecarDisplayName relativePath=$audioRelativePath")
        return try {
            if (useRelativePath) {
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=?"
                val args = arrayOf(sidecarDisplayName, audioRelativePath)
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
            } else {
                val selection = "${MediaStore.MediaColumns.DISPLAY_NAME}=?"
                val args = arrayOf(sidecarDisplayName)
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

    private fun isMediaStoreAudioUri(uri: Uri): Boolean {
        return uri.scheme == "content" &&
            uri.authority != null &&
            (uri.authority!!.contains("media") || uri.authority!!.contains("MediaStore")) &&
            uri.path != null &&
            uri.path!!.contains("audio")
    }
}
