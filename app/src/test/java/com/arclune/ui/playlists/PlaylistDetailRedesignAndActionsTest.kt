package com.arclune.ui.playlists

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.BookmarksRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import com.arclune.domain.usecase.ReorderPlaylistSongsUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.theme.ReducedMotionPolicy
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDetailRedesignAndActionsTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var musicRepository: MusicRepository
    private lateinit var bookmarksRepository: BookmarksRepository
    private lateinit var playbackController: PlaybackController
    private lateinit var songDownloadHelper: SongDownloadHelper

    private val song1 = Song(
        id = MediaId("s1"),
        title = "First",
        artist = "Artist A",
        album = "Album A",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Mockito.mock(Uri::class.java)
    )
    private val song2 = Song(
        id = MediaId("s2"),
        title = "Second",
        artist = "Artist B",
        album = "Album B",
        durationMs = 200_000L,
        source = SongSource.DEVICE,
        uri = Mockito.mock(Uri::class.java)
    )

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        musicRepository = Mockito.mock(MusicRepository::class.java)
        bookmarksRepository = Mockito.mock(BookmarksRepository::class.java)
        playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(bookmarksRepository.observeBookmarkedSongIds()).thenReturn(MutableStateFlow(emptySet()))
        whenever(bookmarksRepository.observeIsPlaylistBookmarked(any())).thenReturn(MutableStateFlow(false))
        val downloadRepo = Mockito.mock(com.arclune.domain.repository.DownloadRepository::class.java)
        whenever(downloadRepo.observeDownloads()).thenReturn(flowOf(emptyList()))
        songDownloadHelper = SongDownloadHelper(ObserveDownloadsUseCase(downloadRepo), EnqueueDownloadUseCase(downloadRepo))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildViewModel(playlist: Playlist, songs: List<Song>): PlaylistDetailViewModel {
        whenever(musicRepository.getPlaylists()).thenReturn(flowOf(listOf(playlist)))
        whenever(musicRepository.getSongs()).thenReturn(flowOf(songs))
        whenever(musicRepository.getPlaylistSongs(playlist.id)).thenReturn(MutableStateFlow(songs))
        return PlaylistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf("playlistId" to playlist.id)),
            getPlaylistSongsUseCase = GetPlaylistSongsUseCase(musicRepository),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepository),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepository),
            playSongUseCase = PlaySongUseCase(playbackController),
            getSongsUseCase = GetSongsUseCase(musicRepository),
            setPlaylistCoverUseCase = Mockito.mock(SetPlaylistCoverUseCase::class.java),
            playbackController = playbackController,
            musicRepository = musicRepository,
            recommendationEngine = PlaylistRecommendationEngine(),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepository),
            songDownloadHelper = songDownloadHelper,
            renamePlaylistUseCase = RenamePlaylistUseCase(musicRepository),
            deletePlaylistUseCase = DeletePlaylistUseCase(musicRepository),
            reorderPlaylistSongsUseCase = ReorderPlaylistSongsUseCase(musicRepository),
            bookmarksRepository = bookmarksRepository
        )
    }

    @Test
    fun userPlaylist_bookmarkRenameReorderDelete_andPlayProvenanceWork() = runTest(testDispatcher) {
        val playlist = Playlist(id = 12L, name = "Evening Drive", songCount = 2)
        whenever(bookmarksRepository.togglePlaylistBookmark(eq(playlist), anyOrNull())).thenReturn(true)
        val vm = buildViewModel(playlist, listOf(song1, song2))
        advanceUntilIdle()

        // Bookmark playlist
        vm.toggleBookmarkPlaylist()
        advanceUntilIdle()
        verify(bookmarksRepository).togglePlaylistBookmark(eq(playlist), anyOrNull())
        assertThat(vm.uiState.value.isBookmarked).isTrue()

        // Reorder track 2 above track 1 persists order
        vm.moveSongUp(song2.id)
        advanceUntilIdle()
        assertThat(vm.uiState.value.songs).containsExactly(song2, song1).inOrder()
        verify(musicRepository).reorderPlaylistSongs(12L, listOf(song2.id, song1.id))

        // Play All preserves playlistId provenance
        vm.playAll()
        advanceUntilIdle()
        val ctxCaptor = org.mockito.kotlin.argumentCaptor<com.arclune.domain.model.PlaybackContext>()
        verify(playbackController).playQueue(eq(listOf(song2, song1)), eq(0), ctxCaptor.capture())
        assertThat(ctxCaptor.firstValue.playlistId).isEqualTo(12L)
        assertThat(ctxCaptor.firstValue.type).isEqualTo(com.arclune.domain.model.PlaybackContextType.PLAYLIST)

        // Rename
        vm.renamePlaylist("Midnight Drive")
        advanceUntilIdle()
        verify(musicRepository).renamePlaylist(12L, "Midnight Drive")
        assertThat(vm.uiState.value.playlist?.name).isEqualTo("Midnight Drive")

        // Delete marks isDeleted for back navigation
        vm.deletePlaylist()
        advanceUntilIdle()
        verify(musicRepository).deletePlaylist(12L)
        assertThat(vm.uiState.value.isDeleted).isTrue()
    }

    @Test
    fun curatedPlaylist_allowsBookmarkAndDelete_andBlocksRenameAndReorder() = runTest(testDispatcher) {
        val curated = Playlist(id = -102L, name = "Somewhere Between", songCount = 2, isCurated = true, curatedId = "dev-gift-somewhere-between")
        whenever(bookmarksRepository.togglePlaylistBookmark(eq(curated), anyOrNull())).thenReturn(true)
        val vm = buildViewModel(curated, listOf(song1, song2))
        advanceUntilIdle()

        vm.toggleBookmarkPlaylist()
        vm.renamePlaylist("Hacked")
        vm.moveSongUp(song2.id)
        vm.deletePlaylist()
        advanceUntilIdle()

        verify(bookmarksRepository).togglePlaylistBookmark(eq(curated), anyOrNull())
        verify(musicRepository, never()).renamePlaylist(any(), any())
        verify(musicRepository, never()).reorderPlaylistSongs(any(), any())
        verify(musicRepository).deletePlaylist(curated.id)
        assertThat(vm.uiState.value.isDeleted).isTrue()
    }

    @Test
    fun sharedHeroCollapseMotion_fadesArtworkAndRevealsStickyTitleContinuously() {
        val initial = ReducedMotionPolicy.resolveHeroCollapseMotion(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffsetPx = 0f,
            collapseRangePx = 600f,
            isReducedMotion = false,
            stickyRevealThreshold = 0.55f
        )
        val mid = ReducedMotionPolicy.resolveHeroCollapseMotion(
            firstVisibleItemIndex = 0,
            firstVisibleItemScrollOffsetPx = 360f,
            collapseRangePx = 600f,
            isReducedMotion = false,
            stickyRevealThreshold = 0.55f
        )
        val collapsed = ReducedMotionPolicy.resolveHeroCollapseMotion(
            firstVisibleItemIndex = 1,
            firstVisibleItemScrollOffsetPx = 0f,
            collapseRangePx = 600f,
            isReducedMotion = false,
            stickyRevealThreshold = 0.55f
        )

        assertThat(initial.artworkAlpha).isEqualTo(1f)
        assertThat(initial.showStickyBar).isFalse()
        assertThat(mid.artworkScale).isLessThan(initial.artworkScale)
        assertThat(mid.showStickyBar).isTrue()
        assertThat(collapsed.artworkAlpha).isLessThan(mid.artworkAlpha)
        assertThat(collapsed.heroTitleAlpha).isEqualTo(0f)
        assertThat(collapsed.showStickyBar).isTrue()
    }
}
