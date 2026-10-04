package com.arclune.ui.downloads

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongDownloadMenuState
import com.arclune.domain.model.SongSource
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

/**
 * The helper reuses the existing download system: state flows from the
 * canonical downloads observation, and enqueue goes through the existing
 * use case (which dedups/retries per provider identity).
 */
@RunWith(RobolectricTestRunner::class)
class SongDownloadHelperTest {

    private fun helper(
        downloads: List<Download> = emptyList(),
        enqueue: EnqueueDownloadUseCase = Mockito.mock(EnqueueDownloadUseCase::class.java)
    ): SongDownloadHelper {
        val observe = Mockito.mock(ObserveDownloadsUseCase::class.java)
        whenever(observe()).thenReturn(flowOf(downloads))
        return SongDownloadHelper(observe, enqueue)
    }

    private fun streamedSong(
        id: String = "saved_1",
        providerId: String? = "jamendo",
        providerTrackId: String? = "j1"
    ) = Song(
        id = MediaId(id),
        title = "Title",
        artist = "Artist",
        album = "Album",
        durationMs = 180_000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = Uri.EMPTY,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    private fun song(
        id: String = "saved_1",
        providerId: String? = "jamendo",
        providerTrackId: String? = "j1"
    ) = streamedSong(id, providerId, providerTrackId)

    private fun download(status: DownloadStatus) = Download(
        id = 1L,
        provider = "jamendo",
        providerItemId = "j1",
        title = "Title",
        artist = "Artist",
        status = status
    )

    @Test
    fun observeDownloads_passesThroughCanonicalFlow() = runTest {
        val downloads = listOf(download(DownloadStatus.DOWNLOADING))

        assertThat(helper(downloads).observeDownloads().first()).isEqualTo(downloads)
    }

    @Test
    fun menuState_reflectsCanonicalRecords() {
        val helper = helper(listOf(download(DownloadStatus.COMPLETED)))

        assertThat(helper.menuState(streamedSong().copy(uri = Uri.parse("file:///x.mp3")), emptyList()))
            .isEqualTo(SongDownloadMenuState.Done)
        assertThat(helper.menuState(song(), listOf(download(DownloadStatus.COMPLETED))))
            .isEqualTo(SongDownloadMenuState.Done)
        assertThat(helper.menuState(song(), listOf(download(DownloadStatus.DOWNLOADING))))
            .isEqualTo(SongDownloadMenuState.Busy)
        assertThat(helper.menuState(song(), listOf(download(DownloadStatus.FAILED))))
            .isEqualTo(SongDownloadMenuState.Ready)
        assertThat(helper.menuState(song(), emptyList()))
            .isEqualTo(SongDownloadMenuState.Ready)
    }

    @Test
    fun download_enqueuesMappedItem() = runTest {
        val enqueue = Mockito.mock(EnqueueDownloadUseCase::class.java)
        whenever(enqueue(any())).thenReturn(42L)

        assertThat(helper(enqueue = enqueue).download(song())).isTrue()
        verify(enqueue).invoke(org.mockito.kotlin.argThat {
            provider == "jamendo" && providerItemId == "j1"
        })
    }

    @Test
    fun download_deviceSong_returnsFalseWithoutEnqueue() = runTest {
        val enqueue = Mockito.mock(EnqueueDownloadUseCase::class.java)

        assertThat(
            helper(enqueue = enqueue).download(song(id = "device-1", providerId = null, providerTrackId = null))
        ).isFalse()
        verify(enqueue, never()).invoke(any())
    }

    @Test
    fun download_enqueueThrows_returnsFalse() = runTest {
        val enqueue = Mockito.mock(EnqueueDownloadUseCase::class.java)
        whenever(enqueue(any())).thenAnswer { throw IllegalArgumentException("not downloadable") }

        assertThat(helper(enqueue = enqueue).download(song())).isFalse()
    }
}
