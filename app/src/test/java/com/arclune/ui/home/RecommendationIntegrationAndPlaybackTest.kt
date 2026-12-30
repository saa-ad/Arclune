package com.arclune.ui.home

import android.content.ContentResolver
import android.content.Context
import android.database.MatrixCursor
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.media.ArtworkDataSource
import com.arclune.data.media.MediaStoreDataSource
import com.arclune.data.repository.MusicRepositoryImpl
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.InteractedPlaylist
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetHomeRecommendationsUseCase
import com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.SongResolver
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class RecommendationIntegrationAndPlaybackTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var db: ArcluneDatabase
    private lateinit var tmpDir: File

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()
        tmpDir = File(
            ApplicationProvider.getApplicationContext<Context>().cacheDir,
            "rec-test-${System.nanoTime()}"
        ).apply { mkdirs() }
    }

    @After
    fun tearDown() {
        db.close()
        tmpDir.deleteRecursively()
        Dispatchers.resetMain()
    }

    @Test
    fun permissionDenied_preservesDownloadedAndSavedTracks_andNonPermissionErrorsPropagate() = runTest(testDispatcher) {
        val audioFile = File(tmpDir, "dl.mp3").apply { writeText("audio") }
        db.downloadDao().upsert(
            DownloadEntity(
                provider = "jamendo",
                providerItemId = "dl_1",
                title = "Downloaded Song",
                artist = "Offline Artist",
                album = "Offline Album",
                durationMs = 180_000L,
                destinationPath = audioFile.absolutePath,
                localAudioUri = "file://${audioFile.absolutePath}",
                isDownloaded = true,
                status = DownloadStatus.COMPLETED.name,
                progress = 100
            )
        )
        val savedSource = SavedProviderTrackDataSource(db.savedProviderTrackDao(), emptyList(), testDispatcher)
        savedSource.saveTrack(
            ProviderTrack(
                providerId = "jiosaavn",
                providerTrackId = "js_1",
                title = "Saved Stream",
                artist = "Stream Artist",
                album = "Stream Album",
                genres = listOf("Indie", "Acoustic")
            )
        )
        val downloadedSource = DownloadedMediaDataSource(db.downloadDao(), testDispatcher)

        val deniedMediaStore = mock(MediaStoreDataSource::class.java)
        whenever(deniedMediaStore.querySongs()).thenThrow(SecurityException("READ_MEDIA_AUDIO denied"))
        val localSource = LocalMusicSource(deniedMediaStore, null, null, testDispatcher)

        val repo = MusicRepositoryImpl(
            localMusicSource = localSource,
            downloadedMediaDataSource = downloadedSource,
            savedProviderTrackDataSource = savedSource,
            favoriteDao = db.favoriteDao(),
            playlistDao = db.playlistDao(),
            playlistSongDao = db.playlistSongDao(),
            historyDao = db.historyDao()
        )

        val songs = repo.getSongs().first()
        assertThat(songs.map { it.title }).containsExactly("Downloaded Song", "Saved Stream")
        assertThat(songs.first { it.title == "Saved Stream" }.effectiveGenres())
            .containsExactly("Indie", "Acoustic")
            .inOrder()

        // Non-SecurityException repository errors must NOT be swallowed as permission denial
        val brokenMediaStore = mock(MediaStoreDataSource::class.java)
        whenever(brokenMediaStore.querySongs()).thenThrow(IllegalStateException("Corrupted cursor"))
        val brokenLocal = LocalMusicSource(brokenMediaStore, null, null, testDispatcher)
        val brokenRepo = MusicRepositoryImpl(
            localMusicSource = brokenLocal,
            downloadedMediaDataSource = downloadedSource,
            savedProviderTrackDataSource = savedSource,
            favoriteDao = db.favoriteDao(),
            playlistDao = db.playlistDao(),
            playlistSongDao = db.playlistSongDao(),
            historyDao = db.historyDao()
        )
        var threwIllegalState = false
        try {
            brokenRepo.getSongs().first()
        } catch (_: IllegalStateException) {
            threwIllegalState = true
        }
        assertThat(threwIllegalState).isTrue()
    }

    @Test
    @Config(sdk = [Build.VERSION_CODES.R])
    fun mediaStoreDataSource_extractsGenresSafelyOnApi30Plus() = runTest(testDispatcher) {
        val context = mock(Context::class.java)
        val resolver = mock(ContentResolver::class.java)
        val artwork = mock(ArtworkDataSource::class.java)
        whenever(context.contentResolver).thenReturn(resolver)
        whenever(artwork.getArtworkUriForAlbum(any())).thenReturn(null)

        val cursor = MatrixCursor(
            arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.TRACK,
                MediaStore.Audio.Media.YEAR,
                MediaStore.Audio.Media.DATE_ADDED,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.RELATIVE_PATH,
                MediaStore.Audio.Media.ALBUM_ARTIST,
                MediaStore.Audio.Media.GENRE
            )
        )
        cursor.addRow(
            arrayOf<Any?>(
                101L,
                "Aurora",
                "Synth",
                "Dawn",
                1L,
                210_000L,
                1,
                2024,
                500L,
                1024L,
                "aurora.mp3",
                "Music/",
                "Synth",
                "Synthwave, Ambient"
            )
        )
        cursor.addRow(
            arrayOf<Any?>(
                102L,
                "NoGenre",
                "Artist",
                "Album",
                2L,
                190_000L,
                2,
                2023,
                400L,
                1024L,
                "nogenre.mp3",
                "Music/",
                null,
                "<unknown>"
            )
        )

        whenever(
            resolver.query(
                org.mockito.kotlin.eq(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull()
            )
        ).thenReturn(cursor)
        whenever(
            resolver.query(
                org.mockito.kotlin.eq(MediaStore.Audio.Genres.EXTERNAL_CONTENT_URI),
                anyOrNull(),
                anyOrNull(),
                anyOrNull(),
                anyOrNull()
            )
        ).thenReturn(null)

        val ds = MediaStoreDataSource(context, testDispatcher, artwork)
        val songs = ds.querySongs()
        assertThat(songs).hasSize(2)
        assertThat(songs[0].genre).isEqualTo("Synthwave")
        assertThat(songs[0].genres).containsExactly("Synthwave", "Ambient").inOrder()
        assertThat(songs[1].genre).isNull()
        assertThat(songs[1].genres).isEmpty()
    }

    @Test
    fun itunesMetadataVsPreviewOnly_distinguishedThroughSavedSourceAndSongResolver(): Unit = runBlocking {
        // 1. Standalone iTunes preview row without full provider -> classified as SongSource.PREVIEW (never full)
        val noFullProviderSource = SavedProviderTrackDataSource(db.savedProviderTrackDao(), emptyList(), testDispatcher)
        val standaloneId = noFullProviderSource.saveTrack(
            ProviderTrack(
                providerId = "iTunes",
                providerTrackId = "it_preview_only",
                title = "Sample Cut",
                artist = "Apple Artist",
                album = "Sample Album",
                previewUrl = "https://audio-ssl.itunes.apple.com/sample.m4a",
                genres = listOf("Pop")
            )
        )
        val previewSong = noFullProviderSource.getSavedTrackById(standaloneId)!!
        assertThat(previewSong.source).isEqualTo(SongSource.PREVIEW)
        assertThat(previewSong.isPreviewOnly).isTrue()
        assertThat(SongResolver.hasFullPlaybackPath(emptyList(), previewSong)).isFalse()

        // 2. iTunes metadata bridged through a full-capable MusicProvider resolves to genuine full playback
        val resolvedTrack = ProviderTrack(
            providerId = "itunes",
            providerTrackId = "it_preview_only",
            title = "Sample Cut",
            artist = "Apple Artist",
            streamUri = "https://full.example.com/sample.mp4"
        )
        var currentTrackResult: Result<ProviderTrack?> = Result.Success(resolvedTrack)
        var currentPlaybackCap: PlaybackCapability =
            PlaybackCapability.FullPlayback("https://full.example.com/sample.mp4")
        val bridgedProvider = object : MusicProvider {
            override val providerId: String = "itunes"
            override val providerName: String = "iTunes Bridged"
            override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
                Result.Success(emptyList())
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> =
                currentTrackResult
            override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
                currentPlaybackCap
            override suspend fun getDownloadCapability(track: ProviderTrack) =
                com.arclune.domain.model.DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> =
                Result.Success(null)
            override suspend fun getDownloadInfo(track: ProviderTrack): Result<com.arclune.domain.provider.DownloadInfo?> =
                Result.Success(null)
        }

        val bridgedSource = SavedProviderTrackDataSource(
            db.savedProviderTrackDao(),
            listOf(bridgedProvider),
            testDispatcher
        )
        val awaitingSong = bridgedSource.getSavedTrackById(standaloneId)!!
        assertThat(awaitingSong.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
        assertThat(awaitingSong.uri).isEqualTo(Uri.EMPTY)
        assertThat(awaitingSong.isSavedProviderTrack).isTrue()
        assertThat(SongResolver.hasFullPlaybackPath(listOf(bridgedProvider), awaitingSong)).isTrue()

        val resolver = SongResolver(listOf(bridgedProvider), testDispatcher)
        val fullResolved = resolver.resolve(awaitingSong)
        assertThat(fullResolved.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
        assertThat(fullResolved.uri.toString()).isEqualTo("https://full.example.com/sample.mp4")

        // 3. If upstream only exposes PreviewOnly during resolution, SongResolver marks PREVIEW honestly
        currentPlaybackCap = PlaybackCapability.PreviewOnly("https://audio-ssl.itunes.apple.com/sample.m4a")
        val previewResolved = resolver.resolve(awaitingSong)
        assertThat(previewResolved.source).isEqualTo(SongSource.PREVIEW)
        assertThat(previewResolved.isPreviewOnly).isTrue()

        // 4. Failed upstream resolution keeps Uri.EMPTY (no false playable track)
        currentTrackResult = Result.Error(RuntimeException("offline"))
        val failedResolved = resolver.resolve(awaitingSong)
        assertThat(failedResolved.uri).isEqualTo(Uri.EMPTY)
    }

    @Test
    fun homeViewModel_unrelatedPlaylistChangeDoesNotRecomputeRecommendations_whileFavoriteUpdateDoes(): Unit = runBlocking {
        val fav = Song(
            id = MediaId("s1"),
            title = "Seed",
            artist = "Aric",
            album = "A1",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("file:///music/s1.mp3"),
            genre = "Indie"
        )
        val candidate = fav.copy(
            id = MediaId("s2"),
            title = "Candidate",
            album = "A2",
            uri = Uri.parse("file:///music/s2.mp3")
        )
        val candidate2 = fav.copy(
            id = MediaId("s3"),
            title = "Candidate 2",
            album = "A3",
            uri = Uri.parse("file:///music/s3.mp3")
        )
        val songsFlow = MutableStateFlow(listOf(fav, candidate, candidate2))
        val favoritesFlow = MutableStateFlow(setOf(fav.id))
        val playlistsFlow = MutableStateFlow(listOf(Playlist(1L, "Road Trip", songCount = 0)))

        val generateCount = AtomicInteger(0)
        val mockRepo = mock(MusicRepository::class.java)
        whenever(mockRepo.getSongs()).thenReturn(songsFlow)
        whenever(mockRepo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        whenever(mockRepo.getFavoriteSongIds()).thenReturn(favoritesFlow)
        whenever(mockRepo.getPlaylists()).thenReturn(playlistsFlow)
        whenever(mockRepo.getPlaylistSongs(any())).thenReturn(flowOf(emptyList()))
        val repo = object : MusicRepository by mockRepo {
            override suspend fun getEquivalentSongIds(songId: MediaId): Set<String> {
                generateCount.incrementAndGet()
                return setOf(songId.value)
            }
        }

        val permissionManager = mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(true)
        val interactionUseCase = mock(GetMostInteractedPlaylistsUseCase::class.java)
        whenever(interactionUseCase()).thenReturn(flowOf(emptyList<InteractedPlaylist>()))
        val playlistSongsUseCase = mock(GetPlaylistSongsUseCase::class.java)
        whenever(playlistSongsUseCase(any())).thenReturn(flowOf(emptyList()))
        val playbackController = mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))

        val realUseCase = GetHomeRecommendationsUseCase(repo, providers = emptyList())

        val vm = HomeViewModel(
            getSongsUseCase = GetSongsUseCase(repo),
            getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(repo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repo),
            createPlaylistUseCase = CreatePlaylistUseCase(repo),
            getPlaylistsUseCase = GetPlaylistsUseCase(repo),
            getMostInteractedPlaylistsUseCase = interactionUseCase,
            getPlaylistSongsUseCase = playlistSongsUseCase,
            songDownloadHelper = SongDownloadHelper(
                mock(ObserveDownloadsUseCase::class.java),
                mock(EnqueueDownloadUseCase::class.java)
            ),
            musicRepository = repo,
            playbackController = playbackController,
            defaultDispatcher = testDispatcher,
            getHomeRecommendationsUseCase = realUseCase
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading) delay(20L)
        }
        assertThat(vm.uiState.value.isColdStartRecommendations).isFalse()
        assertThat(vm.uiState.value.recommendations.map { it.id.value }).containsExactly("s2", "s3")
        val initialEquivCalls = generateCount.get()
        assertThat(initialEquivCalls).isGreaterThan(0)

        // Rename playlist -> playlistsFlow emits, recommendations MUST NOT recompute
        playlistsFlow.value = listOf(Playlist(1L, "Renamed Road Trip", songCount = 0))
        withTimeout(5_000L) {
            while (vm.uiState.value.displayedPlaylists.firstOrNull()?.name != "Renamed Road Trip") {
                delay(20L)
            }
        }
        assertThat(generateCount.get()).isEqualTo(initialEquivCalls)

        // Add s2 to favorites -> recommendations recompute, excluding s2
        favoritesFlow.value = setOf(fav.id, candidate.id)
        withTimeout(5_000L) {
            while (vm.uiState.value.recommendations.size != 1) delay(20L)
        }
        assertThat(vm.uiState.value.recommendations.map { it.id.value }).containsExactly("s3")
        assertThat(generateCount.get()).isGreaterThan(initialEquivCalls)
    }

    @Test
    fun homeViewModel_supersededLoadCancelsPriorRecommendationsWithoutStaleState(): Unit = runBlocking {
        val staleSong = Song(
            id = MediaId("stale_1"),
            title = "Stale",
            artist = "Stale Artist",
            album = "Stale Album",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("file:///music/stale_1.mp3")
        )
        val freshSong = staleSong.copy(
            id = MediaId("fresh_1"),
            title = "Fresh",
            artist = "Fresh Artist",
            uri = Uri.parse("file:///music/fresh_1.mp3")
        )

        val callCount = AtomicInteger(0)
        val repo = mock(MusicRepository::class.java)
        whenever(repo.getSongs()).thenAnswer {
            if (callCount.getAndIncrement() == 0) {
                flow {
                    delay(200L)
                    emit(listOf(staleSong))
                }
            } else {
                flowOf(listOf(freshSong))
            }
        }
        whenever(repo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        whenever(repo.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        whenever(repo.getPlaylists()).thenReturn(flowOf(emptyList()))

        val permissionManager = mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(true)
        val interactionUseCase = mock(GetMostInteractedPlaylistsUseCase::class.java)
        whenever(interactionUseCase()).thenReturn(flowOf(emptyList()))
        val playlistSongsUseCase = mock(GetPlaylistSongsUseCase::class.java)
        whenever(playlistSongsUseCase(any())).thenReturn(flowOf(emptyList()))
        val playbackController = mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))

        val vm = HomeViewModel(
            getSongsUseCase = GetSongsUseCase(repo),
            getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(repo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repo),
            createPlaylistUseCase = CreatePlaylistUseCase(repo),
            getPlaylistsUseCase = GetPlaylistsUseCase(repo),
            getMostInteractedPlaylistsUseCase = interactionUseCase,
            getPlaylistSongsUseCase = playlistSongsUseCase,
            songDownloadHelper = SongDownloadHelper(
                mock(ObserveDownloadsUseCase::class.java),
                mock(EnqueueDownloadUseCase::class.java)
            ),
            musicRepository = repo,
            playbackController = playbackController,
            defaultDispatcher = testDispatcher
        )

        vm.loadHomeData(force = true)
        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.recommendations.isEmpty()) delay(20L)
        }
        delay(250L)
        assertThat(vm.uiState.value.recommendations.map { it.id.value }).containsExactly("fresh_1")
    }

    @Test
    @Config(sdk = [34])
    fun homeScreen_pickedForYouDisplaysColdStartAndPersonalizedSubtitlesPreservingSection(): Unit = runBlocking {
        val s1 = Song(
            id = MediaId("s1"),
            title = "Track One",
            artist = "Artist One",
            album = "Album One",
            durationMs = 180_000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("file:///music/s1.mp3")
        )
        val s2 = s1.copy(
            id = MediaId("s2"),
            title = "Track Two",
            artist = "Artist Two",
            uri = Uri.parse("file:///music/s2.mp3")
        )
        val favoritesFlow = MutableStateFlow<Set<MediaId>>(emptySet())
        val repo = mock(MusicRepository::class.java)
        whenever(repo.getSongs()).thenReturn(MutableStateFlow(listOf(s1, s2)))
        whenever(repo.getRecentlyPlayedSongs()).thenReturn(flowOf(emptyList()))
        whenever(repo.getFavoriteSongIds()).thenReturn(favoritesFlow)
        whenever(repo.getPlaylists()).thenReturn(flowOf(emptyList()))

        val permissionManager = mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(true)
        val interactionUseCase = mock(GetMostInteractedPlaylistsUseCase::class.java)
        whenever(interactionUseCase()).thenReturn(flowOf(emptyList()))
        val playlistSongsUseCase = mock(GetPlaylistSongsUseCase::class.java)
        whenever(playlistSongsUseCase(any())).thenReturn(flowOf(emptyList()))
        val playbackController = mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(PlaybackState()))

        val vm = HomeViewModel(
            getSongsUseCase = GetSongsUseCase(repo),
            getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(repo),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repo),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repo),
            createPlaylistUseCase = CreatePlaylistUseCase(repo),
            getPlaylistsUseCase = GetPlaylistsUseCase(repo),
            getMostInteractedPlaylistsUseCase = interactionUseCase,
            getPlaylistSongsUseCase = playlistSongsUseCase,
            songDownloadHelper = SongDownloadHelper(
                mock(ObserveDownloadsUseCase::class.java),
                mock(EnqueueDownloadUseCase::class.java)
            ),
            musicRepository = repo,
            playbackController = playbackController,
            defaultDispatcher = testDispatcher
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading || vm.uiState.value.recommendations.isEmpty()) delay(20L)
        }

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            RobolectricComposeHarness.withComposeSuspend(
                activity = activity,
                content = {
                    ArcluneTheme {
                        HomeScreen(
                            viewModel = vm,
                            currentPlayingSongId = null,
                            isPlaying = false
                        )
                    }
                }
            ) { pump ->
                val coldNodes = activity.allSemanticsNodes()
                assertThat(coldNodes.any { it.hasText("Picked for You") }).isTrue()
                assertThat(coldNodes.any { it.hasText("From your library") }).isTrue()

                favoritesFlow.value = setOf(s1.id)
                withTimeout(5_000L) {
                    while (vm.uiState.value.isColdStartRecommendations) delay(20L)
                }
                pump()

                val personalNodes = activity.allSemanticsNodes()
                assertThat(personalNodes.any { it.hasText("Picked for You") }).isTrue()
                assertThat(personalNodes.any { it.hasText("From your library & recent listening") }).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.allSemanticsNodes(): List<SemanticsNode> {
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
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2400)
        val out = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            out.add(node)
            node.children.forEach(::collect)
        }
        collect((root as RootForTest).semanticsOwner.rootSemanticsNode)
        return out
    }

    private fun SemanticsNode.hasText(expected: String): Boolean {
        val texts = config.getOrNull(SemanticsProperties.Text) ?: return false
        return texts.any { it.text == expected || it.text.contains(expected) }
    }
}
