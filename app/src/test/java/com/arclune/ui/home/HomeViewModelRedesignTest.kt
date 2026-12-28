package com.arclune.ui.home

import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.InteractedPlaylist
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetMostInteractedPlaylistsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.GetRecentlyPlayedUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.kotlin.any
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class HomeViewModelRedesignTest {

    private val testDispatcher = UnconfinedTestDispatcher()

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
        title: String = "Title $id",
        artist: String = "Artist $id",
        album: String = "Album $id",
        year: Int = 2024,
        dateAdded: Long = 100L,
        artworkUrl: String? = "https://example.com/$id.jpg",
        providerId: String? = null,
        providerTrackId: String? = null
    ): Song = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("file:///music/$id.mp3"),
        artworkUri = artworkUrl?.let { Uri.parse(it) },
        year = year,
        dateAdded = dateAdded,
        providerId = providerId,
        providerTrackId = providerTrackId
    )

    private fun buildHarness(
        songsFlow: MutableStateFlow<List<Song>> = MutableStateFlow(emptyList()),
        recentFlow: MutableStateFlow<List<Song>> = MutableStateFlow(emptyList()),
        favoritesFlow: MutableStateFlow<Set<MediaId>> = MutableStateFlow(emptySet()),
        playlistsFlow: MutableStateFlow<List<Playlist>> = MutableStateFlow(emptyList()),
        interactedFlow: MutableStateFlow<List<InteractedPlaylist>> = MutableStateFlow(emptyList()),
        playlistSongsById: Map<Long, List<Song>> = emptyMap(),
        playbackStateFlow: MutableStateFlow<PlaybackState> = MutableStateFlow(PlaybackState()),
        hasPermission: Boolean = true
    ): Pair<HomeViewModel, PlaybackController> {
        val repository = mock(MusicRepository::class.java)
        whenever(repository.getSongs()).thenReturn(songsFlow)
        whenever(repository.getRecentlyPlayedSongs()).thenReturn(recentFlow)
        whenever(repository.getFavoriteSongIds()).thenReturn(favoritesFlow)
        whenever(repository.getPlaylists()).thenReturn(playlistsFlow)
        playlistSongsById.forEach { (id, tracks) ->
            whenever(repository.getPlaylistSongs(id)).thenReturn(flowOf(tracks))
        }

        val permissionManager = mock(PermissionManager::class.java)
        whenever(permissionManager.hasAudioPermission()).thenReturn(hasPermission)

        val playbackController = mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(playbackStateFlow)

        val interactionUseCase = mock(GetMostInteractedPlaylistsUseCase::class.java)
        whenever(interactionUseCase()).thenReturn(interactedFlow)

        val playlistSongsUseCase = mock(GetPlaylistSongsUseCase::class.java)
        whenever(playlistSongsUseCase(any())).thenAnswer { invocation ->
            val id = invocation.getArgument<Long>(0)
            flowOf(playlistSongsById[id].orEmpty())
        }

        val songDownloadHelper = SongDownloadHelper(
            mock(ObserveDownloadsUseCase::class.java),
            mock(EnqueueDownloadUseCase::class.java)
        )

        val viewModel = HomeViewModel(
            getSongsUseCase = GetSongsUseCase(repository),
            getRecentlyPlayedUseCase = GetRecentlyPlayedUseCase(repository),
            permissionManager = permissionManager,
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(repository),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(repository),
            createPlaylistUseCase = CreatePlaylistUseCase(repository),
            getPlaylistsUseCase = GetPlaylistsUseCase(repository),
            getMostInteractedPlaylistsUseCase = interactionUseCase,
            getPlaylistSongsUseCase = playlistSongsUseCase,
            songDownloadHelper = songDownloadHelper,
            musicRepository = repository,
            playbackController = playbackController,
            defaultDispatcher = testDispatcher,
            recommendationEngine = PlaylistRecommendationEngine()
        )

        return viewModel to playbackController
    }

    @Test
    fun contextualQueue_usesSectionQueueAndCorrectTrackIndex(): Unit = runBlocking {
        val r1 = song("r1", artist = "Alpha")
        val r2 = song("r2", artist = "Beta")
        val p1 = song("p1", artist = "Gamma")
        val p2 = song("p2", artist = "Delta")
        val a1 = song("a1", artist = "Epsilon", dateAdded = 900L)
        val a2 = song("a2", artist = "Zeta", dateAdded = 800L)

        val (vm, controller) = buildHarness(
            songsFlow = MutableStateFlow(listOf(r1, r2, p1, p2, a1, a2)),
            recentFlow = MutableStateFlow(listOf(r1, r2))
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading) delay(20L)
        }

        // Jump Back In section selects index 1 inside recentlyPlayed (not recentlyAddedSongs)
        vm.playSong(r2, vm.uiState.value.recentlyPlayed)
        verify(controller).playQueue(listOf(r1, r2), 1)

        // Picked for You / arbitrary section selects index 1 inside its own queue
        val pickedQueue = listOf(p1, p2)
        vm.playSong(p2, pickedQueue)
        verify(controller).playQueue(pickedQueue, 1)

        // Recently Added section selects index 1 inside recentlyAddedSongs
        vm.playSong(a2, vm.uiState.value.recentlyAddedSongs)
        verify(controller).playQueue(vm.uiState.value.recentlyAddedSongs, 1)
    }

    @Test
    fun activeTrackTap_togglesPlayPauseWithoutRestartingQueue(): Unit = runBlocking {
        val track = song("active_1", title = "Maikhana")
        val queue = listOf(track, song("other_2"))
        val playbackState = MutableStateFlow(PlaybackState(currentSong = track, isPlaying = true))
        val (vm, controller) = buildHarness(
            songsFlow = MutableStateFlow(queue),
            recentFlow = MutableStateFlow(queue),
            playbackStateFlow = playbackState
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading) delay(20L)
        }

        // Active & playing -> pauses without calling playQueue/play
        vm.playSong(track, queue)
        verify(controller).pause()
        verify(controller, never()).playQueue(any(), any())
        verify(controller, never()).play(any())

        // Active & paused -> resumes without restarting from 0
        playbackState.value = PlaybackState(currentSong = track, isPlaying = false)
        vm.playSong(track, queue)
        verify(controller).resume()
        verify(controller, never()).playQueue(any(), any())
    }

    @Test
    fun playlistOrdering_placesUserPlaylistsBeforeCurated_andPreservesInternalOrder(): Unit = runBlocking {
        val curated1 = Playlist(
            id = CuratedPlaylistDataSource.CURATED_DIL_SE_ID,
            name = "Dil Se, For You",
            songCount = 12,
            isCurated = true
        )
        val curated2 = Playlist(
            id = CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID,
            name = "Somewhere Between",
            songCount = 11,
            isCurated = true
        )
        val user1 = Playlist(id = 10L, name = "Late Night", songCount = 5, isCurated = false)
        val user2 = Playlist(id = 20L, name = "Road Trip", songCount = 8, isCurated = false)

        // Repository emits curated first; HomeViewModel must reorder user playlists first
        // while preserving internal order within each group.
        val playlistsFlow = MutableStateFlow(listOf(curated1, curated2, user1, user2))
        val interactedFlow = MutableStateFlow(listOf(InteractedPlaylist(curated2, playCount = 99)))

        val (vm, _) = buildHarness(
            songsFlow = MutableStateFlow(listOf(song("s1"))),
            playlistsFlow = playlistsFlow,
            interactedFlow = interactedFlow
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.displayedPlaylists.isEmpty()) delay(20L)
        }

        assertThat(vm.uiState.value.displayedPlaylists.map { it.id })
            .containsExactly(10L, 20L, curated1.id, curated2.id)
            .inOrder()

        // When no user-created playlists exist, curated order stays intact
        playlistsFlow.value = listOf(curated1, curated2)
        withTimeout(5_000L) {
            while (vm.uiState.value.displayedPlaylists.size != 2) delay(20L)
        }
        assertThat(vm.uiState.value.displayedPlaylists.map { it.id })
            .containsExactly(curated1.id, curated2.id)
            .inOrder()
    }

    @Test
    fun featuredSpotlight_respectsFallbackPriority_andSanitizesDeveloperCopy() {
        val curated = Playlist(
            id = CuratedPlaylistDataSource.CURATED_DIL_SE_ID,
            name = "Dil Se, For You",
            songCount = 12,
            coverPath = "https://example.com/curated.jpg",
            subtitle = "A gift from the developer.",
            description = "A little collection of songs worth keeping close. Put together by the developer, with a mix of voices. Hope you find something here that stays with you.",
            isCurated = true
        )
        val userPlaylist = Playlist(
            id = 42L,
            name = "Focus Mix",
            songCount = 6,
            description = "Quiet instrumental favorites",
            isCurated = false
        )
        val latestAlbum = Album(
            id = MediaId("album_latest"),
            title = "Midnight Echo",
            artist = "Aric",
            songCount = 7,
            year = 2026,
            artworkUri = Uri.parse("https://example.com/album.jpg")
        )

        // Priority 1: Most-interacted playlist wins over curated & album
        val p1 = HomeViewModel.selectFeaturedSpotlight(
            mostInteracted = listOf(InteractedPlaylist(userPlaylist, playCount = 10)),
            allPlaylists = listOf(userPlaylist, curated),
            latestAlbum = latestAlbum
        )
        assertThat(p1).isInstanceOf(FeaturedSpotlight.PlaylistSpotlight::class.java)
        assertThat(p1?.title).isEqualTo("Focus Mix")
        assertThat(p1?.kicker).isEqualTo("IN HEAVY ROTATION")

        // Priority 2: Curated playlist wins when no interacted playlist exists; developer text stripped
        val p2 = HomeViewModel.selectFeaturedSpotlight(
            mostInteracted = emptyList(),
            allPlaylists = listOf(curated),
            latestAlbum = latestAlbum
        )
        assertThat(p2).isInstanceOf(FeaturedSpotlight.PlaylistSpotlight::class.java)
        assertThat(p2?.title).isEqualTo("Dil Se, For You")
        assertThat(p2?.kicker).isEqualTo("CURATED COLLECTION")
        assertThat(p2?.description?.lowercase()).doesNotContain("developer")
        assertThat(p2?.description).contains("A little collection of songs worth keeping close.")

        // Priority 3: Latest album wins when neither interacted nor curated playlists exist
        val p3 = HomeViewModel.selectFeaturedSpotlight(
            mostInteracted = emptyList(),
            allPlaylists = emptyList(),
            latestAlbum = latestAlbum
        )
        assertThat(p3).isInstanceOf(FeaturedSpotlight.AlbumSpotlight::class.java)
        assertThat(p3?.title).isEqualTo("Midnight Echo")
        assertThat(p3?.kicker).isEqualTo("LATEST ALBUM")
    }

    @Test
    fun curatedSpotlightPlayback_preservesPlaylistAttributionAndProviderQueue(): Unit = runBlocking {
        val curatedTrack1 = Song(
            id = MediaId("jiosaavn:9-spl1EK"),
            title = "Maikhana",
            artist = "Aric",
            album = "Maikhana",
            durationMs = 147_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "9-spl1EK"
        )
        val curated = Playlist(
            id = CuratedPlaylistDataSource.CURATED_DIL_SE_ID,
            name = "Dil Se, For You",
            songCount = 1,
            isCurated = true
        )

        val (vm, controller) = buildHarness(
            songsFlow = MutableStateFlow(listOf(song("local_1"))),
            playlistsFlow = MutableStateFlow(listOf(curated)),
            playlistSongsById = mapOf(curated.id to listOf(curatedTrack1))
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.featuredSpotlight == null) delay(20L)
        }

        vm.playFeaturedSpotlight()
        verify(controller).setPlaylistAttribution(curated.id)
        verify(controller).playQueue(listOf(curatedTrack1), 0)
    }

    @Test
    fun artistArtworks_andReactiveFavoritesHistory_updateState(): Unit = runBlocking {
        val artistASongWithArt = song("s1", artist = "Aric", album = "Maikhana", artworkUrl = "https://example.com/aric.jpg")
        val artistBSongNoArt = song("s2", artist = "NoArtArtist", album = "Blank", artworkUrl = null)
        val extraSong = song("s3", artist = "Aric", album = "Second", artworkUrl = "https://example.com/aric2.jpg")

        val songsFlow = MutableStateFlow(listOf(artistASongWithArt, artistBSongNoArt, extraSong))
        val recentFlow = MutableStateFlow(listOf(artistASongWithArt))
        val favFlow = MutableStateFlow<Set<MediaId>>(emptySet())

        val (vm, _) = buildHarness(
            songsFlow = songsFlow,
            recentFlow = recentFlow,
            favoritesFlow = favFlow
        )

        withTimeout(5_000L) {
            while (vm.uiState.value.isLoading) delay(20L)
        }

        val aricId = LocalMusicSource.canonicalArtistId("Aric").value
        val noArtId = LocalMusicSource.canonicalArtistId("NoArtArtist").value
        assertThat(vm.uiState.value.artistArtworks[aricId].toString()).isEqualTo("https://example.com/aric.jpg")
        assertThat(vm.uiState.value.artistArtworks[noArtId]).isNull()

        // Picked for You excludes recentlyPlayed ("s1") while scoring candidate pool ("s3")
        assertThat(vm.uiState.value.recommendations.map { it.id.value }).doesNotContain("s1")

        // Reactive favorite & history emission updates HomeUiState without re-calling loadHomeData
        favFlow.value = setOf(artistBSongNoArt.id)
        recentFlow.value = listOf(artistBSongNoArt, artistASongWithArt)
        withTimeout(5_000L) {
            while (vm.uiState.value.favoriteSongs.isEmpty() || vm.uiState.value.recentlyPlayed.size != 2) {
                delay(20L)
            }
        }

        assertThat(vm.uiState.value.favoriteSongs.map { it.id.value }).containsExactly("s2")
        assertThat(vm.uiState.value.recentlyPlayed.map { it.id.value }).containsExactly("s2", "s1").inOrder()
    }
}
