package com.arclune.data.repository

import android.net.Uri
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.domain.catalog.AlbumDetailCapable
import com.arclune.domain.catalog.AlbumSearchCapable
import com.arclune.domain.catalog.ArtistAlbumsCapable
import com.arclune.domain.catalog.ArtistDetailCapable
import com.arclune.domain.catalog.ArtistSearchCapable
import com.arclune.domain.catalog.ArtistTracksCapable
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.RelatedTracksCapable
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.toCatalogTrack
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.repository.CatalogEnrichmentStatus
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.MusicRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
class CatalogRepositoryImplTest {

    // --- Fakes ---

    private class FakeDiscoveryRepository(
        var handler: suspend (query: String, providerFilter: String?) -> Result<List<DiscoveryItem>> = { _, _ ->
            Result.Success(emptyList())
        }
    ) : DiscoveryRepository {
        var callCount = 0
        var lastQuery: String? = null
        var lastFilter: String? = null

        override suspend fun search(query: String): Result<List<DiscoveryItem>> {
            callCount++
            lastQuery = query
            lastFilter = null
            return handler(query, null)
        }

        override suspend fun search(query: String, providerFilter: String?): Result<List<DiscoveryItem>> {
            callCount++
            lastQuery = query
            lastFilter = providerFilter
            return handler(query, providerFilter)
        }
    }

    private fun mockMusicRepository(songsFlow: Flow<List<Song>>): MusicRepository {
        val mock = Mockito.mock(MusicRepository::class.java)
        Mockito.`when`(mock.getSongs()).thenAnswer { songsFlow }
        return mock
    }

    private fun track(
        providerId: String = "audius",
        trackId: String = "t1",
        title: String = "Night Sky",
        artist: String = "Luna",
        album: String = "Horizons",
        durationMs: Long = 200_000L,
        availability: TrackAvailability = TrackAvailability.Streamable(streamResolvable = true)
    ) = CatalogTrack(
        providerId = providerId,
        providerTrackId = trackId,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        availability = availability
    )

    private fun album(
        providerId: String = "audius",
        albumId: String = "alb1",
        title: String = "Horizons",
        artist: String = "Luna",
        tracks: List<CatalogTrack> = emptyList(),
        trackCount: Int = tracks.size
    ) = CatalogAlbum(
        providerId = providerId,
        providerAlbumId = albumId,
        title = title,
        artist = artist,
        trackCount = trackCount,
        tracks = tracks
    )

    private fun artist(
        providerId: String = "audius",
        artistId: String = "art1",
        name: String = "Luna",
        albums: List<CatalogAlbum> = emptyList(),
        topTracks: List<CatalogTrack> = emptyList()
    ) = CatalogArtist(
        providerId = providerId,
        providerArtistId = artistId,
        name = name,
        albums = albums,
        topTracks = topTracks
    )

    private fun repo(
        discoveryRepository: DiscoveryRepository = FakeDiscoveryRepository(),
        songsFlow: Flow<List<Song>> = MutableStateFlow(emptyList()),
        albumSearchProviders: Set<AlbumSearchCapable> = emptySet(),
        albumDetailProviders: Set<AlbumDetailCapable> = emptySet(),
        artistSearchProviders: Set<ArtistSearchCapable> = emptySet(),
        artistDetailProviders: Set<ArtistDetailCapable> = emptySet(),
        artistAlbumsProviders: Set<ArtistAlbumsCapable> = emptySet(),
        artistTracksProviders: Set<ArtistTracksCapable> = emptySet(),
        relatedTracksProviders: Set<RelatedTracksCapable> = emptySet(),
        dispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(),
        providerTimeoutMs: Long = 2_000L,
        librarySnapshotTimeoutMs: Long = 250L,
        detailCacheTtlMs: Long = 60_000L,
        searchCacheTtlMs: Long = 60_000L,
        maxDetailCacheEntries: Int = 16,
        maxSearchCacheEntries: Int = 16,
        clockMs: () -> Long = { 1_000L }
    ) = CatalogRepositoryImpl(
        discoveryRepository = discoveryRepository,
        musicRepository = mockMusicRepository(songsFlow),
        albumSearchProviders = albumSearchProviders,
        albumDetailProviders = albumDetailProviders,
        artistSearchProviders = artistSearchProviders,
        artistDetailProviders = artistDetailProviders,
        artistAlbumsProviders = artistAlbumsProviders,
        artistTracksProviders = artistTracksProviders,
        relatedTracksProviders = relatedTracksProviders,
        ioDispatcher = dispatcher,
        defaultDispatcher = dispatcher,
        providerTimeoutMs = providerTimeoutMs,
        librarySnapshotTimeoutMs = librarySnapshotTimeoutMs,
        detailCacheTtlMs = detailCacheTtlMs,
        searchCacheTtlMs = searchCacheTtlMs,
        maxDetailCacheEntries = maxDetailCacheEntries,
        maxSearchCacheEntries = maxSearchCacheEntries,
        clockMs = clockMs
    )

    // =========================================================================
    // 1. Orchestration, Registry & Ordering
    // =========================================================================

    @Test
    fun searchAlbums_multiProvider_partialFailurePreservesSuccessesAndReportsFailure() = runTest {
        val itunes = object : AlbumSearchCapable {
            override val providerId = "iTunes"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(album("itunes", "it-1", "Shared Title", "Artist A")))
        }
        val failingJamendo = object : AlbumSearchCapable {
            override val providerId = "jamendo"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Error("jamendo", "503 Service Unavailable")
        }
        val unsupportedArchive = object : AlbumSearchCapable {
            override val providerId = "internet_archive"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Unsupported("internet_archive", "searchAlbums")
        }

        val repository = repo(albumSearchProviders = setOf(itunes, failingJamendo, unsupportedArchive))
        val batch = repository.searchAlbums("shared")

        assertThat(batch.items).hasSize(1)
        assertThat(batch.items.first().providerId).isEqualTo("itunes")
        assertThat(batch.succeededProviders).containsExactly("itunes")
        assertThat(batch.failedProviders).containsKey("jamendo")
        assertThat(batch.unsupportedProviders).containsExactly("internet_archive")
        assertThat(batch.isPartialFailure).isTrue()
        assertThat(batch.isAllFailed).isFalse()
    }

    @Test
    fun searchAlbums_allProvidersFail_reportsIsAllFailed() = runTest {
        val p1 = object : AlbumSearchCapable {
            override val providerId = "audius"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Error("audius", "network down")
        }
        val p2 = object : AlbumSearchCapable {
            override val providerId = "jamendo"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                throw IOException("socket closed")
            }
        }

        val batch = repo(albumSearchProviders = setOf(p1, p2)).searchAlbums("test")

        assertThat(batch.items).isEmpty()
        assertThat(batch.succeededProviders).isEmpty()
        assertThat(batch.failedProviders.keys).containsExactly("audius", "jamendo")
        assertThat(batch.isAllFailed).isTrue()
        assertThat(batch.isPartialFailure).isFalse()
    }

    @Test
    fun searchAlbums_providerTimeout_turnsIntoFailureWithoutBlockingOtherProviders() = runTest {
        val slowProvider = object : AlbumSearchCapable {
            override val providerId = "audius"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                delay(500L)
                return CatalogResult.Success(listOf(album("audius", "slow-1", "Slow")))
            }
        }
        val fastProvider = object : AlbumSearchCapable {
            override val providerId = "jamendo"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(album("jamendo", "fast-1", "Fast")))
        }

        val batch = repo(
            albumSearchProviders = setOf(slowProvider, fastProvider),
            providerTimeoutMs = 50L
        ).searchAlbums("speed")

        assertThat(batch.items.map { it.providerAlbumId }).containsExactly("fast-1")
        assertThat(batch.succeededProviders).containsExactly("jamendo")
        assertThat(batch.failedProviders["audius"]?.message).contains("timed out")
        assertThat(batch.isPartialFailure).isTrue()
    }

    @Test
    fun searchAlbums_ordersProvidersByMetadataPriorityAndDeduplicatesNormalizedProviderIds() = runTest {
        var secondItunesCalled = false
        val itunesLower = object : AlbumSearchCapable {
            override val providerId = "itunes"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(album("itunes", "i1", "Itunes Album")))
        }
        val itunesMixedCase = object : AlbumSearchCapable {
            override val providerId = "iTunes"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                secondItunesCalled = true
                return CatalogResult.Success(emptyList())
            }
        }
        val jiosaavn = object : AlbumSearchCapable {
            override val providerId = "jiosaavn"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(album("jiosaavn", "j1", "Jio Album")))
        }
        val archive = object : AlbumSearchCapable {
            override val providerId = "archive"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(album("internet_archive", "a1", "Archive Album")))
        }

        // Order expected from SearchDeduplicator.metadataPriority: itunes (1) -> jiosaavn (2) -> internet_archive (6)
        val batch = repo(
            albumSearchProviders = setOf(archive, jiosaavn, itunesLower, itunesMixedCase)
        ).searchAlbums("priority")

        assertThat(batch.items.map { it.providerId }).containsExactly("itunes", "jiosaavn", "internet_archive").inOrder()
        assertThat(secondItunesCalled).isFalse()
    }

    // =========================================================================
    // 2. Search Behavior (Albums, Artists, Tracks)
    // =========================================================================

    @Test
    fun search_blankQuery_returnsEmptyWithoutCallingProviders() = runTest {
        val discovery = FakeDiscoveryRepository()
        var albumCalled = false
        var artistCalled = false
        val repository = repo(
            discoveryRepository = discovery,
            albumSearchProviders = setOf(object : AlbumSearchCapable {
                override val providerId = "audius"
                override suspend fun searchAlbums(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                    albumCalled = true
                    return CatalogResult.Success(emptyList())
                }
            }),
            artistSearchProviders = setOf(object : ArtistSearchCapable {
                override val providerId = "audius"
                override suspend fun searchArtists(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogArtist>> {
                    artistCalled = true
                    return CatalogResult.Success(emptyList())
                }
            })
        )

        assertThat(repository.searchTracks("   ").items).isEmpty()
        assertThat(repository.searchAlbums("   ").items).isEmpty()
        assertThat(repository.searchArtists("").items).isEmpty()
        assertThat(discovery.callCount).isEqualTo(0)
        assertThat(albumCalled).isFalse()
        assertThat(artistCalled).isFalse()
    }

    @Test
    fun searchAlbums_collapsesDuplicateIdsWithinProvider_andDeduplicatesAcrossProviders() = runTest {
        val audius = object : AlbumSearchCapable {
            override val providerId = "audius"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) = CatalogResult.Success(
                listOf(
                    album("audius", "dup-id", "Echoes", "Band"),
                    album("audius", "dup-id", "Echoes", "Band")
                )
            )
        }
        val jamendo = object : AlbumSearchCapable {
            override val providerId = "jamendo"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) = CatalogResult.Success(
                listOf(album("jamendo", "jam-9", "Echoes", "Band"))
            )
        }

        val batch = repo(albumSearchProviders = setOf(audius, jamendo)).searchAlbums("echoes", limitPerProvider = 2)

        assertThat(batch.items).hasSize(1)
        assertThat(batch.items.map { "${it.providerId}:${it.providerAlbumId}" })
            .containsExactly("audius:dup-id")
        val audiusPage = batch.providerPages.first { it.providerId == "audius" }
        assertThat(audiusPage.returnedCount).isEqualTo(1)
        assertThat(audiusPage.hasMore).isTrue() // raw returned count == limitPerProvider (2)
    }

    @Test
    fun searchArtists_withProviderFilter_queriesOnlyMatchingProvider_andUnsupportedFilterReportsUnsupported() = runTest {
        var otherCalled = false
        val musopen = object : ArtistSearchCapable {
            override val providerId = "musopen"
            override suspend fun searchArtists(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(artist("musopen", "m1", "Chopin")))
        }
        val audius = object : ArtistSearchCapable {
            override val providerId = "audius"
            override suspend fun searchArtists(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogArtist>> {
                otherCalled = true
                return CatalogResult.Success(emptyList())
            }
        }

        val repository = repo(artistSearchProviders = setOf(musopen, audius))
        val filtered = repository.searchArtists("Chopin", providerFilter = "musopen")

        assertThat(filtered.items.map { it.name }).containsExactly("Chopin")
        assertThat(otherCalled).isFalse()

        val unknownFilter = repository.searchArtists("Chopin", providerFilter = "jiosaavn")
        assertThat(unknownFilter.items).isEmpty()
        assertThat(unknownFilter.unsupportedProviders).containsExactly("jiosaavn")
        assertThat(unknownFilter.providerPages.single().unsupported).isTrue()
    }

    @Test
    fun searchTracks_delegatesToDiscovery_mapsAvailability_reconciles_andMarksPaginationUnsupportedForOffset() = runTest {
        val audiusLockedItem = DiscoveryItem(
            provider = "audius",
            providerItemId = "au-300",
            title = "Sunrise Locked",
            artist = "Sol",
            extra = mapOf("isStreamable" to "false")
        )
        val discovery = FakeDiscoveryRepository { _, _ ->
            Result.Success(
                listOf(
                    DiscoveryItem(
                        provider = "iTunes",
                        providerItemId = "it-100",
                        title = "Sunrise",
                        artist = "Sol",
                        album = "Dawn",
                        durationMs = 180_000L,
                        previewUrl = "https://example.com/preview.m4a",
                        extra = mapOf("album_id" to "al-10", "artist_id" to "ar-20")
                    ),
                    DiscoveryItem(
                        provider = "jamendo",
                        providerItemId = "jm-200",
                        title = "Sunrise Ambient",
                        artist = "Sol",
                        durationMs = 240_000L,
                        extra = mapOf(
                            "streamUrl" to "https://cdn.example.com/jm-200.mp3",
                            "audioDownloadAllowed" to "true"
                        )
                    ),
                    audiusLockedItem
                )
            )
        }
        val localSongs = MutableStateFlow(
            listOf(
                Song(
                    id = MediaId("download_jamendo:jm-200"),
                    title = "Sunrise Ambient",
                    artist = "Sol",
                    album = "",
                    durationMs = 240_000L,
                    source = SongSource.ARCLUNE_DOWNLOAD,
                    uri = Uri.parse("file:///music/jm-200.mp3"),
                    providerId = "jamendo",
                    providerTrackId = "jm-200"
                )
            )
        )

        val repository = repo(discoveryRepository = discovery, songsFlow = localSongs)
        val firstPage = repository.searchTracks("Sunrise")

        assertThat(firstPage.paginationSupported).isFalse()
        // Confirmed-unplayable audius track (isStreamable=false, no previewUrl) is filtered out by SearchPlayabilityFilter.
        assertThat(firstPage.succeededProviders).containsExactly("itunes", "jamendo")
        assertThat(firstPage.items.map { it.providerTrackId }).containsExactly("it-100", "jm-200")

        val itunesTrack = firstPage.items.first { it.providerTrackId == "it-100" }
        assertThat(itunesTrack.providerId).isEqualTo("itunes")
        assertThat(itunesTrack.availability).isEqualTo(TrackAvailability.PreviewAvailable("https://example.com/preview.m4a"))
        assertThat(itunesTrack.downloadSupported).isFalse()

        val jamendoTrack = firstPage.items.first { it.providerTrackId == "jm-200" }
        assertThat(jamendoTrack.availability).isEqualTo(TrackAvailability.Downloaded("file:///music/jm-200.mp3"))
        assertThat(jamendoTrack.matchedLocalSongId).isEqualTo(MediaId("download_jamendo:jm-200"))

        val audiusLocked = audiusLockedItem.toCatalogTrack()
        assertThat(audiusLocked.availability).isEqualTo(TrackAvailability.MetadataOnly)
        assertThat(audiusLocked.toPlayableSongOrNull()).isNull()

        // offset > 0 skips DiscoveryRepository completely
        val callsBeforeOffset = discovery.callCount
        val secondPage = repository.searchTracks("Sunrise", offset = 25, providerFilter = "iTunes")
        assertThat(secondPage.items).isEmpty()
        assertThat(secondPage.paginationSupported).isFalse()
        assertThat(secondPage.unsupportedProviders).containsExactly("itunes")
        assertThat(discovery.callCount).isEqualTo(callsBeforeOffset)
    }

    @Test
    fun searchTracks_discoveryError_returnsFailedProviderBatch() = runTest {
        val discovery = FakeDiscoveryRepository { _, _ ->
            Result.Error(IOException("timeout"), "Discovery failed")
        }
        val batch = repo(discoveryRepository = discovery).searchTracks("test", providerFilter = "audius")

        assertThat(batch.items).isEmpty()
        assertThat(batch.isAllFailed).isTrue()
        assertThat(batch.failedProviders["audius"]?.message).isEqualTo("Discovery failed")
        assertThat(batch.paginationSupported).isFalse()
    }

    // =========================================================================
    // 3. Album & Artist Detail Resolution
    // =========================================================================

    @Test
    fun getAlbum_preservesNotFound_andPreservesIncompleteTracklistsHonestly() = runTest {
        val provider = object : AlbumDetailCapable {
            override val providerId = "jamendo"
            override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> = when (providerAlbumId) {
                "missing" -> CatalogResult.NotFound("jamendo", "missing")
                "partial" -> CatalogResult.Success(
                    album(
                        providerId = "jamendo",
                        albumId = "partial",
                        title = "Incomplete",
                        tracks = listOf(track("jamendo", "t1", "Only One")),
                        trackCount = 5
                    )
                )
                else -> CatalogResult.Error("jamendo", "unexpected")
            }
        }

        val repository = repo(albumDetailProviders = setOf(provider))
        assertThat(repository.getAlbum("jamendo", "missing"))
            .isEqualTo(CatalogResult.NotFound("jamendo", "missing"))

        val partialResult = repository.getAlbum("jamendo", "partial") as CatalogResult.Success
        assertThat(partialResult.data.trackCount).isEqualTo(5)
        assertThat(partialResult.data.tracks).hasSize(1)
    }

    @Test
    fun getArtist_enrichesConcurrently_preservesPartialFailureStatus_andAvoidsRedundantItunesAlbums() = runTest {
        val itunesAlbumsCalls = AtomicInteger(0)
        val itunesDetail = object : ArtistDetailCapable {
            override val providerId = "iTunes"
            override suspend fun getArtist(providerArtistId: String) = CatalogResult.Success(
                artist(
                    providerId = "itunes",
                    artistId = providerArtistId,
                    name = "Itunes Artist",
                    albums = emptyList(),
                    topTracks = listOf(track("itunes", "t-top", "Top"))
                )
            )
        }
        val itunesAlbums = object : ArtistAlbumsCapable {
            override val providerId = "itunes"
            override suspend fun getArtistAlbums(providerArtistId: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                itunesAlbumsCalls.incrementAndGet()
                return CatalogResult.Success(emptyList())
            }
        }

        val audiusDetail = object : ArtistDetailCapable {
            override val providerId = "audius"
            override suspend fun getArtist(providerArtistId: String) = CatalogResult.Success(
                artist(providerId = "audius", artistId = providerArtistId, name = "Audius Artist")
            )
        }
        val audiusAlbums = object : ArtistAlbumsCapable {
            override val providerId = "audius"
            override suspend fun getArtistAlbums(providerArtistId: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(album("audius", "a-1", "LP 1", "Audius Artist")))
        }
        val audiusFailingTracks = object : ArtistTracksCapable {
            override val providerId = "audius"
            override suspend fun getArtistTracks(providerArtistId: String, limit: Int, offset: Int) =
                CatalogResult.Error("audius", "tracks endpoint 500")
        }

        val repository = repo(
            artistDetailProviders = setOf(itunesDetail, audiusDetail),
            artistAlbumsProviders = setOf(itunesAlbums, audiusAlbums),
            artistTracksProviders = setOf(audiusFailingTracks)
        )

        val itunesRes = repository.getArtist("iTunes", "123") as CatalogResult.Success
        assertThat(itunesAlbumsCalls.get()).isEqualTo(0)
        assertThat(itunesRes.data.albumsStatus).isEqualTo(CatalogEnrichmentStatus.Loaded(isEmpty = true))
        assertThat(itunesRes.data.tracksStatus).isEqualTo(CatalogEnrichmentStatus.Loaded(isEmpty = false))

        val audiusRes = repository.getArtist("audius", "999") as CatalogResult.Success
        assertThat(audiusRes.data.artist.albums.map { it.title }).containsExactly("LP 1")
        assertThat(audiusRes.data.albumsStatus).isEqualTo(CatalogEnrichmentStatus.Loaded(isEmpty = false))
        assertThat(audiusRes.data.tracksStatus).isInstanceOf(CatalogEnrichmentStatus.Failed::class.java)
    }

    @Test
    fun unsupportedCapabilities_returnCatalogResultUnsupported() = runTest {
        val repository = repo()
        assertThat(repository.getAlbum("jiosaavn", "a1")).isInstanceOf(CatalogResult.Unsupported::class.java)
        assertThat(repository.getArtist("jiosaavn", "ar1")).isInstanceOf(CatalogResult.Unsupported::class.java)
        assertThat(repository.getArtistAlbums("jiosaavn", "ar1")).isInstanceOf(CatalogResult.Unsupported::class.java)
        assertThat(repository.getArtistTracks("jiosaavn", "ar1")).isInstanceOf(CatalogResult.Unsupported::class.java)
        assertThat(repository.getRelatedTracks("jiosaavn", "t1")).isInstanceOf(CatalogResult.Unsupported::class.java)
    }

    // =========================================================================
    // 4. Local/Remote Reconciliation
    // =========================================================================

    @Test
    fun reconciliation_distinguishesDownloaded_SavedPlaceholder_ConservativeDeviceMatch_AndMismatches() = runTest {
        val songs = MutableStateFlow(
            listOf(
                // 1. Saved provider placeholder (uri == Uri.EMPTY): must NOT claim Downloaded or LocalDevice
                Song(
                    id = MediaId("saved_jamendo_s1"),
                    title = "Placeholder Track",
                    artist = "Artist One",
                    album = "Album One",
                    durationMs = 200_000L,
                    source = SongSource.ARCLUNE_DOWNLOAD,
                    uri = Uri.EMPTY,
                    providerId = "jamendo",
                    providerTrackId = "s1"
                ),
                // 2. Clean single MediaStore device match
                Song(
                    id = MediaId("media_10"),
                    title = "Ocean Breeze (Remastered)",
                    artist = "Maya feat. Leo",
                    album = "Coastal",
                    durationMs = 211_500L,
                    source = SongSource.DEVICE,
                    uri = Uri.parse("content://media/external/audio/media/10")
                ),
                // 3. Ambiguous MediaStore device pair -> both share normalized title + artist
                Song(
                    id = MediaId("media_20"),
                    title = "Duplicate Song",
                    artist = "Twin",
                    album = "Twin Album",
                    durationMs = 190_000L,
                    source = SongSource.DEVICE,
                    uri = Uri.parse("content://media/external/audio/media/20")
                ),
                Song(
                    id = MediaId("media_21"),
                    title = "Duplicate Song",
                    artist = "Twin",
                    album = "Twin Album",
                    durationMs = 190_500L,
                    source = SongSource.DEVICE,
                    uri = Uri.parse("content://media/external/audio/media/21")
                ),
                // 4. Duration mismatch (> 3000ms)
                Song(
                    id = MediaId("media_30"),
                    title = "Long Cut",
                    artist = "Time",
                    album = "Clock",
                    durationMs = 260_000L,
                    source = SongSource.DEVICE,
                    uri = Uri.parse("content://media/external/audio/media/30")
                ),
                // 5. Album mismatch
                Song(
                    id = MediaId("media_40"),
                    title = "Album Drift",
                    artist = "Drift",
                    album = "Different Album",
                    durationMs = 180_000L,
                    source = SongSource.DEVICE,
                    uri = Uri.parse("content://media/external/audio/media/40")
                )
            )
        )

        val albumProvider = object : AlbumDetailCapable {
            override val providerId = "jamendo"
            override suspend fun getAlbum(providerAlbumId: String) = CatalogResult.Success(
                album(
                    providerId = "jamendo",
                    albumId = providerAlbumId,
                    title = "Reconciliation Test",
                    tracks = listOf(
                        track("jamendo", "s1", "Placeholder Track", "Artist One", "Album One", 200_000L),
                        track("jamendo", "s2", "Ocean Breeze", "Maya", "Coastal", 210_000L),
                        track("jamendo", "s3", "Duplicate Song", "Twin", "Twin Album", 190_000L),
                        track("jamendo", "s4", "Long Cut", "Time", "Clock", 200_000L),
                        track("jamendo", "s5", "Album Drift", "Drift", "Original Album", 180_000L)
                    )
                )
            )
        }

        val res = repo(songsFlow = songs, albumDetailProviders = setOf(albumProvider))
            .getAlbum("jamendo", "rec-alb") as CatalogResult.Success
        val byId = res.data.tracks.associateBy { it.providerTrackId }

        // Placeholder preserves remote availability and attaches matchedLocalSongId
        assertThat(byId.getValue("s1").availability).isEqualTo(TrackAvailability.Streamable(streamResolvable = true))
        assertThat(byId.getValue("s1").matchedLocalSongId).isEqualTo(MediaId("saved_jamendo_s1"))

        // Conservative device fallback matches within 3s tolerance and normalizes title/feat
        assertThat(byId.getValue("s2").availability)
            .isEqualTo(TrackAvailability.LocalDevice("content://media/external/audio/media/10"))
        assertThat(byId.getValue("s2").matchedLocalSongId).isEqualTo(MediaId("media_10"))

        // Ambiguous, duration-mismatched, and album-mismatched tracks remain remote
        assertThat(byId.getValue("s3").matchedLocalSongId).isNull()
        assertThat(byId.getValue("s4").matchedLocalSongId).isNull()
        assertThat(byId.getValue("s5").matchedLocalSongId).isNull()
    }

    @Test
    fun reconciliation_slowLibrarySnapshotFlow_fallsBackBoundedlyWithoutHanging() = runTest {
        val hangingSongsFlow = flow<List<Song>> {
            delay(5_000L)
            emit(emptyList())
        }
        val albumProvider = object : AlbumDetailCapable {
            override val providerId = "audius"
            override suspend fun getAlbum(providerAlbumId: String) = CatalogResult.Success(
                album("audius", providerAlbumId, "Bounded", tracks = listOf(track("audius", "t1")))
            )
        }

        val res = repo(
            songsFlow = hangingSongsFlow,
            albumDetailProviders = setOf(albumProvider),
            librarySnapshotTimeoutMs = 40L
        ).getAlbum("audius", "a1") as CatalogResult.Success

        assertThat(res.data.tracks).hasSize(1)
        assertThat(res.data.tracks.single().availability).isEqualTo(TrackAvailability.Streamable(true))
    }

    // =========================================================================
    // 5. Caching, Refresh-on-Hit Reconciliation & In-Flight Cancellation
    // =========================================================================

    @Test
    fun cache_hitAvoidsUpstream_ttlExpires_lruEvicts_andLocalStateRefreshesOnHit() = runTest {
        var nowMs = 1_000L
        val calls = mutableMapOf<String, Int>()
        val songsFlow = MutableStateFlow<List<Song>>(emptyList())

        val detailProvider = object : AlbumDetailCapable {
            override val providerId = "audius"
            override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> {
                calls[providerAlbumId] = (calls[providerAlbumId] ?: 0) + 1
                if (providerAlbumId == "err") return CatalogResult.Error("audius", "boom")
                return CatalogResult.Success(
                    album("audius", providerAlbumId, "Title-$providerAlbumId", tracks = listOf(track("audius", "tr-$providerAlbumId")))
                )
            }
        }

        val repository = repo(
            songsFlow = songsFlow,
            albumDetailProviders = setOf(detailProvider),
            detailCacheTtlMs = 5_000L,
            maxDetailCacheEntries = 2,
            clockMs = { nowMs }
        )

        // 1. Fetch a1, then update local library: second hit must refresh local reconciliation WITHOUT calling upstream
        val firstA1 = repository.getAlbum("audius", "a1") as CatalogResult.Success
        assertThat(firstA1.data.tracks.single().availability).isEqualTo(TrackAvailability.Streamable(true))
        assertThat(calls["a1"]).isEqualTo(1)

        songsFlow.value = listOf(
            Song(
                id = MediaId("download_audius:tr-a1"),
                title = "Night Sky",
                artist = "Luna",
                album = "Horizons",
                durationMs = 200_000L,
                source = SongSource.ARCLUNE_DOWNLOAD,
                uri = Uri.parse("file:///dl/tr-a1.mp3"),
                providerId = "audius",
                providerTrackId = "tr-a1"
            )
        )
        val cachedA1 = repository.getAlbum("audius", "a1") as CatalogResult.Success
        assertThat(calls["a1"]).isEqualTo(1)
        assertThat(cachedA1.data.tracks.single().availability)
            .isEqualTo(TrackAvailability.Downloaded("file:///dl/tr-a1.mp3"))

        // 2. Fill LRU capacity (max = 2): inserting a2 and a3 evicts a1? Access order on a1 above kept it fresh, so a1+a2 -> inserting a3 evicts a2! Wait: let's insert a2, then a3 (evicts a1 because a1 is older than a2)
        repository.getAlbum("audius", "a2")
        repository.getAlbum("audius", "a3")
        repository.getAlbum("audius", "a1")
        assertThat(calls["a1"]).isEqualTo(2)

        // 3. TTL expiry after +5000ms forces refetch of a1
        nowMs += 5_001L
        repository.getAlbum("audius", "a1")
        assertThat(calls["a1"]).isEqualTo(3)

        // 4. Failed calls are never cached
        assertThat(repository.getAlbum("audius", "err")).isInstanceOf(CatalogResult.Error::class.java)
        assertThat(repository.getAlbum("audius", "err")).isInstanceOf(CatalogResult.Error::class.java)
        assertThat(calls["err"]).isEqualTo(2)
    }

    @Test
    fun getArtist_doesNotCacheWhenEnrichmentFails_andSearchDoesNotCachePartialFailure() = runTest {
        var failTracks = true
        val artistCalls = AtomicInteger(0)
        val searchFailNext = AtomicInteger(1)
        val searchCalls = AtomicInteger(0)

        val artistDetail = object : ArtistDetailCapable {
            override val providerId = "audius"
            override suspend fun getArtist(providerArtistId: String): CatalogResult<CatalogArtist> {
                artistCalls.incrementAndGet()
                return CatalogResult.Success(artist("audius", providerArtistId, "Name"))
            }
        }
        val artistTracks = object : ArtistTracksCapable {
            override val providerId = "audius"
            override suspend fun getArtistTracks(providerArtistId: String, limit: Int, offset: Int) =
                if (failTracks) CatalogResult.Error("audius", "temporary fail")
                else CatalogResult.Success(listOf(track("audius", "t1")))
        }
        val albumSearch = object : AlbumSearchCapable {
            override val providerId = "audius"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                searchCalls.incrementAndGet()
                return if (searchFailNext.getAndDecrement() > 0) CatalogResult.Error("audius", "fail")
                else CatalogResult.Success(listOf(album("audius", "al1", "Hit")))
            }
        }

        val repository = repo(
            artistDetailProviders = setOf(artistDetail),
            artistTracksProviders = setOf(artistTracks),
            albumSearchProviders = setOf(albumSearch)
        )

        val firstArtist = repository.getArtist("audius", "ar1") as CatalogResult.Success
        assertThat(firstArtist.data.tracksStatus).isInstanceOf(CatalogEnrichmentStatus.Failed::class.java)

        failTracks = false
        val secondArtist = repository.getArtist("audius", "ar1") as CatalogResult.Success
        assertThat(secondArtist.data.tracksStatus).isEqualTo(CatalogEnrichmentStatus.Loaded(isEmpty = false))
        assertThat(artistCalls.get()).isEqualTo(2)

        repository.searchAlbums("hit")
        val retried = repository.searchAlbums("hit")
        assertThat(retried.items).hasSize(1)
        assertThat(searchCalls.get()).isEqualTo(2)
    }

    @Test
    fun getAlbum_deduplicatesInFlightCalls_andCancellingFirstWaiterLeavesSecondWaiterAlive() = runTest {
        val gate = CompletableDeferred<Unit>()
        val upstreamCalls = AtomicInteger(0)

        val provider = object : AlbumDetailCapable {
            override val providerId = "audius"
            override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> {
                upstreamCalls.incrementAndGet()
                gate.await()
                return CatalogResult.Success(album("audius", providerAlbumId, "Shared Flight"))
            }
        }

        val repository = repo(albumDetailProviders = setOf(provider), dispatcher = Dispatchers.Default)

        val waiterA = async { repository.getAlbum("audius", "flight-1") }
        // Let waiterA register its in-flight job before waiterB joins
        while (upstreamCalls.get() == 0) {
            delay(5L)
        }
        val waiterB = async { repository.getAlbum("audius", "flight-1") }
        delay(10L)

        waiterA.cancel()
        gate.complete(Unit)

        val resultB = waiterB.await() as CatalogResult.Success
        assertThat(resultB.data.title).isEqualTo("Shared Flight")
        assertThat(upstreamCalls.get()).isEqualTo(1)
    }

    @Test
    fun getAlbum_callerCancellationPropagatesAsCancellationException() = runTest {
        val started = CompletableDeferred<Unit>()
        val provider = object : AlbumDetailCapable {
            override val providerId = "audius"
            override suspend fun getAlbum(providerAlbumId: String): CatalogResult<CatalogAlbum> {
                started.complete(Unit)
                delay(5_000L)
                return CatalogResult.Success(album("audius", providerAlbumId, "Never"))
            }
        }

        val repository = repo(albumDetailProviders = setOf(provider), providerTimeoutMs = 10_000L)
        val job = async { repository.getAlbum("audius", "cancel-1") }
        started.await()
        job.cancel()

        val threwCancellation = try {
            job.await()
            false
        } catch (_: CancellationException) {
            true
        }
        assertThat(threwCancellation).isTrue()
    }

    @Test
    fun unconfiguredProvider_reportsUnsupported_cachesHealthySearch_andDoesNotTriggerPartialFailure() = runTest {
        val unconfiguredProvider = object : AlbumSearchCapable, AlbumDetailCapable,
            ArtistSearchCapable, ArtistDetailCapable, ArtistAlbumsCapable, ArtistTracksCapable,
            com.arclune.domain.catalog.ConfigurableCatalogProvider {
            override val providerId = "openverse"
            override fun isProviderConfigured() = false
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "searchAlbums")
            override suspend fun getAlbum(providerAlbumId: String) = CatalogResult.Unsupported(providerId, "getAlbum")
            override suspend fun searchArtists(query: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "searchArtists")
            override suspend fun getArtist(providerArtistId: String) = CatalogResult.Unsupported(providerId, "getArtist")
            override suspend fun getArtistAlbums(providerArtistId: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "getArtistAlbums")
            override suspend fun getArtistTracks(providerArtistId: String, limit: Int, offset: Int) = CatalogResult.Unsupported(providerId, "getArtistTracks")
        }
        val albumCalls = AtomicInteger(0)
        val artistCalls = AtomicInteger(0)

        val healthyAlbumProvider = object : AlbumSearchCapable {
            override val providerId = "itunes"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                albumCalls.incrementAndGet()
                return CatalogResult.Success(listOf(album("itunes", "it-1", "Healthy Album")))
            }
        }
        val healthyArtistProvider = object : ArtistSearchCapable {
            override val providerId = "audius"
            override suspend fun searchArtists(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogArtist>> {
                artistCalls.incrementAndGet()
                return CatalogResult.Success(listOf(artist("audius", "ar-1", "Healthy Artist")))
            }
        }

        val repository = repo(
            albumSearchProviders = setOf(unconfiguredProvider, healthyAlbumProvider),
            albumDetailProviders = setOf(unconfiguredProvider),
            artistSearchProviders = setOf(unconfiguredProvider, healthyArtistProvider),
            artistDetailProviders = setOf(unconfiguredProvider),
            artistAlbumsProviders = setOf(unconfiguredProvider),
            artistTracksProviders = setOf(unconfiguredProvider)
        )

        assertThat(repository.supportsAlbumDetail("openverse")).isFalse()
        assertThat(repository.supportsArtistDetail("openverse")).isFalse()
        assertThat(repository.supportsArtistAlbums("openverse")).isFalse()
        assertThat(repository.supportsArtistTracks("openverse")).isFalse()

        val albumBatch1 = repository.searchAlbums("ambient")
        val albumBatch2 = repository.searchAlbums("ambient")
        assertThat(albumBatch1.failedProviders).isEmpty()
        assertThat(albumBatch1.isPartialFailure).isFalse()
        assertThat(albumBatch1.unsupportedProviders).containsExactly("openverse")
        assertThat(albumBatch1.items.map { it.providerAlbumId }).containsExactly("it-1")
        assertThat(albumBatch2.items.map { it.providerAlbumId }).containsExactly("it-1")
        // Clean cache hit because unconfigured Openverse reported Unsupported, not Error
        assertThat(albumCalls.get()).isEqualTo(1)

        val artistBatch1 = repository.searchArtists("ambient")
        val artistBatch2 = repository.searchArtists("ambient")
        assertThat(artistBatch1.failedProviders).isEmpty()
        assertThat(artistBatch1.isPartialFailure).isFalse()
        assertThat(artistBatch1.unsupportedProviders).containsExactly("openverse")
        assertThat(artistBatch1.items.map { it.providerArtistId }).containsExactly("ar-1")
        assertThat(artistBatch2.items.map { it.providerArtistId }).containsExactly("ar-1")
        assertThat(artistCalls.get()).isEqualTo(1)
    }

    @Test
    fun excludedProviders_skipsInternetArchiveForFilteredCalls_whilePreservingUnfilteredSearch() = runTest {
        var archiveAlbumCalls = 0
        val archiveAlbums = object : AlbumSearchCapable {
            override val providerId = "internet_archive"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int): CatalogResult<List<CatalogAlbum>> {
                archiveAlbumCalls++
                return CatalogResult.Success(listOf(album("internet_archive", "ia-1", "Radio Broadcast")))
            }
        }
        val itunesAlbums = object : AlbumSearchCapable {
            override val providerId = "itunes"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) =
                CatalogResult.Success(listOf(album("itunes", "it-1", "Music Album")))
        }
        val archiveTracksDiscovery = DiscoveryItem(
            provider = "internet_archive",
            providerItemId = "ia-tr-1",
            title = "Spoken Lecture",
            artist = "Speaker",
            album = "Archive Talk",
            artworkUrl = null,
            durationMs = 120_000L
        )
        val audiusTrackDiscovery = DiscoveryItem(
            provider = "audius",
            providerItemId = "au-tr-1",
            title = "Synth Track",
            artist = "Artist",
            album = "Synth Album",
            artworkUrl = null,
            durationMs = 180_000L
        )
        val discoveryRepo = FakeDiscoveryRepository { _, _ ->
            Result.Success(listOf(archiveTracksDiscovery, audiusTrackDiscovery))
        }

        val repository = repo(
            discoveryRepository = discoveryRepo,
            albumSearchProviders = setOf(archiveAlbums, itunesAlbums)
        )

        // Home-style excluded query skips Internet Archive without hitting archive provider or polluting cache
        val excludedAlbums = repository.searchAlbums(
            query = "ambient",
            excludedProviders = setOf("internet_archive")
        )
        assertThat(excludedAlbums.items.map { it.providerId }).containsExactly("itunes")
        assertThat(archiveAlbumCalls).isEqualTo(0)

        // Unfiltered Search still gets Internet Archive from separate cache key
        val unfilteredAlbums = repository.searchAlbums(query = "ambient")
        assertThat(unfilteredAlbums.items.map { it.providerId }).containsExactly("itunes", "internet_archive").inOrder()
        assertThat(archiveAlbumCalls).isEqualTo(1)

        val excludedTracks = repository.searchTracks(
            query = "ambient",
            limit = 10,
            excludedProviders = setOf("internet_archive")
        )
        assertThat(excludedTracks.items.map { it.providerId }).containsExactly("audius")

        val unfilteredTracks = repository.searchTracks(query = "ambient", limit = 10)
        assertThat(unfilteredTracks.items.map { it.providerId }).containsExactly("audius", "internet_archive")
    }

    @Test
    fun searchAlbumsPage_tracksIndependentCursorsAndSkipsExhaustedProviders() = runTest {
        var audiusCalls = 0
        var jamendoCalls = 0
        val audiusAlbums = object : AlbumSearchCapable {
            override val providerId = "audius"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) = CatalogResult.Success(emptyList<CatalogAlbum>())
            override suspend fun searchAlbumsPage(
                query: String,
                limit: Int,
                cursor: com.arclune.domain.catalog.CatalogCursor?
            ): CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogAlbum>> {
                audiusCalls++
                val offset = (cursor as? com.arclune.domain.catalog.CatalogCursor.Offset)?.offset ?: 0
                return if (offset == 0) {
                    CatalogResult.Success(
                        com.arclune.domain.catalog.CatalogPage(
                            items = listOf(album("audius", "au-1", "Aurora I")),
                            nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(2),
                            hasMore = true
                        )
                    )
                } else {
                    CatalogResult.Success(
                        com.arclune.domain.catalog.CatalogPage(
                            items = listOf(album("audius", "au-2", "Aurora II")),
                            nextCursor = null,
                            hasMore = false
                        )
                    )
                }
            }
        }
        val jamendoAlbums = object : AlbumSearchCapable {
            override val providerId = "jamendo"
            override suspend fun searchAlbums(query: String, limit: Int, offset: Int) = CatalogResult.Success(emptyList<CatalogAlbum>())
            override suspend fun searchAlbumsPage(
                query: String,
                limit: Int,
                cursor: com.arclune.domain.catalog.CatalogCursor?
            ): CatalogResult<com.arclune.domain.catalog.CatalogPage<CatalogAlbum>> {
                jamendoCalls++
                return CatalogResult.Success(
                    com.arclune.domain.catalog.CatalogPage(
                        items = listOf(album("jamendo", "jm-1", "Dawn")),
                        nextCursor = null,
                        hasMore = false
                    )
                )
            }
        }

        val repository = repo(albumSearchProviders = setOf(audiusAlbums, jamendoAlbums))

        val page1 = repository.searchAlbumsPage("aurora", limitPerProvider = 2)
        assertThat(page1.items.map { it.providerAlbumId }).containsExactly("jm-1", "au-1")
        assertThat(page1.providerCursors["audius"]).isEqualTo(com.arclune.domain.catalog.CatalogCursor.Offset(2))
        assertThat(page1.providerCursors["jamendo"]).isNull()
        assertThat(page1.providerPages.first { it.providerId == "audius" }.hasMore).isTrue()
        assertThat(page1.providerPages.first { it.providerId == "jamendo" }.hasMore).isFalse()

        val page2 = repository.searchAlbumsPage(
            query = "aurora",
            limitPerProvider = 2,
            cursors = mapOf(
                "audius" to page1.providerCursors["audius"],
                "jamendo" to com.arclune.domain.catalog.CatalogCursor.End
            )
        )
        assertThat(page2.items.map { it.providerAlbumId }).containsExactly("au-2")
        assertThat(audiusCalls).isEqualTo(2)
        assertThat(jamendoCalls).isEqualTo(1)
    }

    @Test
    fun getArtist_preservesInitialSectionPageCursors_andGetAlbumTracksPageReconcilesLocal() = runTest {
        val localSongs = MutableStateFlow(
            listOf(
                Song(
                    id = MediaId("dl_au_t2"),
                    title = "Track Two",
                    artist = "Luna",
                    album = "Horizons",
                    durationMs = 200_000L,
                    source = SongSource.ARCLUNE_DOWNLOAD,
                    uri = Uri.parse("file:///music/au_t2.mp3"),
                    providerId = "audius",
                    providerTrackId = "t2"
                )
            )
        )
        val artistDetail = object : ArtistDetailCapable {
            override val providerId = "audius"
            override suspend fun getArtist(providerArtistId: String) = CatalogResult.Success(artist("audius", "art1", "Luna"))
        }
        val artistAlbums = object : ArtistAlbumsCapable {
            override val providerId = "audius"
            override suspend fun getArtistAlbums(providerArtistId: String, limit: Int, offset: Int) = CatalogResult.Success(emptyList<CatalogAlbum>())
            override suspend fun getArtistAlbumsPage(
                providerArtistId: String,
                limit: Int,
                cursor: com.arclune.domain.catalog.CatalogCursor?
            ) = CatalogResult.Success(
                com.arclune.domain.catalog.CatalogPage(
                    items = listOf(album("audius", "alb-1", "Horizons")),
                    nextCursor = com.arclune.domain.catalog.CatalogCursor.Offset(20),
                    hasMore = true
                )
            )
        }
        val artistTracks = object : ArtistTracksCapable {
            override val providerId = "audius"
            override suspend fun getArtistTracks(providerArtistId: String, limit: Int, offset: Int) = CatalogResult.Success(emptyList<CatalogTrack>())
            override suspend fun getArtistTracksPage(
                providerArtistId: String,
                limit: Int,
                cursor: com.arclune.domain.catalog.CatalogCursor?
            ) = CatalogResult.Success(
                com.arclune.domain.catalog.CatalogPage(
                    items = listOf(track("audius", "t1", "Track One")),
                    nextCursor = null,
                    hasMore = false
                )
            )
        }
        val albumDetail = object : AlbumDetailCapable {
            override val providerId = "audius"
            override suspend fun getAlbum(providerAlbumId: String) = CatalogResult.NotFound("audius", providerAlbumId)
            override suspend fun getAlbumTracksPage(
                providerAlbumId: String,
                limit: Int,
                cursor: com.arclune.domain.catalog.CatalogCursor?
            ) = CatalogResult.Success(
                com.arclune.domain.catalog.CatalogPage(
                    items = listOf(track("audius", "t2", "Track Two")),
                    nextCursor = null,
                    hasMore = false
                )
            )
        }

        val repository = repo(
            songsFlow = localSongs,
            albumDetailProviders = setOf(albumDetail),
            artistDetailProviders = setOf(artistDetail),
            artistAlbumsProviders = setOf(artistAlbums),
            artistTracksProviders = setOf(artistTracks)
        )

        val resolution = (repository.getArtist("audius", "art1") as CatalogResult.Success).data
        assertThat(resolution.albumsPage?.hasMore).isTrue()
        assertThat(resolution.albumsPage?.nextCursor).isEqualTo(com.arclune.domain.catalog.CatalogCursor.Offset(20))
        assertThat(resolution.tracksPage?.hasMore).isFalse()

        val albumTracksPage = (repository.getAlbumTracksPage("audius", "alb-1", limit = 20, cursor = com.arclune.domain.catalog.CatalogCursor.Offset(20))
            as CatalogResult.Success).data
        assertThat(albumTracksPage.items.single().availability)
            .isEqualTo(TrackAvailability.Downloaded("file:///music/au_t2.mp3"))
    }
}
