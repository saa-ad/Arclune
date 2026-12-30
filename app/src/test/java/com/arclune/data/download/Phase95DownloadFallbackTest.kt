package com.arclune.data.download

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.OneTimeWorkRequest
import androidx.work.WorkManager
import com.arclune.core.common.Result
import com.arclune.data.db.DownloadDao
import com.arclune.data.db.DownloadEntity
import com.arclune.data.repository.DownloadRepositoryImpl
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.model.Download
import com.arclune.domain.model.DownloadCapability
import com.arclune.domain.model.DownloadStatus
import com.arclune.domain.model.DownloadUnavailableException
import com.arclune.domain.model.PlaybackCapability
import com.arclune.domain.playback.RecordingIdentityMatcher
import com.arclune.domain.provider.DownloadInfo
import com.arclune.domain.provider.MusicProvider
import com.arclune.domain.provider.ProviderTrack
import com.arclune.domain.repository.DiscoveryRepository
import com.arclune.domain.repository.DownloadRepository
import com.arclune.domain.repository.MusicRepository
import com.arclune.domain.repository.PlaybackCapabilityRepository
import com.arclune.domain.usecase.AddProviderTrackToPlaylistUseCase
import com.arclune.domain.usecase.AddSongToPlaylistUseCase
import com.arclune.domain.usecase.CreatePlaylistUseCase
import com.arclune.domain.usecase.EnqueueDownloadUseCase
import com.arclune.domain.usecase.FavoriteProviderTrackUseCase
import com.arclune.domain.usecase.GetDownloadCapabilityUseCase
import com.arclune.domain.usecase.GetPlaybackCapabilityUseCase
import com.arclune.domain.usecase.GetPlaylistsUseCase
import com.arclune.domain.usecase.ObserveDownloadsUseCase
import com.arclune.domain.usecase.PlaySongUseCase
import com.arclune.domain.usecase.RemoveSongFromPlaylistUseCase
import com.arclune.domain.usecase.SearchDiscoveryUseCase
import com.arclune.playback.PlaybackController
import com.arclune.ui.discover.DiscoverViewModel
import com.arclune.ui.downloads.SongDownloadHelper
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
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
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class Phase95DownloadFallbackTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private class FakeMusicProvider(
        override val providerId: String,
        override val providerName: String = providerId,
        private val searchHandler: suspend (String, Int) -> Result<List<ProviderTrack>> = { _, _ -> Result.Success(emptyList()) },
        private val trackHandler: suspend (String) -> Result<ProviderTrack?> = { Result.Success(null) },
        private val downloadCapHandler: suspend (ProviderTrack) -> DownloadCapability = { DownloadCapability.NotDownloadable }
    ) : MusicProvider {
        val searchCalls = AtomicInteger(0)
        val capabilityCalls = AtomicInteger(0)

        override suspend fun search(query: String, limit: Int): Result<List<ProviderTrack>> {
            searchCalls.incrementAndGet()
            return searchHandler(query, limit)
        }

        override suspend fun getTrack(providerTrackId: String): Result<ProviderTrack?> = trackHandler(providerTrackId)

        override suspend fun getPlaybackCapability(track: ProviderTrack): PlaybackCapability =
            PlaybackCapability.NotPlayable

        override suspend fun getDownloadCapability(track: ProviderTrack): DownloadCapability {
            capabilityCalls.incrementAndGet()
            return downloadCapHandler(track)
        }

        override suspend fun getStreamUrl(track: ProviderTrack): Result<String?> = Result.Success(null)

        override suspend fun getDownloadInfo(track: ProviderTrack): Result<DownloadInfo?> = Result.Success(null)
    }

    private class InMemoryDownloadDao : DownloadDao {
        val rows = MutableStateFlow<List<DownloadEntity>>(emptyList())
        private var nextId = 1L

        override fun observeAll(): Flow<List<DownloadEntity>> = rows
        override fun observeCompleted(): Flow<List<DownloadEntity>> =
            rows.map { list -> list.filter { it.status == DownloadStatus.COMPLETED.name } }
        override fun observeById(id: Long): Flow<DownloadEntity?> = rows.map { list -> list.firstOrNull { it.id == id } }
        override suspend fun getById(id: Long): DownloadEntity? = rows.value.firstOrNull { it.id == id }
        override suspend fun findByProviderItem(provider: String, providerItemId: String): DownloadEntity? =
            rows.value.firstOrNull { it.provider.equals(provider, ignoreCase = true) && it.providerItemId == providerItemId }

        override suspend fun insert(entity: DownloadEntity): Long {
            val existing = findByProviderItem(entity.provider, entity.providerItemId)
            if (existing != null) throw android.database.sqlite.SQLiteConstraintException("Duplicate")
            val assigned = if (entity.id == 0L) nextId++ else entity.id
            rows.value = rows.value + entity.copy(id = assigned)
            return assigned
        }

        override suspend fun upsert(entity: DownloadEntity): Long {
            val current = rows.value.toMutableList()
            val idx = current.indexOfFirst { it.id == entity.id && entity.id != 0L }
            return if (idx >= 0) {
                current[idx] = entity
                rows.value = current
                entity.id
            } else {
                insert(entity)
            }
        }

        override suspend fun updateStatus(id: Long, status: String, updatedAt: Long) {
            rows.value = rows.value.map { if (it.id == id) it.copy(status = status, updatedAt = updatedAt) else it }
        }

        override suspend fun updateProgress(id: Long, status: String, progress: Int, downloadedBytes: Long, totalBytes: Long?, updatedAt: Long) {
            rows.value = rows.value.map {
                if (it.id == id) it.copy(status = status, progress = progress, downloadedBytes = downloadedBytes, totalBytes = totalBytes, updatedAt = updatedAt) else it
            }
        }

        override suspend fun updateFailed(id: Long, status: String, error: String?, updatedAt: Long) {
            rows.value = rows.value.map { if (it.id == id) it.copy(status = status, errorMessage = error, updatedAt = updatedAt) else it }
        }

        override suspend fun updateCompleted(
            id: Long,
            status: String,
            path: String?,
            localAudioUri: String?,
            localArtworkUri: String?,
            isDownloaded: Boolean,
            totalBytes: Long?,
            updatedAt: Long
        ) {
            rows.value = rows.value.map {
                if (it.id == id) it.copy(
                    status = status, destinationPath = path, localAudioUri = localAudioUri,
                    localArtworkUri = localArtworkUri, isDownloaded = isDownloaded,
                    progress = 100, downloadedBytes = totalBytes ?: 0L, totalBytes = totalBytes, updatedAt = updatedAt
                ) else it
            }
        }

        override suspend fun delete(id: Long) {
            rows.value = rows.value.filterNot { it.id == id }
        }

        override suspend fun clearAll() {
            rows.value = emptyList()
        }

        override suspend fun count(): Int = rows.value.size

        override suspend fun getByStatuses(statuses: List<String>): List<DownloadEntity> =
            rows.value.filter { it.status in statuses }
    }

    private fun studioTrack(
        providerId: String,
        id: String,
        title: String = "Midnight Echo",
        artist: String = "Luna Vale",
        album: String? = "Starlight",
        durationMs: Long = 200_000L,
        isrc: String? = null,
        extra: Map<String, String> = emptyMap()
    ) = ProviderTrack(
        providerId = providerId,
        providerTrackId = id,
        title = title,
        artist = artist,
        album = album,
        durationMs = durationMs,
        isrc = isrc,
        extra = extra
    )

    // 1. Direct source available -> fallback MUST NOT be invoked
    @Test
    fun directSourceAvailable_doesNotInvokeFallback() = runTest {
        val ytm = FakeMusicProvider(
            providerId = "ytm",
            downloadCapHandler = {
                DownloadCapability.Downloadable("ytm:${it.providerTrackId}", "Luna Vale - Midnight Echo.webm")
            }
        )
        val jiosaavn = FakeMusicProvider(
            providerId = "jiosaavn",
            searchHandler = { _, _ -> Result.Success(listOf(studioTrack("jiosaavn", "js1"))) },
            downloadCapHandler = { DownloadCapability.Downloadable("https://jio.test/js1.m4a", "Luna Vale - Midnight Echo.m4a") }
        )

        val source = ProviderDownloadSource(listOf(ytm, jiosaavn))
        val res = source.resolveCapabilityWithDetails(
            DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale", durationMs = 200_000L)
        )

        assertThat(res.capability).isInstanceOf(DownloadCapability.Downloadable::class.java)
        assertThat((res.capability as DownloadCapability.Downloadable).sourceUrl).isEqualTo("ytm:yt1")
        assertThat(res.searchedAlternates).isFalse()
        assertThat(jiosaavn.searchCalls.get()).isEqualTo(0)
    }

    // 2. Direct source unavailable -> fallback finds exact alternate recording
    @Test
    fun directSourceUnavailable_fallsBackToExactAlternateMatch() = runTest {
        val ytm = FakeMusicProvider(providerId = "ytm", downloadCapHandler = { DownloadCapability.NotDownloadable })
        val jiosaavn = FakeMusicProvider(
            providerId = "jiosaavn",
            searchHandler = { _, _ -> Result.Success(listOf(studioTrack("jiosaavn", "js_exact"))) },
            downloadCapHandler = { DownloadCapability.Downloadable("https://jio.test/exact.m4a", "Luna Vale - Midnight Echo.m4a") }
        )

        val statusMessages = mutableListOf<String>()
        val source = ProviderDownloadSource(listOf(ytm, jiosaavn))
        val res = source.resolveCapabilityWithDetails(
            item = DiscoveryItem("ytm", "yt_locked", "Midnight Echo", "Luna Vale", album = "Starlight", durationMs = 200_000L),
            onStatusUpdate = { statusMessages.add(it) }
        )

        assertThat(statusMessages.first()).contains("searching alternate providers")
        assertThat(res.searchedAlternates).isTrue()
        assertThat(res.fallbackSourceProvider).isEqualTo("jiosaavn")
        assertThat(res.fallbackSourceTrackId).isEqualTo("js_exact")
        assertThat(res.userMessage).contains("JioSaavn")
        val downloadable = res.capability as DownloadCapability.Downloadable
        assertThat(downloadable.sourceUrl).isEqualTo("https://jio.test/exact.m4a")
        assertThat(downloadable.isFallback).isTrue()
        assertThat(downloadable.sourceProvider).isEqualTo("jiosaavn")
        assertThat(downloadable.sourceTrackId).isEqualTo("js_exact")
    }

    // 3. Best candidate selected among multiple results (ISRC wins deterministically)
    @Test
    fun multipleCandidates_prefersExactIsrcMatchDeterministically() = runTest {
        val matcher = RecordingIdentityMatcher()
        val resolver = AuthorizedDownloadFallbackResolver(
            providers = listOf(
                FakeMusicProvider(
                    providerId = "jiosaavn",
                    searchHandler = { _, _ ->
                        Result.Success(
                            listOf(
                                studioTrack("jiosaavn", "js_no_isrc", album = "Other Album", durationMs = 206_000L),
                                studioTrack("jiosaavn", "js_isrc", isrc = "USRC12345678", durationMs = 200_000L)
                            )
                        )
                    },
                    downloadCapHandler = {
                        DownloadCapability.Downloadable("https://jio.test/${it.providerTrackId}.m4a", "Luna Vale - Midnight Echo.m4a")
                    }
                )
            ),
            matcher = matcher
        )

        val outcome = resolver.findDownloadableFallback(
            item = DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale", durationMs = 200_000L, isrc = "USRC12345678"),
            failedProviderId = "ytm"
        ) as FallbackResolutionOutcome.Found

        assertThat(outcome.sourceTrackId).isEqualTo("js_isrc")
        assertThat(outcome.isrcMatched).isTrue()
    }

    // 4-8. Strict recording mismatch rejections
    @Test
    fun rejectsSimilarTitleDifferentArtist_durationMismatch_live_remix_cover_karaoke() = runTest {
        val resolver = AuthorizedDownloadFallbackResolver(
            providers = listOf(
                FakeMusicProvider(
                    providerId = "jiosaavn",
                    searchHandler = { _, _ ->
                        Result.Success(
                            listOf(
                                studioTrack("jiosaavn", "wrong_artist", title = "Midnight Echo", artist = "Completely Different Band"),
                                studioTrack("jiosaavn", "bad_dur", durationMs = 260_000L), // +60s mismatch
                                studioTrack("jiosaavn", "live_ver", title = "Midnight Echo (Live at Wembley)"),
                                studioTrack("jiosaavn", "remix_ver", title = "Midnight Echo (DJ Spark Remix)"),
                                studioTrack("jiosaavn", "cover_ver", title = "Midnight Echo (Piano Cover)"),
                                studioTrack("jiosaavn", "karaoke_ver", title = "Midnight Echo (Karaoke Version)")
                            )
                        )
                    },
                    downloadCapHandler = {
                        DownloadCapability.Downloadable("https://jio.test/${it.providerTrackId}.m4a", "bad.m4a")
                    }
                )
            )
        )

        val outcome = resolver.findDownloadableFallback(
            item = DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale", album = "Starlight", durationMs = 200_000L),
            failedProviderId = "ytm"
        ) as FallbackResolutionOutcome.NoMatch

        assertThat(outcome.reason).isEqualTo(FallbackFailureReason.NO_ACCURATE_MATCH)
        assertThat(outcome.userMessage).contains("No matching recording")
    }

    // 9. No alternate providers available
    @Test
    fun noAlternateProviders_returnsNoAlternateProviders() = runTest {
        val resolver = AuthorizedDownloadFallbackResolver(
            providers = listOf(FakeMusicProvider("ytm"))
        )
        val outcome = resolver.findDownloadableFallback(
            item = DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale"),
            failedProviderId = "ytm"
        ) as FallbackResolutionOutcome.NoMatch

        assertThat(outcome.reason).isEqualTo(FallbackFailureReason.NO_ALTERNATE_PROVIDERS)
    }

    // 10. All alternate provider searches fail
    @Test
    fun alternateSearchFailure_returnsAllAlternatesFailed() = runTest {
        val resolver = AuthorizedDownloadFallbackResolver(
            providers = listOf(
                FakeMusicProvider("jiosaavn", searchHandler = { _, _ -> Result.Error(IOException("timeout")) }),
                FakeMusicProvider("audius", searchHandler = { _, _ -> throw IOException("connection reset") })
            )
        )
        val outcome = resolver.findDownloadableFallback(
            item = DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale"),
            failedProviderId = "ytm"
        ) as FallbackResolutionOutcome.NoMatch

        assertThat(outcome.reason).isEqualTo(FallbackFailureReason.ALL_ALTERNATES_FAILED)
    }

    // 11. Rate limiting classified accurately
    @Test
    fun alternateRateLimited_returnsRateLimitedReason() = runTest {
        val resolver = AuthorizedDownloadFallbackResolver(
            providers = listOf(
                FakeMusicProvider("jiosaavn", searchHandler = { _, _ -> Result.Error(IOException("HTTP 429 Too Many Requests")) })
            )
        )
        val outcome = resolver.findDownloadableFallback(
            item = DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale"),
            failedProviderId = "ytm"
        ) as FallbackResolutionOutcome.NoMatch

        assertThat(outcome.reason).isEqualTo(FallbackFailureReason.RATE_LIMITED)
        assertThat(outcome.rateLimitedProviders).containsExactly("jiosaavn")
        assertThat(outcome.userMessage).contains("rate-limited")
    }

    // 12 & 13. Matching candidate not downloadable or capability resolution throws
    @Test
    fun matchingCandidateNotDownloadableOrThrows_returnsNoDownloadableAlternate() = runTest {
        val resolver = AuthorizedDownloadFallbackResolver(
            providers = listOf(
                FakeMusicProvider(
                    providerId = "jiosaavn",
                    searchHandler = { _, _ -> Result.Success(listOf(studioTrack("jiosaavn", "js1"))) },
                    downloadCapHandler = { DownloadCapability.NotDownloadable }
                ),
                FakeMusicProvider(
                    providerId = "audius",
                    searchHandler = { _, _ -> Result.Success(listOf(studioTrack("audius", "au1"))) },
                    downloadCapHandler = { throw IOException("upstream failure") }
                )
            )
        )
        val outcome = resolver.findDownloadableFallback(
            item = DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale", durationMs = 200_000L),
            failedProviderId = "ytm"
        ) as FallbackResolutionOutcome.NoMatch

        assertThat(outcome.reason).isEqualTo(FallbackFailureReason.NO_DOWNLOADABLE_ALTERNATE)
        assertThat(outcome.matchedCandidateCount).isEqualTo(2)
    }

    // 14, 15, 17, 18. Repository integration: canonical identity preserved, source provenance sidecar persisted,
    // deduped, headers forwarded, cleaned up on remove.
    @Test
    fun repositoryEnqueueFallback_preservesCanonicalIdentity_recordsProvenance_forwardsHeaders_preventsDuplicates() = runTest(testDispatcher) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dao = InMemoryDownloadDao()
        val workManager = Mockito.mock(WorkManager::class.java)
        val requestCaptor = argumentCaptor<OneTimeWorkRequest>()

        val ytm = FakeMusicProvider(providerId = "ytm", downloadCapHandler = { DownloadCapability.NotDownloadable })
        val ccMixter = FakeMusicProvider(
            providerId = "ccmixter",
            searchHandler = { _, _ -> Result.Success(listOf(studioTrack("ccmixter", "cc_42"))) },
            downloadCapHandler = {
                DownloadCapability.Downloadable(
                    sourceUrl = "https://ccmixter.org/content/audio/cc_42.mp3",
                    fileName = "Luna Vale - Midnight Echo.mp3",
                    requestHeaders = mapOf("Referer" to "https://ccmixter.org/")
                )
            }
        )
        val source = ProviderDownloadSource(listOf(ytm, ccMixter))
        val repo = DownloadRepositoryImpl(dao, source, context, workManager, testDispatcher)

        val requestedItem = DiscoveryItem(
            provider = "ytm",
            providerItemId = "yt_orig_9",
            title = "Midnight Echo",
            artist = "Luna Vale",
            album = "Starlight",
            durationMs = 200_000L,
            artworkUrl = "https://img.example/yt_orig_9.jpg"
        )

        val firstId = repo.enqueue(requestedItem)
        val secondId = repo.enqueue(requestedItem)
        assertThat(secondId).isEqualTo(firstId)
        assertThat(dao.count()).isEqualTo(1)

        // Canonical identity preserved in Room row
        val entity = dao.getById(firstId)!!
        assertThat(entity.provider).isEqualTo("ytm")
        assertThat(entity.providerItemId).isEqualTo("yt_orig_9")
        assertThat(entity.artworkUrl).isEqualTo("https://img.example/yt_orig_9.jpg")
        assertThat(entity.sourceUrl).isEqualTo("https://ccmixter.org/content/audio/cc_42.mp3")

        // Source provenance exposed in domain model without Room migration
        val domain = repo.observeDownload(firstId).first()!!
        assertThat(domain.provider).isEqualTo("ytm")
        assertThat(domain.sourceProvider).isEqualTo("ccmixter")
        assertThat(domain.sourceTrackId).isEqualTo("cc_42")
        assertThat(domain.isFallbackSource).isTrue()

        // Optional provider headers forwarded to WorkManager
        verify(workManager).enqueueUniqueWork(any<String>(), any<androidx.work.ExistingWorkPolicy>(), requestCaptor.capture())
        val headersJson = requestCaptor.firstValue.workSpec.input.getString(DownloadWorker.KEY_REQUEST_HEADERS_JSON)
        assertThat(headersJson).contains("ccmixter.org")

        // Cleanup deletes sourceMetaFile sidecar
        val pkg = DownloadPackage.fromAudioFile(File(entity.destinationPath!!))
        assertThat(pkg.sourceMetaFile.exists()).isTrue()
        repo.remove(firstId)
        assertThat(pkg.sourceMetaFile.exists()).isFalse()
    }

    // 16. Cancellation stops fallback promptly
    @Test
    fun cancellationDuringFallback_propagatesCancellationException() = runTest {
        val resolver = AuthorizedDownloadFallbackResolver(
            providers = listOf(
                FakeMusicProvider(
                    providerId = "jiosaavn",
                    searchHandler = { _, _ -> throw CancellationException("User cancelled") }
                )
            )
        )

        var caughtCancellation = false
        try {
            resolver.findDownloadableFallback(
                item = DiscoveryItem("ytm", "yt1", "Midnight Echo", "Luna Vale"),
                failedProviderId = "ytm"
            )
        } catch (_: CancellationException) {
            caughtCancellation = true
        }
        assertThat(caughtCancellation).isTrue()
    }

    // 19. SongDownloadHelper surfaces DownloadUnavailableException message
    @Test
    fun songDownloadHelper_surfacesHonestFallbackFailureMessage() = runTest {
        val repo = Mockito.mock(DownloadRepository::class.java)
        whenever(repo.enqueue(any())).thenThrow(
            DownloadUnavailableException("Original provider unavailable. No matching recording was found on alternate providers.")
        )
        val helper = SongDownloadHelper(ObserveDownloadsUseCase(repo), EnqueueDownloadUseCase(repo))
        val res = helper.downloadDiscoveryItemWithResult(DiscoveryItem("ytm", "yt1", "Song", "Artist"))

        assertThat(res.started).isFalse()
        assertThat(res.errorMessage).isEqualTo("Original provider unavailable. No matching recording was found on alternate providers.")
    }

    // 20. DiscoverViewModel emits concise fallback source status message
    @Test
    fun discoverViewModel_emitsFallbackStatusMessage_whenUsingAlternateSource() = runTest(testDispatcher) {
        val downloadRepo = Mockito.mock(DownloadRepository::class.java)
        whenever(downloadRepo.observeDownloads()).thenReturn(MutableStateFlow(emptyList()))
        whenever(downloadRepo.getDownloadCapability(any())).thenReturn(
            DownloadCapability.Downloadable(
                sourceUrl = "https://jio.test/a.m4a",
                fileName = "Artist - Song.m4a",
                sourceProvider = "jiosaavn",
                sourceTrackId = "js1",
                isFallback = true
            )
        )
        whenever(downloadRepo.enqueue(any())).thenReturn(1L)

        val capRepo = object : PlaybackCapabilityRepository {
            override suspend fun getPlaybackCapability(item: DiscoveryItem) = PlaybackCapability.NotPlayable
        }
        val discoveryRepo = Mockito.mock(DiscoveryRepository::class.java)
        val playbackController = Mockito.mock(PlaybackController::class.java)
        whenever(playbackController.playbackState).thenReturn(MutableStateFlow(com.arclune.domain.model.PlaybackState()))
        val savedTracks = Mockito.mock(com.arclune.data.sources.SavedProviderTrackDataSource::class.java)
        val musicRepo = Mockito.mock(MusicRepository::class.java)
        whenever(musicRepo.getPlaylists()).thenReturn(flowOf(emptyList()))

        val vm = DiscoverViewModel(
            searchDiscoveryUseCase = SearchDiscoveryUseCase(discoveryRepo, defaultDispatcher = testDispatcher),
            getDownloadCapabilityUseCase = GetDownloadCapabilityUseCase(downloadRepo),
            getPlaybackCapabilityUseCase = GetPlaybackCapabilityUseCase(capRepo),
            enqueueDownloadUseCase = EnqueueDownloadUseCase(downloadRepo),
            playbackController = playbackController,
            savedTrackDataSource = savedTracks,
            providers = emptyList(),
            addSongToPlaylistUseCase = AddSongToPlaylistUseCase(musicRepo),
            removeSongFromPlaylistUseCase = RemoveSongFromPlaylistUseCase(musicRepo),
            getPlaylistsUseCase = GetPlaylistsUseCase(musicRepo),
            createPlaylistUseCase = CreatePlaylistUseCase(musicRepo),
            addProviderTrackToPlaylistUseCase = AddProviderTrackToPlaylistUseCase(savedTracks, musicRepo),
            favoriteProviderTrackUseCase = FavoriteProviderTrackUseCase(savedTracks, musicRepo),
            musicRepository = musicRepo,
            playSongUseCase = PlaySongUseCase(playbackController),
            resolutionCoordinator = null,
            catalogRepository = null,
            discoveryRepository = discoveryRepo,
            savedStateHandle = androidx.lifecycle.SavedStateHandle(),
            getDiscoverFeedUseCase = null,
            observeDownloadsUseCase = ObserveDownloadsUseCase(downloadRepo),
            marker = Unit
        )

        vm.enqueue(DiscoveryItem("ytm", "yt1", "Song", "Artist"))
        advanceUntilIdle()

        assertThat(vm.uiState.value.downloadStatusMessage).contains("verified match")
        assertThat(vm.uiState.value.downloadErrorMessage).isNull()
    }

    // 21 & 22. mp3pm stays blocked; iTunes preview item falls back to verified downloadable alternate
    @Test
    fun mp3pmRemainsBlocked_whileItunesPreviewFallsBackToVerifiedAlternate() = runTest {
        val jiosaavn = FakeMusicProvider(
            providerId = "jiosaavn",
            searchHandler = { _, _ -> Result.Success(listOf(studioTrack("jiosaavn", "js_it"))) },
            downloadCapHandler = { DownloadCapability.Downloadable("https://jio.test/js_it.m4a", "Luna Vale - Midnight Echo.m4a") }
        )
        val source = ProviderDownloadSource(listOf(jiosaavn))

        val mp3pmRes = source.resolveCapabilityWithDetails(
            DiscoveryItem("mp3pm", "m1", "Midnight Echo", "Luna Vale")
        )
        assertThat(mp3pmRes.capability).isEqualTo(DownloadCapability.NotDownloadable)
        assertThat(jiosaavn.searchCalls.get()).isEqualTo(0)

        val itunesRes = source.resolveCapabilityWithDetails(
            DiscoveryItem(
                provider = "itunes",
                providerItemId = "it_99",
                title = "Midnight Echo",
                artist = "Luna Vale",
                album = "Starlight",
                durationMs = 30_000L, // synthetic preview duration ignored by toRecordingIdentity()
                previewUrl = "https://audio-ssl.itunes.apple.com/preview.m4a"
            )
        )
        val cap = itunesRes.capability as DownloadCapability.Downloadable
        assertThat(cap.isFallback).isTrue()
        assertThat(cap.sourceProvider).isEqualTo("jiosaavn")
        assertThat(itunesRes.fallbackSourceTrackId).isEqualTo("js_it")
    }

    // 23. NetEase VIP and Audius non-downloadable candidates skipped; concurrent calls share lock cleanly
    @Test
    fun skipsIneligibleCandidates_andSerializesConcurrentFallbackLookups() = runTest {
        val netease = FakeMusicProvider(
            providerId = "netease",
            searchHandler = { _, _ ->
                delay(20)
                Result.Success(listOf(studioTrack("netease", "ne_vip", extra = mapOf("fee" to "1"))))
            },
            downloadCapHandler = { DownloadCapability.Downloadable("https://ne.test/vip.mp3", "vip.mp3") }
        )
        val audius = FakeMusicProvider(
            providerId = "audius",
            searchHandler = { _, _ ->
                delay(20)
                Result.Success(listOf(studioTrack("audius", "au_stream_only", extra = mapOf("isDownloadable" to "false"))))
            },
            downloadCapHandler = { DownloadCapability.Downloadable("https://au.test/only.mp3", "only.mp3") }
        )
        val okProvider = FakeMusicProvider(
            providerId = "kugou",
            searchHandler = { _, _ ->
                delay(20)
                Result.Success(listOf(studioTrack("kugou", "kg_ok")))
            },
            downloadCapHandler = { DownloadCapability.Downloadable("https://kg.test/ok.mp3", "Luna Vale - Midnight Echo.mp3") }
        )

        val source = ProviderDownloadSource(listOf(netease, audius, okProvider))
        val item = DiscoveryItem("ytm", "yt_concurrent", "Midnight Echo", "Luna Vale", durationMs = 200_000L)

        val results = listOf(
            async { source.resolveCapabilityWithDetails(item) },
            async { source.resolveCapabilityWithDetails(item) }
        ).awaitAll()

        results.forEach { res ->
            val cap = res.capability as DownloadCapability.Downloadable
            assertThat(cap.sourceProvider).isEqualTo("kugou")
            assertThat(cap.sourceTrackId).isEqualTo("kg_ok")
        }
        assertThat(netease.capabilityCalls.get()).isEqualTo(0)
        assertThat(audius.capabilityCalls.get()).isEqualTo(0)
        // Second concurrent caller hit the cached Found resolution without repeating provider searches.
        assertThat(okProvider.searchCalls.get()).isEqualTo(1)
    }
}
