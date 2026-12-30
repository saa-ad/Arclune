# ARCLUNE — Playback Queue, Playlist Reordering, Full-Version Search, Settings & Deferred Roadmap Audit

Repository: `/home/saad/Arclune`  
Active HEAD / Branch: `main` (`aa41163`, ahead of `new-arclune-redesigned` `8b0e93c` by commits `19bfaef` [`tag: Arclune-V3`, containing completed Playlist Detail & canonical Bookmarks v14] and `aa41163` [`Update Readme`])  
Working Tree: Clean at audit start (zero uncommitted changes)  
ADB Devices: None attached  
Room Schema Version: `14` (`MIGRATION_13_14` canonical `bookmarks` table intact)  
Current App Metadata: `applicationId = "com.arclune.redesigned"`, `versionName = "2.0.0"`, `versionCode = 2`

> **Branch note:** The task brief names branch `new-arclune-redesigned`, but the checked-out repository HEAD is `main` (`aa41163`). `main` is a direct descendant of `new-arclune-redesigned` (`8b0e93c`) and holds the completed V3 Playlist Detail & canonical Bookmarks work (`docs/ARCLUNE_PLAYLIST_BOOKMARKS_IMPLEMENTATION.md`, `BookmarkEntity.kt`, `BookmarkDao.kt`, `debugAPK/arclune-redesigned-v2.0.0-vc2-playlist-bookmarks-debug.apk`). Switching back to `new-arclune-redesigned` would roll back that completed work, so implementation stays strictly on current `HEAD` without switching branches, committing, resetting, or discarding anything.

---

## 1. Exact Root Causes — Song Selection & Queue Context Bugs

Traced end-to-end across `ArtistDetailScreen` → `ArtistDetailViewModel` → `AlbumDetailScreen` → `AlbumDetailViewModel` → `PlaylistDetailScreen` → `PlaylistDetailViewModel` → `CollectionDetailSupport` → `PlaySongUseCase` → `PlaybackControllerImpl` → `QueueManager` → `ShuffleCycleManager` → `SongResolver` → `ArclunePlaybackService`:

1. **Unserialized `setShuffleModeEnabled(true)` race in `PlaylistDetailViewModel.shufflePlay()` and `PlaySongUseCase.playShuffled()`:**
   - `PlaylistDetailViewModel.shufflePlay()` calls `playbackController.setShuffleModeEnabled(true)` (launches async `scope.launch` that reads the *old* `controller.currentMediaItem?.mediaId`, mutates `queueManager`, and invokes `syncControllerQueueAroundActiveItem`) and immediately calls `playSongUseCase(songs[randomStart], songs, playlistId)`. Whichever coroutine finishes second wins and can restore the previous track's queue around the old media item.
   - `PlaySongUseCase.playShuffled()` drops `playlistId` completely and launches `setShuffleModeEnabled(true)` after `playQueue` as a separate unserialized coroutine.
2. **Stale `persistentShuffle` leaked into explicit contextual track selections:**
   - `PlaybackControllerImpl.executePlayQueueRequest()` always reads `prefs.getBoolean("shuffle_mode", false)` and shuffles the queue around the selected song even when the user explicitly tapped a track from a Playlist/Album/Artist context expecting deterministic sequence progression.
3. **Unconditional auto-advance on `onPlayerError` hijacks explicit selections:**
   - When an explicitly selected track throws `PlaybackException` (for example transient HTTP/extractor failure), `PlaybackControllerImpl.playerListener.onPlayerError()` silently calls `controller.seekToNextMediaItem()` and starts playing a *different* song in the queue (up to 3 times) instead of honoring or surfacing the failure on the requested track (auto-skipping should apply to natural queue progression, or only after clearly distinguishing an outgoing/background failure vs. failing explicit target selection when no recovery exists — keeping bounded recovery safe for poison playlists during auto-advance).
4. **`restoreQueueIfNeeded()` races with active `RESOLVING`/`PREPARING` play requests:**
   - In `PlaybackControllerImpl.getController()`, `restoreQueueIfNeeded(controller)` calls `queueManager.setCurrentSongById(...)`, `controller.setMediaItems(...)`, and `controller.prepare()` without checking `lifecycleState != RESOLVING && lifecycleState != PREPARING` *before* mutating the controller, so a fresh service connection during an explicit track selection can overwrite the controller and `QueueManager` with the previous queue.
5. **`publishPreparingState()` executes *after* `controller.setMediaItems()` / `controller.setMediaItem()`:**
   - While `lifecycleState` is still `RESOLVING`, Media3 fires `EVENT_MEDIA_ITEM_TRANSITION` synchronously/immediately on `setMediaItems`, causing `playerListener.onEvents()` to set `ignoreStaleTransition = true` and drop session/preload transitions for the newly committed song.
6. **`PlaybackResolutionCoordinator.playResolved()` falls back to index `0` on mismatch and drops `playlistId`:**
   - `PlaybackResolutionCoordinator.playResolved()` matches `item.providerId == found.target.metadataProviderId && item.providerTrackId == found.target.metadataTrackId` without `ProviderFormatter.canonicalProviderId`, and when `indexOfFirst` returns `-1` it silently passes `idx = 0` to `playbackController.playQueue(updatedQueue, 0)` — playing the *first* song in the queue instead of the selected song, and dropping playlist/album/artist provenance.
7. **Duplicate `MediaId` collisions & missing rich playback context provenance:**
   - `PlaySongUseCase.invokeOrThrow()`, `QueueManager.findSongIndexById()`, and `PlaybackControllerImpl.syncControllerQueueAroundActiveItem()` use `indexOfFirst { it.id == song.id }`, so duplicates in a playlist/artist/album queue always collapse onto the first occurrence instead of the exact tapped index.
   - `PlaybackControllerImpl` only tracks `currentPlaylistId: Long?` — it has no structured `PlaybackContext` (`MANUAL_QUEUE`, `PLAYLIST`, `ALBUM`, `ARTIST`, `SINGLE_RECOMMENDATIONS`, `OTHER_COLLECTION`) with `playlistId`, `albumId`, `artistId`, or `contextLabel`, and `PlayerScreen`'s `onPlaySong` calls `playbackController.play(selectedSong)` directly (bypassing `PlaySongUseCase` and dropping context).
8. **Caller cancellation & stale `lastPlayRequest` mutation:**
   - `enqueuePlayQueueRequest()` overwrites `currentPlaylistId` / `activeSessionPlaylistId` / `lastPlayRequest` immediately, even before resolution completes, and `queueResolutionJob` could race around index tracking if `authoritativeQueue` is modified before `syncControllerQueueAroundActiveItem()` completes.
9. **Stale `queue` vs `selectedIndex` across context switches:**
   - `CollectionDetailSupport.launchCollectionSongPlay()` passes `collectionSongs` without establishing explicit `PlaybackContext` (`ALBUM` vs `ARTIST`), and `PlaylistDetailViewModel`, `AlbumDetailViewModel`, `ArtistDetailViewModel` have no unified context parameter.
10. **In-flight `executePlayQueueIndex` with `targetSong` missing or stale:**
    - When `playQueueIndex(index)` is invoked from the Queue sheet or Roulette while `queueManager` contains an item not yet loaded in the controller, `executePlayQueueIndex` passes `currentPlaylistId` cleanly, **but** when `activeMediaId == resolvedTargetSong.id.value` it preserves position even if a different duplicate row index was tapped.

---

## 2. Existing Infrastructure — Single-Song Intelligent Queue Recommendations

Found existing reusable domain & data infrastructure:
- `PlaylistRecommendationEngine` (`app/src/main/java/com/arclune/domain/recommendation/PlaylistRecommendationEngine.kt`) — already supports `generateSimilarRecommendations(currentSong, playlistContextSongs, candidatePool, limit, forceRefresh)` with `PlaylistContextAnalyzer`, `PlaylistContextScorer`, canonical deduplication, per-artist diversity cap (`MAX_TRACKS_PER_ARTIST = 2`), confidence levels (`HIGH`/`MEDIUM`/`LOW`), and human-readable reasons.
- `GetPlaylistRecommendationCandidatesUseCase` (`domain/usecase/GetPlaylistRecommendationCandidatesUseCase.kt`) & `CatalogPlaylistRecommendationCandidateSource` (`data/recommendation/CatalogPlaylistRecommendationCandidateSource.kt`) — retrieves bounded remote candidates via optional `getRelatedTracks` + up to 2 catalog queries (top artist, dominant genre/era), filtering out preview-only and unplayable items.
- `MusicRepository.getSongs()` & `MusicRepository.getRecentlyPlayedSongs()` — supplies local library candidate pool and recent listening history to avoid immediately repeating recently played songs.
- **Gap:** Single-song playback (`playbackController.play(song)` from Home, Search, Discover, Library, Player similar tracks, etc.) never invokes recommendation queue population! It submits a 1-song queue `[song]` and stops when the track finishes.
- **Target design:** Introduce a dedicated, cancellable `SingleSongQueuePopulator` (or `SingleSongRecommendationQueueHelper`) triggered asynchronously *after* single-song playback begins (never blocking playback!), respecting strict context priority:
  1. Manual/reordered user queue (`PlaybackContextType.MANUAL_QUEUE`)
  2. Explicit Playlist, Album, or Artist context (`PLAYLIST`, `ALBUM`, `ARTIST`)
  3. Isolated single-song playback (`SINGLE`) → appends genuinely similar, playable, deduplicated tracks (avoiding current song and recently played items) in-place via a generation-guarded `PlaybackController.appendRecommendationsIfActive(...)` that never replaces a newer selection, context queue, or manually reordered/edited queue.

---

## 3. Exact Root Causes — Full-Version Search Stale / Stuck Lifecycle

Traced across `PlaybackResolutionCoordinator.kt`, `DiscoverViewModel.kt`, `AlbumDetailViewModel.kt`, `ArtistDetailViewModel.kt`, `MainPlayerViewModel.kt`, and `PlayerScreen.kt`:

1. **`MainPlayerViewModel` and `PlayerScreen` are completely disconnected from `PlaybackResolutionCoordinator`:**
   - Zero references to `PlaybackResolutionCoordinator` or `PlaybackResolutionBanner` exist in `MainPlayerViewModel.kt` or `PlayerScreen.kt`. When a user changes tracks while the Full Player is open (Next/Prev/Queue/Roulette), nothing cancels the old lookup or triggers a new lookup for the active song.
2. **Coroutine scope leak in `PlaybackResolutionCoordinator.startResolution()`:**
   - `startResolution(identity, scope)` launches `activeJob` on the **caller's `viewModelScope`**. Navigating away from Discover/Album/Artist while keeping the Full Player open destroys that `viewModelScope` and cancels `activeJob` silently — leaving `_resolutionState` permanently stuck in `Waiting`, `Searching`, or `MatchingCandidate`!
3. **Early-return guard permanently locks stuck lookups:**
   - Lines 83–91 short-circuit if `!forceRefresh && currentTarget?.stableKey == identity.stableKey && (Searching || MatchingCandidate || FullVersionFound || PlaybackReady)`. Once a job is cancelled by screen exit or lifecycle loss while `_resolutionState` remains `Searching`/`MatchingCandidate`, calling `startResolution` again is a permanent no-op.
4. **`playResolved()` drops playback position and context provenance, and can apply to the wrong track:**
   - Does not check if the currently playing song in `playbackController` still matches `found.target`.
   - Does not capture or seek to the current playback position (`resumePositionMs`) when upgrading an active preview/unresolved track to its full version.
   - Replaces only on uncanonicalized `providerId`/`providerTrackId` match and falls back to queue index `0`.
   - Does not preserve `playlistId` or `PlaybackContext`.
5. **No dedicated coordinator-owned `SupervisorJob` scope:**
   - `PlaybackResolutionCoordinator` should own a clean internal lifecycle scope (injectable dispatcher for deterministic unit tests) with atomic generation tokens, explicit cancellation on song changes, clean `Cancelled` reset on `CancellationException`, duplicate-request suppression only when an *active* (`activeJob?.isActive == true`) job matches the same key (or a valid fresh cached result exists), and an optional `resolveForPlayback` flow that never clobbers an unrelated active player lookup.
6. **Full Player needs native Full-Version lookup UI:**
   - When playing a preview-only track (or unresolved online track), `PlayerScreen` should show a restrained inline Full-Version status/action control (`Searching for full version…`, `Play full version`, `No full version available`, `Retry`, manual `Find full version`) backed by `MainPlayerViewModel` observing `playbackController.playbackState.currentSong` via `distinctUntilChanged`.

---

## 4. Playlist Song Reordering Audit

Inspected `PlaylistDetailScreen.kt` (lines 1030–1126), `PlaylistDetailViewModel.kt`, `ReorderPlaylistSongsUseCase.kt`, `PlaylistSongDao.kt`:
- **Current state:** `ReorderablePlaylistTrackRow` renders only inside `uiState.isReorderMode` with explicit `ArrowUpward` and `ArrowDownward` `IconButton`s calling `moveSongUp` / `moveSongDown`, which immediately fires a Room `@Transaction` write (`PlaylistSongDao.reorderSongs`) on every single button tap — slow for long playlists and jarring without drag feedback or auto-scroll.
- **Persistence layer (already solid):** `ReorderPlaylistSongsUseCase` → `MusicRepository.reorderPlaylistSongs` → `PlaylistSongDao.reorderSongs` executes atomically inside `@Transaction`, preserving `playlist_songs` integrity.
- **Gap:** No long-press-and-drag handle, no animated vertical displacement / elevation lift, no edge auto-scrolling inside `LazyColumn`, and drag mutations should update in-memory UI immediately while committing atomically on drop (without restarting current playback or disturbing queue provenance). Accessibility custom actions (`Move up`, `Move down`) can be retained via Compose `semantics { customActions = ... }` instead of visible Move Up/Down button clutter!

---

## 5. Actual Settings Screen & Navigation Entry Audit

Verified the **real, active** Settings destination:
- `Routes.kt`: `Screen.Settings("settings", "Settings")`, `Screen.About("about", "About")`.
- `ArcluneNavGraph.kt`:
  - `Screen.Home` → `onNavigateToSettings` → `navigateSingleTop(Screen.Settings.route)`
  - `UnifiedPlayerSheet` → `onOpenVisualizerSettings` → collapses player → `navigateSingleTop(Screen.Settings.route)`
  - `Screen.Settings` → `com.arclune.ui.settings.SettingsScreen(viewModel = hiltViewModel<SettingsViewModel>(), ...)`
  - `Screen.About` → `com.arclune.ui.settings.AboutScreen(viewModel = hiltViewModel<SettingsViewModel>(), ...)`
- There is **no other Settings screen** in the repository.
- **Why Settings looks bare / unfinished:**
  - `Appearance` has only 1 static non-interactive row (`"Theme / Premium Crimson (Dark-first)"` with a checkmark), while `SettingsRepositoryImpl` silently collapses all theme variants (`aero`, `midnight`, `sketch`) to `"crimson"`.
  - `Playback` has 3 static informational labels (`Engine`, `Gapless playback`, `Audio pipeline`) and **zero interactive controls**, even though `crossfadeDurationMs` exists in `SettingsRepository` (currently unused by ExoPlayer/service — we must NOT fake a dead crossfade slider! Only real controls that actually change app behavior).
  - `Visualizer` is the *only* interactive section (toggle, 5 modes, sensitivity slider).
  - `Lyrics` has 2 static informational labels.
  - `Download` displays a hardcoded **wrong** package path (`"Internal Storage/Android/data/com.arclune/files/downloads"` instead of dynamically reflecting `context.getExternalFilesDir` / `com.arclune.redesigned`).
  - `About` displays hardcoded `appVersion = "2.0.0"` and `buildNumber = "2"` inside `SettingsUiState` defaults instead of reading `BuildConfig.VERSION_NAME` / `BuildConfig.VERSION_CODE`.
  - Missing real capabilities that *do* exist in the app and belong in Settings:
    - Reduced motion / animations preference (`ArcluneTheme.isReducedMotion` currently reads system scale only; adding a real persisted `reducedMotionMode` preference wired into `MainActivity`/`ArcluneTheme` makes it genuinely functional!)
    - Auto-queue similar songs toggle (`autoQueueSimilarEnabled`, genuinely wired into our new single-song queue populator!)
    - Playlist import entry (`Spotify / Apple Music / Tracklist` importer screen!)
    - Downloads manager + real downloaded storage usage & clear stream playback cache action (real `playback_stream_cache` directory!)
    - Clear search history action (real `SearchHistoryDao.clearAll()`)
    - Clear listening history / playback stats action with confirmation dialog (real `HistoryDao`/`PlaybackSessionDao`)
    - Discreet Providers & Sources subpage (moving/linking `ProviderTransparency` cleanly here & in About)
    - Persistent **Learn ARCLUNE / Feature Guide (Help Center)** subpage covering every real implemented feature
    - Diagnostics & About subpage showing real `BuildConfig.APPLICATION_ID`, `VERSION_NAME`, `VERSION_CODE`, Room schema version `14`, audio session/download stats, and existing legal/credits info.
- **No fake controls:** We will NOT expose a non-functional crossfade slider or fake equalizer/audio quality toggles that ExoPlayer does not apply.

---

## 6. Deferred Search Cleanup & Provider-Label Visibility Audit

1. **Second row of Search filters (`DiscoverScreen.kt:350–440`):**
   - Exact location: inside `if (uiState.hasSearched)`, below the primary `DiscoverCategoryFilter` (`All`, `Songs`, `Albums`, `Artists`, `Playlists`) row, there is a second `Row` rendering `Reset filters`, `DiscoverAvailabilityFilter` (`Full Play`, `Preview`), `DiscoverRegionFilter` (`South Asia`, `East Asia`, `Global Indie`), provider chips (`ProviderFormatter.format(pid)`), and genre chips.
   - Removal plan: remove that second row completely (no blank spacer left behind) and remove unused filter UI callbacks/state where no test contract requires them (check `DiscoverViewModelTest` / `ImmersiveSearchExperienceTest` carefully so we cleanly update or preserve needed internals).
2. **Provider names leaked across normal user-facing UI:**
   Exact audit hits across `app/src/main/java/com/arclune/ui/`:
   - `DiscoverScreen.kt:411` — provider filter chips in second row (`ProviderFormatter.format(pid)`)
   - `DiscoverScreen.kt:1201` — remote artist row subtitle (`remote.providerLabel`)
   - `DiscoverScreen.kt:1257` — remote album row subtitle (`remote.providerLabel`)
   - `DiscoverScreen.kt:718` & track details dialog line 696 — `"Provider"` row (keep discreetly in details/diagnostics or soften to `"Source"`)
   - `DiscoverViewModel.kt:1026` — partial warning banner (`"Some sources couldn't respond ($names)"`) → replace with neutral `"Some online sources couldn't respond. Showing available results."`
   - `SearchDiscoveryComponents.kt:1783` — album shelf card subtitle (`"${remote.album.artist} • ${remote.providerLabel}"`)
   - `HomeScreen.kt:515, 557, 591` & `HomeViewModel.kt:818` — remote album/artist/track subtitles show `providerLabel`
   - `AlbumDetailScreen.kt:334, 1089` & `AlbumDetailViewModel.kt:556, 611` — notice banner (`"30s previews via $label"`), incomplete tracklist note, and release info `"Source"`
   - `ArtistDetailScreen.kt:403, 848, 869, 1465` & `ArtistDetailViewModel.kt:997` — hero subtitle and About `"Source"`
   - `BookmarksScreen.kt:662–663` — bookmarked artist subtitle (`"Artist • $providerName"`)
   - `PlayerScreen.kt:1406, 1492, 1664–1672` — `AboutArtistCard`, `AlbumContextCard`, and `TrackCreditsCard` (`"Explore discography • JioSaavn"`, `"Downloaded (YouTube Music)"`, `"30s Preview (Apple Music)"`, `"YouTube Music Stream"`)
   - `LyricsComponent.kt:222` & `LyricsUiState.kt:17` & `MainPlayerViewModel.kt:335` — `"Trying NetEase..."` → neutral `"Trying another lyrics source..."`
   - `SongContextMenu.kt:234` — `SongDataDialog` `"Provider"` field (keep discreetly only inside technical details/diagnostics or hide in normal UI; note `SongDataDialog` is an explicit `"View Data"` info sheet — we will audit tests referencing `resolveSongProviderLabel` before changing!)
   - `SearchScreen.kt` / `SearchViewModel.kt` — **unused dead legacy screens** (zero call sites in `ArcluneNavGraph` or anywhere else in `app/src/main/java`).
   - Discreet home for provider/source details: **Settings → Sources & Providers** and **Settings → About**. All internal provider IDs, matching, resolution, deduplication, and downloads remain 100% intact.

---

## 7. Spotify & Apple Music Playlist Import Feasibility Audit

- Existing libraries already in `app/build.gradle.kts` (no new dependencies required!):
  - `com.squareup.okhttp3:okhttp:4.12.0`
  - `org.jsoup:jsoup:1.18.3`
  - `com.google.code.gson:gson:2.10.1`
- Existing codebase import code: **None** (`grep` found zero Spotify/Apple playlist importers or M3U parsers).
- **Supported, lawful, non-circumventing approaches:**
  1. **Public Spotify playlist URL (`open.spotify.com/playlist/<id>`):** Fetch public Open Graph / embed HTML metadata (`https://open.spotify.com/embed/playlist/<id>`) using standard OkHttp GET — parses `__NEXT_DATA__` JSON embedded in the public page (playlist name, cover, ordered tracks with title/artist/duration) without API keys, OAuth bypass, token spoofing, DRM circumvention, or private playlist access. If restricted/private/rate-limited/changed HTML, report clearly and offer tracklist paste fallback.
  2. **Public Apple Music playlist URL (`music.apple.com/.../playlist/...`):** Fetch public web HTML with Jsoup, parse JSON-LD (`<script type="application/ld+json">`) or `serialized-server-data` / Open Graph metadata for playlist title and ordered tracks (never bypassing auth or private libraries). If blocked/incomplete/private, report clearly and offer tracklist paste fallback.
  3. **User-provided tracklist text (always works offline/without scraping restrictions!):** Accept pasted `"Artist - Title"` / `"Title by Artist"` / `"Title — Artist"` / CSV / `#EXTINF` M3U lines, preserving order and deduplicating cleanly.
- **Canonical matching & import pipeline:**
  - Parse → `ImportedPlaylistPreview(title, sourceType, tracks, warnings)`.
  - Match each ordered track concurrently (bounded semaphore) against ARCLUNE's local library (`MusicRepository.getSongs()`) first, then `CatalogRepository.searchTracks(...)` / `DiscoveryRepository` using existing `RecordingIdentityMatcher` / `SearchQueryNormalizer` / `SearchPlayabilityFilter`.
  - Classify every track honestly: `MATCHED_LOCAL`, `MATCHED_FULL`, `PREVIEW_ONLY`, `AMBIGUOUS` (with selectable candidates if present), `UNMATCHED`, `UNAVAILABLE`, `DUPLICATE`.
  - Let the user review results (including optional toggle to include/skip preview-only or duplicate tracks) before confirming import into canonical Room `playlists` + `playlist_songs` + `saved_provider_tracks` (preserving order and canonical identity). Never claim a preview-only or unmatched track is a playable full track.

---

## 8. Legacy Bookmarks Write-Path & Targeted Cleanup Audit

- **Canonical Bookmarks (v14, completed — DO NOT redesign):** `BookmarkEntity`, `BookmarkDao`, `BookmarksRepository`, `BookmarksRepositoryImpl`, `BookmarksScreen`, `BookmarksViewModel`.
- **Remaining legacy write path:** `DiscoverViewModel.saveTrack(item)` (lines 1844–1864) and `DiscoverViewModel.removeSavedTrack(item)` (lines 1924–1940) still write/remove entries in `saved_provider_tracks` AND a literal `"Bookmarks"` user playlist (`createPlaylistUseCase("Bookmarks")`).
- Meanwhile `DiscoverViewModel.favoriteTrack(item)` → `FavoriteProviderTrackUseCase` → `MusicRepositoryImpl.toggleFavorite()` → writes to canonical `bookmarks` table (since `MusicRepositoryImpl` delegates to `BookmarkDao`).
- **Safe consolidation strategy:**
  - Keep `saved_provider_tracks` table and `MIGRATION_13_14` untouched (required for migration compatibility and playable track hydration of saved remote tracks).
  - Do **not** drop or mutate any legacy Room table.
  - Check `DiscoverViewModelTest` carefully: keep existing constructor compatibility and route `saveTrack` / `removeSavedTrack` through canonical `BookmarksRepository` when injected (while still persisting `saved_provider_tracks` so track hydration & `savedIds` remain accurate, and avoiding creating/polluting duplicate `"Bookmarks"` user playlists on new saves!).
- **Unused legacy screens detected:**
  - `app/src/main/java/com/arclune/ui/search/SearchScreen.kt` + `SearchViewModel.kt` — zero references anywhere in `app/src/main/java`.
  - `app/src/main/java/com/arclune/ui/favorites/FavoritesScreen.kt` + `FavoritesViewModel.kt` — zero references anywhere in `app/src/main/java` (`Screen.Favorites` routes directly to `BookmarksScreen` in `ArcluneNavGraph.kt`). Note: `FavoritesViewModelTest.kt` exists on disk, so we keep compatibility without blind deletion unless safe, and document both clearly.

---

## 9. Application Version Audit

Current version locations found:
- `app/build.gradle.kts:30` — `applicationId = "com.arclune.redesigned"`
- `app/build.gradle.kts:33` — `versionCode = 2`
- `app/build.gradle.kts:34` — `versionName = "2.0.0"`
- `app/src/main/java/com/arclune/ui/settings/SettingsViewModel.kt:22-23` — hardcoded `appVersion: String = "2.0.0"`, `buildNumber: String = "2"` (should read `BuildConfig.VERSION_NAME` and `BuildConfig.VERSION_CODE.toString()`!)
- `README.md:5, 87` & `debugAPK/README.md:7, 37` — references `arclune-redesigned-v2.0.0-vc2-playlist-bookmarks-debug.apk`.
- Room DB schema version: `14` in `ArcluneDatabase.kt` (DO NOT bump unless a schema change requires it — we plan to use SharedPreferences for new lightweight settings so Room stays cleanly at `14`!).
- **Next version recommendation:** `versionName = "2.1.0"`, `versionCode = 3` (minor feature + major reliability milestone: queue/selection fix, recommendations, full-version lifecycle fix, drag reorder, redesigned Settings, Help Center, Search cleanup, playlist import, animation polish), with `SettingsViewModel` sourcing values dynamically from `BuildConfig` to eliminate conflicting hardcoded version definitions.

---

## 10. Prioritized Implementation Phases

1. **Phase A — Playback Selection Correctness & Structured Context:** Fix `PlaybackControllerImpl`, `PlaySongUseCase`, `QueueManager`, `PlaylistDetailViewModel.shufflePlay`, `CollectionDetailSupport`, and `PlaybackResolutionCoordinator.playResolved`. Add comprehensive regression tests.
2. **Phase B — Intelligent Single-Song Queue Recommendations:** Reuse `PlaylistRecommendationEngine` + `CatalogPlaylistRecommendationCandidateSource` + `MusicRepository` history in an asynchronous, cancellable, priority-aware single-song queue populator with tests.
3. **Phase C — Full-Version Search Lifecycle Fix:** Own coroutine scope in `PlaybackResolutionCoordinator`, fix stuck state/early-return guard, preserve position & context on upgrade, and integrate cleanly with `MainPlayerViewModel` + `PlayerScreen`. Add lifecycle tests.
4. **Phase D — Playlist Drag-and-Drop Reordering:** Replace visible Move Up/Down buttons in `PlaylistDetailScreen` with long-press drag handles, smooth animated offset/lift, auto-scroll, atomic persistence on drop, and accessible custom actions. Add tests.
5. **Phase E — Deferred Search Cleanup & Provider-Label Hiding:** Remove the second filter row in `DiscoverScreen`, hide provider names across normal UI screens while keeping internal IDs & discreet Settings/About transparency intact. Add/update tests.
6. **Phase F — Spotify & Apple Music Playlist Import:** Implement public URL + pasted tracklist/M3U importer with preview, canonical matching, partial-success reporting, ambiguity handling, and Room persistence. Add tests.
7. **Phase G — Complete Settings Redesign & Persistent Learn ARCLUNE Help Center:** Build a modern multi-section Settings hub with dedicated subpages, real controls (theme note, reduced motion, auto-queue similar, visualizer, lyrics/cache/history clearing, storage path via real `Context`, Sources & Providers, Diagnostics & About via `BuildConfig`, Import Playlist link, and full searchable Learn ARCLUNE feature guide). Add tests.
8. **Phase H — App-Wide Animation Polish, Canonical Bookmarks Cleanup & Version Bump (`2.1.0` / `vc3`):** Subtle reduced-motion-aware polish, consolidate `DiscoverViewModel.saveTrack()` safely, bump version consistently, update `docs/REDESIGN_ROADMAP.md` & write `docs/ARCLUNE_PLAYBACK_QUEUE_SETTINGS_IMPLEMENTATION.md`.
9. **Phase I — Full Verification & Debug APK Packaging:** Run targeted tests, `./gradlew testDebugUnitTest`, `./gradlew assembleDebug`, `git diff --check`, verify APK metadata & `debugAPK/` packaging (no git commit or push without explicit authorization).
