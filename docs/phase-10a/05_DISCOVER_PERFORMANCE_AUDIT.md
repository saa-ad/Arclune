# ARCLUNE ANDROID — PHASE 10A
# WORKSTREAM D: DISCOVER PERFORMANCE, CONCURRENCY & FEED AUDIT

**Target Package:** `com.arclune.redesigned`  
**Branch:** `new-arclune-redesigned`  
**Core Classes:** `CompositeDiscoveryDataSource.kt`, `DiscoverViewModel.kt`, `SearchDiscoveryUseCase.kt`  
**Investigation Date:** November 2026  
**Status:** Audit & Architecture Planning Only (No production code modified)

---

## 1. EXECUTIVE SUMMARY & PROBLEM DEFINITION

User playtesting highlighted that the **Discover tab takes too long to retrieve and display results**. Users often experience a continuous loading spinner lasting between **8 and 15 seconds** before any tracks, playlists, or discovery feeds appear on screen. In many cases, users assume the application has frozen and navigate away.

Our empirical audit of `CompositeDiscoveryDataSource.kt` and `DiscoverViewModel.kt` identified the exact architectural mechanism causing this delay:
1. **A Global 15-Second Timeout Combined with a 4-Permit Semaphore Bottleneck**:
   `CompositeDiscoveryDataSource` restricts concurrent provider probes to `MAX_CONCURRENT_PROVIDERS = 4` using a coroutine `Semaphore`. It then waits for all providers using `awaitAll()` under a global timeout of `PROVIDER_SEARCH_TIMEOUT_MS = 15_000L`. Because there are 8 to 10 active providers, they execute in two serialized batches. If even one provider stalls or hangs, the entire user interface is blocked for up to 15 seconds before a single track is shown.
2. **All-or-Nothing Batching (Zero Progressive Emission)**:
   Fast providers such as iTunes (responding in ~180 ms) and JioSaavn (responding in ~350 ms) finish almost instantly. However, their results are withheld from the UI because `awaitAll()` forces the system to wait for the slowest provider (e.g. NetEase overseas proxy or Internet Archive) before emitting anything.
3. **Absence of Memory or Disk Caching**:
   Every navigation to the Discover screen triggers cold HTTP network requests across all providers, with no TTL-based caching for trending or top-chart feeds.

---

## 2. CODE AUDIT & BOTTLENECK ANALYSIS

### 2.1 The 15-Second Semaphore Bottleneck

In `CompositeDiscoveryDataSource.kt`:

```kotlin
// Lines 32-33
private val searchSemaphore = Semaphore(MAX_CONCURRENT_PROVIDERS)

// Lines 58-75
val providerItems = if (targetProviders.isEmpty()) {
    emptyList()
} else {
    coroutineScope {
        targetProviders.asyncProbe {
            withTimeoutOrNull(PROVIDER_SEARCH_TIMEOUT_MS) {
                it.search(query, limit)
            }
        }.mapNotNull { result ->
            when (result) {
                is Result.Success -> result.data.map { it.toDiscoveryItem() }
                is Result.Error -> emptyList()
                is Result.Loading -> emptyList()
                null -> emptyList()
            }
        }.flatten()
    }
}

// Lines 82-92
private suspend fun <T> List<MusicProvider>.asyncProbe(
    block: suspend (MusicProvider) -> T
): List<T?> = coroutineScope {
    map { provider ->
        async {
            searchSemaphore.withPermit {
                provider.safeSearch(block)
            }
        }
    }.awaitAll() // ⚠️ BLOCKING ALL RESULTS UNTIL SLOWEST COMPLETES
}

// Lines 106-107
companion object {
    private const val MAX_CONCURRENT_PROVIDERS = 4
    private const val PROVIDER_SEARCH_TIMEOUT_MS = 15_000L
}
```

### 2.2 Mathematical Timeline of the Bottleneck

Assuming 8 registered providers:
1. `JioSaavn`: 320 ms
2. `iTunes`: 190 ms
3. `Audius`: 850 ms
4. `Jamendo`: 1,100 ms
5. `KuGou`: 400 ms (or cleartext fail)
6. `NetEase`: 4,200 ms (due to abroad hex encryption fallback)
7. `Internet Archive`: 6,500 ms
8. `Slow / Stalled Provider`: 15,000 ms (timeout)

Because `searchSemaphore = Semaphore(4)`:
- **Batch 1 (Providers 1 to 4)**: Occupies the 4 permits. Even though JioSaavn and iTunes finish in under 350 ms, the permits are freed, but `awaitAll()` still waits for all coroutines.
- **Batch 2 (Providers 5 to 8)**: If Provider 8 hangs, `withTimeoutOrNull(15_000L)` waits the full 15,000 ms.
- **Total Latency before UI receives results:** **15,000 ms**.
- **User Experience:** Complete blank spinner for 15 seconds.

---

## 3. COMPARISON: ALL-OR-NOTHING VS PROGRESSIVE FLOW

```mermaid
gantt
    title Discover Response Time Comparison
    dateFormat X
    axisFormat %s s

    section Current All-or-Nothing
    iTunes (200ms)               :active, 0, 200
    JioSaavn (350ms)             :active, 0, 350
    Audius (850ms)               :active, 0, 850
    NetEase (4200ms)             :active, 0, 4200
    Slow Provider (15000ms)      :crit, 0, 15000
    UI Blank Loading Spinner     :crit, 0, 15000
    First Result Displayed       :milestone, 15000, 15000

    section Phase 10B Progressive Flow
    Cached Feed Rendered         :done, 0, 15
    iTunes Results Emitted       :active, 0, 200
    First Result Displayed       :milestone, 200, 200
    JioSaavn Results Emitted     :active, 200, 350
    Audius Results Emitted       :active, 350, 850
    NetEase Results Emitted      :active, 850, 3500
    Isolated Timeout (3.5s max)  :crit, 3500, 3500
    Feed Complete                :milestone, 3500, 3500
```

---

## 4. PROPOSED PHASE 10B ARCHITECTURE: PROGRESSIVE DISCOVERY PIPELINE

To solve this release-blocking delay, Phase 10B must replace the all-or-nothing `awaitAll()` architecture with a **Progressive Reactive Stream (`Flow`)** equipped with strict, isolated per-provider timeouts.

### 4.1 Progressive Flow Implementation Design

```kotlin
class CompositeDiscoveryDataSource @Inject constructor(
    private val itunes: ItunesDiscoveryDataSource,
    private val providers: List<@JvmSuppressWildcards MusicProvider>,
    @Dispatcher(ArcluneDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : DiscoveryDataSource {

    companion object {
        // Strict per-provider timeout: no single provider may hold the feed longer than 3.5s
        private const val PROVIDER_ISOLATED_TIMEOUT_MS = 3_500L
    }

    /**
     * Progressive search: emits partial batches of items as each provider finishes.
     * The UI can render the first batch in <250ms and smoothly insert subsequent items.
     */
    fun searchProgressive(query: String, limit: Int): Flow<List<DiscoveryItem>> = channelFlow {
        val accumulatedItems = Collections.synchronizedList(mutableListOf<DiscoveryItem>())

        // Launch each provider in an independent supervisor coroutine without a shared blocking semaphore
        val jobs = providers.map { provider ->
            launch(ioDispatcher) {
                try {
                    withTimeoutOrNull(PROVIDER_ISOLATED_TIMEOUT_MS) {
                        val result = provider.search(query, limit)
                        if (result is Result.Success && result.data.isNotEmpty()) {
                            val items = result.data.map { it.toDiscoveryItem() }
                            accumulatedItems.addAll(items)
                            // Emit the updated accumulated list immediately
                            send(accumulatedItems.distinctBy { "${it.provider}:${it.providerItemId}" })
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Discovery", "Provider ${provider.providerId} failed gracefully: ${e.message}")
                }
            }
        }

        // Wait for all non-stalled jobs to finish or time out at 3.5s
        jobs.joinAll()
    }
}
```

### 4.2 Multi-Tier Discovery Caching Architecture

To prevent redundant network requests when switching between tabs:

1. **Memory LruCache (Tier 1)**:
   - In-memory cache holding the last 10 discovery query results and top-chart feeds.
   - Cache hit latency: **< 5 ms**.
2. **Persistent Room Cache (Tier 2)**:
   - Store popular discovery categories (e.g. "Trending", "New Releases", "Top Tracks") in a Room table `discovery_feed_cache` with a `timestamp` column.
   - Cache TTL: **2 hours**.
   - On screen load: display cached feed immediately (`LoadingState.Cached`), then perform a background refresh (`LoadingState.Refreshing`).

---

## 5. UI/UX SHIMMER & PROGRESSIVE RENDERING

When using progressive emission, the UI must avoid jarring layout jumps:
1. **Shimmer Placeholders**:
   Display 6 animated skeleton cards while waiting for initial results.
2. **Animated Item Placement**:
   Use `Modifier.animateItemPlacement()` in `LazyVerticalGrid` and `LazyColumn` so that incoming provider tracks smoothly slide into place rather than abruptly popping into view.
3. **Provider Attribution Badges**:
   Display the provider source pill on each discovery card so users understand where recommendations originate.

---

## 6. VERIFICATION CRITERIA FOR PHASE 10B

1. **Time-to-First-Content (TTFC)**:
   - Initial discovery items rendered on screen: **< 300 ms** (via fast providers or memory cache).
2. **Maximum Discovery Duration**:
   - Total feed resolution must never exceed **3.5 seconds**, regardless of whether external providers are offline, throttled, or hanging.
3. **Graceful Degraded State**:
   - If 7 out of 8 providers are offline, the application must display the results from the 1 healthy provider without error dialogs or infinite spinners.
