package com.arclune.ui.library

import android.Manifest
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Uri.parse("file:///test/library_song.mp3")

    private lateinit var context: Context
    private lateinit var fakeMusicRepo: FakeMusicRepository
    private lateinit var fakePlayback: RecordingPlaybackController
    private lateinit var permissionManager: PermissionManager

    private class RecordingPlaybackController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()

        var playCount = 0
        var playQueueCount = 0
        var lastPlayedQueue: List<Song> = emptyList()
        var lastStartIndex: Int = -1
        val setShuffleCalls = mutableListOf<Boolean>()

        override suspend fun play(song: Song) {
            playCount++
            lastPlayedQueue = listOf(song)
            lastStartIndex = 0
            _state.value = _state.value.copy(currentSong = song, isPlaying = true)
        }

        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
            playQueueCount++
            lastPlayedQueue = songs
            lastStartIndex = startIndex
            _state.value = _state.value.copy(
                currentSong = songs.getOrNull(startIndex),
                isPlaying = true
            )
        }

        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun setShuffleModeEnabled(enabled: Boolean) {
            setShuffleCalls.add(enabled)
        }
        override fun cycleRepeatMode() {}
    }

    private class FakeMusicRepository : MusicRepository {
        val songsFlow = MutableStateFlow<List<Song>>(emptyList())
        val playlistsFlow = MutableStateFlow<List<Playlist>>(emptyList())
        val favoriteIdsFlow = MutableStateFlow<Set<MediaId>>(emptySet())
        val equivalentFavIds = mutableSetOf<MediaId>()
        val playlistSongsMap = mutableMapOf<Long, MutableStateFlow<List<Song>>>()
        val failingPlaylistIds = mutableSetOf<Long>()
        val requestedPlaylistSongIds = mutableListOf<Long>()
        val renamedPlaylists = mutableListOf<Pair<Long, String>>()
        val deletedPlaylistIds = mutableListOf<Long>()

        override fun getSongs(): Flow<List<Song>> = songsFlow
        override fun getAlbums(): Flow<List<Album>> = songsFlow.map { LocalMusicSource.deriveAlbums(it) }
        override fun getArtists(): Flow<List<Artist>> = songsFlow.map { LocalMusicSource.deriveArtists(it) }
        override fun getPlaylists(): Flow<List<Playlist>> = playlistsFlow
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = playlistsFlow
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = favoriteIdsFlow
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = emptyFlow()
        override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> {
            requestedPlaylistSongIds.add(playlistId)
            if (playlistId in failingPlaylistIds) {
                return kotlinx.coroutines.flow.flow {
                    throw IllegalStateException("Simulated playlist failure for $playlistId")
                }
            }
            return playlistSongsMap.getOrPut(playlistId) { MutableStateFlow(emptyList()) }
        }
        override suspend fun isFavorite(songId: MediaId): Boolean =
            songId in favoriteIdsFlow.value || songId in equivalentFavIds
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> =
            favoriteIdsFlow.map { set -> songId in set || songId in equivalentFavIds }
        override suspend fun toggleFavorite(songId: MediaId): Boolean = true
        override suspend fun createPlaylist(name: String): Long = 1L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {
            renamedPlaylists.add(playlistId to newName)
        }
        override suspend fun deletePlaylist(playlistId: Long) {
            deletedPlaylistIds.add(playlistId)
        }
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    private class FakeDownloadRepository : DownloadRepository {
        override fun observeDownloads(): Flow<List<Download>> = flowOf(emptyList())
        override fun observeDownload(id: Long): Flow<Download?> = flowOf(null)
        override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability =
            DownloadCapability.NotDownloadable
        override suspend fun enqueue(item: DiscoveryItem): Long = 0L
        override suspend fun pause(id: Long) {}
        override suspend fun cancel(id: Long) {}
        override suspend fun retry(id: Long) {}
        override suspend fun remove(id: Long) {}
        override suspend fun clearCompleted() {}
    }

    private fun makeSong(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        source: SongSource = SongSource.DEVICE,
        durationMs: Long = 180_000L,
        trackNumber: Int = 1,
        dateAdded: Long = 100L,
        providerId: String? = null,
        providerTrackId: String? = null
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = dummyUri,
        trackNumber = trackNumber,
        dateAdded = dateAdded,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    private fun grantAudioPermission(granted: Boolean) {
        val app = ApplicationProvider.getApplicationContext<android.app.Application>()
        val shadowApp = shadowOf(app)
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (granted) shadowApp.grantPermissions(perm) else shadowApp.denyPermissions(perm)
    }

    private fun createViewModel(): LibraryViewModel {
        val dlRepo = FakeDownloadRepository()
        return LibraryViewModel(
            getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
            getPlaylistsUseCase = GetPlaylistsUseCase(fakeMusicRepo),
            localMusicSource = LocalMusicSource(emptyList()),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(fakePlayback),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            removeDownloadUseCase = RemoveDownloadUseCase(dlRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(fakeMusicRepo),
            songDownloadHelper = SongDownloadHelper(
                ObserveDownloadsUseCase(dlRepo),
                EnqueueDownloadUseCase(dlRepo)
            ),
            musicRepository = fakeMusicRepo,
            defaultDispatcher = testDispatcher
        )
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        fakeMusicRepo = FakeMusicRepository()
        fakePlayback = RecordingPlaybackController()
        permissionManager = PermissionManager(context)
        grantAudioPermission(true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun contextualPlayback_usesExactCollectionQueueForSongsDownloadsAlbumsAndArtists() = runTest(testDispatcher) {
        val s1 = makeSong("d1", "Alpha", "Queen", "Greatest Hits", trackNumber = 1)
        val s2 = makeSong("d2", "Beta", "Journey", "Greatest Hits", trackNumber = 1)
        val s3 = makeSong(
            "download_1",
            "Delta",
            "Queen",
            "Greatest Hits",
            source = SongSource.ARCLUNE_DOWNLOAD,
            trackNumber = 2
        )
        val s4 = makeSong("d3", "Gamma", "Queen", "News", trackNumber = 1)
        val s5 = makeSong(
            "download_2",
            "Epsilon",
            "Miles",
            "Kind of Blue",
            source = SongSource.ARCLUNE_DOWNLOAD,
            trackNumber = 1
        )
        fakeMusicRepo.songsFlow.value = listOf(s1, s2, s3, s4, s5)

        val vm = createViewModel()
        advanceUntilIdle()

        // 1. Songs tab -> global sorted queue at clicked position
        vm.playSong(s2)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("d1", "d2", "download_1", "download_2", "d3")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(1)

        // 2. Downloads tab -> downloads-only subset in current sort order
        vm.playDownloadedSong(s5)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("download_1", "download_2")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(1)

        // 3. Albums tab -> strictly Queen's "Greatest Hits", NOT Journey's "Greatest Hits" or "News"
        val queenAlbumId = LocalMusicSource.canonicalAlbumId(s1).value
        vm.playAlbumSong(s3, queenAlbumId)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("d1", "download_1")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(1)

        // 4. Artists tab -> strictly Queen's tracks ordered deterministically by album then trackNumber
        val queenArtistId = LocalMusicSource.canonicalArtistId("Queen").value
        vm.playArtistSong(s4, queenArtistId)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("d1", "download_1", "d3")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(2)
    }

    @Test
    fun sortOptions_reorderSongsWithoutTriggeringOrInterruptingPlayback() = runTest(testDispatcher) {
        val shortOld = makeSong("1", "Zebra", "Adele", "Beta", durationMs = 60_000L, trackNumber = 2, dateAdded = 10L)
        val longNew = makeSong("2", "Apple", "Zedd", "Alpha", durationMs = 300_000L, trackNumber = 1, dateAdded = 50L)
        fakeMusicRepo.songsFlow.value = listOf(shortOld, longNew)

        val vm = createViewModel()
        advanceUntilIdle()
        vm.playSong(shortOld)
        advanceUntilIdle()
        val initialPlayCalls = fakePlayback.playQueueCount

        vm.setSortOption(SongSortOption.DURATION)
        assertThat(vm.uiState.value.sortOption).isEqualTo(SongSortOption.DURATION)
        assertThat(vm.uiState.value.songs.map { it.id.value }).containsExactly("2", "1").inOrder()

        vm.setSortOption(SongSortOption.ARTIST)
        assertThat(vm.uiState.value.songs.map { it.id.value }).containsExactly("1", "2").inOrder()

        vm.setSortOption(SongSortOption.ALBUM)
        assertThat(vm.uiState.value.songs.map { it.id.value }).containsExactly("2", "1").inOrder()

        vm.setSortOption(SongSortOption.DATE_ADDED)
        assertThat(vm.uiState.value.songs.map { it.id.value }).containsExactly("2", "1").inOrder()

        vm.setSortOption(SongSortOption.TITLE)
        assertThat(vm.uiState.value.songs.map { it.id.value }).containsExactly("2", "1").inOrder()

        // Changing sort must never restart or mutate active playback
        assertThat(fakePlayback.playQueueCount).isEqualTo(initialPlayCalls)
        assertThat(fakePlayback.playbackState.value.currentSong?.id?.value).isEqualTo("1")
    }

    @Test
    fun emptySongsWithCuratedPlaylists_emitsEmptyStateAndRefreshChecksPermission() = runTest(testDispatcher) {
        fakeMusicRepo.playlistsFlow.value = listOf(
            Playlist(id = -101L, name = "Dil Se, For You", songCount = 12, isCurated = true)
        )
        fakeMusicRepo.songsFlow.value = emptyList()

        val vm = createViewModel()
        advanceUntilIdle()

        assertThat(vm.uiState.value.contentState).isEqualTo(LibraryContentState.Empty)

        grantAudioPermission(false)
        vm.refresh()
        assertThat(vm.uiState.value.contentState).isEqualTo(LibraryContentState.PermissionRequired)
        assertThat(vm.uiState.value.isRefreshing).isFalse()
    }

    @Test
    fun favoriteEquivalence_recognizesProviderAndCrossIdMatches() = runTest(testDispatcher) {
        val downloadedFromProvider = makeSong(
            id = "download_7",
            title = "Echo",
            source = SongSource.ARCLUNE_DOWNLOAD,
            providerId = "jamendo",
            providerTrackId = "12345"
        )
        val unrelatedSong = makeSong("99", "Other")

        // 1. Direct provider composite key (different casing)
        assertThat(
            downloadedFromProvider.matchesFavoriteIds(setOf(MediaId("JAMENDO:12345")))
        ).isTrue()
        assertThat(
            downloadedFromProvider.matchesFavoriteIds(setOf(MediaId("full:jamendo:12345")))
        ).isTrue()
        assertThat(
            downloadedFromProvider.matchesFavoriteIds(setOf(MediaId("preview:jamendo:12345")))
        ).isTrue()
        assertThat(unrelatedSong.matchesFavoriteIds(setOf(MediaId("jamendo:12345")))).isFalse()

        // 2. Repository cross-ID equivalence (e.g. saved_42 favorited prior to download_7)
        fakeMusicRepo.equivalentFavIds.add(MediaId("download_7"))
        val vm = createViewModel()
        assertThat(vm.observeIsFavorite(downloadedFromProvider.id).first()).isTrue()
        assertThat(vm.observeIsFavorite(unrelatedSong.id).first()).isFalse()
    }

    @Test
    fun libraryScreen_preservesPausedActiveTrackSelection_wiresSortUi_andShowsRefreshProgress() = runTest(testDispatcher) {
        val s1 = makeSong("1", "Zebra", durationMs = 100_000L)
        val s2 = makeSong("2", "Apple", durationMs = 300_000L)
        fakeMusicRepo.songsFlow.value = listOf(s1, s2)
        val vm = createViewModel()
        advanceUntilIdle()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            com.arclune.testing.RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(
                            viewModel = vm,
                            currentPlayingSongId = "2",
                            isPlaying = false // Paused! Must stay Selected, not invisible
                        )
                    }
                }
            ) { pump ->
                val nodes = com.arclune.testing.RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)

                // Active song "2" preserves "Selected" semantics while paused
                assertThat(
                    nodes.any {
                        it.config.getOrNull(SemanticsProperties.StateDescription) == "Selected"
                    }
                ).isTrue()

                // Sort trigger is visible and defaults to Title
                val sortTrigger = nodes.firstOrNull { node ->
                    node.findAllNodes().any { child -> child.hasText("Sort: Title") } &&
                        node.config.getOrNull(SemanticsActions.OnClick) != null
                }
                assertThat(sortTrigger).isNotNull()

                // Selecting sort via ViewModel updates visible label cleanly
                vm.setSortOption(SongSortOption.DURATION)
                pump()
                val updatedNodes = com.arclune.testing.RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)
                assertThat(updatedNodes.any { it.hasText("Sort: Duration") }).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun albumAndArtistPlayAllAndShuffle_scopeCollectionsCorrectly_withShuffleAuthority() = runTest(testDispatcher) {
        val s1 = makeSong("d1", "Alpha", "Queen", "Greatest Hits", trackNumber = 1)
        val s2 = makeSong("d2", "Beta", "Journey", "Greatest Hits", trackNumber = 1)
        val s3 = makeSong(
            "download_1",
            "Delta",
            "Queen",
            "Greatest Hits",
            source = SongSource.ARCLUNE_DOWNLOAD,
            trackNumber = 2
        )
        val s4 = makeSong("d3", "Gamma", "Queen", "News", trackNumber = 1)
        val s5 = makeSong(
            "download_2",
            "Epsilon",
            "Miles",
            "Kind of Blue",
            source = SongSource.ARCLUNE_DOWNLOAD,
            trackNumber = 1
        )
        fakeMusicRepo.songsFlow.value = listOf(s1, s2, s3, s4, s5)
        val vm = createViewModel()
        advanceUntilIdle()

        // 1. Album Play All + Shuffle (scoped strictly to Queen's Greatest Hits)
        val queenAlbumId = LocalMusicSource.canonicalAlbumId(s1).value
        vm.playAllAlbum(queenAlbumId)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("d1", "download_1")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(0)

        fakePlayback.setShuffleCalls.clear()
        vm.shuffleAlbum(queenAlbumId)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("d1", "download_1")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isIn(0..1)
        assertThat(fakePlayback.setShuffleCalls).containsExactly(true)

        // 2. Artist Play All + Shuffle (scoped strictly to Queen)
        val queenArtistId = LocalMusicSource.canonicalArtistId("Queen").value
        vm.playAllArtist(queenArtistId)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("d1", "download_1", "d3")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isEqualTo(0)

        fakePlayback.setShuffleCalls.clear()
        vm.shuffleArtist(queenArtistId)
        advanceUntilIdle()
        assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
            .containsExactly("d1", "download_1", "d3")
            .inOrder()
        assertThat(fakePlayback.lastStartIndex).isIn(0..2)
        assertThat(fakePlayback.setShuffleCalls).containsExactly(true)
    }

    @Test
    fun playlistManagement_renamesTrimsValidNames_ignoresBlank_andDeletesPlaylist() = runTest(testDispatcher) {
        val vm = createViewModel()

        vm.renamePlaylist(42L, "   ")
        advanceUntilIdle()
        assertThat(fakeMusicRepo.renamedPlaylists).isEmpty()

        vm.renamePlaylist(42L, "  Midnight Vibes  ")
        advanceUntilIdle()
        assertThat(fakeMusicRepo.renamedPlaylists).containsExactly(42L to "Midnight Vibes")

        vm.deletePlaylist(42L)
        advanceUntilIdle()
        assertThat(fakeMusicRepo.deletedPlaylistIds).containsExactly(42L)
    }

    @Test
    fun playlistCovers_derivesCollages_skipsCustomCover_andIsolatesFailures() = runTest(testDispatcher) {
        val art1 = Uri.parse("content://media/external/audio/albumart/101")
        val art2 = Uri.parse("content://media/external/audio/albumart/102")
        val healthyPlaylist = Playlist(id = 1L, name = "Roadtrip", songCount = 2)
        val failingPlaylist = Playlist(id = 2L, name = "Broken", songCount = 1)
        val customCoverPlaylist = Playlist(
            id = 3L,
            name = "Custom",
            songCount = 1,
            coverPath = "/storage/custom_cover.jpg"
        )

        fakeMusicRepo.playlistSongsMap[1L] = MutableStateFlow(
            listOf(
                makeSong("s1", "One").copy(artworkUri = art1),
                makeSong("s2", "Two").copy(artworkUri = art1),
                makeSong("s3", "Three").copy(artworkUri = art2)
            )
        )
        fakeMusicRepo.failingPlaylistIds.add(2L)
        fakeMusicRepo.playlistsFlow.value = listOf(healthyPlaylist, failingPlaylist, customCoverPlaylist)

        val vm = createViewModel()
        val coversObserved = mutableListOf<Map<Long, List<Uri>>>()
        val job = launch(testDispatcher) { vm.playlistCovers.collect { coversObserved.add(it) } }
        advanceUntilIdle()

        val latest = coversObserved.last()
        assertThat(latest[1L]).containsExactly(art1, art2).inOrder()
        assertThat(latest[2L]).isEmpty()
        assertThat(fakeMusicRepo.requestedPlaylistSongIds).doesNotContain(3L)
        job.cancel()
    }

    @Test
    fun playlistPriority_onlyCuratedPlaylists_preservesExistingOrder() = runTest(testDispatcher) {
        val c1 = Playlist(id = -101L, name = "Dil Se, For You", songCount = 12, isCurated = true)
        val c2 = Playlist(id = -102L, name = "Somewhere Between", songCount = 11, isCurated = true)
        fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora"))
        fakeMusicRepo.playlistsFlow.value = listOf(c1, c2)

        val vm = createViewModel()
        val observed = mutableListOf<List<Playlist>>()
        val job = launch(testDispatcher) { vm.playlists.collect { observed.add(it) } }
        advanceUntilIdle()

        assertThat(observed.last().map { it.id }).containsExactly(-101L, -102L).inOrder()
        assertThat(vm.uiState.value.playlists.map { it.id }).containsExactly(-101L, -102L).inOrder()
        job.cancel()
    }

    @Test
    fun playlistPriority_onlyUserCreatedPlaylists_preservesExistingOrder() = runTest(testDispatcher) {
        val u1 = Playlist(id = 10L, name = "Zebra Mix", songCount = 3, isCurated = false)
        val u2 = Playlist(id = 11L, name = "Alpha Mix", songCount = 4, isCurated = false)
        val u3 = Playlist(id = 12L, name = "Dil Se, For You", songCount = 2, isCurated = false)
        fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora"))
        fakeMusicRepo.playlistsFlow.value = listOf(u1, u2, u3)

        val vm = createViewModel()
        val observed = mutableListOf<List<Playlist>>()
        val job = launch(testDispatcher) { vm.playlists.collect { observed.add(it) } }
        advanceUntilIdle()

        assertThat(observed.last().map { it.id }).containsExactly(10L, 11L, 12L).inOrder()
        assertThat(vm.uiState.value.playlists.map { it.id }).containsExactly(10L, 11L, 12L).inOrder()
        job.cancel()
    }

    @Test
    fun playlistPriority_bothGroups_placesUserCreatedBeforeCurated() = runTest(testDispatcher) {
        val c1 = Playlist(id = -101L, name = "Dil Se, For You", songCount = 12, isCurated = true)
        val u1 = Playlist(id = 5L, name = "Gym", songCount = 8, isCurated = false)
        fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora"))
        fakeMusicRepo.playlistsFlow.value = listOf(c1, u1)

        val vm = createViewModel()
        val observed = mutableListOf<List<Playlist>>()
        val job = launch(testDispatcher) { vm.playlists.collect { observed.add(it) } }
        advanceUntilIdle()

        assertThat(observed.last().map { it.id }).containsExactly(5L, -101L).inOrder()
        assertThat(vm.uiState.value.playlists.map { it.id }).containsExactly(5L, -101L).inOrder()
        job.cancel()
    }

    @Test
    fun playlistPriority_multipleInEachGroup_preservesInternalOrderUsingIsCuratedFlagOnly() = runTest(testDispatcher) {
        val c1 = Playlist(id = -101L, name = "Dil Se, For You", songCount = 12, isCurated = true)
        val c2 = Playlist(id = -102L, name = "Somewhere Between", songCount = 11, isCurated = true)
        val c3 = Playlist(id = -103L, name = "AAA Curated", songCount = 5, isCurated = true)
        // User playlist deliberately shares a curated-sounding name to verify isCurated is authoritative
        val u1 = Playlist(id = 1L, name = "Dil Se, For You", songCount = 2, isCurated = false)
        val u2 = Playlist(id = 2L, name = "Late Night", songCount = 6, isCurated = false)
        val u3 = Playlist(id = 3L, name = "Morning Run", songCount = 4, isCurated = false)
        fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora"))
        fakeMusicRepo.playlistsFlow.value = listOf(c1, u1, c2, u2, c3, u3)

        val vm = createViewModel()
        val observed = mutableListOf<List<Playlist>>()
        val job = launch(testDispatcher) { vm.playlists.collect { observed.add(it) } }
        advanceUntilIdle()

        assertThat(observed.last().map { it.id })
            .containsExactly(1L, 2L, 3L, -101L, -102L, -103L)
            .inOrder()
        assertThat(vm.uiState.value.playlists.map { it.id })
            .containsExactly(1L, 2L, 3L, -101L, -102L, -103L)
            .inOrder()
        job.cancel()
    }

    @Test
    fun playlistPriority_emptyState_returnsEmptyList() = runTest(testDispatcher) {
        fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora"))
        fakeMusicRepo.playlistsFlow.value = emptyList()

        val vm = createViewModel()
        advanceUntilIdle()

        assertThat(LibraryViewModel.prioritizeUserPlaylists(emptyList())).isEmpty()
        assertThat(vm.playlists.value).isEmpty()
        assertThat(vm.uiState.value.playlists).isEmpty()
    }

    @Test
    fun actionFeedback_emitsConfirmationMessageAndAutoDismisses() = runTest(testDispatcher) {
        val vm = createViewModel()
        fakeMusicRepo.playlistsFlow.value = listOf(Playlist(id = 42L, name = "Roadtrip", songCount = 1))
        val job = launch(testDispatcher) { vm.playlists.collect {} }

        vm.renamePlaylist(42L, "Night Drive")
        assertThat(vm.uiState.value.feedbackMessage?.message).isEqualTo("Renamed playlist to \"Night Drive\"")

        advanceUntilIdle()
        assertThat(vm.uiState.value.feedbackMessage).isNull()

        vm.toggleFavorite(MediaId("song_1"))
        assertThat(vm.uiState.value.feedbackMessage?.message).isEqualTo("Added to Bookmarks")

        vm.dismissFeedback()
        assertThat(vm.uiState.value.feedbackMessage).isNull()
        job.cancel()
    }

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text.contains(expected) }
    }

    private fun ComponentActivity.getRootSemanticsNode(width: Int = 1080, height: Int = 2400): SemanticsNode {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        fun findRoot(v: android.view.View): androidx.compose.ui.node.RootForTest? {
            if (v is androidx.compose.ui.node.RootForTest) return v
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoot(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content)) as android.view.View
        root.requestLayout()
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(height, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as androidx.compose.ui.node.RootForTest).semanticsOwner.rootSemanticsNode
    }

    private fun SemanticsNode.findAllNodes(): List<SemanticsNode> {
        val list = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            list.add(node)
            for (c in node.children) collect(c)
        }
        collect(this)
        return list
    }
}
