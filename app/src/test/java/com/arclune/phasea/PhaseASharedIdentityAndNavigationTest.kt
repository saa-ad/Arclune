package com.arclune.phasea

import android.content.Context
import android.net.Uri
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.core.platform.PermissionManager
import com.arclune.data.db.ArcluneDatabase
import com.arclune.data.sources.LocalMusicSource
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.CatalogAlbum
import com.arclune.domain.catalog.CatalogArtist
import com.arclune.domain.catalog.CatalogProvenanceExtras
import com.arclune.domain.catalog.CatalogResult
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.catalog.canonical.CanonicalArtist
import com.arclune.domain.catalog.canonical.CanonicalArtistId
import com.arclune.domain.catalog.canonical.CanonicalRecordingId
import com.arclune.domain.catalog.canonical.CanonicalReleaseId
import com.arclune.domain.catalog.canonical.CatalogCanonicalFactory
import com.arclune.domain.catalog.canonical.CatalogEntityKind
import com.arclune.domain.catalog.canonical.IdentityCertainty
import com.arclune.domain.catalog.canonical.ProviderReference
import com.arclune.domain.catalog.canonical.ProviderRole
import com.arclune.domain.catalog.canonical.ReleaseType
import com.arclune.domain.catalog.toCatalogTrack
import com.arclune.domain.catalog.toPlayableSongOrNull
import com.arclune.domain.model.ActivityPeriod
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.ListeningInsights
import com.arclune.domain.model.LyricsLine
import com.arclune.domain.model.LyricsState
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.PlaybackState
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.model.TopArtistItem
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.ActivityStatsRepository
import com.arclune.domain.repository.CatalogArtistResolution
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.repository.CatalogEnrichmentStatus
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.LyricsRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.repository.SettingsRepository
import com.arclune.domain.search.SearchDeduplicator
import com.arclune.domain.search.SearchQueryNormalizer
import com.arclune.domain.search.SearchRanker
import com.arclune.domain.search.SearchRelevanceScorer
import com.arclune.domain.search.SearchResultNormalizer
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetLyricsUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.ObserveIsFavoriteUseCase
import com.arclune.domain.usecase.PersistStreamedSongUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.domain.usecase.ToggleFavoriteUseCase
import com.arclune.domain.visualizer.VisualizerController
import com.arclune.domain.visualizer.VisualizerState
import com.arclune.playback.PlaybackController
import com.arclune.playback.SongResolutionResult
import com.arclune.playback.SongResolver
import com.arclune.playback.queue.QueueManager
import com.arclune.ui.activity.ActivityScreen
import com.arclune.ui.activity.ActivityViewModel
import com.arclune.ui.discover.DiscoverResultsContent
import com.arclune.ui.discover.DiscoverUiState
import com.arclune.ui.downloads.SongDownloadHelper
import com.arclune.ui.library.AlbumDetailContentState
import com.arclune.ui.library.AlbumDetailViewModel
import com.arclune.ui.library.ArtistDetailContentState
import com.arclune.ui.library.ArtistDetailViewModel
import com.arclune.ui.library.CatalogCollectionRoute
import com.arclune.ui.library.CatalogCollectionTarget
import com.arclune.ui.library.CollectionDetailSupport
import com.arclune.ui.library.CollectionNavigationOutcome
import com.arclune.ui.navigation.Screen
import com.arclune.ui.player.MainPlayerViewModel
import com.arclune.ui.player.PlayerScreen
import com.arclune.ui.theme.ArcluneTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PhaseASharedIdentityAndNavigationTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: ArcluneDatabase
    private val dummyUri: Uri = Mockito.mock(Uri::class.java)

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, ArcluneDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        Settings.Global.putFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            0f
        )
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    // ── 1. Canonical Identity Value Objects & Uncertainty ────────────────────────

    @Test
    fun canonicalIds_rejectBlankAndRawProviderComposites() {
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { CanonicalArtistId("  ") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { CanonicalReleaseId("") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { CanonicalRecordingId("   ") }

        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { CanonicalArtistId("itunes:159260351") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { CanonicalReleaseId("audius:alb_99") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { CanonicalRecordingId("jiosaavn:js_1") }
        org.junit.Assert.assertThrows(IllegalArgumentException::class.java) { CanonicalArtistId("arclune_cat:artist:abc.def") }

        val valid = CanonicalArtistId("canon_artist:kaavish_verified")
        assertThat(valid.value).isEqualTo("canon_artist:kaavish_verified")
    }

    @Test
    fun canonicalFactory_representsUncertaintyExplicitly_andPreservesEditionsAndMultiRefs() {
        val remoteArtist = CatalogArtist(
            providerId = "itunes",
            providerArtistId = "it_art_1",
            name = "Kaavish",
            genres = listOf("Pop", "Rock")
        )
        val canonicalFromRemote = CatalogCanonicalFactory.artistFromCatalog(remoteArtist)
        // Must NOT fabricate a confirmed canonical ID from an isolated provider lookup
        assertThat(canonicalFromRemote.id).isNull()
        assertThat(canonicalFromRemote.certainty).isEqualTo(IdentityCertainty.PROVIDER_SCOPED)
        assertThat(canonicalFromRemote.hasEstablishedCanonicalId).isFalse()
        assertThat(canonicalFromRemote.providerReferences).containsExactly(
            ProviderReference("itunes", "it_art_1", CatalogEntityKind.ARTIST, ProviderRole.METADATA_AND_PLAYBACK, "Apple Music")
        )

        val unknownArtist = CatalogCanonicalFactory.artistFromLocal(
            com.arclune.domain.model.Artist(MediaId("artist_unknown"), "Unknown Artist", 1, 1)
        )
        assertThat(unknownArtist.id).isNull()
        assertThat(unknownArtist.certainty).isEqualTo(IdentityCertainty.UNRESOLVED)

        val multiRefArtist = CanonicalArtist(
            id = CanonicalArtistId("canon_artist:1"),
            displayName = "Kaavish",
            certainty = IdentityCertainty.CONFIRMED,
            localArtistId = MediaId("artist_1234"),
            providerReferences = listOf(
                ProviderReference("itunes", "it_1", CatalogEntityKind.ARTIST, ProviderRole.METADATA),
                ProviderReference("audius", "aud_1", CatalogEntityKind.ARTIST, ProviderRole.PLAYBACK)
            )
        )
        assertThat(multiRefArtist.hasEstablishedCanonicalId).isTrue()
        assertThat(multiRefArtist.providerReferences).hasSize(2)

        val standard = CatalogCanonicalFactory.classifyReleaseEdition("Gunkali", "Album")
        val deluxe = CatalogCanonicalFactory.classifyReleaseEdition("Gunkali (Deluxe Edition)", "Album")
        val single = CatalogCanonicalFactory.classifyReleaseEdition("Faasle", "Single")
        assertThat(standard.releaseType).isEqualTo(ReleaseType.ALBUM)
        assertThat(standard.isAlternateEdition).isFalse()
        assertThat(deluxe.releaseType).isEqualTo(ReleaseType.ALBUM)
        assertThat(deluxe.editionTag).isEqualTo("Deluxe")
        assertThat(deluxe.isAlternateEdition).isTrue()
        assertThat(single.releaseType).isEqualTo(ReleaseType.SINGLE)
    }

    // ── 2. Canonical Route Codec & Offline Fallback Compatibility ─────────────────

    @Test
    fun canonicalRouteCodec_roundTripsLosslessly_andRejectsMalformedOrNestedTokens() {
        val encoded = CatalogCollectionRoute.canonicalAlbumRouteIdOrNull(
            canonicalId = CanonicalReleaseId("canon_release:gunkali_1"),
            localId = "album_0123456789abcdef",
            providerId = "itunes",
            providerAlbumId = "it_alb_999"
        )
        assertThat(encoded).startsWith("arclune_canon:album:")
        val parsed = CatalogCollectionRoute.parseAlbumTarget(encoded)
        assertThat(parsed).isEqualTo(
            CatalogCollectionTarget.CanonicalAlbum(
                canonicalId = CanonicalReleaseId("canon_release:gunkali_1"),
                localId = "album_0123456789abcdef",
                providerId = "itunes",
                providerAlbumId = "it_alb_999"
            )
        )

        val malformed = listOf(
            "arclune_canon",
            "arclune_canon:",
            "arclune_canon:album:only.two",
            "arclune_canon:artist:${encoded!!.substringAfter("arclune_canon:album:")}",
            "arclune_canon:album:~.~.~.~",
            "arclune_canon:album:!!!.~~~.~~~.~~~"
        )
        for (token in malformed) {
            val target = CatalogCollectionRoute.parseAlbumTarget(token)
            assertThat(target).isInstanceOf(CatalogCollectionTarget.Invalid::class.java)
            assertThat(target).isNotInstanceOf(CatalogCollectionTarget.Local::class.java)
        }
    }

    @Test
    fun albumAndArtistDetailViewModels_fallBackToLocalOnCanonicalRouteOfflineFailure() = runTest(testDispatcher) {
        val song = Song(
            id = MediaId("lib_1"),
            title = "Gunkali",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 240_000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
        val localAlbumId = LocalMusicSource.canonicalAlbumId(song).value
        val localArtistId = LocalMusicSource.canonicalArtistId(song.artist).value

        val failingCatalog = mock<CatalogRepository>().apply {
            whenever(supportsAlbumDetail("itunes")).thenReturn(true)
            whenever(supportsArtistDetail("itunes")).thenReturn(true)
            whenever(getAlbum("itunes", "it_alb_offline")).thenReturn(CatalogResult.Error("itunes", "Offline"))
            whenever(getArtist("itunes", "it_art_offline")).thenReturn(CatalogResult.Error("itunes", "Offline"))
        }
        val fakeMusic = mock<MusicRepository>().apply {
            whenever(getSongs()).thenReturn(flowOf(listOf(song)))
        }
        val permManager = mock<PermissionManager>().apply {
            whenever(hasAudioPermission()).thenReturn(true)
        }

        val albumRoute = CatalogCollectionRoute.canonicalAlbumRouteIdOrNull(
            localId = localAlbumId,
            providerId = "itunes",
            providerAlbumId = "it_alb_offline"
        )!!
        val artistRoute = CatalogCollectionRoute.canonicalArtistRouteIdOrNull(
            localId = localArtistId,
            providerId = "itunes",
            providerArtistId = "it_art_offline"
        )!!

        val albumVm = AlbumDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.AlbumDetail.ARG_ALBUM_ID to albumRoute)),
            getSongsUseCase = GetSongsUseCase(fakeMusic),
            permissionManager = permManager,
            playSongUseCase = PlaySongUseCase(mock()),
            defaultDispatcher = testDispatcher,
            actionDependencies = com.arclune.ui.library.CollectionDetailSongActionDependencies.Empty,
            catalogRepository = failingCatalog
        )
        val artistVm = ArtistDetailViewModel(
            savedStateHandle = SavedStateHandle(mapOf(Screen.ArtistDetail.ARG_ARTIST_ID to artistRoute)),
            getSongsUseCase = GetSongsUseCase(fakeMusic),
            permissionManager = permManager,
            playSongUseCase = PlaySongUseCase(mock()),
            defaultDispatcher = testDispatcher,
            actionDependencies = com.arclune.ui.library.CollectionDetailSongActionDependencies.Empty,
            catalogRepository = failingCatalog
        )

        advanceUntilIdle()

        val albumLoaded = albumVm.uiState.value.contentState as AlbumDetailContentState.Loaded
        assertThat(albumLoaded.album.title).isEqualTo("Gunkali")
        assertThat(albumLoaded.tracks.map { it.title }).containsExactly("Gunkali")

        val artistLoaded = artistVm.uiState.value.contentState as ArtistDetailContentState.Loaded
        assertThat(artistLoaded.artist.name).isEqualTo("Kaavish")
        assertThat(artistLoaded.albums.map { it.title }).containsExactly("Gunkali")
    }

    // ── 3. Metadata Provenance Preservation End-to-End ───────────────────────────

    @Test
    fun searchDeduplicator_preservesMetadataProvenanceAndCollectionIdsAcrossPipeline() = runTest(testDispatcher) {
        val resultNormalizer = SearchResultNormalizer(SearchQueryNormalizer())
        val deduplicator = SearchDeduplicator()

        val streamItem = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_stream_1",
            title = "faasle",
            artist = "Kaavish",
            album = null,
            durationMs = 275_000L,
            extra = mapOf(
                "streamUri" to "https://aac.saavncdn.com/faasle.mp4",
                "capabilities" to "SEARCH,STREAM"
            )
        )
        val metadataItem = DiscoveryItem(
            provider = "itunes",
            providerItemId = "it_track_99",
            title = "Faasle",
            artist = "Kaavish",
            album = "Gunkali (Remastered)",
            artworkUrl = "https://mzstatic.com/gunkali.jpg",
            durationMs = 276_000L,
            previewUrl = "https://audio-ssl.itunes.apple.com/faasle.m4a",
            extra = mapOf(
                "album_id" to "it_alb_777",
                "artist_id" to "it_art_555",
                "release_date" to "2020-01-01",
                "genres" to "Pop"
            )
        )

        val merged = deduplicator.deduplicate(
            listOf(resultNormalizer.normalize(streamItem), resultNormalizer.normalize(metadataItem))
        ).single().originalItem

        // Audio identity stays playback provider
        assertThat(merged.provider).isEqualTo("jiosaavn")
        assertThat(merged.providerItemId).isEqualTo("js_stream_1")
        // Metadata provider provenance and collection IDs stay intact separately
        assertThat(merged.extra[CatalogProvenanceExtras.METADATA_PROVIDER]).isEqualTo("itunes")
        assertThat(merged.extra[CatalogProvenanceExtras.METADATA_TRACK_ID]).isEqualTo("it_track_99")
        assertThat(merged.extra[CatalogProvenanceExtras.METADATA_ALBUM_ID]).isEqualTo("it_alb_777")
        assertThat(merged.extra[CatalogProvenanceExtras.METADATA_ARTIST_ID]).isEqualTo("it_art_555")
        assertThat(merged.extra[CatalogProvenanceExtras.PLAYBACK_PROVIDER]).isEqualTo("jiosaavn")
        assertThat(merged.extra[CatalogProvenanceExtras.SOURCE_ALBUM_PROVIDER]).isEqualTo("itunes")
        assertThat(merged.extra[CatalogProvenanceExtras.SOURCE_ARTWORK_PROVIDER]).isEqualTo("itunes")
        assertThat(merged.extra[CatalogProvenanceExtras.SOURCE_DURATION_PROVIDER]).isEqualTo("jiosaavn")
        // Foreign raw keys do NOT leak onto stream provider's album_id/artist_id
        assertThat(merged.extra["album_id"]).isNull()
        assertThat(merged.extra["artist_id"]).isNull()

        // DiscoveryItem -> CatalogTrack -> Song -> Persist -> SavedProviderTrackDataSource -> SongResolver
        val song = merged.toPlayableSongOrNull { Uri.parse(it) }!!
        assertThat(song.providerId).isEqualTo("jiosaavn")
        assertThat(song.metadataProviderId).isEqualTo("itunes")
        assertThat(song.metadataAlbumId).isEqualTo("it_alb_777")
        assertThat(song.metadataArtistId).isEqualTo("it_art_555")

        val fakeJioProvider = object : MusicProvider {
            override val providerId = "jiosaavn"
            override val providerName = "JioSaavn"
            override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrack(providerTrackId: String) = Result.Success(
                ProviderTrack(
                    providerId = "jiosaavn",
                    providerTrackId = providerTrackId,
                    title = "faasle",
                    artist = "Kaavish",
                    streamUri = "https://aac.saavncdn.com/faasle_fresh.mp4"
                )
            )
            override suspend fun getPlaybackCapability(track: ProviderTrack) =
                PlaybackCapability.FullPlayback("https://aac.saavncdn.com/faasle_fresh.mp4")
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success("https://aac.saavncdn.com/faasle_fresh.mp4")
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
        }

        val savedDataSource = SavedProviderTrackDataSource(db.savedProviderTrackDao(), listOf(fakeJioProvider), testDispatcher)
        val fakeMusicRepo = mock<MusicRepository>()
        val persistUseCase = PersistStreamedSongUseCase(savedDataSource, fakeMusicRepo)
        persistUseCase(song)
        advanceUntilIdle()

        val savedSong = savedDataSource.getSavedTracks().single()
        assertThat(savedSong.providerId).isEqualTo("jiosaavn")
        assertThat(savedSong.providerTrackId).isEqualTo("js_stream_1")
        assertThat(savedSong.metadataProviderId).isEqualTo("itunes")
        assertThat(savedSong.metadataAlbumId).isEqualTo("it_alb_777")
        assertThat(savedSong.metadataArtistId).isEqualTo("it_art_555")
        assertThat(savedSong.album).isEqualTo("Gunkali (Remastered)")

        // Resolving audio for playback keeps metadata provenance intact
        val resolver = SongResolver(listOf(fakeJioProvider), testDispatcher)
        val resolvedResult = resolver.resolveDetailed(savedSong) as SongResolutionResult.Success
        assertThat(resolvedResult.song.metadataProviderId).isEqualTo("itunes")
        assertThat(resolvedResult.song.metadataAlbumId).isEqualTo("it_alb_777")
        assertThat(resolvedResult.song.metadataArtistId).isEqualTo("it_art_555")
        assertThat(resolvedResult.song.uri.toString()).isEqualTo("https://aac.saavncdn.com/faasle_fresh.mp4")
    }

    // ── 4. Shared Route Resolution & Full Player Integration ────────────────────

    @Test
    fun resolvePlayerCollectionTargets_handlesLocalDownloadedPreviewAndMergedStreams() {
        val localSong = Song(
            id = MediaId("dev_1"),
            title = "Local Song",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 200_000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
        val downloadedWithRemoteMeta = Song(
            id = MediaId("download_aud_1"),
            title = "Downloaded Stream",
            artist = "JVKE",
            album = "this is what",
            durationMs = 209_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = dummyUri,
            providerId = "audius",
            providerTrackId = "aud_1",
            metadataProviderId = "itunes",
            metadataAlbumId = "it_alb_jvke",
            metadataArtistId = "it_art_jvke"
        )
        val previewWithItunesIds = Song(
            id = MediaId("preview:itunes:55"),
            title = "Preview Track",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 30_000L,
            source = SongSource.PREVIEW,
            uri = Uri.parse("https://audio-ssl.itunes.apple.com/prev.m4a"),
            providerId = "itunes",
            providerTrackId = "55",
            providerAlbumId = "it_alb_gunkali",
            providerArtistId = "it_art_kaavish"
        )
        val mergedUnpersistedStream = Song(
            id = MediaId("online:jiosaavn:js_1"),
            title = "Streamed Song",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 240_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "js_1",
            metadataProviderId = "itunes",
            metadataAlbumId = "it_alb_gunkali",
            metadataArtistId = "it_art_kaavish"
        )

        val library = listOf(localSong, downloadedWithRemoteMeta)

        // 1. Device song -> local SHA-16
        val localTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(localSong, library)
        assertThat(localTargets.albumId).isEqualTo(LocalMusicSource.canonicalAlbumId(localSong).value)
        assertThat(localTargets.artistId).isEqualTo(LocalMusicSource.canonicalArtistId(localSong.artist).value)

        // 2. Preview-only song WITH provider IDs -> canonical iTunes remote target (NOT null/Search!)
        val previewTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(previewWithItunesIds, emptyList())
        assertThat(previewTargets.albumId).isEqualTo(
            CatalogCollectionRoute.albumRouteIdOrNull("itunes", "it_alb_gunkali")
        )
        assertThat(previewTargets.artistId).isEqualTo(
            CatalogCollectionRoute.artistRouteIdOrNull("itunes", "it_art_kaavish")
        )

        // 3. Merged JioSaavn audio + iTunes metadata stream -> resolves to iTunes collection, never JioSaavn
        val streamTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(mergedUnpersistedStream, emptyList())
        assertThat(streamTargets.albumId).isEqualTo(
            CatalogCollectionRoute.albumRouteIdOrNull("itunes", "it_alb_gunkali")
        )
        assertThat(streamTargets.artistId).isEqualTo(
            CatalogCollectionRoute.artistRouteIdOrNull("itunes", "it_art_kaavish")
        )

        // 4. Downloaded/saved library track WITH metadata IDs -> canonical route encoding both remote + local fallback
        val dlTargets = CollectionDetailSupport.resolvePlayerCollectionTargets(downloadedWithRemoteMeta, library)
        val decodedDlAlbum = CatalogCollectionRoute.parseAlbumTarget(dlTargets.albumId) as CatalogCollectionTarget.CanonicalAlbum
        assertThat(decodedDlAlbum.localId).isEqualTo(LocalMusicSource.canonicalAlbumId(downloadedWithRemoteMeta).value)
        assertThat(decodedDlAlbum.providerId).isEqualTo("itunes")
        assertThat(decodedDlAlbum.providerAlbumId).isEqualTo("it_alb_jvke")
    }

    // ── 5. Activity & Discover Navigation Completeness ───────────────────────────

    @Test
    fun activityViewModel_resolvesTopArtistsThroughSharedDestination() = runTest(testDispatcher) {
        val libSong = Song(
            id = MediaId("lib_kaavish"),
            title = "Nindiya Re",
            artist = "Kaavish",
            album = "Single",
            durationMs = 200_000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
        val savedRemote = Song(
            id = MediaId("saved_2"),
            title = "Golden Hour",
            artist = "JVKE",
            album = "Single",
            durationMs = 209_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = dummyUri,
            providerId = "jiosaavn",
            providerTrackId = "js_2",
            metadataProviderId = "itunes",
            metadataArtistId = "it_art_jvke"
        )
        val fakeStatsRepo = object : ActivityStatsRepository {
            override fun observeInsights(period: ActivityPeriod): Flow<ListeningInsights> =
                flowOf(ListeningInsights())
            override suspend fun recordPlaybackSession(session: com.arclune.data.db.PlaybackSessionEntity) = 0L
            override suspend fun recordAppUsageSession(session: com.arclune.data.db.AppUsageSessionEntity) = 0L
        }
        val fakeMusicRepo = mock<MusicRepository>().apply {
            whenever(getSongs()).thenReturn(flowOf(listOf(libSong, savedRemote)))
        }
        val outcomeLocal = CollectionDetailSupport.resolveArtistDestinationForName("Kaavish", listOf(libSong, savedRemote))
        assertThat(outcomeLocal).isEqualTo(
            CollectionNavigationOutcome.ArtistDetail(LocalMusicSource.canonicalArtistId("Kaavish").value)
        )

        val outcomeRemoteBacked = CollectionDetailSupport.resolveArtistDestinationForName("JVKE", listOf(libSong, savedRemote))
        val routeId = (outcomeRemoteBacked as CollectionNavigationOutcome.ArtistDetail).routeId
        val parsed = CatalogCollectionRoute.parseArtistTarget(routeId) as CatalogCollectionTarget.CanonicalArtist
        assertThat(parsed.localId).isEqualTo(LocalMusicSource.canonicalArtistId("JVKE").value)
        assertThat(parsed.providerId).isEqualTo("itunes")
        assertThat(parsed.providerArtistId).isEqualTo("it_art_jvke")

        val outcomeFallback = CollectionDetailSupport.resolveArtistDestinationForName("Unknown Ghost", listOf(libSong))
        assertThat(outcomeFallback).isEqualTo(CollectionNavigationOutcome.SearchFallback("Unknown Ghost"))

        val outcomePlaceholder = CollectionDetailSupport.resolveArtistDestinationForName("Unknown Artist", listOf(libSong))
        assertThat(outcomePlaceholder).isEqualTo(CollectionNavigationOutcome.Unavailable)

        // Ensure ActivityViewModel constructor compatibility stays intact
        val vm = ActivityViewModel(fakeStatsRepo, PlaySongUseCase(mock()), fakeMusicRepo, mock())
        assertThat(vm.uiState.value.selectedPeriod).isEqualTo(ActivityPeriod.THIS_WEEK)
    }

    @Test
    fun discoverScreen_albumAndArtistClicksRouteToCanonicalDestinations() {
        val localSong = Song(
            id = MediaId("lib_1"),
            title = "Gunkali",
            artist = "Kaavish",
            album = "Gunkali",
            durationMs = 200_000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
        val localAlbum = LocalMusicSource.deriveAlbums(listOf(localSong)).single()
        val localArtist = LocalMusicSource.deriveArtists(listOf(localSong)).single()

        // Verify online merged DiscoveryItem resolves through preserved metadata provenance too
        val mergedOnline = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "js_99",
            title = "Gunkali",
            artist = "Kaavish",
            album = "Gunkali",
            extra = mapOf(
                CatalogProvenanceExtras.METADATA_PROVIDER to "itunes",
                CatalogProvenanceExtras.COLLECTION_IDS_PROVIDER to "itunes",
                CatalogProvenanceExtras.METADATA_ALBUM_ID to "it_alb_gunkali",
                CatalogProvenanceExtras.METADATA_ARTIST_ID to "it_art_kaavish"
            )
        )
        assertThat(CatalogCollectionRoute.resolveAlbumRouteForDiscoveryItem(mergedOnline))
            .isEqualTo(CatalogCollectionRoute.albumRouteIdOrNull("itunes", "it_alb_gunkali"))
        assertThat(CatalogCollectionRoute.resolveArtistRouteForDiscoveryItem(mergedOnline))
            .isEqualTo(CatalogCollectionRoute.artistRouteIdOrNull("itunes", "it_art_kaavish"))

        val clickedAlbums = mutableListOf<String>()
        val clickedArtists = mutableListOf<String>()

        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    DiscoverResultsContent(
                        uiState = DiscoverUiState(
                            query = "Kaavish",
                            hasSearched = true,
                            isLoading = false,
                            localAlbums = listOf(localAlbum),
                            localArtists = listOf(localArtist)
                        ),
                        onAlbumClick = { clickedAlbums.add(it) },
                        onArtistClick = { clickedArtists.add(it) }
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()

            activity.clickNodeWithText("Gunkali", requireClickableParentContainingTitle = true)
            activity.clickNodeWithText("Kaavish", requireClickableParentContainingTitle = true)

            assertThat(clickedAlbums).containsExactly(localAlbum.id.value)
            assertThat(clickedArtists).containsExactly(localArtist.id.value)
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun activityScreen_topArtistPodiumClick_routesToSharedArtistDestination() {
        val libSong = Song(
            id = MediaId("lib_kaavish"),
            title = "Nindiya Re",
            artist = "Kaavish",
            album = "Single",
            durationMs = 200_000L,
            source = SongSource.DEVICE,
            uri = dummyUri
        )
        val topArtist = TopArtistItem(
            rank = 1,
            artistName = "Kaavish",
            playCount = 12,
            totalListenedMs = 2_400_000L
        )
        val fakeStatsRepo = object : ActivityStatsRepository {
            override fun observeInsights(period: ActivityPeriod): Flow<ListeningInsights> =
                flowOf(ListeningInsights(listeningTimeMs = 2_400_000L, topArtists = listOf(topArtist)))
            override suspend fun recordPlaybackSession(session: com.arclune.data.db.PlaybackSessionEntity) = 0L
            override suspend fun recordAppUsageSession(session: com.arclune.data.db.AppUsageSessionEntity) = 0L
        }
        val fakeMusicRepo = mock<MusicRepository>().apply {
            whenever(getSongs()).thenReturn(flowOf(listOf(libSong)))
        }
        val activityVm = ActivityViewModel(fakeStatsRepo, PlaySongUseCase(mock()), fakeMusicRepo, mock())

        val clickedArtists = mutableListOf<String>()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        try {
            activity.setContent {
                ArcluneTheme {
                    ActivityScreen(
                        viewModel = activityVm,
                        onArtistClick = { item ->
                            val resolved = activityVm.resolveArtistDetailId(item)
                            if (!resolved.isNullOrBlank()) {
                                clickedArtists.add(Screen.ArtistDetail.routeFor(resolved))
                            }
                        }
                    )
                }
            }
            shadowOf(Looper.getMainLooper()).idle()
            testDispatcher.scheduler.runCurrent()
            shadowOf(Looper.getMainLooper()).idle()
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            testDispatcher.scheduler.runCurrent()
            shadowOf(Looper.getMainLooper()).idle()

            activity.clickNodeWithText("Kaavish")

            assertThat(clickedArtists).containsExactly(
                Screen.ArtistDetail.routeFor(LocalMusicSource.canonicalArtistId("Kaavish").value)
            )
        } finally {
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun fullPlayer_previewAndMergedStreamClicks_navigateToCanonicalDestinationsWithoutDisruptingPlayback() {
        val previewWithIds = Song(
            id = MediaId("preview:itunes:101"),
            title = "Preview Song",
            artist = "Preview Artist",
            album = "Preview Album",
            durationMs = 30_000L,
            source = SongSource.PREVIEW,
            uri = Uri.parse("https://audio-ssl.itunes.apple.com/preview_101.m4a"),
            providerId = "itunes",
            providerTrackId = "101",
            providerAlbumId = "it_alb_101",
            providerArtistId = "it_art_101"
        )
        val mergedRemoteSong = Song(
            id = MediaId("online:jiosaavn:js_202"),
            title = "Stream Song",
            artist = "Canonical Artist",
            album = "Canonical Album",
            durationMs = 210_000L,
            source = SongSource.ARCLUNE_DOWNLOAD,
            uri = Uri.EMPTY,
            providerId = "jiosaavn",
            providerTrackId = "js_202",
            metadataProviderId = "itunes",
            metadataAlbumId = "it_alb_202",
            metadataArtistId = "it_art_202"
        )

        var playCalls = 0
        var playQueueCalls = 0
        var pauseCalls = 0
        var resumeCalls = 0
        var seekCalls = 0

        val playbackStateFlow = MutableStateFlow(
            PlaybackState(currentSong = previewWithIds, isPlaying = true, durationMs = 30_000L)
        )
        val fakePlayback = object : PlaybackController {
            override val playbackState: StateFlow<PlaybackState> = playbackStateFlow.asStateFlow()
            override suspend fun play(song: Song) { playCalls++ }
            override suspend fun playQueue(songs: List<Song>, startIndex: Int) { playQueueCalls++ }
            override fun pause() { pauseCalls++ }
            override fun resume() { resumeCalls++ }
            override fun seekTo(positionMs: Long) { seekCalls++ }
            override fun skipNext() {}
            override fun skipPrevious() {}
            override fun toggleShuffle() {}
            override fun setShuffleModeEnabled(enabled: Boolean) {}
            override fun cycleRepeatMode() {}
        }
        val fakeLyricsRepo = object : LyricsRepository {
            override val lyricsState: StateFlow<LyricsState> = MutableStateFlow(LyricsState.Unavailable)
            override suspend fun getLyrics(song: Song): List<LyricsLine> = emptyList()
            override suspend fun getLyricsOffsetMs(songId: String) = 0L
            override suspend fun setLyricsOffsetMs(songId: String, offsetMs: Long) {}
        }
        val fakeSettingsRepo = object : SettingsRepository {
            override val isDarkTheme = flowOf(true)
            override val isVisualizerEnabled = flowOf(false)
            override val visualizerModeIndex = flowOf(0)
            override val visualizerSensitivity = flowOf(1f)
            override suspend fun setDarkTheme(isDark: Boolean) {}
            override suspend fun setVisualizerModeIndex(index: Int) {}
            override suspend fun setVisualizerSensitivity(sensitivity: Float) {}
        }
        val fakeVisualizer = object : VisualizerController {
            override val visualizerState: StateFlow<VisualizerState> = MutableStateFlow(VisualizerState())
            override fun attach(sessionId: Int) {}
            override fun setPlaying(isPlaying: Boolean) {}
            override fun release() {}
        }
        val fakeDownloadRepo = mock<DownloadRepository>().apply {
            whenever(observeDownloads()).thenReturn(flowOf(emptyList()))
        }
        val fakeMusicRepo = mock<MusicRepository>().apply {
            whenever(getSongs()).thenReturn(flowOf(emptyList()))
            whenever(observeIsFavorite(any())).thenReturn(flowOf(false))
        }
        val vm = MainPlayerViewModel(
            playbackController = fakePlayback,
            queueManager = QueueManager(),
            getLyricsUseCase = GetLyricsUseCase(fakeLyricsRepo),
            visualizerController = fakeVisualizer,
            persistStreamedSongUseCase = mock(),
            toggleFavoriteUseCase = ToggleFavoriteUseCase(fakeMusicRepo),
            observeIsFavoriteUseCase = ObserveIsFavoriteUseCase(fakeMusicRepo),
            settingsRepository = fakeSettingsRepo,
            songDownloadHelper = SongDownloadHelper(
                ObserveDownloadsUseCase(fakeDownloadRepo),
                EnqueueDownloadUseCase(fakeDownloadRepo)
            ),
            lyricsRepository = fakeLyricsRepo,
            musicRepository = fakeMusicRepo
        )

        val navigatedRoutes = mutableListOf<String>()
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val composeDispatcher = kotlinx.coroutines.test.StandardTestDispatcher()
        val frameClock = androidx.compose.runtime.BroadcastFrameClock()
        val composeScope = kotlinx.coroutines.CoroutineScope(
            kotlinx.coroutines.SupervisorJob() + composeDispatcher + frameClock
        )
        val recomposer = androidx.compose.runtime.Recomposer(composeScope.coroutineContext)
        var frameTimeNanos = 0L

        fun pumpUi(frames: Int = 5) {
            repeat(frames) {
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                testDispatcher.scheduler.runCurrent()
                composeDispatcher.scheduler.runCurrent()
                frameTimeNanos += 16_000_000L
                frameClock.sendFrame(frameTimeNanos)
                composeDispatcher.scheduler.advanceTimeBy(16L)
                composeDispatcher.scheduler.runCurrent()
                shadowOf(Looper.getMainLooper()).runToEndOfTasks()
                shadowOf(Looper.getMainLooper()).idle()
            }
        }

        try {
            val composeView = androidx.compose.ui.platform.ComposeView(activity)
            composeView.setParentCompositionContext(recomposer)
            composeView.setContent {
                ArcluneTheme {
                    val activeSong by playbackStateFlow
                        .map { it.currentSong }
                        .collectAsStateWithLifecycle(initialValue = previewWithIds)
                    PlayerScreen(
                        viewModel = vm,
                        onArtistClick = { artist ->
                            val resolved = vm.resolveArtistDetailId(activeSong)
                            navigatedRoutes.add(
                                if (!resolved.isNullOrBlank()) Screen.ArtistDetail.routeFor(resolved)
                                else Screen.Discover.routeFor(artist)
                            )
                        },
                        onAlbumClick = { album ->
                            val resolved = vm.resolveAlbumDetailId(activeSong)
                            navigatedRoutes.add(
                                if (!resolved.isNullOrBlank()) Screen.AlbumDetail.routeFor(resolved)
                                else Screen.Discover.routeFor(album)
                            )
                        }
                    )
                }
            }
            activity.setContentView(composeView)
            composeScope.launch { recomposer.runRecomposeAndApplyChanges() }
            pumpUi()

            activity.clickNodeWithText("Preview Artist")
            pumpUi()
            activity.clickNodeWithText("Preview Album")
            pumpUi()

            assertThat(navigatedRoutes).containsExactly(
                Screen.ArtistDetail.routeFor(CatalogCollectionRoute.artistRouteIdOrNull("itunes", "it_art_101")!!),
                Screen.AlbumDetail.routeFor(CatalogCollectionRoute.albumRouteIdOrNull("itunes", "it_alb_101")!!)
            ).inOrder()

            navigatedRoutes.clear()
            playbackStateFlow.value = PlaybackState(currentSong = mergedRemoteSong, isPlaying = true, durationMs = 210_000L)
            pumpUi()

            activity.clickNodeWithText("Canonical Artist")
            pumpUi()
            activity.clickNodeWithText("Canonical Album")
            pumpUi()

            assertThat(navigatedRoutes).containsExactly(
                Screen.ArtistDetail.routeFor(CatalogCollectionRoute.artistRouteIdOrNull("itunes", "it_art_202")!!),
                Screen.AlbumDetail.routeFor(CatalogCollectionRoute.albumRouteIdOrNull("itunes", "it_alb_202")!!)
            ).inOrder()

            assertThat(playCalls).isEqualTo(0)
            assertThat(playQueueCalls).isEqualTo(0)
            assertThat(pauseCalls).isEqualTo(0)
            assertThat(resumeCalls).isEqualTo(0)
            assertThat(seekCalls).isEqualTo(0)
        } finally {
            recomposer.cancel()
            composeScope.cancel()
            controller.pause().stop().destroy()
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    private fun ComponentActivity.clickNodeWithText(
        text: String,
        @Suppress("UNUSED_PARAMETER") requireClickableParentContainingTitle: Boolean = false
    ) {
        val content = findViewById<ViewGroup>(android.R.id.content)
        fun findRoot(v: View): RootForTest? {
            if (v is RootForTest) return v
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) {
                    findRoot(v.getChildAt(i))?.let { return it }
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content)) as View
        root.measure(
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2400)
        val allNodes = mutableListOf<SemanticsNode>()
        fun collect(node: SemanticsNode) {
            allNodes.add(node)
            for (c in node.children) collect(c)
        }
        collect((root as RootForTest).semanticsOwner.rootSemanticsNode)

        val target = checkNotNull(
            allNodes.lastOrNull { node ->
                node.config.getOrNull(SemanticsActions.OnClick) != null &&
                    collectSubtree(node).any { child ->
                        child.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text == text }
                    }
            }
        ) { "No clickable node containing '$text'" }
        target.config[SemanticsActions.OnClick].action?.invoke()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun collectSubtree(root: SemanticsNode): List<SemanticsNode> {
        val result = mutableListOf<SemanticsNode>()
        fun visit(node: SemanticsNode) {
            result.add(node)
            for (child in node.children) visit(child)
        }
        visit(root)
        return result
    }
}
