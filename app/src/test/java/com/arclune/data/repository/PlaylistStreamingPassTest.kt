package com.arclune.data.repository

import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.core.util.TimeUtils
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetFavoriteSongsUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.playback.SongResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException

/**
 * Regression tests for the Playlist/Favorites/Streaming playback pass.
 *
 * Core invariant under test:
 *   PLAYLIST MEMBERSHIP != DOWNLOAD STATE  and  FAVORITE STATE != DOWNLOAD STATE
 *
 * Covers: streamed-only add (A), downloaded add (B), open mixed playlist (C),
 * count (D), hydration of both (E), queue contains both (F), local resolution (G),
 * streaming resolution (H), missing-file streaming fallback (I), offline streamed
 * retained-but-unplayable (J), offline downloaded still plays (K), Favorites on
 * fresh DB (L), streamed/downloaded favoriting (M/N), unfavorite (O), existing
 * playlists intact (P), existing data survives with no schema reset (Q).
 */
@RunWith(RobolectricTestRunner::class)
class PlaylistStreamingPassTest {

    private lateinit var db: ArcluneDatabase
    private lateinit var fakeProvider: FakeProvider
    private lateinit var savedDataSource: SavedProviderTrackDataSource
    private lateinit var downloadedDataSource: DownloadedMediaDataSource
    private lateinit var repository: MusicRepositoryImpl
    private lateinit var resolver: SongResolver

    private lateinit var addTrackToPlaylist: AddProviderTrackToPlaylistUseCase
    private lateinit var favoriteTrack: FavoriteProviderTrackUseCase
    private lateinit var toggleFavorite: ToggleFavoriteUseCase
    private lateinit var getFavoriteSongs: GetFavoriteSongsUseCase
    private lateinit var createPlaylist: CreatePlaylistUseCase
    private lateinit var addSongToPlaylist: AddSongToPlaylistUseCase
    private lateinit var getPlaylistSongs: GetPlaylistSongsUseCase

    private lateinit var tmpDir: File

    private val streamedTrack = ProviderTrack(
        providerId = "testprovider",
        providerTrackId = "stream1",
        title = "Streamed Song",
        artist = "Stream Artist",
        album = "Stream Album",
        artworkUrl = "https://cdn.test/art1.jpg",
        durationMs = 200_000L
    )

    private val deviceSong = Song(
        id = MediaId("device-1"),
        title = "Device Song",
        artist = "Device Artist",
        album = "Device Album",
        durationMs = 180_000L,
        source = SongSource.DEVICE,
        uri = Uri.parse("content://media/external/audio/1")
    )

    private class FakeProvider : MusicProvider {
        override val providerId: String = "testprovider"
        override val providerName: String = "Test Provider"
        var failWith: Throwable? = null
        var getTrackCalls: Int = 0

        override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> =
            Result.Success(emptyList())

        override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
            getTrackCalls++
            failWith?.let { return Result.Error(it) }
            return Result.Success(
                ProviderTrack(
                    providerId = providerId,
                    providerTrackId = providerTrackId,
                    title = "Track $providerTrackId",
                    artist = "Stream Artist",
                    streamUri = "https://cdn.test/$providerTrackId.mp3"
                )
            )
        }

        override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability {
            val stream = track.streamUri ?: track.extra["streamUrl"]
            return if (!stream.isNullOrBlank()) PlaybackCapability.FullPlayback(stream)
            else PlaybackCapability.NotPlayable
        }

        override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability =
            DownloadCapability.NotDownloadable

        override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> =
            Result.Success(track.streamUri)

        override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> =
            Result.Success(null)
    }

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            ArcluneDatabase::class.java
        ).allowMainThreadQueries().build()
        tmpDir = File(
            ApplicationProvider.getApplicationContext<android.content.Context>().cacheDir,
            "stream-pass-${System.nanoTime()}"
        )
        tmpDir.mkdirs()

        fakeProvider = FakeProvider()
        savedDataSource = SavedProviderTrackDataSource(
            db.savedProviderTrackDao(),
            listOf(fakeProvider),
            Dispatchers.Unconfined
        )
        downloadedDataSource = DownloadedMediaDataSource(db.downloadDao(), Dispatchers.Unconfined)
        repository = MusicRepositoryImpl(
            LocalMusicSource(listOf(deviceSong)),
            downloadedDataSource,
            savedDataSource,
            db.favoriteDao(),
            db.playlistDao(),
            db.playlistSongDao(),
            db.historyDao()
        )
        resolver = SongResolver(listOf(fakeProvider), Dispatchers.Unconfined)

        addTrackToPlaylist = AddProviderTrackToPlaylistUseCase(savedDataSource, repository)
        favoriteTrack = FavoriteProviderTrackUseCase(savedDataSource, repository)
        toggleFavorite = ToggleFavoriteUseCase(repository)
        getFavoriteSongs = GetFavoriteSongsUseCase(repository)
        createPlaylist = CreatePlaylistUseCase(repository)
        addSongToPlaylist = AddSongToPlaylistUseCase(repository)
        getPlaylistSongs = GetPlaylistSongsUseCase(repository)
    }

    @After
    fun tearDown() {
        db.close()
        tmpDir.deleteRecursively()
    }

    private fun realAudioFile(name: String): File =
        File(tmpDir, name).apply { writeText("fake-audio-bytes") }

    private suspend fun insertCompletedDownload(
        providerItemId: String,
        file: File?,
        title: String = "Local Song",
        artist: String = "Local Artist"
    ): Long {
        val entity = DownloadEntity(
            provider = "testprovider",
            providerItemId = providerItemId,
            title = title,
            artist = artist,
            album = "Local Album",
            durationMs = 190_000L,
            destinationPath = file?.absolutePath,
            localAudioUri = file?.let { "file://${it.absolutePath}" },
            isDownloaded = true,
            status = DownloadStatus.COMPLETED.name,
            progress = 100,
            downloadedBytes = 1024L,
            totalBytes = 1024L
        )
        return db.downloadDao().upsert(entity)
    }

    // ── A/B/C/D/E: streamed-only + downloaded add, open, count, hydration ──

    @Test
    fun mixedPlaylist_streamedAndDownloaded_bothHydrateWithCount() = runTest {
        val playlistId = createPlaylist("Mix")
        val audioFile = realAudioFile("local1.mp3")
        val downloadId = insertCompletedDownload("dl1", audioFile)
        val downloadSongId = MediaId("download_$downloadId")

        // A. Streamed-only track added without downloading.
        val savedId = addTrackToPlaylist(playlistId, streamedTrack)
        // B. Downloaded track added to the same playlist.
        addSongToPlaylist(playlistId, downloadSongId)

        // C/D/E. Open playlist: count reflects both, hydration returns both.
        val songs = getPlaylistSongs(playlistId).first()
        assertThat(songs).hasSize(2)
        assertThat(songs.map { it.id.value }).containsExactly(savedId.value, downloadSongId.value).inOrder()
        assertThat(repository.getPlaylists().first().first { it.id == playlistId }.songCount).isEqualTo(2)

        val streamed = songs.first { it.id == savedId }
        assertThat(streamed.providerId).isEqualTo("testprovider")
        assertThat(streamed.providerTrackId).isEqualTo("stream1")
        val downloaded = songs.first { it.id == downloadSongId }
        assertThat(downloaded.uri.toString()).contains("local1.mp3")
        assertThat(downloaded.isDownloaded).isTrue()
        // Membership alone never reports downloaded for the streamed item.
        assertThat(streamed.isDownloaded).isFalse()
    }

    @Test
    fun addStreamedTrackTwice_noDuplicateRows() = runTest {
        val playlistId = createPlaylist("Mix")
        addTrackToPlaylist(playlistId, streamedTrack)
        addTrackToPlaylist(playlistId, streamedTrack)

        val songs = getPlaylistSongs(playlistId).first()
        assertThat(songs).hasSize(1)
    }

    // ── F: queue contains both ──

    @Test
    fun playMixedPlaylist_queueContainsBothDownloadedAndStreamed() = runTest {
        val playlistId = createPlaylist("Mix")
        val audioFile = realAudioFile("local2.mp3")
        val downloadId = insertCompletedDownload("dl2", audioFile)
        val savedId = addTrackToPlaylist(playlistId, streamedTrack)
        addSongToPlaylist(playlistId, MediaId("download_$downloadId"))

        val songs = getPlaylistSongs(playlistId).first()
        assertThat(songs).hasSize(2)

        val controller = Mockito.mock(PlaybackController::class.java)
        val playSong = PlaySongUseCase(controller)
        playSong(songs.first { it.id == savedId }, songs)

        val captor = argumentCaptor<List<Song>>()
        verify(controller).playQueue(captor.capture(), any())
        assertThat(captor.firstValue.map { it.id.value })
            .containsExactly(savedId.value, "download_$downloadId").inOrder()
    }

    // ── G/H: local vs streaming resolution ──

    @Test
    fun downloadedItem_resolvesLocallyWithoutProvider() = runTest {
        val audioFile = realAudioFile("local3.mp3")
        val downloadId = insertCompletedDownload("dl3", audioFile)
        val playlistId = createPlaylist("Mix")
        addSongToPlaylist(playlistId, MediaId("download_$downloadId"))

        val downloaded = getPlaylistSongs(playlistId).first().single()
        fakeProvider.getTrackCalls = 0
        val resolved = resolver.resolve(downloaded)

        assertThat(resolved.uri.toString()).contains("local3.mp3")
        assertThat(fakeProvider.getTrackCalls).isEqualTo(0)
    }

    @Test
    fun streamedItem_resolvesThroughStreamingProvider() = runTest {
        val playlistId = createPlaylist("Mix")
        val savedId = addTrackToPlaylist(playlistId, streamedTrack)

        val streamed = getPlaylistSongs(playlistId).first().single { it.id == savedId }
        val resolved = resolver.resolve(streamed)

        assertThat(resolved.uri.toString()).isEqualTo("https://cdn.test/stream1.mp3")
    }

    // ── I: missing local file falls back to streaming, row retained ──

    @Test
    fun missingLocalFile_playlistRetainsItem_andResolverStreams() = runTest {
        val playlistId = createPlaylist("Mix")
        // Download record exists but the file is gone.
        val downloadId = insertCompletedDownload("dl-gone", file = null)
        addSongToPlaylist(playlistId, MediaId("download_$downloadId"))

        // Item remains in the playlist (row retained, not deleted).
        val songs = getPlaylistSongs(playlistId).first()
        assertThat(songs).hasSize(1)
        assertThat(db.playlistSongDao().getSongs(playlistId).map { it.songId })
            .containsExactly("download_$downloadId")

        // Placeholder carries provider identity with no local URI: never "downloaded".
        val fallback = songs.single()
        assertThat(fallback.providerId).isEqualTo("testprovider")
        assertThat(fallback.providerTrackId).isEqualTo("dl-gone")
        assertThat(fallback.isDownloaded).isFalse()

        // Online: falls back to provider streaming.
        val resolved = resolver.resolve(fallback)
        assertThat(resolved.uri.toString()).isEqualTo("https://cdn.test/dl-gone.mp3")
    }

    @Test
    fun deletedAfterHydration_resolverFallsBackToStreaming() = runTest {
        val audioFile = realAudioFile("local4.mp3")
        val stale = Song(
            id = MediaId("download_4242"),
            title = "Local Song",
            artist = "Local Artist",
            album = "Local Album",
            durationMs = 190_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.fromFile(audioFile),
            providerId = "testprovider",
            providerTrackId = "dl4"
        )
        assertThat(audioFile.delete()).isTrue()

        val resolved = resolver.resolve(stale)
        assertThat(resolved.uri.toString()).isEqualTo("https://cdn.test/dl4.mp3")
    }

    // ── J/K: offline behavior ──

    @Test
    fun offline_streamedRemainsButUnresolved_downloadedStillPlays() = runTest {
        val playlistId = createPlaylist("Mix")
        val audioFile = realAudioFile("local5.mp3")
        val downloadId = insertCompletedDownload("dl5", audioFile)
        val savedId = addTrackToPlaylist(playlistId, streamedTrack)
        addSongToPlaylist(playlistId, MediaId("download_$downloadId"))

        fakeProvider.failWith = IOException("No internet")

        // J. Streamed-only item remains in the playlist but cannot resolve a stream.
        val songs = getPlaylistSongs(playlistId).first()
        assertThat(songs.map { it.id.value })
            .containsExactly(savedId.value, "download_$downloadId").inOrder()
        val unresolved = resolver.resolve(songs.first { it.id == savedId })
        assertThat(unresolved.uri).isEqualTo(Uri.EMPTY)

        // K. Downloaded item still resolves locally with no provider access.
        fakeProvider.getTrackCalls = 0
        val local = resolver.resolve(songs.first { it.id.value == "download_$downloadId" })
        assertThat(local.uri.toString()).contains("local5.mp3")
        assertThat(fakeProvider.getTrackCalls).isEqualTo(0)
    }

    // ── Duration: totals from hydrated metadata (downloaded + streamed) ──

    @Test
    fun mixedPlaylist_itemsCarryDurations_totalSumsBoth() = runTest {
        val playlistId = createPlaylist("Mix")
        val audioFile = realAudioFile("local-dur.mp3")
        val downloadId = insertCompletedDownload("dl-dur", audioFile)
        val savedId = addTrackToPlaylist(playlistId, streamedTrack)
        addSongToPlaylist(playlistId, MediaId("download_$downloadId"))

        val songs = getPlaylistSongs(playlistId).first()
        assertThat(songs).hasSize(2)

        // Downloaded item keeps its download metadata duration.
        val downloaded = songs.first { it.id.value == "download_$downloadId" }
        assertThat(downloaded.durationMs).isEqualTo(190_000L)
        // Streamed-only item keeps its provider metadata duration.
        val streamed = songs.first { it.id == savedId }
        assertThat(streamed.durationMs).isEqualTo(200_000L)

        // Total sums both — no local-file probing, streamed included.
        val total = TimeUtils.sumKnownDurationsMs(songs.map { it.durationMs })
        assertThat(total).isEqualTo(390_000L)
        assertThat(TimeUtils.formatTotalDuration(total)).isEqualTo("6 min 30 sec")
    }

    // ── L/M/N/O: Favorites as permanent system playlist ──

    @Test
    fun favorites_freshDb_streamedAndDownloaded_unfavoriteKeepsRest() = runTest {
        // L. Favorites exists (empty, usable) before any custom playlist is created.
        assertThat(db.favoriteDao().getAllIds()).isEmpty()
        assertThat(getFavoriteSongs().first()).isEmpty()

        // M. Streamed-only track can be favorited without downloading.
        val streamedId = favoriteTrack(streamedTrack)
        assertThat(getFavoriteSongs().first().map { it.id.value }).containsExactly(streamedId.value)

        // N. Downloaded track can be favorited.
        val audioFile = realAudioFile("local6.mp3")
        val downloadId = insertCompletedDownload("dl6", audioFile)
        toggleFavorite(MediaId("download_$downloadId"))
        assertThat(getFavoriteSongs().first().map { it.id.value })
            .containsExactly(streamedId.value, "download_$downloadId")

        // O. Unfavoriting removes only the favorite row: track + playlists intact.
        val playlistId = createPlaylist("Keep")
        addSongToPlaylist(playlistId, streamedId)
        toggleFavorite(streamedId)
        assertThat(getFavoriteSongs().first().map { it.id.value })
            .containsExactly("download_$downloadId")
        assertThat(repository.getSongs().first().map { it.id.value }).contains(streamedId.value)
        assertThat(getPlaylistSongs(playlistId).first().map { it.id.value })
            .containsExactly(streamedId.value)
    }

    // ── P/Q: existing data intact, no schema reset ──

    @Test
    fun existingPlaylistsAndFavorites_surviveMixedOps_noSchemaReset() = runTest {
        // Legacy rows predate this pass.
        val keepId = createPlaylist("Legacy Keep")
        addSongToPlaylist(keepId, deviceSong.id)
        toggleFavorite(deviceSong.id)

        // New-pass operations on other playlists/favorites.
        val mixId = createPlaylist("Mix")
        addTrackToPlaylist(mixId, streamedTrack)
        val streamedId = MediaId("saved_${db.savedProviderTrackDao().findByProviderTrack("testprovider", "stream1")!!.id}")
        favoriteTrack(streamedTrack.copy(providerTrackId = "stream1"))

        // P. Existing custom playlist + favorites remain intact and ordered.
        assertThat(getPlaylistSongs(keepId).first().map { it.id.value })
            .containsExactly("device-1").inOrder()
        val favIds = getFavoriteSongs().first().map { it.id.value }
        assertThat(favIds).contains("device-1")
        assertThat(favIds).contains(streamedId.value)

        // Q. No database reset: current Room v14 intact, all tables and rows survive.
        assertThat(db.openHelper.writableDatabase.version).isEqualTo(14)
        assertThat(db.playlistDao().observePlaylistsWithCounts().first().map { it.name })
            .containsExactly("Legacy Keep", "Mix")
        assertThat(db.favoriteDao().getAllIds()).containsAtLeast("device-1", streamedId.value)
    }
}
