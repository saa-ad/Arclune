package com.arclune.data.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.domain.model.DownloadStatus
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.concurrent.Executors

@RunWith(RobolectricTestRunner::class)
class DownloadWorkerTest {

    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer()
        server.start()
        okHttpClient = OkHttpClient.Builder().build()
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
        File(context.filesDir, "downloads").deleteRecursively()
        File(context.filesDir, "covers").deleteRecursively()
    }

    private suspend fun createDownload(url: String, fileName: String = "test.mp3"): Long {
        val dest = File(context.filesDir, "downloads/$fileName").absolutePath
        File(context.filesDir, "downloads").mkdirs()
        val entity = DownloadEntity(
            provider = "Demo",
            providerItemId = "demo_${System.currentTimeMillis()}",
            title = "Test",
            artist = "Artist",
            album = null,
            sourceUrl = url,
            destinationPath = dest,
            status = DownloadStatus.QUEUED.name,
            progress = 0,
            totalBytes = null,
            downloadedBytes = 0L
        )
        return db.downloadDao().insert(entity)
    }

    private fun validMp3Bytes(payload: String = "hello world"): ByteArray =
        byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0) + payload.toByteArray()

    @Test
    fun successfulDownload_writesFileAndMarksCompleted() = runTest {
        val content = validMp3Bytes("hello world")
        server.enqueue(MockResponse().setBody(okio.Buffer().write(content)).setResponseCode(200).addHeader("Content-Length", content.size.toString()))

        val url = server.url("/file.mp3").toString()
        val id = createDownload(url)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context).setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        val entity = db.downloadDao().getById(id)
        assertThat(entity?.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(entity?.progress).isEqualTo(100)
        assertThat(entity?.isDownloaded).isTrue()
        val file = File(entity?.destinationPath!!)
        assertThat(file.exists()).isTrue()
        assertThat(file.readBytes()).isEqualTo(content)
        assertThat(entity.localAudioUri).isEqualTo("file://${file.absolutePath}")
    }

    @Test
    fun successfulDownload_withArtworkUrl_downloadsCoverAndSetsLocalArtworkUri() = runTest {
        val audioBytes = validMp3Bytes("audio data")
        val coverBytes = "fake image bytes".toByteArray()

        server.enqueue(MockResponse().setBody(okio.Buffer().write(audioBytes)).setResponseCode(200))
        server.enqueue(MockResponse().setBody(String(coverBytes)).setResponseCode(200))

        val audioUrl = server.url("/audio.mp3").toString()
        val coverUrl = server.url("/cover.jpg").toString()

        val dest = File(context.filesDir, "downloads/test_art.mp3").absolutePath
        File(context.filesDir, "downloads").mkdirs()
        val entity = DownloadEntity(
            provider = "jiosaavn",
            providerItemId = "art_test_id",
            title = "Art Track",
            artist = "Art Artist",
            album = "Art Album",
            durationMs = 120_000L,
            sourceUrl = audioUrl,
            destinationPath = dest,
            status = DownloadStatus.QUEUED.name,
            progress = 0,
            totalBytes = null,
            downloadedBytes = 0L,
            artworkUrl = coverUrl
        )
        val id = db.downloadDao().insert(entity)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())

        val updated = db.downloadDao().getById(id)
        assertThat(updated?.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(updated?.isDownloaded).isTrue()
        assertThat(updated?.durationMs).isEqualTo(120_000L)
        assertThat(updated?.localAudioUri).isEqualTo("file://$dest")

        val expectedCover = File(context.filesDir, "covers/${DownloadIntegrity.namespacedCoverFileName("jiosaavn", "art_test_id")}")
        assertThat(expectedCover.exists()).isTrue()
        assertThat(expectedCover.readBytes()).isEqualTo(coverBytes)
        assertThat(updated?.localArtworkUri).isEqualTo("file://${expectedCover.absolutePath}")
    }

    @Test
    fun progress_updatesDbThrottled() = runTest {
        val content = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0) +
            ByteArray(1024 * 10) { 'a'.code.toByte() } // 10KB MP3 with ID3 header
        server.enqueue(MockResponse().setBody(okio.Buffer().write(content)).setResponseCode(200).addHeader("Content-Length", content.size.toString()))
        val url = server.url("/file2.mp3").toString()
        val id = createDownload(url)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context).setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        val entity = db.downloadDao().getById(id)
        assertThat(entity?.progress).isEqualTo(100)
        assertThat(entity?.downloadedBytes).isEqualTo(content.size.toLong())
    }

    @Test
    fun httpFailure_marksFailedAndCleansPartial() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))

        val url = server.url("/missing.mp3").toString()
        val id = createDownload(url)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context).setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        val entity = db.downloadDao().getById(id)
        assertThat(entity?.status).isEqualTo(DownloadStatus.FAILED.name)
        // Partial file should be deleted
        val tmp = File(entity?.destinationPath + ".tmp")
        assertThat(tmp.exists()).isFalse()
    }

    @Test
    fun missingSourceUrl_fails() = runTest {
        val dest = File(context.filesDir, "downloads/missing.mp3").absolutePath
        File(context.filesDir, "downloads").mkdirs()
        val entity = DownloadEntity(
            provider = "Demo",
            providerItemId = "demo_missing",
            title = "Test",
            artist = "Artist",
            sourceUrl = null,
            destinationPath = dest,
            status = DownloadStatus.QUEUED.name
        )
        val id = db.downloadDao().insert(entity)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context).setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        val e = db.downloadDao().getById(id)
        assertThat(e?.status).isEqualTo(DownloadStatus.FAILED.name)
    }

    @Test
    fun completionOnlyAfterSuccessfulWrite() = runTest {
        // Enqueue a download that will fail due to IOException (server shutdown)
        server.shutdown()
        val url = "http://127.0.0.1:9/file.mp3" // unreachable
        val id = createDownload(url)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context).setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setRunAttemptCount(DownloadWorker.MAX_WORKER_RETRIES)
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), OkHttpClient())
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        val e = db.downloadDao().getById(id)
        assertThat(e?.status).isNotEqualTo(DownloadStatus.COMPLETED.name)
        // File should not exist as completed
        e?.destinationPath?.let { assertThat(File(it).exists()).isFalse() }
    }

    @Test
    fun failedFinalRename_doesNotMarkDownloadCompleted() = runTest {
        val content = validMp3Bytes("rename failure")
        server.enqueue(MockResponse().setBody(okio.Buffer().write(content)).setResponseCode(200))

        val url = server.url("/rename-failure.mp3").toString()
        val destination = File(context.filesDir, "downloads/rename-failure.mp3")
        destination.mkdirs()
        File(destination, "existing-child").writeText("keep")
        val entity = DownloadEntity(
            provider = "Demo",
            providerItemId = "rename_failure",
            title = "Rename Failure",
            artist = "Artist",
            sourceUrl = url,
            destinationPath = destination.absolutePath,
            status = DownloadStatus.QUEUED.name,
            progress = 0,
            totalBytes = null,
            downloadedBytes = 0L
        )
        val id = db.downloadDao().insert(entity)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: androidx.work.WorkerParameters
                ): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        assertThat(db.downloadDao().getById(id)?.status).isEqualTo(DownloadStatus.FAILED.name)
        assertThat(File(destination.absolutePath + ".tmp").exists()).isFalse()
        assertThat(File(destination, "existing-child").exists()).isTrue()
    }

    @Test
    fun artworkFailure_doesNotPreventSuccessfulAudioDownload() = runTest {
        val audioBytes = validMp3Bytes("pure audio data")
        server.enqueue(MockResponse().setBody(okio.Buffer().write(audioBytes)).setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(500)) // Artwork fails with HTTP 500

        val audioUrl = server.url("/audio_only.mp3").toString()
        val coverUrl = server.url("/failing_cover.jpg").toString()

        val dest = File(context.filesDir, "downloads/audio_only.mp3").absolutePath
        File(context.filesDir, "downloads").mkdirs()
        val entity = DownloadEntity(
            provider = "jiosaavn",
            providerItemId = "audio_only_id",
            title = "Audio Only Track",
            artist = "Audio Artist",
            album = "Audio Album",
            durationMs = 90_000L,
            sourceUrl = audioUrl,
            destinationPath = dest,
            status = DownloadStatus.QUEUED.name,
            progress = 0,
            totalBytes = null,
            downloadedBytes = 0L,
            artworkUrl = coverUrl
        )
        val id = db.downloadDao().insert(entity)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        // Audio download must succeed despite artwork failure
        assertThat(result).isEqualTo(ListenableWorker.Result.success())

        val updated = db.downloadDao().getById(id)
        assertThat(updated?.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(updated?.isDownloaded).isTrue()
        assertThat(updated?.localAudioUri).isEqualTo("file://$dest")
        assertThat(updated?.localArtworkUri).isNull()
        assertThat(File(dest).exists()).isTrue()
    }

    @Test
    fun repeatedExecution_isIdempotent_doesNotDuplicateRecords() = runTest {
        val audioBytes = validMp3Bytes("idempotent audio")
        server.enqueue(MockResponse().setBody(okio.Buffer().write(audioBytes)).setResponseCode(200))
        server.enqueue(MockResponse().setBody(okio.Buffer().write(audioBytes)).setResponseCode(200))

        val audioUrl = server.url("/idempotent.mp3").toString()
        val dest = File(context.filesDir, "downloads/idempotent.mp3").absolutePath
        File(context.filesDir, "downloads").mkdirs()
        val entity = DownloadEntity(
            provider = "jiosaavn",
            providerItemId = "idempotent_id",
            title = "Idempotent Track",
            artist = "Artist",
            sourceUrl = audioUrl,
            destinationPath = dest,
            status = DownloadStatus.QUEUED.name
        )
        val id = db.downloadDao().insert(entity)

        fun createWorker() = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, workerParameters: androidx.work.WorkerParameters): ListenableWorker? {
                    return DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result1 = createWorker().doWork()
        assertThat(result1).isEqualTo(ListenableWorker.Result.success())

        val result2 = createWorker().doWork()
        assertThat(result2).isEqualTo(ListenableWorker.Result.success())

        // Still only 1 record in downloads table
        assertThat(db.downloadDao().count()).isEqualTo(1)
        val completed = db.downloadDao().getById(id)
        assertThat(completed?.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(completed?.isDownloaded).isTrue()
        assertThat(completed?.localAudioUri).isEqualTo("file://$dest")
    }
}
