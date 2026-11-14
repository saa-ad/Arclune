package com.arclune.ui.downloads

import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Regression tests for download-list emission collapsing.
 *
 * The downloads screen renders integer percent + status only, so per-byte
 * counter churn must not produce new list emissions (each one recomposes
 * every row and re-probes artwork files).
 */
class DownloadsDedupTest {

    private fun download(
        progress: Int = 42,
        status: DownloadStatus = DownloadStatus.DOWNLOADING,
        downloadedBytes: Long = 1_000L,
        totalBytes: Long? = 10_000L,
        updatedAt: Long = 123L
    ) = Download(
        id = 7L,
        provider = "jamendo",
        providerItemId = "track-1",
        title = "Title",
        artist = "Artist",
        status = status,
        progress = progress,
        downloadedBytes = downloadedBytes,
        totalBytes = totalBytes,
        updatedAt = updatedAt
    )

    @Test
    fun stripsVolatileCounters() {
        val stripped = download().withoutVolatileProgress()
        assertThat(stripped.downloadedBytes).isEqualTo(0L)
        assertThat(stripped.totalBytes).isNull()
        assertThat(stripped.updatedAt).isEqualTo(0L)
    }

    @Test
    fun preservesVisibleFields() {
        val stripped = download().withoutVolatileProgress()
        assertThat(stripped.id).isEqualTo(7L)
        assertThat(stripped.title).isEqualTo("Title")
        assertThat(stripped.artist).isEqualTo("Artist")
        assertThat(stripped.status).isEqualTo(DownloadStatus.DOWNLOADING)
        assertThat(stripped.progress).isEqualTo(42)
    }

    @Test
    fun byteLevelChurn_collapsesToEqualLists() {
        // createdAt is construction-time by design; hold it fixed so the
        // test isolates the volatile progress counters.
        val first = listOf(download(downloadedBytes = 1_000L, updatedAt = 1L).copy(createdAt = 0L))
            .map { it.withoutVolatileProgress() }
        val second = listOf(download(downloadedBytes = 1_001L, updatedAt = 2L).copy(createdAt = 0L))
            .map { it.withoutVolatileProgress() }
        assertThat(first).isEqualTo(second)
    }

    @Test
    fun visibleChanges_stillEmit() {
        val before = listOf(download(progress = 42)).map { it.withoutVolatileProgress() }
        val after = listOf(download(progress = 43)).map { it.withoutVolatileProgress() }
        assertThat(before).isNotEqualTo(after)
    }
}
