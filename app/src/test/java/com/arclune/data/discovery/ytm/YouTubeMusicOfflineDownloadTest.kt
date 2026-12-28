package com.arclune.data.discovery.ytm

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.arclune.core.common.Result
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.data.download.DownloadWorker
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.download.ProviderDownloadSource
import com.arclune.domain.catalog.toCatalogTrack
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.ProviderTrack
import com.arclune.playback.SongResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class YouTubeMusicOfflineDownloadTest {

    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private lateinit var server: MockWebServer
    private lateinit var client: YouTubeMusicClient
    private lateinit var streamResolver: YouTubeMusicStreamResolver
    private lateinit var provider: YouTubeMusicProvider
    private lateinit var okHttpClient: OkHttpClient

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        server = MockWebServer()
        server.start()
        val base = server.url("/").toString().trimEnd('/')
        okHttpClient = OkHttpClient.Builder().build()
        client = YouTubeMusicClient().apply {
            musicBaseUrl = base
            playerBaseUrl = base
            validateCandidateUrls = false
        }
        streamResolver = YouTubeMusicStreamResolver(client)
        provider = YouTubeMusicProvider(client, streamResolver)
    }

    @After
    fun tearDown() {
        db.close()
        server.shutdown()
        File(context.filesDir, "downloads").deleteRecursively()
        File(context.filesDir, "covers").deleteRecursively()
    }

    private fun directAudioJson(url: String, mimeType: String = "audio/webm; codecs=\"opus\""): String {
        val escapedMime = mimeType.replace("\\", "\\\\").replace("\"", "\\\"")
        return """
        {
          "playabilityStatus": { "status": "OK" },
          "streamingData": {
            "expiresInSeconds": "21540",
            "adaptiveFormats": [{
              "itag": 251,
              "url": "$url",
              "mimeType": "$escapedMime",
              "bitrate": 130000
            }]
          }
        }
        """.trimIndent()
    }

    private fun buildWorker(downloadId: Long): DownloadWorker =
        TestListenableWorkerBuilder<DownloadWorker>(context)
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to downloadId))
            .setWorkerFactory(object : WorkerFactory() {
                override fun createWorker(
                    appContext: Context,
                    workerClassName: String,
                    workerParameters: WorkerParameters
                ): ListenableWorker = DownloadWorker(
                    context = appContext,
                    params = workerParameters,
                    downloadDao = db.downloadDao(),
                    okHttpClient = okHttpClient,
                    ytmStreamResolver = streamResolver
                )
            })
            .build()

    @Test
    fun catalogMapper_exposesDownloadActionForEveryYtmTrack() {
        val item = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_vid_1",
            title = "Starlight",
            artist = "Muse",
            durationMs = 240_000L
        )
        assertThat(item.toCatalogTrack().downloadSupported).isTrue()
    }

    @Test
    fun downloadCapability_returnsLazyYtmHandle_andHonestFailureForCipheredTrack() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val body = request.body.readUtf8()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_dl_1"}}""")
                    path.startsWith("/youtubei/v1/player") && body.contains("vid_dl_1") ->
                        MockResponse().setResponseCode(200).setBody(
                            directAudioJson(
                                url = "https://rr1.googlevideo.com/videoplayback?id=abc",
                                mimeType = "audio/webm; codecs=\"opus\""
                            )
                        )
                    path.startsWith("/youtubei/v1/player") && body.contains("cipher_vid") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "playabilityStatus": { "status": "OK" },
                              "streamingData": {
                                "adaptiveFormats": [{
                                  "itag": 140,
                                  "mimeType": "audio/mp4",
                                  "signatureCipher": "s=blocked"
                                }]
                              }
                            }
                            """.trimIndent()
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val track = ProviderTrack("ytm", "vid_dl_1", "Starlight", "Muse")
        val cap = provider.getDownloadCapability(track) as DownloadCapability.Downloadable
        assertThat(cap.sourceUrl).isEqualTo("ytm:vid_dl_1")
        assertThat(cap.fileName).isEqualTo("Muse - Starlight.webm")

        val info = (provider.getDownloadInfo(track) as Result.Success).data
        assertThat(info?.sourceUrl).isEqualTo("ytm:vid_dl_1")
        assertThat(info?.format).isEqualTo("audio/webm")

        // Cipher-only track returns NotDownloadable honestly
        val cipherTrack = ProviderTrack("ytm", "cipher_vid", "Blocked", "Artist")
        assertThat(provider.getDownloadCapability(cipherTrack)).isEqualTo(DownloadCapability.NotDownloadable)
    }

    @Test
    fun providerDownloadSource_delegatesYtmEvenWhenGetTrackReturnsNull_andDoesNotCacheNotDownloadable() = runTest {
        val playerAttempts = AtomicInteger(0)
        val recoverUrl = server.url("/yt_recover.m4a").toString()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_dl_2"}}""")
                    path.startsWith("/youtubei/v1/player") -> {
                        val attempt = playerAttempts.incrementAndGet()
                        // First call (getTrack + initial player probes) returns UNPLAYABLE;
                        // once getDownloadCapability is retried after recovery, return direct audio.
                        if (attempt <= 18) {
                            MockResponse().setResponseCode(200).setBody("""{"playabilityStatus":{"status":"UNPLAYABLE"}}""")
                        } else {
                            MockResponse().setResponseCode(200).setBody(
                                directAudioJson(url = recoverUrl, mimeType = "audio/mp4; codecs=\"mp4a.40.2\"")
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val downloadSource = ProviderDownloadSource(listOf(provider))
        val ytmItem = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_recover_1",
            title = "Recoverable",
            artist = "Artist"
        )

        // First call: getTrack fails (no videoDetails) + player unavailable -> NotDownloadable (not cached)
        assertThat(downloadSource.getCapability(ytmItem)).isEqualTo(DownloadCapability.NotDownloadable)

        // Ensure subsequent player call resolves direct audio
        playerAttempts.set(20)
        val cap = downloadSource.getCapability(ytmItem)
        assertThat(cap).isInstanceOf(DownloadCapability.Downloadable::class.java)
        assertThat((cap as DownloadCapability.Downloadable).sourceUrl).isEqualTo("ytm:yt_recover_1")
        assertThat(cap.fileName).endsWith(".m4a")
    }

    @Test
    fun downloadWorker_resolvesYtmLazily_refreshesOn403_integratesWithLibraryAndOfflinePlayback() = runTest {
        val audioBytes = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42, 0x86.toByte(), 0x81.toByte(), 0x01) +
            "FAKE_OPUS_AUDIO_BYTES_FOR_TEST_1234567890".toByteArray()
        val expiredUrl = server.url("/expired.webm").toString()
        val freshUrl = server.url("/fresh.webm").toString()
        val playerCalls = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_ok"}}""")
                    path.startsWith("/youtubei/v1/player") -> {
                        val url = if (playerCalls.incrementAndGet() == 1) expiredUrl else freshUrl
                        MockResponse().setResponseCode(200).setBody(directAudioJson(url))
                    }
                    path == "/expired.webm" -> MockResponse().setResponseCode(403)
                    path == "/fresh.webm" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "audio/webm")
                        .addHeader("Content-Length", audioBytes.size.toString())
                        .setBody(okio.Buffer().write(audioBytes))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val dest = File(context.filesDir, "downloads/Muse - Starlight/Muse - Starlight.webm").apply {
            parentFile?.mkdirs()
        }
        val downloadId = db.downloadDao().insert(
            DownloadEntity(
                provider = "ytm",
                providerItemId = "vid_ok",
                title = "Starlight",
                artist = "Muse",
                album = "Black Holes",
                durationMs = 240_000L,
                sourceUrl = "ytm:vid_ok",
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )

        val result = buildWorker(downloadId).doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(playerCalls.get()).isEqualTo(2)

        val entity = db.downloadDao().getById(downloadId)!!
        assertThat(entity.status).isEqualTo(DownloadStatus.COMPLETED.name)
        assertThat(entity.isDownloaded).isTrue()
        assertThat(entity.progress).isEqualTo(100)
        assertThat(entity.sourceUrl).isEqualTo("ytm:vid_ok")
        assertThat(dest.exists()).isTrue()
        assertThat(dest.readBytes()).isEqualTo(audioBytes)

        // Library integration via DownloadedMediaDataSource
        val mediaSource = DownloadedMediaDataSource(db.downloadDao(), Dispatchers.IO)
        val librarySongs = mediaSource.getDownloadedSongs()
        assertThat(librarySongs).hasSize(1)
        val offlineSong = librarySongs.first()
        assertThat(offlineSong.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
        assertThat(offlineSong.providerId).isEqualTo("ytm")
        assertThat(offlineSong.providerTrackId).isEqualTo("vid_ok")
        assertThat(offlineSong.title).isEqualTo("Starlight")
        assertThat(offlineSong.artist).isEqualTo("Muse")
        assertThat(offlineSong.album).isEqualTo("Black Holes")

        // Offline playback resolves directly to local file without network call
        val resolver = SongResolver(providers = emptyList(), ioDispatcher = Dispatchers.IO)
        val resolved = resolver.resolve(offlineSong)
        assertThat(resolved.uri).isEqualTo(Uri.parse("file://${dest.absolutePath}"))

        // Removal cleans DB record
        mediaSource.removeDownload(offlineSong.id)
        assertThat(mediaSource.getDownloadedSongs()).isEmpty()
    }

    @Test
    fun downloadWorker_resumesPartialYtmTempFileWithHttp206() = runTest {
        val fullBytes = byteArrayOf(0, 0, 0, 0x18) + "ftypM4A ".toByteArray() + "0123456789ABCDEFGHIJ".toByteArray()
        val partial = fullBytes.copyOfRange(0, 12)
        val remainder = fullBytes.copyOfRange(12, fullBytes.size)
        val resumeUrl = server.url("/resume.m4a").toString()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_res"}}""")
                    path.startsWith("/youtubei/v1/player") ->
                        MockResponse().setResponseCode(200).setBody(
                            directAudioJson(url = resumeUrl, mimeType = "audio/mp4")
                        )
                    path == "/resume.m4a" -> {
                        val range = request.getHeader("Range")
                        if (range == "bytes=12-") {
                            MockResponse()
                                .setResponseCode(206)
                                .addHeader("Content-Type", "audio/mp4")
                                .addHeader("Content-Range", "bytes 12-${fullBytes.size - 1}/${fullBytes.size}")
                                .addHeader("Content-Length", remainder.size.toString())
                                .setBody(okio.Buffer().write(remainder))
                        } else {
                            MockResponse().setResponseCode(400)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val dest = File(context.filesDir, "downloads/Resume/Resume.m4a").apply {
            parentFile?.mkdirs()
        }
        val tmp = File("${dest.absolutePath}.tmp")
        tmp.writeBytes(partial)

        val downloadId = db.downloadDao().insert(
            DownloadEntity(
                provider = "ytm",
                providerItemId = "vid_resume",
                title = "Resume Track",
                artist = "Artist",
                sourceUrl = "ytm:vid_resume",
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )

        val result = buildWorker(downloadId).doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        assertThat(dest.readBytes()).isEqualTo(fullBytes)
        assertThat(tmp.exists()).isFalse()
    }

    @Test
    fun downloadWorker_marksFailedHonestlyWhenYtmStreamUnavailable_withoutFakeFile() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_blk"}}""")
                    path.startsWith("/youtubei/v1/player") ->
                        MockResponse().setResponseCode(200).setBody("""{"playabilityStatus":{"status":"UNPLAYABLE"}}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val dest = File(context.filesDir, "downloads/Blocked/Blocked.m4a").apply {
            parentFile?.mkdirs()
        }
        val downloadId = db.downloadDao().insert(
            DownloadEntity(
                provider = "ytm",
                providerItemId = "vid_blocked",
                title = "Blocked Track",
                artist = "Artist",
                sourceUrl = "ytm:vid_blocked",
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )

        val result = buildWorker(downloadId).doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())

        val entity = db.downloadDao().getById(downloadId)!!
        assertThat(entity.status).isEqualTo(DownloadStatus.FAILED.name)
        assertThat(entity.isDownloaded).isFalse()
        assertThat(entity.errorMessage).contains("YouTube Music")
        assertThat(dest.exists()).isFalse()
    }

    @Test
    fun streamValidation_usesMatchingProfileUserAgent_andFallsBackToRangedGetAndNextFormat() = runTest {
        val failingHighUrl = server.url("/high_bad.webm").toString()
        val workingFallbackUrl = server.url("/low_ok.m4a").toString()
        val observedUserAgents = mutableListOf<String>()

        client.validateCandidateUrls = true
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_val"}}""")
                    path.startsWith("/youtubei/v1/player") ->
                        MockResponse().setResponseCode(200).setBody(
                            """
                            {
                              "playabilityStatus": { "status": "OK" },
                              "streamingData": {
                                "expiresInSeconds": "21540",
                                "adaptiveFormats": [
                                  { "itag": 251, "url": "$failingHighUrl", "mimeType": "audio/webm; codecs=\"opus\"", "bitrate": 160000 },
                                  { "itag": 140, "url": "$workingFallbackUrl", "mimeType": "audio/mp4; codecs=\"mp4a.40.2\"", "bitrate": 128000 }
                                ]
                              }
                            }
                            """.trimIndent()
                        )
                    path == "/high_bad.webm" -> MockResponse().setResponseCode(404)
                    path == "/low_ok.m4a" -> {
                        observedUserAgents.add(request.getHeader("User-Agent").orEmpty())
                        if (request.method == "HEAD") {
                            MockResponse().setResponseCode(403)
                        } else if (request.getHeader("Range") == "bytes=0-0") {
                            MockResponse()
                                .setResponseCode(206)
                                .addHeader("Content-Type", "audio/mp4")
                                .addHeader("Content-Range", "bytes 0-0/100")
                                .setBody("X")
                        } else {
                            MockResponse().setResponseCode(400)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val outcome = client.resolveDirectAudioStreamOutcome("vid_fallback")
        assertThat(outcome).isInstanceOf(YouTubeMusicClient.YtmStreamOutcome.Resolved::class.java)
        val resolved = (outcome as YouTubeMusicClient.YtmStreamOutcome.Resolved).stream
        assertThat(resolved.url).isEqualTo(workingFallbackUrl)
        assertThat(observedUserAgents).isNotEmpty()
        assertThat(observedUserAgents.all { it == resolved.userAgent }).isTrue()
    }

    @Test
    fun downloadWorker_autoResumesTruncatedStream_andReconcilesWebmExtension() = runTest {
        val fullBytes = byteArrayOf(0x1A, 0x45, 0xDF.toByte(), 0xA3.toByte(), 0x9F.toByte(), 0x42, 0x86.toByte(), 0x81.toByte(), 0x01) +
            "COMPLETE_AUDIO_PAYLOAD_1234567890".toByteArray()
        val firstChunk = fullBytes.copyOfRange(0, 12)
        val secondChunk = fullBytes.copyOfRange(12, fullBytes.size)
        val streamUrl = server.url("/truncated_then_resumed.webm").toString()
        val getAttempts = AtomicInteger(0)

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_tr"}}""")
                    path.startsWith("/youtubei/v1/player") ->
                        MockResponse().setResponseCode(200).setBody(
                            directAudioJson(url = streamUrl, mimeType = "audio/webm; codecs=\"opus\"")
                        )
                    path == "/truncated_then_resumed.webm" -> {
                        if (getAttempts.incrementAndGet() == 1) {
                            // Server returns only the first 12 bytes of a larger stream.
                            MockResponse()
                                .setResponseCode(206)
                                .addHeader("Content-Type", "audio/webm")
                                .addHeader("Content-Range", "bytes 0-11/${fullBytes.size}")
                                .addHeader("Content-Length", firstChunk.size.toString())
                                .setBody(okio.Buffer().write(firstChunk))
                        } else if (request.getHeader("Range") == "bytes=12-") {
                            MockResponse()
                                .setResponseCode(206)
                                .addHeader("Content-Type", "audio/webm")
                                .addHeader("Content-Range", "bytes 12-${fullBytes.size - 1}/${fullBytes.size}")
                                .addHeader("Content-Length", secondChunk.size.toString())
                                .setBody(okio.Buffer().write(secondChunk))
                        } else {
                            MockResponse().setResponseCode(400)
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        // Start with .m4a destination while resolved MIME is audio/webm
        val dest = File(context.filesDir, "downloads/ExtFix/ExtFix.m4a").apply {
            parentFile?.mkdirs()
        }
        val downloadId = db.downloadDao().insert(
            DownloadEntity(
                provider = "ytm",
                providerItemId = "vid_ext_fix",
                title = "Ext Fix",
                artist = "Artist",
                sourceUrl = "ytm:vid_ext_fix",
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )

        val result = buildWorker(downloadId).doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.success())
        val entity = db.downloadDao().getById(downloadId)!!
        val actualFile = File(entity.destinationPath!!)
        assertThat(actualFile.extension).isEqualTo("webm")
        assertThat(actualFile.readBytes()).isEqualTo(fullBytes)
        assertThat(entity.isDownloaded).isTrue()
        assertThat(entity.downloadedBytes).isEqualTo(fullBytes.size.toLong())
    }

    @Test
    fun downloadWorker_rejectsJsonErrorBody_neverSavesFakeAudioFile() = runTest {
        val badUrl = server.url("/error.json").toString()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/youtubei/v1/visitor_id") ->
                        MockResponse().setResponseCode(200).setBody("""{"responseContext":{"visitorData":"vis_json"}}""")
                    path.startsWith("/youtubei/v1/player") ->
                        MockResponse().setResponseCode(200).setBody(directAudioJson(badUrl))
                    path == "/error.json" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "application/json")
                        .setBody("""{"error":"not audio"}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val dest = File(context.filesDir, "downloads/BadJson/BadJson.webm").apply {
            parentFile?.mkdirs()
        }
        val downloadId = db.downloadDao().insert(
            DownloadEntity(
                provider = "ytm",
                providerItemId = "vid_bad_json",
                title = "Bad Json",
                artist = "Artist",
                sourceUrl = "ytm:vid_bad_json",
                destinationPath = dest.absolutePath,
                status = DownloadStatus.QUEUED.name
            )
        )

        val result = buildWorker(downloadId).doWork()
        assertThat(result).isEqualTo(ListenableWorker.Result.failure())
        val entity = db.downloadDao().getById(downloadId)!!
        assertThat(entity.status).isEqualTo(DownloadStatus.FAILED.name)
        assertThat(entity.isDownloaded).isFalse()
        assertThat(dest.exists()).isFalse()
    }
}
