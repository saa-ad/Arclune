package com.arclune.data.curated

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.db.SavedProviderTrackDao
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.repository.MusicRepositoryImpl
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.toDownloadDiscoveryItem
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetFavoriteSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.ui.downloads.SongDownloadHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class CuratedSongActionsTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var db: ArcluneDatabase
    private lateinit var curatedSource: CuratedPlaylistDataSource

    // DAOs backed by in-memory Room SQLite DB
    private lateinit var favoriteDao: FavoriteDao
    private lateinit var playlistDao: PlaylistDao
    private lateinit var playlistSongDao: PlaylistSongDao
    private lateinit var downloadDao: DownloadDao
    private lateinit var savedTrackDao: SavedProviderTrackDao
    private lateinit var historyDao: HistoryDao

    // Data Sources
    private lateinit var localMusicSource: LocalMusicSource
    private lateinit var downloadedMediaDataSource: DownloadedMediaDataSource
    private lateinit var savedProviderTrackDataSource: SavedProviderTrackDataSource

    // Repository under test
    private lateinit var repository: MusicRepositoryImpl
    private lateinit var getFavoriteSongsUseCase: GetFavoriteSongsUseCase

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        curatedSource = CuratedPlaylistDataSource()

        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()

        favoriteDao = db.favoriteDao()
        playlistDao = db.playlistDao()
        playlistSongDao = db.playlistSongDao()
        downloadDao = db.downloadDao()
        savedTrackDao = db.savedProviderTrackDao()
        historyDao = db.historyDao()

        localMusicSource = mock()
        org.mockito.kotlin.whenever(localMusicSource.observeSongs()).thenReturn(flowOf(emptyList()))

        downloadedMediaDataSource = DownloadedMediaDataSource(downloadDao, testDispatcher)
        savedProviderTrackDataSource = SavedProviderTrackDataSource(savedTrackDao, emptyList(), testDispatcher)

        repository = MusicRepositoryImpl(
            localMusicSource = localMusicSource,
            downloadedMediaDataSource = downloadedMediaDataSource,
            savedProviderTrackDataSource = savedProviderTrackDataSource,
            favoriteDao = favoriteDao,
            playlistDao = playlistDao,
            playlistSongDao = playlistSongDao,
            historyDao = historyDao,
            curatedSource = curatedSource
        )

        getFavoriteSongsUseCase = GetFavoriteSongsUseCase(repository, curatedSource)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    // ── 1. A curated track can be added to Favorites ───────────────────────────

    @Test
    fun curatedTrack_canBeAddedToFavorites() = runTest(testDispatcher) {
        val curatedSongId = MediaId("jiosaavn:lI-UlXSP") // Notion

        // Initial state: not favorite
        assertThat(repository.isFavorite(curatedSongId)).isFalse()

        // Toggle favorite -> should return true
        val result = repository.toggleFavorite(curatedSongId)
        assertThat(result).isTrue()

        // Check isFavorite state
        assertThat(repository.isFavorite(curatedSongId)).isTrue()
        assertThat(repository.observeIsFavorite(curatedSongId).first()).isTrue()

        // Verify it appears in GetFavoriteSongsUseCase
        val favorites = getFavoriteSongsUseCase().first()
        assertThat(favorites).hasSize(1)
        assertThat(favorites[0].id.value).isEqualTo("jiosaavn:lI-UlXSP")
        assertThat(favorites[0].title).isEqualTo("Notion")
        assertThat(favorites[0].artist).isEqualTo("The Rare Occasions")
    }

    // ── 2. A curated track can be removed from Favorites ───────────────────────

    @Test
    fun curatedTrack_canBeRemovedFromFavorites() = runTest(testDispatcher) {
        val curatedSongId = MediaId("jiosaavn:lI-UlXSP")

        // Add to favorites
        repository.toggleFavorite(curatedSongId)
        assertThat(repository.isFavorite(curatedSongId)).isTrue()

        // Remove from favorites
        val result = repository.toggleFavorite(curatedSongId)
        assertThat(result).isFalse()

        // Check isFavorite state
        assertThat(repository.isFavorite(curatedSongId)).isFalse()
        assertThat(repository.observeIsFavorite(curatedSongId).first()).isFalse()

        // Verify Favorites collection is empty
        val favorites = getFavoriteSongsUseCase().first()
        assertThat(favorites).isEmpty()
    }

    // ── 3. Favorite state persists after repository reload ─────────────────────

    @Test
    fun favoriteState_persistsAcrossRepositoryReload() = runTest(testDispatcher) {
        val curatedSongId = MediaId("jiosaavn:Y40_BDwl") // Sailor Song

        // Add to favorites
        repository.toggleFavorite(curatedSongId)
        assertThat(repository.isFavorite(curatedSongId)).isTrue()

        // Simulate app restart / new repository instance backed by same DB
        val reloadedRepo = MusicRepositoryImpl(
            localMusicSource = localMusicSource,
            downloadedMediaDataSource = downloadedMediaDataSource,
            savedProviderTrackDataSource = savedProviderTrackDataSource,
            favoriteDao = favoriteDao,
            playlistDao = playlistDao,
            playlistSongDao = playlistSongDao,
            historyDao = historyDao,
            curatedSource = curatedSource
        )
        val reloadedFavoritesUseCase = GetFavoriteSongsUseCase(reloadedRepo, curatedSource)

        assertThat(reloadedRepo.isFavorite(curatedSongId)).isTrue()
        val favorites = reloadedFavoritesUseCase().first()
        assertThat(favorites).hasSize(1)
        assertThat(favorites[0].title).isEqualTo("Sailor Song")
    }

    // ── 4. A curated track can be added to a normal user-created playlist ───────

    @Test
    fun curatedTrack_canBeAddedToUserCreatedPlaylist() = runTest(testDispatcher) {
        val userPlaylistId = repository.createPlaylist("Chill Mix")
        val curatedSongId = MediaId("jiosaavn:lI-UlXSP")

        repository.addSongToPlaylist(userPlaylistId, curatedSongId)

        val storedSongIds = repository.getPlaylistSongIds(userPlaylistId)
        assertThat(storedSongIds).contains("jiosaavn:lI-UlXSP")
    }

    // ── 5. The track appears in the destination playlist ───────────────────────

    @Test
    fun curatedTrack_appearsInDestinationPlaylist() = runTest(testDispatcher) {
        val userPlaylistId = repository.createPlaylist("Night Drive")
        val curatedSongId = MediaId("jiosaavn:GNxqbRJY") // her

        repository.addSongToPlaylist(userPlaylistId, curatedSongId)

        val playlistSongs = repository.getPlaylistSongs(userPlaylistId).first()
        assertThat(playlistSongs).hasSize(1)
        assertThat(playlistSongs[0].title).isEqualTo("her")
        assertThat(playlistSongs[0].artist).isEqualTo("JVKE")
        assertThat(playlistSongs[0].providerId).isEqualTo("jiosaavn")
        assertThat(playlistSongs[0].providerTrackId).isEqualTo("GNxqbRJY")
    }

    // ── 6. The same track does not create unintended duplicates ────────────────

    @Test
    fun curatedTrack_preventsUnintendedDuplicatesInPlaylist() = runTest(testDispatcher) {
        val userPlaylistId = repository.createPlaylist("Favorites")
        val curatedSongId = MediaId("jiosaavn:lI-UlXSP")

        // Add once
        repository.addSongToPlaylist(userPlaylistId, curatedSongId)

        // Attempt to add again with same id
        repository.addSongToPlaylist(userPlaylistId, curatedSongId)

        val playlistSongs = repository.getPlaylistSongs(userPlaylistId).first()
        assertThat(playlistSongs).hasSize(1)
    }

    // ── 7. Curated playlist collections remain protected ───────────────────────

    @Test
    fun curatedPlaylistCollections_remainProtectedFromEditAndDeletion() = runTest(testDispatcher) {
        val mockPlaylistDao = mock<PlaylistDao>()
        val mockPlaylistSongDao = mock<PlaylistSongDao>()
        val protectedRepo = MusicRepositoryImpl(
            localMusicSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            favoriteDao,
            mockPlaylistDao,
            mockPlaylistSongDao,
            historyDao,
            curatedSource
        )

        // Attempt rename
        protectedRepo.renamePlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID, "Hacked")
        verify(mockPlaylistDao, never()).rename(any(), any(), any())

        // Attempt delete
        protectedRepo.deletePlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        verify(mockPlaylistDao, never()).delete(any())

        // Attempt adding track to curated playlist
        protectedRepo.addSongToPlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID, MediaId("device_123"))
        verify(mockPlaylistSongDao, never()).insert(any())

        // Attempt removing track from curated playlist
        protectedRepo.removeSongFromPlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID, MediaId("jiosaavn:lI-UlXSP"))
        verify(mockPlaylistSongDao, never()).delete(any(), any())
    }

    // ── 8. Download requests for curated tracks reach the normal download pipeline ──

    @Test
    fun downloadRequest_forCuratedTrack_reachesNormalDownloadPipeline() = runTest(testDispatcher) {
        val curatedTrack = curatedSource.getCuratedTracks(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)[0]
        assertThat(curatedTrack.providerId).isEqualTo("jiosaavn")
        assertThat(curatedTrack.providerTrackId).isEqualTo("lI-UlXSP")

        val discoveryItem = curatedTrack.toDownloadDiscoveryItem()
        assertThat(discoveryItem).isNotNull()
        assertThat(discoveryItem!!.provider).isEqualTo("jiosaavn")
        assertThat(discoveryItem.providerItemId).isEqualTo("lI-UlXSP")
        assertThat(discoveryItem.title).isEqualTo("Notion")

        var enqueuedItem: DiscoveryItem? = null
        val fakeDownloadRepo = object : DownloadRepository {
            override fun observeDownloads(): Flow<List<Download>> = flowOf(emptyList())
            override fun observeDownload(id: Long): Flow<Download?> = flowOf(null)
            override suspend fun getDownloadCapability(item: DiscoveryItem): DownloadCapability =
                DownloadCapability.Downloadable("https://stream.example/maikhana.mp4", "maikhana.mp4")
            override suspend fun enqueue(item: DiscoveryItem): Long {
                enqueuedItem = item
                return 42L
            }
            override suspend fun pause(id: Long) {}
            override suspend fun cancel(id: Long) {}
            override suspend fun retry(id: Long) {}
            override suspend fun remove(id: Long) {}
            override suspend fun clearCompleted() {}
        }

        val helper = SongDownloadHelper(
            ObserveDownloadsUseCase(fakeDownloadRepo),
            EnqueueDownloadUseCase(fakeDownloadRepo)
        )

        val success = helper.download(curatedTrack)
        assertThat(success).isTrue()
        assertThat(enqueuedItem).isNotNull()
        assertThat(enqueuedItem!!.providerItemId).isEqualTo("lI-UlXSP")
    }

    // ── 9. Downloaded curated tracks resolve to their local files ───────────────

    @Test
    fun downloadedCuratedTrack_resolvesToLocalFile() = runTest(testDispatcher) {
        val tempAudio = File.createTempFile("maikhana", ".mp3").apply {
            writeText("dummy audio content")
            deleteOnExit()
        }

        val downloadEntity = DownloadEntity(
            id = 55L,
            provider = "jiosaavn",
            providerItemId = "lI-UlXSP",
            title = "Notion",
            artist = "The Rare Occasions",
            album = "Notion",
            durationMs = 195000L,
            status = "COMPLETED",
            destinationPath = tempAudio.absolutePath,
            localAudioUri = Uri.fromFile(tempAudio).toString()
        )
        downloadDao.insert(downloadEntity)

        val playlistSongs = repository.getPlaylistSongs(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID).first()
        val maikhana = playlistSongs.find { it.providerTrackId == "lI-UlXSP" }

        assertThat(maikhana).isNotNull()
        assertThat(maikhana!!.id.value).isEqualTo("download_55")
        assertThat(maikhana.isDownloaded).isTrue()
        assertThat(maikhana.uri.scheme).isEqualTo("file")
    }

    // ── 10. Song identity remains consistent across Curated, Favorites, Playlists, Downloads ──

    @Test
    fun songIdentity_remainsConsistentAcrossCurated_Favorites_Playlists_Downloads() = runTest(testDispatcher) {
        val curatedSongId = MediaId("jiosaavn:lI-UlXSP")

        // 1. Add to Favorites as curated track
        repository.toggleFavorite(curatedSongId)
        assertThat(repository.isFavorite(curatedSongId)).isTrue()

        // 2. Add to user playlist as curated track
        val playlistId = repository.createPlaylist("Mix")
        repository.addSongToPlaylist(playlistId, curatedSongId)

        // 3. User downloads the song
        val tempAudio = File.createTempFile("maikhana", ".mp3").apply {
            writeText("test audio")
            deleteOnExit()
        }
        val downloadEntity = DownloadEntity(
            id = 77L,
            provider = "jiosaavn",
            providerItemId = "lI-UlXSP",
            title = "Notion",
            artist = "The Rare Occasions",
            album = "Notion",
            durationMs = 195000L,
            status = "COMPLETED",
            destinationPath = tempAudio.absolutePath,
            localAudioUri = Uri.fromFile(tempAudio).toString()
        )
        downloadDao.insert(downloadEntity)

        // 4. Verify downloaded track is recognized as favorited!
        val downloadedId = MediaId("download_77")
        assertThat(repository.isFavorite(downloadedId)).isTrue()

        // 5. Verify user playlist now resolves to the downloaded track
        val playlistSongs = repository.getPlaylistSongs(playlistId).first()
        assertThat(playlistSongs).hasSize(1)
        assertThat(playlistSongs[0].id.value).isEqualTo("download_77")
        assertThat(playlistSongs[0].isDownloaded).isTrue()

        // 6. Verify Favorites list resolves to the downloaded track
        val favorites = getFavoriteSongsUseCase().first()
        assertThat(favorites).hasSize(1)
        assertThat(favorites[0].id.value).isEqualTo("download_77")
        assertThat(favorites[0].isDownloaded).isTrue()
    }

    // ── 11. Ordinary songs retain their existing behavior ───────────────────────

    @Test
    fun ordinarySongs_retainExistingBehavior() = runTest(testDispatcher) {
        val deviceSong = Song(
            id = MediaId("device_1001"),
            title = "Local Audio",
            artist = "Local Artist",
            album = "Local Album",
            durationMs = 180000L,
            source = SongSource.DEVICE,
            uri = Uri.parse("content://media/external/audio/media/1001")
        )

        val localSource = mock<LocalMusicSource>()
        org.mockito.kotlin.whenever(localSource.observeSongs()).thenReturn(flowOf(listOf(deviceSong)))

        val repo = MusicRepositoryImpl(
            localMusicSource = localSource,
            downloadedMediaDataSource = downloadedMediaDataSource,
            savedProviderTrackDataSource = savedProviderTrackDataSource,
            favoriteDao = favoriteDao,
            playlistDao = playlistDao,
            playlistSongDao = playlistSongDao,
            historyDao = historyDao,
            curatedSource = curatedSource
        )
        val favUseCase = GetFavoriteSongsUseCase(repo, curatedSource)

        // Favorite ordinary song
        repo.toggleFavorite(deviceSong.id)
        assertThat(repo.isFavorite(deviceSong.id)).isTrue()

        val favorites = favUseCase().first()
        assertThat(favorites).hasSize(1)
        assertThat(favorites[0].id.value).isEqualTo("device_1001")

        // Add to user playlist
        val plId = repo.createPlaylist("Ordinary Playlist")
        repo.addSongToPlaylist(plId, deviceSong.id)

        val plSongs = repo.getPlaylistSongs(plId).first()
        assertThat(plSongs).hasSize(1)
        assertThat(plSongs[0].id.value).isEqualTo("device_1001")
    }
}
