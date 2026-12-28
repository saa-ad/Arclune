package com.arclune.playback.mapper

import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource

object SongMediaItemMapper {

    fun toMediaItem(song: Song, artworkData: ByteArray? = null): MediaItem {
        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist)
            .setAlbumTitle(song.album)
            .setArtworkUri(song.artworkUri)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .apply {
                if (artworkData != null && artworkData.isNotEmpty()) {
                    setArtworkData(artworkData, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                }
            }
            .setExtras(
                Bundle().apply {
                    putLong("durationMs", song.durationMs)
                    putInt("trackNumber", song.trackNumber)
                    putInt("year", song.year)
                    putLong("dateAdded", song.dateAdded)
                    putLong("sizeBytes", song.sizeBytes)
                    putString("source", song.source.name)
                }
            )
            .build()

        return MediaItem.Builder()
            .setMediaId(song.id.value)
            .setUri(song.uri)
            .setMediaMetadata(metadata)
            .build()
    }
}
