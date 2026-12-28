package com.arclune.data.download

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.arclune.core.util.FileUtils
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.data.discovery.ccmixter.CcMixterMusicProvider
import com.arclune.data.discovery.ytm.YouTubeMusicClient
import com.arclune.data.discovery.ytm.YouTubeMusicStreamResolver
import com.arclune.data.repository.DownloadRepositoryImpl
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.downloads.SongDownloadHelper
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase94DownloadReliabilityTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private lateinit var server: MockWebServer
    private lateinit var okHttpClient: OkHttpClient

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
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
        Dispatchers.resetMain()
        db.close()
        server.shutdown()
        File(context.filesDir, "downloads").deleteRecursively()
        File(context.filesDir, "covers").deleteRecursively()
    }

    private fun validMp3Bytes(): ByteArray =
        byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0, 0, 0, 0, 0) +
            "AUDIO_PAYLOAD_DATA".toByteArray()

    private fun validWebmBytes(): ByteArray =
        byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42, 0x86.toByte(), 0x81.toByte(), 0x01) +
            "WEBM_OPUS_DATA".toByteArray()

    private fun validM4aBytes(): ByteArray =
        byteArrayOf(0, 0, 0, 0x18) + "ftypM4A ".toByteArray() + ByteArray(16)

    private fun validFlacBytes(): ByteArray =
        "fLaC".toByteArray() + byteArrayOf(0, 0, 0, 0x22) + ByteArray(12)

    private fun validOggBytes(): ByteArray =
        "OggS".toByteArray() + byteArrayOf(0, 2, 0, 0, 0, 0, 0, 0) + ByteArray(8)

    private fun validWavBytes(): ByteArray =
        "RIFF".toByteArray() + byteArrayOf(0x24, 0, 0, 0) + "WAVEfmt ".toByteArray() + ByteArray(8)

    private fun buildWorker(
        downloadId: Long,
        runAttemptCount: Int = 0,
        ytmResolver: YouTubeMusicStreamResolver? = null,
        headers: Map<String, String> = emptyMap()
    ): DownloadWorker {
        val data = if (headers.isEmpty()) {
            workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to downloadId)
        } else {
            workDataOf(
                DownloadWorker.KEY_DOWNLOAD_ID to downloadId,
                DownloadWorker.KEY_REQUEST_HEADERS_JSON to Gson().toJson(headers)
            )
        }
        return TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(data)
            .setRunAttemptCount(runAttemptCount)
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters
                ): ListenableWorker = if (ytmResolver != null) {
                    DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient, ytmResolver)
                } else {
                    DownloadWorker(appContext, workerParameters, db.downloadDao(), okHttpClient)
                }
            })
            .build()
    }

    // 1. WebM recognition
    @Test
    fun fileUtils_recognizesWebmAudio_andRejectsArbitraryVideo() {
        assertThat(FileUtils.isAudioFile("track.webm")).isTrue()
        assertThat(FileUtils.isAudioFile("track.WEBM")).isTrue()
        assertThat(FileUtils.isAudioFile("track.m4a")).isTrue()
        assertThat(FileUtils.isAudioFile("movie.mkv")).isFalse()
        assertThat(FileUtils.isAudioFile("clip.avi")).isFalse()
        assertThat(FileUtils.isAudioFile("video.mov")).isFalse()
    }

    // 2 & 3. Valid container signatures + invalid/spoofed audio payloads
    @Test
    fun downloadIntegrity_validatesSupportedContainers_andRejectsSpoofedOrCorruptPayloads() {
        val dir = File(context.filesDir, "downloads").apply { mkdirs() }

        val mp3 = File(dir, "a.mp3").apply { writeBytes(validMp3Bytes()) }
        val webm = File(dir, "b.webm").apply { writeBytes(validWebmBytes()) }
        val m4a = File(dir, "c.m4a").apply { writeBytes(validM4aBytes()) }
        val flac = File(dir, "d.flac").apply { writeBytes(validFlacBytes()) }
        val ogg = File(dir, "e.ogg").apply { writeBytes(validOggBytes()) }
        val wav = File(dir, "f.wav").apply { writeBytes(validWavBytes()) }

        assertThat(DownloadIntegrity.validateAudioContainer(mp3)).isEqualTo(AudioValidationResult.Valid("mp3"))
        assertThat(DownloadIntegrity.validateAudioContainer(webm)).isEqualTo(AudioValidationResult.Valid("webm"))
        assertThat(DownloadIntegrity.validateAudioContainer(m4a)).isEqualTo(AudioValidationResult.Valid("mp4"))
        assertThat(DownloadIntegrity.validateAudioContainer(flac)).isEqualTo(AudioValidationResult.Valid("flac"))
        assertThat(DownloadIntegrity.validateAudioContainer(ogg)).isEqualTo(AudioValidationResult.Valid("ogg"))
        assertThat(DownloadIntegrity.validateAudioContainer(wav)).isEqualTo(AudioValidationResult.Valid("wav"))

        // Spoofed HTML/JSON/tiny/random files
        val html = File(dir, "bad.mp3").apply { writeText("<!DOCTYPE html><html>error</html>") }
        val json = File(dir, "bad.m4a").apply { writeText("""{"error":"forbidden"}""") }
        val tiny = File(dir, "tiny.mp3").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val random = File(dir, "rand.webm").apply { writeBytes(ByteArray(32) { 0x42 }) }

        assertThat(DownloadIntegrity.validateAudioContainer(html)).isInstanceOf(AudioValidationResult.Invalid::class.java)
        assertThat(DownloadIntegrity.validateAudioContainer(json)).isInstanceOf(AudioValidationResult.Invalid::class.java)
        assertThat(DownloadIntegrity.validateAudioContainer(tiny)).isInstanceOf(AudioValidationResult.Invalid::class.java)
        assertThat(DownloadIntegrity.validateAudioContainer(random)).isInstanceOf(AudioValidationResult.Invalid::class.java)
    }

    // Spoofed audio MIME with HTML body must never become COMPLETED
    @Test
    fun downloadWorker_rejectsHtmlPayloadEvenWithAudioContentType() = runTest {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "audio/mpeg")
                .setBody("<html><body>not audio</body></html>")
        )
        val dest = File(context.filesDir, "downloads/spoof/spoof.mp3").apply { parentFile?.mkdirs() }
        val id = db.downloadDao().insert(
            DownloadEntity(
                provider = "audius",
                providerItemId = "sp1",
                title = "Spoof",
                artist = "A",
                sourceUrl = server.url("/spoof.mp3").toString(),
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )
        val result = buildWorker(id).doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        val row = db.downloadDao().getById(id)!!
        assertThat(row.status).isEqualTo(DownloadStatus.FAILED.name)
        assertThat(row.isDownloaded).isFalse()
        assertThat(dest.exists()).isFalse()
    }

    // 4, 5, 6. WorkManager retry on HTTP 429/5xx, permanent failure on 404
    @Test
    fun downloadWorker_retriesOn429And503_andFailsPermanentlyOn404OrMaxAttempts() = runTest {
        val dest = File(context.filesDir, "downloads/retry/r.mp3").apply { parentFile?.mkdirs() }
        val id429 = db.downloadDao().insert(
            DownloadEntity(
                provider = "audius",
                providerItemId = "r429",
                title = "Rate",
                artist = "A",
                sourceUrl = server.url("/429.mp3").toString(),
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )
        server.enqueue(MockResponse().setResponseCode(429))
        assertThat(buildWorker(id429, runAttemptCount = 0).doWork()).isEqualTo(ListenableWorker.Result.retry())
        assertThat(db.downloadDao().getById(id429)?.errorMessage).contains("429")

        // Exhausted attempt count -> terminal failure
        server.enqueue(MockResponse().setResponseCode(503))
        assertThat(buildWorker(id429, runAttemptCount = DownloadWorker.MAX_WORKER_RETRIES).doWork())
            .isEqualTo(ListenableWorker.Result.failure())
        assertThat(db.downloadDao().getById(id429)?.status).isEqualTo(DownloadStatus.FAILED.name)

        // HTTP 404 is permanent even on first attempt
        val id404 = db.downloadDao().insert(
            DownloadEntity(
                provider = "audius",
                providerItemId = "r404",
                title = "Missing",
                artist = "A",
                sourceUrl = server.url("/404.mp3").toString(),
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )
        server.enqueue(MockResponse().setResponseCode(404))
        assertThat(buildWorker(id404, runAttemptCount = 0).doWork()).isEqualTo(ListenableWorker.Result.failure())
        assertThat(db.downloadDao().getById(id404)?.status).isEqualTo(DownloadStatus.FAILED.name)
    }

    // 7. Bounded YTM URL refresh across multiple 403s
    @Test
    fun downloadWorker_refreshesExpiredYtmUrlBoundedly_andFailsWhenExhausted() = runTest {
        val base = server.url("/").toString().trimEnd('/')
        val client = YouTubeMusicClient().apply {
            musicBaseUrl = base
            playerBaseUrl = base
            validateCandidateUrls = false
        }
        val resolver = YouTubeMusicStreamResolver(client)
        val playerCalls = AtomicInteger(0)
        val streamUrl1 = server.url("/s1.webm").toString()
        val streamUrl2 = server.url("/s2.webm").toString()
        val streamUrl3 = server.url("/s3.webm").toString()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_b"}}""")
                    path.startsWith("/youtubei/v1/player") -> {
                        val u = when (playerCalls.incrementAndGet()) {
                            1 -> streamUrl1
                            2 -> streamUrl2
                            else -> streamUrl3
                        }
                        MockResponse().setResponseCode(200).setBody(
                            """{"playabilityStatus":{"status":"OK"},"streamingData":{"expiresInSeconds":"21540","adaptiveFormats":[{"itag":251,"url":"$u","mimeType":"audio/webm","bitrate":130000}]}}"""
                        )
                    }
                    path == "/s1.webm" || path == "/s2.webm" || path == "/s3.webm" ->
                        MockResponse().setResponseCode(403)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val dest = File(context.filesDir, "downloads/bnd/b.webm").apply { parentFile?.mkdirs() }
        val id = db.downloadDao().insert(
            DownloadEntity(
                provider = "ytm",
                providerItemId = "vid_bnd",
                title = "Bound",
                artist = "A",
                sourceUrl = "ytm:vid_bnd",
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )

        val result = buildWorker(id, ytmResolver = resolver).doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        // Initial resolve + at most MAX_YTM_REFRESHES (2) refreshes = 3 calls total (no infinite loop)
        assertThat(playerCalls.get()).isEqualTo(3)
        assertThat(db.downloadDao().getById(id)?.status).isEqualTo(DownloadStatus.FAILED.name)
    }

    // 8 & 9. HTTP 416 reset + HTTP 200 non-append safety
    @Test
    fun downloadWorker_resetsOn416AndOverwritesOnFull200Response() = runTest {
        val fullBytes = validMp3Bytes()
        val dest = File(context.filesDir, "downloads/reset/r.mp3").apply { parentFile?.mkdirs() }
        val tmp = File("${dest.absolutePath}.tmp")
        tmp.writeBytes(ByteArray(500) { 0x01 }) // stale oversized partial

        val attempts = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                return if (attempts.incrementAndGet() == 1) {
                    MockResponse().setResponseCode(416)
                } else {
                    MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "audio/mpeg")
                        .addHeader("Content-Length", fullBytes.size.toString())
                        .setBody(Buffer().write(fullBytes))
                }
            }
        }
        val id = db.downloadDao().insert(
            DownloadEntity(
                provider = "audius",
                providerItemId = "r416",
                title = "Reset",
                artist = "A",
                sourceUrl = server.url("/r416.mp3").toString(),
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )
        assertThat(buildWorker(id).doWork()).isEqualTo(ListenableWorker.Result.success())
        assertThat(dest.readBytes()).isEqualTo(fullBytes)
    }

    // 10 & 11. Pause preserves .tmp; Cancel removes .tmp
    @Test
    fun pausePreservesTempFile_andCancelRemovesTempFile() = runTest(testDispatcher) {
        val workManager: WorkManager = mock()
        val repo = DownloadRepositoryImpl(
            downloadDao = db.downloadDao(),
            authorizedDownloadSource = object : AuthorizedDownloadSource {
                override suspend fun getCapability(item: DiscoveryItem) = DownloadCapability.NotDownloadable
            },
            context = context,
            workManager = workManager,
            ioDispatcher = testDispatcher
        )

        val dest = File(context.filesDir, "downloads/pause/p.mp3").apply { parentFile?.mkdirs() }
        val tmp = File("${dest.absolutePath}.tmp").apply { writeBytes(validMp3Bytes()) }
        val id = db.downloadDao().insert(
            DownloadEntity(
                provider = "audius",
                providerItemId = "p1",
                title = "Pause Track",
                artist = "A",
                sourceUrl = "https://example.test/p.mp3",
                destinationPath = dest.absolutePath,
                status = DownloadStatus.DOWNLOADING.name
            )
        )

        repo.pause(id)
        advanceUntilIdle()
        assertThat(db.downloadDao().getById(id)?.status).isEqualTo(DownloadStatus.PAUSED.name)
        assertThat(tmp.exists()).isTrue()

        repo.cancel(id)
        advanceUntilIdle()
        assertThat(db.downloadDao().getById(id)?.status).isEqualTo(DownloadStatus.CANCELLED.name)
        assertThat(tmp.exists()).isFalse()
    }

    // 12 & 13. Provider-namespaced cover collision prevention + legacy fallback
    @Test
    fun coverFileResolver_preventsCrossProviderCollisions_andSupportsLegacyCovers() {
        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
        val ytmCover = File(coversDir, DownloadIntegrity.namespacedCoverFileName("ytm", "123")).apply { writeText("ytm") }
        val audiusCover = File(coversDir, DownloadIntegrity.namespacedCoverFileName("audius", "123")).apply { writeText("aud") }
        assertThat(ytmCover.name).isNotEqualTo(audiusCover.name)
        assertThat(DownloadIntegrity.resolveExistingCoverFile(coversDir, "ytm", "123")?.readText()).isEqualTo("ytm")
        assertThat(DownloadIntegrity.resolveExistingCoverFile(coversDir, "audius", "123")?.readText()).isEqualTo("aud")

        // Legacy fallback when only `${providerItemId}.jpg` exists
        val legacy = File(coversDir, "legacy_99.jpg").apply { writeText("legacy") }
        assertThat(DownloadIntegrity.resolveExistingCoverFile(coversDir, "jiosaavn", "legacy_99")).isEqualTo(legacy)
    }

    // 14 & 15. Discover live download status observation + enqueue error feedback
    @Test
    fun discoverViewModel_observesCanonicalDownloads_andReportsEnqueueFailure() = runTest(testDispatcher) {
        val downloadsFlow = MutableStateFlow<List<Download>>(emptyList())
        val downloadRepo = Mockito.mock(DownloadRepository::class.java)
        whenever(downloadRepo.observeDownloads()).thenReturn(downloadsFlow)
        whenever(downloadRepo.getDownloadCapability(any())).thenReturn(DownloadCapability.NotDownloadable)

        val capRepo = object : PlaybackCapabilityRepository {
            override suspend fun getPlaybackCapability(item: DiscoveryItem) = PlaybackCapability.NotPlayable
        }
        val discoveryRepo = Mockito.mock(DiscoveryRepository::class.java)
        val playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(com.arclune.domain.model.PlaybackState()))
        val savedTracks = Mockito.mock(SavedProviderTrackDataSource::class.java)
        val musicRepo = Mockito.mock(com.arclune.domain.repository.MusicRepository::class.java)
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))

        val vm = DiscoverViewModel(
            searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepo, defaultDispatcher = testDispatcher),
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(downloadRepo),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capRepo),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo),
            playbackController = playbackController,
            savedTrackDataSource = savedTracks,
            providers = emptyList(),
            addSongToPlaylistUseCase = com.arclune.domain.usecase.AddSongToPlaylistUseCase(musicRepo),
            removeSongFromPlaylistUseCase = com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase(musicRepo),
            getPlaylistsUseCase = com.arclune.domain.usecase.GetPlaylistsUseCase(musicRepo),
            createPlaylistUseCase = com.arclune.domain.usecase.CreatePlaylistUseCase(musicRepo),
            addProviderTrackToPlaylistUseCase = com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase(savedTracks, musicRepo),
            favoriteProviderTrackUseCase = com.arclune.domain.usecase.FavoriteProviderTrackUseCase(savedTracks, musicRepo),
            musicRepository = musicRepo,
            playSongUseCase = com.arclune.domain.usecase.PlaySongUseCase(playbackController),
            resolutionCoordinator = null,
            catalogRepository = null,
            discoveryRepository = discoveryRepo,
            savedStateHandle = androidx.lifecycle.SavedStateHandle(),
            getDiscoverFeedUseCase = null,
            observeDownloadsUseCase = ObserveDownloadsUseCase(downloadRepo),
            marker = Unit
        )

        val item = DiscoveryItem("ytm", "vid_ui", "Song", "Artist")
        downloadsFlow.value = listOf(
            Download(id = 1L, provider = "ytm", providerItemId = "vid_ui", title = "Song", artist = "Artist", status = DownloadStatus.DOWNLOADING, progress = 42)
        )
        advanceUntilIdle()
        assertThat(vm.downloadFor(item)?.status).isEqualTo(DownloadStatus.DOWNLOADING)
        assertThat(vm.downloadFor(item)?.progress).isEqualTo(42)

        vm.enqueue(item)
        advanceUntilIdle()
        assertThat(vm.uiState.value.downloadErrorMessage).contains("not currently available")
    }

    // 16. Provider-neutral request headers (sanitized, passed through worker, CcMixter sets Referer)
    @Test
    fun requestHeaders_areSanitizedAndForwardedByWorker_andCcMixterDeclaresReferer() = runTest {
        val sanitized = DownloadIntegrity.sanitizeRequestHeaders(
            mapOf(
                "Referer" to "https://ccmixter.org/",
                "Cookie" to "secret=1",
                "Authorization" to "Bearer tok",
                "Origin" to "https://ccmixter.org"
            )
        )
        assertThat(sanitized).containsExactly(
            "Referer", "https://ccmixter.org/",
            "Origin", "https://ccmixter.org"
        )

        val ccProvider = CcMixterMusicProvider(mock())
        val ccTrack = ProviderTrack(
            providerId = "ccmixter",
            providerTrackId = "cc1",
            title = "Remix",
            artist = "DJ",
            extra = mapOf(CcMixterMusicProvider.EXTRA_AUDIO_URL to "https://ccmixter.org/file.mp3")
        )
        val cap = ccProvider.getDownloadCapability(ccTrack) as DownloadCapability.Downloadable
        assertThat(cap.requestHeaders).containsEntry("Referer", "https://ccmixter.org/")

        var receivedReferer: String? = null
        var receivedCookie: String? = null
        val mp3 = validMp3Bytes()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                receivedReferer = request.getHeader("Referer")
                receivedCookie = request.getHeader("Cookie")
                return MockResponse()
                    .setResponseCode(200)
                    .addHeader("Content-Type", "audio/mpeg")
                    .addHeader("Content-Length", mp3.size.toString())
                    .setBody(Buffer().write(mp3))
            }
        }
        val dest = File(context.filesDir, "downloads/hdr/h.mp3").apply { parentFile?.mkdirs() }
        val id = db.downloadDao().insert(
            DownloadEntity(
                provider = "ccmixter",
                providerItemId = "cc_hdr",
                title = "Hdr",
                artist = "DJ",
                sourceUrl = server.url("/file.mp3").toString(),
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )
        val res = buildWorker(
            id,
            headers = mapOf("Referer" to "https://ccmixter.org/", "Cookie" to "should_be_dropped")
        ).doWork()
        assertThat(res).isEqualTo(ListenableWorker.Result.success())
        assertThat(receivedReferer).isEqualTo("https://ccmixter.org/")
        assertThat(receivedCookie).isNull()
    }
}
