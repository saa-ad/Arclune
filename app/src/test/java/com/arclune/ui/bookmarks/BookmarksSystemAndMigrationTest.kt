package com.arclune.ui.bookmarks

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SimpleSQLiteQuery
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.BookmarkEntity
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.repository.BookmarksRepositoryImpl
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.Album
import com.arclune.domain.model.Artist
import com.arclune.domain.model.BookmarkFilter
import com.arclune.domain.model.BookmarkKeyResolver
import com.arclune.domain.model.BookmarkSort
import com.arclune.domain.model.BookmarkType
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.AlbumSaveTarget
import com.arclune.domain.repository.ArtistFollowTarget
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.playback.PlaybackController
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BookmarksSystemAndMigrationTest {

    private class FakeMusicRepository(
        private val songsFlow: MutableStateFlow<List<Song>>,
        private val playlistsFlow: MutableStateFlow<List<Playlist>>
    ) : MusicRepository {
        override fun getSongs(): Flow<List<Song>> = songsFlow
        override fun getAlbums(): Flow<List<Album>> = flowOf(emptyList())
        override fun getArtists(): Flow<List<Artist>> = flowOf(emptyList())
        override fun getPlaylists(): Flow<List<Playlist>> = playlistsFlow
        override fun getPlaylistsWithCounts(): Flow<List<Playlist>> = playlistsFlow
        override fun getFavoriteSongIds(): Flow<Set<MediaId>> = flowOf(emptySet())
        override fun getRecentlyPlayedSongs(): Flow<List<Song>> = flowOf(emptyList())
        override fun searchSongs(query: String): Flow<List<Song>> = flowOf(emptyList())
        override fun getPlaylistSongs(playlistId: Long): Flow<List<Song>> = flowOf(emptyList())
        override suspend fun isFavorite(songId: MediaId): Boolean = false
        override fun observeIsFavorite(songId: MediaId): Flow<Boolean> = flowOf(false)
        override suspend fun toggleFavorite(songId: MediaId): Boolean = false
        override suspend fun createPlaylist(name: String): Long = 0L
        override suspend fun renamePlaylist(playlistId: Long, newName: String) {}
        override suspend fun deletePlaylist(playlistId: Long) {}
        override suspend fun addSongToPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun removeSongFromPlaylist(playlistId: Long, songId: MediaId) {}
        override suspend fun recordRecentlyPlayed(songId: MediaId) {}
        override suspend fun clearHistory() {}
        override suspend fun getEquivalentSongIds(songId: MediaId): Set<String> = setOf(songId.value)
    }

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private lateinit var songsFlow: MutableStateFlow<List<Song>>
    private lateinit var playlistsFlow: MutableStateFlow<List<Playlist>>
    private lateinit var bookmarksRepository: BookmarksRepositoryImpl
    private lateinit var viewModel: BookmarksViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        songsFlow = MutableStateFlow(emptyList())
        playlistsFlow = MutableStateFlow(emptyList())
        val musicRepository = FakeMusicRepository(songsFlow, playlistsFlow)

        val savedDataSource = SavedProviderTrackDataSource(db.savedProviderTrackDao(), emptyList(), testDispatcher)
        val downloadDataSource = Mockito.mock(DownloadedMediaDataSource::class.java)

        bookmarksRepository = BookmarksRepositoryImpl(
            bookmarkDao = db.bookmarkDao(),
            favoriteDao = db.favoriteDao(),
            musicRepository = musicRepository,
            curatedSource = CuratedPlaylistDataSource.empty(),
            savedProviderTrackDataSource = savedDataSource,
            downloadedMediaDataSource = downloadDataSource,
            ioDispatcher = testDispatcher
        )
        val playbackController = Mockito.mock(PlaybackController::class.java)
        viewModel = BookmarksViewModel(bookmarksRepository, PlaySongUseCase(playbackController))
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun allFourEntityTypes_persistDeduplicateAndMaintainExactCounts() = runBlocking {
        val songA = Song(
            id = MediaId("saved_1"),
            title = "Zebra",
            artist = "Artist One",
            album = "Album A",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("https://example.com/a"),
            providerId = "ytm",
            providerTrackId = "vid_123",
            year = 2024
        )
        val songADuplicate = songA.copy(
            id = MediaId("download_42"),
            source = SongSource.ARCLUNE_DOWNLOAD
        )
        val playlist = Playlist(id = 7L, name = "Late Night", songCount = 5)
        songsFlow.value = listOf(songA)
        playlistsFlow.value = listOf(playlist)

        bookmarksRepository.toggleSongBookmark(songA)
        // Same logical track via download_<id> resolves to identical canonical key
        val key1 = BookmarkKeyResolver.songKey(songA.id.value, songA.providerId, songA.providerTrackId)
        val key2 = BookmarkKeyResolver.songKey(songADuplicate.id.value, songADuplicate.providerId, songADuplicate.providerTrackId)
        assertThat(key1).isEqualTo(key2)

        bookmarksRepository.toggleAlbumBookmark(
            AlbumSaveTarget(
                providerId = "jiosaavn",
                providerAlbumId = "alb_1",
                routeToken = "jiosaavn:alb_1",
                title = "Alpha Album",
                artistName = "Artist Two",
                year = 2022,
                trackCount = 8
            )
        )
        bookmarksRepository.toggleArtistBookmark(
            ArtistFollowTarget(
                providerId = "jiosaavn",
                providerArtistId = "art_1",
                routeToken = "jiosaavn:art_1",
                name = "Kaavish"
            )
        )
        bookmarksRepository.togglePlaylistBookmark(playlist)

        val state = kotlinx.coroutines.withTimeout(5_000L) {
            viewModel.uiState.first { it.counts.all == 4 }
        }
        assertThat(state.counts.all).isEqualTo(4)
        assertThat(state.counts.songs).isEqualTo(1)
        assertThat(state.counts.albums).isEqualTo(1)
        assertThat(state.counts.artists).isEqualTo(1)
        assertThat(state.counts.playlists).isEqualTo(1)
        assertThat(state.counts.all).isEqualTo(state.visibleItems.size)

        // Filter checks
        viewModel.selectFilter(BookmarkFilter.ALBUMS)
        assertThat(viewModel.uiState.value.visibleItems.map { it.title }).containsExactly("Alpha Album")
        viewModel.selectFilter(BookmarkFilter.PLAYLISTS)
        assertThat(viewModel.uiState.value.visibleItems.map { it.title }).containsExactly("Late Night")
        viewModel.selectFilter(BookmarkFilter.ALL)

        // Sorting checks
        viewModel.selectSort(BookmarkSort.ALPHABETICAL)
        assertThat(viewModel.uiState.value.visibleItems.map { it.title })
            .containsExactly("Alpha Album", "Kaavish", "Late Night", "Zebra").inOrder()

        viewModel.selectSort(BookmarkSort.RECENTLY_RELEASED)
        assertThat(viewModel.uiState.value.visibleItems.first().title).isEqualTo("Zebra")

        // Remove bookmark updates counts immediately once Room invalidation emits
        val playlistBookmark = state.allItems.first { it.type == BookmarkType.PLAYLIST }
        viewModel.removeBookmark(playlistBookmark)
        val afterRemoval = kotlinx.coroutines.withTimeout(5_000L) {
            viewModel.uiState.first { it.counts.all == 3 && it.counts.playlists == 0 }
        }
        assertThat(afterRemoval.counts.all).isEqualTo(3)
        assertThat(afterRemoval.counts.playlists).isEqualTo(0)
    }

    @Test
    fun missingMetadata_preservesBookmarkWithGracefulFallback() = runTest(testDispatcher) {
        db.bookmarkDao().upsert(
            BookmarkEntity(
                bookmarkKey = "song:local:deleted_99",
                entityType = BookmarkType.SONG.storageValue,
                canonicalId = "deleted_99",
                localId = "deleted_99",
                routeToken = "deleted_99",
                title = "",
                subtitle = "",
                createdAt = 1234L
            )
        )
        advanceUntilIdle()
        val item = bookmarksRepository.observeBookmarks().first().single()
        assertThat(item.isAvailable).isFalse()
        assertThat(item.title).isEqualTo("Saved Track")
        assertThat(item.subtitle).isEqualTo("Currently unavailable")
        assertThat(viewModel.uiState.value.counts.all).isEqualTo(1)
        assertThat(viewModel.uiState.value.counts.songs).isEqualTo(1)
    }

    @Test
    fun migrate13To14_migratesAndDeduplicatesFavoritesAlbumsArtistsAndBookmarksPlaylistNonDestructively() {
        val dbName = "mig13to14_bookmarks_test.db"
        context.deleteDatabase(dbName)

        // Build v13 schema dynamically from current schema minus `bookmarks`
        val tables = mutableMapOf<String, String>()
        val indices = mutableListOf<String>()
        db.openHelper.readableDatabase
            .query(SimpleSQLiteQuery("SELECT type, name, sql FROM sqlite_master WHERE sql IS NOT NULL"))
            .use { cursor ->
                while (cursor.moveToNext()) {
                    val type = cursor.getString(0)
                    val sql = cursor.getString(2)
                    if (type == "table") {
                        val name = Regex("`?(\\w+)`?\\s*\\(").find(sql)?.groupValues?.get(1) ?: cursor.getString(1)
                        tables[name] = sql
                    } else if (!sql.contains("sqlite_")) {
                        indices += sql
                    }
                }
            }

        val raw = context.openOrCreateDatabase(dbName, Context.MODE_PRIVATE, null)
        tables.forEach { (name, sql) ->
            if (name !in listOf("sqlite_sequence", "room_master_table", "android_metadata", "bookmarks")) {
                raw.execSQL(sql)
            }
        }
        indices.filterNot { it.contains("bookmarks") }.forEach { raw.execSQL(it) }

        // Duplicate logical song saved as BOTH saved_1 and jiosaavn:abc -> must collapse to 1!
        raw.execSQL(
            "INSERT INTO saved_provider_tracks (id, provider, providerTrackId, title, artist, album, artworkUrl, " +
                "durationMs, previewUrl, genres, releaseDate, licenseUrl, extraMetadata, savedAt, trackNumber, discNumber, language, providerAlbumId, providerArtistId) " +
                "VALUES (1, 'jiosaavn', 'abc', 'Naina', 'Arijit', 'Dangal', 'https://img/1.jpg', 220000, NULL, '[]', '2016-12-23', NULL, '{}', 1000, 1, 1, 'hi', 'alb1', 'art1')"
        )
        raw.execSQL("INSERT INTO favorites (songId, addedAt) VALUES ('saved_1', 2000)")
        raw.execSQL("INSERT INTO favorites (songId, addedAt) VALUES ('jiosaavn:abc', 1500)")
        raw.execSQL("INSERT INTO favorites (songId, addedAt) VALUES ('device_42', 1800)")
        raw.execSQL(
            "INSERT INTO saved_albums (albumKey, canonicalReleaseId, localAlbumId, providerId, providerAlbumId, routeToken, title, artistName, artworkUrl, year, trackCount, editionTag, releaseType, savedAt) " +
                "VALUES ('remote:ytm:MPRE_1', NULL, NULL, 'ytm', 'MPRE_1', 'ytm:MPRE_1', 'Rockstar', 'A.R. Rahman', NULL, 2011, 14, NULL, 'Album', 3000)"
        )
        raw.execSQL(
            "INSERT INTO followed_artists (artistKey, canonicalArtistId, localArtistId, providerId, providerArtistId, routeToken, name, artworkUrl, followedAt) " +
                "VALUES ('remote:ytm:UC_1', NULL, NULL, 'ytm', 'UC_1', 'ytm:UC_1', 'Mohit Chauhan', NULL, 3100)"
        )
        raw.execSQL("INSERT INTO playlists (id, name, coverPath, createdAt, updatedAt) VALUES (10, 'Bookmarks', NULL, 1000, 4000)")
        raw.execSQL(
            "INSERT INTO saved_provider_tracks (id, provider, providerTrackId, title, artist, album, artworkUrl, " +
                "durationMs, previewUrl, genres, releaseDate, licenseUrl, extraMetadata, savedAt, trackNumber, discNumber, language, providerAlbumId, providerArtistId) " +
                "VALUES (2, 'ytm', 'xyz', 'Kun Faya Kun', 'A.R. Rahman', 'Rockstar', 'https://img/2.jpg', 470000, NULL, '[]', '2011-11-11', NULL, '{}', 1100, 1, 1, 'hi', 'MPRE_1', 'UC_1')"
        )
        raw.execSQL("INSERT INTO playlist_songs (id, playlistId, songId, position, addedAt) VALUES (1, 10, 'saved_2', 0, 4000)")
        raw.version = 13
        raw.close()

        val upgraded = Room.databaseBuilder(context, ArcluneDatabase::class.java, dbName)
            .addMigrations(ArcluneDatabase.MIGRATION_13_14)
            .allowMainThreadQueries()
            .build()

        runBlocking {
            val migrated = upgraded.bookmarkDao().getAll()
            assertThat(migrated.map { it.bookmarkKey }).containsExactly(
                "song:canon:jiosaavn:abc",
                "song:local:device_42",
                "song:canon:ytm:xyz",
                "album:remote:ytm:MPRE_1",
                "artist:remote:ytm:UC_1"
            )
            // Non-destructive: legacy tables and "Bookmarks" playlist are preserved intact
            assertThat(upgraded.favoriteDao().getAllIds()).hasSize(3)
            assertThat(upgraded.playlistDao().getById(10L)?.name).isEqualTo("Bookmarks")
        }

        upgraded.close()
        context.deleteDatabase(dbName)
    }
}
