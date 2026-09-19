package com.arclune.domain.model

import android.net.Uri
import com.arclune.core.model.MediaId

data class Album(
    val id: MediaId,
    val title: String,
    val artist: String,
    val songCount: Int,
    val artworkUri: Uri? = null,
    val year: Int = 0
)
