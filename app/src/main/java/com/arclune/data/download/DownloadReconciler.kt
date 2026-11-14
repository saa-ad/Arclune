package com.arclune.data.download

import android.content.Context
import android.net.Uri
import android.util.Log
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import com.arclune.core.util.FileUtils
import com.arclune.data.db.DownloadDao
import com.arclune.domain.model.DownloadStatus
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

private const val TAG = "DownloadReconciler"

/**
 * Startup reconciliation for downloaded tracks.
 * Reconciles Room download records against physical storage without destructive deletion.
 *
 * Requirements:
 * 1. Load persisted download records from Room.
 * 2. Resolve the stored URI correctly (handling both file:/// and raw filesystem paths).
 * 3. Check the actual filesystem location.
 * 4. Only mark a record stale/missing if the physical file genuinely does not exist.
 * 5. NEVER delete a valid Room row because URI parsing was incorrect.
 * 6. Non-destructive: preserve Room records even when physical files are missing or malformed,
 *    marking them appropriately according to application's stale-download behavior.
 */
@Singleton
class DownloadReconciler @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    private val bundledLyricsResolver: com.arclune.data.lyrics.BundledLyricsResolver? = null,
    private val playlistDao: com.arclune.data.db.PlaylistDao? = null,
    private val playlistSongDao: com.arclune.data.db.PlaylistSongDao? = null,
    private val savedTrackDao: com.arclune.data.db.SavedProviderTrackDao? = null
) {

    suspend fun reconcile(): Int = withContext(ioDispatcher) {
        // Reconcile curated playlist modifications (Phase 10D: Dil Se For You)
        reconcileDilSePlaylist()

        val completedDownloads = try {
            downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load completed downloads from Room", e)
            return@withContext 0
        }

        var reconciledCount = 0

        for (record in completedDownloads) {
            val candidatePath = record.destinationPath ?: record.localAudioUri
            val uri = record.localAudioUri?.let { runCatching { Uri.parse(it) }.getOrNull() }
                ?: candidatePath?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val uriScheme = uri?.scheme
            val resolvedFile = FileUtils.resolveToFile(record.destinationPath)
                ?: FileUtils.resolveToFile(record.localAudioUri)

            val exists = resolvedFile?.exists() == true && resolvedFile.isFile &&
                // Phase 1.3: zero-byte files are never playable; treat them as
                // missing so they converge to the same recoverable state.
                resolvedFile.length() > 0L

            Log.d(
                TAG,
                "Startup reconciliation: ID=${record.id}, Room URI=${record.localAudioUri}, " +
                    "parsed URI scheme=$uriScheme, resolved filesystem path=${resolvedFile?.absolutePath}, " +
                    "filesystem exists result=$exists"
            )

            if (resolvedFile == null) {
                // Malformed or unresolvable path: preserve record, never delete!
                Log.w(
                    TAG,
                    "Startup reconciliation: ID=${record.id} unresolvable URI/path. Decision: PRESERVE_RECORD"
                )
                continue
            }

            if (exists) {
                Log.d(TAG, "Startup reconciliation: ID=${record.id}. Decision: PRESERVE_COMPLETED")

                var activeAudioFile = resolvedFile
                // Migration: If file is located directly in downloads/ instead of a self-contained package folder
                val parentDir = resolvedFile.parentFile
                val isDirectlyInDownloadsDir = parentDir != null &&
                    parentDir.name == "downloads" &&
                    parentDir.canonicalPath.startsWith(context.filesDir.canonicalPath)

                if (isDirectlyInDownloadsDir) {
                    try {
                        val pkg = DownloadPackage.create(
                            downloadsDir = parentDir,
                            packageDirName = resolvedFile.nameWithoutExtension,
                            audioFileName = resolvedFile.name
                        )
                        if (!pkg.packageDir.exists()) {
                            pkg.packageDir.mkdirs()
                        }
                        if (!pkg.audioFile.exists() && resolvedFile.renameTo(pkg.audioFile)) {
                            activeAudioFile = pkg.audioFile
                            // Also migrate sidecars if present in downloads/
                            val legacyLrc = File(parentDir, "${resolvedFile.nameWithoutExtension}.lrc")
                            if (legacyLrc.exists() && !pkg.lrcFile.exists()) {
                                legacyLrc.renameTo(pkg.lrcFile)
                            }
                            val legacyJson = File(parentDir, "${resolvedFile.nameWithoutExtension}.json")
                            if (legacyJson.exists() && !pkg.jsonFile.exists()) {
                                legacyJson.renameTo(pkg.jsonFile)
                            }
                            Log.i(TAG, "Migrated download ID=${record.id} to package folder: ${pkg.packageDir.absolutePath}")
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to migrate download ID=${record.id} to package folder: ${e.message}")
                    }
                }

                // Backfill canonical lyrics sidecars if missing from the package
                try {
                    val pkg = DownloadPackage.fromAudioFile(activeAudioFile)
                    if (pkg.packageDir.exists() && pkg.packageDir.isDirectory) {
                        if (!pkg.lrcFile.exists() || !pkg.jsonFile.exists()) {
                            val bundled = bundledLyricsResolver?.resolveLyrics(record.title, record.artist)
                            if (bundled != null) {
                                if (!pkg.lrcFile.exists() && !bundled.lrcContent.isNullOrBlank()) {
                                    val tmp = File("${pkg.lrcFile.absolutePath}.tmp")
                                    tmp.writeText(bundled.lrcContent.trim(), Charsets.UTF_8)
                                    tmp.renameTo(pkg.lrcFile)
                                    Log.i(TAG, "Reconciler: backfilled LRC for ${record.title} at ${pkg.lrcFile.absolutePath}")
                                }
                                if (!pkg.jsonFile.exists() && !bundled.jsonContent.isNullOrBlank()) {
                                    val tmp = File("${pkg.jsonFile.absolutePath}.tmp")
                                    tmp.writeText(bundled.jsonContent.trim(), Charsets.UTF_8)
                                    tmp.renameTo(pkg.jsonFile)
                                    Log.i(TAG, "Reconciler: backfilled JSON for ${record.title} at ${pkg.jsonFile.absolutePath}")
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to backfill lyrics during reconciliation for ${record.title}: ${e.message}")
                }

                val canonicalAudioUri = "file://${activeAudioFile.absolutePath}"
                val canonicalDestPath = activeAudioFile.absolutePath
                if (record.localAudioUri != canonicalAudioUri ||
                    record.destinationPath != canonicalDestPath ||
                    !record.isDownloaded
                ) {
                    val updated = record.copy(
                        destinationPath = canonicalDestPath,
                        localAudioUri = canonicalAudioUri,
                        isDownloaded = true,
                        errorMessage = null,
                        updatedAt = System.currentTimeMillis()
                    )
                    downloadDao.upsert(updated)
                }
                reconciledCount++
            } else {
                // Physical file genuinely missing: follow existing intended stale-download behavior
                // (do NOT delete valid Room row!)
                Log.w(
                    TAG,
                    "Startup reconciliation: ID=${record.id} physical file missing at ${resolvedFile.absolutePath}. " +
                        "Decision: MARK_FILE_MISSING (NON_DESTRUCTIVE)"
                )
                val updated = record.copy(
                    isDownloaded = false,
                    errorMessage = "File missing",
                    updatedAt = System.currentTimeMillis()
                )
                downloadDao.upsert(updated)
            }
        }

        reconciledCount
    }

    private suspend fun reconcileDilSePlaylist() {
        val pDao = playlistDao ?: return
        val psDao = playlistSongDao ?: return

        try {
            val allPlaylists = pDao.getAll()
            val dilSePlaylists = allPlaylists.filter {
                it.name.contains("Dil Se", ignoreCase = true)
            }

            for (playlist in dilSePlaylists) {
                val songs = psDao.getSongs(playlist.id)
                for (ps in songs) {
                    val sId = ps.songId
                    var matchesTarget = sId.contains("bairagi", ignoreCase = true) ||
                        sId.contains("fBTGFtki", ignoreCase = true)

                    if (!matchesTarget && savedTrackDao != null && sId.startsWith("saved_")) {
                        val numId = sId.removePrefix("saved_").toLongOrNull()
                        if (numId != null) {
                            val entity = savedTrackDao.getById(numId)
                            if (entity != null) {
                                val titleNorm = entity.title.lowercase()
                                val artistNorm = entity.artist.lowercase()
                                if (titleNorm.contains("bairagi") && (artistNorm.contains("ashman") || entity.providerTrackId == "2AKNZIXV")) {
                                    matchesTarget = true
                                } else if (titleNorm.contains("par ab jo aayegi tu") || entity.providerTrackId == "fBTGFtki") {
                                    matchesTarget = true
                                }
                            }
                        }
                    }

                    if (matchesTarget) {
                        psDao.delete(playlist.id, sId)
                        Log.i(TAG, "Phase 10D: Removed track '$sId' from playlist '${playlist.name}' (underlying files preserved)")
                    }
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error reconciling Dil Se playlist", e)
        }
    }
}
