# ARCLUNE V3 — UI.1B: SCREEN ARCHITECTURE & MIGRATION AUDIT

> **Authoritative Pre-Implementation Screen Architecture, Component Coupling & Migration Roadmap**  
> **Repository Baseline**: Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Target Version**: V3.0.0 UI/UX Architecture  
> **Date**: November 2026  
> **Status**: COMPLETED INVESTIGATION AUDIT (Strict Read-Only — Zero Code Modifications)

---

## 1. Executive Summary

Slice UI.1A established and verified the foundational semantic token contracts across Android Compose (`ArcluneShadowTokens`, `ArcluneComponentTokens`, `ArcluneThemeCompositionTest`) and Web CSS/Tailwind (`tokens.css`, `theme.ts`, `ThemeTokensContract.test.ts`).

This audit (**UI.1B**) provides a comprehensive, strictly read-only forensic examination of all existing Android and Web screens, component hierarchies, styling coupling, motion interactions, and visual baselines in Arclune. The objective is to map exact dependencies, identify architectural bottlenecks, and establish a staged, multi-slice UI overhaul roadmap that protects core playback and provider stability while realizing the **Design North Star**.

### Key High-Level Findings

1. **Player Architecture Fragmentation**:
   - The Design North Star mandates a cohesive player experience uniting three connected modes (**Cover**, **Lyrics**, **Queue**), fluid mini-player expansion, and shared-element artwork continuity.
   - Currently on **Android**, the mini-player (`MiniPlayer.kt`) navigates via standard `NavHost` route replacement (`Screen.Player.route`), rendering a separate 300dp artwork instance in `PlayerScreen.kt`. Queue is an isolated modal bottom sheet (`QueueBottomSheet`), and Lyrics is an overlay (`MaximizedLyricsView`), rather than a cohesive swipeable 3-mode container.
   - Currently on **Web**, the desktop experience relies on a fixed 84px bottom bar (`BottomPlayerBar.tsx`) and an off-canvas drawer (`RightPanel.tsx`), while mobile relies on a floating mini-player (`MiniPlayer.tsx`) that opens a fullscreen modal (`FullscreenPlayerModal.tsx`). Within the modal, Artwork, Lyrics, and Queue switch via conditional DOM replacement rather than a fluid carousel.

2. **Absence of Dedicated Artist and Album Screens**:
   - Neither Android nor Web possesses dedicated `ArtistScreen` / `ArtistView` or `AlbumScreen` / `AlbumView` routes.
   - On Android, albums and artists exist solely as collapsible inline accordion rows inside `LibraryScreen.kt` (`AlbumsTabContent`, `ArtistsTabContent`).
   - On Web, `LibraryView.tsx` only contains tabs for Playlists and Liked Songs; artist and album browsing is absent outside of metadata text in search results.

3. **Android Component Triad Duplication & Direct Coupling**:
   - Android maintains three competing component sets:
     - `ArclunePrimitives.kt` (Theme-aware generic primitives: `ArcluneCard`, `ArcluneButton`, `ArcluneIconButton`, `ArcluneSectionHeader`, `ArcluneEmptyState`).
     - `CrimsonComponents.kt` (58.6 KB; hard-prefixed Classic Crimson components: `CrimsonCard`, `CrimsonButton`, `CrimsonIconButton`, `CrimsonFloatingNavBar`, `CrimsonBottomBar`, `CrimsonQueueCard`, `CrimsonGroupCard`, `CrimsonSettingRow`, etc.).
     - `AeroComponents.kt` (43.1 KB; hardcoded Frutiger Aero exploratory components: `AeroCard`, `AeroButton`, etc.).
   - Screens (`HomeScreen.kt`, `DiscoverScreen.kt`, `LibraryScreen.kt`, `SearchScreen.kt`, `SettingsScreen.kt`, `ArcluneNavGraph.kt`) are directly coupled to `CrimsonComponents` by explicit class name rather than consuming theme-aware primitives or semantic design tokens.

4. **Styling Hotspots & Dead Code**:
   - Over 30 occurrences of hardcoded `Color.White`, un-tokenized amber warnings (`Color(0xFFE5A93C)`), and inline hex gradients exist across Android screens.
   - Web has hardcoded CSS gradient strings in `FullscreenPlayerModal.tsx:183`, `AudioVisualizer.tsx:106-109`, and `Artwork.tsx:16-21`.
   - Verified dead/unused components identified on disk: `CrimsonBottomBar` (`CrimsonComponents.kt:822`), `CrimsonRailHeader` (`CrimsonComponents.kt:604`), `ThemeVariantRow` (`SettingsScreen.kt:348`), `AeroQueueCard` (`PlayerScreen.kt:1836`), `AeroSearchBar`, `AeroNavigationBar`, `AeroBubble`, `AeroDialog` (`AeroComponents.kt`), and `VisualizerPlaceholder.tsx` (`web/src/components/player/`).

---

## 2. Android Screen Inventory

The Android navigation graph is centralized in [ArcluneNavGraph.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt) under `MainActivity.kt`. It hosts 12 routes with a 4-destination primary bottom navigation pill (Home, Discover, Library, Activity).

### Screen-by-Screen Breakdown

| Route / Screen | File Location | Key Composables | ViewModels / State | Theme Token Consumption | Hardcoded Styling & Coupling |
|:---|:---|:---|:---|:---|:---|
| **App Shell & Nav** (`ArcluneNavGraph`) | [ArcluneNavGraph.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt) | `ArcluneNavGraph`, `PrimarySwipeContainer`, `Scaffold`, `CrimsonFloatingNavBar`, `MiniPlayer` | Observes `playbackController.playbackState` via `distinctUntilChanged` (song & isPlaying only) | Consumes `ReducedMotionPolicy`, `ArcluneTheme.isReducedMotion` | Coupled directly to `CrimsonFloatingNavBar` and `MiniPlayer`. Unused import `CrimsonBottomBar`. |
| **Home** (`Screen.Home`) | [HomeScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/home/HomeScreen.kt) | `HomeScreen`, `HomeHeader`, `HomeAtmosphere`, `HomeSectionTitle`, `AlbumsRow` | `HomeViewModel`, `HomeUiState` | Consumes `ArcluneTheme.colors.textPrimary`, `textSecondary`, `cardSurface` | Coupled to `CrimsonCard`, `CrimsonIconButton`. Uses `ArtworkVariant.CAROUSEL` (116dp). |
| **Discover** (`Screen.Discover`) | [DiscoverScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/discover/DiscoverScreen.kt) | `DiscoverScreen`, `DiscoverEditorialLanding`, `DiscoveryItemRow`, `DiscoverArtworkThumbnail`, `DiscoverHero` | `DiscoverViewModel`, `DiscoverUiState` | Consumes `ArcluneTheme.colors.accent`, `secondaryBg` | 10 hardcoded genre badge colors (`Color(0xFF6B3A44)`, etc. at L528-537). Coupled to `CrimsonChip`, `CrimsonActionRow`. Contains `SketchAlbumHeroFrame` branch. |
| **Library** (`Screen.Library`) | [LibraryScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/LibraryScreen.kt) | `LibraryScreen`, `LibraryHalfCard`, `TabRow`, `AlbumsTabContent`, `ArtistsTabContent`, `SongsTabContent`, `DownloadsTabContent` | `LibraryViewModel`, `LibraryUiState` | Consumes `ArcluneTheme.colors.accent`, `textPrimary`, `textSecondary`, `adaptiveLayout` | Coupled to `CrimsonButton`, `CrimsonIconButton`. Tab indicator hardcoded height `3.dp`. Context menu dialog uses standard `AlertDialog`. |
| **Activity** (`Screen.Activity`) | [ActivityScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/activity/ActivityScreen.kt) | `ActivityScreen`, `ActivityPeriodSelector`, `ListeningStatsCard`, `CrimsonPodium` | `ActivityViewModel`, `ActivityUiState` | Consumes `ArcluneTheme.colors.cardSurface`, `border`, `adaptiveLayout` | Uses `Color.White` in 5 places (L301, `CrimsonPodium.kt:404, 415`). Uses `crimsonPress` modifier. |
| **Search** (`Screen.Search`) | [SearchScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/search/SearchScreen.kt) | `SearchScreen`, `SearchCategory` chips, `SongItemRow`, `AlbumItemRow`, `ArtistItemRow`, `PlaylistItemRow` | `SearchViewModel`, `SearchUiState` | Consumes `ArcluneTheme.colors.textPrimary`, `border`, `secondaryBg` | Coupled to `CrimsonChip`, `CrimsonIconButton`. Uses `LocalFocusManager` and `imePadding`. |
| **Player** (`Screen.Player`) | [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt) | `PlayerScreen`, `PlayerContent`, `PlayerTopBar`, `ArtworkPresentation`, `TrackMetadataSection`, `SeekScrubber`, `PlaybackControlsRow`, `PlayerUtilityRow`, `QueueBottomSheet`, `MaximizedLyricsView`, `LyricsScrollView` | `MainPlayerViewModel`, `PlaybackState`, `LyricsUiState`, `VisualizerState` | Consumes `ArcluneTheme.colors.accent`, `cardSurface`, `motion.springPress`, `adaptiveLayout` | 2,709 lines. Hardcoded `Color(0xFFE5A93C)` (unsynchronized amber, L2216), `Color.White` (L1745, 1789). Contains unused `AeroQueueCard` (L1836). |
| **Playlists** (`Screen.Playlists`) | [PlaylistsScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/playlists/PlaylistsScreen.kt) | `PlaylistsScreen`, `PlaylistItemRow`, `CreatePlaylistDialog` | `PlaylistsViewModel` | Consumes `ArcluneTheme.colors.accent`, `cardSurface` | Coupled to `PlaylistItemRow`. |
| **Playlist Detail** (`Screen.PlaylistDetail`) | [PlaylistDetailScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/playlists/PlaylistDetailScreen.kt) | `PlaylistDetailScreen`, `PlaylistHeader`, `SongItemRow` | `PlaylistDetailViewModel` | Consumes `ArcluneTheme.colors.textPrimary`, `cardSurface` | Hardcoded `val contentColor = Color.White` (L627). Shimmer animation using infinite transition. |
| **Favorites** (`Screen.Favorites`) | [FavoritesScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/favorites/FavoritesScreen.kt) | `FavoritesScreen`, `TopAppBar`, `SongItemRow` | `FavoritesViewModel` | Consumes `ArcluneTheme.colors.accent`, `textPrimary` | Reuses `SongItemRow`. Standard Material3 TopAppBar. |
| **Downloads** (`Screen.Downloads`) | [DownloadsScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/downloads/DownloadsScreen.kt) | `DownloadsScreen`, `DownloadItemRow`, `LinearProgressIndicator` | `DownloadsViewModel` | Consumes `ArcluneTheme.colors.cardSurface`, `accent` | Reuses `SongListSkeleton`. |
| **Settings** (`Screen.Settings`) | [SettingsScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/settings/SettingsScreen.kt) | `SettingsScreen`, `CrimsonGroupCard`, `CrimsonSettingRow`, `CrimsonToggle`, `CrimsonSeekBar`, `AeroCard` | `SettingsViewModel` | Consumes `ArcluneTheme.colors.textPrimary`, `accent` | Contains dead `ThemeVariantRow` (L348). Hardcoded Frutiger Aero user profile card (L146-207) with `AeroAqua`, `AeroDeepSky`, `Color.White`. |
| **About** (`Screen.About`) | [AboutScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/settings/AboutScreen.kt) | `AboutScreen`, `ProviderTransparency`, `LicenseSection` | `SettingsViewModel` | Consumes `ArcluneTheme.colors.cardSurface`, `border` | Dense informational card list. |

---

## 3. Web Screen Inventory

The Web application uses hash-based client routing orchestrated by [AppRouter.ts](file:///home/saad/Arclune/web/src/services/navigation/AppRouter.ts) and hosted in [AppShell.tsx](file:///home/saad/Arclune/web/src/components/layout/AppShell.tsx) under `App.tsx`.

### View-by-View Breakdown

| View / Component | File Location | Key Subcomponents | Services & Contexts | CSS / Tailwind Classes | Hardcoded Styling & Token Gaps |
|:---|:---|:---|:---|:---|:---|
| **App Shell** (`AppShell`) | [AppShell.tsx](file:///home/saad/Arclune/web/src/components/layout/AppShell.tsx) | `Sidebar`, `Header`, `RightPanel`, `BottomPlayerBar`, `MiniPlayer`, `MobileBottomNav`, `FullscreenPlayerModal` | Receives state from `App.tsx` (`PlaybackController`, `StorageContext`, `LyricsContext`) | `bg-arclune-bg`, `text-arclune-text-primary`, `overflow-hidden` | Responsive split: Desktop/Tablet (`BottomPlayerBar`), Mobile (<768px: `MiniPlayer` + `MobileBottomNav`). |
| **Home** (`HomeView`) | [HomeView.tsx](file:///home/saad/Arclune/web/src/views/HomeView.tsx) | `WelcomeBanner`, Featured Spotlight Hero, `SectionShelf` ("Recent Listening", "Atmospheric Playlists"), `TrackRow`, `TrackCard` | `playlists`, `recentTracks`, `onPlayTrack` | `bg-gradient-to-r from-arclune-crimson-deep/80 via-arclune-surface/90 to-arclune-bg-secondary`, `shadow-card` | Ambient blur element uses `bg-arclune-crimson/20 blur-3xl`. 2-column grid on desktop for `TrackRow`. |
| **Discover** (`DiscoverView`) | [DiscoverView.tsx](file:///home/saad/Arclune/web/src/views/DiscoverView.tsx) | `SectionShelf`, Audius Trending shelf, Apple Music Top Charts shelf, Genre Category Chips (`DEMO_GENRES`), `TrackRow` | `providerService.getTrending`, `providerService.getTopCharts` | `animate-fade-in`, `bg-arclune-surface/60`, `border-arclune-border-strong` | Genre cards use demo mock gradients in `demoData.ts:136-166` (`from-[#2A080C] to-[#160306]`). |
| **Search** (`SearchView`) | [SearchView.tsx](file:///home/saad/Arclune/web/src/views/SearchView.tsx) | Search input, Provider filter chips (9 providers), Duration filters, Sort options dropdown, `TrackRow` | `providerService.searchAll`, `AbortController` cancellation | `bg-arclune-surface/40`, `focus-within:border-arclune-crimson`, `border-arclune-border` | Debounced query handling (300ms). Dynamic status badge indicators. |
| **Library** (`LibraryView`) | [LibraryView.tsx](file:///home/saad/Arclune/web/src/views/LibraryView.tsx) | Tab switcher (Playlists vs Liked Songs), Liked Songs Hero Card, `TrackCard` grid, `TrackRow` list | `playlists`, `likedTracks` from `StorageContext` | `bg-gradient-to-br from-arclune-crimson to-arclune-crimson-deep`, `shadow-crimson-glow` | Missing Albums and Artists tabs present on Android. Hero card has hardcoded `Heart size={24} className="fill-white"`. |
| **Playlist Detail** (`PlaylistDetailView`) | [PlaylistDetailView.tsx](file:///home/saad/Arclune/web/src/views/PlaylistDetailView.tsx) | `PlaylistArtwork`, Header stats, Play/Shuffle action buttons, Recommendations candidate shelf, `TrackRow` | `recommendationEngine`, `PlaylistsRepository` | `bg-arclune-surface/30`, `backdrop-blur-md`, `border-arclune-border-strong` | Background banner uses `PlaylistArtwork` with fallbacks (`from-[#3D0A14] via-[#221016] to-[#121113]`). |
| **Bottom Player Bar** (`BottomPlayerBar`) | [BottomPlayerBar.tsx](file:///home/saad/Arclune/web/src/components/player/BottomPlayerBar.tsx) | `Artwork`, Transport controls (Shuffle, Prev, Play/Pause, Next, Repeat), `Slider` scrubber, `AudioVisualizer`, Volume slider, Expand button | `playbackState`, `onSeek`, `onVolumeChange` | `h-[84px]`, `bg-arclune-bg-secondary/95`, `backdrop-blur-2xl`, `border-t border-arclune-border-strong` | Inline visualizer canvas embedded directly between controls. Hidden on `<md` viewport. |
| **Fullscreen Modal** (`FullscreenPlayerModal`) | [FullscreenPlayerModal.tsx](file:///home/saad/Arclune/web/src/components/player/FullscreenPlayerModal.tsx) | Top bar, 3-mode stage (`artwork`, `lyrics`, `queue`), Scrubber, Controls, Volume | `useLyrics`, `playbackState`, `onSeek` | `fixed inset-0 z-50 bg-[#121113]`, `animate-slide-up` | Inline style `background: radial-gradient(...)` (L183). 3 modes toggle conditionally via DOM replacement. |
| **Right Panel** (`RightPanel`) | [RightPanel.tsx](file:///home/saad/Arclune/web/src/components/layout/RightPanel.tsx) | Header tabs (`queue` vs `lyrics`), Draggable queue list, Synced lyrics autoscroller with `data-lyric-index` | `useLyrics`, `queue`, `onSeek`, `onReorderQueue` | `w-[360px] xl:w-[400px]`, `bg-arclune-bg-secondary/98`, `backdrop-blur-xl`, `border-l` | Smooth auto-scroll tracking active line with manual scroll override lock. |
| **MiniPlayer (Mobile)** (`MiniPlayer`) | [MiniPlayer.tsx](file:///home/saad/Arclune/web/src/components/player/MiniPlayer.tsx) | Floating pill, `Artwork`, Track info, Play/Pause button, Like button, top progress line | `playbackState`, `onExpand` | `fixed bottom-[60px] left-2 right-2 h-[56px]`, `rounded-2xl`, `backdrop-blur-2xl` | Embedded progress bar uses inline `style={{ width: progressRatio% }}`. |
| **Settings & Privacy** (`MiscellaneousView`) | [MiscellaneousView.tsx](file:///home/saad/Arclune/web/src/views/MiscellaneousView.tsx) | Storage status cards, Clear History, Purge IndexedDB, Cache metrics | `useLibrary` (`StorageContext`), `IndexedDbClient` | `bg-arclune-surface/50`, `border-arclune-border` | Focused entirely on browser storage, privacy, and cache management. |
| **Credits & Licenses** (`CreditsView`) | [CreditsView.tsx](file:///home/saad/Arclune/web/src/views/CreditsView.tsx) | Provider cards (Jamendo, Internet Archive, Musopen, Audius, LRCLIB, iTunes, JioSaavn), Open source licenses | Static data | `bg-arclune-surface/40`, `border-arclune-border` | Displays provider transparency and attribution badges. |

---

## 4. Player Architecture Assessment

The playback experience represents the central focus of Arclune V3.

### Existing Android Player Architecture

```
┌────────────────────────────────────────────────────────────────────────┐
│                        ANDROID PLAYBACK ARCHITECTURE                   │
├────────────────────────────────────────────────────────────────────────┤
│  ArclunePlaybackService (AndroidX Media3 ExoPlayer)                    │
│    ▲                                                                   │
│    │ PlaybackController / MainPlayerViewModel (StateFlow 20 Hz)        │
│    ▼                                                                   │
│  ArcluneNavGraph (Collects song & isPlaying only)                      │
│    ├── MiniPlayer (Surface, 42dp ArcluneArtwork, Canvas progress)      │
│    └── NavHost.composable(Screen.Player.route)                         │
│          └── PlayerScreen (2,709 lines)                                │
│                ├── PlayerTopBar                                        │
│                ├── ArtworkPresentation (300dp + AudioHaloBox)          │
│                ├── TrackMetadataSection (Title, Artist, Favorite)      │
│                ├── SeekScrubber (Position Slider)                      │
│                ├── PlaybackControlsRow (Transport buttons)             │
│                ├── PlayerUtilityRow (Visualizer, Lyrics, Queue icons)  │
│                ├── QueueBottomSheet (ModalBottomSheet) [Overlay]       │
│                └── MaximizedLyricsView (Box overlay) [Overlay]         │
└────────────────────────────────────────────────────────────────────────┘
```

1. **Expansion Model**:
   - The persistent `MiniPlayer` is located inside the root `Scaffold`'s `bottomBar`. Tapping or dragging upward triggers `navController.navigate(Screen.Player.route)`.
   - The route transition in [ArcluneNavGraph.kt:276-299](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L276-L299) uses a vertical slide + fade (`slideInVertically(initialOffsetY = { (it * 0.25f).toInt() }) + fadeIn()`).
   - Artwork does NOT transition as a continuous shared element. The 42dp thumbnail disappears as the bottom bar unmounts and a separate 300dp Coil `SubcomposeAsyncImage` loads inside `PlayerScreen.kt`.

2. **Mode Switch Model (Cover / Lyrics / Queue)**:
   - The primary `PlayerScreen` body is strictly the **Cover** mode.
   - **Queue** is handled as a standard modal bottom sheet (`QueueBottomSheet` at [PlayerScreen.kt:1910](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1910)). When opened, it overlays the player controls with a dimmed scrim.
   - **Lyrics** is handled as an overlay (`MaximizedLyricsView` at [PlayerScreen.kt:2276](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2276)).
   - Prioritized `BackHandler` ([PlayerScreen.kt:329-335](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L329-L335)) dismisses maximized lyrics first, then queue sheet second, then navigates back to the originating screen.
   - **Gap vs. North Star**: Modes do not feel like a unified 3-panel horizontal viewport. A user cannot swipe horizontally between Cover, synchronized Lyrics, and the Queue.

### Existing Web Player Architecture

1. **Desktop/Tablet Model**:
   - A persistent 84px bar (`BottomPlayerBar.tsx`) sits fixed at the bottom.
   - Clicking Queue or Lyrics icons opens `RightPanel.tsx` (a 360px-400px right-docked drawer).
   - Clicking artwork or title opens `FullscreenPlayerModal.tsx`.

2. **Mobile Model (<768px)**:
   - `MiniPlayer.tsx` floats 60px above the bottom edge.
   - Tapping it opens `FullscreenPlayerModal.tsx` via `animate-slide-up`.
   - In `FullscreenPlayerModal.tsx`, the three modes (`viewMode === 'artwork'`, `'lyrics'`, `'queue'`) switch conditionally using header tab buttons ([FullscreenPlayerModal.tsx:216-242](file:///home/saad/Arclune/web/src/components/player/FullscreenPlayerModal.tsx#L216-L242)).
   - Switching modes replaces DOM elements with `animate-fade-in` rather than continuous swipe gestures.

3. **Lyrics Synchronization**:
   - Both platforms consume LRCLIB data (`useLyrics` on Web, `LyricsUiState` on Android).
   - Active line scrolling uses programmatic scroll locking with manual user override detection. Android uses `rememberLazyListState().animateScrollToItem()`; Web uses `element.scrollIntoView({ behavior: 'smooth', block: 'center' })`.

---

## 5. Theme and Design-Token Consumption Assessment

### Android Compose State
- In UI.1A, `ArcluneShadowTokens` and `ArcluneComponentTokens` were added to `Theme.kt`.
- `ArcluneTheme.colors` provides semantic properties (`accent`, `cardSurface`, `textPrimary`, `textSecondary`, `border`, `glow`, etc.).
- **Hotspot Findings**:
  - `HomeScreen.kt`, `DiscoverScreen.kt`, and `LibraryScreen.kt` consume `ArcluneTheme.colors` for text and borders, but delegate card rendering to `CrimsonComponents.kt` (`CrimsonCard`, `CrimsonButton`), bypassing generic primitives.
  - Frutiger Aero values are hardcoded in `AeroComponents.kt` and `SettingsScreen.kt:146-207` instead of resolving dynamically through `ArcluneColorScheme` or semantic token classes.
  - 10 genre badge colors are hardcoded inline in `DiscoverScreen.kt:528-537`.

### Web CSS / Tailwind State
- In UI.1A / UI.1A.1, `tokens.css` established 14 base RGB channels (`--color-*-rgb`), semantic RGB aliases, and resolved CSS custom properties.
- `tailwind.config.js` consumes `rgb(var(--color-*-rgb) / <alpha-value>)` for utility classes (`bg-arclune-crimson`, `text-arclune-text-primary`, `border-arclune-border-strong`).
- `theme.ts` maps `ARCLUNE_THEME.semantic` to CSS variables.
- **Hotspot Findings**:
  - `FullscreenPlayerModal.tsx:181-183` uses hardcoded `bg-[#121113]` and inline `background: radial-gradient(circle at 50% 12%, rgba(74, 11, 23, 0.55) 0%, #121113 78%)`.
  - `AudioVisualizer.tsx:106-109` hardcodes canvas gradient stops (`#22060B`, `#6B0E1E`, `#C2183A`, `#FF758F`).
  - `Artwork.tsx:16-21` and `PlaylistArtwork.tsx:63` hardcode 6 gradient stop arrays with hex literals.

---

## 6. Motion and Interaction Assessment

### Android Motion System
1. **Central Reduced-Motion Policy**:
   - [ReducedMotionPolicy.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt) governs navigation and modal animations.
   - When `isReducedMotion == true`, duration snaps to `0ms` (`tween(0)`).
   - Normal mode uses locked 500ms crossfade between Home, Discover, and Library; 300ms enter / 200ms exit for Player.
2. **Gesture Mechanics**:
   - `crimsonPress` modifier implements tactile spring compression (`scale = 0.96f` or `0.90f` on play/pause).
   - Mini-player upward drag ([MiniPlayer.kt:76-82](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L76-L82)): `detectVerticalDragGestures` with a -15px threshold.
   - Player swipe-down dismissal ([PlayerScreen.kt:346-370](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L346-L370)): uses a 100dp threshold with spring-back animation (`motion.springPress`).
   - Primary horizontal swipe ([PrimarySwipeContainer.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PrimarySwipeNavigation.kt)): operates strictly between Home ↔ Discover ↔ Library ↔ Activity.

### Web Motion System
1. **CSS Keyframes**:
   - `animate-fade-in` (200ms), `animate-slide-up` (300ms cubic-bezier), `animate-pulse-glow` in `web/src/index.css`.
   - `motion-reduce:animate-none` is respected on modals and visualizer containers.
2. **Gesture Limitations**:
   - Web currently has no touch drag or swipe recognition for mini-player expansion or carousel swiping; all interactions rely on click / tap events.

---

## 7. Responsive-Layout Assessment

### Android
- Uses `ArcluneTheme.adaptiveLayout` across screens:
  - Phone: `horizontalPadding = 16.dp`, `artworkWidthFraction = 0.85f`, `contentMaxWidth = Dp.Unspecified`.
  - Tablet / Foldable: `horizontalPadding = 24.dp`, `artworkWidthFraction = 0.50f`, `contentMaxWidth = 840.dp`.
- Keyboard Insets: [ArcluneNavGraph.kt:90-91](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L90-L91) hides the floating navigation bar when `WindowInsets.isImeVisible` is true, avoiding viewport obstruction.

### Web
- Responsive Breakpoints:
  - Mobile (<768px): Sidebar hidden, `MobileBottomNav` visible, `MiniPlayer` floating at `bottom-[60px]`, Header compact.
  - Tablet (768px - 1023px): Sidebar collapsed, `BottomPlayerBar` visible (`h-[84px]`), `RightPanel` off-canvas.
  - Desktop (>=1024px): Full Sidebar, `RightPanel` dockable (`w-[360px] xl:w-[400px]`), Stage padded with `px-8 py-6 pb-28`.
- Stage Grid Scaling: Cards automatically adapt (`grid-cols-2 sm:grid-cols-3 lg:grid-cols-4`).

---

## 8. Android/Web Parity Analysis

| Dimension | Android Implementation | Web Implementation | Parity Status / Recommendation |
|:---|:---|:---|:---|
| **Primary Theme** | Classic Crimson (`#C2183A`) on pure graphite surfaces | Classic Crimson (`#C2183A`) on pure graphite surfaces | **Aligned**: Visual palettes match across tokens. |
| **Primary Navigation** | 4-destination floating pill: Home, Discover, Library, Activity | Left Sidebar: Home, Discover, Search, Library, Liked, Playlists, Settings, Credits | **Platform Appropriate**: Keep floating pill on mobile; keep sidebar on desktop web. |
| **Search Position** | Top-bar action on Home & Library; integrated into Discover | Primary top-level sidebar item & dedicated full view | **Platform Appropriate**: Search is easily accessible on both platforms. |
| **Activity Insights** | Dedicated destination with listening stats, foreground times, and podium rankings | Not implemented (no Activity view) | **Gap**: Android exclusive feature. Web currently lacks listening insights view. |
| **Library Structure** | 4 tabs (Downloads, Albums, Artists, Songs) with expandable accordions | 2 tabs (Playlists, Liked Songs) | **Gap**: Web lacks Albums and Artists exploration entirely. |
| **Artist & Album Screens** | No dedicated full screens (accordion rows in Library only) | No dedicated full screens | **Shared Architecture Gap**: Both platforms require dedicated Artist and Album views in future phases. |
| **Player Modes** | Cover main view; Queue in bottom sheet; Lyrics in overlay | Cover in modal; Queue & Lyrics in modal or RightPanel | **Shared Architecture Gap**: Neither platform implements the unified 3-mode connected player. |
| **MiniPlayer Expansion** | Route navigation (`Screen.Player.route`) with vertical slide | Modal popup (`FullscreenPlayerModal`) | **Shared Architecture Gap**: Neither platform supports continuous shared-element artwork continuity. |

---

## 9. Existing Screenshot Inventory & Missing Evidence

All existing baseline screenshots located in `docs/v3/evidence/screenshots/` were forensically inspected and verified:

```bash
docs/v3/evidence/screenshots/
├── android_discover_baseline.png        (1920x1080 RGBA, 374 KB) - Discover screen & genre chips
├── android_home_baseline.png            (1920x1080 RGBA, 860 KB) - Home editorial sections & carousels
├── android_library_baseline.png         (1920x1080 RGBA, 524 KB) - Library tabs & songs list
├── android_playback_baseline.png        (1920x1080 RGBA, 433 KB) - Active playback bar in navigation
├── android_player_baseline.png          (1920x1080 RGBA, 562 KB) - Fullscreen player in cover mode
├── android_search_baseline.png          (1920x1080 RGBA, 362 KB) - Search landing & query input
├── android_search_results_baseline.png  (1920x1080 RGBA, 177 KB) - Search results list
├── android_settings_baseline.png        (1920x1080 RGBA, 301 KB) - Settings grouped cards
├── web_discover_baseline.png            (1366x768 RGBA, 44 KB)  - Web discover & trending tracks
├── web_home_baseline.png                (1366x768 RGBA, 158 KB) - Web home showcase & recent tracks
├── web_library_baseline.png             (1366x768 RGBA, 85 KB)  - Web playlists & liked songs
├── web_search_baseline.png              (1366x768 RGBA, 81 KB)  - Web multi-provider search results
└── web_settings_baseline.png            (1366x768 RGBA, 181 KB) - Web storage & privacy settings
```

### Missing Baseline Evidence (Required Before Redesign Slices)

1. **Android Baseline Gaps**:
   - `android_activity_baseline.png` (ActivityScreen podiums and statistics).
   - `android_player_queue_baseline.png` (PlayerScreen Queue bottom sheet open).
   - `android_player_lyrics_baseline.png` (PlayerScreen Maximized lyrics view).
   - `android_playlist_detail_baseline.png` (PlaylistDetailScreen header & track list).
   - `android_phone_portrait_baseline.png` (All existing Android screenshots were captured in 1920x1080 landscape).

2. **Web Baseline Gaps**:
   - `web_fullscreen_player_artwork_baseline.png` (Modal artwork mode).
   - `web_fullscreen_player_lyrics_baseline.png` (Modal synced lyrics mode).
   - `web_fullscreen_player_queue_baseline.png` (Modal queue reordering mode).
   - `web_right_panel_lyrics_baseline.png` (RightPanel lyrics tab docked).
   - `web_playlist_detail_baseline.png` (PlaylistDetailView).
   - `web_mobile_viewport_baseline.png` (Mobile layout <768px showing MiniPlayer).

---

## 10. Hardcoded Styling Hotspots

The following table documents verified hardcoded styling instances with exact file and line references:

| Platform | File Path & Line Reference | Offending Implementation | Required Token Migration |
|:---|:---|:---|:---|
| **Android** | [DiscoverScreen.kt:528-537](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/discover/DiscoverScreen.kt#L528-L537) | Hardcoded `Color(0xFF6B3A44)`, `Color(0xFF2C3E50)`, etc. for 10 genres | Move to semantic genre category palette in theme tokens. |
| **Android** | [PlayerScreen.kt:2216](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2216) | `"⚠ UNSYNCHRONIZED" to Color(0xFFE5A93C)` | Use semantic warning token `ArcluneTheme.colors.warning`. |
| **Android** | [LyricsComponent.kt:362-374](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L362-L374) | `.background(Color(0xFFE5A93C).copy(alpha = 0.15f))` | Use semantic warning token `ArcluneTheme.colors.warning`. |
| **Android** | [PlayerScreen.kt:1745, 1789](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1745) | `tint = if (isFavorite) Color.White else null`, `Color.White` | Use `ArcluneTheme.colors.textPrimary` or `contentPrimary`. |
| **Android** | [ActivityScreen.kt:301](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/activity/ActivityScreen.kt#L301) | `color = if (isSelected) Color.White else ArcluneTheme.colors.textMuted` | Use `ArcluneTheme.colors.textPrimary`. |
| **Android** | [CrimsonPodium.kt:404, 415](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/activity/CrimsonPodium.kt#L404) | `if (isFirstPlace) Color.White else ArcluneTheme.colors.textPrimary` | Use semantic token for podium highlights. |
| **Android** | [PlaylistDetailScreen.kt:627](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/playlists/PlaylistDetailScreen.kt#L627) | `val contentColor = Color.White` | Use `ArcluneTheme.colors.textPrimary`. |
| **Android** | [SettingsScreen.kt:146-207](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/settings/SettingsScreen.kt#L146-L207) | Hardcoded `if (ArcluneTheme.isAero())` card with `AeroAqua`, `AeroDeepSky`, `Color.White` | Remove test user card or bind to semantic user profile component. |
| **Web** | [FullscreenPlayerModal.tsx:181-183](file:///home/saad/Arclune/web/src/components/player/FullscreenPlayerModal.tsx#L181-L183) | `bg-[#121113]` and inline `background: radial-gradient(...)` | Replace with CSS variable `var(--color-surface-base)` and backdrop token. |
| **Web** | [AudioVisualizer.tsx:106-109](file:///home/saad/Arclune/web/src/components/player/AudioVisualizer.tsx#L106-L109) | `grad.addColorStop(0, '#22060B'); ... '#FF758F'` | Read visualizer gradient stops from CSS custom properties. |
| **Web** | [Artwork.tsx:16-21](file:///home/saad/Arclune/web/src/components/common/Artwork.tsx#L16-L21) | 6 fallback gradient strings with hex values (`from-[#3A0A12] ...`) | Define semantic artwork fallback tokens in CSS. |
| **Web** | [PlaylistArtwork.tsx:63](file:///home/saad/Arclune/web/src/components/common/PlaylistArtwork.tsx#L63) | `from-[#3D0A14] via-[#221016] to-[#121113]` | Replace with semantic surface gradient tokens. |

---

## 11. Reusable Components & Verified Unused Components

### Reusable Components (To Preserve & Standardize)

- **Android**:
  - `SongItemRow.kt`: Core track row used across Library, Search, Home, Favorites, and Playlist Detail. Handles play state, download indicators, favorites, and context menus.
  - `ArcluneArtwork.kt`: Coil image wrapper with variant styling (Standard, Carousel, Hero).
  - `MiniPlayer.kt`: Transport controls, progress line, and click handlers.
  - `ArclunePrimitives.kt`: Theme-aware primitive implementations (`ArcluneCard`, `ArcluneButton`, `ArcluneIconButton`, `ArcluneEmptyState`).
  - `PrimarySwipeContainer.kt`: Horizontal swipe input detector.
- **Web**:
  - `TrackRow.tsx`: High-performance track row used across Home, Discover, Search, and Playlist Detail.
  - `TrackCard.tsx`: Grid card for playlists and discover shelves.
  - `SectionShelf.tsx`: Responsive section container with header and action links.
  - `Slider.tsx`: Accessible seek scrubber and volume slider.
  - `Artwork.tsx`: Artwork wrapper with automatic image caching and fallbacks.

### Verified Dead / Unused Components (Candidates for Safe Retirement)

1. **Android**:
   - `CrimsonBottomBar` ([CrimsonComponents.kt:822](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/CrimsonComponents.kt#L822)): Never invoked anywhere. `ArcluneNavGraph.kt:34` has an unused import; the graph renders `CrimsonFloatingNavBar` instead.
   - `CrimsonRailHeader` ([CrimsonComponents.kt:604](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/CrimsonComponents.kt#L604)): 0 usages across the entire codebase.
   - `ThemeVariantRow` ([SettingsScreen.kt:348](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/settings/SettingsScreen.kt#L348)): Private function with 0 callers in `SettingsScreen.kt` or elsewhere.
   - `AeroQueueCard` ([PlayerScreen.kt:1836](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1836)): Private composable with 0 callers in `PlayerScreen.kt`.
   - `AeroSearchBar`, `AeroNavigationBar`, `AeroBubble`, `AeroDialog` ([AeroComponents.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/AeroComponents.kt)): Experimental components with 0 callers across screens.
2. **Web**:
   - `VisualizerPlaceholder.tsx` ([web/src/components/player/VisualizerPlaceholder.tsx](file:///home/saad/Arclune/web/src/components/player/VisualizerPlaceholder.tsx)): 0 usages in the entire TypeScript codebase.

---

## 12. Architectural Risks & Behavior-Preservation Requirements

1. **ExoPlayer & Service Isolation**:
   - `ArclunePlaybackService` owns the `ExoPlayer` instance. Under no circumstances should any UI redesign instantiate ExoPlayer or bypass `PlaybackController` / `MainPlayerViewModel`.
2. **20 Hz Position Tick Recomposition Budget**:
   - On Android, `PlayerScreen.kt` and `ArcluneNavGraph.kt` isolate position updates using lambdas (`currentPositionMsProvider = { ... }`) and canvas draw phases (`MiniPlayerProgressBar`) to avoid re-evaluating the Compose tree at 20 Hz. Any player refactor must strictly preserve this isolation to prevent UI jank on devices like the Galaxy M21.
3. **Queue Mutability & Synchronization**:
   - Queue reordering (`onMoveQueueItem`), item removal (`onRemoveQueueItem`), and index selection must maintain exact parity with `QueueManager` on Web and `ArclunePlaybackService` on Android.
4. **Lyrics Synchronization & User Override**:
   - When lyrics are scrolling automatically, manual user dragging/scrolling must pause automatic tracking to prevent jitter, resuming only after an idle timeout or explicit tap.
5. **BackHandler Stack Integrity**:
   - On Android, the player BackHandler must continue to prioritize closing open overlays (Maximized Lyrics -> Queue Sheet -> Player -> App Exit) without jumping directly to the home screen.

---

## 13. Proposed Staged UI Migration Roadmap

To prevent high-risk, unmanageable rewrites, the redesign must be executed in staged, independently verifiable slices:

```
┌────────────────────────────────────────────────────────────────────────┐
│                      STAGED UI MIGRATION ROADMAP                       │
├───────────────┬────────────────────────────┬───────────────────────────┤
│ Slice ID      │ Scope                      │ Target Platform           │
├───────────────┼────────────────────────────┼───────────────────────────┤
│ Slice UI.2    │ Primitives & Shell Decouple│ Android & Web             │
│ Slice UI.3A   │ Player: 3-Mode Architecture│ Android Compose           │
│ Slice UI.3B   │ Player: 3-Mode Architecture│ Web React                 │
│ Slice UI.4A   │ Home & Discover Redesign   │ Android Compose           │
│ Slice UI.4B   │ Home & Discover Redesign   │ Web React                 │
│ Slice UI.5A   │ Library & Detail Redesign  │ Android Compose           │
│ Slice UI.5B   │ Library & Detail Redesign  │ Web React                 │
│ Slice UI.6    │ Motion, Gesture & QA Signoff│ Cross-Platform           │
└───────────────┴────────────────────────────┴───────────────────────────┘
```

### Detailed Slice Specifications

#### Slice UI.2: Primitives Unification & Shell Decoupling
- **Goal**: Transition screens from hardcoded `Crimson*` components to theme-aware `Arclune*` primitives backed by semantic design tokens.
- **Affected Files**:
  - Android: `ArclunePrimitives.kt`, `CrimsonComponents.kt`, `HomeScreen.kt`, `DiscoverScreen.kt`, `LibraryScreen.kt`, `SearchScreen.kt`, `SettingsScreen.kt`.
  - Web: `web/src/components/common/Button.tsx`, `Badge.tsx`, `Slider.tsx`, `tokens.css`.
- **Preservation Requirements**: Visual appearance in Classic Crimson must remain 100% pixel-identical to baseline screenshots.
- **Verification**: `./gradlew testDebugUnitTest`, `npm test --prefix web`, screenshot comparisons.

#### Slice UI.3A: Android Player Redesign (Highest Priority)
- **Goal**: Re-architect `PlayerScreen.kt` and `MiniPlayer.kt` into a cohesive experience uniting **Cover**, **Lyrics**, and **Queue** with fluid mini-player expansion and continuous artwork continuity.
- **Affected Files**: `PlayerScreen.kt`, `MiniPlayer.kt`, `LyricsComponent.kt`, `ArcluneNavGraph.kt`.
- **Preservation Requirements**: 20 Hz recomposition isolation, BackHandler priority stack, AudioHalo / Visualizer canvas performance, seek and transport fidelity.
- **Verification**: Real-device touch and swipe test, Robolectric tests, frame-rate profiling.

#### Slice UI.3B: Web Player Redesign
- **Goal**: Re-architect `FullscreenPlayerModal.tsx` and `BottomPlayerBar.tsx` to support the fluid 3-mode connected player layout on desktop and mobile viewports.
- **Affected Files**: `FullscreenPlayerModal.tsx`, `BottomPlayerBar.tsx`, `RightPanel.tsx`, `MiniPlayer.tsx`.
- **Preservation Requirements**: MediaSession API integration, keyboard shortcuts, volume control, lyrics auto-scroll.
- **Verification**: `npm test --prefix web`, `npm run build --prefix web`.

#### Slice UI.4A & UI.4B: Home & Discover Redesign
- **Goal**: Editorial layout upgrades for Home and Discover, replacing repetitive card lists with dynamic artwork-led shelves and genre soundscapes.
- **Affected Files**: `HomeScreen.kt`, `DiscoverScreen.kt`, `HomeView.tsx`, `DiscoverView.tsx`.
- **Preservation Requirements**: Recommendation engine integration, offline device scanning, provider trending feeds.

#### Slice UI.5A & UI.5B: Library & Collection Redesign
- **Goal**: Elevate Library, Playlists, and Favorites. Introduce first-class structural foundations for future Artist and Album screens.
- **Affected Files**: `LibraryScreen.kt`, `PlaylistDetailScreen.kt`, `LibraryView.tsx`, `PlaylistDetailView.tsx`.
- **Preservation Requirements**: Room database queries, IndexedDB sync, playlist creation and track reordering.

#### Slice UI.6: Motion Physics, Gesture Refinement & Final Signoff
- **Goal**: Tune spring physics, tactile compressions, reduced-motion paths, and capture full before/after regression evidence.
- **Affected Files**: `ReducedMotionPolicy.kt`, animation tokens, CSS keyframes.

---

## 14. Recommended First Implementation Slice & Justification

### Recommendation: Slice UI.2 (Primitives Unification & Shell Decoupling) FIRST, followed immediately by Slice UI.3A (Android Player Redesign)

### Technical Justification
While the **Player** is the undisputed highest design priority, performing a major rewrite of `PlayerScreen.kt` (2,709 lines) while screens remain heavily coupled to hard-prefixed `CrimsonComponents.kt` will result in compounding architectural debt:
1. `PlayerScreen.kt` currently depends directly on `CrimsonIconButton`, `CrimsonSeekBar`, and `CrimsonGroupCard`. If the player is rewritten before the primitives are unified, the new player will either perpetuate the old `Crimson*` coupling or create its own ad-hoc token bindings.
2. Unifying `ArclunePrimitives.kt` first (Slice UI.2) provides a clean, battle-tested set of building blocks (`ArcluneCard`, `ArcluneIconButton`, `ArcluneSlider`) that the new 3-mode Player can immediately consume.
3. Slice UI.2 is safe, non-visual, and easily verifiable against existing baseline screenshots. It cleans up verified dead code (`CrimsonBottomBar`, `CrimsonRailHeader`, `VisualizerPlaceholder.tsx`) without risking playback stability.
4. Immediately following Slice UI.2, Slice UI.3A can execute the full player overhaul cleanly.

---

## 15. Explicit Unknowns & Unresolved Design Decisions

1. **Shared-Element Artwork Transition Architecture**:
   - On Android Compose, does the project approve using Compose 1.7+ `SharedTransitionLayout` / `sharedElement` across `ArcluneNavGraph`, or should the player expansion be built as an in-place sheet/modal inside the root Scaffold?
2. **Dedicated Artist & Album Screens**:
   - Are dedicated full-page routes for Artists and Albums authorized for V3, or will they remain expandable accordions inside Library for the initial release?
3. **Web Mobile Touch Gesture Support**:
   - Should Web introduce a touch gesture library (e.g., `@use-gesture/react` or native touch event handlers) for swipeable carousel navigation on mobile web, or rely on tab controls?
4. **Activity Destination on Web**:
   - Should a web listening activity and insights view be created to match Android's `ActivityScreen`, or will it remain an Android-only capability?
5. **Frutiger Aero and Editorial Modern Asset Timelines**:
   - When will the visual assets and authoritative specs for Frutiger Aero (gradients/reflections) and Editorial Modern (typography/monochrome) be scheduled, and should all legacy exploratory Aero code in `AeroComponents.kt` be archived during Slice UI.2?

---
*Report compiled and saved to `docs/v3/audits/UI_1B_SCREEN_ARCHITECTURE_MIGRATION_AUDIT.md`. Execution stopped awaiting explicit user review and approval.*
