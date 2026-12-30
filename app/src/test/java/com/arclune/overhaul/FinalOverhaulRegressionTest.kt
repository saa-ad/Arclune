package com.arclune.overhaul

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CancelDownloadUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.GetHomeCatalogDiscoveryUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PauseDownloadUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveDownloadUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import com.arclune.domain.usecase.RetryDownloadUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.cache.PlaybackStreamCacheManager
import com.arclune.ui.components.ArcluneFeedbackHub
import com.arclune.ui.components.ArcluneFeedbackKind
import com.arclune.ui.components.UserFriendlyErrorFormatter
import com.arclune.ui.components.resolveSongSourceLabel
import com.arclune.ui.downloads.DownloadsFilter
import com.arclune.ui.downloads.DownloadsViewModel
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.downloads.coalescedForUi
import com.arclune.ui.library.LibraryContentState
import com.arclune.ui.library.LibraryViewModel
import com.arclune.ui.library.SongSortOption
import com.arclune.ui.settings.ProviderTransparency
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class FinalOverhaulRegressionTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        durationMs: Long = 180_000L,
        dateAdded: Long = 100L,
        source: SongSource = SongSource.DEVICE,
        uri: Uri = Uri.parse("file:///music/$id.mp3"),
        genre: String? = null,
        genres: List<String> = emptyList(),
        providerId: String? = null,
        providerTrackId: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = uri,
        dateAdded = dateAdded,
        genre = genre,
        genres = genres,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    @Test
    fun songIsDownloaded_strictlyRequiresLocalFileOrContentUri() {
        val localDownload = song(
            id = "download_1",
            title = "Offline Song",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///data/user/0/com.arclune/files/downloads/offline.mp3")
        )
        val contentDownload = song(
            id = "download_2",
            title = "Content Song",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("content://media/external/audio/media/42")
        )
        val remoteStreamWithDownloadSource = song(
            id = "full:jiosaavn:abc",
            title = "Streamed Song",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://cdn.example.com/audio.mp4"),
            providerId = "jiosaavn",
            providerTrackId = "abc"
        )
        val unsavedCuratedTrack = song(
            id = "jiosaavn:xyz",
            title = "Curated Track",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "xyz"
        )
        val previewTrack = song(
            id = "preview:itunes:1",
            title = "Preview Track",
            source = SongSource.PREVIEW,
            uri = Uri.parse("https://audio-ssl.itunes.apple.com/preview.m4a"),
            providerId = "itunes",
            providerTrackId = "1"
        )

        assertThat(localDownload.isDownloaded).isTrue()
        assertThat(contentDownload.isDownloaded).isTrue()
        assertThat(remoteStreamWithDownloadSource.isDownloaded).isFalse()
        assertThat(unsavedCuratedTrack.isDownloaded).isFalse()
        assertThat(previewTrack.isDownloaded).isFalse()

        assertThat(resolveSongSourceLabel(localDownload)).isEqualTo("Offline Download (Local)")
        assertThat(resolveSongSourceLabel(remoteStreamWithDownloadSource)).isEqualTo("Online Stream")
        assertThat(resolveSongSourceLabel(unsavedCuratedTrack)).isEqualTo("Saved Online Track")
        assertThat(resolveSongSourceLabel(previewTrack)).isEqualTo("30s Preview")

        val filtered = LibraryViewModel.filterDownloadedSongs(
            listOf(localDownload, contentDownload, remoteStreamWithDownloadSource, unsavedCuratedTrack, previewTrack)
        )
        assertThat(filtered.map { it.id.value }).containsExactly("download_1", "download_2")

        val downloadMissingUri = song(
            id = "download_missing_uri",
            title = "Broken Download",
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY
        )
        val libraryState = com.arclune.ui.library.LibraryUiState(
            contentState = LibraryContentState.Loaded(
                songs = listOf(localDownload, contentDownload, remoteStreamWithDownloadSource, unsavedCuratedTrack, previewTrack, downloadMissingUri),
                albums = emptyList(),
                artists = emptyList(),
                playlists = emptyList()
            )
        )
        assertThat(libraryState.downloadedCount).isEqualTo(
            LibraryViewModel.filterDownloadedSongs(libraryState.songs).size
        )
        assertThat(libraryState.downloadedCount).isEqualTo(2)
    }

    @Test
    fun librarySortMenu_rapidRepeatedSortChangesAndConcurrentEmissions_convergeDeterministically() = runTest(testDispatcher) {
        val songsFlow = MutableStateFlow(
            listOf(
                song("s1", title = "Zephyr", artist = "BArtist", durationMs = 120_000L, dateAdded = 1L),
                song("s2", title = "Alpha", artist = "CArtist", durationMs = 300_000L, dateAdded = 3L),
                song("s3", title = "Middle", artist = "AArtist", durationMs = 200_000L, dateAdded = 2L)
            )
        )
        val getSongsUseCase = mock<GetSongsUseCase>()
        val getPlaylistsUseCase = mock<GetPlaylistsUseCase>()
        val localMusicSource = mock<LocalMusicSource>()
        val permissionManager = mock<PermissionManager>()
        val musicRepo = mock<MusicRepository>()

        whenever(getSongsUseCase.invoke()).thenReturn(songsFlow)
        whenever(getPlaylistsUseCase.invoke()).thenReturn(flowOf(emptyList()))
        whenever(permissionManager.hasAudioPermission()).thenReturn(true)
        whenever(musicRepo.getFavoriteSongIds()).thenReturn(flowOf(emptySet()))
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))

        val vm = LibraryViewModel(
            getSongsUseCase = getSongsUseCase,
            getPlaylistsUseCase = getPlaylistsUseCase,
            localMusicSource = localMusicSource,
            permissionManager = permissionManager,
            playSongUseCase = mock<PlaySongUseCase>(),
            toggleFavoriteUseCase = mock<ToggleFavoriteUseCase>(),
            addSongToPlaylistUseCase = mock<AddSongToPlaylistUseCase>(),
            removeDownloadUseCase = mock<RemoveDownloadUseCase>(),
            createPlaylistUseCase = mock<CreatePlaylistUseCase>(),
            songDownloadHelper = mock<SongDownloadHelper>(),
            musicRepository = musicRepo,
            defaultDispatcher = testDispatcher,
            renamePlaylistUseCase = mock<RenamePlaylistUseCase>(),
            deletePlaylistUseCase = mock<DeletePlaylistUseCase>(),
            setPlaylistCoverUseCase = null,
            bookmarksRepository = null
        )

        vm.checkPermissionAndLoad()
        advanceUntilIdle()

        // Stress rapid repeated sort toggles across every option alongside incoming emissions
        val sequence = listOf(
            SongSortOption.DURATION,
            SongSortOption.ARTIST,
            SongSortOption.TITLE,
            SongSortOption.DATE_ADDED,
            SongSortOption.ALBUM,
            SongSortOption.DURATION,
            SongSortOption.TITLE,
            SongSortOption.ARTIST
        )
        sequence.forEachIndexed { idx, opt ->
            vm.setSortOption(opt)
            if (idx % 3 == 0) {
                songsFlow.value = songsFlow.value + song(
                    "extra_$idx",
                    title = "Song $idx",
                    artist = "Z$idx",
                    durationMs = 150_000L + idx * 1000L,
                    dateAdded = 10L + idx
                )
            }
        }
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.sortOption).isEqualTo(SongSortOption.ARTIST)
        val loaded = state.contentState as LibraryContentState.Loaded
        val expectedOrder = loaded.songs.sortedWith(
            compareBy({ it.artist.lowercase() }, { it.title.lowercase() })
        ).map { it.id.value }
        assertThat(loaded.songs.map { it.id.value }).isEqualTo(expectedOrder)
    }

    @Test
    fun downloadsViewModel_preservesCompletedSizes_countsStatuses_andFiltersAccurately() = runTest(testDispatcher) {
        val downloadsFlow = MutableStateFlow(
            listOf(
                Download(
                    id = 1L, provider = "jiosaavn", providerItemId = "t1", title = "Done", artist = "A",
                    status = DownloadStatus.COMPLETED, progress = 100, downloadedBytes = 4_200_000L, totalBytes = 4_200_000L
                ),
                Download(
                    id = 2L, provider = "jiosaavn", providerItemId = "t2", title = "Active", artist = "B",
                    status = DownloadStatus.DOWNLOADING, progress = 42, downloadedBytes = 1_500_000L, totalBytes = 3_500_000L
                ),
                Download(
                    id = 3L, provider = "jiosaavn", providerItemId = "t3", title = "Waiting", artist = "C",
                    status = DownloadStatus.QUEUED, progress = 0, downloadedBytes = 0L, totalBytes = null
                ),
                Download(
                    id = 4L, provider = "jiosaavn", providerItemId = "t4", title = "Broken", artist = "D",
                    status = DownloadStatus.FAILED, progress = 15, downloadedBytes = 200_000L,
                    errorMessage = "java.io.IOException: failed to connect"
                )
            )
        )
        val observeUseCase = mock<ObserveDownloadsUseCase>()
        whenever(observeUseCase.invoke()).thenReturn(downloadsFlow)

        val vm = DownloadsViewModel(
            observeDownloadsUseCase = observeUseCase,
            pauseDownloadUseCase = mock<PauseDownloadUseCase>(),
            cancelDownloadUseCase = mock<CancelDownloadUseCase>(),
            retryDownloadUseCase = mock<RetryDownloadUseCase>(),
            removeDownloadUseCase = mock<RemoveDownloadUseCase>(),
            downloadedMediaDataSource = mock<DownloadedMediaDataSource>(),
            playSongUseCase = mock<PlaySongUseCase>()
        )
        advanceUntilIdle()

        val state = vm.uiState.value
        assertThat(state.downloadedCount).isEqualTo(1)
        assertThat(state.activeCount).isEqualTo(1)
        assertThat(state.queuedCount).isEqualTo(1)
        assertThat(state.failedCount).isEqualTo(1)
        assertThat(state.totalDownloadedBytes).isEqualTo(4_200_000L)

        // Raw exception text sanitized before reaching UI
        val failedItem = state.downloads.first { it.id == 4L }
        assertThat(failedItem.errorMessage).doesNotContain("IOException")

        // Filter switching works accurately
        vm.selectFilter(DownloadsFilter.DOWNLOADED)
        assertThat(vm.uiState.value.visibleDownloads.map { it.title }).containsExactly("Done")
        vm.selectFilter(DownloadsFilter.FAILED)
        assertThat(vm.uiState.value.visibleDownloads.map { it.title }).containsExactly("Broken")

        // Active byte bucketing stays granular (64 KB) while completed bytes remain exact
        val bucketed = downloadsFlow.value[1].coalescedForUi()
        assertThat(bucketed.downloadedBytes).isEqualTo((1_500_000L / 65_536L) * 65_536L)
    }

    @Test
    fun homeCatalogDiscovery_derivesDiverseArtistAndGenreSeeds_andSpreadsShelves() = runTest(testDispatcher) {
        val repo = mock<CatalogRepository>()
        whenever(
            repo.searchAlbums(
                query = any(),
                limitPerProvider = any(),
                offset = any(),
                providerFilter = org.mockito.kotlin.anyOrNull(),
                excludedProviders = any()
            )
        ).thenReturn(
            CatalogBatchResult(
                items = listOf(
                    CatalogAlbum(providerId = "jiosaavn", providerAlbumId = "alb1", title = "Night Tape", artist = "Artist One", year = 2024, trackCount = 8),
                    CatalogAlbum(providerId = "jiosaavn", providerAlbumId = "alb2", title = "Solar Drift", artist = "Artist Two", year = 2025, trackCount = 10)
                ),
                succeededProviders = setOf("jiosaavn")
            )
        )
        whenever(
            repo.searchArtists(
                query = any(),
                limitPerProvider = any(),
                offset = any(),
                providerFilter = org.mockito.kotlin.anyOrNull(),
                excludedProviders = any()
            )
        ).thenReturn(
            CatalogBatchResult(
                items = listOf(CatalogArtist("jiosaavn", "art1", "Artist One", null)),
                succeededProviders = setOf("jiosaavn")
            )
        )
        whenever(
            repo.searchTracks(
                query = any(),
                limit = any(),
                offset = any(),
                providerFilter = org.mockito.kotlin.anyOrNull(),
                excludedProviders = any()
            )
        ).thenReturn(
            CatalogBatchResult(
                items = listOf(
                    CatalogTrack(providerId = "jiosaavn", providerTrackId = "tr1", title = "Song 1", artist = "Repeat Artist", album = "Alb", durationMs = 180_000L, availability = TrackAvailability.Streamable(true)),
                    CatalogTrack(providerId = "jiosaavn", providerTrackId = "tr2", title = "Song 2", artist = "Repeat Artist", album = "Alb", durationMs = 180_000L, availability = TrackAvailability.Streamable(true)),
                    CatalogTrack(providerId = "jiosaavn", providerTrackId = "tr3", title = "Song 3", artist = "Repeat Artist", album = "Alb", durationMs = 180_000L, availability = TrackAvailability.Streamable(true)),
                    CatalogTrack(providerId = "jiosaavn", providerTrackId = "tr4", title = "Song 4", artist = "Other Artist", album = "Alb2", durationMs = 180_000L, availability = TrackAvailability.Streamable(true))
                ),
                succeededProviders = setOf("jiosaavn")
            )
        )

        val useCase = GetHomeCatalogDiscoveryUseCase(repo)
        val seeds = useCase.deriveSeeds(
            favoriteSongs = listOf(
                song("f1", "T1", artist = "Tame Impala", genres = listOf("Psychedelic Rock", "Indie")),
                song("f2", "T2", artist = "Tame Impala", genres = listOf("Psychedelic Rock"))
            ),
            recentlyPlayed = listOf(
                song("r1", "T3", artist = "Mac DeMarco", genres = listOf("Indie Pop"))
            ),
            curatedPlaylistSongs = emptyList()
        )
        // Must interleave artists & genres instead of filling solely with first track's genre tokens
        assertThat(seeds.size).isAtLeast(3)
        assertThat(seeds.any { it.equals("Tame Impala", ignoreCase = true) }).isTrue()
        assertThat(seeds.any { it.contains("psychedelic", ignoreCase = true) }).isTrue()
        assertThat(seeds.any { it.equals("Mac DeMarco", ignoreCase = true) }).isTrue()

        val result = useCase.discover(seeds)
        // Per-artist cap prevents a single artist dominating Fresh Tracks
        assertThat(result.tracks.count { it.track.artist == "Repeat Artist" }).isAtMost(2)
    }

    @Test
    fun aboutAndFeedback_removeInformalCopy_sanitizeErrors_andEmitTappableConfirmations() = runTest(testDispatcher) {
        assertThat(ProviderTransparency.LEGAL_TITLE.lowercase()).doesNotContain("sue")
        ProviderTransparency.legalParagraphs.forEach { p ->
            assertThat(p.lowercase()).doesNotContain("pls don't sue")
            assertThat(p.lowercase()).doesNotContain("dont sue")
        }

        val networkMsg = UserFriendlyErrorFormatter.format(
            UnknownHostException("api.internal.example"),
            "Fallback error"
        )
        assertThat(networkMsg).isEqualTo("No internet connection. Check your network and try again.")
        assertThat(UserFriendlyErrorFormatter.sanitizeRawMessage("SQLiteConstraintException: code 19", "Saved failed"))
            .isEqualTo("Saved failed")

        val collected = async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) {
            ArcluneFeedbackHub.messages.first()
        }
        ArcluneFeedbackHub.bookmark(
            message = "Album added to Bookmarks",
            actionLabel = "View",
            destinationRoute = "bookmarks"
        )
        val emitted = collected.await()
        assertThat(emitted.kind).isEqualTo(ArcluneFeedbackKind.BOOKMARK)
        assertThat(emitted.message).isEqualTo("Album added to Bookmarks")
        assertThat(emitted.actionLabel).isEqualTo("View")
        assertThat(emitted.destinationRoute).isEqualTo("bookmarks")
    }

    @Test
    fun storageMetricsHelper_calculatesExactBytesIndependentlyPerDirectory() {
        val root = java.nio.file.Files.createTempDirectory("arclune_storage_test_").toFile()
        try {
            val downloads = File(root, "downloads").apply { mkdirs() }
            val cache = File(root, "playback_stream_cache").apply { mkdirs() }
            File(downloads, "track1.mp3").writeBytes(ByteArray(4096))
            File(cache, "chunk0.exo").writeBytes(ByteArray(1024))

            assertThat(PlaybackStreamCacheManager.directorySizeBytes(downloads)).isEqualTo(4096L)
            assertThat(PlaybackStreamCacheManager.directorySizeBytes(cache)).isEqualTo(1024L)
        } finally {
            root.deleteRecursively()
        }
    }
}
