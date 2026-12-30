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
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.canonical.CatalogProvenance
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.AlbumSaveTarget
import com.arclune.domain.repository.ArtistFollowTarget
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogEnrichmentStatus
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.CollectionLibraryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.FollowedArtistRecord
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.SavedAlbumRecord
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.queue.QueueManager
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.navigation.Screen
import com.arclune.ui.navigation.collectionArtworkSharedKey
import com.arclune.ui.player.MainPlayerViewModel
import com.arclune.ui.player.PlayerScreen
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ReducedMotionPolicy
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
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
class ArtistAlbumRedesignAndMotionTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val dummyUri: Uri = Uri.parse("file:///test/redesign_song.mp3")

    private lateinit var context: Context
    private lateinit var permissionManager: PermissionManager
    private lateinit var fakeMusicRepo: FakeMusicRepository
    private lateinit var fakeDownloadRepo: FakeDownloadRepository
    private lateinit var fakePlayback: FakePlaybackController
    private lateinit var fakeCollectionRepo: FakeCollectionLibraryRepository

    private class FakePlaybackController : PlaybackController {
        val stateFlow = MutableStateFlow(PlaybackState())
        override val playbackState: StateFlow<PlaybackState> = stateFlow.asStateFlow()
        var playCalls = 0
        var playQueueCalls = 0
        var pauseCalls = 0
        var seekCalls = 0
        override suspend fun play(song: Song) { playCalls++ }
        override suspend fun playQueue(songs: List<Song>, startIndex: Int) { playQueueCalls++ }
        override fun pause() { pauseCalls++ }
        override fun resume() {}
        override fun seekTo(positionMs: Long) { seekCalls++ }
        override fun skipNext() {}
        override fun skipPrevious() {}
        override fun toggleShuffle() {}
        override fun setShuffleModeEnabled(enabled: Boolean) {}
        override fun cycleRepeatMode() {}
    }

    private class FakeMusicRepository : MusicRepository {
        val songsFlow = MutableStateFlow<List<Song>>(emptyList())
        override fun getSongs(): Flow<List<Song>> = songsFlow
        override fun getAlbums(): Flow<List<Album>> = songsFlow.map { LocalMusicSource.deriveAlbums(it) }
        override fun getArtists(): Flow<List<Artist>> = songsFlow.map { LocalMusicSource.deriveArtists(it) }
        override fun getPlaylists(): Flow<List<Playlist>> = emptyFlow()
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = emptyFlow()
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = emptyFlow()
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = emptyFlow()
        override fun searchSongs(query: String): Flow<List<Song>> = emptyFlow()
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = emptyFlow()
        override suspend fun isFavorite(songId: MediaId): Boolean = false
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = flowOf(false)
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
        override fun observeDownloads(): Flow<List<Download>> = flowOf(emptyList())
        override fun observeDownload(id: Long): Flow<Download?> = flowOf(null)
        override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability = DownloadCapability.NotDownloadable
        override suspend fun enqueue(item: DiscoveryItem): Long = 0L
        override suspend fun pause(id: Long) {}
        override suspend fun cancel(id: Long) {}
        override suspend fun retry(id: Long) {}
        override suspend fun remove(id: Long) {}
        override suspend fun clearCompleted() {}
    }

    private class FakeCollectionLibraryRepository : CollectionLibraryRepository {
        val savedAlbumsFlow = MutableStateFlow<List<SavedAlbumRecord>>(emptyList())
        val followedArtistsFlow = MutableStateFlow<List<FollowedArtistRecord>>(emptyList())
        var failNextToggle = false

        override fun observeSavedAlbums(): Flow<List<SavedAlbumRecord>> = savedAlbumsFlow
        override fun observeFollowedArtists(): Flow<List<FollowedArtistRecord>> = followedArtistsFlow

        override fun observeIsAlbumSaved(target: AlbumSaveTarget): Flow<Boolean> =
            savedAlbumsFlow.map { list -> list.any { it.albumKey == target.stableKey } }

        override suspend fun toggleSaveAlbum(target: AlbumSaveTarget): Boolean {
            if (failNextToggle) {
                failNextToggle = false
                throw IllegalStateException("Disk write failed")
            }
            val exists = savedAlbumsFlow.value.any { it.albumKey == target.stableKey }
            savedAlbumsFlow.value = if (exists) {
                savedAlbumsFlow.value.filterNot { it.albumKey == target.stableKey }
            } else {
                savedAlbumsFlow.value + SavedAlbumRecord(
                    albumKey = target.stableKey,
                    localAlbumId = target.localAlbumId,
                    providerId = target.providerId,
                    providerAlbumId = target.providerAlbumId,
                    routeToken = target.routeToken,
                    title = target.title,
                    artistName = target.artistName,
                    year = target.year,
                    trackCount = target.trackCount,
                    editionTag = target.editionTag,
                    releaseType = target.releaseType
                )
            }
            return !exists
        }

        override fun observeIsArtistFollowed(target: ArtistFollowTarget): Flow<Boolean> =
            followedArtistsFlow.map { list -> list.any { it.artistKey == target.stableKey } }

        override suspend fun toggleFollowArtist(target: ArtistFollowTarget): Boolean {
            if (failNextToggle) {
                failNextToggle = false
                throw IllegalStateException("Disk write failed")
            }
            val exists = followedArtistsFlow.value.any { it.artistKey == target.stableKey }
            followedArtistsFlow.value = if (exists) {
                followedArtistsFlow.value.filterNot { it.artistKey == target.stableKey }
            } else {
                followedArtistsFlow.value + FollowedArtistRecord(
                    artistKey = target.stableKey,
                    localArtistId = target.localArtistId,
                    providerId = target.providerId,
                    providerArtistId = target.providerArtistId,
                    routeToken = target.routeToken,
                    name = target.name
                )
            }
            return !exists
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        permissionManager = PermissionManager(context)
        val app = context.applicationContext as Application
        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        shadowOf(app).grantPermissions(perm)
        Settings.Global.putFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)

        fakeMusicRepo = FakeMusicRepository()
        fakeDownloadRepo = FakeDownloadRepository()
        fakePlayback = FakePlaybackController()
        fakeCollectionRepo = FakeCollectionLibraryRepository()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun heroCollapseMotion_tracksM1AndM2CurvesAndRespectsReducedMotion() {
        val rest = ReducedMotionPolicy.resolveHeroCollapseMotion(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffsetPx = 0f,
            collapseRangePx = 200f,
            isReducedMotion = false
        )
        assertThat(rest.progress).isEqualTo(0f)
        assertThat(rest.artworkScale).isEqualTo(1f)
        assertThat(rest.artworkAlpha).isEqualTo(1f)
        assertThat(rest.heroTitleAlpha).isEqualTo(1f)
        assertThat(rest.showStickyBar).isFalse()

        val mid = ReducedMotionPolicy.resolveHeroCollapseMotion(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffsetPx = 100f,
            collapseRangePx = 200f,
            isReducedMotion = false
        )
        assertThat(mid.progress).isWithin(0.01f).of(0.5f)
        assertThat(mid.artworkTranslationPx).isWithin(0.01f).of(-35f)
        assertThat(mid.backdropTranslationPx).isWithin(0.01f).of(-25f)
        assertThat(mid.artworkScale).isWithin(0.01f).of(0.93f)
        assertThat(mid.heroTitleAlpha).isEqualTo(1f)
        assertThat(mid.showStickyBar).isFalse()

        val collapsed = ReducedMotionPolicy.resolveHeroCollapseMotion(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffsetPx = 190f,
            collapseRangePx = 200f,
            isReducedMotion = false
        )
        assertThat(collapsed.showStickyBar).isTrue()
        assertThat(collapsed.artworkAlpha).isEqualTo(0f)
        assertThat(collapsed.heroTitleAlpha).isEqualTo(0f)

        // Reduced motion zeroes parallax & scale while snapping sticky bar without overlap
        val reducedMid = ReducedMotionPolicy.resolveHeroCollapseMotion(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffsetPx = 190f,
            collapseRangePx = 200f,
            isReducedMotion = true
        )
        assertThat(reducedMid.artworkTranslationPx).isEqualTo(0f)
        assertThat(reducedMid.backdropTranslationPx).isEqualTo(0f)
        assertThat(reducedMid.artworkScale).isEqualTo(1f)
        assertThat(reducedMid.showStickyBar).isTrue()
        assertThat(reducedMid.heroTitleAlpha).isEqualTo(0f)
    }

    @Test
    fun collectionSharedArtworkKey_preventsEditionCollisionAndHandlesNulls() {
        val cover = "https://example.com/shared_cover.jpg"
        val stdKey = collectionArtworkSharedKey("album", "album_std|$cover")
        val dlxKey = collectionArtworkSharedKey("album", "album_dlx|$cover")
        assertThat(stdKey).isNotNull()
        assertThat(dlxKey).isNotNull()
        assertThat(stdKey).isNotEqualTo(dlxKey)
        assertThat(collectionArtworkSharedKey("album", null)).isNull()
        assertThat(collectionArtworkSharedKey("album", "   ")).isNull()
    }

    @Test
    fun artistScreen_rendersProgressiveSectionsCategorizedShelvesAndRealFollowPersistence() {
        val catalogTracks = (1..7).map { idx ->
            CatalogTrack(
                providerId = "audius",
                providerTrackId = "tr_$idx",
                title = "Track $idx",
                artist = "Kaavish",
                album = "Gunkali",
                durationMs = 200_000L,
                genres = listOf("Acoustic", "Pop"),
                availability = TrackAvailability.Streamable(true)
            )
        }
        val remoteAlbums = listOf(
            CatalogAlbum(
                providerId = "audius",
                providerAlbumId = "lp_1",
                title = "Gunkali",
                artist = "Kaavish",
                year = 2020,
                trackCount = 10,
                collectionType = "album"
            ),
            CatalogAlbum(
                providerId = "audius",
                providerAlbumId = "sg_1",
                title = "Tere Pyaar Mein",
                artist = "Kaavish",
                year = 2022,
                trackCount = 1,
                collectionType = "single"
            ),
            CatalogAlbum(
                providerId = "audius",
                providerAlbumId = "cmp_1",
                title = "Kaavish Greatest Hits",
                artist = "Kaavish",
                year = 2024,
                trackCount = 15,
                collectionType = "compilation"
            )
        )
        val fakeCatalog = object : CatalogRepository {
            override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?) = CatalogBatchResult<CatalogTrack>(emptyList())
            override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) = CatalogBatchResult<CatalogAlbum>(emptyList())
            override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) = CatalogBatchResult<CatalogArtist>(emptyList())
            override suspend fun getAlbum(providerId: String, providerAlbumId: String) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getAlbum")
            override suspend fun getArtist(providerId: String, providerArtistId: String) =
                com.arclune.domain.catalog.CatalogResult.Success(
                    CatalogArtistResolution(
                        artist = CatalogArtist(
                            providerId = providerId,
                            providerArtistId = providerArtistId,
                            name = "Kaavish",
                            genres = listOf("Acoustic", "Pop"),
                            albums = remoteAlbums,
                            topTracks = catalogTracks,
                            bio = "Verified duo rooted in acoustic minimalism and classical composition.",
                            isVerified = true
                        ),
                        albumsStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false),
                        tracksStatus = CatalogEnrichmentStatus.Loaded(isEmpty = false)
                    )
                )
            override suspend fun getArtistAlbums(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Success(remoteAlbums)
            override suspend fun getArtistTracks(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Success(catalogTracks)
            override suspend fun getRelatedTracks(providerId: String, providerTrackId: String, limit: Int, offset: Int) =
                com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getRelatedTracks")
            override fun supportsArtistDetail(providerId: String) = true
            override fun supportsAlbumDetail(providerId: String) = true
        }

        val route = CatalogCollectionRoute.artistRouteIdOrNull("audius", "kaavish-1")!!
        val deps = CollectionDetailSongActionDependencies(
            musicRepository = fakeMusicRepo,
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(fakeMusicRepo),
            songDownloadHelper = SongDownloadHelper(ObserveDownloadsUseCase(fakeDownloadRepo), EnqueueDownloadUseCase(fakeDownloadRepo))
        )
        val vm = ArtistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to route)),
            getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(fakePlayback),
            defaultDispatcher = testDispatcher,
            actionDependencies = deps,
            catalogRepository = fakeCatalog,
            collectionLibraryRepository = fakeCollectionRepo
        )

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
                val nodes = activity.allNodes()
                // Verified badge + progressive jump pills + categorized shelves + Popular 5-row cap
                assertThat(nodes.any { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().contains("Verified artist") }).isTrue()
                assertThat(nodes.any { it.hasExactText("Popular") }).isTrue()
                assertThat(nodes.any { it.hasExactText("Albums") }).isTrue()
                assertThat(nodes.any { it.hasExactText("Singles & EPs") }).isTrue()
                assertThat(nodes.any { it.hasExactText("Compilations") }).isTrue()
                assertThat(nodes.any { it.hasText("Show all 7 popular tracks") }).isTrue()
                // Track 6 hidden until progressive expand
                assertThat(nodes.any { it.hasExactText("Track 6") }).isFalse()
                assertThat(nodes.any { it.hasExactText("Complete Catalogue") }).isTrue()
                assertThat(nodes.any { it.hasExactText("ABOUT & CREDITS") }).isTrue()
                // Collaborations omitted cleanly because none exist
                assertThat(nodes.any { it.hasExactText("Collaborations & Appearances") }).isFalse()

                // Follow button reflects failed persistence honestly (no optimistic lie)
                fakeCollectionRepo.failNextToggle = true
                activity.clickNodeWithContentDescription("Follow Kaavish")
                pump()
                val afterFail = activity.allNodes()
                assertThat(afterFail.any { it.hasText("Disk write failed") }).isTrue()
                assertThat(activity.findNodeByContentDescription("Following Kaavish")).isNull()

                // Successful persisted follow updates button cleanly
                activity.clickNodeWithContentDescription("Follow Kaavish")
                pump()
                assertThat(activity.findNodeByContentDescription("Following Kaavish")).isNotNull()
                assertThat(fakeCollectionRepo.followedArtistsFlow.value).hasSize(1)
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun albumScreen_separatesEditionsShowsOtherEditionsAndPersistsSave() {
        fun localSong(id: String, title: String, album: String, disc: Int, track: Int) = Song(
            id = MediaId(id),
            title = title,
            artist = "Kaavish",
            album = album,
            durationMs = 200_000L,
            source = SongSource.DEVICE,
            uri = dummyUri,
            discNumber = disc,
            trackNumber = track,
            year = 2020
        )
        val std1 = localSong("s1", "Intro", "Gunkali", disc = 1, track = 1)
        val std2 = localSong("s2", "Outtro", "Gunkali", disc = 2, track = 1)
        val dlx1 = localSong("d1", "Bonus Acoustic", "Gunkali (Deluxe Edition)", disc = 1, track = 1)
        fakeMusicRepo.songsFlow.value = listOf(std1, std2, dlx1)

        val stdAlbumId = LocalMusicSource.canonicalAlbumId(std1).value
        val dlxAlbumId = LocalMusicSource.canonicalAlbumId(dlx1).value
        val deps = CollectionDetailSongActionDependencies(
            musicRepository = fakeMusicRepo,
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(fakeMusicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(fakeMusicRepo),
            songDownloadHelper = SongDownloadHelper(ObserveDownloadsUseCase(fakeDownloadRepo), EnqueueDownloadUseCase(fakeDownloadRepo))
        )
        val vm = AlbumDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to stdAlbumId)),
            getSongsUseCase = GetSongsUseCase(fakeMusicRepo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(fakePlayback),
            defaultDispatcher = testDispatcher,
            actionDependencies = deps,
            catalogRepository = object : CatalogRepository {
                override suspend fun searchTracks(query: String, limit: Int, offset: Int, providerFilter: String?) = CatalogBatchResult<CatalogTrack>(emptyList())
                override suspend fun searchAlbums(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) = CatalogBatchResult<CatalogAlbum>(emptyList())
                override suspend fun searchArtists(query: String, limitPerProvider: Int, offset: Int, providerFilter: String?) = CatalogBatchResult<CatalogArtist>(emptyList())
                override suspend fun getAlbum(providerId: String, providerAlbumId: String) =
                    com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getAlbum")
                override suspend fun getArtist(providerId: String, providerArtistId: String) =
                    com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getArtist")
                override suspend fun getArtistAlbums(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                    com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getArtistAlbums")
                override suspend fun getArtistTracks(providerId: String, providerArtistId: String, limit: Int, offset: Int) =
                    com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getArtistTracks")
                override suspend fun getRelatedTracks(providerId: String, providerTrackId: String, limit: Int, offset: Int) =
                    com.arclune.domain.catalog.CatalogResult.Unsupported(providerId, "getRelatedTracks")
                override fun supportsArtistDetail(providerId: String) = false
                override fun supportsAlbumDetail(providerId: String) = false
            },
            collectionLibraryRepository = fakeCollectionRepo
        )
        var clickedOtherEditionId: String? = null

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 3600,
                content = {
                    ArcluneTheme {
                        AlbumDetailScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false,
                            onAlbumClick = { clickedOtherEditionId = it }
                        )
                    }
                }
            ) { pump ->
                val nodes = activity.allNodes(height = 3600)
                // Multi-disc grouping shown without mixing Deluxe bonus track into Standard tracklist
                assertThat(nodes.any { it.hasExactText("Disc 1") }).isTrue()
                assertThat(nodes.any { it.hasExactText("Disc 2") }).isTrue()
                assertThat(nodes.any { it.hasExactText("Bonus Acoustic") }).isFalse()

                // Other Editions shelf surfaces Deluxe distinctly and routes cleanly on click
                assertThat(nodes.any { it.hasExactText("Other Editions") }).isTrue()
                assertThat(nodes.any { it.hasExactText("Gunkali (Deluxe Edition)") }).isTrue()
                activity.clickNodeWithText("Gunkali (Deluxe Edition)")
                pump()
                assertThat(clickedOtherEditionId).isEqualTo(dlxAlbumId)

                // Persist Bookmark Album
                activity.clickNodeWithContentDescription("Bookmark Gunkali")
                pump()
                assertThat(activity.findNodeByContentDescription("Bookmarked Gunkali")).isNotNull()
                assertThat(fakeCollectionRepo.savedAlbumsFlow.value.map { it.title }).containsExactly("Gunkali")
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun fullPlayer_creditsCardDisplaysSeparatedMetadataAndPlaybackSourcesCleanly() {
        val streamWithAppleMetadata = Song(
            id = MediaId("online:jiosaavn:101"),
            title = "Gunkali",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 240_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "101",
            metadataProviderId = "itunes",
            metadataAlbumId = "apple_alb_1",
            metadataArtistId = "apple_art_1",
            metadataProvenance = CatalogProvenance(
                metadataProviderId = "itunes",
                metadataTrackId = "apple_tr_1",
                metadataAlbumId = "apple_alb_1",
                metadataArtistId = "apple_art_1",
                playbackProviderId = "jiosaavn",
                playbackTrackId = "101"
            )
        )
        fakePlayback.stateFlow.value = PlaybackState(currentSong = streamWithAppleMetadata, isPlaying = true, durationMs = 240_000L)

        val fakeLyricsRepo = object : LyricsRepository {
            override val lyricsState: StateFlow<LyricsState> = MutableStateFlow(LyricsState.Unavailable)
            override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
            override suspend fun getLyricsOffsetMs(songId: String) = 0L
            override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
        }
        val fakeSettingsRepo = object : SettingsRepository {
            override val isDarkTheme = flowOf(true)
            override val isVisualizerEnabled = flowOf(false)
            override val visualizerModeIndex = flowOf(0)
            override val visualizerSensitivity = flowOf(1f)
            override suspend fun setDarkTheme(isDark: Boolean) {}
            override suspend fun setVisualizerModeIndex(index: Int) {}
            override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
        }
        val fakeVisualizerController = object : VisualizerController {
            override val visualizerState: StateFlow<VisualizerState> = MutableStateFlow(VisualizerState())
            override fun attach(sessionId: Int) {}
            override fun setPlaying(isPlaying: Boolean) {}
            override fun release() {}
        }
        val vmStore = androidx.lifecycle.ViewModelStore()
        val vm = MainPlayerViewModel(
            playbackController = fakePlayback,
            queueManager = QueueManager(),
            getLyricsUseCase = GetLyricsUseCase(fakeLyricsRepo),
            visualizerController = fakeVisualizerController,
            persistStreamedSongUseCase = Mockito.mock(PersistStreamedSongUseCase::class.java),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(fakeMusicRepo),
            settingsRepository = fakeSettingsRepo,
            songDownloadHelper = SongDownloadHelper(ObserveDownloadsUseCase(fakeDownloadRepo), EnqueueDownloadUseCase(fakeDownloadRepo)),
            lyricsRepository = fakeLyricsRepo,
            musicRepository = fakeMusicRepo
        ).also { vmStore.put("player", it) }

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    PlayerScreen(viewModel = vm)
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            val nodes = activity.allNodes(height = 3600)
            assertThat(nodes.any { it.hasExactText("Credits") }).isTrue()
            assertThat(nodes.any { it.hasExactText("Playback") }).isTrue()
            assertThat(nodes.any { it.hasExactText("Online Stream") }).isTrue()
            assertThat(nodes.any { it.hasText("Apple Music") }).isFalse()
            assertThat(nodes.any { it.hasText("JioSaavn") }).isFalse()
        } finally {
            vmStore.clear()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.allNodes(width: Int = 1080, height: Int = 2800): List<SemanticsNode> {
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

    private fun ComponentActivity.findNodeByContentDescription(description: String): SemanticsNode? {
        return allNodes(height = 3600).firstOrNull { node ->
            node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == description }
        }
    }

    private fun ComponentActivity.clickNodeWithContentDescription(description: String) {
        val target = checkNotNull(
            allNodes(height = 3600).firstOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty().any { it == description }
            }
        ) { "No clickable semantics node with contentDescription '$description'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun ComponentActivity.clickNodeWithText(text: String) {
        val target = checkNotNull(
            allNodes(height = 3600).lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    node.findAllNodes().any { it.hasText(text) }
            }
        ) { "No clickable semantics node containing '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }
}
