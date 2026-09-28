package com.arclune.data.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.util.FileUtils
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DownloadPersistenceAndReconciliationTest {

    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private lateinit var reconciler: DownloadReconciler
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        reconciler = DownloadReconciler(
            context = context,
            downloadDao = db.downloadDao(),
            ioDispatcher = Dispatchers.IO
        )

        downloadedMediaDataSource = DownloadedMediaDataSource(
            downloadDao = db.downloadDao(),
            ioDispatcher = Dispatchers.IO
        )
    }

    @After
    fun tearDown() {
        db.close()
        File(context.filesDir, "downloads").deleteRecursively()
        File(context.filesDir, "covers").deleteRecursively()
    }

    // A & F: Download Persistence & Process Restart
    @Test
    fun downloadPersistence_survivesAndResolvesPlayableSong() = runTest {
        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
        val audioFile = File(downloadsDir, "persisted_track.m4a").apply {
            writeBytes("audio_content_bytes".toByteArray())
        }
        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
        val coverFile = File(coversDir, "track_123.jpg").apply {
            writeBytes("cover_content_bytes".toByteArray())
        }

        val entity = DownloadEntity(
            id = 100L,
            provider = "jiosaavn",
            providerItemId = "track_123",
            title = "Persisted Title",
            artist = "Persisted Artist",
            album = "Persisted Album",
            durationMs = 180_000L,
            destinationPath = audioFile.absolutePath,
            localAudioUri = "file://${audioFile.absolutePath}",
            localArtworkUri = "file://${coverFile.absolutePath}",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name,
            progress = 100,
            downloadedBytes = audioFile.length(),
            totalBytes = audioFile.length()
        )
        db.downloadDao().upsert(entity)

        // Query via DownloadedMediaDataSource (representing the Library/Downloads pipeline)
        val songs = downloadedMediaDataSource.getDownloadedSongs()
        assertThat(songs).hasSize(1)
        val song = songs.first()
        assertThat(song.title).isEqualTo("Persisted Title")
        assertThat(song.artist).isEqualTo("Persisted Artist")
        assertThat(song.album).isEqualTo("Persisted Album")
        assertThat(song.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
        assertThat(song.uri.toString()).isEqualTo("file://${audioFile.absolutePath}")
        assertThat(song.artworkUri.toString()).isEqualTo("file://${coverFile.absolutePath}")
        assertThat(song.isDownloaded).isTrue()
    }

    // B: Canonical URI Persistence for both raw path and file:/// URI
    @Test
    fun canonicalUriResolution_resolvesBothRawPathAndFileScheme() {
        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
        val testFile = File(downloadsDir, "test_uri.mp3").apply { writeText("audio") }

        val fromRawPath = FileUtils.resolveToFile(testFile.absolutePath)
        val fromFileUri = FileUtils.resolveToFile("file://${testFile.absolutePath}")

        assertThat(fromRawPath).isNotNull()
        assertThat(fromRawPath?.exists()).isTrue()
        assertThat(fromFileUri).isNotNull()
        assertThat(fromFileUri?.exists()).isTrue()
        assertThat(fromRawPath?.absolutePath).isEqualTo(fromFileUri?.absolutePath)
    }

    // C: Startup Reconciliation preserves valid rows
    @Test
    fun startupReconciliation_withValidExistingFile_preservesCompletedRow() = runTest {
        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
        val audioFile = File(downloadsDir, "reconcile_valid.m4a").apply {
            writeBytes("valid audio".toByteArray())
        }

        val entity = DownloadEntity(
            id = 1L,
            provider = "jamendo",
            providerItemId = "jam_1",
            title = "Jam Track",
            artist = "Jam Artist",
            destinationPath = audioFile.absolutePath,
            localAudioUri = "file://${audioFile.absolutePath}",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name
        )
        db.downloadDao().upsert(entity)

        val reconciled = reconciler.reconcile()
        assertThat(reconciled).isEqualTo(1)

        val record = db.downloadDao().getById(1L)
        assertThat(record).isNotNull()
        assertThat(record?.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(record?.isDownloaded).isTrue()
        assertThat(record?.errorMessage).isNull()
    }

    // D: Malformed URI Handling: unresolvable URI must NOT cause destructive deletion
    @Test
    fun startupReconciliation_malformedUri_doesNotDeleteRecord() = runTest {
        val entity = DownloadEntity(
            id = 2L,
            provider = "jiosaavn",
            providerItemId = "malformed_item",
            title = "Malformed Item",
            artist = "Artist",
            destinationPath = null,
            localAudioUri = "invalid://unresolvable/location",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name
        )
        db.downloadDao().upsert(entity)

        val reconciled = reconciler.reconcile()
        assertThat(reconciled).isEqualTo(0)

        // Must NOT delete the row!
        val record = db.downloadDao().getById(2L)
        assertThat(record).isNotNull()
        assertThat(record?.title).isEqualTo("Malformed Item")
    }

    // E: Missing File: marks stale without deleting row from Room
    @Test
    fun startupReconciliation_missingFile_marksStaleWithoutDeletingRow() = runTest {
        val nonExistentPath = File(context.filesDir, "downloads/non_existent.mp3").absolutePath

        val entity = DownloadEntity(
            id = 3L,
            provider = "jiosaavn",
            providerItemId = "missing_track",
            title = "Missing Track",
            artist = "Artist",
            destinationPath = nonExistentPath,
            localAudioUri = "file://$nonExistentPath",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name
        )
        db.downloadDao().upsert(entity)

        reconciler.reconcile()

        // Row MUST still exist in database
        val record = db.downloadDao().getById(3L)
        assertThat(record).isNotNull()
        assertThat(record?.isDownloaded).isFalse()
        assertThat(record?.errorMessage).isEqualTo("File missing")

        // Should not be emitted in playable library
        val songs = downloadedMediaDataSource.getDownloadedSongs()
        assertThat(songs.none { it.title == "Missing Track" }).isTrue()
    }

    // G: Reactive UI: Room Flow emits when new download is upserted
    @Test
    fun reactiveFlow_emitsUpdatedSong_whenDownloadCompleted() = runTest {
        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
        val audioFile = File(downloadsDir, "reactive_song.mp3").apply {
            writeBytes("song bytes".toByteArray())
        }

        // Before download: empty
        val initialSongs = downloadedMediaDataSource.observeDownloadedSongs().first()
        assertThat(initialSongs).isEmpty()

        // Simulate worker completion
        val entity = DownloadEntity(
            id = 50L,
            provider = "jamendo",
            providerItemId = "react_50",
            title = "Reactive Song",
            artist = "Reactive Artist",
            destinationPath = audioFile.absolutePath,
            localAudioUri = "file://${audioFile.absolutePath}",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name
        )
        db.downloadDao().upsert(entity)

        // Reactive stream must immediately reflect the change
        val updatedSongs = downloadedMediaDataSource.observeDownloadedSongs().first()
        assertThat(updatedSongs).hasSize(1)
        assertThat(updatedSongs.first().title).isEqualTo("Reactive Song")
    }

    // H: Idempotency: multiple upserts keep exactly one record
    @Test
    fun upsert_isIdempotent_keepsSingleRecord() = runTest {
        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
        val audioFile = File(downloadsDir, "idempotent.mp3").apply { writeBytes("a".toByteArray()) }

        val entity1 = DownloadEntity(
            id = 77L,
            provider = "jamendo",
            providerItemId = "idem_1",
            title = "Idempotent Song",
            artist = "Artist",
            destinationPath = audioFile.absolutePath,
            localAudioUri = "file://${audioFile.absolutePath}",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name
        )
        db.downloadDao().upsert(entity1)

        val entity2 = entity1.copy(updatedAt = System.currentTimeMillis() + 1000)
        db.downloadDao().upsert(entity2)

        assertThat(db.downloadDao().count()).isEqualTo(1)
    }
}
