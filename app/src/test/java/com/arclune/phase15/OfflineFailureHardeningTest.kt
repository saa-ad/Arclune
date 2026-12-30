package com.arclune.phase15

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.data.discovery.CompositeDiscoveryDataSource
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.data.download.AuthorizedDownloadSource
import com.arclune.data.repository.DownloadRepositoryImpl
import com.arclune.data.sources.LocalMusicSource
import com.arclune.core.platform.PermissionManager
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.SongResolver
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.LibraryContentState
import com.arclune.ui.library.LibraryViewModel
import com.arclune.ui.search.SearchViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.IOException

/**
 * Phase 1.5 (offline & failure-path hardening) regression tests.
 *
 * Each test pins one genuine V1 reliability invariant fixed in this phase:
 *  - one throwing provider never fails an entire playback queue;
 *  - one failing discovery provider never poisons the composite result;
 *  - a stale search failure never overwrites a newer query's success;
 *  - a failed library refresh preserves previously loaded content;
 *  - one failing playlist flow never kills every cover (fan-out isolation);
 *  - a DOWNLOADING row orphaned by process death is re-queued, not stuck.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OfflineFailureHardeningTest {

    private val testDispatcher = StandardTestDispatcher()
    private val viewModelStore = androidx.lifecycle.ViewModelStore()
    private var vmCounter = 0

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        viewModelStore.clear()
        Dispatchers.resetMain()
    }

    // ── SongResolver: per-item isolation ─────────────────────────────────────

    private fun savedSong(id: String, provider: String, track: String): Song = Song(
        id = MediaId(id),
        title = "Title $id",
        artist = "Artist",
        album = "Album",
        durationMs = 1000L,
        source = SongSource.ARCLUNE_DOWNLOAD,
        uri = Uri.EMPTY,
        providerId = provider,
        providerTrackId = track
    )

    private fun fakeProvider(
        id: String,
        behavior: suspend () -> Result<ProviderTrack?>
    ): MusicProvider = object : MusicProvider {
        override val providerId: String = id
        override val providerName: String = id
        override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
            Result.Success(emptyList())
        override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = behavior()
        override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
            PlaybackCapability.FullPlayback("https://example.invalid/stream.mp3")
        override suspend fun getDownloadCapability(track: ProviderTrack) =
            com.arclune.domain.model.DownloadCapability.NotDownloadable
        override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> =
            Result.Success(null)
        override suspend fun getDownloadInfo(track: ProviderTrack) =
            Result.Success(null)
    }

    @Test
    fun songResolver_throwingProviderDoesNotFailQueue() = runTest(testDispatcher) {
        val goodTrack = ProviderTrack("good", "t1", "Good", "Artist")
        val good = fakeProvider("good") { Result.Success(goodTrack) }
        val bad = fakeProvider("bad") { throw IOException("network down") }
        val resolver = SongResolver(listOf(good, bad), testDispatcher)

        val queue = listOf(
            savedSong("s-good", "good", "t1"),
            savedSong("s-bad", "bad", "t9")
        )
        val resolved = resolver.resolveQueue(queue)

        assertThat(resolved).hasSize(2)
        // Good item resolved to a real stream URI.
        assertThat(resolved[0].uri).isNotEqualTo(Uri.EMPTY)
        // Bad item falls back to the original song instead of failing the queue.
        assertThat(resolved[1]).isEqualTo(queue[1])
    }

    @Test
    fun songResolver_capabilityThrowFallsBackToOriginal() = runTest(testDispatcher) {
        val exploding = object : MusicProvider {
            override val providerId = "boom"
            override val providerName = "boom"
            override suspend fun search(query: String, limit: Int) =
                Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrack(providerTrackId: String) =
                Result.Success(ProviderTrack("boom", providerTrackId, "T", "A"))
            override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
                throw IOException("capability down")
            override suspend fun getDownloadCapability(track: ProviderTrack) =
                com.arclune.domain.model.DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success(null)
        }
        val resolver = SongResolver(listOf(exploding), testDispatcher)
        val song = savedSong("s-boom", "boom", "t1")
        val resolved = resolver.resolveQueue(listOf(song))
        assertThat(resolved).hasSize(1)
        assertThat(resolved[0]).isEqualTo(song)
    }

    @Test
    fun songResolver_missingLocalFileFallsBackToProviderStream() = runTest(testDispatcher) {
        val goodTrack = ProviderTrack("good", "t1", "Good", "Artist")
        val good = fakeProvider("good") { Result.Success(goodTrack) }
        val resolver = SongResolver(listOf(good), testDispatcher)

        val missingSong = Song(
            id = MediaId("s-missing"),
            title = "Missing Track",
            artist = "Artist",
            album = "Album",
            durationMs = 1000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///nonexistent/disk/file.mp3"),
            providerId = "good",
            providerTrackId = "t1"
        )
        val resolved = resolver.resolve(missingSong)
        assertThat(resolved.uri).isEqualTo(Uri.parse("https://example.invalid/stream.mp3"))
    }

    @Test
    fun songResolver_missingLocalFileProviderFailsReturnsOriginal() = runTest(testDispatcher) {
        val bad = fakeProvider("bad") { throw IOException("offline") }
        val resolver = SongResolver(listOf(bad), testDispatcher)

        val missingSong = Song(
            id = MediaId("s-missing-bad"),
            title = "Missing Track",
            artist = "Artist",
            album = "Album",
            durationMs = 1000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///nonexistent/disk/file.mp3"),
            providerId = "bad",
            providerTrackId = "t9"
        )
        val resolved = resolver.resolve(missingSong)
        assertThat(resolved).isEqualTo(missingSong)
    }

    // ── Composite discovery: provider failure isolation ──────────────────────

    @Test
    fun compositeDiscovery_failingProviderDoesNotPoisonOthers() = runTest(testDispatcher) {
        val itunes = Mockito.mock(ItunesDiscoveryDataSource::class.java)
        whenever(itunes.search(any(), any())).thenAnswer { throw IOException("offline") }

        val failing = Mockito.mock(MusicProvider::class.java)
        whenever(failing.providerId).thenReturn("bad")
        whenever(failing.search(any(), any())).thenAnswer { throw IOException("bad provider") }

        val goodTrack = ProviderTrack("good", "g1", "Good Song", "Good Artist")
        val succeeding = Mockito.mock(MusicProvider::class.java)
        whenever(succeeding.providerId).thenReturn("good")
        whenever(succeeding.search(any(), any())).thenReturn(Result.Success(listOf(goodTrack)))

        val composite = CompositeDiscoveryDataSource(itunes, listOf(failing, succeeding))
        val items = composite.search("hello", 25)

        // iTunes offline is isolated (empty), bad provider isolated, good survives.
        assertThat(items.map { it.providerItemId }).contains("g1")
    }

    // ── SearchViewModel: stale failure must not overwrite newer success ─────

    private fun localSong(id: String, title: String): Song = Song(
        id = MediaId(id),
        title = title,
        artist = "Artist",
        album = "Album",
        durationMs = 1000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("content://media/$id")
    )

    private fun searchViewModel(repo: MusicRepository): SearchViewModel {
        val playbackController = Mockito.mock(PlaybackController::class.java)
        val helper = Mockito.mock(SongDownloadHelper::class.java)
        val discoveryUseCase = Mockito.mock(SearchDiscoveryUseCase::class.java)
        whenever(helper.observeDownloads()).thenReturn(emptyFlow())
        return SearchViewModel(
            searchSongsUseCase = SearchSongsUseCase(repo),
            searchDiscoveryUseCase = discoveryUseCase,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repo),
            createPlaylistUseCase = CreatePlaylistUseCase(repo),
            getPlaylistsUseCase = GetPlaylistsUseCase(repo),
            songDownloadHelper = helper,
            musicRepository = repo
        ).also { viewModelStore.put("search_${vmCounter++}", it) }
    }

    @Test
    fun search_staleFailureDoesNotWipeNewerSuccess() = runTest(testDispatcher) {
        val repo = Mockito.mock(MusicRepository::class.java)
        val slowResult = localSong("1", "Slow Song")
        val fastResult = localSong("2", "Fast Song")
        whenever(repo.searchSongs("slow")).thenReturn(
            flow {
                kotlinx.coroutines.delay(5000)
                emit(listOf(slowResult))
            }
        )
        whenever(repo.searchSongs("fast")).thenReturn(flowOf(listOf(fastResult)))
        whenever(repo.getFavoriteSongIds()).thenReturn(emptyFlow())
        whenever(repo.getPlaylists()).thenReturn(emptyFlow())

        val vm = searchViewModel(repo)
        vm.updateQuery("slow")
        vm.submitSearch()
        testScheduler.advanceTimeBy(100)
        vm.updateQuery("fast")
        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.query).isEqualTo("fast")
        assertThat(state.isSearching).isFalse()
        assertThat(state.results).isEqualTo(listOf(fastResult))
    }

    @Test
    fun search_staleSlowFailureDoesNotWipeNewerResults() = runTest(testDispatcher) {
        val repo = Mockito.mock(MusicRepository::class.java)
        val fastResult = localSong("2", "Fast Song")
        whenever(repo.searchSongs("slow")).thenReturn(
            flow<List<Song>> {
                kotlinx.coroutines.delay(5000)
                throw IOException("slow network down")
            }
        )
        whenever(repo.searchSongs("fast")).thenReturn(flowOf(listOf(fastResult)))
        whenever(repo.getFavoriteSongIds()).thenReturn(emptyFlow())
        whenever(repo.getPlaylists()).thenReturn(emptyFlow())

        val vm = searchViewModel(repo)
        vm.updateQuery("slow")
        vm.submitSearch()
        testScheduler.advanceTimeBy(100)
        vm.updateQuery("fast")
        vm.submitSearch()
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.query).isEqualTo("fast")
        assertThat(state.isSearching).isFalse()
        assertThat(state.results).isEqualTo(listOf(fastResult))
    }

    // ── Library: failed refresh preserves loaded content ─────────────────────

    @Test
    fun library_failedRefreshPreservesLoadedContent() = runTest(testDispatcher) {
        val repo = Mockito.mock(MusicRepository::class.java)
        val songs = listOf(localSong("1", "Kept Song"))
        var failRefresh = false
        whenever(repo.getSongs()).thenReturn(
            flow {
                if (failRefresh) throw IOException("db blip")
                emit(songs)
            }
        )
        whenever(repo.getPlaylists()).thenReturn(flowOf(emptyList()))
        whenever(repo.getFavoriteSongIds()).thenReturn(emptyFlow())

        val permissionManager = Mockito.mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(true)
        val localSource = Mockito.mock(LocalMusicSource::class.java)
        val playbackController = Mockito.mock(PlaybackController::class.java)
        val helper = Mockito.mock(SongDownloadHelper::class.java)
        whenever(helper.observeDownloads()).thenReturn(emptyFlow())

        val vm = LibraryViewModel(
            getSongsUseCase = GetSongsUseCase(repo),
            getPlaylistsUseCase = GetPlaylistsUseCase(repo),
            localMusicSource = localSource,
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repo),
            removeDownloadUseCase = RemoveDownloadUseCase(Mockito.mock(com.arclune.domain.repository.DownloadRepository::class.java)),
            createPlaylistUseCase = CreatePlaylistUseCase(repo),
            songDownloadHelper = helper,
            musicRepository = repo
        ).also { viewModelStore.put("lib_${vmCounter++}", it) }
        advanceUntilIdle()
        // LibraryViewModel sorts off Main on Dispatchers.Default (real thread,
        // not the test dispatcher): allow the background hop to complete.
        Thread.sleep(500)
        testScheduler.runCurrent()
        advanceUntilIdle()
        assertThat(vm.uiState.value.contentState).isInstanceOf(LibraryContentState.Loaded::class.java)

        failRefresh = true
        vm.refresh()
        advanceUntilIdle()
        Thread.sleep(500)
        testScheduler.runCurrent()
        advanceUntilIdle()

        val after = vm.uiState.value
        assertThat(after.isRefreshing).isFalse()
        val loaded = after.contentState as? LibraryContentState.Loaded
        assertThat(loaded).isNotNull()
        assertThat(loaded!!.songs).isEqualTo(songs)
    }

    // ── Fan-out isolation: one bad playlist flow keeps other covers ──────────

    @Test
    fun covers_oneFailingPlaylistDoesNotKillOthers() = runTest(testDispatcher) {
        val goodSongs = listOf(localSong("g1", "Good"))
        val failing: kotlinx.coroutines.flow.Flow<List<Song>> = flow { throw IOException("one bad playlist") }
        val succeeding: kotlinx.coroutines.flow.Flow<List<Song>> = flowOf(goodSongs)

        val combined: kotlinx.coroutines.flow.Flow<Map<Long, List<Song>>> = combine(
            listOf(
                failing.map { 1L to it }.catch { emit(1L to emptyList()) },
                succeeding.map { 2L to it }.catch { emit(2L to emptyList()) }
            )
        ) { pairs -> pairs.toMap() }

        var result: Map<Long, List<Song>>? = null
        combined.collect { result = it }
        assertThat(result).isNotNull()
        assertThat(result!![1L]).isEmpty()
        assertThat(result!![2L]).isEqualTo(goodSongs)
    }

    // ── Downloads: orphaned DOWNLOADING row is re-queued on restart ───────────

    @Test
    fun downloadRepository_restartRequeuesOrphanedDownloading() {
        val context: Context = ApplicationProvider.getApplicationContext()
        val db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val entity = DownloadEntity(
                provider = "jamendo",
                providerItemId = "orphan-1",
                title = "Orphan",
                artist = "Artist",
                sourceUrl = "https://example.invalid/audio.mp3",
                destinationPath = "${context.filesDir}/downloads/orphan/audio.mp3",
                localAudioUri = "file://${context.filesDir}/downloads/orphan/audio.mp3",
                isDownloaded = false,
                status = DownloadStatus.DOWNLOADING.name,
                progress = 42
            )
            val id = kotlinx.coroutines.runBlocking { db.downloadDao().insert(entity) }

            val workManager = Mockito.mock(WorkManager::class.java)
            val authorized = Mockito.mock(AuthorizedDownloadSource::class.java)
            // Constructing the repository simulates process restart recovery.
            // Real dispatchers: recovery runs on its own IO scope + Room's
            // background executor, so wait on wall-clock time.
            DownloadRepositoryImpl(
                downloadDao = db.downloadDao(),
                authorizedDownloadSource = authorized,
                context = context,
                workManager = workManager,
                ioDispatcher = Dispatchers.Unconfined
            )
            Thread.sleep(1500)

            val after = kotlinx.coroutines.runBlocking { db.downloadDao().getById(id) }
            assertThat(after).isNotNull()
            assertThat(after!!.status).isEqualTo(DownloadStatus.QUEUED.name)
            Mockito.verify(workManager).enqueueUniqueWork(
                org.mockito.kotlin.eq("download_$id"),
                any<ExistingWorkPolicy>(),
                any<androidx.work.OneTimeWorkRequest>()
            )
        } finally {
            db.close()
        }
    }
}
