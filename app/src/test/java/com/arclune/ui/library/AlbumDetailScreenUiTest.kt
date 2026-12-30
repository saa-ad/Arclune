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
import androidx.lifecycle.SavedStateHandle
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
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.navigation.Screen
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AlbumDetailScreenUiTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Uri.parse("file:///test/album_song.mp3")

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
        val addedToPlaylistCalls = mutableListOf<Pair<Long, MediaId>>()
        val createdPlaylistCalls = mutableListOf<String>()
        var failSongs = false
        var delaySongs = false
        var throwSecurity = false

        override fun getSongs(): Flow<List<Song>> = when {
            throwSecurity -> flow { throw SecurityException("Denied") }
            failSongs -> flow { throw IllegalStateException("Corrupt index") }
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
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = emptyFlow()
        override suspend fun isFavorite(songId: MediaId): Boolean = songId in favoriteIdsFlow.value
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = favoriteIdsFlow.map { songId in it }
        override suspend fun toggleFavorite(songId: MediaId): Boolean {
            val current = favoriteIdsFlow.value.toMutableSet()
            val added = if (songId in current) {
                current.remove(songId)
                false
            } else {
                current.add(songId)
                true
            }
            favoriteIdsFlow.value = current
            return added
        }
        override suspend fun createPlaylist(name: String): Long {
            createdPlaylistCalls.add(name)
            return 99L
        }
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
            addedToPlaylistCalls.add(playlistId to songId)
        }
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
        artist: String = "Queen",
        album: String = "Greatest Hits",
        albumArtist: String? = null,
        durationMs: Long = 180_000L,
        trackNumber: Int = 1,
        year: Int = 0,
        source: SongSource = SongSource.DEVICE
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = dummyUri,
        trackNumber = trackNumber,
        year = year,
        albumArtist = albumArtist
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

    private fun createViewModel(
        albumId: String,
        catalogRepository: com.arclune.domain.repository.CatalogRepository? = null
    ): AlbumDetailViewModel {
        val deps = CollectionDetailSongActionDependencies(
            musicRepository = fakeMusicRepo,
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(fakeMusicRepo),
            songDownloadHelper = SongDownloadHelper(
                ObserveDownloadsUseCase(fakeDownloadRepo),
                EnqueueDownloadUseCase(fakeDownloadRepo)
            )
        )
        return if (catalogRepository != null) {
            AlbumDetailViewModel(
                savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to albumId)),
                getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
                permissionManager = permissionManager,
                playSongUseCase = PlaySongUseCase(fakePlayback),
                defaultDispatcher = testDispatcher,
                actionDependencies = deps,
                catalogRepository = catalogRepository
            )
        } else {
            AlbumDetailViewModel(
                savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to albumId)),
                getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
                permissionManager = permissionManager,
                playSongUseCase = PlaySongUseCase(fakePlayback),
                defaultDispatcher = testDispatcher,
                actionDependencies = deps
            )
        }
    }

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
    fun loadedState_rendersMetadataTrackOrder_playShuffleTrackSelection_andArtistCallback() {
        val t2 = makeSong("t2", "Another One Bites", "Queen", "Greatest Hits", trackNumber = 2, durationMs = 215_000L, year = 1981)
        val t1 = makeSong("t1", "Bohemian Rhapsody", "Queen", "Greatest Hits", trackNumber = 1, durationMs = 355_000L, year = 1975)
        val otherAlbum = makeSong("x1", "Radio Ga Ga", "Queen", "The Works", trackNumber = 1, durationMs = 340_000L, year = 1984)
        fakeMusicRepo.songsFlow.value = listOf(t2, otherAlbum, t1)

        val albumId = LocalMusicSource.canonicalAlbumId(t1).value
        val vm = createViewModel(albumId)
        var backClicked = false
        var clickedArtistId: String? = null

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    AlbumDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = "t2",
                        isPlaying = true,
                        onBack = { backClicked = true },
                        onArtistClick = { clickedArtistId = it }
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes()
            assertThat(nodes.any { it.hasExactText("ALBUM") }).isTrue()
            assertThat(nodes.any { it.hasExactText("Greatest Hits") }).isTrue()
            assertThat(nodes.any { it.hasText("1981 • 2 tracks • 9 min 30 sec") }).isTrue()
            assertThat(nodes.any { it.hasExactText("01") }).isTrue()
            assertThat(nodes.any { it.hasText("Radio Ga Ga") }).isFalse()

            // Tracks appear in deterministic album track order (t1 before t2)
            val t1Top = nodes.first { it.hasExactText("Bohemian Rhapsody") }.boundsInRoot.top
            val t2Top = nodes.first { it.hasExactText("Another One Bites") }.boundsInRoot.top
            assertThat(t1Top).isLessThan(t2Top)

            // Active playing state reflected in semantics
            assertThat(
                nodes.any { it.config.getOrNull(SemanticsProperties.StateDescription) == "Playing" }
            ).isTrue()

            // Play dispatches album collection from index 0 and keeps screen visible
            activity.clickNodeWithExactText("Play")
            assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
                .containsExactly("t1", "t2")
                .inOrder()
            assertThat(fakePlayback.lastStartIndex).isEqualTo(0)
            assertThat(backClicked).isFalse()

            // Shuffle dispatches album collection with shuffle enabled and keeps screen visible
            fakePlayback.shuffleEnabledCalls.clear()
            activity.clickNodeWithExactText("Shuffle")
            assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
                .containsExactly("t1", "t2")
                .inOrder()
            assertThat(fakePlayback.shuffleEnabledCalls).containsExactly(true)
            assertThat(backClicked).isFalse()

            // Tapping track 2 plays it inside the album queue at index 1
            activity.clickNodeWithExactText("Another One Bites")
            assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
                .containsExactly("t1", "t2")
                .inOrder()
            assertThat(fakePlayback.lastStartIndex).isEqualTo(1)

            // Clicking artist attribution fires callback with canonical artist ID
            activity.clickNodeWithContentDescription("View artist Queen")
            assertThat(clickedArtistId).isEqualTo(LocalMusicSource.canonicalArtistId("Queen").value)

            // Back affordance fires callback
            activity.clickNodeWithContentDescription("Back")
            assertThat(backClicked).isTrue()
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun compilationAlbum_hidesClickableArtistTarget_andOmitsUnknownYear() {
        val c1 = makeSong("c1", "Track One", "Artist A", "Summer Mix", albumArtist = "Various Artists", durationMs = 0L, year = 0)
        val c2 = makeSong("c2", "Track Two", "Artist B", "Summer Mix", albumArtist = "Various Artists", durationMs = 0L, year = 0)
        fakeMusicRepo.songsFlow.value = listOf(c1, c2)

        val vm = createViewModel(LocalMusicSource.canonicalAlbumId(c1).value)
        var artistClicks = 0

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    AlbumDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = null,
                        isPlaying = false,
                        onArtistClick = { artistClicks++ }
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes()
            assertThat(nodes.any { it.hasExactText("Various Artists") }).isTrue()
            assertThat(activity.findNodeByContentDescription("View artist Various Artists")).isNull()
            assertThat(nodes.any { it.hasExactText("2 tracks") }).isTrue()
            assertThat(artistClicks).isEqualTo(0)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun songContextActions_supportFavoritePlaylistAndMetadataDialogs() {
        val s1 = makeSong("s1", "Dream On", "Aerosmith", "Aerosmith", durationMs = 268_000L, year = 1973)
        fakeMusicRepo.songsFlow.value = listOf(s1)
        fakeMusicRepo.playlistsFlow.value = listOf(Playlist(id = 7L, name = "Classics", songCount = 2))

        val vm = createViewModel(LocalMusicSource.canonicalAlbumId(s1).value)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        AlbumDetailScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                // Open More options -> toggle Favorite
                activity.clickNodeWithContentDescription("More options for Dream On")
                pump()
                val menuNodes = RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)
                assertThat(menuNodes.any { it.hasExactText("Bookmark") }).isTrue()
                assertThat(menuNodes.any { it.hasExactText("Add to Playlist") }).isTrue()
                assertThat(menuNodes.any { it.hasExactText("View Data") }).isTrue()

                clickWindowNodeWithExactText(activity, "Bookmark")
                pump()
                assertThat(fakeMusicRepo.favoriteIdsFlow.value).contains(MediaId("s1"))

                // Reopen -> shows Remove Bookmark -> open Add to Playlist -> pick Classics
                activity.clickNodeWithContentDescription("More options for Dream On")
                pump()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Remove Bookmark") }).isTrue()
                clickWindowNodeWithExactText(activity, "Add to Playlist")
                pump()
                clickWindowNodeWithText(activity, "Classics")
                pump()
                assertThat(fakeMusicRepo.addedToPlaylistCalls).containsExactly(7L to MediaId("s1"))

                // Reopen -> View Data opens SongDataDialog
                activity.clickNodeWithContentDescription("More options for Dream On")
                pump()
                clickWindowNodeWithExactText(activity, "View Data")
                pump()
                val dataNodes = RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity)
                assertThat(dataNodes.any { it.hasExactText("Song Metadata") }).isTrue()
                clickWindowNodeWithExactText(activity, "Close")
                pump()

                // Long-press on song row also opens context menu with Delete Song for local track
                val rowNode = activity.allNodes().first { node ->
                    node.findAllNodes().any { it.hasExactText("Dream On") } &&
                        node.config.getOrNull(SemanticsActions.OnLongClick) != null
                }
                rowNode.config[SemanticsActions.OnLongClick].action?.invoke()
                pump()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Delete Song") }).isTrue()
                clickWindowNodeWithExactText(activity, "Cancel")
                pump()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun loadingEmptyErrorAndPermissionStates_renderCleanly() {
        fakeMusicRepo.delaySongs = true
        val loadingVm = createViewModel("album_any")

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        AlbumDetailScreen(
                            viewModel = loadingVm,
                            currentPlayingSongId = null,
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                assertThat(activity.findNodeByContentDescription("Loading album details")).isNotNull()

                fakeMusicRepo.delaySongs = false
                fakeMusicRepo.songsFlow.value = emptyList()
                loadingVm.refresh()
                pump()
                assertThat(activity.allNodes().any { it.hasText("Album not found") }).isTrue()

                fakeMusicRepo.failSongs = true
                loadingVm.refresh()
                pump()
                assertThat(activity.allNodes().any { it.hasText("Unable to load album") }).isTrue()
                assertThat(activity.allNodes().any { it.hasText("Corrupt index") }).isTrue()

                fakeMusicRepo.failSongs = false
                grantAudioPermission(false)
                fakeMusicRepo.throwSecurity = true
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
    fun wideTabletLayout_centersAlbumContent_andKeepsHeroAndTracksAligned() {
        val t1 = makeSong("t1", "Track Alpha", "Artist", "Wide Album", trackNumber = 1, year = 2022)
        fakeMusicRepo.songsFlow.value = listOf(t1)
        val vm = createViewModel(LocalMusicSource.canonicalAlbumId(t1).value)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    AlbumDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = null,
                        isPlaying = false
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes(width = 1280, height = 800)
            val artworkNode = nodes.first {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { cd -> cd == "Wide Album artwork" }
            }
            val titleNode = nodes.first { it.hasExactText("Wide Album") }

            // Centered max-width container leaves horizontal margin > 100px
            assertThat(artworkNode.boundsInRoot.left).isGreaterThan(100f)
            // Horizontal hero places title to the right of artwork
            assertThat(titleNode.boundsInRoot.left).isGreaterThan(artworkNode.boundsInRoot.right)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun landscapePhoneLayout_keepsHeroCompact_soTracksRemainVisible() {
        val t1 = makeSong("t1", "Track Alpha", "Artist", "Landscape Album", trackNumber = 1, year = 2021)
        fakeMusicRepo.songsFlow.value = listOf(t1)
        val vm = createViewModel(LocalMusicSource.canonicalAlbumId(t1).value)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    AlbumDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = null,
                        isPlaying = false
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes(width = 800, height = 360)
            val artworkNode = nodes.first {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { cd -> cd == "Landscape Album artwork" }
            }
            val titleNode = nodes.first { it.hasExactText("Landscape Album") }
            val trackNode = nodes.first { it.hasExactText("Track Alpha") }

            // Horizontal hero places title beside artwork and keeps first track within viewport
            assertThat(titleNode.boundsInRoot.left).isGreaterThan(artworkNode.boundsInRoot.right)
            assertThat(trackNode.boundsInRoot.top).isLessThan(360f)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun multiDiscRemoteAlbum_rendersDiscHeadersAndLoadMoreButtonToAppendTracks() {
        val fakeCatalog = object : com.arclune.domain.repository.CatalogRepository {
            override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?) =
                com.arclune.domain.repository.CatalogBatchResult<com.arclune.domain.catalog.CatalogTrack>(emptyList())
            override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) =
                com.arclune.domain.repository.CatalogBatchResult<com.arclune.domain.catalog.CatalogAlbum>(emptyList())
            override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) =
                com.arclune.domain.repository.CatalogBatchResult<com.arclune.domain.catalog.CatalogArtist>(emptyList())
            override suspend fun getAlbum(providerId: String, providerAlbumId: String) =
                com.arclune.domain.catalog.CatalogResult.Success(
                    com.arclune.domain.catalog.CatalogAlbum(
                        providerId = providerId,
                        providerAlbumId = providerAlbumId,
                        title = "Double Opus",
                        artist = "Composer",
                        trackCount = 2,
                        tracks = listOf(
                            com.arclune.domain.catalog.CatalogTrack(
                                providerId = providerId,
                                providerTrackId = "d1-t1",
                                title = "Disc One Track",
                                artist = "Composer",
                                discNumber = 1,
                                trackNumber = 1,
                                availability = com.arclune.domain.catalog.TrackAvailability.Streamable(true)
                            )
                        )
                    )
                )
            override suspend fun getAlbumTracksPage(
                providerId: String,
                providerAlbumId: String,
                limit: Int,
                cursor: com.arclune.domain.catalog.CatalogCursor?
            ) = com.arclune.domain.catalog.CatalogResult.Success(
                com.arclune.domain.catalog.CatalogPage(
                    items = listOf(
                        com.arclune.domain.catalog.CatalogTrack(
                            providerId = providerId,
                            providerTrackId = "d2-t1",
                            title = "Disc Two Track",
                            artist = "Composer",
                            discNumber = 2,
                            trackNumber = 1,
                            availability = com.arclune.domain.catalog.TrackAvailability.Streamable(true)
                        )
                    ),
                    nextCursor = null,
                    hasMore = false
                )
            )
            override suspend fun getArtist(providerId: String, providerArtistId: String) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getArtist")
            override suspend fun getArtistAlbums(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getArtistAlbums")
            override suspend fun getArtistTracks(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getArtistTracks")
            override suspend fun getRelatedTracks(providerId: String, providerTrackId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getRelatedTracks")
            override fun supportsAlbumDetail(providerId: String): Boolean = true
        }

        val routeId = CatalogCollectionRoute.albumRouteIdOrNull("audius", "double-opus")!!
        val vm = createViewModel(routeId, fakeCatalog)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val composeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val composeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + composeDispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(composeScope.coroutineContext)
        var frameTimeNanos = 0L
        fun pump(frames: Int = 5) {
            repeat(frames) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                composeDispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
            }
            activity.allNodes()
        }

        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                ArcluneTheme {
                    AlbumDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = null,
                        isPlaying = false
                    )
                }
            }
            activity.setContentView(composeView)
            composeScope.launch {
                recomposer.runRecomposeAndApplyChanges()
            }
            pump()

            val initialNodes = activity.allNodes()
            assertThat(initialNodes.any { it.hasExactText("Disc 1") }).isFalse()
            assertThat(initialNodes.any { it.hasExactText("Load more") }).isTrue()

            val loadMore = initialNodes.last { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasExactText("Load more") }
            }
            loadMore.config[SemanticsActions.OnClick].action?.invoke()
            pump()

            val expandedNodes = activity.allNodes()
            assertThat(expandedNodes.any { it.hasExactText("Disc 1") }).isTrue()
            assertThat(expandedNodes.any { it.hasExactText("Disc 2") }).isTrue()
            assertThat(expandedNodes.any { it.hasExactText("Disc Two Track") }).isTrue()
            assertThat(expandedNodes.any { it.hasExactText("Load more") }).isFalse()
        } finally {
            recomposer.cancel()
            composeScope.cancel()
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

    private fun ComponentActivity.findNodeByContentDescription(description: String): SemanticsNode? {
        return allNodes().firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == description }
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

    private fun clickWindowNodeWithText(activity: ComponentActivity, text: String) {
        val target = checkNotNull(
            RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No clickable dialog semantics node containing text '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
