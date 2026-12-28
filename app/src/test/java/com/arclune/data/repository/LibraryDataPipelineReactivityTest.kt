package com.arclune.data.repository

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.download.AuthorizedDownloadSource
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.media.MediaStoreContentObserver
import com.arclune.data.media.MediaStoreDataSource
import com.arclune.data.media.MediaStoreObserver
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class LibraryDataPipelineReactivityTest {

    private lateinit var context: Context
    private var tempDir: File? = null

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tempDir = File(
            System.getProperty("java.io.tmpdir"),
            "arclune_sliceb_${System.nanoTime()}"
        ).apply { mkdirs() }
        grantAudioPermission(true)
    }

    @After
    fun tearDown() {
        tempDir?.deleteRecursively()
    }

    private class FakeDownloadDao : DownloadDao {
        private val rows = MutableStateFlow<List<DownloadEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAll(): Flow<List<DownloadEntity>> =
            rows.map { list -> list.sortedByDescending { it.createdAt } }

        override fun observeCompleted(): Flow<List<DownloadEntity>> =
            rows.map { list -> list.filter { it.status == "COMPLETED" }.sortedByDescending { it.createdAt } }

        override fun observeById(id: Long): Flow<DownloadEntity?> =
            rows.map { list -> list.firstOrNull { it.id == id } }

        override suspend fun getById(id: Long): DownloadEntity? =
            rows.value.firstOrNull { it.id == id }

        override suspend fun findByProviderItem(provider: String, providerItemId: String): DownloadEntity? =
            rows.value.firstOrNull {
                it.provider.equals(provider, ignoreCase = true) && it.providerItemId == providerItemId
            }

        override suspend fun insert(entity: DownloadEntity): Long {
            val assignedId = if (entity.id == 0L) nextId++ else {
                nextId = maxOf(nextId, entity.id + 1L)
                entity.id
            }
            val saved = entity.copy(id = assignedId)
            rows.value = rows.value.filterNot { it.id == assignedId } + saved
            return assignedId
        }

        override suspend fun upsert(entity: DownloadEntity): Long = insert(entity)

        override suspend fun updateStatus(id: Long, status: String, updatedAt: Long) {
            rows.value = rows.value.map {
                if (it.id == id) it.copy(status = status, updatedAt = updatedAt) else it
            }
        }

        override suspend fun updateProgress(
            id: Long,
            status: String,
            progress: Int,
            downloadedBytes: Long,
            totalBytes: Long?,
            updatedAt: Long
        ) {
            rows.value = rows.value.map {
                if (it.id == id) {
                    it.copy(
                        status = status,
                        progress = progress,
                        downloadedBytes = downloadedBytes,
                        totalBytes = totalBytes,
                        updatedAt = updatedAt
                    )
                } else {
                    it
                }
            }
        }

        override suspend fun updateFailed(id: Long, status: String, error: String?, updatedAt: Long) {
            rows.value = rows.value.map {
                if (it.id == id) it.copy(status = status, errorMessage = error, updatedAt = updatedAt) else it
            }
        }

        override suspend fun updateCompleted(
            id: Long,
            status: String,
            path: String?,
            localAudioUri: String?,
            localArtworkUri: String?,
            isDownloaded: Boolean,
            totalBytes: Long?,
            updatedAt: Long
        ) {
            rows.value = rows.value.map {
                if (it.id == id) {
                    it.copy(
                        status = status,
                        destinationPath = path,
                        localAudioUri = localAudioUri,
                        localArtworkUri = localArtworkUri,
                        isDownloaded = isDownloaded,
                        progress = 100,
                        downloadedBytes = totalBytes ?: it.downloadedBytes,
                        totalBytes = totalBytes,
                        updatedAt = updatedAt
                    )
                } else {
                    it
                }
            }
        }

        override suspend fun delete(id: Long) {
            rows.value = rows.value.filterNot { it.id == id }
        }

        override suspend fun clearAll() {
            rows.value = emptyList()
        }

        override suspend fun count(): Int = rows.value.size

        override suspend fun getByStatuses(statuses: List<String>): List<DownloadEntity> =
            rows.value.filter { it.status in statuses }.sortedBy { it.createdAt }
    }

    private fun grantAudioPermission(granted: Boolean) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val shadowApp = shadowOf(app)
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (granted) shadowApp.grantPermissions(perm) else shadowApp.denyPermissions(perm)
    }

    private fun createAudioFile(name: String): File =
        File(tempDir!!, name).apply { writeBytes("audio-payload".toByteArray()) }

    @Test
    fun downloadProgressStorm_doesNotReEmitLibrarySongs_whileDownloadUiRemainsReactive() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dao = FakeDownloadDao()
        val downloadedSource = DownloadedMediaDataSource(dao, dispatcher)
        val downloadRepo = DownloadRepositoryImpl(
            downloadDao = dao,
            authorizedDownloadSource = Mockito.mock(AuthorizedDownloadSource::class.java),
            context = context,
            workManager = Mockito.mock(WorkManager::class.java),
            ioDispatcher = dispatcher
        )

        val existingFile = createAudioFile("existing.mp3")
        val existingCompleted = DownloadEntity(
            id = 1L,
            provider = "jamendo",
            providerItemId = "t1",
            title = "Completed Song",
            artist = "Artist One",
            durationMs = 180_000L,
            destinationPath = existingFile.absolutePath,
            localAudioUri = "file://${existingFile.absolutePath}",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name,
            progress = 100,
            createdAt = 100L
        )
        dao.insert(existingCompleted)

        val localSource = LocalMusicSource(
            mediaStoreDataSource = null,
            initialSongs = emptyList(),
            mediaStoreObserver = null,
            ioDispatcher = dispatcher
        )
        val savedSource = Mockito.mock(SavedProviderTrackDataSource::class.java)
        whenever(savedSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))
        val favoriteDao = Mockito.mock(FavoriteDao::class.java)
        val playlistDao = Mockito.mock(PlaylistDao::class.java)
        val playlistSongDao = Mockito.mock(PlaylistSongDao::class.java)
        val historyDao = Mockito.mock(HistoryDao::class.java)

        val musicRepo = MusicRepositoryImpl(
            localMusicSource = localSource,
            downloadedMediaDataSource = downloadedSource,
            savedProviderTrackDataSource = savedSource,
            favoriteDao = favoriteDao,
            playlistDao = playlistDao,
            playlistSongDao = playlistSongDao,
            historyDao = historyDao,
            curatedSource = com.arclune.data.curated.CuratedPlaylistDataSource.empty(),
            defaultDispatcher = dispatcher,
            ioDispatcher = dispatcher
        )

        val librarySongEmissions = mutableListOf<List<Song>>()
        val downloadUiEmissions = mutableListOf<Int>()

        val libJob = launch(dispatcher) { musicRepo.getSongs().collect { librarySongEmissions.add(it) } }
        val dlJob = launch(dispatcher) {
            downloadRepo.observeDownloads().collect { list ->
                val activeProgress = list.firstOrNull { it.id == 2L }?.progress
                if (activeProgress != null) downloadUiEmissions.add(activeProgress)
            }
        }
        advanceUntilIdle()

        val initialLibCount = librarySongEmissions.size
        assertThat(librarySongEmissions.last().map { it.title }).containsExactly("Completed Song")

        // Insert a QUEUED active download and simulate 25 progress ticks.
        val pendingFile = createAudioFile("incoming.mp3")
        val activeId = dao.insert(
            DownloadEntity(
                id = 2L,
                provider = "jamendo",
                providerItemId = "t2",
                title = "Incoming Track",
                artist = "Artist Two",
                durationMs = 200_000L,
                destinationPath = pendingFile.absolutePath,
                localAudioUri = "file://${pendingFile.absolutePath}",
                isDownloaded = false,
                status = DownloadStatus.QUEUED.name,
                progress = 0,
                createdAt = 200L
            )
        )
        advanceUntilIdle()

        for (pct in 1..25) {
            dao.updateProgress(
                id = activeId,
                status = DownloadStatus.DOWNLOADING.name,
                progress = pct,
                downloadedBytes = pct * 1024L,
                totalBytes = 100 * 1024L,
                updatedAt = pct.toLong()
            )
            advanceUntilIdle()
        }

        // Download UI saw active progress ticks; library songs did NOT re-emit once.
        assertThat(downloadUiEmissions).containsAtLeast(0, 1, 25)
        assertThat(librarySongEmissions).hasSize(initialLibCount)

        // Transitioning DOWNLOADING -> COMPLETED propagates to library immediately.
        dao.updateCompleted(
            id = activeId,
            status = DownloadStatus.COMPLETED.name,
            path = pendingFile.absolutePath,
            localAudioUri = "file://${pendingFile.absolutePath}",
            localArtworkUri = null,
            isDownloaded = true,
            totalBytes = pendingFile.length(),
            updatedAt = 999L
        )
        advanceUntilIdle()
        assertThat(librarySongEmissions).hasSize(initialLibCount + 1)
        assertThat(librarySongEmissions.last().map { it.title })
            .containsExactly("Incoming Track", "Completed Song")

        // Deleting completed row propagates removal cleanly.
        dao.delete(activeId)
        advanceUntilIdle()
        assertThat(librarySongEmissions).hasSize(initialLibCount + 2)
        assertThat(librarySongEmissions.last().map { it.title }).containsExactly("Completed Song")

        libJob.cancel()
        dlJob.cancel()
    }

    @Test
    fun completedDownloadMetadataChange_propagatesImmediately() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dao = FakeDownloadDao()
        val downloadedSource = DownloadedMediaDataSource(dao, dispatcher)

        val audioFile = createAudioFile("meta.mp3")
        val entity = DownloadEntity(
            id = 10L,
            provider = "jamendo",
            providerItemId = "m10",
            title = "Original Title",
            artist = "Artist",
            durationMs = 150_000L,
            destinationPath = audioFile.absolutePath,
            localAudioUri = "file://${audioFile.absolutePath}",
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name,
            progress = 100
        )
        dao.insert(entity)

        val emissions = mutableListOf<List<Song>>()
        val job = launch(dispatcher) {
            downloadedSource.observeDownloadedSongs().collect { emissions.add(it) }
        }
        advanceUntilIdle()
        assertThat(emissions.last().single().title).isEqualTo("Original Title")

        dao.upsert(entity.copy(title = "Updated Title"))
        advanceUntilIdle()
        assertThat(emissions).hasSize(2)
        assertThat(emissions.last().single().title).isEqualTo("Updated Title")

        job.cancel()
    }

    @Test
    fun localMusicSource_debouncesExternalObserverBurst_andSharesSingleSubscription() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val song1 = Song(
            id = MediaId("1"),
            title = "Initial Track",
            artist = "Artist",
            album = "Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("content://media/external/audio/media/1")
        )
        val song2 = song1.copy(id = MediaId("2"), title = "Externally Added")

        val mediaStore = Mockito.mock(MediaStoreDataSource::class.java)
        whenever(mediaStore.querySongs())
            .thenReturn(listOf(song1))
            .thenReturn(listOf(song1, song2))

        val activeSubscriptions = AtomicInteger(0)
        val signalFlow = MutableSharedFlow<Unit>(
            extraBufferCapacity = 16,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        val fakeObserver = object : MediaStoreObserver {
            override fun observeAudioChanges(): Flow<Unit> = kotlinx.coroutines.flow.flow {
                activeSubscriptions.incrementAndGet()
                try {
                    signalFlow.collect { emit(Unit) }
                } finally {
                    activeSubscriptions.decrementAndGet()
                }
            }
        }

        val source = LocalMusicSource(
            mediaStoreDataSource = mediaStore,
            initialSongs = null,
            mediaStoreObserver = fakeObserver,
            ioDispatcher = dispatcher,
            observerDebounceMs = 500L
        )

        val collectorA = mutableListOf<List<Song>>()
        val collectorB = mutableListOf<List<Song>>()
        val jobA = launch(dispatcher) { source.observeSongs().collect { collectorA.add(it) } }
        val jobB = launch(dispatcher) { source.observeSongs().collect { collectorB.add(it) } }
        advanceUntilIdle()

        // Two collectors share ONE upstream MediaStore observer subscription and ONE initial scan.
        assertThat(activeSubscriptions.get()).isEqualTo(1)
        verify(mediaStore, times(1)).querySongs()
        assertThat(collectorA.last().map { it.title }).containsExactly("Initial Track")

        // Burst of 5 external MediaStore notifications within 400ms must coalesce into 1 rescan.
        repeat(5) {
            signalFlow.tryEmit(Unit)
            advanceTimeBy(100L)
            runCurrent()
        }
        verify(mediaStore, times(1)).querySongs() // Still inside 500ms debounce window

        advanceTimeBy(500L)
        advanceUntilIdle()

        verify(mediaStore, times(2)).querySongs()
        assertThat(collectorA.last().map { it.title }).containsExactly("Initial Track", "Externally Added")
        assertThat(collectorB.last().map { it.title }).containsExactly("Initial Track", "Externally Added")

        jobA.cancel()
        advanceUntilIdle()
        assertThat(activeSubscriptions.get()).isEqualTo(1) // Still 1 active collector (B)

        jobB.cancel()
        advanceUntilIdle()
        assertThat(activeSubscriptions.get()).isEqualTo(0) // Observer unregistered cleanly
    }

    @Test
    fun mediaStoreContentObserver_respectsPermissionAndLifecycleCleanup() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val shadowResolver = shadowOf(context.contentResolver)
        val observer = MediaStoreContentObserver(context, PermissionManager(context))

        val events = mutableListOf<Unit>()
        val job = launch(dispatcher) { observer.observeAudioChanges().collect { events.add(it) } }
        advanceUntilIdle()

        val registeredObservers = shadowResolver.getContentObservers(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)
        assertThat(registeredObservers).hasSize(1)

        // When audio permission is denied, notifications are ignored safely.
        grantAudioPermission(false)
        registeredObservers.first().onChange(false)
        advanceUntilIdle()
        assertThat(events).isEmpty()

        // When granted, notifications propagate.
        grantAudioPermission(true)
        registeredObservers.first().onChange(false)
        advanceUntilIdle()
        assertThat(events).hasSize(1)

        // Cancelling the collector unregisters the observer completely.
        job.cancel()
        advanceUntilIdle()
        assertThat(shadowResolver.getContentObservers(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI)).isEmpty()
    }
}
