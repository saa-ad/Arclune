# ARCLUNE V3 — UI.3A: ANDROID PLAYER REDESIGN PRE-IMPLEMENTATION AUDIT

> **Authoritative Pre-Implementation Architecture, Component Coupling & Invariant Audit**  
> **Repository Baseline**: Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Target Version**: V3.0.0 Android Player Architecture  
> **Date**: November 2026  
> **Status**: COMPLETED INVESTIGATION AUDIT (Strictly Read-Only — Zero Code Modifications)

---

## 1. Executive Summary

This audit performs an exhaustive, strictly read-only forensic inspection of the existing Android Player implementation and playback subsystem within Arclune. The objective is to evaluate the current architecture against the **V3 Player Redesign Direction**, identify all structural bottlenecks and styling coupling, protect critical playback invariants, and establish a rigorous, phased implementation roadmap for UI.3B+.

### Design Direction & Core Mandates
The V3 Android Player redesign requires a unified, fluid playback experience built around three connected modes:
- **Cover Mode:** Artwork-led presentation with dynamic scale, spring physics, track metadata, and real-time visualizer canvas.
- **Lyrics Mode:** Full-viewport, unboxed synchronized lyrics with active-line emphasis, word-level progressive karaoke glow, manual scroll suspension, and "Sync to Song" recovery.
- **Queue Mode:** Integrated upcoming tracks list with natural queue inspection, reordering, and track removal.

These three modes must function as **one cohesive player** rather than isolated dialogs, modal sheets, or disjoint overlays. Key interaction principles mandate:
1. Persistent mini-player that expands naturally into the full player.
2. Shared-element album artwork continuity between mini-player and full player.
3. Fluid, continuous transitions between Cover, Lyrics, and Queue.
4. Coordinated gesture handling without vertical or horizontal conflicts.
5. Natural spring motion, resistance, and contextual feedback with strict reduced-motion accessibility.
6. Thematic polymorphism across **Legacy Crimson**, **Frutiger Aero**, and **Editorial Modern** without duplicating playback logic.

### Key High-Level Findings

1. **Player Architecture Fragmentation & Broken 3-Mode Paradigm**:
   - The current `PlayerScreen.kt` (2,709 lines) is a monolithic, over-stacked file. Rather than presenting three peer modes, Cover is an overloaded column containing artwork, metadata, visualizer, a tiny 124dp embedded lyrics box (`LyricsPanel`), transport controls, scrubber, utility row, and an "UP NEXT" card (`CrimsonQueueCard`).
   - **Lyrics** is split between this cramped 124dp inline sub-box and a disconnected full-screen overlay (`MaximizedLyricsView`), which slides over the entire screen and duplicates transport controls by hosting another `MiniPlayer` at the bottom.
   - **Queue** is not a screen mode at all; it is a `ModalBottomSheet` (`QueueBottomSheet`) triggered over the player with a 65% dark scrim.
   - In total, the user is presented with stacked overlays on top of modals rather than a cohesive 3-mode container.

2. **Mini-Player Discontinuity & Missing Shared-Element Transitions**:
   - The mini-player (`MiniPlayer.kt`) is embedded in `Scaffold.bottomBar` within [ArcluneNavGraph.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L146). Expanding into the full player executes a standard `NavHost` route transition (`Screen.Player.route`) with a vertical slide and fade.
   - When the route activates, `showMiniPlayer` evaluates to `false` ([ArcluneNavGraph.kt:136](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L136)), instantly unmounting the mini-player while `PlayerScreen` mounts a completely independent 1024px `ArcluneArtwork` instance. There is zero shared-element transition (`Modifier.sharedElement` or `SharedTransitionScope`).

3. **Styling Coupling & Triad Duplication**:
   - While non-player screens were structurally decoupled in UI.2C via `ArclunePrimitives.kt`, `PlayerScreen.kt` remains heavily coupled to legacy styling:
     - Hardcoded `CrimsonQueueCard` ([PlayerScreen.kt:554](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L554)) in portrait mode.
     - Hardcoded `crimsonPress` modifiers ([PlayerScreen.kt:1642](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1642), [MiniPlayer.kt:162](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L162)).
     - Direct `if (isAero) AeroIconButton else CrimsonIconButton` branches in `PlayerTopBar` ([PlayerScreen.kt:751](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L751)) and `PlayerUtilityRow` ([PlayerScreen.kt:1739](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1739)).
     - Direct `if (isAero) AeroSeekBar else CrimsonSeekBar` branching in `SeekScrubber` ([PlayerScreen.kt:1439](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1439)) and un-tokenized `CrimsonSeekBar` in `LyricSyncPanel` ([PlayerScreen.kt:1105](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1105)).
     - Dead code: `AeroQueueCard` ([PlayerScreen.kt:1837](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1837)) is declared as private and never invoked.

4. **Dead / Legacy Code in `PlayerScreen.kt`**:
   - Lines 2420 to 2709 (nearly 300 lines) contain `LyricsScrollView` and `LyricLineItem`. These composables were superseded by `LyricsComponent.kt` (introduced in P4-007) and are never invoked anywhere in the codebase.

5. **Critical Invariants Fully Intact**:
   - `ArclunePlaybackService` is confirmed as the sole owner of ExoPlayer and MediaSession.
   - `QueueManager` and `MediaController` are kept synchronized through `PlaybackControllerImpl`.
   - The 20Hz (50ms) position ticker is properly isolated via lambda providers (`currentPositionMsProvider`), preventing recomposition storms across stable player children.
   - BackHandler priorities correctly enforce: Maximized Lyrics -> Queue Sheet -> Full Player -> Navigation Back.
   - Lyrics auto-scroll suspension during manual drag is verified in `LyricsComponent.kt`.

---

## 2. Files Inspected

The following files were inspected directly on disk via line-by-line read and diff inspection:

### Android Player UI Layer
1. [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt) (2,709 lines) — Root player screen, layout branches (portrait/landscape), sub-components, overlays.
2. [MainPlayerViewModel.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/MainPlayerViewModel.kt) (636 lines) — Player UI state holder, playback controller bridge, lyrics/visualizer/favorite lifecycle.
3. [LyricsComponent.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt) (839 lines) — Unified lyrics rendering engine, progressive karaoke, scroll synchronization.
4. [LyricsUiState.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsUiState.kt) (28 lines) — Sealed class representing UI lyrics resolution states.
5. [MiniPlayer.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt) (224 lines) — Authoritative mini-player surface, upward drag gesture, bottom progress canvas.
6. [ArcluneArtwork.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/ArcluneArtwork.kt) (259 lines) — Coil image loading wrapper, artwork shapes, fallback rendering.
7. [ArclunePrimitives.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/ArclunePrimitives.kt) (1,154 lines) — Shared semantic design tokens and decoupled UI primitives (`ArcluneCard`, `ArcluneButton`, `ArcluneIconButton`, `ArcluneSeekBar`).
8. [ArcluneNavGraph.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt) (392 lines) — App shell, scaffold structure, bottom bar container, route transitions.

### Playback & Core Architecture Layer
9. [ArclunePlaybackService.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt) (372 lines) — MediaSessionService, ExoPlayer instance lifecycle, AudioSink, wake locks.
10. [PlaybackController.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/PlaybackController.kt) (26 lines) — Interface governing transport controls and queue mutations.
11. [PlaybackControllerImpl.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt) (958 lines) — MediaController connection, 20Hz ticker, queue restoration, error handling.
12. [QueueManager.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/queue/QueueManager.kt) (160 lines) — In-memory queue state, shuffle management, synchronization primitives.
13. [ShuffleCycleManager.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/queue/ShuffleCycleManager.kt) (220 lines) — Pure queue shuffling and deterministic repeat/cycle math.
14. [SongMediaItemMapper.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/mapper/SongMediaItemMapper.kt) (75 lines) — Mapping domain `Song` to Media3 `MediaItem`.
15. [PlaybackStateMapper.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/mapper/PlaybackStateMapper.kt) (60 lines) — Mapping Media3 Player state to domain `PlaybackState`.

### Lyrics Domain & Data Layer
16. [LyricsSynchronizer.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/domain/lyrics/LyricsSynchronizer.kt) (156 lines) — Domain binary search algorithms for active line and word sync.
17. [LyricsRepositoryImpl.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/repository/LyricsRepositoryImpl.kt) (1,250 lines) — Multi-provider waterfall, Room cache, offset storage.
18. [LyricsEntity.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/db/LyricsEntity.kt) (52 lines) — Room schema and deterministic cache key resolver.

### Theme & Design System Layer
19. [Theme.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Theme.kt) (265 lines) — Theme entry point, CompositionLocals, semantic token accessors.
20. [Type.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt) (791 lines) — Token models (`ArcluneSeekBarTokens`, `ArcluneComponentTokens`, `ArcluneShadowTokens`).
21. [Color.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Color.kt) (150 lines) — Color palettes for Crimson, Aero, and Midnight.

### Test Suites Inspected
22. `PlayerUiLogicTest.kt` (183 lines)
23. `LyricsComponentTest.kt` (350 lines)
24. `LyricsRedesignAndSynchronizationTest.kt` (333 lines)
25. `MainPlayerViewModelTest.kt` (413 lines)
26. `QueueManagerTest.kt` (169 lines)
27. `ShuffleCycleManagerTest.kt` (165 lines)
28. `LyricsSynchronizerTest.kt` (140 lines)

---

## 3. Current Android Player Architecture

```mermaid
flowchart TD
    subgraph UI ["UI Layer (app/src/main/java/com/arclune/ui/)"]
        NavHost["ArcluneNavGraph (Scaffold)"]
        MiniPlayer["MiniPlayer (BottomBar)"]
        PlayerScreen["PlayerScreen (2709 lines)"]
        PlayerContent["PlayerContent"]
        CoverView["ArtworkPresentation + Metadata + Visualizer"]
        InlineLyrics["LyricsPanel (124dp sub-box)"]
        MaxLyrics["MaximizedLyricsView (Overlay)"]
        QueueSheet["QueueBottomSheet (ModalBottomSheet)"]
    end

    subgraph VM ["ViewModel & Controller Layer"]
        MainVM["MainPlayerViewModel"]
        LyricsSync["LyricsSynchronizer (Domain)"]
        PlaybackCtrl["PlaybackControllerImpl"]
        QueueMgr["QueueManager (Singleton)"]
    end

    subgraph Service ["Service & Engine Layer"]
        ServiceHost["ArclunePlaybackService (MediaSessionService)"]
        MediaSess["MediaSession"]
        Exo["ExoPlayer (Sole Engine)"]
    end

    NavHost -->|onClick / dragUp| PlayerScreen
    NavHost -->|Hosts in bottomBar| MiniPlayer
    PlayerScreen --> PlayerContent
    PlayerContent --> CoverView
    PlayerContent --> InlineLyrics
    PlayerContent -.->|AnimatedVisibility| MaxLyrics
    PlayerContent -.->|showQueueSheet| QueueSheet
    
    PlayerScreen -->|Collects State| MainVM
    MiniPlayer -->|Direct Transport Call| PlaybackCtrl
    MainVM -->|Commands| PlaybackCtrl
    MainVM -->|Sync Math| LyricsSync
    
    PlaybackCtrl -->|Syncs Queue State| QueueMgr
    PlaybackCtrl -->|Controls via MediaController| MediaSess
    MediaSess --> ServiceHost
    ServiceHost -->|Owns & Drives| Exo
```

### Component Breakdown of `PlayerScreen.kt`

| Composable Function | Lines | Responsibilities | Current Limitations / Architectural Flaws |
|:---|:---|:---|:---|
| `PlayerScreen` | 172–271 | Root route destination. Collects `PlaybackController.playbackState` flows with `distinctUntilChanged`. | Passes 35+ parameters down to `PlayerContent`. Monolithic signature. |
| `PlayerContent` | 274–720 | Main container. Handles swipe-down dismissal, back handling, and branches between portrait and landscape. | Stacks artwork, metadata, visualizer, inline lyrics, controls, and queue card into a single non-scrolling column. |
| `PlayerTopBar` | 727–850 | Top navigation bar with collapse button, title, queue position indicator, and song options menu. | Direct branching on `if (isAero)` with `AeroIconButton` vs `CrimsonIconButton`. Hardcoded sizes. |
| `LyricSyncPanel` | 1066–1145 | Dropdown menu slider for fine-tuning lyrics offset (-5000ms to +5000ms). | Directly calls untokenized `CrimsonSeekBar`. |
| `AtmosphericBackground` | 1150–1206 | Canvas-rendered radial ambient background from artwork palette. | Performs canvas draw passes directly behind player. Functional and GPU-safe (replaces old 70dp blur). |
| `ArtworkPresentation` | 1208–1316 | Hero album artwork with horizontal swipe gestures (next/prev track) and scale animations. | Recreates Coil `SubcomposeAsyncImage` instance. No shared-element anchoring. |
| `TrackMetadataSection` | 1321–1403 | Track title, artist, album, and format pill. | Fixed bounds, basic text. |
| `SeekScrubber` | 1405–1494 | Isolated 20Hz progress slider and timestamp labels. | Branches `if (isAero) AeroSeekBar else CrimsonSeekBar` instead of using `ArcluneSeekBar`. |
| `PlaybackControlsRow` | 1495–1715 | Hero transport controls (Shuffle, Previous, Play/Pause, Next, Repeat). | Branches `if (isAero)` with `AeroIconButton` vs hardcoded `crimsonPress` and accent colors. |
| `PlayerUtilityRow` | 1720–1831 | Utility buttons (Favorite, Lyrics toggle, Queue button, Visualizer settings). | Branches `if (isAero)` vs hardcoded buttons. |
| `AeroQueueCard` | 1836–1904 | Frutiger Aero styled queue preview card. | **Dead code**. Defined as `private` and never called anywhere in the file. |
| `QueueBottomSheet` | 1910–2027 | Modal bottom sheet displaying upcoming tracks. | Implemented via `ModalBottomSheet` with a dark scrim instead of being an integrated player mode. |
| `QueueTrackRow` | 2029–2180 | Individual queue item row with up/down buttons and remove action. | Uses discrete up/down chevrons; lacks natural drag-and-drop reordering. |
| `LyricsPanel` | 2182–2268 | Embedded 124dp inline lyrics viewport. | Severely cramped (124dp). Tapping it opens `MaximizedLyricsView`. Scroll state is disconnected from full lyrics. |
| `MaximizedLyricsView` | 2276–2398 | Fullscreen lyrics overlay with embedded MiniPlayer. | Covers the entire player with a separate overlay view; duplicates bottom mini-player. |
| `LyricsScrollView` | 2419–2589 | Scrollable lyrics list with centered active line. | **Dead code**. Unused legacy implementation superseded by `LyricsComponent.kt`. |
| `LyricLineItem` | 2591–2708 | Single lyric line item with distance fading. | **Dead code**. Only referenced by `LyricsScrollView`. |

---

## 4. Mini-Player and Artwork Transition Analysis

### Current Expansion Mechanics
- **Hosting Location:** In [ArcluneNavGraph.kt:146-173](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L146-L173), `MiniPlayer` is hosted inside the root `Scaffold.bottomBar` alongside `CrimsonFloatingNavBar`.
- **Expansion Triggers:**
  1. *Click:* Tapping anywhere on `MiniPlayer` triggers `onClick = { navController.navigate(Screen.Player.route) }`.
  2. *Drag:* `MiniPlayer.kt:76-83` attaches a vertical drag detector:
     ```kotlin
     // MiniPlayer.kt:76-83
     .pointerInput(Unit) {
         detectVerticalDragGestures { _, dragAmount ->
             if (dragAmount < -15f) {
                 onClick()
             }
         }
     }
     ```
- **Navigation Transition:** In [ArcluneNavGraph.kt:276-299](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L276-L299), navigating to `Screen.Player.route` executes:
  - `enterTransition`: `slideInVertically(initialOffsetY = { (it * 0.25f).toInt() }) + fadeIn` (300ms)
  - `exitTransition`: `slideOutVertically(targetOffsetY = { (it * 0.25f).toInt() }) + fadeOut` (200ms)

### Artwork Instance Lifecycle & Shared-Element Analysis
- **Independent Instances:** Artwork instances between `MiniPlayer` and `PlayerScreen` are completely decoupled and independently loaded:
  - In `MiniPlayer.kt:99-105`:
    ```kotlin
    ArcluneArtwork(
        artworkUri = artworkUri,
        contentDescription = null,
        modifier = Modifier.size(42.dp),
        shape = RoundedCornerShape(8.dp),
        variant = ArtworkVariant.STANDARD
    )
    ```
  - In `PlayerScreen.kt:1305-1313`:
    ```kotlin
    ArcluneArtwork(
        artworkUri = song.artworkUri,
        contentDescription = "${song.title} artwork",
        shape = RoundedCornerShape(20.dp),
        iconSize = 72.dp,
        targetSize = 1024,
        modifier = Modifier.fillMaxSize()
    )
    ```
- **Visual Discontinuity:**
  - In `ArcluneNavGraph.kt:136`, `showMiniPlayer` is defined as:
    ```kotlin
    val showMiniPlayer = currentSong != null && currentRoute != Screen.Player.route
    ```
  - The instant the navigation controller transitions to `Screen.Player.route`, `showMiniPlayer` flips to `false`. Compose immediately disposes `MiniPlayer` from the bottom bar.
  - Concurrently, `PlayerScreen` enters via a 25% vertical slide and fade.
  - The 42dp mini-player artwork abruptly vanishes, and a new 1024px artwork image fades in at the top of `PlayerScreen`.
  - There is **no shared-element transition** (`SharedTransitionLayout`, `Modifier.sharedElement`, or `Modifier.sharedBounds`). While Coil’s memory cache prevents a redundant image fetch, Compose destroys the old rendering node and builds a new one from scratch.

---

## 5. Cover / Lyrics / Queue Implementation Analysis

### Current Representation
Currently, the three modes do not exist as peers. Instead, they are structured as an overloaded screen with an overlay and a modal sheet:

```
[ Default PlayerScreen (Cover Mode) ]
  ├── TopBar
  ├── Artwork (84% width)
  ├── Track Metadata
  ├── Visualizer Canvas (44dp)
  ├── LyricsPanel (124dp embedded box) ────► [Maximizes to MaximizedLyricsView Overlay]
  ├── PlaybackControlsRow                     (occludes entire screen; hosts MiniPlayer)
  ├── SeekScrubber
  ├── PlayerUtilityRow
  └── CrimsonQueueCard ──────────────────────► [Opens QueueBottomSheet Modal]
                                               (ModalBottomSheet with 65% dark scrim)
```

### Analysis of Limitations

1. **Cover Mode Overcrowding:**
   - In portrait mode, `PlayerContent` forces Artwork, Metadata, Visualizer, Lyrics, Controls, Scrubber, Utilities, and Queue Card into a fixed, non-scrolling column (`weight(1f)` at [PlayerScreen.kt:440](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L440)).
   - On smaller viewports or screens with high display scaling, this leads to vertical clipping or requires crushing artwork size.

2. **Lyrics Mode Fragmentation:**
   - The user has two separate lyrics experiences:
     - A 124dp inline preview in Cover Mode ([PlayerScreen.kt:520](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L520)), which is too small to follow a song comfortably.
     - A full-screen overlay (`MaximizedLyricsView`, [PlayerScreen.kt:2277](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2277)) displayed via `AnimatedVisibility`.
   - In `MaximizedLyricsView`, the album artwork and main controls are completely hidden. To provide transport controls, it embeds a duplicate `MiniPlayer` at the bottom ([PlayerScreen.kt:2382](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2382)), introducing a second mini-player inside the full player.
   - The scroll position between the inline `LyricsPanel` and `MaximizedLyricsView` is not preserved because each instantiates its own `LazyListState`.

3. **Queue Mode Isolation:**
   - Queue is implemented as a `ModalBottomSheet` (`QueueBottomSheet`, [PlayerScreen.kt:1911](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1911)).
   - It covers 60-70% of the screen with a dark scrim, obscuring the artwork and player controls.
   - Reordering is limited to tapping up/down chevron icon buttons (`onMoveUp`, `onMoveDown` at [PlayerScreen.kt:2018-2019](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2018-L2019)). There is no fluid drag-and-drop reordering.

---

## 6. Gesture and Motion Audit

### Inventory of Existing Gestures

| Gesture Target | File & Lines | Implementation Mechanism | Threshold / Behavior | Conflict Potential |
|:---|:---|:---|:---|:---|
| **MiniPlayer Expand** | [MiniPlayer.kt:76-83](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L76-L83) | `detectVerticalDragGestures` | Drag amount `< -15f` triggers `onClick()`. | Can conflict with system navigation bar gestures or bottom-bar scrolling if placed too close to screen edge. |
| **Full Player Dismiss** | [PlayerScreen.kt:346-370](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L346-L370) | `detectVerticalDragGestures` on root `Box` | Downward drag accumulates in `dragAnim`. Dismisses when `dragAnim > 100.dp`. Returns via spring on release. | **High conflict** with vertical scrolling inside `LyricsPanel`. Swiping inside the lyrics panel can trigger player dismissal if touch falls slightly outside. |
| **Artwork Track Skip** | [PlayerScreen.kt:1272-1290](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1272-L1290) | `detectHorizontalDragGestures` on artwork | `swipeThresholdPx = 72.dp`. Left swipe -> `onSwipeNext()`, right swipe -> `onSwipePrevious()`. | **High conflict** if Cover Mode is placed in a horizontal pager across Cover/Lyrics/Queue. |
| **Seek Scrubber Scrub** | [PlayerScreen.kt:1445, 1460](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1445) | Custom horizontal pointer input in `AeroSeekBar` / `CrimsonSeekBar` | Drag fraction tracked locally; seeks on release. | Isolated to scrubber height. Low conflict. |
| **Lyrics Manual Scroll** | [LyricsComponent.kt:435](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L435) | `LazyListState.interactionSource.collectIsDraggedAsState()` | When dragged, sets `isAutoScrollSuspended = true`. | Well-isolated in full screen; conflicts with root dismiss drag in inline panel. |
| **Queue Sheet Drag** | [PlayerScreen.kt:1921](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1921) | `ModalBottomSheet` default drag handle | Standard bottom sheet drag to dismiss. | Internal to sheet. |

### Motion Tokens & Physics
- **Artwork Spring:** Uses `ArcluneTheme.motion.springArtwork` ([PlayerScreen.kt:1220](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1220)), defined as `spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)` ([Type.kt:290](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L290)).
- **Press Spring:** Uses `ArcluneTheme.motion.springPress`, defined as `spring(dampingRatio = 0.70f, stiffness = Spring.StiffnessMediumLow)` ([Type.kt:289](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L289)).
- **Reduced Motion Handling:**
  - `ArcluneTheme.isReducedMotion` correctly forces spring animations to snap (`snapTo(0f)` or `tween(0)`) at [PlayerScreen.kt:353, 1227](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L353).
  - Navigation transitions use `ReducedMotionPolicy.playerSlideEnterSpec(reducedMotion)` ([ArcluneNavGraph.kt:278](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L278)), snapping duration to 0ms when enabled.

---

## 7. Playback and Queue Invariants

These architectural invariants are strictly confirmed and must remain intact during redesign:

### Invariant 1: ArclunePlaybackService Sole Ownership of ExoPlayer
- **Evidence:** [ArclunePlaybackService.kt:45, 193-214](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt#L45). `ExoPlayer` is instantiated solely inside `ArclunePlaybackService.onCreate()`.
- Neither `MainPlayerViewModel` nor any UI composable holds an `ExoPlayer` or `Player` reference.
- All UI interactions flow through `PlaybackControllerImpl`, which communicates with `MediaSession` via `MediaController`.

### Invariant 2: QueueManager & PlaybackService Synchronization
- **Evidence:** [PlaybackControllerImpl.kt:890-936](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt#L890-L936).
- Every queue mutation (`playQueueIndex`, `removeQueueItem`, `moveQueueItem`, `clearQueue`) performs atomic dual-synchronization:
  ```kotlin
  // PlaybackControllerImpl.kt:926-931
  val controller = currentController()
  if (controller != null && fromIndex in 0 until controller.mediaItemCount && toIndex in 0 until controller.mediaItemCount) {
      controller.moveMediaItem(fromIndex, toIndex)
  }
  queueManager.move(fromIndex, toIndex)
  preloadManager.schedulePreload(queueManager.queue, queueManager.currentIndex)
  ```
- `QueueManager` uses `synchronized(lock)` around `ShuffleCycleManager` and publishes updates to `queueFlow`.

### Invariant 3: 20Hz Recomposition Isolation Strategy
- **Evidence:** [PlaybackControllerImpl.kt:437](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt#L437), [PlayerScreen.kt:180-205, 228](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L180-L205).
- `PlaybackControllerImpl` runs a coroutine ticker emitting playback progress every 50ms (20Hz).
- To prevent this 20Hz flow from causing 20 recompositions/second across the entire screen:
  1. `PlayerScreen` filters `playbackFlow` with `distinctUntilChanged` for stable properties (`song`, `isPlaying`, `shuffleState`, `repeatMode`, `durationMs`).
  2. The high-frequency position is passed strictly as a lambda provider: `currentPositionMsProvider = { playbackFlow.value.currentPositionMs }`.
  3. `PlayerScreen` and `PlayerContent` **do not recompose** on position ticks. Only `SeekScrubber` (via internal `delay(50L)` loop) and `MiniPlayerProgressBar` (via `Canvas` draw phase) consume the lambda.

### Invariant 4: Persistence and Service Recovery Lifecycle
- **Evidence:** [PlaybackControllerImpl.kt:377-405](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt#L377-L405).
- If the service process is killed or recreated while the UI process survives, `shouldRestorePlaybackQueue` detects `queueManager.size > 0 && mediaItemCount == 0`.
- It restores all MediaItems into ExoPlayer at the exact saved position and leaves playback paused until the user explicitly presses play.
- Task removal policy ([TaskRemovalPlaybackPolicy.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/service/TaskRemovalPlaybackPolicy.kt)) preserves queue and position on swipe-away from Android Recents.

### Invariant 5: BackHandler Priority Sequence
- **Evidence:** [PlayerScreen.kt:329-335](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L329-L335).
- BackHandler priority order:
  1. **Maximized Lyrics:** Closes full lyrics overlay back to Full Player (`lyricsMaximized = false`).
  2. **Queue Sheet:** Closes queue sheet back to Full Player (`showQueueSheet = false`).
  3. **Full Player:** Navigates back from full player to root screen (`onNavigateBack()`).
  4. **Navigation Back:** Root app back stack navigation.

---

## 8. Lyrics Synchronization Audit

### Lifecycle & Loading Flow
1. **Track Change Trigger:** In [MainPlayerViewModel.kt:367-412](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/MainPlayerViewModel.kt#L367-L412), when `songId != lastSongId`:
   - Stale lyrics are cleared immediately (`lyricsRepository.clearLyrics()`).
   - `_lyricsUiState` emits `LyricsUiState.Loading`.
   - In-flight jobs are cancelled via structured concurrency (`lyricsLoadJob?.cancel()`).
   - Saved offset is queried from Room via deterministic key `LyricsEntity.getDeterministicId(trackId, title, artist)`.
   - Multi-provider network resolution begins via `lyricsRepository.resolveLyrics(...)`.
2. **State Emission:**
   - Synced lyrics emit `LyricsState.Synced(lines, offsetMs)`.
   - Plain lyrics emit `LyricsState.Plain(text)` with no artificial timestamps.
   - Failures emit `LyricsState.NotFound` or `LyricsState.Unavailable`, gracefully falling back without disrupting audio playback.

### Binary Search Synchronization
- **Algorithm:** In [LyricsComponent.kt:824-838](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L824-L838) and [LyricsSynchronizer.kt:24-44](file:///home/saad/Arclune/app/src/main/java/com/arclune/domain/lyrics/LyricsSynchronizer.kt#L24-L44):
  - Binary search finds the latest line where `timestampMs <= effectivePositionMs` in $O(\log N)$ time.
  - Inter-line gaps: When playback position exceeds a line's `endTimestampMs` but hasn't reached the next line, `LyricsSynchronizer.resolveSyncState` keeps the active line highlighted while marking `isInstrumentalGap = true`. The line is never abruptly dropped to `-1`.

### Progressive Karaoke & Syllable Animation
- **Word-Level Glow:** In [LyricsComponent.kt:418-423, 725-776](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L418-L423):
  - A local coroutine loop updates `rawPositionMs` every 40ms to drive smooth progressive karaoke word illumination.
  - Active singing word is styled with `SpanStyle(color = accent, fontWeight = FontWeight.Black, shadow = activeWordGlow)` with a 14f blur radius.
  - Completed words render in solid accent bold; upcoming words render in semi-muted text.

### Manual Scroll Suspension & Recovery
- **Suspension Trigger:** In [LyricsComponent.kt:435-442](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L435-L442):
  ```kotlin
  val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
  var isAutoScrollSuspended by remember { mutableStateOf(false) }

  LaunchedEffect(isUserDragging) {
      if (isUserDragging) {
          isAutoScrollSuspended = true
      }
  }
  ```
- **Auto-Scroll Bypass:** When `isAutoScrollSuspended == true`, the auto-scroll `LaunchedEffect(activeIndex)` immediately returns ([LyricsComponent.kt:453](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L453)), allowing free manual reading without viewport snapping.
- **Recovery Affordance:** A floating "Sync to Song" pill button animates into view ([LyricsComponent.kt:506-548](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L506-L548)). Tapping it resets `isAutoScrollSuspended = false` and smoothly animates the list back to `activeIndex`.
- **Track Change Reset:** When the track changes (`LaunchedEffect(lines)`), suspension is automatically cleared.

---

## 9. Theme Integration Assessment

### Direct Coupling Hotspots in Player UI

```
Current Player Styling Coupling:
  ├── PlayerScreen.kt:554  ──► Unconditionally calls CrimsonQueueCard
  ├── PlayerScreen.kt:1455 ──► Calls CrimsonSeekBar directly
  ├── PlayerScreen.kt:1642 ──► Uses crimsonPress modifier directly
  ├── PlayerScreen.kt:760  ──► Calls CrimsonIconButton
  ├── PlayerScreen.kt:1105 ──► Direct CrimsonSeekBar in LyricSyncPanel
  ├── PlayerScreen.kt:1740 ──► Hardcoded `if (isAero)` branching for controls
  └── MiniPlayer.kt:162    ──► Uses crimsonPress modifier directly
```

### Triad Analysis: Legacy Crimson vs Frutiger Aero vs Editorial Modern
1. **Legacy Crimson (Default):**
   - Dark-first aesthetic (#121113 / #18171A).
   - Deep Crimson accent (`#C2183A` / `#E63956`).
   - Tactile spring compression on press (`crimsonPress`).
   - Currently hardcoded into the full player.
2. **Frutiger Aero:**
   - Skeuomorphic, glossy, translucent styling with aqua/sky blue gradients (`#39D6D0`, `#168DCC`).
   - Currently handled via ad-hoc `if (isAero)` branching blocks scattered throughout `PlayerScreen.kt` (lines 742, 1413, 1508, 1731, 2315).
   - `AeroQueueCard` was implemented at line 1837 but left uncalled and dead.
3. **Editorial Modern (Sketch / Clean Typography):**
   - High-contrast, tactile paper textures and ink outlines.
   - Handled via isolated checks (`val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH` at line 1244, 788, 812).
   - Only partially implemented in the player (e.g. `SketchPlayerHeroFrame` framing artwork and `SketchPencilUnderline`).

### Thematic Decoupling Roadmap
To support all three themes cleanly without duplicating player code:
- **Zero UI Branching:** Eliminate all `if (isAero)` and `if (isSketch)` checks from `PlayerScreen.kt`.
- **Semantic Primitives:** Migrate transport buttons, seek bars, cards, and icons to semantic primitives in `ArclunePrimitives.kt`:
  - `ArcluneSeekBar` consumes `ArcluneTheme.seekBar` tokens (which already support Crimson, Aero, and Sketch).
  - `ArcluneIconButton` consumes `ArcluneTheme.colors` and enforces 48dp touch bounds.
  - `ArcluneCard` provides background, border, and elevation based on active theme tokens.
- **Theme CompositionLocals:** The Player UI must read strictly from `ArcluneTheme.colors`, `ArcluneTheme.motion`, `ArcluneTheme.shapes`, and `ArcluneTheme.componentTokens`.

---

## 10. Accessibility and Reduced-Motion Assessment

### Touch Target Bounds Audit (48dp Minimum)
- **Top Bar Buttons:** `PlayerTopBar` collapse chevron ([PlayerScreen.kt:764](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L764)) and options button ([PlayerScreen.kt:808](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L808)) use `size = 36.dp` for `CrimsonIconButton`. While `ArcluneIconButton` enforces 48dp minimum touch bounds, custom size overrides must ensure the interactive surface is never under 48dp x 48dp.
- **Transport Controls:**
  - Previous / Next buttons use `.size(48.dp)` ([PlayerScreen.kt:1616, 1680](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1616)). Guaranteed 48dp.
  - Hero Play/Pause button uses `.size(64.dp)` ([PlayerScreen.kt:1641](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1641)). Exceeds 48dp.
  - Shuffle / Repeat buttons use `.sizeIn(minWidth = 48.dp, minHeight = 48.dp)` ([PlayerScreen.kt:1596, 1700](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1596)). Guaranteed 48dp.
- **Mini-Player Controls:** All buttons in `MiniPlayer.kt` use `.sizeIn(minWidth = 48.dp, minHeight = 48.dp)`. Guaranteed 48dp.
- **Queue Row Actions:** Up/down reorder buttons in `QueueTrackRow` use 24dp icons without explicit 48dp minimum bounds, presenting a touch target risk on smaller devices.

### Accessibility Semantics & Screen Readers
- **Strengths:**
  - Play/Pause has explicit `contentDescription = if (isPlaying) "Pause" else "Play"` with `Role.Button`.
  - Repeat mode has descriptive announcements ("Repeat off", "Repeat all", "Repeat one").
  - Shuffle has descriptive state announcements ("Shuffle enabled", "Shuffle disabled").
  - Scrubber provides descriptive text: `"Playback position, 1:23 of 3:45"`.
- **Gaps:**
  - Lyrics lines in `LyricsComponent.kt` are clickable to seek, but lack explicit accessibility action labels (e.g. `onClickLabel = "Seek to this lyric line"`).
  - Mode transitions (between Cover, Lyrics, and Queue) lack accessibility announcements for talkback users.

### Reduced-Motion Compliance
- **Strengths:**
  - `ArcluneTheme.isReducedMotion` snaps spring physics to `snapTo(0f)` or `tween(0)`.
  - Navigation route transitions bypass slide animations and snap instantly.
- **Gaps:**
  - Downward swipe-to-dismiss gesture continues to apply alpha fading even when reduced motion is requested.
  - Maximized lyrics fade-in transition should snap to `EnterTransition.None` when reduced motion is enabled.

---

## 11. Existing Test Coverage and Gaps

### Protected Behaviors & Existing Tests

| Test Suite File | Tested Behaviors & Contracts |
|:---|:---|
| [PlayerUiLogicTest.kt](file:///home/saad/Arclune/app/src/test/java/com/arclune/ui/player/PlayerUiLogicTest.kt) | Scrubber position clamping, scrubber drag resolution (drag position takes precedence over ticker), repeat mode accessibility strings, shuffle descriptions, horizontal swipe threshold math (72dp). |
| [LyricsComponentTest.kt](file:///home/saad/Arclune/app/src/test/java/com/arclune/ui/player/LyricsComponentTest.kt) | Binary search active line calculation (`findActiveLineIndex`), empty list handling, pre-timestamp handling, exact timestamp matching, inter-line position resolution, post-final timestamp persistence. |
| [LyricsRedesignAndSynchronizationTest.kt](file:///home/saad/Arclune/app/src/test/java/com/arclune/ui/player/LyricsRedesignAndSynchronizationTest.kt) | Active line persistence across instrumental gaps, progressive karaoke active word tracking, micro-gap handling, syllable timing accuracy. |
| [MainPlayerViewModelTest.kt](file:///home/saad/Arclune/app/src/test/java/com/arclune/ui/player/MainPlayerViewModelTest.kt) | Narrow playback observation, lyrics reload on song change, favorite toggling, queue position string formatting ("TRACK 2 OF 10"), listening history debounce. |
| [QueueManagerTest.kt](file:///home/saad/Arclune/app/src/test/java/com/arclune/playback/queue/QueueManagerTest.kt) | Queue initialization, next/prev track resolution under RepeatMode.OFF/ALL/ONE, track removal (`removeAt`), track reordering (`move`), `queueFlow` emission integrity. |
| [ShuffleCycleManagerTest.kt](file:///home/saad/Arclune/app/src/test/java/com/arclune/playback/queue/ShuffleCycleManagerTest.kt) | Deterministic shuffle cycle permutations, original list preservation on unshuffle, history stack navigation. |

### Critical Test Gaps
1. **No Compose UI / Layout Tests:** Zero automated UI tests verify `PlayerScreen`, `MiniPlayer`, or `QueueBottomSheet` layout geometry, touch bounds, or state rendering.
2. **BackHandler Priority Tests:** No unit or integration test asserts the 4-tier BackHandler priority sequence in Compose.
3. **Gesture Disambiguation Tests:** No test verifies that vertical dragging inside lyrics does not trigger outer player dismissal.
4. **Theme Polymorphism Tests:** No test asserts that `PlayerScreen` renders correctly across Crimson, Aero, and Editorial Modern without throwing missing-token errors.

---

## 12. Recommended Implementation Architecture

### Unified 3-Mode Player Container Architecture
Rather than stacking dialogs and modal bottom sheets over an overloaded column, the player should be restructured as a single, connected container hosting three peer modes:

```
[ Unified Player Container (PlayerScreen) ]
  ├── Persistent Fixed Header (Collapse chevron, Title, Queue position, Options)
  ├── 3-Mode Connected Viewport (Cover / Lyrics / Queue)
  │     ├── Mode 1: Cover Presentation (Artwork hero + Track Metadata + Visualizer)
  │     ├── Mode 2: Lyrics Presentation (Full viewport unboxed synchronized lyrics)
  │     └── Mode 3: Queue Presentation (Interactive upcoming tracks list with drag handles)
  └── Persistent Fixed Footer (Transport controls + Scrubber + Mode switcher pill)
```

```mermaid
stateDiagram-v2
    [*] --> MiniPlayer: Song playing in background
    MiniPlayer --> CoverMode: Fluid Expansion (Shared Artwork)
    
    state FullPlayerContainer {
        CoverMode --> LyricsMode: Swipe Left / Tap Lyrics Tab
        LyricsMode --> CoverMode: Swipe Right / Tap Cover Tab
        CoverMode --> QueueMode: Swipe Right / Tap Queue Tab
        QueueMode --> CoverMode: Swipe Left / Tap Cover Tab
        LyricsMode --> QueueMode: Tap Queue Tab
        QueueMode --> LyricsMode: Tap Lyrics Tab
    }
    
    CoverMode --> MiniPlayer: Swipe Down / Collapse Button
    LyricsMode --> CoverMode: Android Back (Priority 1)
    QueueMode --> CoverMode: Android Back (Priority 2)
```

### Key Architectural Improvements
1. **Fluid Expansion & Artwork Continuity:**
   - Instead of abruptly destroying `MiniPlayer` and navigating to a separate route, implement an expanding player sheet or `SharedTransitionScope` shared-element transition between mini-player artwork and full-player artwork.
2. **Persistent Controls & Context:**
   - Transport controls (Play/Pause, Skip, Prev) and seek scrubber remain visible and interactive across all three modes (or subtly compact in Lyrics/Queue mode), removing the need for a redundant mini-player inside lyrics.
3. **Natural Queue Drag-and-Drop:**
   - Replace up/down chevron buttons in `QueueTrackRow` with standard Compose drag-and-drop reorder handles that interact directly with `QueueManager.move(fromIndex, toIndex)`.
4. **Clean File Decomposition:**
   - Break `PlayerScreen.kt` (2,709 lines) into modular, single-responsibility files:
     - `PlayerContainer.kt` (Shell, mode orchestration, persistent header/footer)
     - `PlayerCoverMode.kt` (Artwork, metadata, visualizer)
     - `PlayerLyricsMode.kt` (Full-height lyrics integration)
     - `PlayerQueueMode.kt` (Reorderable queue list)
     - `PlayerTransport.kt` (Controls, scrubber, utility row)
   - Delete dead code (`LyricsScrollView`, `LyricLineItem`, `AeroQueueCard`).

---

## 13. Proposed Implementation Slices with Clear Boundaries

To execute the redesign safely without destabilizing playback, the work is partitioned into six sequential slices:

### Slice 1: Mini-Player & Expansion Foundation
- **Scope:** Refactor `MiniPlayer.kt` to consume semantic design tokens (`ArcluneTheme`).
- Implement smooth expansion mechanics from `Scaffold.bottomBar` into `PlayerScreen`.
- Establish shared artwork geometry and bounding animation.
- **Boundary:** Do not change queue or lyrics logic.

### Slice 2: Semantic Token & Theme Decoupling
- **Scope:** Remove all direct usages of `CrimsonQueueCard`, `crimsonPress`, `CrimsonIconButton`, and `CrimsonSeekBar` from the player codebase.
- Migrate `SeekScrubber` and `LyricSyncPanel` to `ArcluneSeekBar`.
- Replace hardcoded `if (isAero)` branches with theme polymorphism via `ArcluneTheme`.
- Delete dead code: `AeroQueueCard` (L1837) and `LyricsScrollView`/`LyricLineItem` (L2420-2709).
- **Boundary:** Retain existing screen layouts; focus purely on token decoupling and dead code elimination.

### Slice 3: Connected 3-Mode Player Container
- **Scope:** Create `PlayerContainer` hosting Cover, Lyrics, and Queue as peer modes.
- Implement fluid horizontal mode switching (Pager or animated transition) between Cover, Lyrics, and Queue.
- Maintain persistent top bar and bottom transport controls across all modes.
- **Boundary:** Do not alter playback service or queue manager.

### Slice 4: Queue Mode & Drag-and-Drop Reordering
- **Scope:** Transform Queue from a modal bottom sheet into a dedicated, full-featured player mode (`PlayerQueueMode`).
- Implement smooth drag-and-drop reordering with tactile feedback.
- Bind reordering directly to `PlaybackController.moveQueueItem`, preserving `QueueManager` and `MediaController` synchronization.
- **Boundary:** Ensure 48dp minimum touch bounds for all queue item controls.

### Slice 5: Lyrics Mode Polish & Progressive Karaoke
- **Scope:** Promote `LyricsComponent` into the primary viewport for `PlayerLyricsMode`.
- Polish word-level progressive karaoke glowing animations and active-line typography.
- Ensure manual scroll suspension and floating "Sync to Song" pill integrate seamlessly into the 3-mode container.
- Preserve BackHandler priority: Back in Lyrics Mode returns to Cover Mode.
- **Boundary:** Do not alter `LyricsSynchronizer` domain logic or Room caching.

### Slice 6: Gestures, Motion Physics & Accessibility Verification
- **Scope:** Disambiguate all gesture listeners:
  - Separate horizontal mode paging from artwork track-skipping.
  - Isolate vertical dismiss gestures to top-level drag handles to prevent competition with lyrics or queue scrolling.
- Rigorous accessibility audit: enforce 48dp touch bounds, talkback labels, and `ArcluneTheme.isReducedMotion` compliance.
- Run complete test suite and APK verification.

---

## 14. Risks and Unresolved Decisions

### Technical & Architectural Risks
1. **20Hz Recomposition Leakage in 3-Mode Pager:**
   - If the horizontal pager or mode container observes raw playback position ticks directly, all three modes (Cover, Lyrics, Queue) will recompose at 20Hz.
   - *Mitigation:* Strict adherence to the lambda provider pattern (`currentPositionMsProvider = { ... }`). Only `SeekScrubber`, `MiniPlayerProgressBar`, and `LyricsComponent` internal ticker may read position values.
2. **Gesture Collision (Horizontal Pager vs Artwork Swipe):**
   - In Cover Mode, horizontal dragging on the artwork currently skips tracks (`ArtworkPresentation:1272`). If a horizontal pager is used to switch between Cover, Lyrics, and Queue, horizontal swipes on the artwork will collide with page navigation.
   - *Mitigation:* Artwork track skip should either be scoped strictly to the artwork card with a directional lock, or replaced with dedicated transport swipes/taps, while page switching uses a persistent mode navigation pill.
3. **Navigation Compose Shared-Element Stability:**
   - Jetpack Compose Navigation shared elements (`SharedTransitionLayout`) in older Compose BOMs can introduce layout flickers or z-index clipping during rapid back navigation.
   - *Mitigation:* Verify Compose BOM version capabilities before binding shared transitions; fall back to an expanding overlay sheet if shared-element navigation artifacts occur.

### Unresolved Product & Design Decisions
1. **Transport Visibility in Lyrics and Queue Modes:**
   - *Decision needed:* Should hero transport controls (64dp Play/Pause) remain full-sized at the bottom of Lyrics and Queue modes, or should they collapse into a compact mini-transport bar to maximize vertical reading area for lyrics and queue?
2. **Gesture Navigation Priority:**
   - *Decision needed:* When viewing Lyrics Mode, should swiping down dismiss the entire player to the home screen, or should it return the user to Cover Mode? (BackHandler returns to Cover Mode; gesture dismissal should match).

---

## 15. Exact Acceptance Criteria for Implementation

Every implementation slice in UI.3B+ must satisfy these testable criteria:

- [ ] **AC-1 (Service Invariant):** `ArclunePlaybackService` remains the sole owner of ExoPlayer. No UI component or ViewModel instantiates or retains an ExoPlayer instance.
- [ ] **AC-2 (Queue Synchronization):** Reordering or removing tracks in Queue Mode immediately updates both `MediaController` and `QueueManager`, keeping playback and upcoming track order perfectly aligned.
- [ ] **AC-3 (Recomposition Isolation):** The 20Hz (50ms) playback ticker does not cause recomposition of `PlayerScreen`, `PlayerContainer`, or non-scrubber mode contents.
- [ ] **AC-4 (3-Mode Peering):** Cover, Lyrics, and Queue function as connected peer modes in a single container. `ModalBottomSheet` and duplicate mini-players inside overlays are completely eliminated.
- [ ] **AC-5 (BackHandler Sequence):** Android Back button strictly obeys:
  1. Lyrics Mode -> returns to Cover Mode.
  2. Queue Mode -> returns to Cover Mode.
  3. Cover Mode -> collapses/dismisses player to previous app screen.
- [ ] **AC-6 (Lyrics Suspension):** Manually dragging lyrics suspends auto-scroll and displays "Sync to Song". Tapping "Sync to Song" restores centered auto-scroll. Track change clears suspension.
- [ ] **AC-7 (Theme Polymorphism):** Zero occurrences of `if (isAero)`, `CrimsonQueueCard`, or hardcoded theme branching in Player UI. Player renders identically to spec under Crimson, Aero, and Editorial Modern.
- [ ] **AC-8 (Touch Targets & Accessibility):** 100% of interactive elements guarantee a minimum 48dp x 48dp touch target bound. All transport and queue controls provide talkback descriptions.
- [ ] **AC-9 (Reduced Motion):** When `ArcluneTheme.isReducedMotion` is active, all spring animations, shared-element morphs, and auto-scroll animations snap instantly without animation duration.
- [ ] **AC-10 (Clean Verification):** `./gradlew testDebugUnitTest` and `./gradlew assembleDebug` pass with 0 errors.

---

## 16. Audit Conclusion & Next Steps

This pre-implementation audit confirms that the existing Android player codebase contains strong core foundations (robust service ownership, 20Hz recomposition isolation, domain lyrics synchronization) encased within a monolithic, styling-coupled UI structure (`PlayerScreen.kt`). 

The path forward for **UI.3B** requires structural decomposition, token decoupling, and unifying Cover, Lyrics, and Queue into a cohesive 3-mode container.

**STOP. Awaiting explicit user review and approval of this audit before proceeding to implementation.**
