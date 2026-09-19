package com.arclune.core.util

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

object UriUtils {

    fun getAudioContentUri(id: Long): Uri {
        return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    }

    fun getAlbumArtUri(albumId: Long): Uri {
        return ContentUris.withAppendedId(
            Uri.parse("content://media/external/audio/albumart"),
            albumId
        )
    }
}
