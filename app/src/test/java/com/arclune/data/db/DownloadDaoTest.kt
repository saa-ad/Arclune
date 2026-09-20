package com.arclune.data.db

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.domain.model.DownloadStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadDaoTest {

    private lateinit var db: ArcluneDatabase
    private lateinit var dao: DownloadDao

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()
        dao = db.downloadDao()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun entity(
        provider: String = "iTunes",
        providerItemId: String = "1",
        status: String = DownloadStatus.QUEUED.name,
        progress: Int = 0
    ) = DownloadEntity(
        provider = provider,
        providerItemId = providerItemId,
        title = "Title $providerItemId",
        artist = "Artist",
        album = "Album",
        sourceUrl = "https://example.com/file.mp3",
        destinationPath = "/tmp/$providerItemId.mp3",
        status = status,
        progress = progress,
        totalBytes = 1000L,
        downloadedBytes = 0L
    )

    @Test
    fun insertAndObserve() = runTest {
        dao.insert(entity(providerItemId = "1"))
        val list = dao.observeAll().first()
        assertThat(list).hasSize(1)
        assertThat(list.first().providerItemId).isEqualTo("1")
    }

    @Test
    fun uniqueProviderItemId_preventsDuplicate() = runTest {
        dao.insert(entity(providerItemId = "dup"))
        try {
            dao.insert(entity(providerItemId = "dup"))
            assertThat(false).isTrue() // should throw
        } catch (_: Exception) {
            // Expected due to UNIQUE constraint
            assertThat(dao.observeAll().first()).hasSize(1)
        }
    }

    @Test
    fun updateStatus() = runTest {
        val id = dao.insert(entity())
        dao.updateStatus(id, DownloadStatus.DOWNLOADING.name, System.currentTimeMillis())
        val e = dao.getById(id)
        assertThat(e?.status).isEqualTo(DownloadStatus.DOWNLOADING.name)
    }

    @Test
    fun updateProgress() = runTest {
        val id = dao.insert(entity())
        dao.updateProgress(id, DownloadStatus.DOWNLOADING.name, 50, 500L, 1000L, System.currentTimeMillis())
        val e = dao.getById(id)
        assertThat(e?.progress).isEqualTo(50)
        assertThat(e?.downloadedBytes).isEqualTo(500L)
        assertThat(e?.totalBytes).isEqualTo(1000L)
    }

    @Test
    fun delete() = runTest {
        val id = dao.insert(entity())
        dao.delete(id)
        assertThat(dao.getById(id)).isNull()
    }

    @Test
    fun ordering_byCreatedAtDesc() = runTest {
        dao.insert(entity(providerItemId = "1", status = DownloadStatus.QUEUED.name))
        Thread.sleep(5)
        dao.insert(entity(providerItemId = "2", status = DownloadStatus.QUEUED.name))
        val list = dao.observeAll().first()
        // Most recent first (createdAt DESC)
        assertThat(list.first().providerItemId).isEqualTo("2")
    }

    @Test
    fun findByProviderItem() = runTest {
        dao.insert(entity(provider = "Demo", providerItemId = "demo_1"))
        val found = dao.findByProviderItem("Demo", "demo_1")
        assertThat(found).isNotNull()
        assertThat(dao.findByProviderItem("Demo", "unknown")).isNull()
    }

    @Test
    fun getByStatuses() = runTest {
        dao.insert(entity(providerItemId = "1", status = DownloadStatus.QUEUED.name))
        dao.insert(entity(providerItemId = "2", status = DownloadStatus.COMPLETED.name))
        dao.insert(entity(providerItemId = "3", status = DownloadStatus.FAILED.name))
        val queued = dao.getByStatuses(listOf(DownloadStatus.QUEUED.name))
        assertThat(queued).hasSize(1)
        assertThat(queued.first().providerItemId).isEqualTo("1")
    }

    @Test
    fun updateFailed() = runTest {
        val id = dao.insert(entity())
        dao.updateFailed(id, DownloadStatus.FAILED.name, "Network error", System.currentTimeMillis())
        val e = dao.getById(id)
        assertThat(e?.status).isEqualTo(DownloadStatus.FAILED.name)
        assertThat(e?.errorMessage).isEqualTo("Network error")
    }

    @Test
    fun updateCompleted() = runTest {
        val id = dao.insert(entity())
        dao.updateCompleted(id, DownloadStatus.COMPLETED.name, "/path/file.mp3", 1000L, System.currentTimeMillis())
        val e = dao.getById(id)
        assertThat(e?.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(e?.destinationPath).isEqualTo("/path/file.mp3")
        assertThat(e?.progress).isEqualTo(100)
    }
}
