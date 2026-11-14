# ARCLUNE ANDROID — PHASE 10A
# WORKSTREAM C: SEARCH SYSTEM DEEP AUDIT & UNIFICATION BLUEPRINT

**Target Package:** `com.arclune.redesigned`  
**Branch:** `new-arclune-redesigned`  
**Reference Web Implementation:** `~/Arclune/web/src/views/SearchView.tsx`  
**Investigation Date:** November 2026  
**Status:** Audit & Architecture Planning Only (No production code modified)

---

## 1. EXECUTIVE SUMMARY & PROBLEM DEFINITION

A prominent complaint identified during playtesting of Arclune Android RC 1.0.0 is that **Search performance and result presentation are significantly inferior to Arclune Web**.

When a user taps the dedicated **Search** tab in the Android bottom navigation bar, they are presented with an input field. When they type a query (e.g., "Taylor Swift", "Daft Punk", or "Beethoven"), the screen either shows:
- **Zero results**, if the user does not happen to have local MP3/FLAC files matching that string stored on their device storage.
- A rudimentary list of local files without provider badges, duration tags, sort options, or streaming capabilities.

Meanwhile, Arclune Web (`SearchView.tsx`) delivers an expressive, fast, and multi-provider search experience featuring:
- Simultaneous unified catalog searching across 8+ providers (JioSaavn, NetEase, KuGou, Jamendo, Audius, Internet Archive, Musopen, iTunes).
- 350 ms query debouncing with active `AbortController` cancellation of obsolete in-flight network requests.
- Duration filtering (`all`, `short < 3m`, `medium 3–5m`, `long > 5m`).
- Sorting options (`relevance`, `title-asc`, `artist-asc`, `duration-asc`, `duration-desc`).
- Live provider health and status badges (`ok`, `degraded`, `down`).
- Shimmer skeletons during loading and rich contextual action menus (Play Next, Add to Queue, Add to Playlist).

The deep audit revealed that **the Android Search tab was architecturally severed from the online provider catalog**: `SearchViewModel` was wired solely to `SearchSongsUseCase` (local Room database and MediaStore), while online discovery was relegated to a secondary search bar tucked inside `DiscoverScreen`.

---

## 2. CODE AUDIT & THE DISCONNECT

### The Android Search Architecture Disconnect

```text
User Taps Bottom Nav "Search"
            │
            ▼
┌─────────────────────────┐
│     SearchScreen.kt     │
└───────────┬─────────────┘
            │
            ▼
┌─────────────────────────┐
│    SearchViewModel.kt   │
│   (Lines 120-136)       │
└───────────┬─────────────┘
            │ calls ONLY
            ▼
┌─────────────────────────┐
│   SearchSongsUseCase    │
└───────────┬─────────────┘
            │
            ▼
┌─────────────────────────────────┐
│   MusicRepository.searchSongs   │
│ (Local Room DB & MediaStore ONLY)│
└─────────────────────────────────┘
      ❌ ZERO ONLINE RESULTS
      ❌ NO MULTI-PROVIDER SEARCH
      ❌ NO DURATION FILTERS
      ❌ NO SORTING OPTIONS
```

#### Inspection of `SearchViewModel.kt` (Lines 108–137):

```kotlin
fun updateQuery(newQuery: String) {
    _uiState.update { it.copy(query = newQuery) }
    searchGeneration += 1
    val generation = searchGeneration
    searchJob?.cancel()

    if (newQuery.isBlank()) {
        _uiState.update { it.copy(results = emptyList(), isSearching = false) }
        return
    }

    searchJob = viewModelScope.launch {
        _uiState.update { it.copy(isSearching = true) }
        try {
            // BUG: Calls searchSongsUseCase which queries Room/MediaStore ONLY!
            val results = searchSongsUseCase(newQuery).first()
            if (generation != searchGeneration) return@launch
            _uiState.update { it.copy(results = results, isSearching = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (generation != searchGeneration) return@launch
            _uiState.update { it.copy(results = emptyList(), isSearching = false) }
        }
    }
}
```

#### Inspection of `SearchSongsUseCase.kt` (Lines 8–12):

```kotlin
class SearchSongsUseCase @Inject constructor(
    private val musicRepository: MusicRepository
) {
    operator fun invoke(query: String): Flow<List<Song>> = musicRepository.searchSongs(query)
}
```

`MusicRepository.searchSongs` performs a local SQLite `LIKE %query%` on the Room database and queries Android's `MediaStore.Audio.Media`. It has no knowledge of external providers or remote catalogs.

### The Fragmented Online Search in `DiscoverScreen`

Online catalog search was separately built inside `SearchDiscoveryUseCase.kt` and consumed exclusively by `DiscoverViewModel.kt`. This created a fragmented user experience:
1. Users expect the **Search** tab to search for music globally.
2. In the Search tab, users find nothing unless they already own the MP3 file locally.
3. Users only get online music if they navigate to **Discover** and use the search bar embedded inside that feed.

---

## 3. FEATURE PARITY COMPARISON: WEB VS ANDROID

| Capability | Arclune Web (`SearchView.tsx`) | Arclune Android RC 1.0.0 (`SearchScreen.kt`) | Recommended Phase 10B Unified Android Search |
|---|---|---|---|
| **Scope** | Unified Online (8+ providers) + Local | Local MediaStore/Room DB only | **Unified Local + Online Streaming Catalog** |
| **Debounce** | 350 ms debounced via `useEffect` | Debounced per character via `searchJob?.cancel()` | **300 ms debounced via `Flow.debounce` & `flatMapLatest`** |
| **Request Cancellation** | Native `AbortController.abort()` | Coroutine `Job.cancel()` | **Coroutine cancellation + OkHttp Call cancellation** |
| **Provider Filtering** | Dropdown with 9 options | None (no providers available) | **Horizontally scrollable Compose FilterChips** |
| **Duration Filtering** | Short (<3m), Medium (3–5m), Long (>5m) | None | **FilterChip toggle for duration ranges** |
| **Sorting** | Relevance, Title, Artist, Duration | Fixed by SQLite query order | **Sort dropdown (Relevance, Title, Duration)** |
| **Provider Badging** | Color-coded badges per provider | None | **Provider badges on track cards (e.g. JioSaavn, KuGou, NetEase)** |
| **Loading State** | Animated Shimmer Skeletons | Generic circular spinner | **Compose Shimmer Track Skeletons (`TrackRowSkeleton`)** |
| **Empty State** | Descriptive message + quick suggestions | Plain empty text ("No songs found") | **Rich Empty State with trending search suggestions** |

---

## 4. ARCHITECTURAL BLUEPRINT: UNIFIED ANDROID SEARCH

To match and exceed Arclune Web, Android's Search system must be redesigned in Phase 10B as a **Unified Search Pipeline**.

### 4.1 Unified Search Data Flow

```mermaid
flowchart TD
    UserQuery["User Types Query in SearchScreen"] --> Debounce["Debounce (300ms)"]
    Debounce --> Dispatcher["Search Dispatcher (SearchViewModel)"]
    
    Dispatcher -->|Local Query (Instant < 10ms)| RoomFlow["Local MusicRepository (Room + MediaStore)"]
    Dispatcher -->|Remote Query (Async < 500ms)| RemoteFlow["CompositeDiscoveryDataSource (Providers)"]
    
    RoomFlow --> Ranker["SearchRanker & Deduplicator"]
    RemoteFlow --> Ranker
    
    Ranker --> FilterSort["Duration & Provider Filter + Sorter"]
    FilterSort --> UIState["SearchUiState.Loaded (Unified Track List)"]
    UIState --> ComposeUI["SearchScreen Compose UI (With Badges & Shimmer)"]
```

### 4.2 Proposed Unified Search State Model

```kotlin
data class SearchUiState(
    val query: String = "",
    val isSearching: Boolean = false,
    val selectedProvider: String = "all", // "all", "local", "jiosaavn", "netease", "kugou", etc.
    val durationFilter: DurationFilter = DurationFilter.ALL,
    val sortOption: SearchSortOption = SearchSortOption.RELEVANCE,
    val localResults: List<Song> = emptyList(),
    val onlineResults: List<DiscoveryItem> = emptyList(),
    val unifiedResults: List<UnifiedSearchResultItem> = emptyList(),
    val error: String? = null
)

enum class DurationFilter(val label: String) {
    ALL("All Durations"),
    SHORT("< 3 min"),
    MEDIUM("3 - 5 min"),
    LONG("> 5 min")
}

enum class SearchSortOption(val label: String) {
    RELEVANCE("Relevance"),
    TITLE("Title (A-Z)"),
    ARTIST("Artist (A-Z)"),
    DURATION_ASC("Shortest first"),
    DURATION_DESC("Longest first")
}

sealed interface UnifiedSearchResultItem {
    data class LocalTrack(val song: Song) : UnifiedSearchResultItem
    data class OnlineTrack(val item: DiscoveryItem) : UnifiedSearchResultItem
    data class Header(val title: String, val count: Int) : UnifiedSearchResultItem
}
```

### 4.3 Reactive Query Pipeline in ViewModel

```kotlin
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
val searchResultsFlow = queryStateFlow
    .debounce(300L)
    .distinctUntilChanged()
    .flatMapLatest { query ->
        if (query.isBlank()) {
            flowOf(SearchUiState())
        } else {
            channelFlow {
                send(SearchUiState(query = query, isSearching = true))
                
                // 1. Emit local results immediately (<10ms)
                val localSongs = musicRepository.searchSongs(query).first()
                send(SearchUiState(query = query, isSearching = true, localResults = localSongs))

                // 2. Stream online provider results progressively
                searchDiscoveryUseCase.invokeProgressive(query).collect { onlineItems ->
                    val combined = searchRanker.mergeAndRank(localSongs, onlineItems, filter, sort)
                    send(SearchUiState(query = query, isSearching = false, unifiedResults = combined))
                }
            }
        }
    }
```

---

## 5. UI/UX SPECIFICATION FOR PHASE 10B

1. **Top Search Bar**:
   - Modern Material 3 SearchBar with trailing clear button (`X`) and active microphone/voice input capability.
2. **Filter Chip Carousel**:
   - Scrollable row directly beneath the search bar:
     - `[All Providers]` (Default)
     - `[On Device Only]` (Local)
     - `[JioSaavn]`
     - `[NetEase]`
     - `[KuGou]`
     - `[Jamendo / Audius]`
     - `[Duration: All / <3m / >5m]`
3. **Track Item Presentation**:
   - High-resolution album artwork loaded via Coil with crossfade.
   - Title and Artist with matched substring highlights (bolded query matches).
   - Right-side provider badge pill:
     - Green/Teal pill for `JioSaavn`
     - Red pill for `NetEase`
     - Blue pill for `KuGou`
     - Crimson/Grey pill for `Local Storage`
   - Duration badge (e.g. `3:42`).
   - Trailing 3-dot overflow menu: Play, Play Next, Add to Queue, Download, Add to Playlist.

---

## 6. VERIFICATION CRITERIA FOR PHASE 10B

1. **Zero-Result Elimination**:
   - Searching for popular global artists (e.g., "Adele", "Coldplay", "Arijit Singh") must return immediate, playable results even on a device with zero local MP3 files.
2. **Debounce Integrity**:
   - Rapid typing (10 keystrokes in 1 second) must trigger exactly one network search execution, avoiding network spam and device CPU thrashing.
3. **Local Result Prioritization**:
   - If a matching song exists on device storage, it must appear at the very top of the unified results with a distinct "On Device" badge and instantaneous tap-to-play latency (<100 ms).
