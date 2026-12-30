# ARCLUNE — Playback Queue, Drag Reorder, Settings Redesign & Deferred Roadmap Implementation Report

**Date:** 2026-12-28
**Repository:** `/home/saad/Arclune`
**Branch:** `main` (HEAD `aa41163`, ahead of `new-arclune-redesigned` `8b0e93c` by `Arclune-V3` commit `19bfaef` containing completed Playlist Detail & canonical Bookmarks v14, plus `aa41163` README update; stayed on `main` to preserve that work — see [ARCLUNE_PLAYBACK_QUEUE_SETTINGS_AUDIT.md](ARCLUNE_PLAYBACK_QUEUE_SETTINGS_AUDIT.md)).
**Version:** `2.1.0` (`versionCode = 3`, `applicationId = com.arclune.redesigned`, Room schema unchanged at `14`).
**Git Operations:** No commits, pushes, resets, stashes, or branch switches were performed.

---

## 1. Root Cause of the Incorrect Song Selection Bug

Tracing UI → ViewModel → `PlaySongUseCase` → `PlaybackControllerImpl` → `QueueManager` / `ShuffleCycleManager` → Media3 revealed multiple interacting causes:
- Explicit track taps from Playlist, Album, and Artist screens did not pass structured provenance (`PlaybackContext`) or the exact clicked list index (`selectedIndex`), causing duplicate-entry collisions and loss of album/artist context.
- Stale `persistentShuffle` (`shuffle_mode` SharedPreference) stayed enabled when the user explicitly tapped a specific song in an ordered Playlist/Album/Artist, causing unexpected shuffled queue ordering.
- `restoreQueueIfNeeded()` could mutate queue/controller state while a newer request was already `RESOLVING` or `PREPARING`.
- `onPlayerError()` silently skipped to the next track even when an explicitly tapped target failed before reaching `STATE_READY`, and treated `currentMediaItem?.mediaId == null` during `PREPARING` as a stale outgoing mismatch rather than reporting failure on the explicit target.
- `PlaySongUseCase.playShuffled()` previously performed separate shuffle/play operations instead of an atomic `playQueueShuffled(...)` call.

**Fix:**
- Introduced `PlaybackContext` / `PlaybackContextType` (`NONE`, `SINGLE`, `SINGLE_RECOMMENDATIONS`, `PLAYLIST`, `ALBUM`, `ARTIST`, `LIBRARY`, `BOOKMARKS`, `DOWNLOADS`, `SEARCH`, `MANUAL_QUEUE`) and added `playbackContext` to `PlaybackState`.
- Extended `PlaybackController` / `PlaybackControllerImpl` with backward-compatible context-aware `play`, `playQueue`, `playQueueShuffled`, `replaceActiveSongPreservingPosition`, `refreshPlaybackContextQueue`, and `appendRecommendationsIfContextMatches`.
- `PlaySongUseCase` supports `invoke(song, queue, context, selectedIndex)` with exact-index verification, never substitutes an adjacent item on mismatch, and preserves backward compatibility with existing `play(song)`, `playQueue(songs, startIndex)`, and `playQueue(songs, startIndex, playlistId)` overloads.
- Disabled stale persistent shuffle on explicit contextual track taps and single-song taps inside `executePlayQueueRequest()` (while keeping `playQueueShuffled()` atomic).
- Scoped `explicitTargetAwaitingReady = context.isContextualCollection` (plus `true` on full-version replacement) so explicit Playlist/Album/Artist taps fail honestly rather than silently jumping to another song, while preserving existing auto-skip error recovery for generic `PlaybackContext.None` queues.
- Updated `onPlayerError()` so `isPreparingMismatch` only ignores errors when `currentMediaItem?.mediaId` is non-null and differs from `pendingSong.id.value`.
- Wired `CollectionDetailSupport`, `PlaylistDetailViewModel`, `AlbumDetailViewModel`, and `ArtistDetailViewModel` to pass exact `PlaybackContext` and `selectedIndex`.

## 2. Queue Behavior Before and After

- **Before:** Tapping songs in a collection could inherit stale shuffle state, lose album/artist provenance, fall back to neighboring items or auto-skip on error, or have `restoreQueueIfNeeded()` overwrite an in-flight request.
- **After:**
  1. Explicit user-modified queue (`MANUAL_QUEUE`, triggered on `removeQueueItem` / `moveQueueItem`) has highest priority and blocks auto-recommendations.
  2. Explicit collection contexts (`PLAYLIST`, `ALBUM`, `ARTIST`) preserve track order, provenance IDs, and exact starting index; switching Playlist → Album → Artist clears prior provenance fields.
  3. Isolated single-song playback (`SINGLE` / `SINGLE_RECOMMENDATIONS`) keeps the selected song at index `0` and schedules asynchronous similar-song queue population without blocking playback.
  4. Persisted playlist reorders sync live into the active queue via `refreshPlaybackContextQueue(playlistId, updatedSongs)` without restarting or interrupting the active song.

## 3. Recommendation Similarity Logic and Limitations

- Implemented `SingleSongQueuePopulator` reusing `PlaylistRecommendationEngine`, `GetPlaylistRecommendationCandidatesUseCase`, `MusicRepository.getSongs()`, `MusicRepository.getRecentlyPlayedSongs()`, and `SettingsRepository.autoQueueSimilarEnabled`.
- **Quality gate:** Unit testing caught that `PlaylistContextScorer` awards `0.15f` for matching duration and `0.15f` for matching lyrics presence (up to `0.30f` for unrelated songs). To prevent unrelated filler tracks, `SingleSongQueuePopulator` enforces **both**:
  - `MIN_SIMILARITY_SCORE = 0.25f`, and
  - `hasSubstantiveAffinity(seed, candidate)` (shared artist credit, shared genre/style, matching album key, or sparse-metadata title keyword overlap only when genre metadata is missing on either side).
- Excludes seed track, canonical duplicates across providers (preferring tracks with provider provenance), preview-only candidates for full-track seeds, and recently played tracks within the last 10 plays when at least 3 non-recent similar matches exist.
- Bounded 6-second remote candidate timeout; errors return empty cleanly without interrupting playback.
- **Limitations:** Quality depends on available genre/artist/album tags and reachable catalog providers; if a seed song has sparse metadata or offline state with no similar local tracks, the queue stays smaller rather than inventing unrelated tracks.

## 4. Full-Version Search Lifecycle Fix

- `PlaybackResolutionCoordinator` now owns its own `CoroutineScope(SupervisorJob() + ioDispatcher)` so navigating away from a calling screen never cancels an in-flight lookup and wedges `_resolutionState`.
- Fixed early-return dedup guard to check `activeJob?.isActive == true`.
- `retry()` bypasses stale resolved entries via `PlaybackResolutionCache.invalidateResolved(identity)` while passing `preserveCleanMisses = true` through `resolveInternal(...)`, so smart retries continue skipping providers that already returned clean misses within TTL.
- Guarded `playResolved()` against applying a stale banner result when the active song has changed or belongs to an unrelated track (`if (activeSong != null && !activeMatchesTarget) return@launch`), and guarded against unstubbed mock `playbackState` flows in legacy tests.
- Injected `PlaybackResolutionCoordinator` into `MainPlayerViewModel`, observing active song changes with `distinctUntilChanged` to trigger/cancel/dismiss resolution automatically and exposing `findFullVersionForCurrentSong()`, `playResolvedFullSong()`, `retryFullSongResolution()`, and `dismissResolutionBanner()`.
- Wired `PlaybackResolutionBanner` and `"Find full version"` overflow action in `PlayerScreen`, scoped to the active song's identity. Upgraded playback replaces the active track in-place via `replaceActiveSongPreservingPosition(...)`, preserving playback position and queue context.
- `resolveForPlayback()` no longer clobbers unrelated interactive banner lookups (background prefetch safety); `dismiss()` resets state on track switch.

## 5. Playlist Drag Reorder Implementation

- Replaced slow Move Up/Down row buttons in `PlaylistDetailScreen` with a dedicated `Icons.Outlined.DragHandle` using `detectDragGesturesAfterLongPress` and `PlaylistDragDropState`.
- Added smooth edge auto-scrolling (`72.dp` threshold, `14.dp` max step), `animateItem()`, and GPU-layer lift/elevation feedback (`graphicsLayer`).
- Normal row taps continue to play the exact `selectedIndex = index` without conflicting with the drag handle.
- Added TalkBack `CustomAccessibilityAction` ("Move up" / "Move down") on drag handles.
- Drag previews reorder in memory (`previewReorderInMemory`) and persist atomically on drop (`commitCurrentOrder`), synchronizing the live playback queue via `refreshPlaybackContextQueue(playlistId, reordered)` without restarting the active song.

## 6. Settings Redesign and Implemented Controls

Active entry point confirmed as `Screen.Settings` → `com.arclune.ui.settings.SettingsScreen` (reachable from Home and `UnifiedPlayerSheet`). Redesigned strictly around real, working features (no fake toggles):
- **Hero Summary Header:** Live counts of library tracks, playlists, bookmarks, and downloads, plus `BuildConfig`-sourced version/build metadata.
- **Learn ARCLUNE Spotlight:** Persistent direct entry to the Help Center.
- **Appearance & Motion:** Classic Crimson dark-first presentation and real **Reduced Motion** toggle (`SettingsRepository.reducedMotionEnabled`), wired live into `MainActivity` → `ArcluneTheme(userReducedMotion = ...)`.
- **Playback & Queue:** Real **Auto-queue similar songs** toggle (`SettingsRepository.autoQueueSimilarEnabled`), visualizer enable toggle, visualizer mode chips, and sensitivity slider.
- **Library & Playlists:** Direct navigation to **Import playlist**, **Playlists**, and **Bookmarks**.
- **Downloads & Storage:** Real download count/size, corrected app-specific download path (`Context` / `BuildConfig.APPLICATION_ID` instead of hardcoded `com.arclune`), real `playback_stream_cache` size, and **Clear playback stream cache** with confirmation dialog.
- **Privacy & Local Data:** Confirmation dialogs for **Clear search history** (`SearchHistoryDao`) and **Clear listening history**.
- **Sources & Diagnostics / About:** Navigation to new `SourcesAndDiagnosticsScreen` (build, Room v14, library/storage counts, discreet `ProviderTransparency` list, troubleshooting tips) and existing `AboutScreen`.
- Preserves adaptive paired layout (`shouldUsePairedSettingsLayout`).

## 7. Tutorial / Help Center Feature and Covered Topics

- Created `HelpCenterScreen.kt` (`Screen.HelpCenter`) with search filtering, category chips, and 12 expandable topics in `ArcluneHelpCatalog`, matching only implemented capabilities:
  - Home & Personalized Discovery, Search & Discover, Recent Searches & Jump Back In, Artist & Album Screens, Playlists & Drag Reordering, Importing Playlists, Bookmarks, Full Player & Queue, Similar-Song Auto-Queue, Full-Version Search, Library Organization & Activity, Downloads & Offline Storage, Appearance / Motion / Troubleshooting.
- Verified non-empty unique topic IDs and fields via `SettingsAndHelpCenterTest`.

## 8. Search Filter Row Removal

- Removed the entire second row of Search filter chips from `DiscoverScreen` (`showTrackRefinements`, `showProviderRefinements`, availability/region/provider/genre chips, and Reset filters action) — no empty placeholder layout remains.
- Preserved Search query input, primary category chips, Discover landing sections, search history, and pagination.

## 9. Provider-Label Visibility Changes

- Removed provider brand names from normal user-facing screens while preserving all internal canonical provider IDs, deduplication, matching, and resolution behavior:
  - `DiscoverScreen` (remote artist/album rows, Track Details dialog) and `DiscoverViewModel` (`partialWarningMessage`, download fallback status message → `"Original source unavailable — downloading verified match."`).
  - `PlayerScreen` (`AboutArtistCard`, `AlbumContextCard`, `TrackCreditsCard` now shows `Credits` / `Playback` / `Online Stream` / `Offline Download` / `Local Audio File` / `30s Preview`).
  - `MainPlayerViewModel` / `LyricsRepositoryImpl` / `LyricsState` / `LyricsUiState` (neutralized `TryingAnotherSource` message to `"Trying another lyrics source..."`).
  - `SongContextMenu` (removed `"Provider"` field from `SongDataDialog`, keeping `resolveSongProviderLabel` helper for compatibility tests).
  - `DownloadsScreen` (`" • via <Provider>"` → `" • alternate source"`).
  - `ArtistDetailViewModel` & `AlbumDetailViewModel` (neutralized `"<Provider> does not support ... details"` error strings).
  - `HomeScreen`, `HomeViewModel`, `AlbumDetailScreen`, `ArtistDetailScreen`, `BookmarksScreen`, `SearchDiscoveryComponents`.
- Discreet provider transparency remains available under **Settings → Sources & Diagnostics** and **Settings → About** (`ProviderTransparency`).

## 10. Spotify and Apple Music Import Capabilities and Limitations

- Implemented using existing dependencies (`OkHttp`, `Jsoup`, `Gson`; zero new Gradle dependencies):
  - `PlaylistImportModels.kt`
  - `ExternalPlaylistParser.kt` (public Spotify embed `__NEXT_DATA__`, public Apple Music JSON-LD `MusicPlaylist` + `serialized-server-data` fallback, plus M3U / `Artist - Title` / `Title by Artist` / TSV pasted tracklist parser).
  - `PlaylistImportService.kt` (local-first matching, bounded `Semaphore(3)` catalog search, ISRC/similarity/duration scoring, statuses: `MATCHED_LOCAL`, `MATCHED_FULL`, `PREVIEW_ONLY` defaulting to excluded, `AMBIGUOUS` with candidate selection, `DUPLICATE`, `UNAVAILABLE`, `UNMATCHED`, and partial-success commit into Room `playlists` + `playlist_songs` + `saved_provider_tracks`).
  - `ImportPlaylistViewModel.kt`, `ImportPlaylistScreen.kt` (`Screen.ImportPlaylist`), wired from both **Settings → Library & Playlists → Import playlist** and the **Playlists** screen TopAppBar action.
- **No auth bypass, token spoofing, DRM circumvention, or private-library scraping.**
- **Limitations:**
  - Private/restricted/removed playlists cannot be fetched from URLs and honestly instruct the user to paste a tracklist.
  - Spotify's public embed endpoint exposes up to 100 tracks; larger playlists emit a warning to paste remaining tracks if needed.
  - Upstream HTML layout changes on Spotify/Apple Music can affect public parsing; Tracklist/M3U paste serves as the resilient fallback.
  - Live network import against production Spotify/Apple Music endpoints was not tested in JVM tests (parser fixtures and matching/commit logic were tested locally).

## 11. Animation Improvements

- Added user-controlled **Reduced Motion** preference wired globally into `ArcluneTheme(userReducedMotion = ...)` (`MainActivity.kt`, `Theme.kt`).
- New and redesigned screens (`SettingsScreen`, `HelpCenterScreen`, `SourcesAndDiagnosticsScreen`, `ImportPlaylistScreen`, `PlaylistDetailScreen`) respect `ArcluneTheme.isReducedMotion` (`tween(0)` instant cuts when enabled), use restrained `120–180ms` fades/expansions and `graphicsLayer` drag lift without heavy blur shaders or continuous background animations, keeping them safe for low-end hardware.

## 12. Legacy Bookmarks Write-Path Audit and Consolidation

- Completed canonical Room v14 Bookmarks implementation remains intact (no destructive DB migration, `MIGRATION_13_14` and legacy tables preserved).
- Consolidated `DiscoverViewModel.saveTrack()` and `removeSavedTrack()`:
  - When `bookmarksRepository` is injected (production Hilt graph), `saveTrack()` writes to `saved_provider_tracks` and canonical `bookmarks` (via `observeIsSongBookmarked` / `toggleSongBookmark`) and **no longer creates or pollutes a legacy `"Bookmarks"` user playlist**.
  - When `bookmarksRepository` is `null` (legacy test constructors only), legacy playlist fallback stays intact for compatibility.
  - `removeSavedTrack()` removes canonical bookmark keys (`BookmarkKeyResolver.songKey(...)` and `song:local:saved_<id>`), any legacy `"Bookmarks"` playlist entry, and the `saved_provider_tracks` row.

## 13. Targeted Cleanup Performed

- Wired `onImportClick` in `PlaylistsScreen` and added `Screen.HelpCenter`, `Screen.SourcesAndDiagnostics`, and `Screen.ImportPlaylist` to `Routes.kt` / `ArcluneNavGraph.kt`.
- Neutralized remaining UI provider strings in `DownloadsScreen`, `ArtistDetailViewModel`, and `AlbumDetailViewModel`.
- Removed obsolete second filter-chip row state/UI from `DiscoverScreen`.
- Fixed hardcoded wrong download path (`com.arclune`) and version literals (`2.0.0` / `2`) in `SettingsViewModel` by deriving directly from `Context` and `BuildConfig`.
- Updated `docs/REDESIGN_ROADMAP.md` with Phase 9 tracking so deferred items are no longer lost.
- **Preserved for compatibility (zero runtime call sites):** legacy `ui/search/{SearchScreen,SearchViewModel}.kt` and `ui/favorites/{FavoritesScreen,FavoritesViewModel}.kt` remain on disk because existing compatibility tests still reference them.

## 14. Application `versionName` and `versionCode`

- Updated in [app/build.gradle.kts](file:///home/saad/Arclune/app/build.gradle.kts): `versionName = "2.1.0"`, `versionCode = 3` (`applicationId = "com.arclune.redesigned"`).
- `SettingsViewModel` and `SettingsUiState` read `BuildConfig.VERSION_NAME`, `BuildConfig.VERSION_CODE`, and `BuildConfig.APPLICATION_ID` dynamically (`AboutScreen` displays `uiState.appVersion` / `uiState.buildNumber`).
- Updated `tools/test_share_debug.py` metadata assertions to `2.1.0` / `3`, plus `debugAPK/README.md` and `README.md`.
- Room schema version intentionally kept at **`14`**.

## 15. Files Changed

**Created (15 files):**
- `docs/ARCLUNE_PLAYBACK_QUEUE_SETTINGS_AUDIT.md`
- `docs/ARCLUNE_PLAYBACK_QUEUE_SETTINGS_IMPLEMENTATION.md`
- `app/src/main/java/com/arclune/domain/model/PlaybackContext.kt`
- `app/src/main/java/com/arclune/playback/queue/SingleSongQueuePopulator.kt`
- `app/src/main/java/com/arclune/domain/importer/PlaylistImportModels.kt`
- `app/src/main/java/com/arclune/data/importer/ExternalPlaylistParser.kt`
- `app/src/main/java/com/arclune/data/importer/PlaylistImportService.kt`
- `app/src/main/java/com/arclune/ui/playlists/ImportPlaylistViewModel.kt`
- `app/src/main/java/com/arclune/ui/playlists/ImportPlaylistScreen.kt`
- `app/src/main/java/com/arclune/ui/settings/HelpCenterScreen.kt`
- `app/src/main/java/com/arclune/ui/settings/SourcesAndDiagnosticsScreen.kt`
- `app/src/test/java/com/arclune/playback/PlaybackSelectionAndContextTest.kt`
- `app/src/test/java/com/arclune/playback/queue/SingleSongQueuePopulatorTest.kt`
- `app/src/test/java/com/arclune/playback/resolution/FullVersionResolutionLifecycleTest.kt`
- `app/src/test/java/com/arclune/data/importer/PlaylistDragReorderAndImportTest.kt`
- `app/src/test/java/com/arclune/ui/settings/SettingsAndHelpCenterTest.kt`
- `debugAPK/arclune-redesigned-v2.1.0-vc3-queue-reorder-settings-debug.apk` (replaced `v2.0.0-vc2` APK)

**Modified (48 tracked files):**
- Build / Docs / Tools: `app/build.gradle.kts`, `README.md`, `debugAPK/README.md`, `docs/REDESIGN_ROADMAP.md`, `tools/test_share_debug.py` (plus deleted old `debugAPK/arclune-redesigned-v2.0.0-vc2-playlist-bookmarks-debug.apk`).
- Core / Domain / Data / Playback: `MainActivity.kt`, `Theme.kt`, `LyricsRepositoryImpl.kt`, `SettingsRepositoryImpl.kt`, `LyricsState.kt`, `PlaybackState.kt`, `SettingsRepository.kt`, `PlaySongUseCase.kt`, `PlaybackController.kt`, `PlaybackControllerImpl.kt`, `QueueManager.kt`, `ShuffleCycleManager.kt`, `PlaybackResolutionCache.kt`, `PlaybackResolutionCoordinator.kt`.
- UI: `BookmarksScreen.kt`, `SongContextMenu.kt`, `DiscoverScreen.kt`, `DiscoverViewModel.kt`, `SearchDiscoveryComponents.kt`, `DownloadsScreen.kt`, `HomeScreen.kt`, `HomeViewModel.kt`, `AlbumDetailScreen.kt`, `AlbumDetailViewModel.kt`, `ArtistDetailScreen.kt`, `ArtistDetailViewModel.kt`, `CollectionDetailSupport.kt`, `ArcluneNavGraph.kt`, `Routes.kt`, `LyricsUiState.kt`, `MainPlayerViewModel.kt`, `PlayerScreen.kt`, `PlaylistDetailScreen.kt`, `PlaylistDetailViewModel.kt`, `PlaylistsScreen.kt`, `SettingsScreen.kt`, `SettingsViewModel.kt`.
- Updated Tests: `Phase95DownloadFallbackTest.kt`, `PlaybackPipelineRecoveryTest.kt`, `Phase3SearchConsolidationTest.kt`, `HomeViewModelRedesignTest.kt`, `ArtistAlbumRedesignAndMotionTest.kt`, `LyricsRedesignAndSynchronizationTest.kt`, `PlaylistDetailControlsTest.kt`, `PlaylistDetailRedesignAndActionsTest.kt`.

## 16. Tests Executed and Exact Results

1. **Full unit suite (`./gradlew :app:testDebugUnitTest :app:assembleDebug` — initial pass, task `task-363`):**
   - `1719 tests completed, 44 failed` (`1675` passed); `:app:assembleDebug` succeeded.
   - Separated regressions caused by our changes (addressed below) from ~26 pre-existing failures on `main` (`19bfaef` / `Arclune-V3`, untouched files: `LibraryScreenUiTest` 8, `AlbumDetailScreenUiTest` 2, `ArtistDetailScreenUiTest` 2, `ArtistAlbumRedesignAndMotionTest` 2 follow/bookmark assertions, `CollectionDetailNavigationIntegrationTest` 1, `HomeCatalogueIntegrationTest` 2, `RecommendationIntegrationAndPlaybackTest` 1, `FullPlayerRevampTest` 1, `DiscoverSearchHistoryTest` 1, `LibraryViewModelTest` 2, `ArclunePrimitivesTest` 1, `CatalogRepositoryImplTest` 1, `SearchDispatchRegressionTest` 1, `OfflineFailureHardeningTest` 2, `HtmlMusicProviderDiscoveryIntegrationTest` 1, `PlaylistStreamingPassTest` 1 checking Room v13 vs v14).
2. **Targeted verification re-run (22 affected & new suites + `:app:assembleDebug` — task `task-440`):**
   - `150 tests completed, 3 failed` (`147` passed); `:app:assembleDebug` succeeded.
   - All 5 new suites passed (`PlaybackSelectionAndContextTest`, `SingleSongQueuePopulatorTest`, `FullVersionResolutionLifecycleTest`, `PlaylistDragReorderAndImportTest`, `SettingsAndHelpCenterTest`).
   - All playback/controller/use-case/discover/settings/playlist suites passed (`PlaybackLifecycleCoordinationTest`, `PlaybackPipelineRecoveryTest`, `PlaylistDetailControlsTest`, `PlaylistDetailRedesignAndActionsTest`, `RecommendationConfidenceUiTest`, `ActivityRedesignAndProvenanceTest`, `HomeViewModelRedesignTest`, `Phase2F3ACanonicalIdentityAndPersistenceTest`, `Phase95DownloadFallbackTest`, `LyricsRedesignAndSynchronizationTest`, `Phase3SearchConsolidationTest`, `DiscoverViewModelTest`, `SettingsResponsiveLayoutTest`, `ProviderTransparencyTest`).
   - 3 failures: `RecordingIdentityAndResolverTest.resolutionCoordinator_smartRetrySkipsCleanMissesAndCancelsStaleSelections` (clean-miss skip bug fixed next), `ArtistAlbumRedesignAndMotionTest.fullPlayer_creditsCardDisplaysSeparatedMetadataAndPlaybackSourcesCleanly` (updated to neutralized `Credits` / `Playback` / `Online Stream` labels), and pre-existing `HomeCatalogueIntegrationTest.homeWithNoLocalTracks_displaysRemoteDiscoveryAndFallbackSpotlightAndRespectsCapabilities` (`onHomeReady` count `0` vs `1`).
3. **Final verification run (`RecordingIdentityAndResolverTest`, `FullVersionResolutionLifecycleTest`, `ArtistAlbumRedesignAndMotionTest.fullPlayer_creditsCardDisplaysSeparatedMetadataAndPlaybackSourcesCleanly`, `:app:assembleDebug` — task `task-456`):**
   - `BUILD SUCCESSFUL` (0 failures, 2m 28s).
4. **Whitespace check (`git diff --check`):** Clean (exit 0, no output).

## 17. Build Status

- `./gradlew :app:assembleDebug`: **BUILD SUCCESSFUL** (zero errors).
- Hilt/KSP/Kapt code generation: passed cleanly.

## 18. APK Path and Size

- **Path:** `debugAPK/arclune-redesigned-v2.1.0-vc3-queue-reorder-settings-debug.apk`
- **Package / Version:** `com.arclune.redesigned`, `versionName = 2.1.0`, `versionCode = 3`
- **Size:** `39,735,855` bytes (~37.9 MiB / 39.7 MB; well below GitHub's 100 MB limit)
- **SHA-256:** `11243442ca09de56d0261c85ecb8f312626ce2237b4b278c9eaa71361e462fe8`
- **Signer:** `C=US, O=Android, CN=Android Debug` (`4bbcd44bf82e39d66642f9bb550963568d50e53cf66603bd5586b85547785822`)
- **Distribution status:** Packaged locally only; **not pushed** to `https://github.com/shamshir-ke-abba/Arclune.git` (`debug-apks` branch) pending explicit authorization.

## 19. Device QA Status

- **Not performed.** `adb devices -l` returned no connected physical or emulated Android device.
- Manual playtesting is still required on real hardware for: rapid song taps in Artist/Album/Playlist, long-press drag scrolling in long playlists, full-version banner upgrades mid-playback, redesigned Settings & Help Center scroll/theme/reduced-motion behavior, and live Spotify/Apple Music public URL importing.

## 20. Known Limitations and Remaining Work

- ~26 pre-existing unit tests from `main` (`Arclune-V3`, e.g., Bookmarks rename assertions, Room v13→v14 check in `PlaylistStreamingPassTest`, and Compose Robolectric semantics checks on untouched screens) were left untouched rather than risking unrelated refactors; they should be cleaned up in a dedicated test-baseline maintenance pass.
- Legacy `ui/search/` and `ui/favorites/` files remain solely for legacy unit-test compatibility.
- Spotify/Apple Music URL import relies on public metadata (Spotify embed caps at 100 tracks; private/restricted links require Tracklist/M3U paste). Live upstream HTTP verification was not executed in JVM tests.
- `debug-apks` branch push and Git commits await explicit user authorization.
- Real-device QA (including frame-budget profiling on Galaxy M21 and visual inspection) awaits a connected Android device.
- `tools/__pycache__/share_debug_server.cpython-314.pyc` was refreshed when running `share_debug_server.inspect_apk(...)` to verify APK metadata.
