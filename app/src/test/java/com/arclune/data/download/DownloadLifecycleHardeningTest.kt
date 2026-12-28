package com.arclune.data.download

import android.content.Context
import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.repository.DownloadRepositoryImpl
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Phase 1.3 (Downloads & local data hardening) regression tests.
 *
 * Each test pins a release-relevant integrity invariant:
 *  - a download row deleted mid-flight is never resurrected as COMPLETED,
 *    and the orphan files the run produced are cleaned up;
 *  - zero-byte files are never treated as usable downloads;
 *  - concurrent enqueues for the same track converge on one id;
 *  - retry restarts counters instead of inheriting stale progress;
 *  - startup reconciliation preserves rows while marking missing files.
 */
@RunWith(RobolectricTestRunner::class)
class DownloadLifecycleHardeningTest {

    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private val ioDispatcher = UnconfinedTestDispatcher()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
        File(context.filesDir, "downloads").deleteRecursively()
        File(context.filesDir, "covers").deleteRecursively()
    }

    private fun completedEntity(
        providerItemId: String,
        destFile: File,
        status: String = DownloadStatus.COMPLETED.name
    ) = DownloadEntity(
        provider = "jamendo",
        providerItemId = providerItemId,
        title = "Title $providerItemId",
        artist = "Artist",
        sourceUrl = "https://example.invalid/audio.mp3",
        destinationPath = destFile.absolutePath,
        localAudioUri = "file://${destFile.absolutePath}",
        isDownloaded = status == DownloadStatus.COMPLETED.name,
        status = status,
        progress = if (status == DownloadStatus.COMPLETED.name) 100 else 0
    )

    // ── Worker: delete-vs-complete race ──────────────────────────────────────

    /** Delegates everything except a scripted mid-flight row deletion. */
    private class DeleteMidFlightDao(private val real: DownloadDao) : DownloadDao by real {
        var getByIdCalls = 0
        var upsertCalls = 0

        override suspend fun getById(id: Long) =
            if (++getByIdCalls >= 3) null else real.getById(id)

        override suspend fun upsert(entity: DownloadEntity): Long {
            upsertCalls++
            return real.upsert(entity)
        }
    }

    @Test
    fun worker_whenRowDeletedMidFlight_neverResurrectsCompleted() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            val audio = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0) +
                "audio-bytes".toByteArray()
            server.enqueue(
                MockResponse().setBody(okio.Buffer().write(audio)).setResponseCode(200)
                    .addHeader("Content-Length", audio.size.toString())
            )
            val dest = File(context.filesDir, "downloads/race/track.mp3")
            dest.parentFile?.mkdirs()
            val id = db.downloadDao().insert(
                DownloadEntity(
                    provider = "jamendo",
                    providerItemId = "race_1",
                    title = "Race",
                    artist = "Artist",
                    sourceUrl = server.url("/track.mp3").toString(),
                    destinationPath = dest.absolutePath,
                    status = DownloadStatus.QUEUED.name
                )
            )
            val wrapper = DeleteMidFlightDao(db.downloadDao())
            val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
                .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
                .setWorkerFactory(object : androidx.work.WorkerFactory() {
                    override fun createWorker(
                        appContext: Context,
                        workerClassName: String,
                        workerParameters: androidx.work.WorkerParameters
                    ): ListenableWorker? = DownloadWorker(
                        appContext,
                        workerParameters,
                        wrapper,
                        OkHttpClient.Builder().build()
                    )
                })
                .build()

            val result = worker.doWork()

            assertThat(result).isEqualTo(ListenableWorker.Result.success())
            // The completion upsert was skipped: no resurrected COMPLETED row.
            assertThat(wrapper.upsertCalls).isEqualTo(0)
            assertThat(db.downloadDao().getById(id)?.status)
                .isNotEqualTo(DownloadStatus.COMPLETED.name)
            // Orphan files from the run were cleaned up.
            assertThat(dest.exists()).isFalse()
            assertThat(File("${dest.absolutePath}.tmp").exists()).isFalse()
            assertThat(dest.parentFile?.listFiles()?.toList().orEmpty()).isEmpty()
        } finally {
            server.shutdown()
        }
    }

    // ── Zero-byte files are never usable ─────────────────────────────────────

    @Test
    fun downloadedSongs_excludesZeroByteFiles() = runTest {
        val empty = File(context.filesDir, "downloads/zb/empty.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(0))
        }
        val valid = File(context.filesDir, "downloads/zb/valid.mp3").apply {
            parentFile?.mkdirs()
            writeBytes("audio".toByteArray())
        }
        db.downloadDao().insert(completedEntity("zb_empty", empty))
        db.downloadDao().insert(completedEntity("zb_valid", valid))

        val source = DownloadedMediaDataSource(db.downloadDao(), ioDispatcher)

        val songs = source.getDownloadedSongs()
        assertThat(songs.map { it.id.value }).containsExactly("download_2")
    }

    @Test
    fun observeDownloads_mapsZeroByteCompletedToFailed() = runTest {
        val empty = File(context.filesDir, "downloads/zb2/empty.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(0))
        }
        db.downloadDao().insert(completedEntity("zb2_empty", empty))
        val repo = DownloadRepositoryImpl(
            db.downloadDao(),
            Mockito.mock(AuthorizedDownloadSource::class.java),
            context,
            Mockito.mock(WorkManager::class.java),
            ioDispatcher
        )

        val downloads = repo.observeDownloads().first()

        assertThat(downloads).hasSize(1)
        assertThat(downloads.first().status).isEqualTo(DownloadStatus.FAILED)
    }

    // ── Enqueue duplicate race ───────────────────────────────────────────────

    @Test
    fun enqueue_concurrentDuplicate_convergesOnSingleId() = runTest {
        val dao = Mockito.mock(DownloadDao::class.java)
        val winner = DownloadEntity(
            provider = "jamendo",
            providerItemId = "dupe_1",
            title = "Dupe",
            artist = "Artist",
            status = DownloadStatus.QUEUED.name
        ).copy(id = 77L)
        whenever(dao.findByProviderItem(any(), any())).thenReturn(null, winner)
        whenever(dao.insert(any())).thenThrow(SQLiteConstraintException("UNIQUE constraint failed"))
        val source = object : AuthorizedDownloadSource {
            override suspend fun getCapability(item: DiscoveryItem): DownloadCapability =
                DownloadCapability.Downloadable(
                    sourceUrl = "https://example.invalid/dupe.mp3",
                    fileName = "dupe.mp3"
                )
        }
        val repo = DownloadRepositoryImpl(
            dao,
            source,
            context,
            Mockito.mock(WorkManager::class.java),
            ioDispatcher
        )
        val item = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "dupe_1",
            title = "Dupe",
            artist = "Artist"
        )

        val id = repo.enqueue(item)

        assertThat(id).isEqualTo(77L)
    }

    // ── Retry restarts counters ──────────────────────────────────────────────

    @Test
    fun retry_resetsProgressAndBytes() = runTest {
        val dao = Mockito.mock(DownloadDao::class.java)
        val failed = DownloadEntity(
            provider = "jamendo",
            providerItemId = "retry_1",
            title = "Retry",
            artist = "Artist",
            status = DownloadStatus.FAILED.name,
            progress = 80,
            downloadedBytes = 8000L,
            totalBytes = 10000L,
            errorMessage = "boom"
        ).copy(id = 9L)
        whenever(dao.getById(9L)).thenReturn(failed)
        val workManager = Mockito.mock(WorkManager::class.java)
        val repo = DownloadRepositoryImpl(
            dao,
            Mockito.mock(AuthorizedDownloadSource::class.java),
            context,
            workManager,
            ioDispatcher
        )

        repo.retry(9L)

        val idCaptor = argumentCaptor<Long>()
        val statusCaptor = argumentCaptor<String>()
        val progressCaptor = argumentCaptor<Int>()
        val bytesCaptor = argumentCaptor<Long>()
        verify(dao).updateProgress(
            idCaptor.capture(),
            statusCaptor.capture(),
            progressCaptor.capture(),
            bytesCaptor.capture(),
            any(),
            any()
        )
        assertThat(idCaptor.firstValue).isEqualTo(9L)
        assertThat(statusCaptor.firstValue).isEqualTo(DownloadStatus.QUEUED.name)
        assertThat(progressCaptor.firstValue).isEqualTo(0)
        assertThat(bytesCaptor.firstValue).isEqualTo(0L)
        verify(workManager).enqueueUniqueWork(
            any(), any(), any<OneTimeWorkRequest>()
        )
    }

    // ── Reconciler preserves rows, marks missing ─────────────────────────────

    @Test
    fun reconciler_missingFile_preservesRowAsRecoverable() = runTest {
        val ghost = File(context.filesDir, "downloads/ghost/gone.mp3")
        db.downloadDao().insert(completedEntity("ghost_1", ghost))
        val reconciler = DownloadReconciler(context, db.downloadDao(), ioDispatcher)

        reconciler.reconcile()

        val row = db.downloadDao().findByProviderItem("jamendo", "ghost_1")
        assertThat(row).isNotNull()
        assertThat(row!!.isDownloaded).isFalse()
        assertThat(row.errorMessage).isNotNull()
    }

    @Test
    fun reconciler_zeroByteFile_treatedAsMissing() = runTest {
        val empty = File(context.filesDir, "downloads/zb3/empty.mp3").apply {
            parentFile?.mkdirs()
            writeBytes(ByteArray(0))
        }
        db.downloadDao().insert(completedEntity("zb3_empty", empty))
        val reconciler = DownloadReconciler(context, db.downloadDao(), ioDispatcher)

        reconciler.reconcile()

        val row = db.downloadDao().findByProviderItem("jamendo", "zb3_empty")
        assertThat(row).isNotNull()
        assertThat(row!!.isDownloaded).isFalse()
    }
}
