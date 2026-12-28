# ARCLUNE — Playlist Detail & Unified Bookmarks Phase 0 Audit

Repository: `/home/saad/Arclune`  
Branch: `new-arclune-redesigned`  
Database Schema Version (Pre-Change): `13` (`exportSchema = false`)

---

## 1. Executive Summary

This audit covers two user-reported gaps prior to implementation:

1. **Playlist Detail visual and interaction gap:** Unlike `AlbumDetailScreen` and `ArtistDetailScreen`, `PlaylistDetailScreen` uses a flat opaque `TopAppBar`, a static small `150.dp` cover, no artwork-derived atmospheric backdrop, no scroll-linked artwork fade or header title entrance, an oversized full-width `"PLAY ALL"` button paired with mismatched `ButtonSize.LARGE` `Shuffle`/`Add Song` controls, a duplicate top-bar `+` icon, and no wired rename/delete/reorder/bookmark actions.
2. **Favorites count mismatch and fragmented saved items:** `LibraryScreen` displays `5` while opening `FavoritesScreen` displays only `3`, and saved items are scattered across **four disconnected persistence mechanisms** (`favorites`, `saved_albums`, `followed_artists`, and a literal `"Bookmarks"` user playlist created by `DiscoverViewModel.saveTrack()`), with no playlist bookmarking and no unified destination.

---

## 2. Album & Artist Immersive Header Mechanism (To Reuse Directly)

Both `app/src/main/java/com/arclune/ui/library/AlbumDetailScreen.kt` and `app/src/main/java/com/arclune/ui/library/ArtistDetailScreen.kt` already share a clean, low-overhead, zero-recomposition-per-pixel motion system:

| Reusable Component | File | Exact Behavior |
|---|---|---|
| `ReducedMotionPolicy.resolveHeroCollapseMotion(...)` | `app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt` | Computes `HeroCollapseMotionState` (`progress`, `backdropAlpha`, `backdropTranslationPx`, `artworkAlpha`, `artworkScale`, `artworkTranslationPx`, `heroTitleAlpha`, `showStickyBar`, `artworkAmbienceAlpha`) from `listState.firstVisibleItemIndex`, `listState.firstVisibleItemScrollOffset`, `collapseRangePx` (`240.dp` portrait / `150.dp` compact on Album), `isReducedMotion`, and `ArcluneTheme.motion.stickyBarRevealThreshold`. Snaps cleanly under reduced motion. |
| `CollectionAtmosphericBackdrop` | `app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt` | Full-bleed vertical gradient derived from `rememberArtworkPalette(artworkUri)` plus 480px `SubcomposeAsyncImage` with API 31+ light `8.dp` blur whose alpha dissolves smoothly along `artworkAmbienceAlpha`. |
| `CollectionDetailTopBar` | `app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt` | Transparent initially over the hero; smoothly animates title alpha (`showTitle = collapseMotion.showStickyBar`), `secondaryBg.copy(alpha = 0.92f)` backing, and subtle `CrimsonHairline` bottom accent divider (120ms `FastOutSlowInEasing`, or `snap()` under reduced motion). |
| `rememberCollectionDetailLayoutMetrics` / `CollectionDetailCenteredBox` | `app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt` | Responsive centered width and hero artwork dimensions across narrow phones and tablets/landscape. |
| `CollectionActionGroup` / `CollectionSaveFollowButton` | `app/src/main/java/com/arclune/ui/library/CollectionEditorialComponents.kt` | Shared primary/secondary/bookmark action bar language, already using `Icons.Filled.Bookmark` / `Icons.Outlined.BookmarkBorder`. |
| `TopEdgeFadeScrim` / `ArclunePullToRefreshBox` | `app/src/main/java/com/arclune/ui/components/` | Consistent top edge fade and pull-to-refresh feedback. |

`PlaylistDetailScreen` currently reuses **none** of the atmospheric backdrop, artwork palette, hero collapse motion, or transparent-to-sticky `CollectionDetailTopBar`.

---

## 3. Playlist Detail Audit

Inspected files:
- `app/src/main/java/com/arclune/ui/playlists/PlaylistDetailScreen.kt`
- `app/src/main/java/com/arclune/ui/playlists/PlaylistDetailViewModel.kt`
- `app/src/main/java/com/arclune/data/db/PlaylistDao.kt`
- `app/src/main/java/com/arclune/data/db/PlaylistSongDao.kt`
- `app/src/main/java/com/arclune/ui/playlists/PlaylistsViewModel.kt`
- `app/src/main/java/com/arclune/ui/components/PlaylistCollage.kt`
- `app/src/main/java/com/arclune/ui/components/PlaylistContextMenu.kt`

### Functional Controls & Capabilities Already Present
- **Play All / Play Song / Shuffle:** Present in `PlaylistDetailViewModel` and already pass `playlistId` into `playSongUseCase(song, list, playlistId)` (required for Activity Most Played Playlist provenance).
- **Add Song / Add Recommended Song:** Present via `addSong(songId)` and `addRecommendedSong(song)`.
- **Remove Song:** Present via `removeSong(songId)` for non-curated playlists.
- **Set Custom Cover:** Present via `setCustomCover(uri)` for non-curated playlists.
- **Refresh Recommendations:** Present via `refreshRecommendations()`.
- **Song Context Menu & Download State:** Present via `SongContextMenuDialog`, `AddToPlaylistDialog`, `SongDataDialog`, and `songDownloadHelper`.

### Gaps & Issues Identified
1. **No immersive scroll header or atmospheric backdrop:** `TopAppBar` is solid `primaryBg` and always displays the playlist title while the `150.dp` cover never fades or shrinks.
2. **Awkward, oversized control hierarchy:** `PlaylistPlayAllButton` fills full width with `vertical = 18.dp` and `headlineSmall` text, while `Shuffle` and `Add Song` sit in a separate oversized `ButtonSize.LARGE` row, and `+` is duplicated in the top app bar.
3. **Missing wired secondary actions:** `MusicRepository` already exposes `renamePlaylist(id, newName)` and `deletePlaylist(id)`, and `CrimsonRenamePlaylistDialog` / `CrimsonDeletePlaylistDialog` already exist, yet `PlaylistDetailViewModel` does not expose them.
4. **No track reordering:** `PlaylistSongDao` tracks `position` (`ORDER BY position ASC`), but has no position-update transaction for moving tracks up/down.
5. **No playlist bookmark toggle:** Playlists cannot be bookmarked at all.
6. **Palette extraction on collages/custom covers:** `rememberArtworkPalette` can derive color from `playlist.coverPath` (custom cover) falling back to `collageArtworks.firstOrNull()` so both custom-cover and auto-collage playlists get authentic atmospheric tints.

### Playlist Provenance & Curated Playlists
- Curated playlists (`-101L` `Dil Se, For You` and `-102L` `Somewhere Between`) live in `CuratedPlaylistDataSource`, not Room `playlists`.
- Curated playlists are read-only for rename, delete, cover edit, add/remove song, and reorder, **but they must support Bookmark / Remove Bookmark** using their canonical IDs (`playlist:id:-101`, `playlist:id:-102`).
- Existing `playSongUseCase(song, list, playlistId)` provenance must be preserved identically.

---

## 4. Favorites Count Mismatch (5 vs 3) & Fragmented Storage Audit

Inspected files:
- `app/src/main/java/com/arclune/ui/library/LibraryScreen.kt` (lines 330–490, 1020–1250)
- `app/src/main/java/com/arclune/data/repository/MusicRepositoryImpl.kt` (lines 120–360)
- `app/src/main/java/com/arclune/domain/usecase/GetFavoriteSongsUseCase.kt`
- `app/src/main/java/com/arclune/data/db/FavoriteEntity.kt` & `FavoriteDao.kt`
- `app/src/main/java/com/arclune/data/db/SavedAlbumEntity.kt` & `SavedAlbumDao.kt`
- `app/src/main/java/com/arclune/data/db/FollowedArtistEntity.kt` & `FollowedArtistDao.kt`
- `app/src/main/java/com/arclune/data/repository/CollectionLibraryRepositoryImpl.kt`
- `app/src/main/java/com/arclune/ui/favorites/FavoritesScreen.kt` & `FavoritesViewModel.kt`
- `app/src/main/java/com/arclune/ui/discover/DiscoverViewModel.kt` (lines 1860–2000)

### Exact Root Cause of 5 vs 3
1. **`LibraryScreen.kt`** computes the Favorites badge count as **`favoriteSongIds.size`** (lines 339, 365, 391, 417, 456), which comes directly from `FavoriteDao.observeFavoriteIds()`: raw row count of the `favorites` table (`SELECT songId FROM favorites ORDER BY addedAt DESC`).
2. **`GetFavoriteSongsUseCase.kt`** (lines 15–49) renders `FavoritesScreen` by running `favIdStrings.mapNotNull { ... }.distinctBy { provider:trackId ?: id.value }` against the live union library and curated tracks.
3. Consequently, **two compounding defects** inflate the count above the displayed songs:
   - **Duplicate equivalent IDs:** `MusicRepositoryImpl.toggleFavorite()` inserts the raw `songId.value` passed by the caller (`saved_5`, `jiosaavn:xyz`, `download_3`, curated ID, or `online:provider:id`) rather than canonicalizing the primary key. Equivalent records inserted across surfaces/states produce multiple rows for one logical track.
   - **Orphaned / unhydrated IDs:** Removed device songs, deleted downloads, or unhydrated provider IDs remain counted in `favoriteSongIds.size` while `mapNotNull` silently drops them from `FavoritesScreen`.

### Fragmentation Across Saved Entity Types
| Entity Type | Pre-Change Storage | UI Icon / Label | Problem |
|---|---|---|---|
| Songs | `favorites` table (`FavoriteEntity`) | Heart / `"Favorites"` | Raw row count drifts from resolved distinct songs; no metadata snapshot fallback. |
| Albums | `saved_albums` table (`SavedAlbumEntity`, v12) | Bookmark / `"Save album"` | Invisible from Favorites; separate table & repository. |
| Artists | `followed_artists` table (`FollowedArtistEntity`, v12) | PersonAdd / `"Follow"` | Invisible from Favorites; separate table & repository. |
| Playlists | None | None | Cannot bookmark playlists at all. |
| Discover `saveTrack()` | Creates literal `"Bookmarks"` row in `playlists` | Bookmark icon | Confuses saved items with ordinary user playlists; disconnected from Favorites/Albums/Artists. |

---

## 5. Planned Canonical Bookmarks Architecture & Safe Migration (`MIGRATION_13_14`)

### Canonical Room Entity (`bookmarks`, DB v14)
Single source of truth table `bookmarks`:
- `bookmarkKey` (`PRIMARY KEY`):
  - `SONG`: `song:canon:<canonicalProvider>:<providerTrackId>` or `song:local:<songId>`
  - `ALBUM`: `album:<AlbumSaveTarget.resolveAlbumKey(...)>`
  - `ARTIST`: `artist:<ArtistFollowTarget.resolveArtistKey(...)>`
  - `PLAYLIST`: `playlist:id:<playlistId>`
- `entityType`: `"SONG"`, `"ALBUM"`, `"ARTIST"`, `"PLAYLIST"`
- Identity & routing: `canonicalId`, `localId`, `providerId`, `providerItemId`, `routeToken`
- Display snapshot & sorting metadata: `title`, `subtitle`, `artworkUrl`, `year`, `releaseDate`, `trackCount`, `durationMs`, `editionTag`, `releaseType`, `extraMetadata`, `createdAt`
- Indices on `(entityType)`, `(createdAt)`, `(localId)`, and `(providerId, providerItemId)`.

### Non-Destructive Migration (`MIGRATION_13_14`)
- Creates `bookmarks` and indices (`CREATE TABLE IF NOT EXISTS`).
- Copies valid rows with `INSERT OR IGNORE` (preserving oldest/canonical metadata and deduplicating collisions):
  - `favorites` → `SONG` bookmarks (joining `saved_provider_tracks` and `downloads` where matched to normalize canonical `song:canon:<provider>:<trackId>` keys and hydrate title/artist/artwork/duration; preserving unresolved legacy IDs as `song:local:<songId>` for live hydration or graceful fallback — never silently deleting user saves).
  - `saved_albums` → `ALBUM` bookmarks (`album:` + `albumKey`, all columns preserved).
  - `followed_artists` → `ARTIST` bookmarks (`artist:` + `artistKey`, all columns preserved).
  - Rows inside any existing playlist named `'Bookmarks'` (case-insensitive) → `SONG` bookmarks (joining `saved_provider_tracks` and `downloads` when present), while leaving the user playlist intact without destructive deletion.
- Legacy tables (`favorites`, `saved_albums`, `followed_artists`) are **not dropped**, guaranteeing zero data loss and backward compatibility.

### Single Source of Truth at Runtime
- `BookmarksRepository` (`BookmarksRepositoryImpl`) owns reads/writes to `BookmarkDao`, hydrates live song/playlist metadata from `MusicRepository` and `CuratedPlaylistDataSource` (falling back gracefully to persisted snapshot fields when offline or missing), deduplicates strictly by canonical `bookmarkKey`, and emits `BookmarkCounts(all, songs, albums, artists, playlists)` derived from the **exact same list** rendered by `BookmarksScreen`.
- `CollectionLibraryRepositoryImpl` delegates directly to `BookmarkDao` so `AlbumDetailScreen` and `ArtistDetailScreen` share the exact canonical table.
- `MusicRepositoryImpl` optionally syncs `toggleFavorite` / `getFavoriteSongIds` with `BookmarkDao` when injected via Hilt, so every song bookmark/heart surface (`Home`, `Library`, `Discover`, `AlbumDetail`, `ArtistDetail`, `PlaylistDetail`, `Player`) reads and writes the same canonical Bookmarks truth with zero count drift.
- `LibraryScreen` replaces the Favorites hero card with **Bookmarks** showing `BookmarkCounts.all`.
- Locked primary bottom navigation remains untouched: **Home, Discover, Library, Activity**. `Screen.Bookmarks` (`"bookmarks"`) is added as a secondary destination, and `Screen.Favorites` (`"favorites"`) routes to the unified `BookmarksScreen` for compatibility.
