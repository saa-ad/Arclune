package com.arclune.domain.model

import android.net.Uri
import com.arclune.core.model.MediaId
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Menu download state derives from canonical state only:
 * [Song.isDownloaded] and the [Download] record for the stable provider
 * identity. Playlist membership never influences it, and failed downloads
 * never present as downloaded.
 */
@RunWith(RobolectricTestRunner::class)
class SongDownloadMenuStateTest {

    private fun song(
        id: String = "saved_1",
        downloaded: Boolean = false,
        providerId: String? = "jamendo",
        providerTrackId: String? = "j1"
    ): Song = Song(
        id = MediaId(id),
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        source = if (downloaded) SongSource.ARCLUNE_DOWNLOAD else SongSource.DEVICE,
        uri = if (downloaded) Uri.parse("file:///x.mp3") else Uri.EMPTY,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    private fun download(
        status: DownloadStatus,
        provider: String = "jamendo",
        itemId: String = "j1"
    ) = Download(
        id = 1L,
        provider = provider,
        providerItemId = itemId,
        title = "Title",
        artist = "Artist",
        status = status
    )

    @Test
    fun downloadedSong_showsDone() {
        assertThat(songDownloadMenuState(song(downloaded = true), emptyList()))
            .isEqualTo(SongDownloadMenuState.Done)
    }

    @Test
    fun streamedFullPlaybackSong_withRemoteUri_showsReady() {
        // Discover full-playback streams masquerade as ARCLUNE_DOWNLOAD with a
        // remote http(s) URI. They are not local files: the row must offer
        // "Download Song", not "Downloaded".
        val streamed = Song(
            id = MediaId("full:jamendo:j1"),
            title = "Title",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://example.com/stream.mp3"),
            providerId = "jamendo",
            providerTrackId = "j1"
        )
        assertThat(songDownloadMenuState(streamed, emptyList()))
            .isEqualTo(SongDownloadMenuState.Ready)
    }

    @Test
    fun streamedSong_withInProgressRecord_showsBusy() {
        val streamed = Song(
            id = MediaId("full:jamendo:j1"),
            title = "Title",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://example.com/stream.mp3"),
            providerId = "jamendo",
            providerTrackId = "j1"
        )
        assertThat(songDownloadMenuState(streamed, listOf(download(DownloadStatus.DOWNLOADING))))
            .isEqualTo(SongDownloadMenuState.Busy)
    }

    @Test
    fun completedRecord_showsDone() {
        assertThat(songDownloadMenuState(song(), listOf(download(DownloadStatus.COMPLETED))))
            .isEqualTo(SongDownloadMenuState.Done)
    }

    @Test
    fun noRecord_showsReady() {
        assertThat(songDownloadMenuState(song(), emptyList()))
            .isEqualTo(SongDownloadMenuState.Ready)
    }

    @Test
    fun queuedDownloadingPaused_showBusy() {
        listOf(DownloadStatus.QUEUED, DownloadStatus.DOWNLOADING, DownloadStatus.PAUSED).forEach {
            assertThat(songDownloadMenuState(song(), listOf(download(it))))
                .isEqualTo(SongDownloadMenuState.Busy)
        }
    }

    @Test
    fun failedOrCancelled_showReadyForRetry() {
        listOf(DownloadStatus.FAILED, DownloadStatus.CANCELLED).forEach {
            assertThat(songDownloadMenuState(song(), listOf(download(it))))
                .isEqualTo(SongDownloadMenuState.Ready)
        }
    }

    @Test
    fun deviceOnlySong_withoutProviderIdentity_isHidden() {
        val device = song(id = "device-9", providerId = null, providerTrackId = null)
        assertThat(songDownloadMenuState(device, emptyList()))
            .isEqualTo(SongDownloadMenuState.Hidden)
    }

    @Test
    fun unrelatedRecord_doesNotMatch() {
        assertThat(songDownloadMenuState(song(), listOf(download(DownloadStatus.COMPLETED, itemId = "other"))))
            .isEqualTo(SongDownloadMenuState.Ready)
    }

    @Test
    fun downloadItemMapping_carriesStableIdentity() {
        val item = song().toDownloadDiscoveryItem()!!
        assertThat(item.provider).isEqualTo("jamendo")
        assertThat(item.providerItemId).isEqualTo("j1")
        assertThat(item.title).isEqualTo("Title")
    }

    @Test
    fun downloadItemMapping_deviceSong_returnsNull() {
        val device = song(id = "device-9", providerId = null, providerTrackId = null)
        assertThat(device.toDownloadDiscoveryItem()).isNull()
    }
}
