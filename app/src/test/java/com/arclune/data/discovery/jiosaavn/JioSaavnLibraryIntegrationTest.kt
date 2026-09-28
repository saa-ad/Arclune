package com.arclune.data.discovery.jiosaavn

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.FavoriteDao
import com.arclune.data.db.FavoriteEntity
import com.arclune.data.db.PlaylistDao
import com.arclune.data.db.PlaylistEntity
import com.arclune.data.db.PlaylistSongDao
import com.arclune.data.db.PlaylistSongEntity
import com.arclune.data.db.SavedProviderTrackDao
import com.arclune.data.download.ProviderDownloadSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.provider.ProviderTrack
import com.arclune.playback.SongResolver
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class JioSaavnLibraryIntegrationTest {

    private lateinit var db: ArcluneDatabase
    private lateinit var savedTrackDao: SavedProviderTrackDao
    private lateinit var favoriteDao: FavoriteDao
    private lateinit var playlistDao: PlaylistDao
    private lateinit var playlistSongDao: PlaylistSongDao

    private lateinit var mockWebServer: MockWebServer
    private lateinit var jioSaavnProvider: JioSaavnNativeProvider
    private lateinit var savedProviderTrackDataSource: SavedProviderTrackDataSource
    private lateinit var providerDownloadSource: ProviderDownloadSource
    private lateinit var songResolver: SongResolver

    private val gson = Gson()

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()

        savedTrackDao = db.savedProviderTrackDao()
        favoriteDao = db.favoriteDao()
        playlistDao = db.playlistDao()
        playlistSongDao = db.playlistSongDao()

        mockWebServer = MockWebServer()
        mockWebServer.start()

        jioSaavnProvider = JioSaavnNativeProvider(
            okHttpClient = OkHttpClient(),
            gson = gson,
            ioDispatcher = Dispatchers.Unconfined
        ).apply {
            baseUrl = mockWebServer.url("/api.php").toString()
        }

        val providers = listOf(jioSaavnProvider)
        savedProviderTrackDataSource = SavedProviderTrackDataSource(
            savedTrackDao = savedTrackDao,
            providers = providers,
            ioDispatcher = Dispatchers.Unconfined
        )

        providerDownloadSource = ProviderDownloadSource(providers = providers)
        songResolver = SongResolver(providers = providers, ioDispatcher = Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        mockWebServer.shutdown()
        db.close()
    }

    @Test
    fun downloadPipeline_suppliesDecrypted320CdnUriToDownloadSource() = runTest {
        val sampleResponse = """
            {
              "songs": [
                {
                  "id": "iycr0gEh",
                  "title": "Taare",
                  "subtitle": "Saswat Balan - Deewar Ke Uss Paar",
                  "image": "https://c.saavncdn.com/508/album-150x150.jpg",
                  "more_info": {
                    "album": "Deewar Ke Uss Paar",
                    "duration": "180",
                    "320kbps": "true",
                    "encrypted_media_url": "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyok8+Kkj4UVVjmqr+I7Pa/cfiBl0GDvlxr/4/xBOO0rPWqTqdHcZrbhw7tS9a8Gtq"
                  }
                }
              ]
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(sampleResponse))

        val discoveryItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "iycr0gEh",
            title = "Taare",
            artist = "Saswat Balan",
            album = "Deewar Ke Uss Paar"
        )

        val capability = providerDownloadSource.getCapability(discoveryItem)
        assertThat(capability).isInstanceOf(DownloadCapability.Downloadable::class.java)
        val downloadable = capability as DownloadCapability.Downloadable

        // Verify the 320kbps upgraded CDN URI is supplied to the download pipeline
        assertThat(downloadable.sourceUrl).isEqualTo("https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_320.mp4")
        assertThat(downloadable.fileName).isEqualTo("Saswat Balan - Taare.mp4")
    }

    @Test
    fun favoritesAndPlaylists_persistDeterministicIdentityAcrossSimulatedRestart() = runTest {
        // 1. Create a ProviderTrack from JioSaavn
        val providerTrack = ProviderTrack(
            providerId = "jiosaavn",
            providerTrackId = "iycr0gEh",
            title = "Taare",
            artist = "Saswat Balan",
            album = "Deewar Ke Uss Paar",
            artworkUrl = "https://c.saavncdn.com/508/album-500x500.jpg",
            durationMs = 180_000L,
            streamUri = "https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_320.mp4"
        )

        // 2. Save track into local library (Room saved_provider_tracks)
        val savedEntityId = savedProviderTrackDataSource.saveTrack(providerTrack)
        assertThat(savedEntityId).isGreaterThan(0L)

        // 3. Verify stable identity relies on provider + providerTrackId (NOT volatile streamUri)
        val savedEntity = savedTrackDao.findByProviderTrack("jiosaavn", "iycr0gEh")
        assertThat(savedEntity).isNotNull()
        assertThat(savedEntity?.provider).isEqualTo("jiosaavn")
        assertThat(savedEntity?.providerTrackId).isEqualTo("iycr0gEh")
        assertThat(savedEntity?.title).isEqualTo("Taare")
        assertThat(savedEntity?.artist).isEqualTo("Saswat Balan")

        // 4. Observe saved tracks as unified Song domain model
        val savedSongs = savedProviderTrackDataSource.observeSavedTracks().first()
        assertThat(savedSongs).hasSize(1)
        val song = savedSongs.first()
        val expectedSongId = MediaId("saved_$savedEntityId")
        assertThat(song.id).isEqualTo(expectedSongId)
        assertThat(song.providerId).isEqualTo("jiosaavn")
        assertThat(song.providerTrackId).isEqualTo("iycr0gEh")

        // 5. Add to Favorites (Room favorites table)
        favoriteDao.insert(FavoriteEntity(songId = song.id.value))
        assertThat(favoriteDao.isFavorite(song.id.value)).isTrue()

        // 6. Create Playlist & add song (Room playlist_songs table)
        val playlistId = playlistDao.insert(PlaylistEntity(name = "Bollywood Favorites"))
        playlistSongDao.insert(
            PlaylistSongEntity(
                playlistId = playlistId,
                songId = song.id.value,
                position = 0
            )
        )
        val playlistSongIds = playlistSongDao.getSongs(playlistId).map { it.songId }
        assertThat(playlistSongIds).containsExactly(song.id.value)

        // 7. Simulated App Restart: re-query Room tables
        val reloadedEntities = savedTrackDao.observeAll().first()
        assertThat(reloadedEntities).hasSize(1)
        assertThat(reloadedEntities.first().provider).isEqualTo("jiosaavn")
        assertThat(reloadedEntities.first().providerTrackId).isEqualTo("iycr0gEh")

        // Favorites persist
        val reloadedFavoriteIds = favoriteDao.observeFavoriteIds().first()
        assertThat(reloadedFavoriteIds).containsExactly(expectedSongId.value)

        // Playlist membership persists
        val reloadedPlaylistSongs = playlistSongDao.observeSongs(playlistId).first()
        assertThat(reloadedPlaylistSongs).hasSize(1)
        assertThat(reloadedPlaylistSongs.first().songId).isEqualTo(expectedSongId.value)

        // 8. Playback Resolution: SongResolver resolves fresh stream URL via provider on demand
        val freshTrackResponse = """
            {
              "songs": [
                {
                  "id": "iycr0gEh",
                  "title": "Taare",
                  "subtitle": "Saswat Balan - Deewar Ke Uss Paar",
                  "more_info": {
                    "320kbps": "true",
                    "encrypted_media_url": "ID2ieOjCrwfgWvL5sXl4B1ImC5QfbsDyok8+Kkj4UVVjmqr+I7Pa/cfiBl0GDvlxr/4/xBOO0rPWqTqdHcZrbhw7tS9a8Gtq"
                  }
                }
              ]
            }
        """.trimIndent()
        mockWebServer.enqueue(MockResponse().setResponseCode(200).setBody(freshTrackResponse))

        val resolvedSong = songResolver.resolve(song)
        assertThat(resolvedSong.uri.toString()).isEqualTo("https://aac.saavncdn.com/508/a35c046d7dd92e617b4db70036dd1651_320.mp4")
    }
}
