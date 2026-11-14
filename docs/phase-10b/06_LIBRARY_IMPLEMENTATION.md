# Deliverable 06 — Library Navigation Structure Implementation

## Executive Summary

Phase 10A audit identified navigational inconsistencies and hierarchy confusion in the Library screen:
1. **Misplaced Downloads Functionality**: Downloads was previously isolated into a top-shelf shortcut card alongside Favorites, leaving the 4 content tabs as `Playlists`, `Albums`, `Artists`, `Songs`. This created redundancy because Playlists was already a dedicated top-level route (`Screen.Playlists`), while downloaded music lacked a direct filtered view within the local catalog.
2. **Approved Phase 10A/10B Architecture**:
   - Rebalance the top shelf cards to represent user-curated collections: **Favorites** and **Playlists**.
   - Rebalance the primary content tabs to represent media categorization: **Downloads**, **Albums**, **Artists**, and **Songs**.
   - Ensure zero database migrations: No schema modifications, Room entities, or DataStore changes were introduced.

---

## 1. Architectural Changes

### 1.1 Top Shelf Shortcuts

The top shelf in `LibraryScreen.kt` previously rendered:
- Left: `Favorites` -> navigated to `Screen.Favorites`
- Right: `Downloads` -> navigated to `Screen.Downloads`

Under the approved Phase 10B implementation, the top shelf now represents high-level curated collections:
- Left: `Favorites` (icon: `Icons.Outlined.Favorite`, title: "Favorites", subtitle: "Loved tracks") -> navigates to `Screen.Favorites`.
- Right: `Playlists` (icon: `Icons.Outlined.QueueMusic`, title: "Playlists", subtitle: "Custom playlists") -> navigates to `Screen.Playlists` via `onNavigateToPlaylists`.

Both buttons maintain 48dp minimum touch bounds, accessible contrast, and tactile press micro-interactions with reduced-motion compliance.

### 1.2 Content Tabs Hierarchy

The `LibraryTab` enum in `com.arclune.ui.library.LibraryUiState.kt` was updated:

```kotlin
// Before (Phase 10A)
enum class LibraryTab(val title: String) {
    PLAYLISTS("Playlists"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    SONGS("Songs")
}

// After (Phase 10B Approved)
enum class LibraryTab(val title: String) {
    DOWNLOADS("Downloads"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    SONGS("Songs")
}
```

Default tab remains `LibraryTab.SONGS` (`val selectedTab: LibraryTab = LibraryTab.SONGS`).

### 1.3 Downloads Tab Content (`DownloadsTabContent`)

When `LibraryTab.DOWNLOADS` is selected in `LibraryScreen.kt`, the UI renders the new `DownloadsTabContent` composable:
- Filters active library songs using:
  ```kotlin
  state.songs.filter { 
      it.isDownloaded || 
      it.source == SongSource.ARCLUNE_DOWNLOAD || 
      it.id.value.startsWith("download_") 
  }
  ```
- Renders an empty state (`ArcluneEmptyState` with `Icons.Outlined.CloudDownload`, title: "No downloads yet", description: "Downloaded tracks will appear here for offline playback.") when no downloaded tracks exist.
- Displays downloaded items using the standard `SongItemRow` with `isDownloaded = true` indicator pill, active playback indicators, and long-press context menu for deletion and playlist management.

---

## 2. Zero Database Migration Verification

A strict boundary of Phase 10B is that existing user data, Room tables, and DataStore preferences must not be mutated or deleted.

| Area | Status | Evidence |
|---|---|---|
| Room Database Version | Unchanged (v1) | `AppDatabase.kt` remains at version 1 with zero schema changes. |
| Entity Schemas | Unchanged | `SongEntity`, `PlaylistEntity`, `DownloadEntity`, `FavoriteSongEntity` unaltered. |
| DAOs & Queries | Reused | `getSongsUseCase` and `getPlaylistsUseCase` flow directly into the updated UI layer. |
| DataStore Preferences | Unchanged | Preference keys and settings datastores untouched. |

---

## 3. Files Modified

1. `app/src/main/java/com/arclune/ui/library/LibraryUiState.kt`:
   - Updated `LibraryTab` enum: replaced `PLAYLISTS("Playlists")` with `DOWNLOADS("Downloads")`.
2. `app/src/main/java/com/arclune/ui/library/LibraryScreen.kt`:
   - Updated top shelf shortcut card from `Downloads` to `Playlists` (`Icons.Outlined.QueueMusic`).
   - Updated tab content routing: `LibraryTab.DOWNLOADS` replaces `LibraryTab.PLAYLISTS`.
   - Added `DownloadsTabContent` Composable with offline track filtering and empty state.
