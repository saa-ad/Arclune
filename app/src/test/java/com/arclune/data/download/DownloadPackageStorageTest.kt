package com.arclune.data.download

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Data
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.data.lyrics.LrcParser
import com.arclune.data.lyrics.LyricsDataSource
import com.arclune.data.repository.DownloadRepositoryImpl
import com.arclune.data.repository.LyricsRepositoryImpl
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class DownloadPackageStorageTest {

    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient
    private lateinit var mockWorkManager: androidx.work.WorkManager
    private lateinit var mockAuthorizedSource: AuthorizedDownloadSource
    private lateinit var downloadRepository: DownloadRepositoryImpl
    private lateinit var reconciler: DownloadReconciler
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer()
        server.start()
        okHttpClient = OkHttpClient.Builder().build()
        mockWorkManager = Mockito.mock(androidx.work.WorkManager::class.java)
        mockAuthorizedSource = Mockito.mock(AuthorizedDownloadSource::class.java)

        downloadRepository = DownloadRepositoryImpl(
            downloadDao = db.downloadDao(),
            authorizedDownloadSource = mockAuthorizedSource,
            context = context,
            workManager = mockWorkManager,
            ioDispatcher = Dispatchers.Unconfined
        )

        reconciler = DownloadReconciler(
            context = context,
            downloadDao = db.downloadDao(),
            ioDispatcher = Dispatchers.Unconfined
        )

        downloadedMediaDataSource = DownloadedMediaDataSource(
            downloadDao = db.downloadDao(),
            ioDispatcher = Dispatchers.Unconfined
        )
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
        File(context.filesDir, "downloads").deleteRecursively()
        File(context.filesDir, "covers").deleteRecursively()
    }

    // ── A. Download Package Creation across Providers ─────────────────────────

    @Test
    fun enqueue_jioSaavnTrack_createsDedicatedSongDirectory() = runTest {
        val item = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_123",
            title = "Barsaat",
            artist = "Banjaare & Roni",
            album = "Barsaat - Single"
        )
        whenever(mockAuthorizedSource.getCapability(item)).thenReturn(
            DownloadCapability.Downloadable(
                sourceUrl = "https://example.com/audio.mp4",
                fileName = "Banjaare & Roni - Barsaat.mp4"
            )
        )

        val id = downloadRepository.enqueue(item)
        val entity = db.downloadDao().getById(id)!!

        val destinationFile = File(entity.destinationPath!!)
        assertThat(destinationFile.parentFile?.name).isEqualTo("Banjaare & Roni - Barsaat")
        assertThat(destinationFile.name).isEqualTo("Banjaare & Roni - Barsaat.mp4")
        assertThat(destinationFile.parentFile?.parentFile?.name).isEqualTo("downloads")
    }

    @Test
    fun enqueue_jamendoTrack_createsDedicatedSongDirectory() = runTest {
        val item = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "jam_456",
            title = "Acoustic Sun",
            artist = "Acoustic Band",
            album = "Summer"
        )
        whenever(mockAuthorizedSource.getCapability(item)).thenReturn(
            DownloadCapability.Downloadable(
                sourceUrl = "https://example.com/audio.mp3",
                fileName = "Acoustic Band - Acoustic Sun.mp3"
            )
        )

        val id = downloadRepository.enqueue(item)
        val entity = db.downloadDao().getById(id)!!

        val destinationFile = File(entity.destinationPath!!)
        assertThat(destinationFile.parentFile?.name).isEqualTo("Acoustic Band - Acoustic Sun")
        assertThat(destinationFile.name).isEqualTo("Acoustic Band - Acoustic Sun.mp3")
        assertThat(destinationFile.parentFile?.parentFile?.name).isEqualTo("downloads")
    }

    // ── B. Filename Handling: Unicode, Ampersands, Parentheses, Extensions ────

    @Test
    fun packageCreation_preservesDevanagariUnicodeAmpersandAndPunctuation() = runTest {
        val item = DiscoveryItem(
            provider = "custom",
            providerItemId = "unicode_1",
            title = "बरसात (Official) & Track",
            artist = "बंजारे & Roni!",
            album = "Album"
        )
        val rawFileName = "बंजारे & Roni! - बरसात (Official) & Track.m4a"
        whenever(mockAuthorizedSource.getCapability(item)).thenReturn(
            DownloadCapability.Downloadable(
                sourceUrl = "https://example.com/audio.m4a",
                fileName = rawFileName
            )
        )

        val id = downloadRepository.enqueue(item)
        val entity = db.downloadDao().getById(id)!!
        val destFile = File(entity.destinationPath!!)

        assertThat(destFile.name).contains("बंजारे & Roni!")
        assertThat(destFile.name).contains("बरसात (Official) & Track")
        assertThat(destFile.name).endsWith(".m4a")
        assertThat(destFile.parentFile?.name).contains("बंजारे & Roni!")
        assertThat(destFile.parentFile?.name).contains("बरसात (Official) & Track")
    }

    // ── C. Sidecar Handling: audio only, audio + LRC, audio + LRC + JSON ──────

    @Test
    fun downloadWorker_audioOnly_doesNotCreateFakeLrcOrJson() = runTest {
        val audioBytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0) +
            "audio data only".toByteArray()
        server.enqueue(MockResponse().setBody(okio.Buffer().write(audioBytes)).setResponseCode(200))

        val audioUrl = server.url("/stream.mp3").toString()
        val pkgDir = File(context.filesDir, "downloads/Artist - Song").apply { mkdirs() }
        val audioFile = File(pkgDir, "Artist - Song.mp3")

        val entity = DownloadEntity(
            provider = "jamendo",
            providerItemId = "song_audio_only",
            title = "Song",
            artist = "Artist",
            sourceUrl = audioUrl,
            destinationPath = audioFile.absolutePath,
            status = DownloadStatus.QUEUED.name
        )
        val id = db.downloadDao().insert(entity)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to id))
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, params: androidx.work.WorkerParameters): ListenableWorker {
                    return DownloadWorker(appContext, params, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())

        assertThat(audioFile.exists()).isTrue()
        assertThat(File(pkgDir, "Artist - Song.lrc").exists()).isFalse()
        assertThat(File(pkgDir, "Artist - Song.json").exists()).isFalse()
    }

    @Test
    fun downloadWorker_audioWithLrcAndJson_persistsSidecarsBesideAudio() = runTest {
        val audioBytes = byteArrayOf(0, 0, 0, 0x18) + "ftypM4A ".toByteArray() + "audio stream".toByteArray()
        val lrcContent = "[00:10.00]Line 1\n[00:20.00]Line 2"
        val jsonContent = "{\"title\":\"Song\",\"lines\":[]}"

        server.enqueue(MockResponse().setBody(okio.Buffer().write(audioBytes)).setResponseCode(200))
        val audioUrl = server.url("/stream.mp4").toString()

        val pkgDir = File(context.filesDir, "downloads/Artist - Full").apply { mkdirs() }
        val audioFile = File(pkgDir, "Artist - Full.mp4")

        val entity = DownloadEntity(
            provider = "jiosaavn",
            providerItemId = "song_full",
            title = "Full",
            artist = "Artist",
            sourceUrl = audioUrl,
            destinationPath = audioFile.absolutePath,
            status = DownloadStatus.QUEUED.name
        )
        val id = db.downloadDao().insert(entity)

        val inputData = workDataOf(
            DownloadWorker.KEY_DOWNLOAD_ID to id,
            DownloadWorker.KEY_LRC_CONTENT to lrcContent,
            DownloadWorker.KEY_JSON_CONTENT to jsonContent
        )

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(inputData)
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, params: androidx.work.WorkerParameters): ListenableWorker {
                    return DownloadWorker(appContext, params, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())

        assertThat(audioFile.exists()).isTrue()
        val lrcFile = File(pkgDir, "Artist - Full.lrc")
        val jsonFile = File(pkgDir, "Artist - Full.json")

        assertThat(lrcFile.exists()).isTrue()
        assertThat(lrcFile.readText()).isEqualTo(lrcContent)
        assertThat(jsonFile.exists()).isTrue()
        assertThat(jsonFile.readText()).isEqualTo(jsonContent)
    }

    // ── D. Lyrics Discovery & Isolation ───────────────────────────────────────

    @Test
    fun lyricsDiscovery_packageLocalLrcIsDiscovered_andIsolatedFromOtherSongs() = runTest {
        val mockContext = Mockito.mock(Context::class.java)
        val lyricsDataSource = LyricsDataSource(mockContext, Dispatchers.Unconfined)

        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }

        // Package A: Song 1
        val pkgA = File(downloadsDir, "Artist - Song A").apply { mkdirs() }
        val audioA = File(pkgA, "Artist - Song A.mp3").apply { writeBytes("audioA".toByteArray()) }
        val lrcA = File(pkgA, "Artist - Song A.lrc").apply { writeText("[00:05.00]Song A lyrics") }

        // Package B: Song B
        val pkgB = File(downloadsDir, "Artist - Song B").apply { mkdirs() }
        val audioB = File(pkgB, "Artist - Song B.mp3").apply { writeBytes("audioB".toByteArray()) }
        val lrcB = File(pkgB, "Artist - Song B.lrc").apply { writeText("[00:05.00]Song B lyrics") }

        val songA = Song(
            id = MediaId("download_1"),
            title = "Song A",
            artist = "Artist",
            album = "Album A",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.fromFile(audioA)
        )

        val songB = Song(
            id = MediaId("download_2"),
            title = "Song B",
            artist = "Artist",
            album = "Album B",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.fromFile(audioB)
        )

        val lyricsA = lyricsDataSource.readLrcContent(songA)
        val lyricsB = lyricsDataSource.readLrcContent(songB)

        assertThat(lyricsA).isEqualTo("[00:05.00]Song A lyrics")
        assertThat(lyricsB).isEqualTo("[00:05.00]Song B lyrics")
        assertThat(lyricsA).isNotEqualTo(lyricsB)
    }

    // ── E. Failure Behavior: missing/failed lyrics does NOT fail audio ────────

    @Test
    fun downloadWorker_failedLyricsDownload_doesNotFailAudioPersistence() = runTest {
        val audioBytes = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0) +
            "audio data".toByteArray()
        server.enqueue(MockResponse().setBody(okio.Buffer().write(audioBytes)).setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(500).setBody("Server error for lyrics"))

        val audioUrl = server.url("/audio.mp3").toString()
        val badLyricsUrl = server.url("/lyrics.lrc").toString()

        val pkgDir = File(context.filesDir, "downloads/Test - Resilient").apply { mkdirs() }
        val audioFile = File(pkgDir, "Test - Resilient.mp3")

        val entity = DownloadEntity(
            provider = "test",
            providerItemId = "resilient_1",
            title = "Resilient",
            artist = "Test",
            sourceUrl = audioUrl,
            destinationPath = audioFile.absolutePath,
            status = DownloadStatus.QUEUED.name
        )
        val id = db.downloadDao().insert(entity)

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_DOWNLOAD_ID to id,
                    DownloadWorker.KEY_LRC_URL to badLyricsUrl
                )
            )
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, params: androidx.work.WorkerParameters): ListenableWorker {
                    return DownloadWorker(appContext, params, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()
        // Audio download succeeds even though lyrics failed
        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(audioFile.exists()).isTrue()
        assertThat(File(pkgDir, "Test - Resilient.lrc").exists()).isFalse()
    }

    // ── F. Migration: Legacy Flat Download to Song Package Folder ─────────────

    @Test
    fun reconciler_migratesLegacyFlatDownloadToPackageFolder() = runTest {
        val downloadsDir = File(context.filesDir, "downloads").apply { mkdirs() }
        val legacyAudio = File(downloadsDir, "Legacy Track.mp4").apply { writeBytes("audio".toByteArray()) }
        val legacyLrc = File(downloadsDir, "Legacy Track.lrc").apply { writeText("[00:01.00]legacy") }

        val entity = DownloadEntity(
            id = 50L,
            provider = "jiosaavn",
            providerItemId = "legacy_pid",
            title = "Legacy Track",
            artist = "Legacy Artist",
            destinationPath = legacyAudio.absolutePath,
            localAudioUri = "file://${legacyAudio.absolutePath}",
            status = DownloadStatus.COMPLETED.name,
            isDownloaded = true
        )
        db.downloadDao().upsert(entity)

        // Run reconciliation
        val count = reconciler.reconcile()
        assertThat(count).isEqualTo(1)

        val updatedEntity = db.downloadDao().getById(50L)!!
        val packageDir = File(downloadsDir, "Legacy Track")
        val newAudioFile = File(packageDir, "Legacy Track.mp4")
        val newLrcFile = File(packageDir, "Legacy Track.lrc")

        assertThat(packageDir.exists()).isTrue()
        assertThat(newAudioFile.exists()).isTrue()
        assertThat(newLrcFile.exists()).isTrue()
        assertThat(updatedEntity.destinationPath).isEqualTo(newAudioFile.absolutePath)
        assertThat(updatedEntity.localAudioUri).isEqualTo("file://${newAudioFile.absolutePath}")
        assertThat(updatedEntity.isDownloaded).isTrue()

        // Library resolves it seamlessly
        val songs = downloadedMediaDataSource.getDownloadedSongs()
        assertThat(songs).hasSize(1)
        assertThat(songs.first().uri.toString()).isEqualTo("file://${newAudioFile.absolutePath}")
    }

    // ── G. End-to-End: JioSaavn Download with Bundled Canonical Lyrics ─────────

    @Test
    fun jiosaavnDownload_withBundledLyrics_persistsAudioAndLrcAndJsonInPackage() = runTest {
        val resolver = com.arclune.data.lyrics.BundledLyricsResolver(context)
        val streamUrl = server.url("/stream.mp4").toString()
        val mockProvider = Mockito.mock(com.arclune.domain.provider.MusicProvider::class.java)
        whenever(mockProvider.providerId).thenReturn("jiosaavn")
        whenever(mockProvider.providerName).thenReturn("JioSaavn")
        whenever(mockProvider.getTrack(org.mockito.kotlin.any())).thenReturn(
            com.arclune.core.common.Result.Success(
                com.arclune.domain.provider.ProviderTrack(
                    providerId = "jiosaavn",
                    providerTrackId = "b--Duq8D",
                    title = "Barsaat",
                    artist = "Banjaare & Roni",
                    durationMs = 185000L
                )
            )
        )
        whenever(mockProvider.getDownloadCapability(org.mockito.kotlin.any())).thenReturn(
            DownloadCapability.Downloadable(
                sourceUrl = streamUrl,
                fileName = "Banjaare & Roni - Barsaat.mp4"
            )
        )
        val providerSource = ProviderDownloadSource(
            providers = listOf(mockProvider),
            bundledLyricsResolver = resolver
        )
        val repo = DownloadRepositoryImpl(
            downloadDao = db.downloadDao(),
            authorizedDownloadSource = providerSource,
            context = context,
            workManager = mockWorkManager,
            ioDispatcher = Dispatchers.Unconfined
        )

        val mp4Audio = byteArrayOf(0, 0, 0, 0x18) + "ftypM4A ".toByteArray() + "audio-data-barsaat".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody(okio.Buffer().write(mp4Audio)))

        val barsaatItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "b--Duq8D",
            title = "Barsaat",
            artist = "Banjaare & Roni",
            album = "Barsaat",
            durationMs = 185000L,
            artworkUrl = server.url("/cover.jpg").toString(),
            previewUrl = server.url("/stream.mp4").toString(),
            extra = mapOf(
                "streamUri" to server.url("/stream.mp4").toString()
            )
        )

        // 1. Resolve capability via ProviderDownloadSource
        val capability = providerSource.getCapability(barsaatItem)
        assertThat(capability).isInstanceOf(DownloadCapability.Downloadable::class.java)
        val downloadable = capability as DownloadCapability.Downloadable
        assertThat(downloadable.lyricsLrcContent).isNotNull()
        assertThat(downloadable.lyricsJsonContent).isNotNull()

        // 2. Enqueue in repository
        val downloadId = repo.enqueue(barsaatItem)
        val entity = db.downloadDao().getById(downloadId)!!

        val pkgDir = File(context.filesDir, "downloads/Banjaare & Roni - Barsaat")
        val audioFile = File(pkgDir, "Banjaare & Roni - Barsaat.mp4")
        val lrcFile = File(pkgDir, "Banjaare & Roni - Barsaat.lrc")
        val jsonFile = File(pkgDir, "Banjaare & Roni - Barsaat.json")

        // 3. Execute DownloadWorker
        val inputData = Data.Builder()
            .putLong(DownloadWorker.KEY_DOWNLOAD_ID, downloadId)
            .putString(DownloadWorker.KEY_LRC_CONTENT, downloadable.lyricsLrcContent)
            // Use KEY_JSON_SOURCE_PATH if jsonContent exceeds WorkManager limit
            .apply {
                if (downloadable.lyricsJsonContent != null) {
                    val tempJson = File(context.cacheDir, "test_lyrics.json").apply { writeText(downloadable.lyricsJsonContent!!) }
                    putString(DownloadWorker.KEY_JSON_SOURCE_PATH, tempJson.absolutePath)
                }
            }
            .build()

        val worker = TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(inputData)
            .setWorkerFactory(object : androidx.work.WorkerFactory() {
                override fun createWorker(appContext: Context, workerClassName: String, params: androidx.work.WorkerParameters): ListenableWorker {
                    return DownloadWorker(appContext, params, db.downloadDao(), okHttpClient)
                }
            })
            .build()

        val result = worker.doWork()

        assertThat(result).isEqualTo(ListenableWorker.Result.success())

        // 4. Verify physical package directory contents: ONE SONG = ONE PACKAGE DIRECTORY
        assertThat(pkgDir.exists()).isTrue()
        assertThat(pkgDir.isDirectory).isTrue()
        assertThat(audioFile.exists()).isTrue()
        assertThat(audioFile.length()).isGreaterThan(0L)
        assertThat(lrcFile.exists()).isTrue()
        assertThat(lrcFile.length()).isGreaterThan(0L)
        assertThat(jsonFile.exists()).isTrue()
        assertThat(jsonFile.length()).isGreaterThan(0L)

        // 5. Verify sidecar resolution via LyricsDataSource on the downloaded package
        val mockUri = Mockito.mock(Uri::class.java)
        whenever(mockUri.scheme).thenReturn("file")
        whenever(mockUri.path).thenReturn(audioFile.absolutePath)
        whenever(mockUri.toString()).thenReturn("file://${audioFile.absolutePath}")

        val downloadedSong = Song(
            id = MediaId("download_$downloadId"),
            title = "Barsaat",
            artist = "Banjaare & Roni",
            album = "Barsaat",
            durationMs = 185000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = mockUri,
            displayName = "Banjaare & Roni - Barsaat.mp4",
            providerId = "jiosaavn",
            providerTrackId = "b--Duq8D"
        )

        val lyricsDataSource = LyricsDataSource(context, Dispatchers.Unconfined)
        val lrcContent = lyricsDataSource.readLrcContent(downloadedSong)
        assertThat(lrcContent).isNotNull()
        assertThat(lrcContent!!.trim()).isEqualTo(downloadable.lyricsLrcContent!!.trim())

        // 6. Verify parsing via LrcParser
        val lrcParser = LrcParser()
        val parsedLines = lrcParser.parse(lrcContent)
        assertThat(parsedLines).hasSize(41)

        // 7. Verify LyricsSynchronizer works seamlessly on the downloaded package
        val lyricsRepo = LyricsRepositoryImpl(lyricsDataSource, lrcParser)
        val lyrics = lyricsRepo.getLyrics(downloadedSong)
        val syncState = com.arclune.domain.lyrics.LyricsSynchronizer.resolveSyncState(lyrics, 13500L)
        assertThat(syncState.activeLineIndex).isEqualTo(0)
        assertThat(syncState.activeWordText).isEqualTo("छोड़")
    }
}
