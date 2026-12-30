package com.arclune.ui.library

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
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
import com.arclune.domain.model.DownloadStatus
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
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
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
import kotlin.math.abs

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibraryScreenUiTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Uri.parse("file:///test/library_song.mp3")

    private lateinit var context: Context
    private lateinit var fakeMusicRepo: FakeMusicRepository
    private lateinit var fakeDownloadRepo: FakeDownloadRepository
    private lateinit var fakePlayback: RecordingPlaybackController
    private lateinit var permissionManager: PermissionManager

    private class RecordingPlaybackController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()

        var lastPlayedQueue: List<Song> = emptyList()
        var lastStartIndex: Int = -1
        val shuffleEnabledCalls = mutableListOf<Boolean>()

        override suspend fun play(song: Song) {
            lastPlayedQueue = listOf(song)
            lastStartIndex = 0
        }

        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {
            lastPlayedQueue = songs
            lastStartIndex = startIndex
        }

        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun setShuffleModeEnabled(enabled: Boolean) {
            shuffleEnabledCalls.add(enabled)
        }
        override fun cycleRepeatMode() {}
    }

    private class FakeMusicRepository : MusicRepository {
        val songsFlow = MutableStateFlow<List<Song>>(emptyList())
        val playlistsFlow = MutableStateFlow<List<Playlist>>(emptyList())
        val favoriteIdsFlow = MutableStateFlow<Set<MediaId>>(emptySet())
        val playlistSongs = mutableMapOf<Long, List<Song>>()
        val renamedPlaylists = mutableListOf<Pair<Long, String>>()
        val deletedPlaylistIds = mutableListOf<Long>()
        var failSongs = false
        var delaySongs = false

        override fun getSongs(): Flow<List<Song>> = when {
            failSongs -> flow { throw IllegalStateException("Disk read failure") }
            delaySongs -> flow { awaitCancellation() }
            else -> songsFlow
        }

        override fun getAlbums(): Flow<List<Album>> = songsFlow.map { LocalMusicSource.deriveAlbums(it) }
        override fun getArtists(): Flow<List<Artist>> = songsFlow.map { LocalMusicSource.deriveArtists(it) }
        override fun getPlaylists(): Flow<List<Playlist>> = playlistsFlow
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = playlistsFlow
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = favoriteIdsFlow
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = emptyFlow()
        override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> =
            MutableStateFlow(playlistSongs[playlistId].orEmpty())
        override suspend fun isFavorite(songId: MediaId): Boolean = songId in favoriteIdsFlow.value
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = favoriteIdsFlow.map { songId in it }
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
        val downloadsFlow = MutableStateFlow<List<Download>>(emptyList())
        override fun observeDownloads(): Flow<List<Download>> = downloadsFlow
        override fun observeDownload(id: Long): Flow<Download?> = MutableStateFlow(null)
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
        trackNumber: Int = 1
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = dummyUri,
        trackNumber = trackNumber
    )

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

    private fun createViewModel(): LibraryViewModel = LibraryViewModel(
        getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
        getPlaylistsUseCase = GetPlaylistsUseCase(fakeMusicRepo),
        localMusicSource = LocalMusicSource(emptyList()),
        permissionManager = permissionManager,
        playSongUseCase = PlaySongUseCase(fakePlayback),
        toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
        addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
        removeDownloadUseCase = RemoveDownloadUseCase(fakeDownloadRepo),
        createPlaylistUseCase = CreatePlaylistUseCase(fakeMusicRepo),
        songDownloadHelper = SongDownloadHelper(
            ObserveDownloadsUseCase(fakeDownloadRepo),
            EnqueueDownloadUseCase(fakeDownloadRepo)
        ),
        musicRepository = fakeMusicRepo,
        defaultDispatcher = testDispatcher
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        fakeMusicRepo = FakeMusicRepository()
        fakeDownloadRepo = FakeDownloadRepository()
        fakePlayback = RecordingPlaybackController()
        permissionManager = PermissionManager(context)
        grantAudioPermission(true)
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun hubCardsAndPlaylistsRail_displayLiveCounts_andInvokeNavigationCallbacks() {
        val song = makeSong("1", "Aurora", "Kiasmos", "Blurred")
        fakeMusicRepo.songsFlow.value = listOf(song)
        fakeMusicRepo.favoriteIdsFlow.value = setOf(MediaId("1"), MediaId("2"))
        fakeMusicRepo.playlistsFlow.value = listOf(
            Playlist(id = 42L, name = "Late Night", songCount = 7, isCurated = false)
        )
        fakeMusicRepo.playlistSongs[42L] = listOf(song)

        val vm = createViewModel()
        var openedFavorites = false
        var openedPlaylists = false
        var openedPlaylistDetailId: Long? = null
        var openedSearch = false

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false,
                            onNavigateToSearch = { openedSearch = true },
                            onNavigateToFavorites = { openedFavorites = true },
                            onNavigateToPlaylists = { openedPlaylists = true },
                            onNavigateToPlaylistDetail = { openedPlaylistDetailId = it }
                        )
                    }
                }
            ) { pump ->
                assertThat(activity.allNodes().any { it.hasText("2 saved items") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("1 playlist") }).isTrue()

                activity.clickNodeWithText("Bookmarks")
                pump()
                assertThat(openedFavorites).isTrue()

                activity.clickNodeWithText("1 playlist")
                pump()
                assertThat(openedPlaylists).isTrue()

                openedPlaylists = false
                activity.clickNodeWithText("See All")
                pump()
                assertThat(openedPlaylists).isTrue()

                activity.clickNodeWithText("Late Night")
                pump()
                assertThat(openedPlaylistDetailId).isEqualTo(42L)

                activity.clickNodeWithContentDescription("Search Library")
                pump()
                assertThat(openedSearch).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun songsCollection_omitsRootPlayShuffle_supportsTapPlaySortOverflowAndLongPress_withAccessibleBounds() {
        val s1 = makeSong("1", "Alpha", "Artist A", "Album A")
        val s2 = makeSong("2", "Zeta", "Artist B", "Album B")
        fakeMusicRepo.songsFlow.value = listOf(s1, s2)
        val vm = createViewModel()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(
                            viewModel = vm,
                            currentPlayingSongId = "2",
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                // Root-level Play / Shuffle pills are removed; primary action is tapping a song
                assertThat(activity.allNodes().any { it.hasExactText("Play") }).isFalse()
                assertThat(activity.allNodes().any { it.hasExactText("Shuffle") }).isFalse()
                assertThat(activity.allNodes().any { it.hasExactText("2 tracks") }).isTrue()

                // Tapping song row plays contextual sorted Songs queue at clicked index
                activity.clickNodeWithText("Alpha")
                pump()
                assertThat(fakePlayback.lastPlayedQueue.map { it.id.value }).containsExactly("1", "2").inOrder()
                assertThat(fakePlayback.lastStartIndex).isEqualTo(0)

                // Sort trigger exists and is clickable; ViewModel sort option updates visible label
                assertThat(activity.findClickableNodeContainingText("Sort: Title")).isNotNull()
                vm.setSortOption(SongSortOption.ARTIST)
                pump()
                assertThat(activity.allNodes().any { it.hasText("Sort: Artist") }).isTrue()

                // Paused active row retains Selected semantics
                assertThat(
                    activity.allNodes().any {
                        it.config.getOrNull(SemanticsProperties.StateDescription) == "Selected"
                    }
                ).isTrue()

                // MoreVert overflow and row long-press semantics remain intact
                val moreNode = activity.findNodeByContentDescription("More options for Alpha")
                assertThat(moreNode).isNotNull()

                val songZetaNode = activity.allNodes().firstOrNull { node ->
                    node.findAllNodes().any { it.hasText("Zeta") } &&
                        node.config.getOrNull(SemanticsActions.OnLongClick) != null
                }
                assertThat(songZetaNode).isNotNull()

                // Touch height >= 48dp verified on Filter chip
                val density = activity.resources.displayMetrics.density
                val songsChip = activity.findNodeByContentDescription("Songs, 2")!!
                assertThat(songsChip.boundsInRoot.height / density).isAtLeast(48f)
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun quickPlaylistRail_longPressOpensSharedContextMenu_forUserAndCuratedPlaylists() {
        val userPlaylist = Playlist(id = 42L, name = "Late Night", songCount = 7, isCurated = false)
        val curatedPlaylist = Playlist(id = -102L, name = "Somewhere Between", songCount = 5, isCurated = true)
        fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora", "Kiasmos", "Blurred"))
        fakeMusicRepo.playlistsFlow.value = listOf(userPlaylist, curatedPlaylist)
        val vm = createViewModel()
        var openedPlaylistId: Long? = null

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false,
                            onNavigateToPlaylistDetail = { openedPlaylistId = it }
                        )
                    }
                }
            ) { pump ->
                // Long-pressing user playlist opens shared context menu with full management options
                val userCard = activity.findLongClickableNodeContainingText("Late Night")
                assertThat(userCard).isNotNull()
                userCard!!.config[SemanticsActions.OnLongClick].action?.invoke()
                pump()

                val userMenuNodes = RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)
                assertThat(userMenuNodes.any { it.hasExactText("Open Playlist") }).isTrue()
                assertThat(userMenuNodes.any { it.hasExactText("Rename") }).isTrue()
                assertThat(userMenuNodes.any { it.hasExactText("Change cover") }).isTrue()
                assertThat(userMenuNodes.any { it.hasExactText("Delete") }).isTrue()

                // Selecting Open Playlist navigates cleanly to PlaylistDetail
                clickWindowNodeWithExactText(activity, "Open Playlist")
                pump()
                assertThat(openedPlaylistId).isEqualTo(42L)

                // Long-press again -> Delete -> confirm removes playlist via DeletePlaylistUseCase
                activity.findLongClickableNodeContainingText("Late Night")!!
                    .config[SemanticsActions.OnLongClick].action?.invoke()
                pump()
                clickWindowNodeWithExactText(activity, "Delete")
                pump()
                val deleteNodes = RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)
                assertThat(deleteNodes.any { it.hasText("Delete playlist?") }).isTrue()
                clickWindowNodeWithExactText(activity, "Delete")
                pump()
                assertThat(fakeMusicRepo.deletedPlaylistIds).containsExactly(42L)

                // Long-pressing curated playlist hides Rename / Change cover, keeps Delete (curated parity), and opens detail
                val curatedCard = activity.findLongClickableNodeContainingText("Somewhere Between")
                assertThat(curatedCard).isNotNull()
                curatedCard!!.config[SemanticsActions.OnLongClick].action?.invoke()
                pump()

                val curatedMenuNodes = RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)
                assertThat(curatedMenuNodes.any { it.hasExactText("Open Playlist") }).isTrue()
                assertThat(curatedMenuNodes.any { it.hasExactText("Rename") }).isFalse()
                assertThat(curatedMenuNodes.any { it.hasExactText("Change cover") }).isFalse()
                assertThat(curatedMenuNodes.any { it.hasExactText("Delete") }).isTrue()

                clickWindowNodeWithExactText(activity, "Open Playlist")
                pump()
                assertThat(openedPlaylistId).isEqualTo(-102L)
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun albumsAndArtistsCollections_navigateToCanonicalDetailDestinations_withoutPreviewSheets() {
        val a1 = makeSong("a1", "Opening", "Queen", "Greatest Hits", trackNumber = 1)
        val a2 = makeSong("a2", "Bohemian", "Queen", "Greatest Hits", trackNumber = 2)
        val b1 = makeSong("b1", "News Track", "Queen", "News", trackNumber = 1)
        val c1 = makeSong("c1", "Separate Ways", "Journey", "Greatest Hits", trackNumber = 1)
        fakeMusicRepo.songsFlow.value = listOf(a1, a2, b1, c1)
        val vm = createViewModel()
        val navigatedAlbums = mutableListOf<String>()
        val navigatedArtists = mutableListOf<String>()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false,
                            onNavigateToAlbumDetail = { navigatedAlbums.add(it) },
                            onNavigateToArtistDetail = { navigatedArtists.add(it) }
                        )
                    }
                }
            ) { pump ->
                // Switch to Albums via chip -> identical-title albums from distinct artists appear separately
                activity.clickNodeWithContentDescription("Albums, 3")
                pump()
                assertThat(vm.uiState.value.selectedTab).isEqualTo(LibraryTab.ALBUMS)
                assertThat(activity.allNodes().any { it.hasText("Queen") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("Journey") }).isTrue()

                // Tapping an album card navigates directly with canonical album ID; no preview sheet opens
                activity.clickNodeWithText("Journey")
                pump()
                assertThat(navigatedAlbums).containsExactly(LocalMusicSource.canonicalAlbumId(c1).value)
                assertThat(activity.findNodeByContentDescription("Close album preview")).isNull()
                assertThat(activity.allNodes().any { it.hasText("Separate Ways") }).isFalse()

                // Switch to Artists via chip -> artist rows appear with track/album summary
                activity.clickNodeWithContentDescription("Artists, 2")
                pump()
                assertThat(vm.uiState.value.selectedTab).isEqualTo(LibraryTab.ARTISTS)
                assertThat(activity.allNodes().any { it.hasText("Queen") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("3 tracks • 2 albums") }).isTrue()

                // Tapping an artist row navigates directly with canonical artist ID; no preview sheet opens
                activity.clickNodeWithText("Queen")
                pump()
                assertThat(navigatedArtists).containsExactly(LocalMusicSource.canonicalArtistId("Queen").value)
                assertThat(activity.findNodeByContentDescription("Close artist preview")).isNull()
                assertThat(activity.allNodes().any { it.hasText("News Track") }).isFalse()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun downloadsCollection_showsBridgeAndEmptyState_andPlaysDownloadedSongs() {
        val local = makeSong("d1", "Local Song", "Artist", "Album", source = SongSource.DEVICE)
        fakeMusicRepo.songsFlow.value = listOf(local)
        fakeDownloadRepo.downloadsFlow.value = listOf(
            Download(
                id = 7L,
                provider = "jamendo",
                providerItemId = "j7",
                title = "Downloading Item",
                artist = "Artist",
                status = DownloadStatus.DOWNLOADING,
                progress = 45
            )
        )
        val vm = createViewModel()
        var openedDownloadsManager = false

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false,
                            onNavigateToDownloads = { openedDownloadsManager = true }
                        )
                    }
                }
            ) { pump ->
                activity.clickNodeWithContentDescription("Downloads, 0")
                pump()
                assertThat(activity.allNodes().any { it.hasText("Download Manager") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("1 downloading") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("No offline downloads yet") }).isTrue()

                activity.clickNodeWithText("Download Manager")
                pump()
                assertThat(openedDownloadsManager).isTrue()

                val downloaded = makeSong(
                    id = "download_7",
                    title = "Offline Hit",
                    artist = "Artist",
                    album = "Album",
                    source = SongSource.ARCLUNE_DOWNLOAD
                )
                fakeMusicRepo.songsFlow.value = listOf(local, downloaded)
                pump()
                assertThat(activity.allNodes().any { it.hasExactText("Play") }).isFalse()
                assertThat(activity.allNodes().any { it.hasExactText("Shuffle") }).isFalse()
                assertThat(activity.allNodes().any { it.hasText("1 track") }).isTrue()
                assertThat(activity.findClickableNodeContainingText("Sort: Title")).isNotNull()
                assertThat(activity.allNodes().any { it.hasText("Offline Hit") }).isTrue()

                activity.clickNodeWithText("Offline Hit")
                pump()
                assertThat(fakePlayback.lastPlayedQueue.map { it.id.value }).containsExactly("download_7")
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun loadingEmptyPermissionAndErrorStates_renderCleanly_withHubReachable() {
        fakeMusicRepo.delaySongs = true
        val loadingVm = createViewModel()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(viewModel = loadingVm, currentPlayingSongId = null, isPlaying = false)
                    }
                }
            ) { pump ->
                assertThat(activity.findNodeByContentDescription("Loading songs")).isNotNull()

                fakeMusicRepo.delaySongs = false
                fakeMusicRepo.songsFlow.value = emptyList()
                fakeMusicRepo.playlistsFlow.value = listOf(
                    Playlist(id = 10L, name = "Saved Mix", songCount = 3)
                )
                loadingVm.refresh()
                pump()
                assertThat(activity.allNodes().any { it.hasText("No music found on device") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("Saved Mix") }).isTrue()

                fakeMusicRepo.failSongs = true
                loadingVm.refresh()
                pump()
                assertThat(activity.allNodes().any { it.hasText("Unable to load library") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("Disk read failure") }).isTrue()

                grantAudioPermission(false)
                loadingVm.refresh()
                pump()
                assertThat(activity.allNodes().any { it.hasText("Audio Permission Required") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("Grant Access") }).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp")
    fun wideTabletLayout_centersLibraryContent_andRendersMultiColumnAlbumGrid() {
        val albumsSongs = listOf(
            makeSong("1", "Track 1", "Artist 1", "Album A"),
            makeSong("2", "Track 2", "Artist 2", "Album B"),
            makeSong("3", "Track 3", "Artist 3", "Album C"),
            makeSong("4", "Track 4", "Artist 4", "Album D")
        )
        fakeMusicRepo.songsFlow.value = albumsSongs
        val vm = createViewModel()
        vm.selectTab(LibraryTab.ALBUMS)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    LibraryScreen(viewModel = vm, currentPlayingSongId = null, isPlaying = false)
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val nodes = activity.allNodes(width = 1280, height = 800)
            val cardA = nodes.first { it.hasText("Album A") }
            val cardB = nodes.first { it.hasText("Album B") }
            val cardC = nodes.first { it.hasText("Album C") }

            // First 3 albums share the same top row and are centered inside maxWidth rather than flush left
            assertThat(abs(cardA.boundsInRoot.top - cardB.boundsInRoot.top)).isLessThan(10f)
            assertThat(abs(cardA.boundsInRoot.top - cardC.boundsInRoot.top)).isLessThan(10f)
            assertThat(cardA.boundsInRoot.left).isGreaterThan(100f)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun filterRow_andHeader_areNotSticky_andScrollAwayWithLibraryContent() {
        val manySongs = (1..30).map { i ->
            makeSong(
                id = i.toString(),
                title = "Track $i",
                artist = "Artist $i",
                album = "Album $i"
            )
        }
        fakeMusicRepo.songsFlow.value = manySongs
        val vm = createViewModel()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 1200,
                content = {
                    ArcluneTheme {
                        LibraryScreen(viewModel = vm, currentPlayingSongId = null, isPlaying = false)
                    }
                }
            ) { pump ->
                val initialNodes = activity.allNodes(height = 1200)

                val headerNode = initialNodes.first { it.hasExactText("Library") }
                val favoritesNode = initialNodes.first { it.hasExactText("Bookmarks") }
                val filterNode = initialNodes.first { it.hasText("Songs · 30") }
                val firstSongNode = initialNodes.first { it.hasExactText("Track 1") }

                // Preserve original section ordering: Header -> Hub -> Filter Row -> Content
                assertThat(headerNode.boundsInRoot.top).isLessThan(favoritesNode.boundsInRoot.top)
                assertThat(favoritesNode.boundsInRoot.top).isLessThan(filterNode.boundsInRoot.top)
                assertThat(filterNode.boundsInRoot.top).isLessThan(firstSongNode.boundsInRoot.top)

                // Scroll down to later tracks
                val scrollableNode = initialNodes.first {
                    it.config.contains(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)
                }
                scrollableNode.config[androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex]
                    .action?.invoke(20)
                pump()

                val scrolledNodes = activity.allNodes(height = 1200)
                assertThat(scrolledNodes.any { it.hasExactText("Library") }).isFalse()
                assertThat(scrolledNodes.any { it.hasExactText("Bookmarks") }).isFalse()
                assertThat(scrolledNodes.any { it.hasText("Songs · 30") }).isFalse()
                // Track titles sort lexicographically ("Track 1", "Track 10".."Track 19", "Track 2", "Track 20".."Track 24"),
                // so LazyColumn index 20 (after header/hub/filter/sort items) lands on "Track 24".
                assertThat(scrolledNodes.any { it.hasExactText("Track 24") }).isTrue()

                // Scroll back to top and verify header, hub, and filter row are restored
                val scrolledListNode = scrolledNodes.first {
                    it.config.contains(androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex)
                }
                scrolledListNode.config[androidx.compose.ui.semantics.SemanticsActions.ScrollToIndex]
                    .action?.invoke(0)
                pump()

                val restoredNodes = activity.allNodes(height = 1200)
                assertThat(restoredNodes.any { it.hasExactText("Library") }).isTrue()
                assertThat(restoredNodes.any { it.hasExactText("Bookmarks") }).isTrue()
                assertThat(restoredNodes.any { it.hasText("Songs · 30") }).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.allNodes(width: Int = 1080, height: Int = 2400): List<SemanticsNode> {
        val content = findViewById<ViewGroup>(android.R.id.content)
        fun findRoot(v: View): RootForTest? {
            if (v is RootForTest) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoot(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content)) as View
        root.requestLayout()
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        return (root as RootForTest).semanticsOwner.rootSemanticsNode.findAllNodes()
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

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text.contains(expected) }
    }

    private fun SemanticsNode.hasExactText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text == expected }
    }

    private fun ComponentActivity.findClickableNodeContainingText(text: String): SemanticsNode? {
        return allNodes().lastOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnClick) != null &&
                node.findAllNodes().any { it.hasText(text) }
        }
    }

    private fun ComponentActivity.clickNodeWithExactText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasExactText(text) }
            }
        ) { "No clickable semantics node with exact text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ComponentActivity.findLongClickableNodeContainingText(text: String): SemanticsNode? {
        return allNodes().lastOrNull { node ->
            node.config.getOrNull(SemanticsActions.OnLongClick) != null &&
                node.findAllNodes().any { it.hasText(text) }
        }
    }

    private fun allWindowSemanticsNodes(): List<SemanticsNode> {
        fun findRoots(v: View, out: MutableList<RootForTest>) {
            if (v is RootForTest) out.add(v)
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoots(v.getChildAt(i), out)
                }
            }
        }
        val roots = mutableListOf<RootForTest>()
        WindowInspector.getGlobalWindowViews().forEach { windowView ->
            findRoots(windowView, roots)
        }
        return roots.flatMap { it.semanticsOwner.rootSemanticsNode.findAllNodes() }
    }

    private fun clickWindowNodeWithExactText(activity: ComponentActivity, text: String) {
        val target = checkNotNull(
            RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasExactText(text) }
            }
        ) { "No clickable dialog semantics node with exact text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ComponentActivity.clickNodeWithText(text: String) {
        val target = checkNotNull(findClickableNodeContainingText(text)) {
            "No clickable semantics node containing text '$text'"
        }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun playlistsRail_ordersUserCreatedBeforeCurated_preservesGroupOrder_andHidesCuratedBadge() {
        val c1 = Playlist(id = -101L, name = "Dil Se, For You", songCount = 12, isCurated = true)
        val c2 = Playlist(id = -102L, name = "Somewhere Between", songCount = 11, isCurated = true)
        val u1 = Playlist(id = 10L, name = "Zeta Mix", songCount = 3, isCurated = false)
        val u2 = Playlist(id = 20L, name = "Alpha Mix", songCount = 5, isCurated = false)
        fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora", "Kiasmos", "Blurred"))
        fakeMusicRepo.playlistsFlow.value = listOf(c1, u1, c2, u2)
        val vm = createViewModel()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    LibraryScreen(viewModel = vm, currentPlayingSongId = null, isPlaying = false)
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            val nodes = activity.allNodes()

            // No decorative "CURATED" badge over artwork
            assertThat(nodes.any { it.hasExactText("CURATED") }).isFalse()

            // User playlists appear before curated playlists, preserving each group's internal order
            val zeta = nodes.first { it.hasExactText("Zeta Mix") }
            val alpha = nodes.first { it.hasExactText("Alpha Mix") }
            val dilSe = nodes.first { it.hasExactText("Dil Se, For You") }
            assertThat(zeta.boundsInRoot.left).isLessThan(alpha.boundsInRoot.left)
            assertThat(alpha.boundsInRoot.left).isLessThan(dilSe.boundsInRoot.left)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun inlineSortBar_expandsInlineOptions_updatesSort_andCollapses() {
        val s1 = makeSong("1", "Zebra", durationMs = 60_000L)
        val s2 = makeSong("2", "Apple", durationMs = 300_000L)
        fakeMusicRepo.songsFlow.value = listOf(s1, s2)
        val vm = createViewModel()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(viewModel = vm, currentPlayingSongId = null, isPlaying = false)
                    }
                }
            ) { pump ->
                // Inline options are collapsed initially
                assertThat(activity.allNodes().any { it.hasExactText("Duration") }).isFalse()

                // Tapping Sort trigger expands options inline instead of opening a floating menu
                activity.clickNodeWithText("Sort: Title")
                pump()
                assertThat(activity.allNodes().any { it.hasExactText("Duration") }).isTrue()
                assertThat(activity.allNodes().any { it.hasExactText("Recently Added") }).isTrue()

                // Tapping Duration updates sort option and collapses inline panel
                activity.clickNodeWithExactText("Duration")
                pump()
                assertThat(vm.uiState.value.sortOption).isEqualTo(SongSortOption.DURATION)
                assertThat(activity.allNodes().any { it.hasText("Sort: Duration") }).isTrue()
                assertThat(activity.allNodes().any { it.hasExactText("Recently Added") }).isFalse()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun songContextMenu_usesSharedCrimsonDialogWithPlayAndFeedbackConfirmation() {
        val s1 = makeSong("1", "Aurora", "Kiasmos", "Blurred")
        fakeMusicRepo.songsFlow.value = listOf(s1)
        val vm = createViewModel()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(viewModel = vm, currentPlayingSongId = null, isPlaying = false)
                    }
                }
            ) { pump ->
                // Open shared song context menu via overflow button
                activity.clickNodeWithContentDescription("More options for Aurora")
                pump()
                val menuNodes = RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)
                assertThat(menuNodes.any { it.hasExactText("Play") }).isTrue()
                assertThat(menuNodes.any { it.hasExactText("Add to Playlist") }).isTrue()
                assertThat(menuNodes.any { it.hasExactText("Bookmark") }).isTrue()
                assertThat(menuNodes.any { it.hasExactText("View Data") }).isTrue()

                // Triggering bookmark emits pulse confirmation banner
                clickWindowNodeWithExactText(activity, "Bookmark")
                pump()
                assertThat(activity.allNodes().any { it.hasText("Added to Bookmarks") }).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun refreshSpinner_delaysBeforeAppearing_soFastRefreshDoesNotFlash() {
        fakeMusicRepo.delaySongs = true
        val vm = createViewModel()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        LibraryScreen(viewModel = vm, currentPlayingSongId = null, isPlaying = false)
                    }
                }
            ) { pump ->
                fakeMusicRepo.delaySongs = false
                fakeMusicRepo.songsFlow.value = listOf(makeSong("1", "Aurora"))
                vm.refresh()
                pump()

                // Immediately after fast refresh completes, no flashing spinner remains
                assertThat(activity.findNodeByContentDescription("Refreshing Library")).isNull()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.findNodeByContentDescription(description: String): SemanticsNode? {
        return allNodes().firstOrNull { node ->
            val cds = node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            cds.any { it == description }
        }
    }

    private fun ComponentActivity.clickNodeWithContentDescription(description: String) {
        val target = checkNotNull(
            allNodes().firstOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == description }
            }
        ) { "No clickable semantics node with contentDescription '$description'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
