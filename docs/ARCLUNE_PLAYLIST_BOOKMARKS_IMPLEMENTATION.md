# ARCLUNE — Immersive Playlist Detail & Unified Bookmarks Implementation Report

Repository: `/home/saad/Arclune`  
Branch: `new-arclune-redesigned`  
Database Schema Version: `13` → `14` (`MIGRATION_13_14`, non-destructive)  
Audit Reference: `docs/ARCLUNE_PLAYLIST_BOOKMARKS_AUDIT.md`

---

## 1. Audit Findings
- **Playlist Detail gap:** Used an opaque solid `TopAppBar`, a static `150.dp` cover with no atmospheric backdrop or scroll-linked collapse, an oversized full-width `"PLAY ALL"` button paired with mismatched `ButtonSize.LARGE` `Shuffle`/`Add Song` controls, a duplicated top-bar `+` icon, no playlist bookmark toggle, and unwired rename/delete/reorder capabilities.
- **Favorites 5 vs 3 count mismatch:** `LibraryScreen` displayed `favoriteSongIds.size` (raw row count of `favorites` via `FavoriteDao.observeFavoriteIds()`), while `FavoritesScreen` displayed `GetFavoriteSongsUseCase` (`mapNotNull { ... }.distinctBy { provider:trackId ?: id.value }`). Uncanonicalized duplicate IDs (e.g., `saved_5` + `jiosaavn:xyz`) and orphaned/unhydrated IDs inflated the count while silently dropping from the list.
- **Storage fragmentation:** Saved items were spread across `favorites` (songs), `saved_albums` (albums), `followed_artists` (artists), a literal `"Bookmarks"` user playlist (`DiscoverViewModel.saveTrack()`), and nothing for playlists.

---

## 2. Album & Artist Immersive Animation Reused
`PlaylistDetailScreen` now directly reuses the exact scroll-linked header and atmospheric system used by `AlbumDetailScreen` and `ArtistDetailScreen` without reimplementing a parallel animation:
- `ReducedMotionPolicy.resolveHeroCollapseMotion(...)` (`app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt`) driven via `derivedStateOf` from `listState.firstVisibleItemIndex` and `listState.firstVisibleItemScrollOffset` with `collapseRangePx` = `240.dp` portrait / `150.dp` compact landscape and `stickyRevealThreshold = ArcluneTheme.motion.stickyBarRevealThreshold`.
- `CollectionAtmosphericBackdrop` (`app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt`) with `rememberArtworkPalette(paletteArtworkUri)` (custom cover URI falling back to `collageArtworks.firstOrNull()`).
- `CollectionDetailTopBar` (transparent initially, fades in `secondaryBg.copy(alpha = 0.92f)`, compact title, and subtle `CrimsonHairline` on scroll).
- `CollectionDetailCenteredBox`, `rememberCollectionDetailLayoutMetrics`, `CollectionActionGroup`, `CollectionDetailSectionHeader`, `TopEdgeFadeScrim`, and `ArclunePullToRefreshBox`.
- Reduced motion continues to snap cleanly with zero scroll-linked jank.

---

## 3. Playlist Detail Final Layout
- Full-bleed artwork-derived atmospheric backdrop dissolving smoothly on scroll.
- Transparent-to-sticky `CollectionDetailTopBar` with back arrow and overflow `MoreVert` menu.
- Portrait hero (`>= 240.dp` square artwork/collage with ambient shadow and Sketch frame preserved when `ArcluneThemeVariant.SKETCH`; compact/landscape uses `metrics.useHorizontalHero`) with subtle corner cover-edit badge for non-curated playlists.
- Eyebrow label (`"FEATURED COLLECTION"` for curated playlists vs `"PLAYLIST"` for user playlists), fading hero title, optional subtitle/description, track count + total duration.
- Tracklist section header with compact `Order` / `Add` (or `Done` while reordering) toolbar chips for non-curated playlists.
- Inline Move Up / Move Down + Remove reorder rows when `isReorderMode` is active; normal `SongItemRow` otherwise with artwork, download status, bookmark toggle, remove action, and long-press context menu.
- Recommended songs section retained with refresh action and add-to-playlist affordance for non-curated playlists.
- All song playback paths preserve `playSongUseCase(song, list, playlistId)` provenance for Activity's Most Played Playlist metric.

---

## 4. New Play, Shuffle, and Add Song Control Hierarchy
- **Primary (`Play`) & Secondary (`Shuffle`) + `Bookmark`:** Reuses `CollectionActionGroup` directly from `CollectionEditorialComponents.kt` (crimson `Play` button, graphite `Shuffle` button with 18° directional kick, and persisted `Bookmark` toggle button).
- **Removed:** Oversized full-width `PlaylistPlayAllButton`, mismatched `ButtonSize.LARGE` `Shuffle`/`Add Song` row, and duplicated top-bar `+` icon.
- **Add Song:** Moved into a refined compact `Add` chip right on the `Tracks` section header, inside the overflow menu, and as the primary CTA in the empty-playlist state (for non-curated playlists only).

---

## 5. Secondary Playlist Actions and Their Functionality
All exposed actions are wired end-to-end (no dead controls):
- **Bookmark / Remove Bookmark:** Available on both user and curated playlists (`-101L`, `-102L`), persisted in canonical `bookmarks`.
- **Add songs:** Opens library picker modal (`addSong`).
- **Reorder tracks:** Toggles inline Move Up / Move Down reorder mode persisted atomically to Room (`PlaylistSongDao.reorderSongs` inside `@Transaction` via `ReorderPlaylistSongsUseCase`), disabled on curated playlists.
- **Rename playlist:** Opens `CrimsonRenamePlaylistDialog` wired to `RenamePlaylistUseCase`, updating playlist bookmark snapshots too.
- **Change cover:** Launches `PickVisualMedia` wired to `SetPlaylistCoverUseCase`, updating playlist bookmark snapshots too.
- **Delete playlist:** Opens `CrimsonDeletePlaylistDialog` confirmation wired to `DeletePlaylistUseCase`, removes any matching playlist bookmark, and pops back when `uiState.isDeleted` becomes true.
- **Refresh suggestions:** Re-runs `refreshRecommendations()`.

---

## 6. Bookmarks Canonical Data Model
- **Table / Entity:** `bookmarks` (`BookmarkEntity`, `BookmarkDao`).
- **Supported types:** `BookmarkType` — `SONG`, `ALBUM`, `ARTIST`, `PLAYLIST`.
- **Columns:** `bookmarkKey` (`PRIMARY KEY`), `entityType`, `canonicalId`, `localId`, `providerId`, `providerItemId`, `routeToken`, `title`, `subtitle`, `artworkUrl`, `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`, `releaseType`, `extraMetadata`, `createdAt`.
- **Indices:** `entityType`, `createdAt`, `localId`, `(providerId, providerItemId)`.
- **Repository:** `BookmarksRepository` / `BookmarksRepositoryImpl` bound in `RepositoryModule`, hydrating live song/playlist metadata from `MusicRepository` + `CuratedPlaylistDataSource` while preserving offline snapshot fields as fallback.

---

## 7. Favorites-to-Bookmarks Migration Strategy
- Implemented in `ArcluneDatabase.MIGRATION_13_14` (registered in `DatabaseModule`):
  1. Creates `bookmarks` and its four indices (omitting SQL `DEFAULT` clauses to match Room entity expectations cleanly).
  2. Migrates `favorites` matched with `saved_provider_tracks` into canonical `song:canon:<provider>:<trackId>` rows with hydrated metadata.
  3. Migrates `favorites` matched with `downloads` into canonical `song:canon:<provider>:<itemId>` rows with hydrated metadata and local/remote artwork.
  4. Migrates remaining `favorites` (device, curated, raw `provider:trackId`, unresolved legacy IDs) non-destructively so live hydration or `"Saved Track"` / `"Currently unavailable"` fallback preserves them.
  5. Migrates `saved_albums` into `album:<albumKey>` rows preserving all columns.
  6. Migrates `followed_artists` into `artist:<artistKey>` rows preserving all columns.
  7. Non-destructively copies `saved_provider_tracks`-backed entries from any existing playlist named `'Bookmarks'` (case-insensitive) via `INSERT OR IGNORE` without deleting or modifying the playlist.
- Legacy tables (`favorites`, `saved_albums`, `followed_artists`) are kept intact (zero destructive drops).

---

## 8. Deduplication and Identity Handling
Shared `BookmarkKeyResolver` (`app/src/main/java/com/arclune/domain/model/BookmarkModels.kt`) normalizes keys across every surface:
- **Song:** `song:canon:<canonicalProvider>:<providerTrackId>` (stripping `full:`, `online:`, `preview:` prefixes and normalizing provider aliases via `ProviderFormatter.canonicalProviderId`), falling back to `song:local:<songId>`.
- **Album:** `album:<AlbumSaveTarget.stableKey>`.
- **Artist:** `artist:<ArtistFollowTarget.stableKey>`.
- **Playlist:** `playlist:id:<playlistId>` (supporting negative curated IDs).
- `BookmarksRepositoryImpl.hydrateAndDeduplicate()` deduplicates by effective canonical key after live hydration, keeping the newest `createdAt`.
- `MusicRepositoryImpl` and `CollectionLibraryRepositoryImpl` delegate directly to `BookmarkDao` when injected via Hilt, eliminating drift between legacy callers and Bookmarks.

---

## 9. Correct All and Per-Type Counts
- `BookmarkKeyResolver.computeCounts(items)` computes `BookmarkCounts(all, songs, albums, artists, playlists)` from the **exact same deduplicated `List<BookmarkItem>`** rendered by `BookmarksScreen`.
- Guarantee: `all == songs + albums + artists + playlists == visibleItems.size` (on `All`).
- `LibraryScreen` replaced `favoriteSongIds.size` with `bookmarkCounts.all` from `BookmarksRepository`.

---

## 10. Bookmark Integrations Across the App
- **Library Hub (`LibraryScreen` / `LibraryViewModel`):** Replaced `"Favorites"` hero card with `"Bookmarks"` showing `bookmarkCounts.all` (`"X saved items"`), navigating to `Screen.Bookmarks`.
- **Playlist Context Menu (`PlaylistContextMenuDialog`):** Added Bookmark / Remove Bookmark row, wired in `LibraryScreen` and `PlaylistsScreen`.
- **Playlist Detail (`PlaylistDetailScreen` / `PlaylistDetailViewModel`):** Bookmark icon in hero `CollectionActionGroup` and overflow menu.
- **Album Detail (`AlbumDetailScreen`):** Updated labels to `"Bookmark Album"` / `"Remove Bookmark"` and `"Bookmark <title>"` / `"Bookmarked <title>"`, backed by canonical `bookmarks`.
- **Artist Detail (`ArtistDetailScreen`):** Follow/Unfollow persists directly into canonical `bookmarks` (`ARTIST`), keeping existing `"Follow"`/`"Following"` accessibility labels intact for existing tests.
- **Song Context Menu (`SongContextMenuDialog`):** Switched to bookmark icon and `"Bookmark"` / `"Remove Bookmark"`.
- **Add to Playlist Dialog (`AddToPlaylistDialog`):** Replaced `"Favorites — System playlist"` entry with `"Bookmarks — Saved library • always available"`.
- **Player & Shared Toggle (`ArcluneFavoriteButton`, `PlayerScreen`):** Switched icons and content descriptions to Bookmark / Remove bookmark.
- **Discover (`DiscoverScreen`):** Renamed landing `"Favorites"` shelf to `"Bookmarks"` / `"Your saved tracks"`, and switched the compact save button icon/label to Bookmark / Remove bookmark.
- **Navigation (`Routes.kt`, `ArcluneNavGraph.kt`):** Added `Screen.Bookmarks("bookmarks", "Bookmarks")` and routed legacy `Screen.Favorites("favorites")` to `BookmarksScreen`. Locked primary bottom nav stays strictly unchanged: `Home`, `Discover`, `Library`, `Activity`.
- **Library Feedback (`LibraryViewModel`):** Updated feedback banners to `"Added to Bookmarks"` / `"Removed from Bookmarks"`.

---

## 11. Bookmarks Screen Visual Hierarchy and Filters
Files: `app/src/main/java/com/arclune/ui/bookmarks/BookmarksScreen.kt`, `app/src/main/java/com/arclune/ui/bookmarks/BookmarksViewModel.kt`.
- Atmospheric artwork-derived backdrop + `CollectionDetailTopBar` + `ReducedMotionPolicy.resolveHeroCollapseMotion` scroll collapse.
- Hero collage built from up to 4 distinct bookmarked artworks, `"UNIFIED LIBRARY"` eyebrow, `"Bookmarks"` title, unique item count + per-type breakdown, and `"Play Songs"` primary CTA when playable songs exist.
- Filter rail with live counts: `All`, `Songs`, `Albums`, `Artists`, `Playlists`.
- Functional sort dropdown: `Recently bookmarked`, `Alphabetical`, `Recently released`.
- Type-distinct rows (with uppercase type pill on `All`):
  - **Songs:** Square artwork, title, artist, duration or `"Unavailable offline"`, playing equalizer indicator, tap to play song queue, remove bookmark button.
  - **Albums:** Square cover, title, artist / release type / year / track count, tap → `AlbumDetail`.
  - **Artists:** Circular portrait, name, provider label, tap → `ArtistDetail`.
  - **Playlists:** Square cover, name, subtitle / track count / `"Unavailable"`, tap → `PlaylistDetail`.
- Dedicated empty states per filter with `"Explore Discover"` action.

---

## 12. Files Changed

### Created
- `docs/ARCLUNE_PLAYLIST_BOOKMARKS_AUDIT.md`
- `docs/ARCLUNE_PLAYLIST_BOOKMARKS_IMPLEMENTATION.md`
- `app/src/main/java/com/arclune/data/db/BookmarkEntity.kt`
- `app/src/main/java/com/arclune/data/db/BookmarkDao.kt`
- `app/src/main/java/com/arclune/domain/model/BookmarkModels.kt`
- `app/src/main/java/com/arclune/domain/repository/BookmarksRepository.kt`
- `app/src/main/java/com/arclune/data/repository/BookmarksRepositoryImpl.kt`
- `app/src/main/java/com/arclune/domain/usecase/ReorderPlaylistSongsUseCase.kt`
- `app/src/main/java/com/arclune/ui/bookmarks/BookmarksViewModel.kt`
- `app/src/main/java/com/arclune/ui/bookmarks/BookmarksScreen.kt`
- `app/src/test/java/com/arclune/ui/bookmarks/BookmarksSystemAndMigrationTest.kt`
- `app/src/test/java/com/arclune/ui/playlists/PlaylistDetailRedesignAndActionsTest.kt`

### Modified
- `app/src/main/java/com/arclune/data/db/ArcluneDatabase.kt`
- `app/src/main/java/com/arclune/data/db/DatabaseModule.kt`
- `app/src/main/java/com/arclune/data/db/PlaylistSongDao.kt`
- `app/src/main/java/com/arclune/domain/repository/MusicRepository.kt`
- `app/src/main/java/com/arclune/data/repository/MusicRepositoryImpl.kt`
- `app/src/main/java/com/arclune/data/repository/CollectionLibraryRepositoryImpl.kt`
- `app/src/main/java/com/arclune/data/repository/RepositoryModule.kt`
- `app/src/main/java/com/arclune/ui/playlists/PlaylistDetailViewModel.kt`
- `app/src/main/java/com/arclune/ui/playlists/PlaylistDetailScreen.kt`
- `app/src/main/java/com/arclune/ui/playlists/PlaylistsViewModel.kt`
- `app/src/main/java/com/arclune/ui/playlists/PlaylistsScreen.kt`
- `app/src/main/java/com/arclune/ui/library/LibraryViewModel.kt`
- `app/src/main/java/com/arclune/ui/library/LibraryScreen.kt`
- `app/src/main/java/com/arclune/ui/library/AlbumDetailScreen.kt`
- `app/src/main/java/com/arclune/ui/discover/DiscoverScreen.kt`
- `app/src/main/java/com/arclune/ui/components/SongContextMenu.kt`
- `app/src/main/java/com/arclune/ui/components/AddToPlaylistDialog.kt`
- `app/src/main/java/com/arclune/ui/components/PlaylistContextMenu.kt`
- `app/src/main/java/com/arclune/ui/components/ArclunePrimitives.kt`
- `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt`
- `app/src/main/java/com/arclune/ui/navigation/Routes.kt`
- `app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt`
- `app/src/test/java/com/arclune/data/db/MigrationTest.kt`
- `app/src/test/java/com/arclune/data/db/DownloadMigration67Test.kt`
- `app/src/test/java/com/arclune/ui/home/HomeCatalogueIntegrationTest.kt`
- `app/src/test/java/com/arclune/ui/library/LibraryScreenUiTest.kt`
- `app/src/test/java/com/arclune/ui/library/AlbumDetailScreenUiTest.kt`
- `app/src/test/java/com/arclune/ui/library/ArtistDetailScreenUiTest.kt`
- `app/src/test/java/com/arclune/ui/library/ArtistAlbumRedesignAndMotionTest.kt`
- `app/src/test/java/com/arclune/ui/playlists/PlaylistDetailControlsTest.kt`

Note: Kotlin `internal constructor` vs Hilt `@Inject constructor` signature collisions on `PlaylistDetailViewModel`, `PlaylistsViewModel`, `MusicRepositoryImpl`, and `CollectionLibraryRepositoryImpl` were resolved cleanly using a disambiguating `marker: Unit` parameter matching the existing codebase pattern.

---

## 13. Room Migration
- Version bumped from `13` to `14` in `ArcluneDatabase.kt`.
- `MIGRATION_13_14` registered in `DatabaseModule.kt` and included in `MigrationTest.kt` and `DownloadMigration67Test.kt`.
- Covered by dedicated `BookmarksSystemAndMigrationTest.migrate13To14_migratesAndDeduplicatesFavoritesAlbumsArtistsAndBookmarksPlaylistNonDestructively`.

---

## 14. Tests Run and Results
1. **Initial batch (`task-438`)** — 15 suites, 80 tests: **73 passed, 7 failed**:
   - Passed: `MigrationTest`, `DownloadMigration67Test`, `CollectionLibraryPersistenceTest`, `AlbumDetailScreenUiTest`, `ArtistDetailScreenUiTest`, `ArtistAlbumRedesignAndMotionTest`, `PlaylistDetailRedesignAndActionsTest`, `PlaylistsViewModelTest`, `FavoritesViewModelTest`, `Phase2NavigationShellTest`, `NavigationDestinationsTest`.
   - Failed (all fixed): Mockito `MediaId` inline-class matcher in `BookmarksSystemAndMigrationTest` (3) which leaked into `HomeCatalogueIntegrationTest` (1), `"2 tracks"` vs `"2 saved items"` assertion in `LibraryScreenUiTest` (1), and 2-arg vs 3-arg `playQueue(..., playlistId)` verification in `PlaylistDetailControlsTest` (2).
2. **Fix re-run (`task-454`)** — 4 suites, 25 tests: **23 passed, 2 failed**:
   - Passed: `LibraryScreenUiTest`, `PlaylistDetailControlsTest`, `BookmarksSystemAndMigrationTest` (`migrate13To14...`, `missingMetadata...`).
   - Fixed: `hasExactText` in `HomeCatalogueIntegrationTest` (substring `"Bookmark"` matched `"Remove Bookmark"`) and wall-clock wait in `BookmarksSystemAndMigrationTest`.
3. **Follow-up (`task-472`)** — `HomeCatalogueIntegrationTest` **7/7 passed**; `BookmarksSystemAndMigrationTest` needed `runBlocking` instead of `runTest` virtual-time `withTimeout`.
4. **Final verification (`task-478`)** — `BookmarksSystemAndMigrationTest` **3/3 passed**, `./gradlew assembleDebug` **`BUILD SUCCESSFUL`**, `git diff --check` passed (exit `0`).
- Zero new `compileDebugKotlin` warnings after switching `Icons.Outlined.QueueMusic` → `Icons.AutoMirrored.Outlined.QueueMusic` in `PlaylistDetailScreen.kt`.

---

## 15. Build Result
- `./gradlew assembleDebug`: **`BUILD SUCCESSFUL`** (verified in `task-478`).
- `git diff --check`: **clean (exit code 0)**.
- `adb devices`: **no devices attached** — real-device visual/scroll/playback verification has **not** been executed.

---

## 16. Remaining Limitations
- **No physical device / emulator attached:** Runtime visuals, scroll transition smoothness, status-bar inset spacing, cover-picker photo selection, and audio playback behavior were verified via unit/Robolectric tests and compilation only.
- **Drag-to-reorder:** Reordering uses explicit, accessible Move Up / Move Down row buttons inside `Order` mode rather than drag handles.
- **Legacy `DiscoverViewModel.saveTrack()`:** Still writes to `saved_provider_tracks` and adds to a `"Bookmarks"` user playlist to preserve existing `DiscoverViewModelTest` expectations; `favoriteTrack()` already routes through `MusicRepository.toggleFavorite()` into the canonical `bookmarks` table, and `MIGRATION_13_14` copies existing `"Bookmarks"` playlist entries into `bookmarks`.
- **Legacy `ArtistDetailScreen` label:** Keeps `"Follow"`/`"Following"` labels to preserve existing accessibility tests, while persistence writes directly to canonical `bookmarks`.
- **Unmodified pre-existing baseline files:** `FavoritesScreen.kt` / `FavoritesViewModel.kt` remain on disk unreferenced by navigation (covered by `FavoritesViewModelTest`), avoiding unnecessary deletions.

---

## 17. Device Playtest Checklist
1. Open a custom-cover playlist and an auto-collage playlist: verify atmospheric tinting, large hero cover, smooth scroll-linked artwork fade/scale, and sticky top-bar title reveal match Album Detail and Artist Detail.
2. Verify `Play`, `Shuffle`, and `Bookmark` action bar spacing/alignment on portrait and landscape phones; confirm no duplicate `+` icon in the top bar.
3. On a user playlist, test `Add`, `Order` (Move Up / Move Down, leave & re-enter screen to confirm persisted Room order), `Rename`, `Change cover`, `Delete` (confirmation + back pop), and song removal.
4. On a curated playlist (`Dil Se, For You`, `Somewhere Between`), confirm `Bookmark Playlist` works while mutation actions stay hidden.
5. Play a track from a playlist and confirm Activity's Most Played Playlist updates accurately.
6. Upgrade an existing v13 install to v14 and verify previous Favorites, Saved Albums, Followed Artists, and `"Bookmarks"` playlist tracks all appear deduplicated inside Bookmarks with zero data loss.
7. Bookmark a song (from Home, Discover, Library, Player, Album/Artist/Playlist Detail), an album, an artist, and a playlist; confirm `Library → Bookmarks` total equals `All` and equals `Songs + Albums + Artists + Playlists`.
8. Test Bookmarks filters (`All`, `Songs`, `Albums`, `Artists`, `Playlists`), sort modes (`Recently bookmarked`, `Alphabetical`, `Recently released`), item taps (play song, open Album/Artist/Playlist Detail), and immediate count updates on removal.
9. Verify locked 4 bottom-nav tabs (`Home`, `Discover`, `Library`, `Activity`), mini-player clearance, and reduced-motion behavior.

---

## 18. Preservation Confirmation
All pre-existing uncommitted work and prior-task edits (search ranking, playability filtering, Discover playlist section cleanup, Activity redesign & playlist provenance, and Settings responsive layout) were preserved untouched. Zero commits, resets, reverts, stashes, or destructive cleanups were executed.
