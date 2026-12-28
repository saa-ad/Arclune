# ARCLUNE V3 — UI.3A.3: Connected Player Modes — Forensic Audit Report

**Author:** Antigravity (Google DeepMind)  
**Date:** 2026-11-19 (Revised)  
**Status:** Complete — Pending Review & Approval  
**Mode:** READ-ONLY AUDIT  

---

## 1. Executive Summary

This forensic audit evaluates the Android full-player architecture in **ARCLUNE** to establish the safest, most cohesive path to delivering three connected player modes:

1. **Cover** — Artwork-focused playback experience with real-time audio visualizer, format pills, and primary track metadata.
2. **Lyrics** — Synchronized, full-height lyrics experience with karaoke syllable highlighting, auto-follow, and manual offset adjustment.
3. **Queue** — First-class playback queue and upcoming track management with reordering, track removal, active track indicator, and instant track switching.

### 1.1 The Unified Shell Architectural Direction
Cover, Lyrics, and Queue are **three modes of ONE unified full-player experience**, not separate screens or overlays layered on top of each other:
- **One Persistent Player Shell**: Hosts the top bar, center mode viewport, and bottom controls in a single composition tree.
- **One Persistent Top Bar**: Always visible at the top, featuring a back/collapse chevron, dynamic song options menu, and an accessible, theme-styled **Mode Selector** (`COVER` | `LYRICS` | `QUEUE`).
- **One Central Content Viewport**: Fluidly transitions between Cover, Lyrics, and Queue without unmounting the player or resetting playback state.
- **Persistent Bottom Cluster**: The 20 Hz draw-phase isolated `SeekScrubber`, full polymorphic `PlaybackControlsRow` (Shuffle, Previous, Play/Pause with morphing icon, Next, Repeat), and `PlayerUtilityRow` remain permanently pinned across all three modes. Users can scrub, skip, or favorite while reading lyrics or reordering the queue.
- **Uninterrupted Playback**: Audio playback, ExoPlayer ownership, and lyrics domain synchronization continue seamlessly with zero interruption during mode changes.

### 1.2 Retirement of Obsolete Overlays
1. **Retire `QueueBottomSheet`**: The modal bottom sheet (with its 440dp height cap and dark scrim) is redundant. All useful queue functionality (tap-to-play, drag reordering, track removal, clear queue) is migrated into the first-class `PlayerQueueView` occupying the center viewport.
2. **Retire `MaximizedLyricsView` Overlay**: The slide-in modal overlay with its nested `MiniPlayer` footer bar is eliminated. The established `LyricsComponent` is embedded directly into the central viewport in Lyrics mode.

---

## 2. Exact Architecture and State-Flow Explanation

### 2.1 State Ownership and Data Flow Architecture

```mermaid
flowchart TD
    subgraph ServiceLayer["Audio Service Layer (Sole ExoPlayer Owner)"]
        APS["ArclunePlaybackService (ExoPlayer + MediaSession)"]
        QM["QueueManager (ShuffleCycleManager)"]
        APS <--> QM
    end

    subgraph ControllerLayer["Controller & ViewModel Layer"]
        PC["PlaybackController"]
        VM["MainPlayerViewModel"]
        LR["LyricsRepository"]
        
        APS <-->|MediaController Session| PC
        PC -->|playbackState Flow| VM
        QM -->|queueFlow| VM
        LR -->|lyricsState Flow| VM
    end

    subgraph UILayer["Unified Player Shell (PlayerScreen.kt)"]
        direction TB
        PCNT["PlayerContent (Single Unified Host)"]
        
        PTB["Persistent Top Bar\n[Chevron]  [COVER | LYRICS | QUEUE]  [Options]"]
        CCV["Central Content Viewport (AnimatedContent)\nMode 1: Cover  |  Mode 2: Lyrics  |  Mode 3: Queue"]
        PBC["Persistent Bottom Cluster\nSeekScrubber (20Hz Isolated) + Transport Controls + Utility Row"]
        
        PCNT --> PTB
        PCNT --> CCV
        PCNT --> PBC
    end

    VM -->|distinctUntilChanged| PCNT
    VM -->|currentPositionMsProvider 20Hz| PBC
    VM -->|lyricsState| CCV
    VM -->|queue StateFlow| CCV
```

### 2.2 Forensic State Observations

1. **Playback Engine Invariant**:
   - `ArclunePlaybackService` owns the single `ExoPlayer` instance in the application.
   - `MainPlayerViewModel` communicates exclusively through `PlaybackController` (wrapping AndroidX Media3 `MediaController`).
   - The UI never directly touches ExoPlayer. Connecting player modes does not modify this boundary.

2. **20 Hz Recomposition Isolation Invariant**:
   - In [PlayerScreen.kt:180–200](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L180-L200), `playbackController.playbackState` flows are filtered with `distinctUntilChanged()`:
     - `currentSong`, `playerIsPlaying`, `shuffleState`, `repeatMode`, `durationMs` update only on discrete events.
     - The continuous position ticker (updating every 50 ms / 20 Hz) is **never** collected directly into the root composable. It is isolated as a lambda provider:
       ```kotlin
       currentPositionMsProvider = { playbackFlow.value.currentPositionMs }
       ```
     - This provider is consumed only by `SeekScrubber` (which performs draw-phase canvas progress drawing) and the internal 40 ms syllable ticker inside `LyricsSyncedView`.
     - **Preservation Invariant**: Switching between Cover, Lyrics, and Queue must maintain this exact lambda isolation. Mode transitions must never cause the player shell to recompose on 50 ms ticks.

3. **Single Mode State Model**:
   - Replace disconnected booleans (`lyricsMaximized`, `showQueueSheet`) with a single hoisted mode state:
     ```kotlin
     var currentMode by rememberSaveable { mutableStateOf(PlayerMode.COVER) }
     ```

---

## 3. Current Cover, Lyrics, and Queue Implementation

### 3.1 Cover Mode (Current Default Canvas)
- **File**: [PlayerScreen.kt:434–558](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L434-L558)
- **Visual Structure (Portrait)**:
  1. `ArtworkPresentation` (L456–L474): 1:1 aspect ratio square artwork. Width fraction derived from `ArcluneTheme.adaptiveLayout.artworkWidthFraction` (0.88f on phones).
     - Incorporates `detectHorizontalDragGestures` (L1250) for horizontal swipe-to-skip (`onSkipNext` / `onSkipPrevious`).
     - Wrapped in `AudioHaloBox` when `visualizerMode == VisualizerMode.AUDIO_HALO`.
     - Binds `.playerSharedArtwork(...)` (L1280, L1295) using `playerArtworkSharedKey(song.id.value)` for shared-element transition from `MiniPlayer`.
  2. `TrackMetadataSection` (L480–L485, L1308–L1350): Title (18sp SemiBold), Artist (14sp), Album (12sp), Audio Format pill ("PREVIEW", "FLAC", "MP3").
  3. `VisualizerCanvas` (L491–L501): 44dp height strip when visualizer is enabled.
  4. Compact `LyricsPanel` (L504–L516): 124dp embedded panel. Clicking triggers `lyricsMaximized = true`.
  5. `PlaybackControlsRow` (L520–L530): 5-button transport controls with animated play/pause transition.
  6. `SeekScrubber` (L533–L537): Interactive timeline slider with elapsed/remaining times.
  7. `PlayerUtilityRow` (L539–L547): Favorite button, lyrics button, visualizer settings, queue button.
  8. `ArcluneQueueCard` (L549–L558): Polymorphic queue card with "UP NEXT" label, track title, and artist. Clicking triggers `showQueueSheet = true`.

### 3.2 Lyrics Mode (Current Implementation & Migration Target)
- **Current File**: [PlayerScreen.kt:666–697](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L666-L697) & [PlayerScreen.kt:2011–2115](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2011-L2115) (`MaximizedLyricsView`)
- **Current Flaws**:
  - Rendered as an `AnimatedVisibility` overlay sliding over the entire player.
  - Hides transport controls and scrubber.
  - Embeds a nested `MiniPlayer` footer bar at the bottom of the full player.
- **Migration Target**:
  - Eliminate `MaximizedLyricsView` overlay and the nested `MiniPlayer`.
  - Embed the established `LyricsComponent(isMaximized = true)` directly into the central content viewport.
  - Retain all `LyricsComponent` capabilities: binary search active-line tracking, progressive karaoke syllable glow, centered auto-scrolling, drag-to-scroll suspension, "Sync to Song" recovery button, and tap-to-seek (`onLineClick`).
  - Transport controls and scrubber remain permanently visible beneath the lyrics.

### 3.3 Queue Mode (Current Implementation & Retirement Target)
- **Current File**: [PlayerScreen.kt:700–712](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L700-L712) & [PlayerScreen.kt:1644–1760](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1644-L1760) (`QueueBottomSheet`)
- **Current Flaws**:
  - Modal bottom sheet with dark scrim obscuring the player.
  - Constrained to an artificial 440dp height limit.
  - Disconnected from the main player shell.
- **Call-Site Forensics**:
  - `QueueBottomSheet` is `private` to `PlayerScreen.kt`.
  - **Exact call sites in entire repository**: Exactly 1 call site at [PlayerScreen.kt:701](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L701).
  - Triggers:
    - [PlayerScreen.kt:544](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L544): `PlayerUtilityRow(..., onOpenQueue = { showQueueSheet = true })`
    - [PlayerScreen.kt:553](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L553): `ArcluneQueueCard(..., onClick = { showQueueSheet = true })`
    - [PlayerScreen.kt:652](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L652): Landscape `PlayerUtilityRow(..., onOpenQueue = { showQueueSheet = true })`
- **Migration Target**:
  - Retire `QueueBottomSheet` completely.
  - Extract its inner header and `LazyColumn` into `PlayerQueueView` filling the central viewport.
  - Re-point triggers L544, L553, L652 directly to `currentMode = PlayerMode.QUEUE`.
  - Preserve all existing queue features:
    - Current-track indicator (`Icons.Outlined.GraphicEq` + accent row tint).
    - Reorder buttons (Move Up / Move Down with 48dp bounds and tick haptics).
    - Track removal (`Icons.Outlined.Close`).
    - Clear queue button (`onClearQueue`).
    - Tap-to-play row callback (`onPlayQueueIndex`).

---

## 4. Relevant File Paths and Symbol References

| File Path | Symbol / Composable | Line Reference | Architectural Role |
| :--- | :--- | :--- | :--- |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `PlayerScreen` | [L168–L266](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L168-L266) | Top-level Hilt ViewModel entry point; observes flows with `distinctUntilChanged`. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `PlayerContent` | [L270–L715](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L270-L715) | Core player presentation shell containing top bar, artwork, controls, overlays. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `PlayerTopBar` | [L723–L840](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L723-L840) | Top bar hosting back chevron, mode selector, and options menu. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `ArtworkPresentation` | [L1245–L1303](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1245-L1303) | Hero artwork with horizontal swipe gesture and `.playerSharedArtwork` binding. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `SeekScrubber` | [L1419–L1473](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1419-L1473) | 20 Hz isolated seek bar using `ArcluneSeekBar`. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `PlaybackControlsRow` | [L1475–L1575](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1475-L1575) | Unified polymorphic transport row with `AnimatedContent` for play/pause. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `PlayerUtilityRow` | [L1577–L1642](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1577-L1642) | Utility controls (Favorite, Lyrics mode toggle, Visualizer settings, Queue mode toggle). |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `QueueBottomSheet` (To Retire) | [L1644–L1760](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1644-L1760) | Redundant modal bottom sheet to be retired in favor of `PlayerQueueView`. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `QueueTrackRow` | [L1763–L1890](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1763-L1890) | Individual queue row with thumbnail, metadata, move up/down, remove, and play. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `MaximizedLyricsView` (To Retire) | [L2011–L2115](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2011-L2115) | Redundant overlay to be retired in favor of direct `LyricsComponent` viewport embedding. |
| `app/src/main/java/com/arclune/ui/player/LyricsComponent.kt` | `LyricsComponent` | [L116–L195](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L116-L195) | Established, reusable lyrics renderer with binary search sync and karaoke highlights. |
| `app/src/main/java/com/arclune/ui/player/LyricsComponent.kt` | `LyricsSyncedView` | [L403–L525](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt#L403-L525) | Centered auto-scrolling synced lyrics list with manual drag suspension and sync button. |
| `app/src/main/java/com/arclune/playback/queue/QueueManager.kt` | `QueueManager` | [L13–L129](file:///home/saad/Arclune/app/src/main/java/com/arclune/playback/queue/QueueManager.kt#L13-L129) | Thread-safe queue authority with `ShuffleCycleManager`. |
| `app/src/main/java/com/arclune/ui/player/MainPlayerViewModel.kt` | Queue & Lyrics APIs | [L611–L635](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/MainPlayerViewModel.kt#L611-L635) | Flow exposures: `queue`, `playQueueIndex`, `removeQueueItem`, `moveQueueItem`, `clearQueue`. |
| `app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt` | `playerSharedArtwork` | [L66–L88](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt#L66-L88) | Shared-element transition modifier between MiniPlayer and full player artwork. |

---

## 5. Existing Reusable Components and Preserved Functionality

The following existing components will be directly reused without redesigning their internal behavior:

1. **`LyricsComponent`**:
   - Preserves all 7 `LyricsState` handlers, TTML syllable karaoke, LRC line sync, plain text, searching, and network retry states.
   - Preserves centered auto-scrolling, manual drag suspension, and floating "Sync to Song" button.
   - Preserves line-tap seeking (`onLineClick`).
2. **`QueueTrackRow`**:
   - Preserves current track equalizer indicator (`GraphicEq`), track index, 38dp thumbnail, title/artist, move up/down controls, and remove action.
   - Meets 48dp minimum touch bounds.
3. **`ArtworkPresentation`**:
   - Preserves resolution-aware Coil caching (`targetSize = 1024`), shared-element artwork transition foundation, and `AudioHaloBox` visualizer integration.
4. **`PlaybackControlsRow` & `SeekScrubber`**:
   - Preserves 20 Hz draw-phase isolation, `AnimatedContent` for play/pause, and theme-specific button styling.
5. **`ArcluneQueueCard` & `ArcluneIconButton`**:
   - Preserves full polymorphism across Aero, Crimson, and Sketch/Editorial Modern.

---

## 6. Interaction Model & Gesture Collision Resolution

### 6.1 Mode Switching Mechanism
- **Primary Control: Explicit Mode Selector in Top Bar**:
  - Segmented control in `PlayerTopBar`: `COVER` | `LYRICS` | `QUEUE`.
  - Accessible TalkBack announcements: `"Cover mode, selected"`, `"Lyrics mode, unselected"`, `"Queue mode, unselected"`.
  - Direct 1-tap switching between all three modes.
- **Secondary Synchronized Triggers**:
  - In Cover mode: Tapping `ArcluneQueueCard` switches to `PlayerMode.QUEUE`.
  - In Utility Row:
    - Tapping Lyrics button toggles between `PlayerMode.COVER` and `PlayerMode.LYRICS`.
    - Tapping Queue button toggles between `PlayerMode.COVER` and `PlayerMode.QUEUE`.

### 6.2 Gesture Collision Resolution

```mermaid
flowchart TD
    TouchInput["User Touch Gesture"]
    
    TouchInput --> Direction{"Gesture Direction"}
    
    Direction -->|Vertical Drag Down| VertCheck{"Origin / Mode?"}
    VertCheck -->|Cover Mode / Top Bar| DismissPlayer["Dismiss Player to MiniPlayer (drag > 100dp)"]
    VertCheck -->|Lyrics / Queue List| ScrollList["Scroll Lyrics or Queue List (Dismissal Disabled)"]
    
    Direction -->|Horizontal Drag| HorizCheck{"Touch Target?"}
    HorizCheck -->|Hero Artwork in Cover| SkipTrack["Skip Track: Left = Next, Right = Prev"]
    HorizCheck -->|Mode Selector Pill| SwitchMode["Tap Switch Mode (Cover / Lyrics / Queue)"]
    HorizCheck -->|List Rows / Empty Areas| NoConflict["No Gesture Collision: Mode driven by Selector"]
```

1. **Artwork Horizontal Skip vs Mode Paging**:
   - In Cover mode, `ArtworkPresentation` uses horizontal drag gestures to skip tracks (`detectHorizontalDragGestures`, L1250).
   - **Resolution**: Mode switching is driven explicitly via the **Mode Selector** in the Top Bar and utility toggles, with smooth `AnimatedContent` transitions. This leaves artwork horizontal skip gestures **100% collision-free**, preserving established muscle memory for track skipping while providing clean, accessible mode switching.
2. **Root Vertical Swipe Dismissal vs List Scrolling**:
   - In Cover mode, vertical drag down (>100dp) dismisses the player to the MiniPlayer (`swipeDismissModifier`, L340).
   - **Resolution**: Restrict `swipeDismissModifier` strictly to `PlayerMode.COVER` (or touches originating on the persistent Top Bar). In `PlayerMode.LYRICS` and `PlayerMode.QUEUE`, vertical dragging belongs exclusively to `LazyColumn` scrolling, preventing accidental player dismissals while browsing lyrics or the queue.
3. **Hierarchical Back Navigation**:
   - When in `PlayerMode.LYRICS` -> Back press returns to `PlayerMode.COVER`.
   - When in `PlayerMode.QUEUE` -> Back press returns to `PlayerMode.COVER`.
   - When in `PlayerMode.COVER` -> Back press dismisses the player to `MiniPlayer` (`onNavigateBack()`).

---

## 7. Theme-Specific Compatibility Across Product Themes

Arclune has exactly **three primary product themes**:
1. **Frutiger Aero**
2. **Legacy Crimson** (preserves the original Arclune appearance)
3. **Editorial Modern** (the intended typography-led editorial direction)

*Note: Obsolete variants like Midnight and old craft/paper Sketch are deprecated and will not be maintained or expanded.*

### 7.1 Frutiger Aero
- **Mode Selector**: Translucent glassmorphic segmented pill with top specular white highlight arc, glass border stroke (`Color.White.copy(alpha = 0.55f)`), and vibrant aqua selected fill.
- **Lyrics View**: Syllable karaoke glow uses `AeroAqua` / `AeroSky` shadow.
- **Queue View**: Active playing row highlighted with translucent aqua tint and glass specular border; track thumbnail styled with subtle glass specular border.

### 7.2 Legacy Crimson (Original Experience)
- **Mode Selector**: Dark elevated charcoal pill with subtle border and deep crimson accent fill (`#E53935`).
- **Lyrics View**: Deep crimson syllable glow (`Shadow(color = ArcluneTheme.colors.accent.copy(alpha = 0.45f), blurRadius = 12f)`).
- **Queue View**: Active playing row uses `ArcluneTheme.colors.accent.copy(alpha = 0.12f)` background and crimson `GraphicEq` equalizer indicator.

### 7.3 Editorial Modern (Intended Direction) vs Obsolete Sketch Assets
- **Analysis**:
  - The repository currently contains `SKETCH` with skeuomorphic craft/paper assets ([SketchPrimitives.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/SketchPrimitives.kt), [SketchAssets.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/SketchAssets.kt)): torn paper, pencil doodles, scotch tape.
  - **Editorial Modern** is a **typography-led, architectural editorial direction**:
    - High-contrast typographic scale with dramatic hierarchy.
    - Monospaced metadata details (`01 COVER`, `02 LYRICS`, `03 QUEUE`, `// PLAYBACK QUEUE`).
    - Crisp hairline grid dividers instead of skeuomorphic torn-paper rasters.
    - Clean ink-on-paper / paper-on-ink contrast.
- **Implementation Strategy**:
  - The connected player modes will **strictly use semantic tokens** (`ArcluneTheme.colors`, `ArcluneTheme.typography`, `ArcluneTheme.shapes`).
  - Mode Selector tabs in Editorial Modern will render as structured architectural indices (`[ 01 COVER ]  [ 02 LYRICS ]  [ 03 QUEUE ]`).
  - No torn-paper or tape assets will be introduced into the connected player shell.

---

## 8. Accessibility and Performance Findings

### 8.1 Accessibility Requirements
1. **Touch Targets**: Every mode selector tab, transport button, queue item, and reorder arrow must strictly satisfy the **48x48dp minimum touch target** requirement.
2. **TalkBack Semantics**:
   - Mode Selector: Publish `Role.Tab` with selection state: `"Cover mode, selected"`, `"Lyrics mode, unselected"`, `"Queue mode, unselected"`.
   - Queue List: Active track must announce: `"Currently playing: $title by $artist, Track $index of $total"`.
   - Reorder buttons: `"Move $title up"`, `"Move $title down"`.
   - Remove button: `"Remove $title from queue"`.
3. **Reduced Motion**:
   - When `ArcluneTheme.isReducedMotion` is true, mode transitions must snap instantly via `EnterTransition.None` / `ExitTransition.None` or `tween(0)`.

### 8.2 Performance & Rendering Isolation
1. **20 Hz Playback Observation**:
   - `PlayerContent` must not collect `currentPositionMs` directly.
   - The persistent scrubber continues drawing via canvas using `currentPositionMsProvider`.
   - Center viewport mode content (Cover, Lyrics, Queue) must remain skipped during 50 ms position updates.
2. **LazyList Optimization**:
   - `LazyColumn` in Queue mode must use stable identity keys: `key = { index, song -> "${song.id.value}_$index" }`.
   - Artwork thumbnails in the queue list must request 240px thumbnails (`ArtworkVariant.STANDARD`) rather than 1024px hero bitmaps.

---

## 9. Revised Implementation Plan

### Step 1: Mode Model & Shell State Foundation
- Create `enum class PlayerMode { COVER, LYRICS, QUEUE }`.
- In `PlayerContent`, introduce `var currentMode by rememberSaveable { mutableStateOf(PlayerMode.COVER) }`.
- Update `BackHandler`:
  ```kotlin
  BackHandler(enabled = currentMode != PlayerMode.COVER) {
      currentMode = PlayerMode.COVER
  }
  ```
- Restrict `swipeDismissModifier` to `currentMode == PlayerMode.COVER`.

### Step 2: Persistent Top Bar with Semantic Mode Selector
- Upgrade `PlayerTopBar` to host an accessible `PlayerModeSelector`:
  - 3 tabs: `Cover`, `Lyrics`, `Queue`.
  - Polymorphic styling (Aero glass pill, Crimson elevated pill, Editorial Modern typography tabs).
  - Preserves collapse chevron and options menu (`MoreVert`).

### Step 3: Extract & Elevate Full-Height Queue View
- Extract `QueueBottomSheet`'s inner list logic into a full-height `PlayerQueueView`:
  - Header with track count and "Clear" action.
  - High-performance `LazyColumn` of `QueueTrackRow` items.
  - Re-point triggers in `PlayerUtilityRow` and `ArcluneQueueCard` to `currentMode = PlayerMode.QUEUE`.
- Delete the redundant `QueueBottomSheet` composable and its state.

### Step 4: Refactor Lyrics View to Persistent Player Architecture
- Refactor `MaximizedLyricsView`:
  - Remove redundant nested `MiniPlayer`.
  - Embed `LyricsComponent(isMaximized = true)` filling the center viewport in `PlayerMode.LYRICS`.
  - Retain auto-scroll, karaoke glow, and "Sync to Song" recovery button.

### Step 5: Connect Central Content Viewport with Animated Transitions
- Connect Cover, Lyrics, and Queue in an `AnimatedContent` viewport:
  - `PlayerMode.COVER` -> Hero Artwork, Metadata, Visualizer, compact queue preview card.
  - `PlayerMode.LYRICS` -> Full `LyricsComponent`.
  - `PlayerMode.QUEUE` -> Full `PlayerQueueView`.
- Pinned bottom cluster (`SeekScrubber`, `PlaybackControlsRow`, `PlayerUtilityRow`) remains permanently mounted beneath the viewport.

### Step 6: Polish Theme Fidelity & Reduced-Motion Snapping
- Verify visual presentation across Frutiger Aero, Legacy Crimson, and Editorial Modern.
- Ensure mode transitions snap to `tween(0)` when `ArcluneTheme.isReducedMotion` is active.

### Step 7: Tests, Verification, and Git Hygiene
- Execute all unit tests, assemble debug APK, and run `git diff --check`.

---

## 10. Explicit Regression Tests and New Tests Required

### 10.1 Existing Test Suites to Re-Run
- `ArclunePrimitivesTest` (Core UI components across themes)
- `Phase1DesignTokensTest` (Semantic color and typography tokens)
- `SketchThemeContractTest` (Organic shapes and border contracts)
- `Phase5MotionTokensTest` (Motion timing and reduced-motion policies)
- `Phase6SystemAccessibilityTest` (48dp touch targets and TalkBack roles)
- `PlayerExpansionTransitionTest` (Shared-element artwork transition)
- `PlayerUiLogicTest` (Playback state formatting, scrubber clamping, queue reordering)
- `LyricsComponentTest` (Lyrics renderer state machine)
- `LyricsSynchronizationTest` (Sync offset and active line matching)

### 10.2 New Tests to Add
Add a dedicated test suite `PlayerConnectedModesTest.kt`:
1. `playerMode_initialState_isCoverMode`: Verifies player starts in Cover mode by default.
2. `playerMode_switchingViaSelector_updatesActiveMode`: Verifies clicking Mode Selector switches between Cover, Lyrics, and Queue.
3. `playerMode_backNavigationHierarchy_returnsToCoverBeforeDismissal`:
   - When in `Lyrics`, Back press transitions to `Cover`.
   - When in `Queue`, Back press transitions to `Cover`.
   - When in `Cover`, Back press invokes `onNavigateBack()`.
4. `playerMode_persistentControls_remainActiveInAllModes`: Verifies `PlaybackControlsRow` and `SeekScrubber` remain composed and functional in Lyrics and Queue modes.
5. `playerMode_rapidModeSwitching_doesNotStutterOrCrash`: Rapidly toggles modes to verify state machine stability.
6. `playerMode_reducedMotion_snapsModeTransitions`: Asserts `tween(0)` is used for mode transitions when reduced motion is enabled.
7. `playerMode_themePolymorphism_rendersWithoutCrashAcrossAllThemes`: Verifies Cover, Lyrics, and Queue render properly under Crimson, Aero, and Sketch/Editorial Modern.

---

## 11. Files Expected to Change

| File Path | Nature of Change | Reason |
| :--- | :--- | :--- |
| `app/src/main/java/com/arclune/ui/player/PlayerMode.kt` | New File | Define `enum class PlayerMode { COVER, LYRICS, QUEUE }`. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | Modification | Unify player shell, embed persistent controls, replace overlays with connected center viewport, retire `QueueBottomSheet` and `MaximizedLyricsView`, add mode selector. |
| `app/src/test/java/com/arclune/ui/player/PlayerConnectedModesTest.kt` | New File | Test suite verifying mode state, back navigation hierarchy, persistent controls, and accessibility. |
| `app/src/test/java/com/arclune/ui/player/PlayerUiLogicTest.kt` | Modification | Update any helper tests related to player mode transitions. |

---

## 12. Invariant Compliance Checklist

- [x] `ArclunePlaybackService` remains the sole ExoPlayer owner. UI does not own ExoPlayer.
- [x] Existing queue management (`QueueManager` / `ShuffleCycleManager`) logic preserved.
- [x] Established `LyricsComponent` renderer and synchronization logic retained.
- [x] UI.3A.1 shared-element artwork transition foundation strictly preserved.
- [x] Artwork cache resolution separation (240px thumbnail vs 1024px hero) preserved.
- [x] 20 Hz draw-phase position observation isolation strictly maintained.
- [x] Lyric offset commit behavior and ±5000ms range preserved.
- [x] System reduced-motion policy enforced across all mode transitions.
- [x] Read-only audit: zero source code files modified.
