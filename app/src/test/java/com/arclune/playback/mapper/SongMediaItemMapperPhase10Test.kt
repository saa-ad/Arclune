package com.arclune.playback.mapper

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner

/**
 * Phase 10 tests for [SongMediaItemMapper] with ARCLUNE_DOWNLOAD songs.
 *
 * Verifies that:
 * - A downloaded Song produces a valid local MediaItem
 * - The MediaItem URI points to the ARCLUNE-owned local file URI
 * - The MediaItem ID matches the Song's stable download id
 * - Source is encoded in MediaMetadata extras
 * - Existing device song mapping is unchanged (regression)
 */
@RunWith(RobolectricTestRunner::class)
class SongMediaItemMapperPhase10Test {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private val downloadedSong = Song(
        id = MediaId("download_42"),
        title = "Offline Track",
        artist = "Offline Artist",
        album = "Offline Album",
        durationMs = 185_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = dummyUri,
        artworkUri = null
    )

    private val deviceSong = Song(
        id = MediaId("999"),
        title = "Device Track",
        artist = "Device Artist",
        album = "Device Album",
        durationMs = 200_000L,
        source = SongSource.DEVICE,
        uri = dummyUri
    )

    @Test
    fun downloadedSong_producesMediaItem_withCorrectId() {
        val mediaItem = SongMediaItemMapper.toMediaItem(downloadedSong)

        assertThat(mediaItem.mediaId).isEqualTo("download_42")
    }

    @Test
    fun downloadedSong_producesMediaItem_withLocalFileUri() {
        val mediaItem = SongMediaItemMapper.toMediaItem(downloadedSong)

        // The URI must be the song's uri (the local file:// URI)
        assertThat(mediaItem.localConfiguration?.uri).isEqualTo(dummyUri)
    }

    @Test
    fun downloadedSong_encodesSourceInExtras() {
        val mediaItem = SongMediaItemMapper.toMediaItem(downloadedSong)
        val source = mediaItem.mediaMetadata.extras?.getString("source")

        assertThat(source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD.name)
    }

    @Test
    fun downloadedSong_mediaMetadata_hasCorrectTitleArtistAlbum() {
        val mediaItem = SongMediaItemMapper.toMediaItem(downloadedSong)
        val meta = mediaItem.mediaMetadata

        assertThat(meta.title?.toString()).isEqualTo("Offline Track")
        assertThat(meta.artist?.toString()).isEqualTo("Offline Artist")
        assertThat(meta.albumTitle?.toString()).isEqualTo("Offline Album")
    }

    @Test
    fun deviceSong_mappingUnchanged() {
        val mediaItem = SongMediaItemMapper.toMediaItem(deviceSong)

        assertThat(mediaItem.mediaId).isEqualTo("999")
        assertThat(mediaItem.localConfiguration?.uri).isEqualTo(dummyUri)
        val source = mediaItem.mediaMetadata.extras?.getString("source")
        assertThat(source).isEqualTo(SongSource.DEVICE.name)
    }

    @Test
    fun downloadedSong_mixedQueue_allMapCorrectly() {
        val songs = listOf(deviceSong, downloadedSong)
        val mediaItems = songs.map { SongMediaItemMapper.toMediaItem(it) }

        assertThat(mediaItems[0].mediaId).isEqualTo("999")
        assertThat(mediaItems[1].mediaId).isEqualTo("download_42")
    }

    @Test
    fun ccmixterUri_producesCleanMediaItem() {
        val song = downloadedSong.copy(uri = Uri.parse("https://ccmixter.org/content/artist/file.mp3"))

        val mediaItem = SongMediaItemMapper.toMediaItem(song)

        assertThat(mediaItem.localConfiguration?.uri.toString())
            .isEqualTo("https://ccmixter.org/content/artist/file.mp3")
        assertThat(mediaItem.mediaId).isEqualTo("download_42")
    }
}
