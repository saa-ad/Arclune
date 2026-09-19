package com.arclune.domain.model

import android.net.Uri
import com.arclune.core.model.MediaId

data class Song(
    val id: MediaId,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val source: SongSource,
    val uri: Uri,
    val artworkUri: Uri? = null,
    val lyricsUri: Uri? = null,
    val trackNumber: Int = 0,
    val year: Int = 0,
    val dateAdded: Long = 0L,
    val sizeBytes: Long = 0L,
    val displayName: String? = null,
    val relativePath: String? = null
)
