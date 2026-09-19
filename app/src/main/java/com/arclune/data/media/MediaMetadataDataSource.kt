package com.arclune.data.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.arclune.core.common.ArcluneDispatchers
import com.arclune.core.common.Dispatcher
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaMetadataDataSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {

    suspend fun extractAdditionalMetadata(uri: Uri): Map<String, String?> = withContext(ioDispatcher) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            mapOf(
                "title" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE),
                "artist" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                "album" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                "duration" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION),
                "bitrate" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE),
                "mimeType" to retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
            )
        } catch (e: Exception) {
            emptyMap()
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
}
