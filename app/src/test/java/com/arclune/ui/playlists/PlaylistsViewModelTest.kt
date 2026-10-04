package com.arclune.ui.playlists

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.arclune.core.model.MediaId
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.DeletePlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.RenamePlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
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
import org.mockito.kotlin.whenever
import java.io.ByteArrayInputStream
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var viewModel: PlaylistsViewModel
    private lateinit var fakeRepo: FakePlaylistRepo
    private lateinit var coverUseCase: SetPlaylistCoverUseCase
    private lateinit var tmpDir: File

    private class FakePlaylistRepo : MusicRepository {
        private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
        val mediaSongs = MutableStateFlow<List<Song>>(emptyList())
        val favoriteIds = MutableStateFlow<Set<MediaId>>(emptySet())
        val songsByPlaylist = mutableMapOf<Long, MutableStateFlow<List<Song>>>()
        val coverUpdates = mutableListOf<Pair<Long, String?>>()
        private var nextId = 1L
        override fun getSongs() = mediaSongs
        override fun getAlbums() = flowOf(emptyList<com.arclune.domain.model.Album>())
        override fun getArtists() = flowOf(emptyList<com.arclune.domain.model.Artist>())
        override fun getPlaylists() = _playlists
        override fun getPlaylistsWithCounts() = _playlists
        override fun getFavoriteSongIds() = favoriteIds
        override fun getRecentlyPlayedSongs() = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun searchSongs(query: String) = flowOf(emptyList<com.arclune.domain.model.Song>())
        override fun getPlaylistSongs(playlistId: Long) =
            songsByPlaylist.getOrPut(playlistId) { MutableStateFlow(emptyList()) }
        override suspend fun isFavorite(songId: MediaId) = favoriteIds.value.contains(songId)
        override fun observeIsFavorite(songId: MediaId) = flowOf(favoriteIds.value.contains(songId))
        override suspend fun toggleFavorite(songId: MediaId) = false
        override suspend fun createPlaylist(name: String): Long {
            val trimmed = name.trim()
            if (trimmed.isBlank()) throw IllegalArgumentException("blank")
            val pl = Playlist(id = nextId++, name = trimmed, songCount = 0, createdAt = System.currentTimeMillis())
            _playlists.value = _playlists.value + pl
            return pl.id
        }
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {
            val trimmed = newName.trim()
            require(trimmed.isNotBlank())
            _playlists.value = _playlists.value.map { if (it.id == playlistId) it.copy(name = trimmed) else it }
        }
        override suspend fun deletePlaylist(playlistId: Long) {
            _playlists.value = _playlists.value.filter { it.id != playlistId }
            songsByPlaylist.remove(playlistId)
        }
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {
            val flow = songsByPlaylist.getOrPut(playlistId) { MutableStateFlow(emptyList()) }
            val song = mediaSongs.value.firstOrNull { it.id == songId } ?: return
            if (flow.value.none { it.id == songId }) flow.value = flow.value + song
        }
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {
            songsByPlaylist[playlistId]?.value =
                songsByPlaylist[playlistId]?.value?.filter { it.id != songId }.orEmpty()
        }
        override suspend fun updatePlaylistCover(playlistId: Long, coverPath: String?) {
            _playlists.value = _playlists.value.map {
                if (it.id == playlistId) it.copy(coverPath = coverPath) else it
            }
            coverUpdates.add(playlistId to coverPath)
        }
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}

        fun seedPlaylist(name: String, coverPath: String? = null, songs: List<Song> = emptyList()): Long {
            val pl = Playlist(
                id = nextId++,
                name = name,
                songCount = songs.size,
                createdAt = System.currentTimeMillis(),
                coverPath = coverPath
            )
            _playlists.value = _playlists.value + pl
            songsByPlaylist[pl.id] = MutableStateFlow(songs)
            return pl.id
        }
    }

    private fun artUri(value: String): Uri =
        Mockito.mock(Uri::class.java).also { whenever(it.toString()).thenReturn(value) }

    private fun song(id: String, artwork: String? = null): Song =
        Mockito.mock(Uri::class.java).let { audioUri ->
            Song(
                id = MediaId(id),
                title = "Title $id",
                artist = "Artist",
                album = "Album",
                durationMs = 180_000L,
                source = SongSource.DEVICE,
                uri = audioUri,
                artworkUri = artwork?.let { artUri(it) }
            )
        }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeRepo = FakePlaylistRepo()
        tmpDir = File(System.getProperty("java.io.tmpdir"), "arclune-cover-test-${System.nanoTime()}")
        tmpDir.mkdirs()
        val context = Mockito.mock(Context::class.java)
        val contentResolver = Mockito.mock(ContentResolver::class.java)
        whenever(context.filesDir).thenReturn(tmpDir)
        whenever(context.contentResolver).thenReturn(contentResolver)
        whenever(contentResolver.openInputStream(any())).thenAnswer {
            ByteArrayInputStream(ByteArray(16) { it.toByte() })
        }
        coverUseCase = SetPlaylistCoverUseCase(context, fakeRepo)
        viewModel = PlaylistsViewModel(
            GetPlaylistsUseCase(fakeRepo),
            CreatePlaylistUseCase(fakeRepo),
            RenamePlaylistUseCase(fakeRepo),
            DeletePlaylistUseCase(fakeRepo),
            GetPlaylistSongsUseCase(fakeRepo),
            coverUseCase
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        tmpDir.deleteRecursively()
    }

    @Test
    fun initialState_empty() = runTest(testDispatcher) {
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.isLoading).isFalse()
        assertThat(viewModel.uiState.value.playlists).isEmpty()
    }

    @Test
    fun createPlaylist_updatesState() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("My Playlist")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists.map { it.name }).contains("My Playlist")
    }

    @Test
    fun renamePlaylist_updatesState() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("Old")
        advanceUntilIdle()
        val id = viewModel.uiState.value.playlists.first().id
        viewModel.renamePlaylist(id, "New")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists.first().name).isEqualTo("New")
    }

    @Test
    fun deletePlaylist_removes() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("ToDelete")
        advanceUntilIdle()
        val id = viewModel.uiState.value.playlists.first().id
        viewModel.deletePlaylist(id)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists).isEmpty()
    }

    @Test
    fun createBlankName_doesNotCreate() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("   ")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists).isEmpty()
    }

    @Test
    fun renameBlankName_doesNothing() = runTest(testDispatcher) {
        advanceUntilIdle()
        viewModel.createPlaylist("Keep")
        advanceUntilIdle()
        val id = viewModel.uiState.value.playlists.first().id
        viewModel.renamePlaylist(id, "   ")
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists.first().name).isEqualTo("Keep")
    }

    @Test
    fun rename_preservesTracksAndCustomCover() = runTest(testDispatcher) {
        val tracks = listOf(song("1", "art://a"), song("2", "art://b"))
        val id = fakeRepo.seedPlaylist("Mix", coverPath = "/custom/cover.jpg", songs = tracks)
        advanceUntilIdle()
        viewModel.renamePlaylist(id, "Renamed")
        advanceUntilIdle()
        val renamed = viewModel.uiState.value.playlists.first { it.id == id }
        assertThat(renamed.name).isEqualTo("Renamed")
        assertThat(renamed.coverPath).isEqualTo("/custom/cover.jpg")
        assertThat(fakeRepo.songsByPlaylist[id]?.value).containsExactlyElementsIn(tracks)
    }

    @Test
    fun renameAndDelete_doNotTouchCustomCover() = runTest(testDispatcher) {
        val keepId = fakeRepo.seedPlaylist("Keep", coverPath = "/custom/keep.jpg")
        val dropId = fakeRepo.seedPlaylist("Drop", coverPath = "/custom/drop.jpg")
        advanceUntilIdle()
        viewModel.renamePlaylist(keepId, "Kept")
        advanceUntilIdle()
        viewModel.deletePlaylist(dropId)
        advanceUntilIdle()
        assertThat(fakeRepo.coverUpdates).isEmpty()
        assertThat(viewModel.uiState.value.playlists.first { it.id == keepId }.coverPath)
            .isEqualTo("/custom/keep.jpg")
    }

    @Test
    fun deletePlaylist_keepsMediaFavoritesAndOtherPlaylists() = runTest(testDispatcher) {
        val media = listOf(song("1", "art://a"), song("2"), song("3", "art://c"))
        fakeRepo.mediaSongs.value = media
        fakeRepo.favoriteIds.value = setOf(MediaId("1"))
        val dropId = fakeRepo.seedPlaylist("Drop", songs = listOf(media[0]))
        val keepId = fakeRepo.seedPlaylist("Keep", songs = listOf(media[1]))
        advanceUntilIdle()
        viewModel.deletePlaylist(dropId)
        advanceUntilIdle()
        assertThat(viewModel.uiState.value.playlists.map { it.id }).containsExactly(keepId)
        assertThat(fakeRepo.mediaSongs.value).containsExactlyElementsIn(media)
        assertThat(fakeRepo.favoriteIds.value).containsExactly(MediaId("1"))
        assertThat(fakeRepo.songsByPlaylist[keepId]?.value).containsExactly(media[1])
    }

    @Test
    fun covers_emptyWhenNoPlaylists() = runTest(testDispatcher) {
        val collected = mutableListOf<Map<Long, List<android.net.Uri>>>()
        val job = launch { viewModel.covers.collect { collected.add(it) } }
        advanceUntilIdle()
        assertThat(viewModel.covers.value).isEmpty()
        job.cancel()
    }

    @Test
    fun covers_deriveFromContentsAndUpdateOnChange() = runTest(testDispatcher) {
        val id = fakeRepo.seedPlaylist(
            "Mix",
            songs = listOf(song("1", "art://a"), song("2", "art://b"), song("3", "art://a"))
        )
        val collected = mutableListOf<Map<Long, List<android.net.Uri>>>()
        val job = launch { viewModel.covers.collect { collected.add(it) } }
        advanceUntilIdle()
        assertThat(viewModel.covers.value[id]?.map { it.toString() })
            .containsExactly("art://a", "art://b").inOrder()
        // Contents change -> generated artwork follows automatically.
        fakeRepo.songsByPlaylist[id]?.value = listOf(song("9", "art://z"))
        advanceUntilIdle()
        assertThat(viewModel.covers.value[id]?.map { it.toString() })
            .containsExactly("art://z")
        job.cancel()
    }

    @Test
    fun setCustomCover_writesFileAndRecordsPath() {
        kotlinx.coroutines.runBlocking {
            val id = fakeRepo.seedPlaylist("Mix")
            val picked = Mockito.mock(Uri::class.java)
            viewModel.setCustomCover(id, picked)
            // Poll the UI state (end of the repo -> flow -> uiState chain),
            // not the intermediate write, so IO/flow propagation races can't
            // flake the assertion.
            val deadline = System.currentTimeMillis() + 5_000L
            var observed: String? = null
            while (System.currentTimeMillis() < deadline) {
                observed = viewModel.uiState.value.playlists
                    .firstOrNull { it.id == id }?.coverPath
                if (observed != null) break
                kotlinx.coroutines.delay(20)
            }
            assertThat(fakeRepo.coverUpdates).hasSize(1)
            val (updatedId, path) = fakeRepo.coverUpdates.first()
            assertThat(updatedId).isEqualTo(id)
            assertThat(path).isNotNull()
            assertThat(File(path!!).exists()).isTrue()
            assertThat(observed).isEqualTo(path)
        }
    }
}
