# ARCLUNE — Full Application Audit: Performance, Stability, Navigation & Playback

> **Repository:** `/home/saad/Arclune`
> **Date:** 2026-12-26
> **Codebase size:** 354 Kotlin files under `app/src/main/java/com/arclune`
> **Runtime profiling note:** `adb devices` reported **no connected Android device**. All findings below are strictly source-verified (exact file paths and line numbers) or test-verified; no synthetic frame-time/memory/FPS numbers are claimed.

---

## 1. Executive Summary & Baseline

ARCLUNE has a solid foundational architecture (single `ExoPlayer`/`MediaSession` in `ArclunePlaybackService`, single `MediaController` + authoritative `PlaybackState` in `PlaybackControllerImpl`, single `QueueManager`, `collectAsStateWithLifecycle`, keyed `LazyColumn`/`LazyRow` lists, bounded caches in `CatalogRepositoryImpl` and `NetEaseMusicProvider`).

However, incremental growth across multiple phases introduced concrete defects that directly explain the reported symptoms:

1. **A → B → A → B song-switching & stutter**: unguarded async resolution coroutines in collection/search screens, missing `PREPARING` guard on ExoPlayer callbacks, `failExternalResolution` matching by `song.id` instead of request token, `onPlayerError` auto-advance leaving old jobs alive, a 1500 ms hold timeout in `ArtworkRoulette3D` snapping covers back, and main-thread PNG compression + timeline IPC bursts during track switches.
2. **Broken navigation & invisible/inconsistent Full Player**: `onOpenVisualizerSettings` navigates under the expanded Full Player without collapsing it; `navigatePrimary` mixes `currentBackStack.value` + `popBackStack(saveState = true)` with `restoreState = true` without `popUpTo`; `SettingsScreen` routes `Downloads` through `navigatePrimary`; secondary/detail routes lack `launchSingleTop = true`; route arguments are double URL-decoded; `PlayerSheetState` resets when `reducedMotion` changes; `UnifiedPlayerSheet` drops Back during the first 5% of expansion and destroys/recreates `PlayerScreen` when dragging past `0.10f`.
3. **Jank, sluggish animations & wasted CPU/battery**: `UnifiedPlayerSheet` collects the entire 20 Hz `PlaybackState` (defeating narrowing in `ArcluneNavGraph`/`PlayerScreen`); `LyricsComponent` defeats `derivedStateOf` and polls at 25 Hz even when paused; `MiniPlayer` and `PlayerScreen` poll at 20 Hz even when paused; `PlayerScreen` writes Compose state inside `Canvas` draw; `ArcluneArtwork` uses `SubcomposeAsyncImage` with unremembered `ImageRequest`s inside scrolling lists; no custom Coil `ImageLoaderFactory`; full-screen `Modifier.blur()` + offscreen `DstIn` inside `Crossfade`; per-node `rememberInfiniteTransition` shimmers; layout-phase equalizer animations.
4. **Redundant network, Room, memory & lifecycle overhead**: `HttpLoggingInterceptor.Level.BASIC` enabled in release builds with no OkHttp `Cache`/`callTimeout`; `CompositeDiscoveryDataSource` refuses to cache partial failures and lacks in-flight dedup; `LyricsCandidateResolver` fans out 8 providers × 2 retries = up to 16 requests even after a synced winner arrives; unbounded singleton caches + permanent `Result.Error` caching + swallowed `CancellationException` in `ArchiveOrgMusicProvider`/`HtmlMusicProvider`; `LocalMusicSource` runs `File.exists()` per song on every cache hit; `DownloadedMediaDataSource` scans all downloads on every 1% progress tick; `MediaStoreDataSource` runs N+1 genre queries; `MainPlayerViewModel.onCleared()` destroys the singleton `VisualizerController` owned by `ArclunePlaybackService`.
5. **Baseline verification**: `./gradlew testDebugUnitTest` running as baseline (see final report for exact baseline pass/fail counts).

---

## 2. Prioritized Root-Cause Register

### P0 — Correctness, Switching Races, Navigation Corruption & Severe Frame Overhead

| ID | Area | Affected Files | Observed Behavior / Root Cause | Minimal Fix | Risk |
|---|---|---|---|---|---|
| P0-1 | Playback | `ui/library/CollectionDetailSupport.kt:402-480`, `playback/resolution/PlaybackResolutionCoordinator.kt:238-260`, `ui/search/SearchViewModel.kt:1004-1015` | Unguarded async resolution coroutines launch with no request ID/cancellation; tapping B then C allows B to finish later and hijack playback back to B. | Track active job/generation token per caller and cancel obsolete resolution before launching new one; check token before calling `playSongUseCase`. | Low |
| P0-2 | Playback | `playback/PlaybackControllerImpl.kt:212-214, 266, 323` | `isResolvingPending` only checks `RESOLVING`, **not `PREPARING`**. Outgoing song A's `EVENT_MEDIA_ITEM_TRANSITION`, `STATE_ENDED` (calling `skipNext()`), or `onPlayerError` can corrupt queue or cancel B while B is `PREPARING`. | Guard transition/ended/error callbacks during both `RESOLVING` and `PREPARING` when player's active media ID does not match `pendingSong?.id?.value`. | Low |
| P0-3 | Playback | `ui/player/roulette/ArtworkRoulette3D.kt:201-206, 361-367` | 1500 ms hold timeout clears `pendingSwipeTargetId`/`swipeHoldOffset`, visually snapping cover from B back to A while provider resolves, then sliding A → B again. | Keep hold bound to active `RESOLVING`/`PREPARING` lifecycle (clear on explicit failure/cancel or longer safety cap). | Low |
| P0-4 | Playback | `playback/PlaybackControllerImpl.kt:2116-2129` | `failExternalResolution()` matches by `song.id` instead of a request token; a stale failure from an earlier attempt can fail a newer retry for the same song. | Return `requestId: Long` from `beginExternalResolution()` and overload `failExternalResolution(requestId, ...)` (keep legacy signature for compatibility). | Low |
| P0-5 | Playback | `playback/PlaybackControllerImpl.kt:417-442` | `onPlayerError()` auto-advance increments `activePlayRequestId` without cancelling `activeRequestJob`/`queueResolutionJob`/`artworkEnrichmentJob`, and leaves `pendingSong` stale when `nextSong == null`. | Cancel pending jobs on auto-advance and always set `pendingSong` when entering `PREPARING`. | Low |
| P0-6 | Navigation | `ui/navigation/ArcluneNavGraph.kt:571` | `onOpenVisualizerSettings` navigates to `Settings` without calling `playerSheetState.collapse()` — invisible navigation behind expanded Full Player. | Collapse `playerSheetState` before navigating with `launchSingleTop = true`. | Low |
| P0-7 | Navigation | `ui/navigation/ArcluneNavGraph.kt:153-177, 442, 275-589` | `navigatePrimary` reads internal `currentBackStack.value` and mixes `popBackStack(saveState = true)` with `restoreState = true` without `popUpTo`. `SettingsScreen` calls `navigatePrimary(Screen.Downloads.route)` even though `Downloads` is not a primary tab. Secondary/detail routes lack `launchSingleTop = true`. | Use standard `popUpTo(findStartDestination().id) { saveState = true } + launchSingleTop = true + restoreState = true` for primary tabs; use `navigate(...) { launchSingleTop = true }` for `Downloads` and all secondary/detail routes. | Medium |
| P0-8 | Navigation | `ui/navigation/ArcluneNavGraph.kt:139`, `ui/player/PlayerSheetState.kt:286` | `remember(initialExpanded, isReducedMotion)` discards and recreates `PlayerSheetState` (collapsing the player) whenever `reducedMotion` changes. | Key `remember` on `initialExpanded` only; update `isReducedMotion` as a mutable property. | Low |
| P0-9 | Navigation | `ui/navigation/Routes.kt:15-20, 32-45`, `ArcluneNavGraph.kt:336`, `CollectionDetailSupport.kt:70-77` | Double URL-decoding (`NavHost` decodes once into `SavedStateHandle`, then code calls `URLDecoder.decode` again), corrupting literal `+`/`%`. | Safely decode only when still percent-encoded or remove redundant second `URLDecoder.decode` pass (using `Uri.encode` where needed so `+` stays literal). | Low |
| P0-10 | UI Perf | `ui/player/UnifiedPlayerSheet.kt:155, 190` | Collects full 20 Hz `playbackController.playbackState` directly, recomposing MiniPlayer and entire 3,326-line `PlayerScreen` 20×/sec during playback. | Remove full `playbackState` collect; observe only `durationMs` (distinct) and read `playbackController.playbackState.value.progress` inside `progressProvider`. | Low |
| P0-11 | UI Perf | `ui/player/LyricsComponent.kt:509-525` | 25 Hz polling runs unconditionally even when paused, and `effectivePositionMs` in `remember(lines, effectivePositionMs) { derivedStateOf { ... } }` recreates `derivedStateOf` every 40 ms. | Pass `isPlaying` to stop polling when paused; store `rawPositionMs` via `mutableLongStateOf` and drop `effectivePositionMs` from `remember` keys. | Low |
| P0-12 | UI/Net | `ui/components/ArcluneArtwork.kt:103-118`, `ArcluneApplication.kt:11-43` | Uses `SubcomposeAsyncImage` with unremembered `ImageRequest`s inside every scrolling list row/card; no custom Coil `ImageLoaderFactory` (creates duplicate `OkHttpClient`). | Switch `ArcluneArtwork` to `AsyncImage` with `remember`ed `ImageRequest` and painter placeholder/error; implement `ImageLoaderFactory` in `ArcluneApplication` reusing base `OkHttpClient` (without logging) + bounded disk/memory cache. | Low |

### P1 — Frequent Stutters, Lifecycle Bugs, Networking & Recomposition

| ID | Area | Affected Files | Root Cause | Minimal Fix |
|---|---|---|---|---|
| P1-1 | Full Player | `ui/player/UnifiedPlayerSheet.kt:153, 220` | `BackHandler(enabled = progress > 0.05f)` drops Back during first 5% of expand; `if (progress > 0.10f)` destroys/recreates `PlayerScreen` and loses `rememberSaveable` state (`currentMode`, `showQueueSheet`). | Gate `BackHandler` on `targetValue == EXPANDED \|\| progress > 0.05f`; keep `PlayerScreen` mounted once expanded or preserve state safely without destroying on threshold bounce. |
| P1-2 | Playback Lifecycle | `ui/player/MainPlayerViewModel.kt:58, 459-462` | `onCleared()` releases singleton `VisualizerController` owned by `ArclunePlaybackService`, killing PCM visualizer while service stays alive. | Remove `visualizerController.release()` from `MainPlayerViewModel.onCleared()`; let `ArclunePlaybackService.onDestroy()` own teardown. |
| P1-3 | Playback Main-Thread | `playback/PlaybackControllerImpl.kt:1165, 1420, 1936-1949` | `bitmap.compress(PNG, 90, ...)` runs on `mainDispatcher` during song switches. | Compute `cachedArtworkBytesProvider()` inside `withContext(ioDispatcher)`. |
| P1-4 | Playback Races | `playback/PlaybackControllerImpl.kt:366-374, 812-816, 1272-1278` | Concurrent `async` writes to `MutableList` in `queueResolutionJob`; 403/410 stream refresh mutates `controller` without `playQueueMutex`; `activeSessionRecordId` assignment lacks song-ID guard. | Collect resolved updates before applying under lock/main; wrap 403/410 refresh in `playQueueMutex`; guard `activeSessionRecordId` by `activeSessionSong?.id?.value == sessionEntity.songId`. |
| P1-5 | Playback Timeout | `playback/SongResolver.kt:237, 297-299` | No timeout on `resolvePlaybackCapability`/`getPlaybackCapability` (only `getTrack()` has 12s timeout). | Wrap capability resolution in `withTimeout(PROVIDER_RESOLUTION_TIMEOUT_MS)`. |
| P1-6 | Playback Errors | `playback/service/ArclunePlaybackService.kt:168, 175-178, 195-199, 325-327` | Triple `onPlayerError` handlers call `logPlaybackFailure()` and invalidate YTM stream cache 3× per error; `mediaOkHttpClient` not shut down on `onDestroy()`. | Remove duplicate `playbackErrorListener`; shut down `mediaOkHttpClient` dispatcher/pool cleanly in `onDestroy()` (via `evictAll()` + executor shutdown). |
| P1-7 | UI Perf | `ui/navigation/ArcluneNavGraph.kt:129, 202-204`, `Routes.kt:50` | `bottomBar` reads `playerSheetState.progress` in composition; `Screen.bottomNavItems` allocates a new list on every access. | Defer `progress` read inside `graphicsLayer { ... }`; make `bottomNavItems` a `val` with precomputed `bottomNavRoutes: Set<String>`. |
| P1-8 | UI Perf | `ui/components/MiniPlayer.kt:395-413`, `ui/player/PlayerScreen.kt:2442-2452, 2555-2558` | 20 Hz polling loops run even when paused; `PlayerScreen` writes Compose state `activeBarCount` inside `Canvas` draw lambda. | Gate polling on `isPlaying` (plus immediate sync on track/pause change); compute `activeBarCount` in `onSizeChanged`/layout instead of `Canvas`. |
| P1-9 | Animation Perf | `ui/components/ShimmerSkeleton.kt:50-87`, `ui/playlists/PlaylistDetailScreen.kt:703-728` | Per-node `rememberInfiniteTransition` + `Brush` allocation in composition; equalizer bars animate `fillMaxHeight` (layout pass per frame). | Draw shimmer inside `drawWithCache`/`drawBehind` with shared progress; animate equalizer bars with `graphicsLayer { scaleY }`. |
| P1-10 | Network | `data/discovery/NetworkModule.kt:60-68` | `HttpLoggingInterceptor.Level.BASIC` enabled unconditionally even in release; no OkHttp disk `Cache` or `callTimeout`. | Gate logging on `BuildConfig.DEBUG`; add bounded 10 MB OkHttp disk `Cache` and `callTimeout`. |
| P1-11 | Network/Cache | `data/discovery/CompositeDiscoveryDataSource.kt:178-181`, `data/lyrics/LyricsCandidateResolver.kt:54-83` | `CompositeDiscoveryDataSource` drops cache writes whenever any 1 of 10 providers fails and lacks in-flight dedup; `LyricsCandidateResolver` retries every failure even when a synced winner already exists. | Cache partial results with shorter TTL + coalesce in-flight `search()` queries; skip retries in `LyricsCandidateResolver` once a strong synced match exists. |
| P1-12 | Main/Startup | `ArcluneApplication.kt:26`, `MainActivity.kt:52-55` | `ReleaseCertificateVerifier.verify(this)` runs twice on main thread; `MainActivity` invokes notification permission/intent handling before integrity check. | Cache result in `ArcluneApplication` so verification runs once before `handleIntent()`/`requestNotificationPermissionIfNeeded()`. |

### P2 — Structural Efficiency, Memory, Room & I/O

| ID | Area | Affected Files | Issue | Fix |
|---|---|---|---|---|
| P2-1 | Unbounded Caches | `AudiusMusicProvider.kt:64`, `HtmlMusicProvider.kt:43`, `ArchiveOrgMusicProvider.kt:29, 66-81`, `LyricsRepositoryImpl.kt:415-417` | Unbounded `ConcurrentHashMap` caches retained for process lifetime; `ArchiveOrgMusicProvider` permanently caches `Result.Error` and swallows `CancellationException`; `HtmlMusicProvider` swallows `CancellationException`. | Convert to bounded LRU maps; never cache `Result.Error`; rethrow `CancellationException`. |
| P2-2 | I/O & Room | `LocalMusicSource.kt:88-90`, `DownloadedMediaDataSource.kt:55-63`, `DownloadDao.kt`, `MediaStoreDataSource.kt:153-220` | `LocalMusicSource` runs `File.exists()` per song on every cache hit; `DownloadedMediaDataSource` observes `SELECT * FROM downloads` on every 1% progress tick; `MediaStoreDataSource` runs N+1 genre query on API 30+ whenever any song has `genre == null`. | Skip `filterExistingFiles()` on warm cache hits (keep on scan/refresh); observe `WHERE status = 'COMPLETED'` query in `DownloadedMediaDataSource`; cache/skip redundant genre N+1 scans. |
| P2-3 | Receiver | `ui/widget/ArcluneAppWidgetProvider.kt:18-107` | Launches coroutines inside `BroadcastReceiver` without `goAsync()`. | Wrap async receiver work with `goAsync()` + `finally { finish() }`. |
| P2-4 | UI Filtering | `ui/playlists/PlaylistDetailScreen.kt:304`, `ui/components/AddToPlaylistDialog.kt:238` | Unmemoized O(n×m) `allSongs.filter { s -> playlistSongs.none { ... } }`. | Memoize with `remember` and use a `Set` of IDs (O(n+m)). |
| P2-5 | Blur/Compositing | `CinematicBackground.kt:71, 146-177`, `HomeComponents.kt:234`, `ExpandedRouletteOverlay.kt:832` | Full-screen `Modifier.blur()` + offscreen `DstIn` inside `Crossfade` (heavy GPU layer allocation on API 31+, no-op blur on API 26–30). | Documented; reduce redundant offscreen work carefully where visual fidelity is preserved. |
| P2-6 | Playback IPC | `domain/usecase/PlaySongUseCase.kt:34-43` | `playShuffled()` calls `playQueue()` then `setShuffleModeEnabled(true)` (double update + IPC burst). | Documented follow-up; avoid API break unless cleanly supported. |
| P2-7 | Playback Queue | `playback/PlaybackControllerImpl.kt:1182 vs 1198-1205` | `queueManager.setQueue()` emits `queueFlow` before `controller.setMediaItems()` & `publishPreparingState()`. | Reorder so preparing state publishes atomically with queue update. |
| P2-8 | Playback Dead/Duplicate | `ArclunePlaybackService.kt:73, 366-370`, `PlaybackController.kt:10`, `DemoAuthorizedPlaybackSource.kt` | Unused `configuredCrossfadeMs` collector; interface default allocates `MutableStateFlow` per call; `DemoAuthorizedPlaybackSource` wired in prod. | Remove unused collector; document remaining items. |

### P3 — Dead Code, Unused Dependencies & Leftovers

| ID | Affected Files | Finding | Action |
|---|---|---|---|
| P3-1 | `ui/components/CrimsonComponents.kt:579`, `ui/navigation/PlayerTransitionFoundation.kt:146`, `ui/player/PlayerScreen.kt:2317` | Zero-caller `CrimsonBottomBar`, `expandPlayer`, private `ArtworkPresentation`; dead `playerSharedArtwork` no-op calls. | Remove safely (after re-verifying zero references). |
| P3-2 | `app/build.gradle.kts:170` | `androidx.compose.material3:material3-window-size-class` has zero usages in `app/src/`. | Remove unused dependency. |
| P3-3 | `core/coroutine/ApplicationScope.kt`, `core/util/DebugCleanupManager.kt`, `core/util/UriUtils.kt`, `data/discovery/html/HtmlMusicProviderFactory.kt`, `data/download/ItunesAuthorizedDownloadSource.kt`, `data/media/MediaMetadataDataSource.kt`, `domain/model/DiscoverResult.kt`, `domain/model/DownloadState.kt`, `domain/model/VisualizerFrame.kt`, `domain/usecase/GetAlbumsUseCase.kt`, `domain/usecase/GetArtistsUseCase.kt` | Zero references in `app/src/main`, XML, or tests. | Delete only after double-checking DI/reflection/serialization references. |
| P3-4 | `core/model/TimeRange.kt`, `data/lyrics/LocalLyricsProvider.kt`, `domain/usecase/RecordPlaybackHistoryUseCase.kt`, `ui/onboarding/OnboardingViewModel.kt` | Used only by unit tests. | Keep intact so existing tests remain untouched. |
| P3-5 | Jamendo comments/fallbacks & `ProviderTestMode.kt` | Leftover comments/dead provider name in comments & `MP3_PM_ONLY_TEST_MODE` flag. | Leave test flag and Openverse `source == "jamendo"` filter intact (intentional guards); update obsolete docstrings only where touched. |

---

## 3. Implementation Order

1. **Playback stabilization (P0-1 through P0-5, P1-2 through P1-6, P2-7, P2-8)**
2. **Navigation & Full Player stabilization (P0-6 through P0-9, P1-1, P1-7)**
3. **UI recomposition, polling & animation optimizations (P0-10 through P0-12, P1-8, P1-9, P2-4)**
4. **Networking, cache, DB, memory & receiver fixes (P1-10 through P1-12, P2-1 through P2-3)**
5. **Safe dead-code & unused-dependency cleanup (P3-1, P3-2, verified P3-3 files)**
6. **Targeted regression tests + full `./gradlew testDebugUnitTest` + `./gradlew assembleDebug` + `git diff --check`**

---

## 4. Verification Strategy

- Deterministic unit/Robolectric tests for:
  - Rapid song switching & `PREPARING` guard ignoring stale `EVENT_MEDIA_ITEM_TRANSITION` / `STATE_ENDED` / `onPlayerError`
  - Request-token-gated `beginExternalResolution` / `failExternalResolution`
  - `CollectionDetailSupport` cancelling obsolete async resolution
  - `ArcluneNavGraph` primary tab back-stack / `Downloads` / `Settings` collapse / `PlayerSheetState` surviving `reducedMotion` change / single-decode route args
  - `ArchiveOrgMusicProvider` not caching `Result.Error` & bounded LRU cache eviction + `CancellationException` propagation
  - `DownloadedMediaDataSource` narrowed completed-only query
  - `CompositeDiscoveryDataSource` partial-result caching & in-flight deduplication
- Full `./gradlew testDebugUnitTest` (no live third-party calls), `./gradlew assembleDebug`, and `git diff --check`.
- Real-device verification explicitly deferred until a device is connected.
