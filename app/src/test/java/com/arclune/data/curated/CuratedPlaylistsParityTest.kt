package com.arclune.data.curated

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.HistoryDao
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistEntity
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.db.PlaylistWithCount
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.repository.MusicRepositoryImpl
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.playback.SongResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class CuratedPlaylistsParityTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private lateinit var curatedSource: CuratedPlaylistDataSource

    @Before
    fun setUp() {
        curatedSource = CuratedPlaylistDataSource()
    }

    @Test
    fun curatedPlaylists_keepsEnglishCuratedPlaylistOnly_andRemovesDilSe() {
        val playlists = curatedSource.getCuratedPlaylists()
        assertThat(playlists).hasSize(1)

        val p = playlists[0]
        assertThat(p.id).isEqualTo(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        assertThat(p.curatedId).isEqualTo("dev-gift-somewhere-between")
        assertThat(p.name).isEqualTo("Somewhere Between")
        assertThat(p.coverPath).isEqualTo("https://c.saavncdn.com/576/Notion-English-2021-20211201233758-500x500.jpg")
        assertThat(p.songCount).isEqualTo(11)
        assertThat(p.isCurated).isTrue()
        assertThat(playlists.any { it.name.contains("Dil Se", ignoreCase = true) }).isFalse()
    }

    @Test
    fun dilSePlaylist_tracksAreNotServedByCuratedSource() {
        val tracks = curatedSource.getCuratedTracks(CuratedPlaylistDataSource.CURATED_DIL_SE_ID)
        assertThat(tracks).isEmpty()
    }

    @Test
    fun playlist_somewhereBetween_hasExactElevenTracksInRequiredOrder() {
        val tracks = curatedSource.getCuratedTracks(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        assertThat(tracks).hasSize(11)

        val expected = listOf(
            Triple("jiosaavn:lI-UlXSP", "Notion", "The Rare Occasions"),
            Triple("jiosaavn:Y40_BDwl", "Sailor Song", "Gigi Perez"),
            Triple("jiosaavn:GNxqbRJY", "her", "JVKE"),
            Triple("jiosaavn:KijrbCL6", "Dance With The Devil", "Immortal Technique"),
            Triple("jiosaavn:t5wDsWew", "Chamber Of Reflections", "Mac DeMarco"),
            Triple("jiosaavn:EPBDk0UM", "Until I Found You", "Stephen Sanchez"),
            Triple("jiosaavn:KENvMBbc", "Where'd All the Time Go", "Dr. Dog"),
            Triple("jiosaavn:oA9tb9sB", "Dracula", "Tame Impala"),
            Triple("jiosaavn:eBvHvDYw", "back to friends", "sombr"),
            Triple("jiosaavn:agwq8RJ9", "babydoll", "Dominic Fike"),
            Triple("jiosaavn:8msKqEsu", "Self Aware", "Temper City")
        )

        expected.forEachIndexed { index, (expectedId, expectedTitle, expectedArtist) ->
            val track = tracks[index]
            assertThat(track.id.value).isEqualTo(expectedId)
            assertThat(track.title).isEqualTo(expectedTitle)
            assertThat(track.artist).isEqualTo(expectedArtist)
            assertThat(track.providerId).isEqualTo("jiosaavn")
            assertThat(track.providerTrackId).isEqualTo(expectedId.removePrefix("jiosaavn:"))
            assertThat(track.source).isEqualTo(SongSource.ARCLUNE_DOWNLOAD)
            assertThat(track.trackNumber).isEqualTo(index + 1)
        }
    }

    @Test
    fun musicRepository_emitsSomewhereBetween_andPreservesUserPlaylists() = runTest(testDispatcher) {
        val localMusicSource = mock<LocalMusicSource>()
        val downloadedMediaDataSource = mock<DownloadedMediaDataSource>()
        val savedProviderTrackDataSource = mock<SavedProviderTrackDataSource>()
        val favoriteDao = mock<FavoriteDao>()
        val playlistDao = mock<PlaylistDao>()
        val playlistSongDao = mock<PlaylistSongDao>()
        val historyDao = mock<HistoryDao>()

        whenever(localMusicSource.observeSongs()).thenReturn(flowOf(emptyList()))
        whenever(downloadedMediaDataSource.observeDownloadedSongs()).thenReturn(flowOf(emptyList()))
        whenever(savedProviderTrackDataSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))

        val userPlaylist = PlaylistWithCount(
            id = 42L,
            name = "My Synthwave Mix",
            coverPath = null,
            createdAt = 1700000005000L,
            updatedAt = 1700000005000L,
            songCount = 5
        )
        whenever(playlistDao.observePlaylistsWithCounts()).thenReturn(flowOf(listOf(userPlaylist)))

        val repo = MusicRepositoryImpl(
            localMusicSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            favoriteDao,
            playlistDao,
            playlistSongDao,
            historyDao,
            curatedSource
        )

        val playlists = repo.getPlaylists().first()
        assertThat(playlists).hasSize(2)

        assertThat(playlists[0].id).isEqualTo(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        assertThat(playlists[0].name).isEqualTo("Somewhere Between")
        assertThat(playlists[0].isCurated).isTrue()

        assertThat(playlists[1].id).isEqualTo(42L)
        assertThat(playlists[1].name).isEqualTo("My Synthwave Mix")
        assertThat(playlists[1].isCurated).isFalse()
    }

    @Test
    fun musicRepository_curatedPlaylist_canBeDeletedPersistently_withoutTouchingUserPlaylists() = runTest(testDispatcher) {
        val playlistDao = mock<PlaylistDao>()
        val playlistSongDao = mock<PlaylistSongDao>()
        val localMusicSource = mock<LocalMusicSource>()
        val downloadedMediaDataSource = mock<DownloadedMediaDataSource>()
        val savedProviderTrackDataSource = mock<SavedProviderTrackDataSource>()
        val favoriteDao = mock<FavoriteDao>()
        val historyDao = mock<HistoryDao>()
        val dismissedFlow = kotlinx.coroutines.flow.MutableStateFlow<Set<String>>(emptySet())
        val settingsRepo = object : com.arclune.domain.repository.SettingsRepository {
            override val isDarkTheme = kotlinx.coroutines.flow.flowOf(true)
            override val visualizerModeIndex = kotlinx.coroutines.flow.flowOf(0)
            override val visualizerSensitivity = kotlinx.coroutines.flow.flowOf(1f)
            override val dismissedCuratedPlaylistIds = dismissedFlow
            override suspend fun setDarkTheme(isDark: Boolean) {}
            override suspend fun setVisualizerModeIndex(index: Int) {}
            override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
            override suspend fun dismissCuratedPlaylist(curatedId: String) {
                dismissedFlow.value = dismissedFlow.value + curatedId
            }
        }
        val userPlaylist = PlaylistWithCount(
            id = 7L,
            name = "Keep Me",
            coverPath = null,
            createdAt = 100L,
            updatedAt = 100L,
            songCount = 2
        )
        whenever(playlistDao.observePlaylistsWithCounts()).thenReturn(flowOf(listOf(userPlaylist)))

        val repo = MusicRepositoryImpl(
            localMusicSource = localMusicSource,
            downloadedMediaDataSource = downloadedMediaDataSource,
            savedProviderTrackDataSource = savedProviderTrackDataSource,
            favoriteDao = favoriteDao,
            playlistDao = playlistDao,
            playlistSongDao = playlistSongDao,
            historyDao = historyDao,
            curatedSource = curatedSource,
            bookmarkDao = null,
            defaultDispatcher = testDispatcher,
            ioDispatcher = testDispatcher,
            settingsRepository = settingsRepo,
            marker = Unit
        )

        // Curated playlist still protected from direct rename/track mutations
        repo.renamePlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID, "Hacked Name")
        verify(playlistDao, never()).rename(any(), any(), any())

        // Deleting curated playlist persists tombstone without deleting Room rows or user playlists
        repo.deletePlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        verify(playlistDao, never()).delete(any())
        assertThat(dismissedFlow.value).contains("dev-gift-somewhere-between")

        val afterDelete = repo.getPlaylists().first()
        assertThat(afterDelete.map { it.name }).containsExactly("Keep Me")
    }

    @Test
    fun musicRepository_getPlaylistSongs_hydratesDownloadedTracks() = runTest(testDispatcher) {
        val localMusicSource = mock<LocalMusicSource>()
        val downloadedMediaDataSource = mock<DownloadedMediaDataSource>()
        val savedProviderTrackDataSource = mock<SavedProviderTrackDataSource>()
        val favoriteDao = mock<FavoriteDao>()
        val playlistDao = mock<PlaylistDao>()
        val playlistSongDao = mock<PlaylistSongDao>()
        val historyDao = mock<HistoryDao>()

        val downloadedNotion = Song(
            id = MediaId("download_10"),
            title = "Notion",
            artist = "The Rare Occasions",
            album = "Notion",
            durationMs = 195000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.parse("file:///downloads/notion.mp3"),
            providerId = "jiosaavn",
            providerTrackId = "lI-UlXSP"
        )

        whenever(localMusicSource.observeSongs()).thenReturn(flowOf(emptyList()))
        whenever(downloadedMediaDataSource.observeDownloadedSongs()).thenReturn(flowOf(listOf(downloadedNotion)))
        whenever(savedProviderTrackDataSource.observeSavedTracks()).thenReturn(flowOf(emptyList()))

        val repo = MusicRepositoryImpl(
            localMusicSource,
            downloadedMediaDataSource,
            savedProviderTrackDataSource,
            favoriteDao,
            playlistDao,
            playlistSongDao,
            historyDao,
            curatedSource
        )

        val songs = repo.getPlaylistSongs(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID).first()
        assertThat(songs).hasSize(11)

        assertThat(songs[0].id.value).isEqualTo("download_10")
        assertThat(songs[0].title).isEqualTo("Notion")
        assertThat(songs[0].isDownloaded).isTrue()

        assertThat(songs[1].id.value).isEqualTo("jiosaavn:Y40_BDwl")
        assertThat(songs[1].title).isEqualTo("Sailor Song")
        assertThat(songs[1].uri).isEqualTo(Uri.EMPTY)
        assertThat(songs[1].isDownloaded).isFalse()
    }

    @Test
    fun songResolver_resolvesCuratedTrackStreamUrl() = runTest(testDispatcher) {
        val jioSaavnProvider = mock<MusicProvider>()
        whenever(jioSaavnProvider.providerId).thenReturn("jiosaavn")

        val sampleTrack = curatedSource.getCuratedTracks(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)[0]
        assertThat(sampleTrack.isSavedProviderTrack).isTrue()

        val mockResolvedTrack = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "lI-UlXSP",
            title = "Notion",
            artist = "The Rare Occasions",
            album = "Notion",
            streamUri = "https://mock.saavncdn.com/stream/notion.mp4"
        )
        whenever(jioSaavnProvider.getTrack("lI-UlXSP")).thenReturn(Result.Success(mockResolvedTrack))
        whenever(jioSaavnProvider.getPlaybackCapability(mockResolvedTrack)).thenReturn(
            PlaybackCapability.FullPlayback("https://mock.saavncdn.com/stream/notion.mp4")
        )

        val resolver = SongResolver(listOf(jioSaavnProvider), testDispatcher)
        val resolved = resolver.resolve(sampleTrack)

        assertThat(resolved.uri.toString()).isEqualTo("https://mock.saavncdn.com/stream/notion.mp4")
        assertThat(resolved.title).isEqualTo("Notion")
        assertThat(resolved.isDownloaded).isFalse()
    }
}
