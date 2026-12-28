# ARCLUNE — Search, Discovery, Downloads & UX Implementation Tracker

> **Repository:** `/home/saad/Arclune`
> **Branch:** `new-arclune-redesigned`
> **Audit note:** `docs/ARCLUNE_SEARCH_DOWNLOADS_DISCOVERY_UX_AUDIT.md` was **not present** in `docs/`. All items below are grounded in direct source inspection performed on 2026-12-26.
> **ADB device:** None connected (`adb devices` empty). Device verification cannot be completed in this session.
> **Room schema:** No migration required (kept at v13).
> **Dependencies:** No new dependencies added (`compose-bom:2024.10.01` already ships Material3 `PullToRefreshBox`).

## Status Legend
`Not started` | `In progress` | `Implemented` | `Test verified` | `Device verified` | `Blocked`

## Checklist

| ID | Phase | Requirement | Source Files | Root Cause Addressed | Status | Tests | Build | Device |
|---|---|---|---|---|---|---|---|---|
| P1-1 | 1 | Remove misleading `"Favorites"` / `"Recently Added"` Search landing chips & empty playlist fetches | `SearchScreen.kt`, `SearchViewModel.kt` | Literal text search for `"Favorites"`/`"Recently Added"` polluted history; empty non-curated playlists queried | Test verified | `SearchDownloadsDiscoveryUxTest`, `Phase93SearchLandingAndHistoryTest` | `assembleDebug` OK | Blocked (no ADB) |
| P1-2 | 1 | Explicit search submission (typing updates local input only; keyboard Search / button submits; dedupe) | `SearchViewModel.kt`, `SearchScreen.kt`, `DiscoverViewModel.kt`, `DiscoverScreen.kt` | Both screens fired 300 ms debounced provider calls on every keystroke; `SearchViewModel.submitSearch()` skipped immediate execution | Test verified | `SearchDownloadsDiscoveryUxTest`, `DiscoverRepairRegressionTest`, `SearchViewModelPhase10BTest`, `SearchViewModelLandingAndIntelligenceTest` | `assembleDebug` OK | Blocked (no ADB) |
| P2-1 | 2 | YTM highest priority for full-track discovery & prevent iTunes preview outranking full tracks | `SearchRanker.kt`, `SearchDeduplicator.kt`, `SearchDiscoveryUseCase.kt`, `DiscoverViewModel.kt`, `SearchScreen.kt` | `CLEAN_STUDIO_TITLE_BONUS` (15.0) & presentation noise allowed iTunes preview-only items to outrank matching YTM full tracks; `ytm` ranked behind `jiosaavn` | Test verified | `SearchDownloadsDiscoveryUxTest`, `SearchRankerTest` | `assembleDebug` OK | Blocked (no ADB) |
| P2-2 | 2 | Full-track resolution reliability (YTM transient error masking, timeouts, preserving smart clean-miss retry) | `PlaybackResolutionCoordinator.kt`, `YouTubeMusicClient.kt`, `CompositeDiscoveryDataSource.kt` | `sawCleanResponse` masked validation 403/429/IO as clean misses; 6s track / 3.5s search timeouts too tight for YTM | Test verified | `RecordingIdentityAndResolverTest` (smart retry preserved) | `assembleDebug` OK | Blocked (no ADB) |
| P3-1 | 3 | Collect canonical `songDownloads` on Home & PlaylistDetail | `HomeScreen.kt`, `PlaylistDetailScreen.kt` | Both called `downloadMenuState(song)` without collecting `WhileSubscribed` flow, freezing menu on `"Download Song"` | Implemented | Build verified (`assembleDebug` OK) | `assembleDebug` OK | Blocked (no ADB) |
| P3-2 | 3 | Accurate 6-status download UI across Discover, Search & Library | `DiscoverScreen.kt`, `SearchScreen.kt`, `LibraryUiState.kt` | `PAUSED` mislabeled as `"Queued"`/`Download`, `CANCELLED` unhandled, `CrimsonActionRow` clickable when completed/active, remote streams miscounted as offline (`Song.isDownloaded` true for HTTP streams) | Test verified | `SearchDownloadsDiscoveryUxTest` | `assembleDebug` OK | Blocked (no ADB) |
| P4-1 | 4 | Compact persistent download activity indicator (aggregate count, progress, cancel, tap → Downloads Manager) | `DownloadActivityBanner.kt`, `DownloadActivityViewModel.kt`, `ArcluneNavGraph.kt` | No global active download indicator existed outside `Library → Downloads` | Test verified | `SearchDownloadsDiscoveryUxTest` (`computeDownloadActivitySummary`) | `assembleDebug` OK | Blocked (no ADB) |
| P5-1 | 5 | Library selector order: `Songs → Downloads → Albums → Artists` | `LibraryUiState.kt` | `displayOrder` placed `DOWNLOADS` last instead of right after `SONGS` | Test verified | `SearchDownloadsDiscoveryUxTest` | `assembleDebug` OK | Blocked (no ADB) |
| P6-1 | 6 | Album & Artist detail loading UX, cancel `localRemoteLookupJob`, generation guards on errors, `isRefreshing` | `AlbumDetailViewModel.kt`, `ArtistDetailViewModel.kt`, `AlbumDetailScreen.kt`, `ArtistDetailScreen.kt`, `CollectionDetailSupport.kt` | Missing `localRemoteLookupJob` cancellation & missing generation checks in error/not-found branches; no `isRefreshing` feedback or explicit loading copy; fixed `_isRefreshing` init ordering & `CollectionDetailSupport` eager-dispatcher token race | Test verified | `AlbumDetailViewModelTest`, `ArtistDetailViewModelTest`, `AlbumDetailScreenUiTest`, `ArtistDetailScreenUiTest`, `CatalogCompletenessAndBugRegressionsTest`, `PerformanceAndStabilizationRegressionTest` | `assembleDebug` OK | Blocked (no ADB) |
| P7-1 | 7 | Lightweight top edge fade / scrim + fix `DownloadsScreen` status bar overlap & `PlayerScreen` double inset | `TopEdgeEffects.kt`, `DownloadsScreen.kt`, `PlayerScreen.kt`, `PlaylistDetailScreen.kt`, `AlbumDetailScreen.kt`, `ArtistDetailScreen.kt`, `SearchScreen.kt`, `HomeScreen.kt` | Abrupt content clipping at top edges; `DownloadsScreen` lacked `statusBarsPadding()`; `StickyPlaybackHeader` doubled `statusBarsPadding()` | Implemented | UI compose tests passing (`AlbumDetailScreenUiTest`, `ArtistDetailScreenUiTest`) | `assembleDebug` OK | Blocked (no ADB) |
| P8-1 | 8 | Reusable pull-to-refresh across Home, Search, Downloads, Playlist, Album, Artist | `ArclunePullToRefresh.kt`, `DownloadsViewModel.kt`, screens | Zero pull-to-refresh existed anywhere in the app | Test verified | `SearchDownloadsDiscoveryUxTest` (`DownloadsViewModel.refresh`) | `assembleDebug` OK | Blocked (no ADB) |
| P9-1 | 9 | Regression tests, targeted suite verification, `assembleDebug`, `git diff --check` | `SearchDownloadsDiscoveryUxTest.kt` + existing suites | End-to-end verification without live provider calls | Test verified | Targeted suites green; full-app `testDebugUnitTest` not re-run | `assembleDebug` OK, `git diff --check` clean | Blocked (no ADB) |

## Verification Summary (2026-12-26)
- Latest targeted runs:
  - `task-935` (85/90 passed; all 5 failures traced to `CollectionDetailSupport` eager-dispatcher token race and fixed)
  - `task-943` (fixed 5 classes + `PerformanceAndStabilizationRegressionTest`: **all passed**, `assembleDebug` **BUILD SUCCESSFUL**, `git diff --check` exit 0)
- Device verification: **Blocked** (no ADB device connected).
- Remaining limitations: Full unmodified `testDebugUnitTest` across every unrelated suite was not re-run to completion; `HomeCatalogueIntegrationTest.kt:232` was already noted failing in the earlier baseline run.
