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
    fun curatedPlaylists_metadataMatchesWebSpecificationExactly() {
        val playlists = curatedSource.getCuratedPlaylists()
        assertThat(playlists).hasSize(2)

        val p1 = playlists[0]
        assertThat(p1.id).isEqualTo(CuratedPlaylistDataSource.CURATED_DIL_SE_ID)
        assertThat(p1.curatedId).isEqualTo("dev-gift-dil-se")
        assertThat(p1.name).isEqualTo("Dil Se, For You")
        assertThat(p1.subtitle).isEqualTo("A gift from the developer.")
        assertThat(p1.description).isEqualTo(
            "A little collection of songs worth keeping close. Put together by the developer, with a mix of voices, stories and melodies. Hope you find something here that stays with you."
        )
        assertThat(p1.coverPath).isEqualTo("https://c.saavncdn.com/916/Maikhana-Hindi-2026-20260805202809-500x500.jpg")
        assertThat(p1.songCount).isEqualTo(12)
        assertThat(p1.isCurated).isTrue()

        val p2 = playlists[1]
        assertThat(p2.id).isEqualTo(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        assertThat(p2.curatedId).isEqualTo("dev-gift-somewhere-between")
        assertThat(p2.name).isEqualTo("Somewhere Between")
        assertThat(p2.subtitle).isEqualTo("A gift from the developer.")
        assertThat(p2.description).isEqualTo(
            "For the moments between everything else. Different sounds, different perspectives, and songs that deserve a place in your library. Curated with care by the developer."
        )
        assertThat(p2.coverPath).isEqualTo("https://c.saavncdn.com/576/Notion-English-2021-20211201233758-500x500.jpg")
        assertThat(p2.songCount).isEqualTo(11)
        assertThat(p2.isCurated).isTrue()
    }

    @Test
    fun playlistOne_dilSe_hasExactTwelveTracksInRequiredOrder() {
        val tracks = curatedSource.getCuratedTracks(CuratedPlaylistDataSource.CURATED_DIL_SE_ID)
        assertThat(tracks).hasSize(12)

        val expected = listOf(
            Triple("jiosaavn:9-spl1EK", "Maikhana", "Aric"),
            Triple("jiosaavn:M0BSUtZd", "I Met Her Again", "Maan Panu & Tav"),
            Triple("jiosaavn:toFSmKvK", "Ansuna", "Rishabh Vyas"),
            Triple("jiosaavn:-FTwmpbp", "Nafrat", "Darshan Raval"),
            Triple("jiosaavn:0zdT1ESD", "O Re Bewafa", "Asad Naeem"),
            Triple("jiosaavn:l5dvt7-f", "PYAAR?", "Naam Sujal & Aditya Pushkarna"),
            Triple("jiosaavn:Omx5LuZc", "Khamoshi", "Munawar Faruqui & Farhan Khan"),
            Triple("jiosaavn:JA9nko9Z", "Cigarette", "Farhan Khan & Mr.Doss"),
            Triple("jiosaavn:8tbgtHVB", "Tum Se Tum Tak", "Niyam"),
            Triple("jiosaavn:Sk9cDcWn", "Koi Apna Hoga", "Tony Kakkar"),
            Triple("jiosaavn:bCBGhdun", "Dua", "Hardbone Boy, Sinash"),
            Triple("jiosaavn:L5ZBgl5T", "Barsaat", "Banjaare & Roni")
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
    fun playlistTwo_somewhereBetween_hasExactElevenTracksInRequiredOrder() {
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
    fun musicRepository_emitsCuratedPlaylistsFirst_andPreservesUserPlaylists() = runTest(testDispatcher) {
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
        assertThat(playlists).hasSize(3)

        // Dev gift playlist 1 always first
        assertThat(playlists[0].id).isEqualTo(CuratedPlaylistDataSource.CURATED_DIL_SE_ID)
        assertThat(playlists[0].name).isEqualTo("Dil Se, For You")
        assertThat(playlists[0].isCurated).isTrue()

        // Dev gift playlist 2 always second
        assertThat(playlists[1].id).isEqualTo(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        assertThat(playlists[1].name).isEqualTo("Somewhere Between")
        assertThat(playlists[1].isCurated).isTrue()

        // User playlist preserved
        assertThat(playlists[2].id).isEqualTo(42L)
        assertThat(playlists[2].name).isEqualTo("My Synthwave Mix")
        assertThat(playlists[2].isCurated).isFalse()
    }

    @Test
    fun musicRepository_curatedPlaylistsAreProtectedFromRenameAndDelete() = runTest(testDispatcher) {
        val playlistDao = mock<PlaylistDao>()
        val playlistSongDao = mock<PlaylistSongDao>()
        val localMusicSource = mock<LocalMusicSource>()
        val downloadedMediaDataSource = mock<DownloadedMediaDataSource>()
        val savedProviderTrackDataSource = mock<SavedProviderTrackDataSource>()
        val favoriteDao = mock<FavoriteDao>()
        val historyDao = mock<HistoryDao>()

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

        // Attempt to rename curated playlists
        repo.renamePlaylist(CuratedPlaylistDataSource.CURATED_DIL_SE_ID, "Hacked Name")
        repo.renamePlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID, "Another Name")
        verify(playlistDao, never()).rename(any(), any(), any())

        // Attempt to delete curated playlists
        repo.deletePlaylist(CuratedPlaylistDataSource.CURATED_DIL_SE_ID)
        repo.deletePlaylist(CuratedPlaylistDataSource.CURATED_SOMEWHERE_BETWEEN_ID)
        verify(playlistDao, never()).delete(any())

        // Attempt to add or remove song from curated playlists
        repo.addSongToPlaylist(CuratedPlaylistDataSource.CURATED_DIL_SE_ID, MediaId("test_song"))
        repo.removeSongFromPlaylist(CuratedPlaylistDataSource.CURATED_DIL_SE_ID, MediaId("jiosaavn:9-spl1EK"))
        verify(playlistSongDao, never()).insert(any())
        verify(playlistSongDao, never()).delete(any(), any())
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

        // Simulate that track 0 (Maikhana) was downloaded by user
        val downloadedMaikhana = Song(
            id = MediaId("download_10"),
            title = "Maikhana",
            artist = "Aric",
            album = "Maikhana",
            durationMs = 147000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = mock(),
            providerId = "jiosaavn",
            providerTrackId = "9-spl1EK"
        )

        whenever(localMusicSource.observeSongs()).thenReturn(flowOf(emptyList()))
        whenever(downloadedMediaDataSource.observeDownloadedSongs()).thenReturn(flowOf(listOf(downloadedMaikhana)))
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

        val songs = repo.getPlaylistSongs(CuratedPlaylistDataSource.CURATED_DIL_SE_ID).first()
        assertThat(songs).hasSize(12)

        // First track should be hydrated with the downloaded version
        assertThat(songs[0].id.value).isEqualTo("download_10")
        assertThat(songs[0].title).isEqualTo("Maikhana")
        assertThat(songs[0].providerTrackId).isEqualTo("9-spl1EK")

        // Second track remains the curated streaming track
        assertThat(songs[1].id.value).isEqualTo("jiosaavn:M0BSUtZd")
        assertThat(songs[1].title).isEqualTo("I Met Her Again")
        assertThat(songs[1].uri).isEqualTo(Uri.EMPTY)
    }

    @Test
    fun songResolver_resolvesCuratedTrackStreamUrl() = runTest(testDispatcher) {
        val jioSaavnProvider = mock<MusicProvider>()
        whenever(jioSaavnProvider.providerId).thenReturn("jiosaavn")

        val sampleTrack = curatedSource.getCuratedTracks(CuratedPlaylistDataSource.CURATED_DIL_SE_ID)[0]
        assertThat(sampleTrack.isSavedProviderTrack).isTrue()

        val mockResolvedTrack = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "9-spl1EK",
            title = "Maikhana",
            artist = "Aric",
            album = "Maikhana",
            streamUri = "https://mock.saavncdn.com/stream/maikhana.mp4"
        )
        whenever(jioSaavnProvider.getTrack("9-spl1EK")).thenReturn(Result.Success(mockResolvedTrack))
        whenever(jioSaavnProvider.getPlaybackCapability(mockResolvedTrack)).thenReturn(
            PlaybackCapability.FullPlayback("https://mock.saavncdn.com/stream/maikhana.mp4")
        )

        val resolver = SongResolver(listOf(jioSaavnProvider), testDispatcher)
        val resolved = resolver.resolve(sampleTrack)

        assertThat(resolved.uri.toString()).isEqualTo("https://mock.saavncdn.com/stream/maikhana.mp4")
        assertThat(resolved.title).isEqualTo("Maikhana")
    }
}
