package com.arclune.domain.usecase

import android.content.Context
import android.net.Uri
import com.arclune.domain.repository.MusicRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Persists a user-selected playlist cover.
 *
 * Copies the picked image into the app-owned `playlist_covers` directory and
 * records its absolute path via [MusicRepository.updatePlaylistCover]. Only
 * EVER writes the custom-cover field; generated/collage artwork is derived
 * in the UI layer and untouched by this path.
 *
 * Phase 1.1: self-dispatches to Dispatchers.IO. The previous "callers must
 * dispatch to IO" contract left a multi-MB ContentResolver copy one missed
 * dispatcher away from the Main thread; both current callers already use IO
 * so this is behavior-preserving hardening, not a behavior change.
 */
class SetPlaylistCoverUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val musicRepository: MusicRepository
) {
    suspend operator fun invoke(playlistId: Long, uri: Uri): String? = withContext(Dispatchers.IO) {
        val coversDir = File(context.filesDir, "playlist_covers")
        if (!coversDir.exists()) {
            coversDir.mkdirs()
        }
        val targetFile = File(coversDir, "playlist_${playlistId}_cover.jpg")
        context.contentResolver.openInputStream(uri)?.use { input ->
            targetFile.outputStream().use { output ->
                input.copyTo(output)
            }
        } ?: return@withContext null
        musicRepository.updatePlaylistCover(playlistId, targetFile.absolutePath)
        targetFile.absolutePath
    }
}
