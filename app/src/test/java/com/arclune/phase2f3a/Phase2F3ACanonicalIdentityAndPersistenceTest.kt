package com.arclune.phase2f3a

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkManager
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.db.DownloadEntity
import com.arclune.data.db.PlaylistEntity
import com.arclune.data.db.PlaylistSongEntity
import com.arclune.data.db.SavedProviderTrackEntity
import com.arclune.data.db.findByCanonicalProviderItem
import com.arclune.data.db.findByCanonicalProviderTrack
import com.arclune.data.discovery.CompositeDiscoveryDataSource
import com.arclune.data.discovery.itunes.ItunesApiService
import com.arclune.data.discovery.itunes.ItunesDiscoveryDataSource
import com.arclune.data.discovery.itunes.ItunesSearchResponse
import com.arclune.data.playback.DefaultAuthorizedPlaybackSource
import com.arclune.data.playback.DemoAuthorizedPlaybackSource
import com.arclune.data.playback.ItunesAuthorizedPlaybackSource
import com.arclune.data.discovery.archiveorg.ArchiveOrgApiService
import com.arclune.data.discovery.archiveorg.ArchiveOrgDoc
import com.arclune.data.discovery.archiveorg.ArchiveOrgSearchBody
import com.arclune.data.discovery.archiveorg.ArchiveOrgSearchResponse
import com.arclune.data.curated.CuratedPlaylistDataSource
import com.arclune.data.discovery.musopen.MusopenMusicProvider
import com.arclune.data.discovery.audius.AudiusMusicProvider
import com.arclune.data.download.AuthorizedDownloadSource
import com.arclune.data.download.DownloadedMediaDataSource
import com.arclune.data.playback.AuthorizedPlaybackSource
import com.arclune.data.playback.ProviderPlaybackSource
import com.arclune.data.repository.DownloadRepositoryImpl
import com.arclune.data.repository.MusicRepositoryImpl
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.toCatalogTrack
import com.arclune.domain.catalog.toPlayableSongOrNull
import com.arclune.domain.catalog.toProviderTrack
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.toDownloadDiscoveryItem
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.SearchSongsUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.search.SearchViewModel
import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.argThat
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase2F3ACanonicalIdentityAndPersistenceTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private lateinit var tempFiles: MutableList<File>

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempFiles = mutableListOf()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        db.close()
        tempFiles.forEach { it.delete() }
    }

    @Test
    fun discoveryCatalogMappers_extractSnakeAndCamelCaseMetadata_andEnforceItunesPreviewOnly() {
        val camelCaseNetease = DiscoveryItem(
            provider = "163",
            providerItemId = "9911",
            title = "Midnight Rain",
            artist = "Artist N",
            album = "Night",
            durationMs = 240_000L,
            extra = mapOf(
                "albumId" to "ne_alb_7",
                "artistId" to "ne_art_3",
                "trackNumber" to "5",
                "discNumber" to "2",
                "releaseDate" to "2023-11-01",
                "genres" to "Mandopop, Synthpop",
                "language" to "zh",
                "fee" to "0",
                "capabilities" to "SEARCH,METADATA,STREAM"
            )
        )

        val catalogTrack = camelCaseNetease.toCatalogTrack()
        assertThat(catalogTrack.providerId).isEqualTo("netease")
        assertThat(catalogTrack.providerAlbumId).isEqualTo("ne_alb_7")
        assertThat(catalogTrack.providerArtistId).isEqualTo("ne_art_3")
        assertThat(catalogTrack.trackNumber).isEqualTo(5)
        assertThat(catalogTrack.discNumber).isEqualTo(2)
        assertThat(catalogTrack.year).isEqualTo(2023)
        assertThat(catalogTrack.genres).containsExactly("Mandopop", "Synthpop").inOrder()
        assertThat(catalogTrack.language).isEqualTo("zh")
        assertThat(catalogTrack.availability).isEqualTo(TrackAvailability.Streamable(true))

        val asProviderTrack = camelCaseNetease.toProviderTrack()
        assertThat(asProviderTrack.providerId).isEqualTo("netease")
        assertThat(asProviderTrack.providerAlbumId).isEqualTo("ne_alb_7")
        assertThat(asProviderTrack.providerArtistId).isEqualTo("ne_art_3")
        assertThat(asProviderTrack.trackNumber).isEqualTo(5)
        assertThat(asProviderTrack.discNumber).isEqualTo(2)
        assertThat(asProviderTrack.genres).containsExactly("Mandopop", "Synthpop").inOrder()
        assertThat(asProviderTrack.releaseDate).isEqualTo("2023-11-01")
        assertThat(asProviderTrack.toDiscoveryItem().extra["release_date"]).isEqualTo("2023-11-01")

        // Even if someone passes a bogus streamUri on an iTunes item, mapping keeps iTunes preview-only.
        val itunesItem = DiscoveryItem(
            provider = "apple_music",
            providerItemId = "it_55",
            title = "Snippet",
            artist = "Apple Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/preview_55.m4a",
            extra = mapOf(
                "streamUri" to "https://audio-ssl.itunes.apple.com/preview_55.m4a",
                "album_id" to "it_alb_1",
                "artist_id" to "it_art_2"
            )
        )
        val itunesSong = itunesItem.toPlayableSongOrNull()!!
        assertThat(itunesSong.id).isEqualTo(MediaId("preview:itunes:it_55"))
        assertThat(itunesSong.source).isEqualTo(SongSource.PREVIEW)
        assertThat(itunesSong.isPreviewOnly).isTrue()
        assertThat(itunesSong.providerId).isEqualTo("itunes")
        assertThat(itunesSong.providerAlbumId).isEqualTo("it_alb_1")
        assertThat(itunesSong.providerArtistId).isEqualTo("it_art_2")
    }

    @Test
    fun searchDeduplicator_isolatesForeignIdsAndPlaybackUrls_acrossDifferentProviders() {
        val queryNorm = SearchQueryNormalizer()
        val resultNorm = SearchResultNormalizer(queryNorm)
        val deduplicator = SearchDeduplicator()

        val audiusTrack = DiscoveryItem(
            provider = "audius",
            providerItemId = "aud_track_1",
            title = "Golden Hour",
            artist = "JVKE",
            durationMs = 209_000L,
            extra = mapOf(
                "streamUri" to "https://audius.example/tracks/aud_track_1/stream",
                "artist_id" to "aud_art_9",
                "capabilities" to "SEARCH,METADATA,STREAM"
            )
        )
        val itunesTrack = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "it_9999",
            title = "Golden Hour",
            artist = "JVKE",
            album = "this is what ____ feels like",
            artworkUrl = "https://mzstatic.com/golden.jpg",
            durationMs = 209_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/golden_30s.m4a",
            extra = mapOf(
                "album_id" to "it_alb_foreign",
                "artist_id" to "it_art_foreign",
                "genres" to "Pop",
                "release_date" to "2022-07-15T07:00:00Z",
                "fee" to "8",
                "track_number" to "3"
            )
        )

        val merged = deduplicator.deduplicate(
            listOf(resultNorm.normalize(audiusTrack), resultNorm.normalize(itunesTrack))
        ).single().originalItem

        assertThat(merged.provider).isEqualTo("audius")
        assertThat(merged.providerItemId).isEqualTo("aud_track_1")
        assertThat(merged.previewUrl).isNull()
        assertThat(merged.artworkUrl).isEqualTo("https://mzstatic.com/golden.jpg")
        assertThat(merged.extra["alternateProviders"]).isEqualTo("audius,iTunes")
        assertThat(merged.extra["itunesPreviewUrl"]).isEqualTo("https://audio-ssl.itunes.apple.com/golden_30s.m4a")
        // Descriptive metadata merged safely
        assertThat(merged.extra["genres"]).isEqualTo("Pop")
        assertThat(merged.extra["release_date"]).isEqualTo("2022-07-15T07:00:00Z")
        // Foreign IDs & provider control flags must NOT leak across providers
        assertThat(merged.extra["album_id"]).isNull()
        assertThat(merged.extra["artist_id"]).isEqualTo("aud_art_9")
        assertThat(merged.extra["fee"]).isNull()
    }

    @Test
    fun searchDeduplicator_mergesMissingIdsWithinSameCanonicalProvider() {
        val queryNorm = SearchQueryNormalizer()
        val resultNorm = SearchResultNormalizer(queryNorm)
        val deduplicator = SearchDeduplicator()

        val first = DiscoveryItem(
            provider = "archiveorg",
            providerItemId = "ia_1",
            title = "Moonlight",
            artist = "Debussy",
            durationMs = 240_000L,
            extra = mapOf("streamUri" to "https://archive.org/download/ia_1/moonlight.mp3")
        )
        val second = DiscoveryItem(
            provider = "internet_archive",
            providerItemId = "ia_1",
            title = "Moonlight",
            artist = "Debussy",
            durationMs = 240_000L,
            extra = mapOf("album_id" to "ia_1", "track_number" to "1")
        )

        val mergedList = deduplicator.deduplicate(listOf(resultNorm.normalize(first), resultNorm.normalize(second)))
        assertThat(mergedList).hasSize(1)
        assertThat(mergedList.single().originalItem.extra["album_id"]).isEqualTo("ia_1")
    }

    @Test
    fun providerPlaybackSource_neverUsesItunesPreviewUrlAsGenericFallback() = runTest {
        val playbackSource = ProviderPlaybackSource(emptyList())
        val unbackedRemoteTrack = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_1",
            title = "Unresolved",
            artist = "Artist",
            extra = mapOf("itunesPreviewUrl" to "https://audio-ssl.itunes.apple.com/30s.m4a")
        )

        assertThat(playbackSource.getCapability(unbackedRemoteTrack)).isEqualTo(PlaybackCapability.NotPlayable)
    }

    @Test
    fun audiusAndArchiveProviders_preserveValidIdsWithoutFabrication() = runTest {
        val audius = AudiusMusicProvider(OkHttpClient(), Gson(), Dispatchers.Unconfined)
        val audiusJson = Gson().fromJson(
            """
            {
              "id": "aud_99",
              "title": "Drift",
              "duration": 180,
              "album": "Open Air",
              "album_id": "alb_aud_99",
              "user": { "id": "usr_5", "name": "Koda" }
            }
            """.trimIndent(),
            JsonObject::class.java
        )
        val audiusTrack = audius.mapToProviderTrack(audiusJson)!!
        assertThat(audiusTrack.providerAlbumId).isEqualTo("alb_aud_99")
        assertThat(audiusTrack.providerArtistId).isEqualTo("usr_5")
        assertThat(audiusTrack.language).isNull()

        val fakeArchiveApi = object : ArchiveOrgApiService {
            override suspend fun search(
                query: String,
                fields: String,
                rows: Int,
                page: Int,
                output: String
            ): ArchiveOrgSearchResponse = ArchiveOrgSearchResponse(
                response = ArchiveOrgSearchBody(
                    numFound = 1,
                    docs = listOf(
                        ArchiveOrgDoc(
                            identifier = "gd1977-05-08",
                            title = "Cornell 77",
                            creator = Gson().toJsonTree("Grateful Dead"),
                            year = Gson().toJsonTree("1977")
                        )
                    )
                )
            )

            override suspend fun trending(
                query: String,
                fields: String,
                rows: Int,
                sort: String,
                output: String
            ): ArchiveOrgSearchResponse = ArchiveOrgSearchResponse()

            override suspend fun getMetadata(identifier: String) =
                throw UnsupportedOperationException("not called")
        }
        val musopenProvider = MusopenMusicProvider(fakeArchiveApi)
        val musopenSearch = (musopenProvider.search("Cornell", 10) as Result.Success).data.single()
        assertThat(musopenSearch.providerTrackId).isEqualTo("gd1977-05-08")
        assertThat(musopenSearch.providerAlbumId).isNull()
        assertThat(musopenSearch.providerArtistId).isNull()
    }

    @Test
    fun downloadPersistence_preservesAndRestoresFullMetadataAndCanonicalProvider() = runTest {
        val audioFile = File(context.cacheDir, "phase2f3a_test.mp3").apply {
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        tempFiles += audioFile

        val downloadSource = object : AuthorizedDownloadSource {
            override suspend fun getCapability(item: DiscoveryItem): DownloadCapability =
                DownloadCapability.Downloadable(
                    sourceUrl = "https://cdn.example/track.mp3",
                    fileName = "Artist - Track.mp3",
                    totalBytes = 4L
                )
        }
        val repo = DownloadRepositoryImpl(
            downloadDao = db.downloadDao(),
            authorizedDownloadSource = downloadSource,
            context = context,
            workManager = Mockito.mock(WorkManager::class.java),
            ioDispatcher = Dispatchers.Unconfined
        )

        val item = DiscoveryItem(
            provider = "archiveorg",
            providerItemId = "dl_arch_1",
            title = "Symphony",
            artist = "Orchestra",
            album = "Live Hall",
            durationMs = 250_000L,
            extra = mapOf(
                "album_id" to "alb_arch_1",
                "artist_id" to "art_arch_1",
                "track_number" to "4",
                "disc_number" to "2",
                "release_date" to "1998-05-12",
                "genres" to "Classical, Orchestral",
                "language" to "en"
            )
        )

        val id = repo.enqueue(item)
        val inserted = db.downloadDao().getById(id)!!
        assertThat(inserted.provider).isEqualTo("internet_archive")
        assertThat(inserted.providerAlbumId).isEqualTo("alb_arch_1")
        assertThat(inserted.providerArtistId).isEqualTo("art_arch_1")
        assertThat(inserted.trackNumber).isEqualTo(4)
        assertThat(inserted.discNumber).isEqualTo(2)
        assertThat(inserted.year).isEqualTo(1998)
        assertThat(inserted.language).isEqualTo("en")

        // Lookup by canonical or legacy alias converges on the same record
        assertThat(repo.enqueue(item.copy(provider = "internet_archive"))).isEqualTo(id)
        assertThat(repo.enqueue(item.copy(provider = "archive"))).isEqualTo(id)

        // Complete download pointing at our valid temp audio file and verify DownloadedMediaDataSource -> Song
        val completed = inserted.copy(
            status = DownloadStatus.COMPLETED.name,
            destinationPath = audioFile.absolutePath,
            localAudioUri = Uri.fromFile(audioFile).toString(),
            isDownloaded = true,
            progress = 100
        )
        db.downloadDao().upsert(completed)

        val domainDownload = repo.observeDownload(id).first()!!
        assertThat(domainDownload.provider).isEqualTo("internet_archive")
        assertThat(domainDownload.providerAlbumId).isEqualTo("alb_arch_1")
        assertThat(domainDownload.providerArtistId).isEqualTo("art_arch_1")
        assertThat(domainDownload.trackNumber).isEqualTo(4)
        assertThat(domainDownload.discNumber).isEqualTo(2)
        assertThat(domainDownload.year).isEqualTo(1998)
        assertThat(domainDownload.genres).containsExactly("Classical", "Orchestral").inOrder()
        assertThat(domainDownload.language).isEqualTo("en")

        val mediaDataSource = DownloadedMediaDataSource(db.downloadDao(), Dispatchers.Unconfined)
        val restoredSong = mediaDataSource.observeDownloadedSongs().first().single()
        assertThat(restoredSong.providerId).isEqualTo("internet_archive")
        assertThat(restoredSong.providerTrackId).isEqualTo("dl_arch_1")
        assertThat(restoredSong.providerAlbumId).isEqualTo("alb_arch_1")
        assertThat(restoredSong.providerArtistId).isEqualTo("art_arch_1")
        assertThat(restoredSong.trackNumber).isEqualTo(4)
        assertThat(restoredSong.discNumber).isEqualTo(2)
        assertThat(restoredSong.year).isEqualTo(1998)
        assertThat(restoredSong.genre).isEqualTo("Classical")
        assertThat(restoredSong.genres).containsExactly("Classical", "Orchestral").inOrder()
        assertThat(restoredSong.language).isEqualTo("en")

        // Delete backing file to verify MusicRepositoryImpl.toStreamingFallback() also keeps full metadata
        audioFile.delete()
        val playlistId = db.playlistDao().insert(PlaylistEntity(name = "Archive Mix"))
        db.playlistSongDao().insert(PlaylistSongEntity(playlistId = playlistId, songId = "download_$id", position = 0))
        val musicRepo = MusicRepositoryImpl(
            localMusicSource = LocalMusicSource(emptyList()),
            downloadedMediaDataSource = mediaDataSource,
            savedProviderTrackDataSource = SavedProviderTrackDataSource(db.savedProviderTrackDao(), emptyList(), Dispatchers.Unconfined),
            favoriteDao = db.favoriteDao(),
            playlistDao = db.playlistDao(),
            playlistSongDao = db.playlistSongDao(),
            historyDao = db.historyDao(),
            curatedSource = CuratedPlaylistDataSource()
        )
        val fallbackSong = musicRepo.getPlaylistSongs(playlistId).first().single()
        assertThat(fallbackSong.uri).isEqualTo(Uri.EMPTY)
        assertThat(fallbackSong.providerAlbumId).isEqualTo("alb_arch_1")
        assertThat(fallbackSong.providerArtistId).isEqualTo("art_arch_1")
        assertThat(fallbackSong.trackNumber).isEqualTo(4)
        assertThat(fallbackSong.discNumber).isEqualTo(2)
        assertThat(fallbackSong.year).isEqualTo(1998)
        assertThat(fallbackSong.genres).containsExactly("Classical", "Orchestral").inOrder()
        assertThat(fallbackSong.language).isEqualTo("en")
    }

    @Test
    fun savedProviderTrackDataSource_backfillsMissingMetadataWithoutOverwritingValidValues() = runTest {
        val sparseId = db.savedProviderTrackDao().insert(
            SavedProviderTrackEntity(
                provider = "163",
                providerTrackId = "trk_77",
                title = "Original Title",
                artist = "Original Artist",
                album = "Existing Album",
                artworkUrl = null,
                durationMs = 0L,
                genres = "[]",
                releaseDate = null,
                extraMetadata = "{}",
                trackNumber = 0,
                discNumber = 0,
                language = null,
                providerAlbumId = null,
                providerArtistId = null
            )
        )
        val dataSource = SavedProviderTrackDataSource(
            savedTrackDao = db.savedProviderTrackDao(),
            providers = emptyList(),
            ioDispatcher = Dispatchers.Unconfined
        )

        val returnedId = dataSource.saveTrack(
            ProviderTrack(
                providerId = "netease",
                providerTrackId = "trk_77",
                title = "Different Title Ignored",
                artist = "Different Artist Ignored",
                album = "New Album Ignored Because Existing",
                artworkUrl = "https://img.example/77.jpg",
                durationMs = 215_000L,
                genres = listOf("C-Pop", "Ballad"),
                releaseDate = "2020-08-01",
                trackNumber = 2,
                discNumber = 1,
                language = "zh",
                providerAlbumId = "ne_alb_77",
                providerArtistId = "ne_art_77"
            )
        )

        assertThat(returnedId).isEqualTo(sparseId)
        val song = dataSource.getSavedTrackById(sparseId)!!
        assertThat(song.providerId).isEqualTo("netease")
        assertThat(song.album).isEqualTo("Existing Album") // valid existing value preserved
        assertThat(song.artworkUri.toString()).isEqualTo("https://img.example/77.jpg")
        assertThat(song.durationMs).isEqualTo(215_000L)
        assertThat(song.trackNumber).isEqualTo(2)
        assertThat(song.discNumber).isEqualTo(1)
        assertThat(song.year).isEqualTo(2020)
        assertThat(song.genres).containsExactly("C-Pop", "Ballad").inOrder()
        assertThat(song.language).isEqualTo("zh")
        assertThat(song.providerAlbumId).isEqualTo("ne_alb_77")
        assertThat(song.providerArtistId).isEqualTo("ne_art_77")
    }

    @Test
    fun musicRepository_matchesLegacyAliasPlaylistRefsToCanonicalLibrarySongs() = runTest {
        val savedId = db.savedProviderTrackDao().insert(
            SavedProviderTrackEntity(
                provider = "internet_archive",
                providerTrackId = "ia_playlist_1",
                title = "Archive Opus",
                artist = "Performers",
                album = "Concerts"
            )
        )
        val playlistId = db.playlistDao().insert(PlaylistEntity(name = "Classics"))
        db.playlistSongDao().insert(PlaylistSongEntity(playlistId = playlistId, songId = "archiveorg:ia_playlist_1", position = 0))

        val musicRepo = MusicRepositoryImpl(
            localMusicSource = LocalMusicSource(emptyList()),
            downloadedMediaDataSource = DownloadedMediaDataSource(db.downloadDao(), Dispatchers.Unconfined),
            savedProviderTrackDataSource = SavedProviderTrackDataSource(db.savedProviderTrackDao(), emptyList(), Dispatchers.Unconfined),
            favoriteDao = db.favoriteDao(),
            playlistDao = db.playlistDao(),
            playlistSongDao = db.playlistSongDao(),
            historyDao = db.historyDao(),
            curatedSource = CuratedPlaylistDataSource()
        )

        val resolved = musicRepo.getPlaylistSongs(playlistId).first()
        assertThat(resolved).hasSize(1)
        assertThat(resolved.single().id).isEqualTo(MediaId("saved_$savedId"))
        assertThat(resolved.single().providerId).isEqualTo("internet_archive")
    }

    @Test
    fun searchAndDiscoverViewModels_preserveIdentityMetadataAndItunesPreviewConstraint() = runTest(testDispatcher) {
        val playbackController = mock<PlaybackController>()
        val downloadRepo = mock<DownloadRepository>()
        whenever(downloadRepo.observeDownloads()).thenReturn(emptyFlow())
        val downloadHelper = SongDownloadHelper(
            observeDownloadsUseCase = com.arclune.domain.usecase.ObserveDownloadsUseCase(downloadRepo),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo)
        )
        val musicRepository = mock<MusicRepository>()
        whenever(musicRepository.getFavoriteSongIds()).thenReturn(emptyFlow())
        whenever(musicRepository.getPlaylists()).thenReturn(emptyFlow())
        val catalogRepository = mock<CatalogRepository>()

        val searchVm = SearchViewModel(
            searchSongsUseCase = SearchSongsUseCase(musicRepository),
            searchDiscoveryUseCase = SearchDiscoveryUseCase(mock()),
            playSongUseCase = PlaySongUseCase(playbackController),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(musicRepository),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepository),
            createPlaylistUseCase = CreatePlaylistUseCase(musicRepository),
            getPlaylistsUseCase = GetPlaylistsUseCase(musicRepository),
            songDownloadHelper = downloadHelper,
            musicRepository = musicRepository,
            catalogRepository = catalogRepository
        )

        val richStreamItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_700",
            title = "Kun Faya Kun",
            artist = "A.R. Rahman",
            album = "Rockstar",
            durationMs = 470_000L,
            extra = mapOf(
                "streamUri" to "https://aac.saavncdn.com/kunfayakun.mp4",
                "album_id" to "js_alb_700",
                "artist_id" to "js_art_700",
                "track_number" to "6",
                "disc_number" to "1",
                "release_date" to "2011-09-30",
                "genres" to "Sufi, Soundtrack",
                "language" to "hindi"
            )
        )

        searchVm.playDiscoveryItem(richStreamItem)
        advanceUntilIdle()

        verify(playbackController).playQueue(argThat {
            val s = single()
            s.id == MediaId("online:jiosaavn:js_700") &&
                s.uri.toString() == "https://aac.saavncdn.com/kunfayakun.mp4" &&
                s.providerId == "jiosaavn" &&
                s.providerAlbumId == "js_alb_700" &&
                s.providerArtistId == "js_art_700" &&
                s.trackNumber == 6 &&
                s.year == 2011 &&
                s.genres == listOf("Sufi", "Soundtrack") &&
                s.language == "hindi"
        }, org.mockito.kotlin.eq(0))

        val itunesPreviewItem = DiscoveryItem(
            provider = "iTunes",
            providerItemId = "it_700",
            title = "Snippet",
            artist = "Apple Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/700.m4a",
            extra = mapOf("album_id" to "it_alb_7", "artist_id" to "it_art_7")
        )
        searchVm.playDiscoveryItem(itunesPreviewItem)
        advanceUntilIdle()

        verify(playbackController).playQueue(argThat {
            val s = single()
            s.id == MediaId("preview:itunes:it_700") &&
                s.source == SongSource.PREVIEW &&
                s.isPreviewOnly &&
                s.providerId == "itunes" &&
                s.providerAlbumId == "it_alb_7" &&
                s.providerArtistId == "it_art_7"
        }, org.mockito.kotlin.eq(0))

        searchVm.downloadDiscoveryItem(richStreamItem)
        advanceUntilIdle()
        verify(downloadRepo).enqueue(richStreamItem)

        // DiscoverViewModel togglePreview + playFull preserve identity & metadata too
        val discoverPlaybackCtrl = mock<PlaybackController>()
        val capRepo = mock<PlaybackCapabilityRepository>()
        whenever(capRepo.getPlaybackCapability(richStreamItem)).thenReturn(
            PlaybackCapability.FullPlayback("https://aac.saavncdn.com/kunfayakun_hq.mp4")
        )
        val discoverVm = DiscoverViewModel(
            searchDiscoveryUseCase = SearchDiscoveryUseCase(mock()),
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(downloadRepo),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capRepo),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo),
            playbackController = discoverPlaybackCtrl,
            savedTrackDataSource = SavedProviderTrackDataSource(db.savedProviderTrackDao(), emptyList(), Dispatchers.Unconfined),
            providers = emptyList()
        )
        discoverVm.togglePreview(itunesPreviewItem)
        advanceUntilIdle()
        verify(discoverPlaybackCtrl).play(argThat {
            id == MediaId("preview:itunes:it_700") &&
                source == SongSource.PREVIEW &&
                providerId == "itunes" &&
                providerTrackId == "it_700" &&
                providerAlbumId == "it_alb_7" &&
                providerArtistId == "it_art_7"
        })

        discoverVm.playFull(richStreamItem)
        advanceUntilIdle()
        verify(discoverPlaybackCtrl).play(argThat {
            id == MediaId("full:jiosaavn:js_700") &&
                source == SongSource.ARCLUNE_DOWNLOAD &&
                uri.toString() == "https://aac.saavncdn.com/kunfayakun_hq.mp4" &&
                providerId == "jiosaavn" &&
                providerAlbumId == "js_alb_700" &&
                providerArtistId == "js_art_700" &&
                genres == listOf("Sufi", "Soundtrack") &&
                language == "hindi"
        })
    }

    @Test
    fun uppercaseAliasesAndCoexistingCanonicalRows_resolveCanonicallyWithoutDeletingLegacyRows() = runTest {
        val legacyDownloadId = db.downloadDao().insert(
            DownloadEntity(
                provider = "archiveorg",
                providerItemId = "legacy_only_1",
                title = "Legacy Archive",
                artist = "Historian",
                status = DownloadStatus.COMPLETED.name,
                isDownloaded = true
            )
        )
        assertThat(db.downloadDao().findByCanonicalProviderItem("ARCHIVEORG", "legacy_only_1")?.id)
            .isEqualTo(legacyDownloadId)
        assertThat(db.downloadDao().findByCanonicalProviderItem("internet_archive", "legacy_only_1")?.id)
            .isEqualTo(legacyDownloadId)

        val coLegacyDlId = db.downloadDao().insert(
            DownloadEntity(
                provider = "archiveorg",
                providerItemId = "coexist_1",
                title = "Legacy Copy",
                artist = "Historian",
                status = DownloadStatus.COMPLETED.name,
                isDownloaded = true
            )
        )
        val coCanonicalDlId = db.downloadDao().insert(
            DownloadEntity(
                provider = "internet_archive",
                providerItemId = "coexist_1",
                title = "Canonical Copy",
                artist = "Historian",
                status = DownloadStatus.COMPLETED.name,
                isDownloaded = true
            )
        )
        assertThat(db.downloadDao().findByCanonicalProviderItem("ARCHIVEORG", "coexist_1")?.id)
            .isEqualTo(coCanonicalDlId)
        assertThat(db.downloadDao().getById(coLegacyDlId)).isNotNull()

        val coLegacySavedId = db.savedProviderTrackDao().insert(
            SavedProviderTrackEntity(
                provider = "163",
                providerTrackId = "ne_coexist_1",
                title = "Legacy NetEase",
                artist = "Artist"
            )
        )
        val coCanonicalSavedId = db.savedProviderTrackDao().insert(
            SavedProviderTrackEntity(
                provider = "netease",
                providerTrackId = "ne_coexist_1",
                title = "Canonical NetEase",
                artist = "Artist"
            )
        )
        assertThat(db.savedProviderTrackDao().findByCanonicalProviderTrack("163", "ne_coexist_1")?.id)
            .isEqualTo(coCanonicalSavedId)
        assertThat(db.savedProviderTrackDao().getById(coLegacySavedId)).isNotNull()
        assertThat(
            com.arclune.domain.provider.ProviderFormatter.canonicalProviderId("APPLE_MUSIC")
        ).isEqualTo("itunes")
    }

    @Test
    fun downloadEnqueue_sparseExistingCompletedRow_backfillsMissingFieldsAndReemits() = runTest {
        val audioFile = File(context.cacheDir, "phase2f3a_sparse_dl.mp3").apply {
            writeBytes(byteArrayOf(5, 6, 7, 8))
        }
        tempFiles += audioFile

        val sparseId = db.downloadDao().insert(
            DownloadEntity(
                provider = "archiveorg",
                providerItemId = "sparse_dl_1",
                title = "Original Title",
                artist = "Original Artist",
                album = "Keep Existing Album",
                durationMs = 0L,
                destinationPath = audioFile.absolutePath,
                localAudioUri = Uri.fromFile(audioFile).toString(),
                isDownloaded = true,
                status = DownloadStatus.COMPLETED.name,
                progress = 100
            )
        )

        val repo = DownloadRepositoryImpl(
            downloadDao = db.downloadDao(),
            authorizedDownloadSource = object : AuthorizedDownloadSource {
                override suspend fun getCapability(item: DiscoveryItem): DownloadCapability =
                    DownloadCapability.Downloadable("https://cdn.example/sparse.mp3", "sparse.mp3", 4L)
            },
            context = context,
            workManager = Mockito.mock(WorkManager::class.java),
            ioDispatcher = Dispatchers.Unconfined
        )

        val enrichedItem = DiscoveryItem(
            provider = "internet_archive",
            providerItemId = "sparse_dl_1",
            title = "Enriched Title Ignored",
            artist = "Enriched Artist Ignored",
            album = "Should Not Overwrite",
            durationMs = 245_000L,
            extra = mapOf(
                "album_id" to "arch_alb_9",
                "artist_id" to "arch_art_9",
                "track_number" to "8",
                "disc_number" to "2",
                "release_date" to "2019-04-20",
                "genres" to "Ambient, Drone",
                "language" to "en"
            )
        )

        val returnedId = repo.enqueue(enrichedItem)
        assertThat(returnedId).isEqualTo(sparseId)

        val mediaDataSource = DownloadedMediaDataSource(db.downloadDao(), Dispatchers.Unconfined)
        val restored = mediaDataSource.observeDownloadedSongs().first().single()
        assertThat(restored.providerId).isEqualTo("internet_archive")
        assertThat(restored.album).isEqualTo("Keep Existing Album")
        assertThat(restored.durationMs).isEqualTo(245_000L)
        assertThat(restored.providerAlbumId).isEqualTo("arch_alb_9")
        assertThat(restored.providerArtistId).isEqualTo("arch_art_9")
        assertThat(restored.trackNumber).isEqualTo(8)
        assertThat(restored.discNumber).isEqualTo(2)
        assertThat(restored.year).isEqualTo(2019)
        assertThat(restored.genres).containsExactly("Ambient", "Drone").inOrder()
        assertThat(restored.language).isEqualTo("en")
    }

    @Test
    fun stageA1_aliasFiltersPlaybackFallbackAndCollectionTargetsResolveCanonically() = runTest {
        val itunesApi = mock<ItunesApiService>()
        whenever(itunesApi.search("test", "music", "song", 25)).thenReturn(ItunesSearchResponse())
        val mockProvider = mock<MusicProvider>()
        whenever(mockProvider.providerId).thenReturn("internet_archive")
        whenever(mockProvider.search("test", 25)).thenReturn(
            Result.Success(
                listOf(
                    ProviderTrack(
                        providerId = "internet_archive",
                        providerTrackId = "arch_hit_1",
                        title = "Archive Hit",
                        artist = "Historian"
                    )
                )
            )
        )

        val composite = CompositeDiscoveryDataSource(
            itunes = ItunesDiscoveryDataSource(itunesApi),
            providers = listOf(mockProvider)
        )
        val byAlias = composite.search("test", 25, providerFilter = "ARCHIVEORG")
        assertThat(byAlias.map { "${it.provider}:${it.providerItemId}" })
            .containsExactly("internet_archive:arch_hit_1")

        val playbackSource = DefaultAuthorizedPlaybackSource(
            demoSource = DemoAuthorizedPlaybackSource(),
            itunesSource = ItunesAuthorizedPlaybackSource(),
            providerSource = ProviderPlaybackSource(emptyList())
        )
        val appleAliasItem = DiscoveryItem(
            provider = "APPLE_MUSIC",
            providerItemId = "it_alias_1",
            title = "Preview Cut",
            artist = "Apple Artist",
            previewUrl = "https://audio-ssl.itunes.apple.com/alias.m4a"
        )
        assertThat(playbackSource.getCapability(appleAliasItem))
            .isEqualTo(PlaybackCapability.PreviewOnly("https://audio-ssl.itunes.apple.com/alias.m4a"))

        val queueSong = Song(
            id = MediaId("online:archiveorg:ia_10"),
            title = "Suite",
            artist = "Performer",
            album = "Hall Recording",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "archiveorg",
            providerTrackId = "ia_10"
        )
        val librarySong = Song(
            id = MediaId("saved_10"),
            title = "Suite",
            artist = "Performer",
            album = "Hall Recording",
            durationMs = 180_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "internet_archive",
            providerTrackId = "ia_10"
        )
        val targets = com.arclune.ui.library.CollectionDetailSupport.resolvePlayerCollectionTargets(
            song = queueSong,
            librarySongs = listOf(librarySong)
        )
        assertThat(targets.albumId).isNotNull()
        assertThat(targets.artistId).isNotNull()
    }
}
