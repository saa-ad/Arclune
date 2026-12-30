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
class ArtistDetailScreenUiTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Uri.parse("file:///test/artist_song.mp3")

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
        override suspend fun createPlaylist(name: String): Long = 1L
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
        artist: String = "Nils Frahm",
        album: String = "All Melody",
        durationMs: Long = 180_000L,
        trackNumber: Int = 1,
        year: Int = 0,
        artworkUri: Uri? = null,
        source: SongSource = SongSource.DEVICE
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = dummyUri,
        artworkUri = artworkUri,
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

    private fun createViewModel(
        artistId: String,
        catalogRepository: com.arclune.domain.repository.CatalogRepository? = null
    ): ArtistDetailViewModel {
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
            ArtistDetailViewModel(
                savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to artistId)),
                getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
                permissionManager = permissionManager,
                playSongUseCase = PlaySongUseCase(fakePlayback),
                defaultDispatcher = testDispatcher,
                actionDependencies = deps,
                catalogRepository = catalogRepository
            )
        } else {
            ArtistDetailViewModel(
                savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to artistId)),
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
    fun loadedState_rendersArtistStatsAlbumShelfOrderTrackOrder_playbackAndAlbumCallback() {
        val sOld = makeSong("s1", "Sunson", "Nils Frahm", "All Melody", trackNumber = 1, durationMs = 240_000L, year = 2018)
        val sNew = makeSong("s2", "Butter Notes", "Nils Frahm", "Day", trackNumber = 1, durationMs = 150_000L, year = 2024)
        val sNoYear = makeSong("s3", "Zero Point", "Nils Frahm", "Apple Sessions", trackNumber = 1, durationMs = 0L, year = 0)
        val otherArtist = makeSong("x1", "Other", "Kiasmos", "Blurred", durationMs = 200_000L, year = 2017)
        fakeMusicRepo.songsFlow.value = listOf(sOld, sNew, sNoYear, otherArtist)

        val artistId = LocalMusicSource.canonicalArtistId("Nils Frahm").value
        val vm = createViewModel(artistId)
        var backClicked = false
        var clickedAlbumId: String? = null

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    ArtistDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = "s3",
                        isPlaying = false,
                        onBack = { backClicked = true },
                        onAlbumClick = { clickedAlbumId = it }
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes()
            assertThat(nodes.any { it.hasExactText("ARTIST") }).isTrue()
            assertThat(nodes.any { it.hasExactText("Nils Frahm") }).isTrue()
            assertThat(nodes.any { it.hasText("3 albums • 3 tracks • 6 min 30 sec") }).isTrue()
            // Fallback avatar shown when no artwork URI is present
            assertThat(activity.findNodeByContentDescription("Nils Frahm avatar")).isNotNull()

            // Album shelf ordered deterministically: 2024 ("Day") -> 2018 ("All Melody") -> year==0 ("Apple Sessions")
            val dayLeft = nodes.first { it.hasExactText("Day") }.boundsInRoot.left
            val allMelodyLeft = nodes.first { it.hasExactText("All Melody") }.boundsInRoot.left
            val appleLeft = nodes.first { it.hasExactText("Apple Sessions") }.boundsInRoot.left
            assertThat(dayLeft).isLessThan(allMelodyLeft)
            assertThat(allMelodyLeft).isLessThan(appleLeft)
            assertThat(nodes.any { it.hasText("2024 • 1 track") }).isTrue()

            // Tracklist ordered deterministically: All Melody ("Sunson") -> Apple Sessions ("Zero Point") -> Day ("Butter Notes")
            val sunsonTop = nodes.first { it.hasExactText("Sunson") }.boundsInRoot.top
            val zeroTop = nodes.first { it.hasExactText("Zero Point") }.boundsInRoot.top
            val butterTop = nodes.first { it.hasExactText("Butter Notes") }.boundsInRoot.top
            assertThat(sunsonTop).isLessThan(zeroTop)
            assertThat(zeroTop).isLessThan(butterTop)

            // Paused selected song retains Selected semantics
            assertThat(
                nodes.any { it.config.getOrNull(SemanticsProperties.StateDescription) == "Selected" }
            ).isTrue()

            // Play dispatches artist canonical collection from index 0 and keeps screen visible
            activity.clickNodeWithExactText("Play")
            assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
                .containsExactly("s1", "s3", "s2")
                .inOrder()
            assertThat(fakePlayback.lastStartIndex).isEqualTo(0)
            assertThat(backClicked).isFalse()

            // Shuffle dispatches artist canonical collection with shuffle enabled
            fakePlayback.shuffleEnabledCalls.clear()
            activity.clickNodeWithExactText("Shuffle")
            assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
                .containsExactly("s1", "s3", "s2")
                .inOrder()
            assertThat(fakePlayback.shuffleEnabledCalls).containsExactly(true)
            assertThat(backClicked).isFalse()

            // Tapping track plays it in artist contextual queue at exact index
            activity.clickNodeWithExactText("Butter Notes")
            assertThat(fakePlayback.lastPlayedQueue.map { it.id.value })
                .containsExactly("s1", "s3", "s2")
                .inOrder()
            assertThat(fakePlayback.lastStartIndex).isEqualTo(2)

            // Tapping album card invokes onAlbumClick with canonical album ID
            activity.clickNodeWithExactText("Day")
            assertThat(clickedAlbumId).isEqualTo(LocalMusicSource.canonicalAlbumId(sNew).value)

            // Back button works
            activity.clickNodeWithContentDescription("Back")
            assertThat(backClicked).isTrue()
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun songContextActions_supportFavoritePlaylistAndMetadataDialogs() {
        val s1 = makeSong("s1", "Sunson", "Nils Frahm", "All Melody", durationMs = 240_000L, year = 2018)
        fakeMusicRepo.songsFlow.value = listOf(s1)
        fakeMusicRepo.playlistsFlow.value = listOf(Playlist(id = 12L, name = "Piano Focus", songCount = 4))

        val vm = createViewModel(LocalMusicSource.canonicalArtistId("Nils Frahm").value)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        ArtistDetailScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                activity.clickNodeWithContentDescription("More options for Sunson")
                pump()
                clickWindowNodeWithExactText(activity, "Bookmark")
                pump()
                assertThat(fakeMusicRepo.favoriteIdsFlow.value).contains(MediaId("s1"))

                activity.clickNodeWithContentDescription("More options for Sunson")
                pump()
                clickWindowNodeWithExactText(activity, "Add to Playlist")
                pump()
                clickWindowNodeWithText(activity, "Piano Focus")
                pump()
                assertThat(fakeMusicRepo.addedToPlaylistCalls).containsExactly(12L to MediaId("s1"))

                activity.clickNodeWithContentDescription("More options for Sunson")
                pump()
                clickWindowNodeWithExactText(activity, "View Data")
                pump()
                assertThat(RobolectricComposeHarness.collectAllWindowSemanticsNodes(activity).any { it.hasExactText("Song Metadata") }).isTrue()
                clickWindowNodeWithExactText(activity, "Close")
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
        val loadingVm = createViewModel("artist_any")

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                content = {
                    ArcluneTheme {
                        ArtistDetailScreen(
                            viewModel = loadingVm,
                            currentPlayingSongId = null,
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                assertThat(activity.findNodeByContentDescription("Loading artist details")).isNotNull()

                fakeMusicRepo.delaySongs = false
                fakeMusicRepo.songsFlow.value = emptyList()
                loadingVm.refresh()
                pump()
                assertThat(activity.allNodes().any { it.hasText("Artist not found") }).isTrue()

                fakeMusicRepo.failSongs = true
                loadingVm.refresh()
                pump()
                assertThat(activity.allNodes().any { it.hasText("Unable to load artist") }).isTrue()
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
    fun wideTabletLayout_centersArtistContent_andUsesHorizontalHero() {
        val s1 = makeSong("s1", "Dawn", "Kiasmos", "Blurred", year = 2017)
        fakeMusicRepo.songsFlow.value = listOf(s1)
        val vm = createViewModel(LocalMusicSource.canonicalArtistId("Kiasmos").value)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    ArtistDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = null,
                        isPlaying = false
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes(width = 1280, height = 800)
            val avatarNode = nodes.first {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { cd -> cd == "Kiasmos avatar" }
            }
            val titleNode = nodes.first { it.hasExactText("Kiasmos") }

            assertThat(avatarNode.boundsInRoot.left).isGreaterThan(100f)
            assertThat(titleNode.boundsInRoot.left).isGreaterThan(avatarNode.boundsInRoot.right)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun landscapePhoneLayout_keepsHeroCompact_soAlbumsAndTracksRemainAccessible() {
        val s1 = makeSong("s1", "Dawn", "Kiasmos", "Blurred", year = 2017)
        fakeMusicRepo.songsFlow.value = listOf(s1)
        val vm = createViewModel(LocalMusicSource.canonicalArtistId("Kiasmos").value)

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    ArtistDetailScreen(
                        viewModel = vm,
                        currentPlayingSongId = null,
                        isPlaying = false
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes(width = 800, height = 360)
            val avatarNode = nodes.first {
                it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { cd -> cd == "Kiasmos avatar" }
            }
            val titleNode = nodes.first { it.hasExactText("Kiasmos") }
            val albumNode = nodes.first { it.hasExactText("Blurred") }

            assertThat(titleNode.boundsInRoot.left).isGreaterThan(avatarNode.boundsInRoot.right)
            assertThat(albumNode.boundsInRoot.top).isLessThan(360f)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun remoteArtist_rendersLoadMoreTracksAndAppendsOnClick() {
        val fakeCatalog = object : com.arclune.domain.repository.CatalogRepository {
            override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?) =
                com.arclune.domain.repository.CatalogBatchResult<com.arclune.domain.catalog.CatalogTrack>(emptyList())
            override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) =
                com.arclune.domain.repository.CatalogBatchResult<com.arclune.domain.catalog.CatalogAlbum>(emptyList())
            override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) =
                com.arclune.domain.repository.CatalogBatchResult<com.arclune.domain.catalog.CatalogArtist>(emptyList())
            override suspend fun getAlbum(providerId: String, providerAlbumId: String) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getAlbum")
            override suspend fun getArtist(providerId: String, providerArtistId: String): com.arclune.domain.catalog.CatalogResult<com.arclune.domain.repository.CatalogArtistResolution> {
                val initTracks = listOf(
                    com.arclune.domain.catalog.CatalogTrack(
                        providerId = providerId,
                        providerTrackId = "t1",
                        title = "First Remote Track",
                        artist = "Luna",
                        durationMs = 150_000L,
                        availability = com.arclune.domain.catalog.TrackAvailability.Streamable(true)
                    )
                )
                return com.arclune.domain.catalog.CatalogResult.Success(
                    com.arclune.domain.repository.CatalogArtistResolution(
                        artist = com.arclune.domain.catalog.CatalogArtist(
                            providerId = providerId,
                            providerArtistId = providerArtistId,
                            name = "Luna",
                            albums = emptyList(),
                            topTracks = initTracks
                        ),
                        albumsStatus = com.arclune.domain.repository.CatalogEnrichmentStatus.Unsupported,
                        tracksStatus = com.arclune.domain.repository.CatalogEnrichmentStatus.Loaded(isEmpty = false),
                        tracksPage = com.arclune.domain.catalog.CatalogPage(
                            items = initTracks,
                            nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(30),
                            hasMore = true
                        )
                    )
                )
            }
            override suspend fun getArtistAlbums(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getArtistAlbums")
            override suspend fun getArtistTracks(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Success(emptyList<com.arclune.domain.catalog.CatalogTrack>())
            override suspend fun getArtistTracksPage(
                providerId: String,
                providerArtistId: String,
                limit: Int,
                cursor: com.arclune.domain.catalog.CatalogCursor?
            ) = com.arclune.domain.catalog.CatalogResult.Success(
                com.arclune.domain.catalog.CatalogPage(
                    items = listOf(
                        com.arclune.domain.catalog.CatalogTrack(
                            providerId = providerId,
                            providerTrackId = "t2",
                            title = "Second Remote Track",
                            artist = "Luna",
                            durationMs = 180_000L,
                            availability = com.arclune.domain.catalog.TrackAvailability.Streamable(true)
                        )
                    ),
                    nextCursor = null,
                    hasMore = false
                )
            )
            override suspend fun getRelatedTracks(providerId: String, providerTrackId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getRelatedTracks")
            override fun supportsArtistDetail(providerId: String): Boolean = true
            override fun supportsArtistTracks(providerId: String): Boolean = true
        }

        val routeId = CatalogCollectionRoute.artistRouteIdOrNull("audius", "luna-1")!!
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
                    ArtistDetailScreen(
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
            assertThat(initialNodes.any { it.hasExactText("First Remote Track") }).isTrue()
            assertThat(initialNodes.any { it.hasExactText("Load more") }).isTrue()

            val loadMore = initialNodes.last { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasExactText("Load more") }
            }
            loadMore.config[SemanticsActions.OnClick].action?.invoke()
            pump()

            val updatedNodes = activity.allNodes()
            assertThat(updatedNodes.any { it.hasExactText("Second Remote Track") }).isTrue()
            assertThat(updatedNodes.any { it.hasExactText("Load more") }).isFalse()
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
