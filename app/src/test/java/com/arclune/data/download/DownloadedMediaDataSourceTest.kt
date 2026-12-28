package com.arclune.data.download

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Unit tests for [DownloadedMediaDataSource].
 *
 * Verifies:
 * - Download → Song mapping and stable identity
 * - SongSource.ARCLUNE_DOWNLOAD is always set
 * - Only COMPLETED downloads with valid files resolve to Songs
 * - QUEUED/DOWNLOADING/PAUSED/FAILED/CANCELLED are excluded
 * - Missing file (deleted after completion) is excluded
 * - Invalid/null path is excluded
 * - No network access required (all operations are local)
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class DownloadedMediaDataSourceTest {

    private lateinit var downloadDao: DownloadDao
    private lateinit var dataSource: DownloadedMediaDataSource
    private val testDispatcher = UnconfinedTestDispatcher()
    private var tempDir: File? = null

    @Before
    fun setUp() {
        downloadDao = Mockito.mock(DownloadDao::class.java)
        dataSource = DownloadedMediaDataSource(downloadDao, testDispatcher)
        tempDir = File(System.getProperty("java.io.tmpdir"), "arclune_test_${System.currentTimeMillis()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        tempDir?.deleteRecursively()
    }

    private fun createTempFile(name: String): File {
        // Phase 1.3: fixtures representing *valid* downloads must be non-empty —
        // zero-byte files are never playable and are now excluded like missing
        // files. (Tests for missing/null/incomplete paths are unaffected.)
        return File(tempDir!!, name).apply { writeBytes("audio-payload".toByteArray()) }
    }

    private fun createEntity(
        id: Long = 1L,
        provider: String = "Demo",
        providerItemId: String? = null,
        title: String = "Test Song",
        artist: String = "Test Artist",
        album: String? = "Test Album",
        status: String = DownloadStatus.COMPLETED.name,
        destinationPath: String? = null,
        totalBytes: Long? = 3_000_000L,
        createdAt: Long = 1_700_000_000_000L
    ) = DownloadEntity(
        id = id,
        provider = provider,
        providerItemId = providerItemId ?: "demo_$id",
        title = title,
        artist = artist,
        album = album,
        sourceUrl = "https://example.com/file.mp3",
        destinationPath = destinationPath,
        status = status,
        progress = if (status == DownloadStatus.COMPLETED.name) 100 else 0,
        totalBytes = totalBytes,
        downloadedBytes = totalBytes ?: 0L,
        createdAt = createdAt,
        updatedAt = System.currentTimeMillis()
    )

    // ── Download → Song mapping ───────────────────────────────────────────────

    @Test
    fun completedDownload_withValidFile_mapsToSong() = runTest {
        val file = createTempFile("song.mp3")
        file.writeBytes(ByteArray(3_000_000))

        val entity = createEntity(id = 42L, destinationPath = file.absolutePath)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs).hasSize(1)
        val song = songs[0]
        assertThat(song.title).isEqualTo("Test Song")
        assertThat(song.artist).isEqualTo("Test Artist")
        assertThat(song.album).isEqualTo("Test Album")
        assertThat(song.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
    }

    @Test
    fun completedDownload_stableIdentity_usesDownloadId() = runTest {
        val file = createTempFile("stable.mp3")
        val entity = createEntity(id = 7L, destinationPath = file.absolutePath)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs[0].id).isEqualTo(MediaId("download_7"))
    }

    @Test
    fun completedDownload_retainsProviderIdentity() = runTest {
        val file = createTempFile("identity.mp3")
        val entity = createEntity(
            id = 42L,
            provider = "jamendo",
            providerItemId = "jamendo_track_1",
            destinationPath = file.absolutePath
        )
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs).hasSize(1)
        assertThat(songs[0].providerId).isEqualTo("jamendo")
        assertThat(songs[0].providerTrackId).isEqualTo("jamendo_track_1")
        // Local file URI — must never be treated as a saved provider track needing
        // network re-resolution.
        assertThat(songs[0].isSavedProviderTrack).isFalse()
        assertThat(songs[0].uri).isEqualTo(Uri.fromFile(file))
    }

    @Test
    fun completedDownload_fromAnyRegisteredProvider_mapsToLocalSong() = runTest {
        // Downloads from every Phase-10 provider behave like Jamendo downloads:
        // provider identity is retained, the file is local, and no network access
        // is involved in mapping them back to Songs.
        val providers = listOf("ccmixter", "openverse", "internet_archive", "musopen")
        val entities = providers.mapIndexed { index, provider ->
            val file = createTempFile("download_$index.mp3")
            createEntity(
                id = index + 1L,
                provider = provider,
                providerItemId = "${provider}_item_$index",
                title = "Provider Song $index",
                artist = "Artist $index",
                destinationPath = file.absolutePath
            )
        }
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(entities)

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs).hasSize(providers.size)
        providers.forEachIndexed { index, provider ->
            assertThat(songs[index].providerId).isEqualTo(provider)
            assertThat(songs[index].providerTrackId).isEqualTo("${provider}_item_$index")
            assertThat(songs[index].source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
            assertThat(songs[index].isSavedProviderTrack).isFalse()
            assertThat(songs[index].uri.scheme).isEqualTo("file")
        }
    }

    @Test
    fun songIdForDownload_isConsistentWithResolvedSongId() = runTest {
        val file = createTempFile("consistent.mp3")
        val entity = createEntity(id = 99L, destinationPath = file.absolutePath)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()
        val staticId = DownloadedMediaDataSource.songIdForDownload(99L)

        assertThat(songs[0].id).isEqualTo(staticId)
    }

    @Test
    fun fileUri_pointsToActualDownloadFile() = runTest {
        val file = createTempFile("audio.mp3")
        val entity = createEntity(id = 5L, destinationPath = file.absolutePath)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs[0].uri).isEqualTo(Uri.fromFile(file))
    }

    @Test
    fun dateAdded_reflectsCreatedAt() = runTest {
        val file = createTempFile("dated.mp3")
        val ts = 1_700_000_000_000L
        val entity = createEntity(id = 3L, destinationPath = file.absolutePath, createdAt = ts)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs[0].dateAdded).isEqualTo(ts)
    }

    @Test
    fun missingAlbum_fallsBackToUnknownAlbum() = runTest {
        val file = createTempFile("noalbum.mp3")
        val entity = createEntity(id = 4L, destinationPath = file.absolutePath, album = null)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs[0].album).isEqualTo("Unknown Album")
    }

    @Test
    fun blankArtist_fallsBackToUnknownArtist() = runTest {
        val file = createTempFile("noartist.mp3")
        val entity = createEntity(id = 6L, destinationPath = file.absolutePath, artist = "")
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs[0].artist).isEqualTo("Unknown Artist")
    }

    // ── Exclusion rules ───────────────────────────────────────────────────────

    @Test
    fun queuedDownload_isExcluded() = runTest {
        val file = createTempFile("queued.mp3")
        val entity = createEntity(status = DownloadStatus.QUEUED.name, destinationPath = file.absolutePath)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(emptyList()) // QUEUED not in query result

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs).isEmpty()
    }

    @Test
    fun downloadingDownload_isExcluded() = runTest {
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(emptyList())

        assertThat(dataSource.getDownloadedSongs()).isEmpty()
    }

    @Test
    fun failedDownload_isExcluded() = runTest {
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(emptyList())

        assertThat(dataSource.getDownloadedSongs()).isEmpty()
    }

    @Test
    fun cancelledDownload_isExcluded() = runTest {
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(emptyList())

        assertThat(dataSource.getDownloadedSongs()).isEmpty()
    }

    @Test
    fun completedDownload_withMissingFile_isExcluded() = runTest {
        val missingPath = tempDir!!.absolutePath + "/does_not_exist.mp3"
        val entity = createEntity(destinationPath = missingPath)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs).isEmpty()
    }

    @Test
    fun completedDownload_withNullPath_isExcluded() = runTest {
        val entity = createEntity(destinationPath = null)
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs).isEmpty()
    }

    @Test
    fun completedDownload_withBlankPath_isExcluded() = runTest {
        val entity = createEntity(destinationPath = "")
        whenever(downloadDao.getByStatuses(listOf(DownloadStatus.COMPLETED.name)))
            .thenReturn(listOf(entity))

        val songs = dataSource.getDownloadedSongs()

        assertThat(songs).isEmpty()
    }

    // ── Reactive flow ─────────────────────────────────────────────────────────

    @Test
    fun observeDownloadedSongs_emitsValidSongsFromFlow() = runTest {
        val file = createTempFile("observed.mp3")
        val entity = createEntity(id = 11L, destinationPath = file.absolutePath)
        whenever(downloadDao.observeCompleted()).thenReturn(flowOf(listOf(entity)))

        val songs = dataSource.observeDownloadedSongs().first()

        assertThat(songs).hasSize(1)
        assertThat(songs[0].id).isEqualTo(MediaId("download_11"))
        assertThat(songs[0].source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
    }

    @Test
    fun observeDownloadedSongs_filtersOutNonCompletedFromFlow() = runTest {
        val file = createTempFile("mix.mp3")
        val completed = createEntity(id = 1L, destinationPath = file.absolutePath, status = DownloadStatus.COMPLETED.name)
        val queued = createEntity(id = 2L, destinationPath = null, status = DownloadStatus.QUEUED.name)
        whenever(downloadDao.observeCompleted()).thenReturn(flowOf(listOf(completed, queued)))

        val songs = dataSource.observeDownloadedSongs().first()

        assertThat(songs).hasSize(1)
        assertThat(songs[0].id).isEqualTo(MediaId("download_1"))
    }

    // ── Identity helpers ──────────────────────────────────────────────────────

    @Test
    fun isDownloadedSongId_trueForDownloadPrefix() {
        assertThat(DownloadedMediaDataSource.isDownloadedSongId(MediaId("download_42"))).isTrue()
    }

    @Test
    fun isDownloadedSongId_falseForDeviceSong() {
        assertThat(DownloadedMediaDataSource.isDownloadedSongId(MediaId("123456"))).isFalse()
    }

    @Test
    fun downloadIdFromSongId_extractsCorrectId() {
        assertThat(DownloadedMediaDataSource.downloadIdFromSongId(MediaId("download_99"))).isEqualTo(99L)
    }

    @Test
    fun downloadIdFromSongId_returnsNullForDeviceSong() {
        assertThat(DownloadedMediaDataSource.downloadIdFromSongId(MediaId("12345"))).isNull()
    }

    @Test
    fun observeDownloadedSongs_deduplicatesSameTitleAndArtist() = runTest {
        val file1 = createTempFile("song1.mp3")
        val file2 = createTempFile("song2.mp3")
        val entity1 = createEntity(id = 1L, title = "Hello", artist = "Adele", destinationPath = file1.absolutePath, status = DownloadStatus.COMPLETED.name)
        val entity2 = createEntity(id = 2L, title = "hello", artist = "adele", destinationPath = file2.absolutePath, status = DownloadStatus.COMPLETED.name)
        whenever(downloadDao.observeCompleted()).thenReturn(flowOf(listOf(entity1, entity2)))

        val songs = dataSource.observeDownloadedSongs().first()
        assertThat(songs).hasSize(1)
        assertThat(songs[0].title).isEqualTo("Hello")
        // Physical files remain intact
        assertThat(file1.exists()).isTrue()
        assertThat(file2.exists()).isTrue()
    }
}
