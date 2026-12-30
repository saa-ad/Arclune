package com.arclune.data.importer

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.catalog.CatalogTrack
import com.arclune.domain.catalog.TrackAvailability
import com.arclune.domain.repository.CatalogBatchResult
import com.arclune.domain.importer.ImportMatchStatus
import com.arclune.domain.importer.ImportSourceType
import com.arclune.domain.importer.PlaylistImportParseResult
import com.arclune.domain.model.Playlist
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.recommendation.PlaylistRecommendationEngine
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.GetPlaylistSongsUseCase
import com.arclune.domain.usecase.GetSongsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SetPlaylistCoverUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.playlists.PlaylistDetailViewModel
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
import org.robolectric.RobolectricTestRunner
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistDragReorderAndImportTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun makeSong(id: String, title: String, artist: String, durationMs: Long = 200_000L) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = "Album",
        durationMs = durationMs,
        source = SongSource.DEVICE,
        uri = Mockito.mock(Uri::class.java)
    )

    private fun makeCatalogTrack(
        id: String,
        title: String,
        artist: String,
        provider: String = "jiosaavn",
        isPreview: Boolean = false,
        durationMs: Long = 200_000L,
        availability: TrackAvailability = if (isPreview) {
            TrackAvailability.PreviewAvailable("https://preview.example/$id.m4a")
        } else {
            TrackAvailability.Streamable(streamResolvable = true)
        }
    ) = CatalogTrack(
        providerId = provider,
        providerTrackId = id,
        title = title,
        artist = artist,
        durationMs = durationMs,
        availability = availability
    )

    @Test
    fun externalPlaylistParser_parsesSpotifyEmbedNextData() {
        val html = """
            <html><body>
            <script id="__NEXT_DATA__" type="application/json">
            {"props":{"pageProps":{"state":{"data":{"entity":{
              "name":"Midnight Coding",
              "subtitle":"Public focus mix",
              "trackList":[
                {"title":"Track One","subtitle":"Artist A","duration":210000},
                {"title":"Track Two","subtitle":"Artist B","duration":185000}
              ]
            }}}}}}
            </script>
            </body></html>
        """.trimIndent()
        val parser = ExternalPlaylistParser(OkHttpClient())
        val result = parser.parseSpotifyEmbedHtml(html, "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M")
        assertThat(result).isInstanceOf(PlaylistImportParseResult.Success::class.java)
        val draft = (result as PlaylistImportParseResult.Success).draft
        assertThat(draft.sourceType).isEqualTo(ImportSourceType.SPOTIFY)
        assertThat(draft.title).isEqualTo("Midnight Coding")
        assertThat(draft.tracks).hasSize(2)
        assertThat(draft.tracks[0].title).isEqualTo("Track One")
        assertThat(draft.tracks[1].artist).isEqualTo("Artist B")
    }

    @Test
    fun externalPlaylistParser_parsesAppleMusicJsonLd() {
        val html = """
            <html><head>
            <script type="application/ld+json">
            {
              "@type":"MusicPlaylist",
              "name":"Evening Essentials",
              "track":[
                {"@type":"MusicRecording","name":"Glow","byArtist":{"name":"Artist X"},"duration":"PT3M20S"},
                {"@type":"MusicRecording","name":"Drift","byArtist":{"name":"Artist Y"},"duration":"PT4M05S"}
              ]
            }
            </script>
            </head><body></body></html>
        """.trimIndent()
        val parser = ExternalPlaylistParser(OkHttpClient())
        val result = parser.parseAppleMusicHtml(html, "https://music.apple.com/us/playlist/evening/pl.123")
        assertThat(result).isInstanceOf(PlaylistImportParseResult.Success::class.java)
        val draft = (result as PlaylistImportParseResult.Success).draft
        assertThat(draft.sourceType).isEqualTo(ImportSourceType.APPLE_MUSIC)
        assertThat(draft.title).isEqualTo("Evening Essentials")
        assertThat(draft.tracks).hasSize(2)
        assertThat(draft.tracks[0].durationMs).isEqualTo(200_000L)
        assertThat(draft.tracks[1].durationMs).isEqualTo(245_000L)
    }

    @Test
    fun externalPlaylistParser_handlesTracklistM3uAndInvalidUrl() = runTest(testDispatcher) {
        val parser = ExternalPlaylistParser(OkHttpClient(), testDispatcher, Unit)

        val invalidUrl = parser.fetchAndParse("https://example.com/not-a-playlist")
        assertThat(invalidUrl).isInstanceOf(PlaylistImportParseResult.InvalidInput::class.java)

        val blank = parser.fetchAndParse("   ")
        assertThat(blank).isInstanceOf(PlaylistImportParseResult.InvalidInput::class.java)

        val m3u = """
            #EXTM3U
            #EXTINF:215,Artist One - First Song
            /music/first.mp3
            Artist Two - Second Song
            Third Song by Artist Three
        """.trimIndent()
        val parsed = parser.fetchAndParse(m3u, preferredTitle = "My Mix")
        assertThat(parsed).isInstanceOf(PlaylistImportParseResult.Success::class.java)
        val draft = (parsed as PlaylistImportParseResult.Success).draft
        assertThat(draft.title).isEqualTo("My Mix")
        assertThat(draft.tracks).hasSize(3)
        assertThat(draft.tracks[0].title).isEqualTo("First Song")
        assertThat(draft.tracks[1].artist).isEqualTo("Artist Two")
        assertThat(draft.tracks[2].title).isEqualTo("Third Song")
        assertThat(draft.tracks[2].artist).isEqualTo("Artist Three")
    }

    @Test
    fun playlistImportService_classifiesLocalFullPreviewDuplicateAmbiguousAndUnmatched_andCommitsPartial() =
        runTest(testDispatcher) {
            val localSong = makeSong("local_1", "Neon Sky", "Aura")
            val catalogRepo = Mockito.mock(CatalogRepository::class.java)
            val musicRepo = Mockito.mock(MusicRepository::class.java)
            val savedTracks = Mockito.mock(SavedProviderTrackDataSource::class.java)

            whenever(musicRepo.getSongs()).thenReturn(flowOf(listOf(localSong)))
            whenever(musicRepo.createPlaylist("Imported")).thenReturn(99L)
            whenever(savedTracks.saveTrack(any())).thenReturn(501L)

            whenever(catalogRepo.searchTracks(any(), any(), any(), org.mockito.kotlin.anyOrNull())).thenAnswer { inv ->
                val q = inv.getArgument<String>(0)
                when {
                    q.contains("Full Hit") -> CatalogBatchResult(
                        items = listOf(makeCatalogTrack("f1", "Full Hit", "Star")),
                        succeededProviders = setOf("jiosaavn")
                    )
                    q.contains("Preview Clip") -> CatalogBatchResult(
                        items = listOf(
                            makeCatalogTrack(
                                id = "p1",
                                title = "Preview Clip",
                                artist = "Demo Artist",
                                provider = "itunes",
                                isPreview = true,
                                durationMs = 30_000L
                            )
                        ),
                        succeededProviders = setOf("itunes")
                    )
                    q.contains("Missing Song") -> CatalogBatchResult(items = emptyList<CatalogTrack>())
                    q.contains("Network Boom") -> throw RuntimeException("offline")
                    else -> CatalogBatchResult(items = emptyList<CatalogTrack>())
                }
            }

            val parser = ExternalPlaylistParser(OkHttpClient(), testDispatcher, Unit)
            val service = PlaylistImportService(
                parser = parser,
                catalogRepository = catalogRepo,
                musicRepository = musicRepo,
                savedTrackDataSource = savedTracks,
                ioDispatcher = testDispatcher,
                uriParser = { Mockito.mock(Uri::class.java) },
                marker = Unit
            )

            val input = """
                Aura - Neon Sky
                Aura - Neon Sky
                Star - Full Hit
                Demo Artist - Preview Clip
                Nobody - Missing Song
                Offline - Network Boom
            """.trimIndent()
            val draft = (service.parseInput(input, "Imported") as PlaylistImportParseResult.Success).draft
            val review = service.parseAndMatch(draft)

            assertThat(review.matches.map { it.status }).containsExactly(
                ImportMatchStatus.MATCHED_LOCAL,
                ImportMatchStatus.DUPLICATE,
                ImportMatchStatus.MATCHED_FULL,
                ImportMatchStatus.PREVIEW_ONLY,
                ImportMatchStatus.UNMATCHED,
                ImportMatchStatus.UNMATCHED
            ).inOrder()

            // Preview-only must default to excluded so users aren't misled into thinking it's a full track
            assertThat(review.matches[3].includeInImport).isFalse()

            val result = service.commitImport("Imported", review.matches)
            assertThat(result.playlistId).isEqualTo(99L)
            assertThat(result.importedLocalCount).isEqualTo(1)
            assertThat(result.importedFullCount).isEqualTo(1)
            assertThat(result.importedPreviewCount).isEqualTo(0)
            assertThat(result.skippedCount).isEqualTo(4)
            verify(musicRepo).addSongsToPlaylist(
                99L,
                listOf(MediaId("local_1"), MediaId("saved_501"))
            )
        }

    @Test
    fun playlistDetailViewModel_dragReorderUpdatesOrderAtomicallyAndSyncsQueue() = runTest(testDispatcher) {
        val a = makeSong("s1", "A", "Art")
        val b = makeSong("s2", "B", "Art")
        val c = makeSong("s3", "C", "Art")
        val d = makeSong("s4", "D", "Art")
        val songsFlow = MutableStateFlow(listOf(a, b, c, d))

        val musicRepo = Mockito.mock(MusicRepository::class.java)
        val controller = Mockito.mock(PlaybackController::class.java)
        whenever(musicRepo.getPlaylists()).thenReturn(
            flowOf(listOf(Playlist(id = 12L, name = "Reorder Mix", songCount = 4)))
        )
        whenever(musicRepo.getSongs()).thenReturn(songsFlow)
        whenever(musicRepo.getPlaylistSongs(12L)).thenReturn(songsFlow)

        val vm = PlaylistDetailViewModel(
            SavedStateHandle(mapOf("playlistId" to 12L)),
            GetPlaylistSongsUseCase(musicRepo),
            AddSongToPlaylistUseCase(musicRepo),
            RemoveSongFromPlaylistUseCase(musicRepo),
            PlaySongUseCase(controller),
            GetSongsUseCase(musicRepo),
            Mockito.mock(SetPlaylistCoverUseCase::class.java),
            controller,
            musicRepo,
            PlaylistRecommendationEngine()
        )
        advanceUntilIdle()

        // Drag bottom item (index 3) to top (index 0)
        vm.previewReorderInMemory(fromIndex = 3, toIndex = 0)
        assertThat(vm.uiState.value.songs.map { it.id.value }).containsExactly("s4", "s1", "s2", "s3").inOrder()

        vm.commitCurrentOrder()
        advanceUntilIdle()

        val idCaptor = argumentCaptor<List<MediaId>>()
        verify(musicRepo).reorderPlaylistSongs(eq(12L), idCaptor.capture())
        assertThat(idCaptor.firstValue.map { it.value }).containsExactly("s4", "s1", "s2", "s3").inOrder()

        val queueCaptor = argumentCaptor<List<Song>>()
        verify(controller).refreshPlaybackContextQueue(eq(12L), queueCaptor.capture())
        assertThat(queueCaptor.firstValue.map { it.id.value }).containsExactly("s4", "s1", "s2", "s3").inOrder()
    }
}
