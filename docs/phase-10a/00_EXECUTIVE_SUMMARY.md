# ARCLUNE ANDROID — PHASE 10A
# EXECUTIVE SUMMARY & SYSTEM AUDIT MASTER REPORT

**Document ID:** `00_EXECUTIVE_SUMMARY.md`  
**Phase:** 10A — Deep System Audit, Root-Cause Investigation, Provider Research & Architectural Planning  
**Status:** Complete Audit & Architectural Blueprint. No code changes executed.  
**Target Package:** `com.arclune.redesigned` (Release candidate v1.0.0)  
**Primary Test Environments:**
- Physical Reference Device: Samsung Galaxy M21 (`SM-M215F`, Android 15, API 35, Exynos 9611, 4GB RAM)
- Container Reference Environment: Waydroid Native Container (`x86_64`, Android 13, API 33, Linux 6.6 Mesa GPU)
- Web Reference Implementation: Arclune Web (`~/Arclune/web`, React 18, Vite, TypeScript)

---

## 1. EXECUTIVE MISSION & CORE FINDINGS

Arclune Android reached release candidate compilation and signed APK generation (`1.0.0`). However, comprehensive runtime profiling and playtesting uncovered six release-blocking defect categories that degrade the user experience:

1. **Lyrics System Dysfunction:** Lyrics frequently fail to synchronize, word-level timing is rarely achieved, and the application often dumps plain unformatted text into a static scroll view.
2. **Severe Playback Initiation Latency:** Tapping a track experiences 6 to 10 seconds of silence before audible music starts.
3. **Search System Disconnect:** The dedicated Search screen only searches local MediaStore files and Room database rows, possessing zero catalog search capability, while Arclune Web provides a rich multi-provider search with duration filters and progressive ranking.
4. **Discover Performance Paralysis:** Discover screen takes 6 to 15 seconds to return results because it executes a blocking `awaitAll()` over 10 providers restricted through a 4-permit semaphore, with zero progressive rendering.
5. **Inverted Library Navigation Hierarchy:** Downloads is placed as a top-level shortcut card alongside Favorites, while Playlists is relegated to a nested content tab.
6. **Main-Thread Contention & Threading Flaws:** Frame drops (133+ skipped frames on startup), lock contentions on disk caches (`DiskLruCache.initialize` taking 1.39s), and unbounded sequential coroutine sweeps on playback queues.

Every single defect was traced through the codebase, confirmed via live logcat diagnostics on connected devices, and root-caused to specific source lines.

---

## 2. HIGH-LEVEL ROOT CAUSE CLASSIFICATION MATRIX

| Subsystem | Observed Defect | Root-Cause Classification | Primary Culprit Files & Mechanics |
|---|---|---|---|
| **Lyrics** | Dumps plain text instead of syncing | **CONFIRMED ROOT CAUSE** | [`LyricsRepositoryImpl.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/repository/LyricsRepositoryImpl.kt#L1249): `lyricsStateToLines` returns `emptyList()` for `LyricsState.Plain`, causing `LyricsPanel` in [`PlayerScreen.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2229) to dump unformatted text into a `verticalScroll` block. |
| **Lyrics** | Word-sync never triggers for online tracks | **CONFIRMED ROOT CAUSE** | 1. [`NetEaseLyricsProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/lyrics/NetEaseLyricsProvider.kt#L240): Primary search URL returns encrypted string (`"abroad": true`) which crashes JSON parsing; fallback takes 7.6s.<br>2. [`KuGouLyricsProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/lyrics/KuGouLyricsProvider.kt#L66): Uses cleartext `http://` which Android 9+ blocks.<br>3. [`AmllLyricsProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/lyrics/AmllLyricsProvider.kt#L138): Sends invalid query parameters `musicName`/`artistName` instead of `q`.<br>4. LRCLIB, YTM, OVH, JioSaavn return line-synced or plain text only. |
| **Lyrics** | 10s delay loading lyrics | **CONFIRMED ROOT CAUSE** | [`LyricsCandidateResolver.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/lyrics/LyricsCandidateResolver.kt#L55): `discoverParallel` awaits all 9 providers under an 8s timeout before ranking or returning anything. |
| **Playback** | 6-10s delay between tap and audio | **CONFIRMED ROOT CAUSE** | 1. [`PlaybackControllerImpl.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt#L500): `songResolver.resolveQueue(songs)` resolves every song in the queue sequentially over network before initializing player.<br>2. [`ArclunePlaybackService.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt#L92): `onMediaItemTransition` resets `player.volume = 0f` and ramps up over 2000ms. |
| **Search** | Android search inferior to Web | **CONFIRMED ROOT CAUSE** | [`SearchViewModel.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/search/SearchViewModel.kt#L123) only queries `SearchSongsUseCase` (`MusicRepository.searchSongs`), which searches local device files only. Online search is completely absent from SearchScreen. |
| **Discover** | Screen takes 15s to load | **CONFIRMED ROOT CAUSE** | [`CompositeDiscoveryDataSource.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/CompositeDiscoveryDataSource.kt#L32): Semaphore of 4 chokes 10 providers. `awaitAll()` blocks UI until all 10 providers finish or hit 15s timeout. Zero progressive emission. |
| **Library** | Downloads in wrong location | **CONFIRMED ROOT CAUSE** | Navigation layout in [`LibraryScreen.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/LibraryScreen.kt#L199) and [`LibraryUiState.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/LibraryUiState.kt#L8) places Downloads in top shelf and Playlists in content tab. |
| **Threading** | Choreographer frame drops (133 frames) | **CONFIRMED CONTRIBUTING FACTOR** | Coil disk cache initializes on worker thread contending with main thread; startup reconciliation runs synchronously during app load. |

---

## 3. DELIVERABLE A — ANDROID ARCHITECTURE MAP

```
┌──────────────────────────────────────────────────────────────────────────────────┐
│                             PRESENTATION LAYER (Compose)                         │
│  HomeScreen   DiscoverScreen   LibraryScreen   PlayerScreen   MaximizedLyrics    │
└──────────────────────────┬───────────────────────────────┬───────────────────────┘
                           │ StateFlow / Events            │ StateFlow / Events
┌──────────────────────────▼───────────────────────────────▼───────────────────────┐
│                                 VIEWMODEL LAYER                                  │
│   HomeViewModel      DiscoverViewModel     LibraryViewModel    MainPlayerViewModel │
│   SearchViewModel    DownloadsViewModel    PlaylistsViewModel  LyricsViewModel   │
└──────────┬───────────────────────┬───────────────────────┬───────────────────────┘
           │ UseCases              │ UseCases              │ UseCases
┌──────────▼───────────────────────▼───────────────────────▼───────────────────────┐
│                                 DOMAIN LAYER                                     │
│  PlaySongUseCase              SearchDiscoveryUseCase    GetLyricsUseCase         │
│  EnqueueDownloadUseCase       LyricsSynchronizer        LyricsCandidateRanker    │
│  Models: Song, ProviderTrack, LyricsState, SyncedLine, LyricWord, DiscoveryItem   │
└──────────┬───────────────────────┬───────────────────────┬───────────────────────┘
           │ Interfaces            │ Interfaces            │ Controls / Observes
┌──────────▼───────────────────────▼───────────────────────▼───────────────────────┐
│                     DATA & PLAYBACK LAYER (Single Source of Truth)               │
│                                                                                  │
│   ┌──────────────────────────┐  IPC Binder ┌─────────────────────────────────┐   │
│   │  PlaybackControllerImpl  ├────────────►│     ArclunePlaybackService      │   │
│   │  (QueueManager, Resolver)│             │ (ExoPlayer, MediaSession, PCM)  │   │
│   └─────────────┬────────────┘             └─────────────────────────────────┘   │
│                 │                                                                │
│   ┌─────────────▼────────────┐             ┌─────────────────────────────────┐   │
│   │   MusicRepositoryImpl    │             │      LyricsRepositoryImpl       │   │
│   │(MediaStore, Room Cache)  │             │   (Universal Multi-Provider)    │   │
│   └─────────────┬────────────┘             └────────────────┬────────────────┘   │
│                 │                                           │                    │
│   ┌─────────────▼────────────┐             ┌────────────────▼────────────────┐   │
│   │ DiscoveryRepositoryImpl  │             │   Lyrics Sources (9 Providers)  │   │
│   │(CompositeDiscoveryDS:10) │             │ (LRCLIB, NetEase, AMLL, KuGou,  │   │
│   └─────────────┬────────────┘             │  QQ, YTM, OVH, JioSaavn, Jamendo)│  │
│                 │                                                                │
└─────────────────┼───────────────────────────────────────────┼────────────────────┘
                  │ Network / Disk                            │ Network / Disk
┌─────────────────▼───────────────────────────────────────────▼────────────────────┐
│                              SYSTEM & NETWORK BOUNDARY                           │
│  Local MediaStore    Room DB (SQLite)    OkHttpClient (Pool)    ExoPlayer HttpDS │
└──────────────────────────────────────────────────────────────────────────────────┘
```

### Component Responsibilities & Boundaries:
- **Presentation Layer:** Jetpack Compose with strict unidirectional data flow (`collectAsStateWithLifecycle`). Does not manipulate playback engines directly.
- **Playback Controller:** Owns queue state (`QueueManager`), binds to `ArclunePlaybackService` via `MediaController.buildAsync()`, and serializes play requests through `playQueueMutex`.
- **Playback Service:** Lifecycle-isolated `MediaLibraryService` hosting ExoPlayer, AudioSession broadcaster, and PCM visualizer tap.
- **Discovery Engine:** Bounded concurrent catalog exploration across 10 distinct music providers.
- **Lyrics Engine:** Deterministic candidate validator, quality scorer, and ranker with fallback waterfall.

---

## 4. DELIVERABLE B — EXISTING IMPLEMENTATION INVENTORY

### Subsystem Inventory & Diagnostic Summary:

| Subsystem | Primary Source Files | Primary Classes / Interfaces | Existing Test Coverage | Architectural Limitations |
|---|---|---|---|---|
| **Lyrics Architecture** | `data/lyrics/*`, `data/repository/LyricsRepositoryImpl.kt`, `domain/lyrics/*` | `LyricsRepository`, `LyricsProvider`, `EnhancedLrcParser`, `LyricsCandidateValidator`, `LyricsCandidateRanker` | 18 Unit Tests (`LyricsSynchronizationTest`, `AmllLyricsPipelineTest`, etc.) | Awaits all providers before emitting. Dumps plain text when synced fails. Dual UI rendering pipeline. |
| **Playback & Service** | `playback/*`, `playback/service/*`, `playback/queue/*` | `PlaybackControllerImpl`, `ArclunePlaybackService`, `QueueManager`, `SongResolver` | 6 Unit Tests (`QueueManagerTest`, `ShuffleCycleManagerTest`) | Blocking sequential queue resolution. Hardcoded 2000ms volume ramp-up on track start. |
| **Search System** | `ui/search/*`, `domain/search/*`, `domain/usecase/SearchSongsUseCase.kt` | `SearchViewModel`, `SearchScreen`, `SearchSongsUseCase`, `MusicRepository` | 3 Unit Tests (`SearchRankingIntegrationTest`) | Local-only search in SearchScreen. No debounce on text input. No duration filtering. |
| **Discover Engine** | `ui/discover/*`, `data/discovery/*`, `domain/usecase/SearchDiscoveryUseCase.kt` | `DiscoverViewModel`, `CompositeDiscoveryDataSource`, `SearchDiscoveryUseCase` | 5 Unit Tests (`DiscoverViewModelTest`, `DiscoverPlaybackIntegrityTest`) | Semaphore(4) bottleneck. 15s timeout blocks until slowest completes. No progressive rendering. |
| **Library & Downloads** | `ui/library/*`, `ui/downloads/*`, `data/download/*` | `LibraryViewModel`, `LibraryScreen`, `DownloadWorker`, `DownloadedMediaDataSource` | 4 Unit Tests (`DownloadsDedupTest`, `DownloadMigration67Test`) | Misplaced navigation hierarchy. Downloads screen separated from library content tabs. |
| **Persistence (Room)** | `data/db/*` | `ArcluneDatabase`, `LyricsDao`, `DownloadedSongDao`, `PlaylistDao` | Room Schema v7 tests | Database is healthy; no schema changes required for Phase 10B navigation fix. |

---

## 5. WHAT PHASE 10B MUST IMPLEMENT

1. **P0 — Fix Playback Startup Latency:**
   - Eliminate sequential queue resolution in [`SongResolver.kt`](file:///home/saad/Arclune/app/Arclune/app/src/main/java/com/arclune/playback/SongResolver.kt): Resolve the target selected song first, play immediately, and resolve surrounding queue items asynchronously in the background.
   - Remove or tune the 2000ms volume fade-in in [`ArclunePlaybackService.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt): Set volume immediately to 1.0f on user-initiated play.
   - Pre-warm `MediaController` on application launch instead of binding on first tap.

2. **P0 — Fix Lyrics Pipeline & Synchronization:**
   - Unify the dual lyrics pipelines into a single reactive StateFlow (`LyricsState`).
   - Fix NetEase provider by using the non-encrypted search endpoint (`https://music.163.com/api/search/get`).
   - Fix AMLL provider by querying with `q` instead of strict `musicName`/`artistName`.
   - Fix KuGou provider by adding domain-scoped cleartext traffic config in Android network security configuration.
   - Implement progressive lyrics emission: emit line-synced lyrics immediately when LRCLIB returns (<500ms); upgrade seamlessly to word-synced YRC/TTML if NetEase or AMLL resolves shortly after.
   - Fix [`findActiveLineIndex`](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L575) to recognize instrumental gaps and line end timestamps.

3. **P1 — Rebuild Android Search Experience:**
   - Integrate online discovery search directly into SearchScreen, matching Arclune Web.
   - Add duration filters (`<3m`, `3-5m`, `>5m`) and sorting options (`Relevance`, `Duration`, `Title`).
   - Add 350ms input debounce and immediate in-flight query cancellation via coroutine jobs.
   - Display provider status chips with track count and response latency badges.

4. **P1 — Optimize Discover Loading & Progressive Rendering:**
   - Replace the blocking `awaitAll()` with a Kotlin `Flow` emitting progressive batches as each provider finishes.
   - Increase semaphore permits to match active providers and isolate slow providers with individual 4s timeouts.

5. **P2 — Restructure Library Navigation Hierarchy:**
   - Promote **Playlists** to top-level navigation card alongside **Favorites**.
   - Relocate **Downloads** to become a first-class content tab alongside Albums, Artists, and Songs.
   - Zero database migrations required; preserves all existing offline audio and Room records.

---

## 6. WHAT MUST REMAIN UNCHANGED

- **Database Schemas:** Room database schema (v7) remains intact. All entity relationships, DAOs, and migrations are preserved.
- **Audio Decoding Core:** ExoPlayer and AndroidX Media3 integration remains authoritative. No secondary playback engines.
- **Design Tokens:** Master Design Sheet palette, Crimson typography tokens, Sketch paper textures, and Aero glass variants are strictly preserved.
- **Offline Integrity:** Device MediaStore authority and offline playback guarantees remain paramount.

---

## 7. DOCUMENTATION SUITE DIRECTORY

Detailed investigation reports for each workstream are located in `docs/phase-10a/`:

- `01_LYRICS_DEEP_AUDIT.md` — Complete lyrics pipeline, provider breakdowns, parser analysis, and synchronization models.
- `02_PROVIDER_ECOSYSTEM_RESEARCH.md` — Comprehensive provider audit, comparison matrix, reverse engineering findings, and candidate integrations.
- `03_PLAYBACK_AND_THREADING_AUDIT.md` — Call-chain latency analysis, IPC bottleneck tracing, volume fade diagnosis, and thread contention logs.
- `04_SEARCH_SYSTEM_AUDIT.md` — Comparison of Android vs Web search, debounce, sorting, and progressive ranking blueprint.
- `05_DISCOVER_PERFORMANCE_AUDIT.md` — Semaphore analysis, provider latency profiles, and Flow-based progressive aggregation.
- `06_LIBRARY_AND_DOWNLOADS_AUDIT.md` — Navigation restructuring plan, tab migration analysis, and offline persistence validation.
- `07_DEVICE_PERFORMANCE_AND_COMPATIBILITY.md` — Real-device (Galaxy M21) and Waydroid benchmarks, memory profiles, and API 26-35 compatibility.
- `08_CROSS_PLATFORM_CONSISTENCY.md` — Alignment between Android and Web implementations.
- `09_PHASE_10B_TEST_STRATEGY.md` — Multi-tiered test suite, physical device listening criteria, and regression benchmarks.
- `10_PHASE_10B_IMPLEMENTATION_ROADMAP.md` — Prioritized task-by-task execution plan.
- `11_EVIDENCE_AND_UNRESOLVED_QUESTIONS.md` — Empirical logcat captures, curl traces, and open architectural questions for user alignment.
