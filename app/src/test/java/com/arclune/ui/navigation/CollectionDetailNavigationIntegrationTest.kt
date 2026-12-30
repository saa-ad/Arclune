package com.arclune.ui.navigation

import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.getValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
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
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.AlbumDetailScreen
import com.arclune.ui.library.AlbumDetailViewModel
import com.arclune.ui.library.ArtistDetailScreen
import com.arclune.ui.library.ArtistDetailViewModel
import com.arclune.ui.library.CollectionDetailSongActionDependencies
import com.arclune.ui.library.LibraryScreen
import com.arclune.ui.library.LibraryTab
import com.arclune.ui.library.LibraryViewModel
import com.arclune.ui.library.SongSortOption
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CollectionDetailNavigationIntegrationTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    private lateinit var context: Context
    private lateinit var fakeMusicRepo: FakeMusicRepository
    private lateinit var fakeDownloadRepo: FakeDownloadRepository
    private lateinit var fakePlayback: FakePlaybackController
    private lateinit var permissionManager: PermissionManager

    private class FakePlaybackController : PlaybackController {
        private val _state = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = _state.asStateFlow()
        override suspend fun play(song: Song) {}
        override suspend fun playQueue(songs: List<Song>, startIndex: Int) {}
        override fun pause() {}
        override fun resume() {}
        override fun seekTo(positionMs: Long) {}
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun setShuffleModeEnabled(enabled: Boolean) {}
        override fun cycleRepeatMode() {}
    }

    private class FakeMusicRepository : MusicRepository {
        val songsFlow = MutableStateFlow<List<Song>>(emptyList())
        val playlistsFlow = MutableStateFlow<List<Playlist>>(emptyList())
        val favoriteIdsFlow = MutableStateFlow<Set<MediaId>>(emptySet())

        override fun getSongs(): Flow<List<Song>> = songsFlow
        override fun getAlbums(): Flow<List<Album>> = songsFlow.map { LocalMusicSource.deriveAlbums(it) }
        override fun getArtists(): Flow<List<Artist>> = songsFlow.map { LocalMusicSource.deriveArtists(it) }
        override fun getPlaylists(): Flow<List<Playlist>> = playlistsFlow
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = playlistsFlow
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = favoriteIdsFlow
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = emptyFlow()
        override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = emptyFlow()
        override suspend fun isFavorite(songId: MediaId): Boolean = false
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = emptyFlow()
        override suspend fun toggleFavorite(songId: MediaId): Boolean = true
        override suspend fun createPlaylist(name: String): Long = 1L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
    }

    private class FakeDownloadRepository : DownloadRepository {
        override fun observeDownloads(): Flow<List<Download>> = MutableStateFlow(emptyList())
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
        artist: String,
        album: String,
        trackNumber: Int = 1,
        year: Int = 2020
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = dummyUri,
        trackNumber = trackNumber,
        year = year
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

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        fakeMusicRepo = FakeMusicRepository()
        fakeDownloadRepo = FakeDownloadRepository()
        fakePlayback = FakePlaybackController()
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
    fun libraryToAlbumToArtistCrossNavigation_andBackStack_preserveCanonicalIdsAndLibraryState() {
        val q1 = makeSong("q1", "Bohemian", "Queen", "Greatest Hits", trackNumber = 1, year = 1981)
        val q2 = makeSong("q2", "Under Pressure", "Queen", "Hot Space", trackNumber = 1, year = 1982)
        val j1 = makeSong("j1", "Faithfully", "Journey", "Greatest Hits", trackNumber = 1, year = 1988)
        fakeMusicRepo.songsFlow.value = listOf(q1, q2, j1)

        val queenGreatestId = LocalMusicSource.canonicalAlbumId(q1).value
        val queenHotSpaceId = LocalMusicSource.canonicalAlbumId(q2).value
        val journeyGreatestId = LocalMusicSource.canonicalAlbumId(j1).value
        val queenArtistId = LocalMusicSource.canonicalArtistId("Queen").value

        val libraryVm = LibraryViewModel(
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

        val actionDeps = CollectionDetailSongActionDependencies(
            musicRepository = fakeMusicRepo,
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(fakeMusicRepo),
            songDownloadHelper = SongDownloadHelper(
                ObserveDownloadsUseCase(fakeDownloadRepo),
                EnqueueDownloadUseCase(fakeDownloadRepo)
            )
        )

        lateinit var navController: NavHostController
        val bottomBarVisibilityHistory = mutableListOf<Boolean>()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        navController = rememberNavController()
                        val backStackEntry by navController.currentBackStackEntryAsState()
                        val currentRoute = backStackEntry?.destination?.route
                        val showBottomBar = currentRoute in Screen.bottomNavItems.map { it.route }
                        bottomBarVisibilityHistory.add(showBottomBar)

                        NavHost(
                            navController = navController,
                            startDestination = Screen.Library.route,
                            enterTransition = { EnterTransition.None },
                            exitTransition = { ExitTransition.None },
                            popEnterTransition = { EnterTransition.None },
                            popExitTransition = { ExitTransition.None }
                        ) {
                            composable(Screen.Library.route) {
                                LibraryScreen(
                                    viewModel = libraryVm,
                                    currentPlayingSongId = null,
                                    isPlaying = false,
                                    onNavigateToAlbumDetail = { albumId ->
                                        if (albumId.isNotBlank()) {
                                            navController.navigate(Screen.AlbumDetail.routeFor(albumId))
                                        }
                                    },
                                    onNavigateToArtistDetail = { artistId ->
                                        if (artistId.isNotBlank()) {
                                            navController.navigate(Screen.ArtistDetail.routeFor(artistId))
                                        }
                                    }
                                )
                            }
                            composable(
                                route = Screen.AlbumDetail.route,
                                arguments = listOf(
                                    navArgument(Screen.AlbumDetail.ARG_ALBUM_ID) { type = NavType.StringType }
                                )
                            ) { entry ->
                                val vm: AlbumDetailViewModel = viewModel(viewModelStoreOwner = entry) {
                                    AlbumDetailViewModel(
                                        savedStateHandle = createSavedStateHandle(),
                                        getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
                                        permissionManager = permissionManager,
                                        playSongUseCase = PlaySongUseCase(fakePlayback),
                                        defaultDispatcher = testDispatcher,
                                        actionDependencies = actionDeps
                                    )
                                }
                                AlbumDetailScreen(
                                    viewModel = vm,
                                    currentPlayingSongId = null,
                                    isPlaying = false,
                                    onBack = { navController.popBackStack() },
                                    onArtistClick = { artistId ->
                                        if (artistId.isNotBlank()) {
                                            navController.navigate(Screen.ArtistDetail.routeFor(artistId))
                                        }
                                    }
                                )
                            }
                            composable(
                                route = Screen.ArtistDetail.route,
                                arguments = listOf(
                                    navArgument(Screen.ArtistDetail.ARG_ARTIST_ID) { type = NavType.StringType }
                                )
                            ) { entry ->
                                val vm: ArtistDetailViewModel = viewModel(viewModelStoreOwner = entry) {
                                    ArtistDetailViewModel(
                                        savedStateHandle = createSavedStateHandle(),
                                        getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
                                        permissionManager = permissionManager,
                                        playSongUseCase = PlaySongUseCase(fakePlayback),
                                        defaultDispatcher = testDispatcher,
                                        actionDependencies = actionDeps
                                    )
                                }
                                ArtistDetailScreen(
                                    viewModel = vm,
                                    currentPlayingSongId = null,
                                    isPlaying = false,
                                    onBack = { navController.popBackStack() },
                                    onAlbumClick = { albumId ->
                                        if (albumId.isNotBlank()) {
                                            navController.navigate(Screen.AlbumDetail.routeFor(albumId))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }
            ) { pump ->
                // Set non-default sort option & select Albums tab in Library
                libraryVm.setSortOption(SongSortOption.ARTIST)
                activity.clickNodeWithContentDescription("Albums, 3")
                pump()
                assertThat(libraryVm.uiState.value.selectedTab).isEqualTo(LibraryTab.ALBUMS)

                // 1. Tap Queen's "Greatest Hits" card -> AlbumDetail with canonical queenGreatestId (distinct from Journey's Greatest Hits)
                val queenGreatestCard = checkNotNull(
                    activity.allNodes().lastOrNull { node ->
                        node.config.getOrNull(SemanticsActions.OnClick) != null &&
                            node.findAllNodes().any { it.hasExactText("Greatest Hits") } &&
                            node.findAllNodes().any { it.hasExactText("Queen") }
                    }
                )
                queenGreatestCard.config[SemanticsActions.OnClick].action?.invoke()
                pump()
                assertThat(navController.currentDestination?.route).isEqualTo(Screen.AlbumDetail.route)
                assertThat(navController.currentBackStackEntry?.arguments?.getString(Screen.AlbumDetail.ARG_ALBUM_ID))
                    .isEqualTo(queenGreatestId)
                assertThat(queenGreatestId).isNotEqualTo(journeyGreatestId)
                assertThat(activity.allNodes().any { it.hasExactText("Bohemian") }).isTrue()
                assertThat(activity.allNodes().any { it.hasExactText("Faithfully") }).isFalse()
                assertThat(bottomBarVisibilityHistory.last()).isFalse()

                // 2. Tap artist attribution in AlbumDetail -> ArtistDetail with Queen's canonical ID
                activity.clickNodeWithContentDescription("View artist Queen")
                pump()
                assertThat(navController.currentDestination?.route).isEqualTo(Screen.ArtistDetail.route)
                assertThat(navController.currentBackStackEntry?.arguments?.getString(Screen.ArtistDetail.ARG_ARTIST_ID))
                    .isEqualTo(queenArtistId)
                assertThat(activity.allNodes().any { it.hasExactText("Hot Space") }).isTrue()
                assertThat(bottomBarVisibilityHistory.last()).isFalse()

                // 3. Tap "Hot Space" in ArtistDetail shelf -> AlbumDetail for Hot Space
                activity.clickNodeWithExactText("Hot Space")
                pump()
                assertThat(navController.currentDestination?.route).isEqualTo(Screen.AlbumDetail.route)
                assertThat(navController.currentBackStackEntry?.arguments?.getString(Screen.AlbumDetail.ARG_ALBUM_ID))
                    .isEqualTo(queenHotSpaceId)
                assertThat(activity.allNodes().any { it.hasExactText("Under Pressure") }).isTrue()

                // 4. Back from Hot Space AlbumDetail -> returns to Queen ArtistDetail
                activity.clickNodeWithContentDescription("Back")
                pump()
                assertThat(navController.currentDestination?.route).isEqualTo(Screen.ArtistDetail.route)
                assertThat(navController.currentBackStackEntry?.arguments?.getString(Screen.ArtistDetail.ARG_ARTIST_ID))
                    .isEqualTo(queenArtistId)

                // 5. Back from Queen ArtistDetail -> returns to Greatest Hits AlbumDetail
                activity.clickNodeWithContentDescription("Back")
                pump()
                assertThat(navController.currentDestination?.route).isEqualTo(Screen.AlbumDetail.route)
                assertThat(navController.currentBackStackEntry?.arguments?.getString(Screen.AlbumDetail.ARG_ALBUM_ID))
                    .isEqualTo(queenGreatestId)

                // 6. Back from Greatest Hits AlbumDetail -> returns to Library with tab & sort preserved
                activity.clickNodeWithContentDescription("Back")
                pump()
                assertThat(navController.currentDestination?.route).isEqualTo(Screen.Library.route)
                assertThat(libraryVm.uiState.value.selectedTab).isEqualTo(LibraryTab.ALBUMS)
                assertThat(libraryVm.uiState.value.sortOption).isEqualTo(SongSortOption.ARTIST)
                assertThat(bottomBarVisibilityHistory.last()).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.settleUi() {
        repeat(3) {
            shadowOf(Looper.getMainLooper()).idle()
            allNodes()
        }
        shadowOf(Looper.getMainLooper()).idle()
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

    private fun ComponentActivity.clickNodeWithText(text: String) {
        val target = checkNotNull(
            allNodes().lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No clickable semantics node containing text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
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
