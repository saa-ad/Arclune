package com.arclune.data.media

import android.content.ContentUris
import android.net.Uri
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtworkDataSource @Inject constructor() {

    fun getArtworkUriForAlbum(albumId: Long): Uri? {
        if (albumId <= 0) return null
        return try {
            ContentUris.withAppendedId(ALBUM_ART_BASE_URI, albumId)
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        val ALBUM_ART_BASE_URI: Uri by lazy {
            Uri.parse("content://media/external/audio/albumart")
        }
    }
}
