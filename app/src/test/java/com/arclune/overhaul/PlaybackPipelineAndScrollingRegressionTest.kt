package com.arclune.overhaul

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import com.arclune.core.common.Result
import com.arclune.core.model.MediaId
import com.arclune.data.importer.ExternalPlaylistParser
import com.arclune.data.importer.PlaylistImportService
import com.arclune.data.sources.SavedProviderTrackDataSource
import com.arclune.domain.importer.ImportMatchStatus
import com.arclune.domain.importer.ImportedTrackInput
import com.arclune.domain.importer.ImportedTrackMatch
import com.arclune.domain.importer.PlaylistImportParseResult
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.model.RepeatMode
import com.arclune.domain.model.Song
import com.arclune.domain.model.SongSource
import com.arclune.domain.playback.MatchVerdict
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.playback.toRecordingIdentity
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.provider.StreamResolutionResult
import com.arclune.domain.provider.TypedStreamResolutionCapable
import com.arclune.domain.repository.CatalogRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.search.RecordingVariantClassifier
import com.arclune.domain.usecase.toProviderTrack
import com.arclune.playback.SongResolutionResult
import com.arclune.playback.SongResolver
import com.arclune.playback.preload.PreloadManager
import com.arclune.playback.queue.QueueManager
import com.arclune.testing.RobolectricComposeHarness
import com.arclune.ui.library.CollectionDetailTopBar
import com.arclune.ui.theme.ArcluneTheme
import com.arclune.ui.theme.ArcluneThemeVariant
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackPipelineAndScrollingRegressionTest {

    private fun song(
        id: String,
        title: String,
        artist: String = "Artist Name",
        album: String = "Album Name",
        durationMs: Long = 200_000L,
        source: SongSource = SongSource.ARCLUNE_DOWNLOAD,
        uri: Uri = Uri.EMPTY,
        providerId: String? = "ytm",
        providerTrackId: String? = id,
        isrc: String? = null
    ) = Song(
        id = MediaId(id),
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        source = source,
        uri = uri,
        providerId = providerId,
        providerTrackId = providerTrackId,
        isrc = isrc
    )

    @Test
    fun songIsSavedProviderTrack_rejectsBlankProviderIds() {
        assertThat(song("s1", "T", providerId = "  ", providerTrackId = "abc").isSavedProviderTrack).isFalse()
        assertThat(song("s2", "T", providerId = "ytm", providerTrackId = "  ").isSavedProviderTrack).isFalse()
        assertThat(song("s3", "T", providerId = "ytm", providerTrackId = "abc", uri = Uri.EMPTY).isSavedProviderTrack).isTrue()
    }

    @Test
    fun toProviderTrack_preservesIsrcAndPreviewMetadata() {
        val fullTrack = song(
            id = "full:ytm:abc",
            title = "Neon Lights",
            uri = Uri.parse("https://cdn.example.com/neon.mp4"),
            isrc = "USRC17607839"
        ).toProviderTrack()
        assertThat(fullTrack.isrc).isEqualTo("USRC17607839")
        assertThat(fullTrack.extra["isrc"]).isEqualTo("USRC17607839")
        assertThat(fullTrack.previewUrl).isNull()

        val previewTrack = song(
            id = "preview:itunes:42",
            title = "Snippet",
            source = SongSource.PREVIEW,
            uri = Uri.parse("https://audio-ssl.itunes.apple.com/preview.m4a"),
            providerId = "itunes",
            providerTrackId = "42"
        ).toProviderTrack()
        assertThat(previewTrack.previewUrl).isEqualTo("https://audio-ssl.itunes.apple.com/preview.m4a")
        assertThat(previewTrack.streamUri).isNull()
        assertThat(previewTrack.extra["is_preview_only"]).isEqualTo("true")
    }

    @Test
    fun spotifyEmbedParser_extractsMetadata_normalizesNbsp_skipsEpisodes_andAcceptsUri() {
        val parser = ExternalPlaylistParser(OkHttpClient())
        val html = """
            <html><head><script id="__NEXT_DATA__" type="application/json">
            {
              "props": {
                "pageProps": {
                  "state": {
                    "data": {
                      "entity": {
                        "name": "Night Drive",
                        "trackList": [
                          {
                            "entityType": "track",
                            "uri": "spotify:track:1234567890abcdef",
                            "title": "Midnight\u00a0City",
                            "subtitle": "M83,\u00a0Guest",
                            "duration": 243000,
                            "isExplicit": true,
                            "album": { "name": "Hurry Up, We're Dreaming" },
                            "coverArt": { "sources": [{ "url": "https://i.scdn.co/image/abc" }] }
                          },
                          {
                            "entityType": "episode",
                            "uri": "spotify:episode:9999999999",
                            "title": "Podcast Episode",
                            "subtitle": "Host",
                            "duration": 1800000
                          }
                        ]
                      }
                    }
                  }
                }
              }
            }
            </script></head></html>
        """.trimIndent()

        val result = parser.parseSpotifyEmbedHtml(html, "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M")
        assertThat(result).isInstanceOf(PlaylistImportParseResult.Success::class.java)
        val draft = (result as PlaylistImportParseResult.Success).draft
        assertThat(draft.tracks).hasSize(1)
        val track = draft.tracks.single()
        assertThat(track.title).isEqualTo("Midnight City")
        assertThat(track.artist).isEqualTo("M83, Guest")
        assertThat(track.durationMs).isEqualTo(243_000L)
        assertThat(track.sourceProviderId).isEqualTo("spotify")
        assertThat(track.sourceTrackId).isEqualTo("1234567890abcdef")
        assertThat(track.isExplicit).isTrue()
        assertThat(track.album).isEqualTo("Hurry Up, We're Dreaming")
        assertThat(track.artworkUrl).isEqualTo("https://i.scdn.co/image/abc")

        assertThat(ExternalPlaylistParser.extractSpotifyPlaylistIdFromUri("spotify:playlist:37i9dQZF1DXcBWIGoYBM5M"))
            .isEqualTo("37i9dQZF1DXcBWIGoYBM5M")
        assertThat(ExternalPlaylistParser.extractSpotifyPlaylistIdFromUri("spotify:track:37i9dQZF1DXcBWIGoYBM5M"))
            .isNull()
    }

    @Test
    fun playlistImportService_rejectsIncompatibleVariants_shortArtists_andPreviews() {
        val service = PlaylistImportService(
            parser = ExternalPlaylistParser(OkHttpClient()),
            catalogRepository = mock<CatalogRepository>(),
            musicRepository = mock<MusicRepository>(),
            savedTrackDataSource = mock<SavedProviderTrackDataSource>(),
            ioDispatcher = StandardTestDispatcher(),
            uriParser = Uri::parse,
            marker = Unit
        )

        val studioInput = ImportedTrackInput(
            title = "Blinding Lights",
            artist = "The Weeknd",
            durationMs = 200_000L,
            isExplicit = true
        )
        assertThat(service.computeScore(studioInput, "Blinding Lights (Remix)", "The Weeknd", 200_000L, null)).isEqualTo(0.0)
        assertThat(service.computeScore(studioInput, "Blinding Lights (Live)", "The Weeknd", 200_000L, null)).isEqualTo(0.0)
        assertThat(service.computeScore(studioInput, "Blinding Lights (Acoustic)", "The Weeknd", 200_000L, null)).isEqualTo(0.0)
        assertThat(service.computeScore(studioInput, "Blinding Lights (Instrumental)", "The Weeknd", 200_000L, null)).isEqualTo(0.0)
        // 30s preview rejected against full-length track
        assertThat(service.computeScore(studioInput, "Blinding Lights", "The Weeknd", 30_000L, null)).isEqualTo(0.0)
        // Valid studio match scores high
        assertThat(service.computeScore(studioInput, "Blinding Lights", "The Weeknd", 201_000L, null)).isGreaterThan(0.90)
        // Clean vs Explicit applies penalty
        val explicitScore = service.computeScore(studioInput, "Blinding Lights (Explicit)", "The Weeknd", 200_000L, null)
        val cleanScore = service.computeScore(studioInput, "Blinding Lights (Clean)", "The Weeknd", 200_000L, null)
        assertThat(cleanScore).isLessThan(explicitScore)

        // Short artist name must not match unrelated artist via naive substring containment
        val shortArtistInput = ImportedTrackInput(title = "Hello", artist = "Ed", durationMs = 180_000L)
        val unrelatedArtistScore = service.computeScore(shortArtistInput, "Hello", "Red Hot Chili Peppers", 180_000L, null)
        assertThat(unrelatedArtistScore).isLessThan(0.75)

        // Classifier detects album-level remix and explicit/clean flags
        val remixAlbum = RecordingVariantClassifier.classify("Song", "Artist", "Song (Remix EP)")
        assertThat(remixAlbum.isRemix).isTrue()
        assertThat(RecordingVariantClassifier.classify("Track (Clean)", "Artist").isExplicit).isFalse()
    }

    @Test
    fun playlistImportService_commits95TracksInSingleBatchInsert() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val musicRepo = mock<MusicRepository>()
        val savedSource = mock<SavedProviderTrackDataSource>()
        whenever(musicRepo.createPlaylist("Large 95")).thenReturn(77L)
        var savedCounter = 1L
        whenever(savedSource.saveTrack(any())).thenAnswer { savedCounter++ }

        val service = PlaylistImportService(
            parser = ExternalPlaylistParser(OkHttpClient()),
            catalogRepository = mock<CatalogRepository>(),
            musicRepository = musicRepo,
            savedTrackDataSource = savedSource,
            ioDispatcher = dispatcher,
            uriParser = Uri::parse,
            marker = Unit
        )

        val matches = (1..95).map { idx ->
            ImportedTrackMatch(
                input = ImportedTrackInput(title = "Track $idx", artist = "Artist $idx", durationMs = 180_000L, position = idx - 1),
                status = ImportMatchStatus.MATCHED_FULL,
                matchedSong = song(
                    id = "online:ytm:t$idx",
                    title = "Track $idx",
                    artist = "Artist $idx",
                    providerId = "ytm",
                    providerTrackId = "t$idx"
                ),
                includeInImport = true
            )
        }

        val result = service.commitImport("Large 95", matches)
        assertThat(result.importedFullCount).isEqualTo(95)
        verify(musicRepo, times(1)).addSongsToPlaylist(any(), any())
        verify(musicRepo, never()).addSongToPlaylist(any(), any())
    }

    @Test
    fun recordingIdentityMatcher_guardsBogusIsrcCollision() {
        val matcher = RecordingIdentityMatcher()
        val identity = song("s1", "Bohemian Rhapsody", "Queen", isrc = "GBUM71029604").toRecordingIdentity()
        val bogusCandidate = ProviderTrack(
            providerId = "ytm",
            providerTrackId = "xyz",
            title = "Completely Different Song",
            artist = "Unrelated Band",
            isrc = "GBUM71029604"
        )
        val eval = matcher.evaluate(identity, bogusCandidate)
        assertThat(eval.isAccepted).isFalse()
        assertThat(eval.verdict).isEqualTo(MatchVerdict.REJECTED_ARTIST_MISMATCH)
    }

    @Test
    fun songResolver_usesFastPathForTypedProvider_retriesTransient_andFallsBackAcrossProviders() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        var getTrackCalls = 0
        var primaryAttempts = 0

        val primaryTypedProvider = object : MusicProvider, TypedStreamResolutionCapable {
            override val providerId = "ytm"
            override val providerName = "YTM"
            override suspend fun search(query: String, limit: Int) = Result.Success(emptyList<ProviderTrack>())
            override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> {
                getTrackCalls++
                return Result.Success(null)
            }
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
            override suspend fun resolvePlaybackCapability(track: ProviderTrack): StreamResolutionResult {
                primaryAttempts++
                return if (track.providerTrackId == "transient") {
                    if (primaryAttempts == 1) StreamResolutionResult.RetryableError("Temp error")
                    else StreamResolutionResult.Success(PlaybackCapability.FullPlayback("https://stream.example.com/ok.mp4"))
                } else {
                    StreamResolutionResult.Unavailable
                }
            }
        }

        val alternateProvider = object : MusicProvider, TypedStreamResolutionCapable {
            override val providerId = "jiosaavn"
            override val providerName = "JioSaavn"
            override suspend fun search(query: String, limit: Int) = Result.Success(
                listOf(
                    // Incompatible remix should be ignored
                    ProviderTrack("jiosaavn", "remix1", "Midnight Echo (Remix)", "Arclune Artist", durationMs = 200_000L),
                    // Compatible studio match should be accepted
                    ProviderTrack("jiosaavn", "studio1", "Midnight Echo", "Arclune Artist", durationMs = 200_000L)
                )
            )
            override suspend fun getTrack(providerTrackId: String) = Result.Success<ProviderTrack?>(null)
            override suspend fun getPlaybackCapability(track: ProviderTrack) = PlaybackCapability.NotPlayable
            override suspend fun getDownloadCapability(track: ProviderTrack) = DownloadCapability.NotDownloadable
            override suspend fun getStreamUrl(track: ProviderTrack) = Result.Success<String?>(null)
            override suspend fun getDownloadInfo(track: ProviderTrack) = Result.Success<DownloadInfo?>(null)
            override suspend fun resolvePlaybackCapability(track: ProviderTrack): StreamResolutionResult {
                return if (track.providerTrackId == "studio1") {
                    StreamResolutionResult.Success(PlaybackCapability.FullPlayback("https://saavn.example.com/studio1.mp4"))
                } else {
                    StreamResolutionResult.Unavailable
                }
            }
        }

        val resolver = SongResolver(listOf(primaryTypedProvider, alternateProvider), dispatcher)

        // 1. Fast path retries transient error once and skips getTrack() completely
        val transientResult = resolver.resolveDetailed(
            song("saved_1", "Transient Song", "Arclune Artist", providerId = "ytm", providerTrackId = "transient")
        )
        assertThat(transientResult).isInstanceOf(SongResolutionResult.Success::class.java)
        assertThat((transientResult as SongResolutionResult.Success).song.uri.toString())
            .isEqualTo("https://stream.example.com/ok.mp4")
        assertThat(getTrackCalls).isEqualTo(0)
        assertThat(primaryAttempts).isEqualTo(2)

        // 2. When primary provider is Unavailable, strict cross-provider fallback resolves studio1 (not remix1)
        val fallbackResult = resolver.resolveDetailed(
            song("saved_2", "Midnight Echo", "Arclune Artist", durationMs = 200_000L, providerId = "ytm", providerTrackId = "dead")
        )
        assertThat(fallbackResult).isInstanceOf(SongResolutionResult.Success::class.java)
        assertThat((fallbackResult as SongResolutionResult.Success).song.uri.toString())
            .isEqualTo("https://saavn.example.com/studio1.mp4")
    }

    @Test
    fun queueManager_getNextAndPrevious_doNotEmitUnchangedQueueFlow() {
        val qm = QueueManager()
        val songs = (1..5).map { song("s$it", "Track $it", uri = Uri.parse("file:///music/$it.mp3")) }
        qm.setQueue(songs, startIndex = 0, shuffleEnabled = false)
        var emissions = 0
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            qm.queueFlow.collect { emissions++ }
        }
        try {
            assertThat(emissions).isEqualTo(1)
            qm.getNextSong(RepeatMode.OFF)
            qm.getPreviousSong(0L, RepeatMode.OFF)
            assertThat(emissions).isEqualTo(1)
        } finally {
            job.cancel()
        }
    }

    @Test
    fun preloadManager_wrapsOnRepeatAll_skipsNeighborsOnRepeatOne_andCancelsStaleInFlight() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val resolver = mock<SongResolver>()
        val gate = CompletableDeferred<Song>()
        whenever(resolver.resolve(any())).thenAnswer { invocation ->
            val input = invocation.getArgument<Song>(0)
            if (input.id.value == "s0") {
                input.copy(uri = Uri.parse("https://cdn.example.com/s0.mp4"))
            } else {
                input
            }
        }
        val preloadManager = PreloadManager(resolver, dispatcher)
        val queue = (0..4).map { song("s$it", "Track $it") }

        // REPEAT_ALL at end of queue wraps and preloads index 0
        preloadManager.schedulePreload(queue, currentIndex = 4, repeatMode = RepeatMode.REPEAT_ALL)
        advanceUntilIdle()
        assertThat(preloadManager.getResolved(queue[0]).uri.toString())
            .isEqualTo("https://cdn.example.com/s0.mp4")

        // REPEAT_ONE invalidates upcoming neighbor resolutions
        preloadManager.invalidate()
        preloadManager.schedulePreload(queue, currentIndex = 0, repeatMode = RepeatMode.REPEAT_ONE)
        advanceUntilIdle()
        assertThat(preloadManager.getResolved(queue[1]).uri).isEqualTo(Uri.EMPTY)
        gate.cancel()
    }

    @Test
    fun collectionDetailTopBar_transitionsSmoothlyWithCollapseProgress() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        var progress by mutableFloatStateOf(0f)

        try {
            RobolectricComposeHarness.withCompose(
                activity = activity,
                widthPx = 1080,
                heightPx = 2400,
                content = {
                    ArcluneTheme(variant = ArcluneThemeVariant.CRIMSON) {
                        CollectionDetailTopBar(
                            title = "Roadtrip Mix",
                            showTitle = progress >= 0.88f,
                            collapseProgress = progress,
                            onBack = {}
                        )
                    }
                }
            ) { pump ->
                repeat(2) { pump() }
                assertThat(activity.findAllTexts().none { it == "Roadtrip Mix" }).isTrue()

                Snapshot.withMutableSnapshot { progress = 1f }
                repeat(3) { pump() }
                assertThat(activity.findAllTexts().any { it == "Roadtrip Mix" }).isTrue()
            }
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun ComponentActivity.findAllTexts(): List<String> {
        val content = findViewById<android.view.ViewGroup>(android.R.id.content)
        fun findRoot(view: android.view.View): androidx.compose.ui.node.RootForTest? {
            if (view is androidx.compose.ui.node.RootForTest) return view
            if (view is android.view.ViewGroup) {
                for (i in 0 until view.childCount) {
                    val found = findRoot(view.getChildAt(i))
                    if (found != null) return found
                }
            }
            return null
        }
        val root = checkNotNull(findRoot(content))
        val out = mutableListOf<String>()
        fun collect(node: SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.forEach { out.add(it.text) }
            node.children.forEach(::collect)
        }
        collect(root.semanticsOwner.rootSemanticsNode)
        return out
    }
}
