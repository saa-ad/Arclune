# ARCLUNE ANDROID — PHASE 10A
# WORKSTREAM I: PHASE 10B IMPLEMENTATION ROADMAP & ENGINEERING PLAN

**Target Package:** `com.arclune.redesigned`  
**Branch:** `new-arclune-redesigned`  
**Planned Implementation Phase:** Phase 10B  
**Investigation Date:** November 2026  
**Status:** Audit & Architecture Planning Only (No production code modified)

---

## 1. ROADMAP OVERVIEW & PRINCIPLES

Phase 10B will execute the engineering remedies identified in the Phase 10A audit. To ensure system stability and avoid regressions, implementation must proceed through **strictly prioritized, incremental work packages**.

```mermaid
flowchart TD
    subgraph WP1["Work Package 1: Core Audio Engine (P0)"]
        WP1_1["Immediate Single-Track Playback"]
        WP1_2["Asynchronous Queue Resolver"]
        WP1_3["Eliminate 2s Volume Fade-In"]
    end

    subgraph WP2["Work Package 2: Lyrics Pipeline Overhaul (P0)"]
        WP2_1["AMLL Fuzzy Query & TTML Parser"]
        WP2_2["KuGou Cleartext & NetEase Fix"]
        WP2_3["Line Gap Bug & Plain Dump Fix"]
        WP2_4["Word-Level Highlight Compose UI"]
    end

    subgraph WP3["Work Package 3: Unified Search & Parity (P1)"]
        WP3_1["Connect Catalog to SearchScreen"]
        WP3_2["Debounce 300ms & Filters"]
        WP3_3["Provider Badges & Shimmer"]
    end

    subgraph WP4["Work Package 4: Discover Progressive Flow (P1)"]
        WP4_1["channelFlow Progressive Emission"]
        WP4_2["3.5s Isolated Provider Timeout"]
        WP4_3["LruCache & Disk Feed Cache"]
    end

    subgraph WP5["Work Package 5: Library Hierarchy (P2)"]
        WP5_1["Promote Playlists to Top Shelf"]
        WP5_2["Move Downloads to LibraryTab"]
    end

    subgraph WP6["Work Package 6: Polish & Verification (P3)"]
        WP6_1["Remove 1.8s Splash Delay"]
        WP6_2["End-to-End Latency Benchmarks"]
    end

    WP1 --> WP2
    WP2 --> WP3
    WP3 --> WP4
    WP4 --> WP5
    WP5 --> WP6
```

---

## 2. DETAILED WORK PACKAGES & EXECUTION PLAN

### Work Package 1: Core Audio Engine & Latency Resolution (Priority: P0 — Release Blocker)
**Estimated Effort:** 4–6 hours  
**Affected Files:**
- `app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt`
- `app/src/main/java/com/arclune/playback/SongResolver.kt`
- `app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt`

**Specific Actions:**
1. In `PlaybackControllerImpl.kt`, extract the single tapped track (`songs[startIndex]`) and resolve only that track immediately.
2. Deliver the resolved `MediaItem` to ExoPlayer, call `prepare()` and `play()`, achieving audible sound in **< 350 ms**.
3. Launch a background coroutine on `Dispatchers.IO` to resolve neighboring queue items (`startIndex + 1`, `startIndex - 1`, etc.) asynchronously without holding `playQueueMutex`.
4. In `ArclunePlaybackService.kt`, delete or bypass `fadeInJob` linear 2,000 ms mute. Set initial player volume to `1.0f` immediately (with an optional 50 ms anti-pop micro-ramp).
5. Pre-warm `MediaController` during application initialization.

---

### Work Package 2: Lyrics Pipeline Overhaul & Word-Sync (Priority: P0 — Release Blocker)
**Estimated Effort:** 8–10 hours  
**Affected Files:**
- `app/src/main/java/com/arclune/data/lyrics/AmllLyricsProvider.kt`
- `app/src/main/java/com/arclune/data/lyrics/NetEaseLyricsProvider.kt`
- `app/src/main/java/com/arclune/data/lyrics/KuGouLyricsProvider.kt`
- `app/src/main/java/com/arclune/data/lyrics/parser/TtmlLyricsParser.kt` (New)
- `app/src/main/java/com/arclune/data/lyrics/LyricsCandidateResolver.kt`
- `app/src/main/java/com/arclune/data/repository/LyricsRepositoryImpl.kt`
- `app/src/main/java/com/arclune/ui/player/components/LyricsComponent.kt`
- `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt`
- `app/src/main/res/xml/network_security_config.xml` & `AndroidManifest.xml`

**Specific Actions:**
1. Fix AMLL search query parameter: replace `musicName`/`artistName` with `q=<encoded_query>` in `AmllLyricsProvider.kt`.
2. Add `network_security_config.xml` to allow cleartext HTTP traffic to `mobilecdn.kugou.com`.
3. In `NetEaseLyricsProvider.kt`, detect abroad encrypted hex payloads and route immediately to `/api/search/get`.
4. Implement `TtmlLyricsParser` to parse XML `<span begin="..." end="...">` syllables into `WordLyric` objects.
5. In `LyricsRepositoryImpl.kt`, prevent plain lyrics from dropping to an empty list; map them into clean structured lines.
6. In `PlayerScreen.kt`, remove the unformatted plain text scroll view fallback.
7. In `LyricsComponent.kt`, fix `findActiveLineIndex` to check `positionMs < line.endMs`, preventing stale line highlights during instrumental interludes.
8. Add syllable-level progressive text fill animation in Compose UI.

---

### Work Package 3: Unified Search Pipeline (Priority: P1 — High)
**Estimated Effort:** 4–5 hours  
**Affected Files:**
- `app/src/main/java/com/arclune/ui/search/SearchViewModel.kt`
- `app/src/main/java/com/arclune/ui/search/SearchScreen.kt`
- `app/src/main/java/com/arclune/ui/search/SearchUiState.kt`
- `app/src/main/java/com/arclune/domain/search/SearchRanker.kt`

**Specific Actions:**
1. Inject `SearchDiscoveryUseCase` into `SearchViewModel.kt`.
2. Implement 300 ms debouncing via Kotlin Coroutines `Flow.debounce(300L)` and `flatMapLatest`.
3. Emit local MediaStore/Room results immediately (<10 ms), followed by streamed remote provider results.
4. Add Compose FilterChips for providers (All, JioSaavn, NetEase, KuGou, Jamendo) and duration ranges (<3m, 3–5m, >5m).
5. Render provider source pill badges and shimmer track skeletons (`TrackRowSkeleton`).

---

### Work Package 4: Discover Progressive Flow & Caching (Priority: P1 — High)
**Estimated Effort:** 3–4 hours  
**Affected Files:**
- `app/src/main/java/com/arclune/data/discovery/CompositeDiscoveryDataSource.kt`
- `app/src/main/java/com/arclune/ui/discover/DiscoverViewModel.kt`
- `app/src/main/java/com/arclune/data/db/ArcluneDatabase.kt`

**Specific Actions:**
1. Replace `searchSemaphore = Semaphore(4)` and `awaitAll()` with a progressive `channelFlow`.
2. Reduce provider timeout from 15,000 ms to **3,500 ms** isolated per provider.
3. Emit partial discovery batches as each provider finishes, allowing initial results to render in <300 ms.
4. Introduce a 2-hour Room disk cache and memory LruCache for trending feeds.

---

### Work Package 5: Library Hierarchy Refactoring (Priority: P2 — Medium)
**Estimated Effort:** 2–3 hours  
**Affected Files:**
- `app/src/main/java/com/arclune/ui/library/LibraryScreen.kt`
- `app/src/main/java/com/arclune/ui/library/LibraryUiState.kt`

**Specific Actions:**
1. In `LibraryScreen.kt`, swap the top card shelf: replace "Downloads" card with "Playlists" card.
2. In `LibraryUiState.kt`, update `LibraryTab` enum to: `DOWNLOADS`, `SONGS`, `ALBUMS`, `ARTISTS`.
3. In `LibraryScreen.kt`, embed the offline downloaded tracks view directly within the `DOWNLOADS` tab.
4. Verify zero database migrations needed.

---

### Work Package 6: Polish, Performance & Verification (Priority: P3 — Polish)
**Estimated Effort:** 2–3 hours  
**Affected Files:**
- `app/src/main/java/com/arclune/MainActivity.kt`
- `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt`

**Specific Actions:**
1. Reduce splash screen animation delay from 1,800 ms to 300 ms.
2. Replace GPU-heavy runtime backdrop blur on Mali GPUs with pre-rendered blurred bitmaps via Coil.
3. Execute the full automated test suite (`./gradlew testDebugUnitTest`).
4. Run live Waydroid latency benchmark verifying tap-to-audio < 500 ms.

---

## 3. RISK MANAGEMENT & ROLLBACK STRATEGIES

| Risk | Likelihood | Impact | Mitigation Strategy |
|---|---|---|---|
| **Background queue resolution race condition** | Medium | Medium | Use atomic state updates in `QueueManager`; isolate background jobs with `SupervisorJob`. |
| **Provider API structural change (e.g. JioSaavn / NetEase)** | Low | High | Each provider is isolated behind `MusicProvider` interface with try-catch fallback to next provider. |
| **Compose recomposition thrashing during word-sync** | Medium | Medium | Wrap word-sync progress in `derivedStateOf` and use `graphicsLayer` alpha/clipping to prevent full-tree recomposition. |
| **Database corruption during Library tab change** | None | Critical | Confirmed zero database schema changes required. |

---

## 4. DEFINITION OF DONE FOR PHASE 10B

1. **Playback Latency**: Tap-to-audible-audio is empirically verified **< 500 ms** on Waydroid and physical device.
2. **Audio Audibility**: First beat of audio is immediately clear without a 2-second volume ramp.
3. **Lyrics Synchronization**: Word-level TTML timing renders smoothly for supported tracks; plain lyrics render cleanly formatted without raw dumping.
4. **Search Parity**: Bottom navigation Search tab returns unified local and online results with 300 ms debounce and provider badges.
5. **Discover Responsiveness**: Discover feed displays first content in **< 350 ms** and never exceeds 3.5s total loading.
6. **Library Hierarchy**: Top shelf contains Favorites and Playlists; Downloads resides as a first-class content tab.
7. **Regression Guarantee**: All existing unit tests pass cleanly without regressions.
