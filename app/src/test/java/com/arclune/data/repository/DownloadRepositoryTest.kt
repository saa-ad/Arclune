package com.arclune.data.repository

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.download.AuthorizedDownloadSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DownloadRepositoryTest {

    private lateinit var db: ArcluneDatabase
    private lateinit var repository: DownloadRepositoryImpl
    private lateinit var mockWorkManager: WorkManager
    private lateinit var mockAuthorizedSource: AuthorizedDownloadSource
    private lateinit var context: Context

    private val demoItem = DiscoveryItem(
        provider = "Demo",
        providerItemId = "demo_1",
        title = "Demo Download",
        artist = "Artist",
        album = "Album",
        artworkUrl = null,
        durationMs = 1000L,
        previewUrl = "https://example.com/file.mp3"
    )

    private val itunesItem = DiscoveryItem(
        provider = "iTunes",
        providerItemId = "123",
        title = "Song",
        artist = "Artist",
        album = "Album",
        artworkUrl = null,
        durationMs = 200000L,
        previewUrl = "https://example.com/preview.m4a"
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        mockWorkManager = Mockito.mock(WorkManager::class.java)
        mockAuthorizedSource = Mockito.mock(AuthorizedDownloadSource::class.java)

        // Use real file dir for test (context.filesDir)
        repository = DownloadRepositoryImpl(
            downloadDao = db.downloadDao(),
            authorizedDownloadSource = mockAuthorizedSource,
            context = context,
            workManager = mockWorkManager,
            ioDispatcher = kotlinx.coroutines.Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        db.close()
        // Clean up files
        File(context.filesDir, "downloads").deleteRecursively()
    }

    @Test
    fun enqueue_downloadable_createsRecordAndEnqueuesWork() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3", 1000L)
        )

        val id = repository.enqueue(demoItem)
        assertThat(id).isGreaterThan(0L)
        val downloads = repository.observeDownloads().first()
        assertThat(downloads).hasSize(1)
        assertThat(downloads.first().status).isEqualTo(DownloadStatus.QUEUED)
        Mockito.verify(mockWorkManager).enqueueUniqueWork(Mockito.eq("download_$id"), org.mockito.kotlin.any<androidx.work.ExistingWorkPolicy>(), org.mockito.kotlin.any<androidx.work.OneTimeWorkRequest>())
    }

    @Test
    fun enqueue_notDownloadable_throws() = runTest {
        whenever(mockAuthorizedSource.getCapability(itunesItem)).thenReturn(DownloadCapability.NotDownloadable)

        var threw = false
        try {
            repository.enqueue(itunesItem)
        } catch (e: IllegalArgumentException) {
            threw = true
        }
        assertThat(threw).isTrue()
        assertThat(repository.observeDownloads().first()).isEmpty()
    }

    @Test
    fun enqueue_duplicatePrevention() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )

        val id1 = repository.enqueue(demoItem)
        val id2 = repository.enqueue(demoItem)
        assertThat(id1).isEqualTo(id2)
        assertThat(repository.observeDownloads().first()).hasSize(1)
    }

    @Test
    fun enqueue_duplicateFailedRetry() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )
        val id = repository.enqueue(demoItem)
        // Simulate failed
        db.downloadDao().updateStatus(id, DownloadStatus.FAILED.name, System.currentTimeMillis())
        val id2 = repository.enqueue(demoItem)
        assertThat(id2).isEqualTo(id)
        val d = repository.observeDownload(id).first()
        assertThat(d?.status).isEqualTo(DownloadStatus.QUEUED)
    }

    @Test
    fun cancel_marksCancelledAndCancelsWork() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )
        val id = repository.enqueue(demoItem)
        repository.cancel(id)
        Mockito.verify(mockWorkManager).cancelUniqueWork("download_$id")
        val d = repository.observeDownload(id).first()
        assertThat(d?.status).isEqualTo(DownloadStatus.CANCELLED)
    }

    @Test
    fun retry_failedRequeues() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )
        val id = repository.enqueue(demoItem)
        db.downloadDao().updateFailed(id, DownloadStatus.FAILED.name, "error", System.currentTimeMillis())
        repository.retry(id)
        val d = repository.observeDownload(id).first()
        assertThat(d?.status).isEqualTo(DownloadStatus.QUEUED)
        Mockito.verify(mockWorkManager, Mockito.times(2)).enqueueUniqueWork(Mockito.eq("download_$id"), org.mockito.kotlin.any<androidx.work.ExistingWorkPolicy>(), org.mockito.kotlin.any<androidx.work.OneTimeWorkRequest>())
    }

    @Test
    fun remove_deletesRecordAndFile() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )
        val id = repository.enqueue(demoItem)
        val entity = db.downloadDao().getById(id)!!
        // Create dummy file
        File(entity.destinationPath!!).parentFile?.mkdirs()
        File(entity.destinationPath!!).writeText("dummy")
        File(entity.destinationPath!! + ".tmp").writeText("partial")

        repository.remove(id)
        assertThat(db.downloadDao().getById(id)).isNull()
        assertThat(File(entity.destinationPath!!).exists()).isFalse()
        assertThat(File(entity.destinationPath!! + ".tmp").exists()).isFalse()
    }

    @Test
    fun observeDownloads_filtersMissingFileForCompleted() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )
        val id = repository.enqueue(demoItem)
        // Simulate completed but file missing
        val path = db.downloadDao().getById(id)!!.destinationPath!!
        db.downloadDao().updateCompleted(id, DownloadStatus.COMPLETED.name, path, 1000L, System.currentTimeMillis())
        // Delete file to simulate missing
        File(path).delete()
        val d = repository.observeDownload(id).first()
        assertThat(d?.status).isEqualTo(DownloadStatus.FAILED)
        assertThat(d?.errorMessage).isEqualTo("File missing")
    }

    @Test
    fun observeDownloads_filtersDirectoryForCompleted() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )
        val id = repository.enqueue(demoItem)
        val path = db.downloadDao().getById(id)!!.destinationPath!!
        File(path).mkdirs()
        db.downloadDao().updateCompleted(
            id,
            DownloadStatus.COMPLETED.name,
            path,
            1000L,
            System.currentTimeMillis()
        )

        val download = repository.observeDownload(id).first()

        assertThat(download?.status).isEqualTo(DownloadStatus.FAILED)
        assertThat(download?.errorMessage).isEqualTo("File missing")
    }

    @Test
    fun getDownloadCapability_delegates() = runTest {
        whenever(mockAuthorizedSource.getCapability(demoItem)).thenReturn(
            DownloadCapability.Downloadable("https://example.com/file.mp3", "demo.mp3")
        )
        val cap = repository.getDownloadCapability(demoItem)
        assertThat(cap).isInstanceOf(DownloadCapability.Downloadable::class.java)
    }
}
