# ARCLUNE ANDROID — PHASE 10A
# WORKSTREAM E: LIBRARY HIERARCHY & DOWNLOADS ARCHITECTURE AUDIT

**Target Package:** `com.arclune.redesigned`  
**Branch:** `new-arclune-redesigned`  
**Core Classes:** `LibraryScreen.kt`, `LibraryUiState.kt`, `DownloadsScreen.kt`, `DownloadRepositoryImpl.kt`  
**Investigation Date:** November 2026  
**Status:** Audit & Architecture Planning Only (No production code modified)

---

## 1. EXECUTIVE SUMMARY & PROBLEM DEFINITION

A prominent usability issue identified in Arclune Android release candidate 1.0.0 is the **incorrect Library navigation hierarchy and misplaced Downloads functionality**.

### The Usability Defect:
- In `LibraryScreen.kt` (lines 185–202), the top shelf features two prominent shortcut cards: **Favorites** and **Downloads**.
- Directly underneath this card shelf, the tab navigation bar lists: **Playlists**, **Albums**, **Artists**, and **Songs**.
- This creates an unnatural and confusing mental model for users:
  1. **Playlists** (a user-curated collection similar to Favorites) is demoted to a content tab.
  2. **Downloads** (an offline media storage category similar to Local Songs) is elevated to a top shortcut shelf.
  3. Clicking the top "Downloads" card abruptly routes the user into a completely separate full-screen `DownloadsScreen`, fragmenting the unified browsing experience of the Library.

### The Correct Mental Model:
Users expect:
- **Top Card Shelf (User Curations & Shortcuts):**
  - **Favorites** (Loved Tracks)
  - **Playlists** (User Playlists & Mixes)
- **Content Tabs (Media Types & Storage Sources):**
  - **Downloads** (Offline Tracks & Cache)
  - **Songs** (All Local + Downloaded Tracks)
  - **Albums** (Grouped by Album)
  - **Artists** (Grouped by Artist)

---

## 2. CODE AUDIT & HIERARCHICAL ANALYSIS

### 2.1 Current Implementation in `LibraryScreen.kt`

```kotlin
// Lines 185-202 of LibraryScreen.kt
// Shortcuts shelf: Favorites & Downloads (Defective Hierarchy)
Row(
    modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp)
) {
    LibraryHalfCard(
        icon = Icons.Outlined.Favorite,
        title = "Favorites",
        subtitle = "Loved tracks",
        onClick = onNavigateToFavorites,
        modifier = Modifier.weight(1f)
    )
    LibraryHalfCard(
        icon = Icons.Outlined.Download,
        title = "Downloads",
        subtitle = "Offline songs",
        onClick = onNavigateToDownloads, // Abrupt navigation out of Library
        modifier = Modifier.weight(1f)
    )
}
```

### 2.2 Current Tab Enumeration in `LibraryUiState.kt`

```kotlin
// Lines 8-13 of LibraryUiState.kt
enum class LibraryTab(val title: String) {
    PLAYLISTS("Playlists"), // ⚠️ Demoted to tab
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    SONGS("Songs")
}
```

Notice that:
- `LibraryTab` includes `PLAYLISTS`, which occupies valuable tab bar horizontal width.
- `Downloads` has no tab representation at all; it exists only as a shortcut card that launches an external screen (`DownloadsScreen`).

---

## 3. DOWNLOADS ARCHITECTURE & PERSISTENCE VERIFICATION

An essential investigation question for Phase 10A is whether rearranging this hierarchy requires any database schema migrations or changes to how downloads are stored.

### 3.1 Persistence & Data Source Inspection
1. **Room Database Entities**:
   - `DownloadEntity.kt` tracks downloads with status (`PENDING`, `DOWNLOADING`, `COMPLETED`, `PAUSED`, `FAILED`), downloaded bytes, total bytes, and local file path.
   - `SongEntity.kt` stores songs with `SongSource.DEVICE` and `SongSource.ARCLUNE_DOWNLOAD`.
2. **Audio File Storage**:
   - Completed audio files are stored in app-scoped external storage (`context.getExternalFilesDir(Environment.DIRECTORY_MUSIC)`).
   - Once a download finishes, `DownloadReconciler` automatically maps it into `SongSource.ARCLUNE_DOWNLOAD`, making it directly queryable through `MusicRepository.observeSongs()`.
3. **Migration Risk Assessment**:
   - **ZERO Database Migrations Required**: Promoting Playlists to the top shelf and moving Downloads into a `LibraryTab.DOWNLOADS` tab requires **no changes** to SQLite tables, DAO queries, or entity definitions.
   - Both `ObserveDownloadsUseCase` and `ObservePlaylistsUseCase` are already fully implemented and tested.

---

## 4. PROPOSED PHASE 10B ARCHITECTURE: UNIFIED HIERARCHY

```mermaid
graph TD
    subgraph LibraryScreen["Library Screen Layout"]
        TopBar["Top App Bar: 'Library' + Scan/Search/Settings"]
        
        subgraph TopShelf["Top Curations Shelf (Half-Cards)"]
            FavCard["❤️ Favorites (Loved Tracks)"]
            PlaylistCard["📁 Playlists (Custom Playlists)"]
        end
        
        subgraph TabBar["Content Tabs (Scrollable / Fixed Row)"]
            TabDownloads["📥 Downloads"]
            TabSongs["🎵 Songs"]
            TabAlbums["💿 Albums"]
            TabArtists["🎤 Artists"]
        end
        
        subgraph TabContent["Tab Content Host"]
            DownContent["Downloads View: Offline Tracks + Download Progress"]
            SongsContent["All Songs: Grouped & Alphabetized"]
            AlbumsContent["Albums Grid: Artwork + Track Count"]
            ArtistsContent["Artists Grid: Circular Artwork + Album Count"]
        end
    end

    TopBar --> TopShelf
    TopShelf --> TabBar
    TabBar --> TabContent
    TabDownloads -.-> DownContent
    TabSongs -.-> SongsContent
    TabAlbums -.-> AlbumsContent
    TabArtists -.-> ArtistsContent
```

### 4.1 Proposed Updates to `LibraryUiState.kt`

```kotlin
enum class LibraryTab(val title: String) {
    DOWNLOADS("Downloads"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists")
}

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.SONGS,
    val sortOption: SongSortOption = SongSortOption.TITLE,
    val contentState: LibraryContentState = LibraryContentState.Loading,
    val isRefreshing: Boolean = false,
    val activeDownloadsCount: Int = 0,
    val totalPlaylistsCount: Int = 0
)
```

### 4.2 Top Shelf Refactoring in `LibraryScreen.kt`

```kotlin
// Phase 10B Proposed Layout
Row(
    modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = ArcluneTheme.spacing.medium, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp)
) {
    LibraryHalfCard(
        icon = Icons.Outlined.Favorite,
        title = "Favorites",
        subtitle = "${favoriteSongIds.size} tracks",
        onClick = onNavigateToFavorites,
        modifier = Modifier.weight(1f)
    )
    LibraryHalfCard(
        icon = Icons.Outlined.QueueMusic,
        title = "Playlists",
        subtitle = "${playlists.size} playlists",
        onClick = onNavigateToPlaylists,
        modifier = Modifier.weight(1f)
    )
}
```

### 4.3 Integrated Downloads Tab Content
Instead of forcing the user off-screen, selecting the **Downloads** tab within `LibraryScreen` will display:
1. **Active Downloads Banner (if any)**:
   - A compact progress indicator showing tracks currently downloading in the background.
2. **Downloaded Tracks List**:
   - The list of fully offline audio tracks (`SongSource.ARCLUNE_DOWNLOAD`), with instant tap-to-play support and offline storage size indicators.

---

## 5. UI/UX ADVANTAGES

1. **Cognitive Consistency**:
   - Top shelf now exclusively contains *curations* (Favorites and Playlists).
   - Bottom tabs now exclusively contain *audio collections* (Downloads, Songs, Albums, Artists).
2. **Elimination of Navigation Jarring**:
   - Users no longer leave the Library screen just to view their offline tracks.
3. **Touch Target Accessibility**:
   - Maintaining 4 horizontal tabs (Downloads, Songs, Albums, Artists) fits comfortably across standard 360dp–412dp Android phone widths without cramped text or overflow.

---

## 6. VERIFICATION CRITERIA FOR PHASE 10B

1. **Navigation Flow**:
   - Tapping "Playlists" in the top shelf routes to the full Playlists grid/management screen.
   - Selecting "Downloads" tab displays all offline tracks without triggering an activity or scaffold transition.
2. **Visual Parity**:
   - Ensure the new card layout strictly adheres to `Design_Sheet/ARCLUNEDS.png` styling (border gradients, crimson tinting, 12dp corner radiuses).
3. **Data Integrity**:
   - Confirm all existing favorites, custom playlists, and downloaded MP3 files are accurately displayed in their respective views without data loss.
