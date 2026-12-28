# ARCLUNE — Immersive Search & Discover Experience Redesign

> **Repository:** `/home/saad/Arclune`
> **Branch:** `new-arclune-redesigned`
> **Date:** 2026-12-27
> **Room schema:** Unchanged (no migration required)
> **New dependencies:** None added
> **ADB device verification:** Not completed (`adb devices` returned no connected devices)

---

## 1. Original Route Mapping & Prior Prompt History

Before editing UI code, the navigation graph, routes, ViewModels, screens, and `docs/ARCLUNE_SEARCH_DOWNLOADS_DISCOVERY_UX_IMPLEMENTATION.md` were audited directly from source:

| Question | Finding in Repository |
|---|---|
| Which route opened Discover? | `Screen.Discover` (`route = "discover"`, `ROUTE_PATTERN = "discover?query={query}"`, `routeFor(query)`) opened `DiscoverScreen` (`DiscoverViewModel`). |
| Which route opened Search? | `Screen.Search` (`route = "search"`) opened `SearchScreen` (`SearchViewModel`). |
| Which screen owned explicit-submit search? | **Both** `SearchViewModel` (`updateQuery()` local only, `submitSearch()` executes) and `DiscoverViewModel` (`updateQuery()` local only, `search()` executes). |
| Which screen was in the navigation menu? | **Bottom nav (`CrimsonFloatingNavBar`)**: `Home`, `Discover` (`Screen.Discover.route`, `Icons.Outlined.Explore`), `Library`, `Activity`. `defaultAeroNavItems` in `AeroComponents.kt` already labeled `Screen.Discover.route` as `"Search"` (`Icons.Outlined.Search`). `Screen.Search` was only reachable from top-bar search icons on `HomeScreen` and `LibraryScreen`. |
| Which screen was the pre-query landing page? | Tapping Tab 2 in the bottom nav opened `DiscoverScreen` (centered `DISCOVER` label, flat `OutlinedTextField`, artwork-free curated text boxes, live Audius `TRENDING & CHARTS`, flat 2-column gradient genre tiles). Tapping the Search icon on Home/Library opened a separate `SearchScreen` (personalized library lists via `SearchLandingPersonalizer` and quick-search chips, but no curated feed, no genre tiles, no metadata filters, no pagination, and no bookmark/add-to-playlist on online tracks). |
| Which screen displayed submitted query results? | Both: `DiscoverResultsContent` (Songs/Albums/Artists/Playlists + metadata filters + pagination + preview hero + save/bookmark + add-to-playlist + 6-status download UI) and `SearchScreenResultsPane` (All/Tracks/Albums/Artists/Playlists, separated local/remote rows, Apple Music `Preview` badge, 6-status download UI, no metadata filters or pagination). |
| Were both destinations useful or redundant? | Redundant and confusing. Previous prompts (`Phase 9.3`, `ARCLUNE_SEARCH_DOWNLOADS_DISCOVERY_UX_IMPLEMENTATION.md`) split improvements across both screens, so users saw different landing pages, different result controls, and no unified `"Search"` entry in the bottom navigation menu. |

---

## 2. Final Decision: Search vs. Discover

Consolidate runtime Search and Discover onto **`DiscoverScreen` + `DiscoverViewModel`** behind the existing locked `Screen.Discover` route (`discover?query={query}`), enriched with `SearchLandingPersonalizer` library sections and redesigned end-to-end.

- **No third search screen** was created.
- **No duplicate runtime search experience** remains: every user entry point opens the single redesigned Search & Discover experience.
- `SearchScreen.kt` and `SearchViewModel.kt` were preserved untouched (not deleted) to follow repository safety rules and keep existing `SearchViewModel*`, `SearchScreenCategoryUiTest`, `Phase93SearchLandingAndHistoryTest`, and `SearchDownloadsDiscoveryUxTest` suites green.

---

## 3. Final Navigation Behavior

- **Locked 4-slot primary bar preserved:** `Screen.bottomNavItems` and `Screen.bottomNavRoutes` remain `["home", "discover", "library", "activity"]`, and `PrimarySwipePolicy.ORDERED_ROUTES` remains `Home ↔ Discover ↔ Library ↔ Activity`. No 5th bottom-nav tab was added.
- **Bottom navigation menu label:** `crimsonBottomNavItems[1]` in `CrimsonComponents.kt` now uses `label = "Search"` and `icon = Icons.Outlined.Search` while keeping `route = Screen.Discover.route` (aligning with `defaultAeroNavItems`).
- **Home & Library Search buttons:** `ArcluneNavGraph.kt` now routes `onNavigateToSearch` on both `HomeScreen` and `LibraryScreen` to `navigatePrimary(Screen.Discover.route)` (single-instance tab switch, pill highlights **Search**, bottom nav stays visible, back returns cleanly).
- **`Screen.Search.route` compatibility:** Direct navigation to `"search"` now renders the same unified `DiscoverScreen` with `showBackButton = true` and `onNavigateBack = { navController.popBackStack() }`.
- **Deep links & fallbacks preserved:** `ActivityScreen` (`onNavigateToDiscover`, artist fallback) and `UnifiedPlayerSheet` (artist/album fallback) continue using `Screen.Discover.routeFor(query)`, preserving query encoding (including literal `+`).
- **Back behavior:** Typing suggestions overlay dismisses first; active query/results return to the Search landing screen; on Landing, system Back follows normal navigation history.
- **Mini-player & download banner:** Remain integrated via `ArcluneNavGraph`'s `Scaffold` `bottomBar` and `innerPadding` bottom clearance.

---

## 4. Redesigned Search Landing Screen & Section Rationale

Rendered by `DiscoverLandingFeed` inside `DiscoverScreen.kt` with components from `SearchDiscoveryComponents.kt`. Every section is backed by genuine data or static curated category definitions (no fabricated charts or placeholder recommendations):

1. **Immersive Search Header (`SearchHeader`):** Compact `SEARCH & DISCOVER` eyebrow + `Search` title, dominant glassmorphic search pill (`BasicTextField`, leading search icon, clear `X`, explicit crimson submit button when non-blank, `ImeAction.Search`). Typing updates local state only and displays `SearchTypingSuggestionsOverlay` (direct `"Search for \"<query>\""` submit row + Room history prefix matches via `SearchLandingPersonalizer.buildPrefixSuggestions`).
2. **Recent Searches (`SearchLandingRecentSection`):** Genuine Room `search_history` entries only (hidden when idle and empty; gentle empty note only when focused with empty history). Matches genuine local library artwork URIs when available (`libraryArtworkByQuery`), otherwise uses a crisp history icon badge. Supports tap-to-reuse, per-row remove, and Clear.
3. **Jump Back In (`SearchJumpBackInSection`):** Shown only when `landingRecentlyPlayed` is non-empty (excluding `musopen` / `internet_archive`). Reuses Home's `JumpBackInTile` (2-column grid for ≥ 4 tracks, horizontal artwork rail for 1–3).
4. **Curated Collections (`SearchCuratedCollectionsShelf`):** Shown only when `curatedCollections` is non-empty. Uses real `PlaylistCoverArt` with genuine 4-tile artwork collages loaded via `musicRepository.getPlaylistSongs(id)` (`curatedCollectionCovers`), gradient scrim, optional `CURATED` micro-tag, title, and track count. Compact `146 × 142 dp` cards.
5. **Live Discovery Feed (`TRENDING & CHARTS`):** Shown only when `GetDiscoverFeedUseCase` returns real items (Audius `getTrending`, excluding `musopen` and `internet_archive`). Positioned directly beneath Curated Collections so live music stays visible above the fold. Includes full capability badges, download status, save, add-to-playlist, and long-press track details.
6. **Explore Music & Moods & Focus (`SearchExploreCategoriesSection`):** Intentional 2-column grid of curated static genres (Lo-Fi, Electronic, Indie, Jazz, Hip-Hop, Rock, Classical, Synthwave) and moods (Ambient, Acoustic, Piano, Late Night). Crafted multi-stop tonal gradients, subtle corner sheen, rotated low-opacity icon motif, concise mood subtitle, `68 dp` height, press scale feedback. Tapping executes an explicit category search immediately.
7. **Personal Library Shelves (`SearchLibraryTrackSection`):** `Favorites`, `From Your Library` (personalized suggestions from `SearchLandingPersonalizer`), and `From Your Playlists`, deduplicated across sections and hidden when empty.
8. **Empty / Offline / Refresh states:** `ArclunePullToRefreshBox` invokes `viewModel.refreshLanding()` (refreshes both live feed and personal library landing data). When offline or empty without dynamic items, `SearchLandingEmptyNote` offers clear guidance/retry while keeping genre/mood browsing usable.

---

## 5. Submitted Query Results Screen

When the user submits a query (keyboard Search, submit icon, category tile, suggestion, recent search, or deep-link `initialQuery`):

- **Compact Results Header:** Collapses the landing title row, shows a leading back arrow (returns smoothly to Landing), preserves the editable query pill with clear and submit controls, and shows a `"Tap Search to update results"` / `"Search now"` cue whenever `uiState.hasPendingQueryEdit` is true (preserving explicit-submit-only provider search).
- **Category & Refinement Filters:** Primary chips (`All`, `Songs`, `Albums`, `Artists`, `Playlists`) with live result counts (`· count` when > 0), plus secondary refinement chips (`Full Play`, `Preview`, `South Asia`, `East Asia`, `Global Indie`, provider filters when > 1 provider, genre filters, and `Reset filters` when active).
- **Results Hierarchy:**
  - **Active Preview Hero:** Preserves `DiscoverHero` (including Sketch torn-paper framing when Sketch variant is active) when previewing a track.
  - **Top Result Card (`All` tab, no active preview):** Compact glassmorphic card (`SearchTopResultLocalCard` / `SearchTopResultDiscoveryCard`) promoting the best match with `72 dp` artwork, artwork-palette gradient tint, capability badge, duration, direct Play/Preview button, Save button, and long-press Track Details.
  - **Online Catalog & In Your Library:** Distinct song sections using `DiscoveryItemRow` and `SongItemRow`.
  - **Artists:** Profile-style `SearchResultsArtistRow` with `54 dp` circular portrait, library/provider subtitle, and chevron gated on `routeId != null`.
  - **Albums:** Cover-led horizontal `SearchResultsAlbumShelf` on `All`; structured `56 dp` `SearchResultsAlbumRow` rows on `Albums`, with chevron gated on `routeId != null`.
  - **Playlists:** `PlaylistItemRow` with real cover collages when available.
  - **Pagination:** Styled `LoadMoreButton` for tracks, albums, and artists.
- **Full-Track & Preview Integrity Preserved:**
  - YTM full-track discovery priority, ranking, deduplication, resolution coordinator, and `PlaybackResolutionBanner` are completely unchanged.
  - `SearchCapabilityBadge` distinguishes `FULL PLAY`, `PREVIEW`, `PLAYING PREVIEW`, and `ONLINE`. Apple Music (`itunes`) preview-only items are explicitly guarded in both `DiscoveryItemRow` and `SearchTopResultDiscoveryCard` so they never display as full tracks.
  - All 6 canonical download statuses (`COMPLETED` verified offline vs re-download, `QUEUED`, `DOWNLOADING`, `PAUSED`, `FAILED`, `CANCELLED`) remain intact.
- **State Handling:** Single-list `paneAlpha` fade (`160 ms` normal, `0 ms` reduced motion) across Loading (`DiscoverSearchLoading` 7-bar equalizer), Error (offline/retry), Empty (differentiating `"No matches for these filters"` with `Clear filters` from `"No results for \"<query>\""`), Partial provider warning banner, Offline banner, Pull-to-refresh (`viewModel.retry()`), and preserved `LazyListState` scroll positions for Landing and Results.

---

## 6. Design System & Performance Effects Reused

Reused directly from Home, Full Player, and shared ARCLUNE primitives without adding blur over scrolling lists:

- **Palette & Typography:** `ArcluneTheme.colors`, `ArcluneTheme.spacing`, `ArcluneTheme.cornerRadius`, `MaterialTheme.typography` (locked Graphite & Classic Crimson palette).
- **Atmospheric Backdrop:** `SearchAtmosphereBackdrop` echoes Home/Player tonal depth using pure vertical + radial gradient draws tinted by `rememberArtworkPalette(...)` (no full-screen `Modifier.blur()` or offscreen compositing passes over lists).
- **Top Edge Transition:** `TopEdgeFadeScrim` triggered by `derivedStateOf` scroll offset (matching `HomeScreen`).
- **Components & Motion:** `JumpBackInTile`, `ArcluneArtwork`, `PlaylistCoverArt`, `ArcluneChip`, `ArcluneIconButton`, `ArclunePullToRefreshBox`, `DiscoverSearchLoading`, `PlaybackResolutionBanner`, `EmptyState`, `arclunePress`, `arcluneDesktopHover`, `ArcluneHaptics`, and `ArcluneTheme.isReducedMotion` throughout.

---

## 7. Files Changed

### Modified (existing)
- `app/src/main/java/com/arclune/ui/components/CrimsonComponents.kt` — Relabeled `crimsonBottomNavItems[1]` to `"Search"` with `Icons.Outlined.Search` on `Screen.Discover.route`.
- `app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt` — Routed Home/Library `onNavigateToSearch` to `navigatePrimary(Screen.Discover.route)` and pointed `Screen.Search.route` to the unified `DiscoverScreen(showBackButton = true, ...)`.
- `app/src/main/java/com/arclune/ui/discover/DiscoverViewModel.kt` — Preserved `@Inject` constructor; added `submittedQuery`, `hasPendingQueryEdit`, `hasActiveMetadataFilters`, `hasAnyRawSearchResults`, `hasAnyLandingContent`, `countForCategory()`, `SearchLandingPersonalizer` integration, curated playlist collage loading, `libraryArtworkByQuery`, `playLandingSong()`, `refreshLanding()`, and landing preservation across `clearSearch()`.
- `app/src/main/java/com/arclune/ui/discover/DiscoverScreen.kt` — Complete redesign of Landing and Results panes, `TopEdgeFadeScrim`, `ArclunePullToRefreshBox`, single-list `graphicsLayer` transition, `Top Result` card, explicit `FULL PLAY` vs `PREVIEW` pills, filter-empty recovery, and preserved `RecentSearchesSection`, `DiscoverHero`, `DiscoverArtworkThumbnail`, and resolver helpers.
- `app/src/test/java/com/arclune/ui/navigation/Phase2NavigationShellTest.kt` — Updated `crimsonBottomNavItems` expected label from `"Discover"` to `"Search"` while preserving the 4 locked route assertions.
- `app/src/test/java/com/arclune/ui/discover/DiscoverRepairRegressionTest.kt` — Updated tab selector assertion to `"Search"` and switched two Robolectric Compose tests to the repository's `Recomposer` + `BroadcastFrameClock` harness.
- `app/src/test/java/com/arclune/ui/discover/Phase3SearchConsolidationTest.kt` — Aligned stale pre-Phase-1 auto-debounce expectation with explicit-submit-only behavior (asserting typing does not search, then submitting via `vm.search()`).

### Added
- `app/src/main/java/com/arclune/ui/discover/SearchDiscoveryComponents.kt` — Modular Search & Discover UI components (backdrop, header, typing suggestions overlay, recent searches, Jump Back In, curated collections shelf, genre/mood catalog & tiles, library track rail, offline/empty note, Top Result cards, capability badge, album shelf/rows, artist rows).
- `app/src/test/java/com/arclune/ui/discover/ImmersiveSearchExperienceTest.kt` — Unit + Robolectric Compose suite covering bottom-nav `"Search"` labeling & 4 locked routes, personal library landing population & exclusion of `musopen`/`internet_archive`, `clearSearch()` landing preservation, `hasPendingQueryEdit` explicit-submit tracking, `refreshLanding()`, metadata filter reset/recovery, and rendered Landing → category tile submit → `Top Result` + `FULL PLAY` vs `PREVIEW` → clear back to Landing.
- `docs/ARCLUNE_SEARCH_DISCOVERY_IMMERSIVE_REDESIGN.md` — This report.

---

## 8. Tests Added & Results

- **`ImmersiveSearchExperienceTest` (6 tests):** All passed (verified in targeted run `task-160`).
- **Targeted suite (`task-160`):** Ran 131 tests across:
  - `com.arclune.ui.discover.*`
  - `com.arclune.ui.search.*`
  - `com.arclune.ui.navigation.{NavigationDestinationsTest,Phase2NavigationShellTest,PrimarySwipePolicyTest}`
  - `com.arclune.ux.*`
  - `com.arclune.stabilization.PerformanceAndStabilizationRegressionTest`
  - `com.arclune.ui.player.{PlayerExperienceRefinementTest,PlayerContextualNavigationTest}`
  - Result: **129/131 passed** (`assembleDebug` **BUILD SUCCESSFUL**); only the 2 `DiscoverRepairRegressionTest` Robolectric tests lacking `BroadcastFrameClock` failed.
- **`DiscoverRepairRegressionTest` follow-up (`task-183`):** After switching those 2 tests to `Recomposer` + `BroadcastFrameClock`, **6/6 passed** (`BUILD SUCCESSFUL`).
- **Formatting / whitespace check:** `git diff --check` exited **0**.
- **Unrelated pre-existing failure noted (`task-105`):** `CollectionDetailNavigationIntegrationTest.libraryToAlbumToArtistCrossNavigation_andBackStack_preserveCanonicalIdsAndLibraryState` failed at line 355 (tapping Queen's `"Greatest Hits"` card on untouched `LibraryScreen`).

---

## 9. Build Result

- `./gradlew assembleDebug`: **BUILD SUCCESSFUL** (zero errors; zero compiler warnings in modified/added Search & Discover files; only pre-existing deprecation warnings in untouched lines and `Kapt` / `syncCuratedPlaylists` standard messages).
- Note: Running Gradle automatically executes the repo's `syncCuratedPlaylists` task, which synced `curated_playlists.json` (2 playlists: `"Dil Se, For You"`, `"Somewhere Between"`).

---

## 10. Remaining Limitations

- **No physical/emulator device connected (`adb devices` empty):** Runtime rendering, keyboard animations, gesture physics, pull-to-refresh feel, audio playback handoff, and low-end frame pacing were **not** verified on a device.
- **Recent-search artwork:** `SearchHistoryEntity` stores only `query` and `searchedAt` (kept without a Room schema migration), so recent-search thumbnails appear only when a query matches an existing local library song, album, or artist; otherwise a clean icon badge is shown.
- **Full unmodified test suite:** The full app-wide `./gradlew testDebugUnitTest` across unrelated packages was not run; `CollectionDetailNavigationIntegrationTest` line 355 remains noted as an unrelated pre-existing failure.
- **Legacy unused runtime screen:** `SearchScreen.kt` and `SearchViewModel.kt` remain in the repo (unwired at runtime) to preserve existing tests and comply with repository safety rules.

---

## 11. Device Playtest Checklist

- [ ] Bottom nav pill displays **Home · Search · Library · Activity** (4 tabs; Tab 2 uses the Search icon and opens the redesigned Search landing screen).
- [ ] Horizontal swipe between **Home ↔ Search ↔ Library ↔ Activity** works cleanly.
- [ ] Tapping the Search icon on **Home** or **Library** switches cleanly to the single Search destination without stacking a duplicate screen.
- [ ] Direct navigation to `"search"` opens the same screen with a working Back button.
- [ ] Search landing screen shows atmospheric gradient header, crisp typography, status-bar edge-to-edge alignment, Recent Searches (genuine history only, tap-to-search, remove X, Clear), Jump Back In, artwork-backed Curated Collections, live `TRENDING & CHARTS` (when online), Explore Music genres & Moods & Focus tiles, and personal library shelves (when populated).
- [ ] Typing characters updates the query and opens prefix suggestions without firing provider requests until keyboard Search, the submit button, or `"Search for \"<query>\""` is tapped.
- [ ] Editing a submitted query displays `"Tap Search to update results"` / `"Search now"` while keeping existing results visible.
- [ ] Category chips (`All`, `Songs`, `Albums`, `Artists`, `Playlists`) and refinement chips (`Full Play`, `Preview`, regions, providers, genres, `Reset filters`) filter accurately and handle filter-empty states cleanly.
- [ ] `Top Result` card, cover-led `Albums` shelf (`All`) / rows (`Albums`), profile-style `Artists` rows, and `Songs` rows look balanced and maintain 48dp touch targets.
- [ ] YouTube Music full tracks show `FULL PLAY` and resolve cleanly; Apple Music preview-only tracks show `PREVIEW` and never appear as full tracks.
- [ ] All 6 download states display accurately, and mini-player + download activity banner stay clear of scrolling content and hide properly when the keyboard is open.
- [ ] Pull-to-refresh works on both Landing and Results; offline mode shows clean fallback messaging while keeping genre/mood tiles and local results usable.
- [ ] Navigating from Results to Album/Artist/Playlist detail and pressing Back restores query, filters, and scroll position.
- [ ] Reduced-motion setting disables fade animations cleanly.

---

## 12. Preservation of Previous Changes

- Zero commits were created.
- Zero `git reset`, `git checkout`, `git revert`, `git stash`, or `git clean` operations were executed.
- All pre-existing uncommitted work across the repository (providers, downloads, lyrics, playback, Home, Library, Player, Room, theme tokens, docs) was left completely intact.
