package com.arclune.domain.usecase

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.repository.MusicRepositoryImpl
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PersonalLibraryUseCaseTest {

    private val dummyUri: Uri = Mockito.mock(Uri::class.java)
    private lateinit var db: ArcluneDatabase
    private lateinit var repo: MusicRepositoryImpl
    private lateinit var songs: List<Song>

    private lateinit var toggleFav: ToggleFavoriteUseCase
    private lateinit var observeFav: ObserveIsFavoriteUseCase
    private lateinit var getFavSongs: GetFavoriteSongsUseCase
    private lateinit var createPl: CreatePlaylistUseCase
    private lateinit var renamePl: RenamePlaylistUseCase
    private lateinit var deletePl: DeletePlaylistUseCase
    private lateinit var addToPl: AddSongToPlaylistUseCase
    private lateinit var removeFromPl: RemoveSongFromPlaylistUseCase
    private lateinit var getPls: GetPlaylistsUseCase
    private lateinit var getPlSongs: GetPlaylistSongsUseCase
    private lateinit var recordHist: RecordPlaybackHistoryUseCase
    private lateinit var getRecent: GetRecentlyPlayedUseCase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()
        songs = listOf(
            Song(MediaId("1"), "A", "Art", "Alb", 1000, SongSource.DEVICE, dummyUri),
            Song(MediaId("2"), "B", "Art", "Alb", 1000, SongSource.DEVICE, dummyUri)
        )
        val local = LocalMusicSource(songs)
        val downloadedMediaDataSource = Mockito.mock(DownloadedMediaDataSource::class.java)
        whenever(downloadedMediaDataSource.observeDownloadedSongs()).thenReturn(flowOf(emptyList()))
        runTest { whenever(downloadedMediaDataSource.getDownloadedSongs()).thenReturn(emptyList()) }
        val savedProviderTrackDataSource = SavedProviderTrackDataSource(
            db.savedProviderTrackDao(),
            emptyList(),
            Dispatchers.Default
        )
        repo = MusicRepositoryImpl(local, downloadedMediaDataSource, savedProviderTrackDataSource, db.favoriteDao(), db.playlistDao(), db.playlistSongDao(), db.historyDao())

        toggleFav = ToggleFavoriteUseCase(repo)
        observeFav = ObserveIsFavoriteUseCase(repo)
        getFavSongs = GetFavoriteSongsUseCase(repo)
        createPl = CreatePlaylistUseCase(repo)
        renamePl = RenamePlaylistUseCase(repo)
        deletePl = DeletePlaylistUseCase(repo)
        addToPl = AddSongToPlaylistUseCase(repo)
        removeFromPl = RemoveSongFromPlaylistUseCase(repo)
        getPls = GetPlaylistsUseCase(repo)
        getPlSongs = GetPlaylistSongsUseCase(repo)
        recordHist = RecordPlaybackHistoryUseCase(repo)
        getRecent = GetRecentlyPlayedUseCase(repo)
    }

    @After
    fun tearDown() { db.close() }

    @Test
    fun toggleFavorite_useCase() = runTest {
        assertThat(toggleFav(MediaId("1"))).isTrue()
        assertThat(observeFav(MediaId("1")).first()).isTrue()
        assertThat(toggleFav(MediaId("1"))).isFalse()
        assertThat(observeFav(MediaId("1")).first()).isFalse()
    }

    @Test
    fun getFavoriteSongs_useCase_filtersMissing() = runTest {
        toggleFav(MediaId("1"))
        toggleFav(MediaId("999"))
        val favSongs = getFavSongs().first()
        assertThat(favSongs.map { it.id.value }).containsExactly("1")
    }

    @Test
    fun playlist_useCases_crudAndOrdering() = runTest {
        val id = createPl("Test")
        assertThat(id).isGreaterThan(0L)
        addToPl(id, MediaId("1"))
        addToPl(id, MediaId("2"))
        var list = getPlSongs(id).first()
        assertThat(list.map { it.id.value }).containsExactly("1", "2").inOrder()
        // duplicate
        addToPl(id, MediaId("1"))
        list = getPlSongs(id).first()
        assertThat(list).hasSize(2)
        renamePl(id, "Renamed")
        val pls = getPls().first()
        assertThat(pls.first().name).isEqualTo("Renamed")
        removeFromPl(id, MediaId("1"))
        list = getPlSongs(id).first()
        assertThat(list.map { it.id.value }).containsExactly("2")
        deletePl(id)
        assertThat(getPls().first()).isEmpty()
    }

    @Test
    fun history_useCases_orderingAndRepeated() = runTest {
        recordHist(MediaId("1"))
        Thread.sleep(5)
        recordHist(MediaId("2"))
        Thread.sleep(5)
        recordHist(MediaId("1"))
        val recent = getRecent().first()
        assertThat(recent.map { it.id.value }.first()).isEqualTo("1")
    }
}
