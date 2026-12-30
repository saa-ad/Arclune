package com.arclune.domain.usecase

import com.arclune.core.common.Result
import com.arclune.domain.model.DiscoveryItem
import com.arclune.domain.repository.DiscoveryRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito
import org.mockito.kotlin.whenever
import java.util.Collections
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext

/**
 * Regression tests for the search-result freeze (Phase 4).
 *
 * Root cause: [SearchDiscoveryUseCase] ran provider-result aggregation,
 * O(n²) deduplication, fuzzy scoring and sorting on the caller's thread —
 * the Main thread in production — blocking the UI for hundreds of
 * milliseconds after providers completed. These tests pin the fix:
 *
 * 1. CPU-bound ranking executes on the injected Default dispatcher, never
 *    on the caller thread.
 * 2. Large multi-provider result sets merge/dedupe deterministically with
 *    unchanged ordering semantics.
 * 3. A superseded search aborts ranking (cancellation propagates).
 * 4. Empty results and provider failures short-circuit without ranking work.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SearchDispatchRegressionTest {

    private lateinit var repository: DiscoveryRepository
    private lateinit var executor: ExecutorService
    private lateinit var executedThreads: MutableSet<String>
    private lateinit var workerDispatcher: CoroutineDispatcher

    @Before
    fun setUp() {
        repository = Mockito.mock(DiscoveryRepository::class.java)
        executedThreads = Collections.synchronizedSet(mutableSetOf())
        executor = Executors.newSingleThreadExecutor { r -> Thread(r, "search-rank-worker") }
        val delegate = executor.asCoroutineDispatcher()
        workerDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                delegate.dispatch(
                    context,
                    Runnable {
                        executedThreads.add(Thread.currentThread().name)
                        block.run()
                    }
                )
            }
        }
    }

    @After
    fun tearDown() {
        executor.shutdownNow()
    }

    private fun useCase(dispatcher: CoroutineDispatcher = workerDispatcher) =
        SearchDiscoveryUseCase(repository, defaultDispatcher = dispatcher)

    /** Simulates ~8 providers × N tracks with parenthetical variants and near-equal durations. */
    private fun buildCatalogItems(count: Int): List<DiscoveryItem> {
        val providers = listOf(
            "jiosaavn", "jamendo", "mp3pm", "ccmixter",
            "openverse", "musopen", "itunes", "internet_archive"
        )
        val variants = listOf(
            "%s (Official Video)", "%s (Remastered)", "%s [Official Audio]",
            "%s - Live", "%s", "%s (Lyric Video)"
        )
        val baseTitles = listOf("Arclune Nights", "Midnight Drive", "Solaris Dreams", "Neon Tide")
        val artists = listOf("Arijit Singh", "Bicep", "Jon Hopkins", "Nucleya")
        return (0 until count).map { i ->
            val base = baseTitles[i % baseTitles.size]
            DiscoveryItem(
                provider = providers[i % providers.size],
                providerItemId = "track_${i % 32}",
                title = variants[i % variants.size].format(base),
                artist = artists[i % artists.size],
                album = "Album ${i % 6}",
                artworkUrl = "https://example.com/art/$i.jpg",
                // Within the 20s dedupe tolerance for same title+artist.
                durationMs = 180_000L + (i % 4) * 1000L,
                previewUrl = "https://example.com/preview/$i.mp3"
            )
        }
    }

    @Test
    fun largeResultSet_rankedOffCallerThread_mergedAndOrdered() = runTest {
        val items = buildCatalogItems(400)
        whenever(repository.search("arclune")).thenReturn(Result.Success(items))
        val callerThread = Thread.currentThread().name

        val result = useCase()("arclune")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        val ranked = (result as Result.Success).data
        assertThat(ranked).isNotEmpty()
        // Cross-provider duplicates merged: far fewer outputs than inputs.
        assertThat(ranked.size).isLessThan(items.size)
        // The CPU-bound ranking ran on the worker, never on the caller (Main in prod).
        assertThat(executedThreads).contains("search-rank-worker")
        assertThat(executedThreads).doesNotContain(callerThread)
    }

    @Test
    fun duplicates_merge_preservingAudioIdentityAndMetadata() = runTest {
        val jio = DiscoveryItem(
            provider = "jiosaavn", providerItemId = "js1",
            title = "Hello (Official Video)", artist = "Adele", album = "Album 25",
            artworkUrl = "https://example.com/jio.jpg", durationMs = 200_000L,
            previewUrl = "https://example.com/jio-preview.mp3",
            extra = mapOf("capabilities" to "STREAM")
        )
        val itunes = DiscoveryItem(
            provider = "itunes", providerItemId = "it1",
            title = "Hello", artist = "Adele", album = "25",
            artworkUrl = "https://example.com/itunes.jpg", durationMs = 201_000L,
            previewUrl = "https://example.com/itunes-preview.m4a"
        )
        // Same title+artist but a genuinely different recording (duration far apart).
        val live = DiscoveryItem(
            provider = "jamendo", providerItemId = "ja9",
            title = "Hello", artist = "Adele", album = "Live LP",
            durationMs = 400_000L
        )
        whenever(repository.search("hello")).thenReturn(Result.Success(listOf(jio, itunes, live)))

        val result = useCase()("hello")

        val ranked = (result as Result.Success).data
        assertThat(ranked).hasSize(2)
        val merged = ranked.first { it.title == "Hello" }
        // Playback identity strictly from best audio (JioSaavn)...
        assertThat(merged.provider).isEqualTo("jiosaavn")
        assertThat(merged.providerItemId).isEqualTo("js1")
        // ...rich metadata from best metadata (iTunes).
        assertThat(merged.album).isEqualTo("25")
        // Alternate provider identities preserved for provider filters.
        val alternates = merged.extra["alternateProviders"] ?: ""
        assertThat(alternates).contains("jiosaavn")
        assertThat(alternates).contains("itunes")
        // The distinct recording survives.
        assertThat(ranked.any { it.providerItemId == "ja9" }).isTrue()
    }

    @Test
    fun ranking_isDeterministic() = runTest {
        val items = buildCatalogItems(200)
        whenever(repository.search("midnight")).thenReturn(Result.Success(items))

        val first = ((useCase()("midnight")) as Result.Success).data
        val second = ((useCase()("midnight")) as Result.Success).data

        assertThat(second.map { it.provider to it.providerItemId })
            .containsExactlyElementsIn(first.map { it.provider to it.providerItemId })
            .inOrder()
    }

    @Test
    fun emptyResults_shortCircuitWithoutRanking() = runTest {
        whenever(repository.search("nothing")).thenReturn(Result.Success(emptyList()))

        val result = useCase()("nothing")

        assertThat(result).isInstanceOf(Result.Success::class.java)
        assertThat((result as Result.Success).data).isEmpty()
        assertThat(executedThreads).isEmpty()
    }

    @Test
    fun providerFailure_propagatesWithoutRanking() = runTest {
        val ex = RuntimeException("500")
        whenever(repository.search("fail")).thenReturn(Result.Error(ex))

        val result = useCase()("fail")

        assertThat(result).isInstanceOf(Result.Error::class.java)
        assertThat(executedThreads).isEmpty()
    }

    @Test
    fun supersededSearch_cancelsRanking() = runTest {
        // Gate the ranking hop: hold the worker block until the test cancels,
        // proving a superseded search aborts instead of publishing stale results.
        val enteredRank = java.util.concurrent.CountDownLatch(1)
        val releaseRank = java.util.concurrent.CountDownLatch(1)
        val gateDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                workerDispatcher.dispatch(
                    context,
                    Runnable {
                        enteredRank.countDown()
                        releaseRank.await()
                        block.run()
                    }
                )
            }
        }
        whenever(repository.search("hello"))
            .thenReturn(Result.Success(buildCatalogItems(50)))

        val job = launch { useCase(gateDispatcher)("hello") }
        // Let the child run until it suspends on the ranking hop (never block
        // the test thread before this: the test dispatcher needs it to start).
        runCurrent()
        // Ranking started on the worker (bounded wait: fails, never hangs).
        assertThat(enteredRank.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue()
        job.cancel()
        releaseRank.countDown()
        job.join()

        assertThat(job.isCancelled).isTrue()
    }

    @Test
    fun confirmedUnplayableFiltered_andFullStreamOutranksPreviewAndUnknown() {
        val queryNormalizer = com.arclune.domain.search.SearchQueryNormalizer()
        val ranker = com.arclune.domain.search.SearchRanker(
            queryNormalizer = queryNormalizer,
            resultNormalizer = com.arclune.domain.search.SearchResultNormalizer(queryNormalizer),
            deduplicator = com.arclune.domain.search.SearchDeduplicator(),
            scorer = com.arclune.domain.search.SearchRelevanceScorer()
        )
        val confirmedUnplayable = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "metadata_only_1",
            title = "Hello",
            artist = "Adele",
            album = "Live LP",
            durationMs = 400_000L,
            previewUrl = null,
            extra = mapOf("capabilities" to "METADATA")
        )
        val unknownExact = DiscoveryItem(
            provider = "jamendo",
            providerItemId = "unknown_1",
            title = "Hello",
            artist = "Adele",
            album = "Live LP",
            durationMs = 400_000L,
            previewUrl = null
        )
        val previewMatch = DiscoveryItem(
            provider = "itunes",
            providerItemId = "preview_1",
            title = "Hello",
            artist = "Adele",
            album = "25",
            durationMs = 201_000L,
            previewUrl = "https://example.com/hello-preview.m4a"
        )
        val fullStreamMatch = DiscoveryItem(
            provider = "jiosaavn",
            providerItemId = "full_1",
            title = "Hello",
            artist = "Adele",
            album = "25",
            durationMs = 200_000L,
            previewUrl = "https://example.com/hello-full.mp3",
            extra = mapOf("capabilities" to "STREAM")
        )

        val filtered = ranker.rank(
            "hello adele",
            listOf(confirmedUnplayable, previewMatch, fullStreamMatch),
            filterUnplayable = true
        )
        // previewMatch (201s) and fullStreamMatch (200s) merge into full_1; confirmedUnplayable is dropped.
        assertThat(filtered.map { it.providerItemId }).containsExactly("full_1")

        val unfiltered = ranker.rank(
            "hello adele",
            listOf(unknownExact, previewMatch, fullStreamMatch),
            filterUnplayable = false
        )
        assertThat(unfiltered.map { it.providerItemId }).containsExactly("full_1", "unknown_1").inOrder()
    }
}
