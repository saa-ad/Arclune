# ARCLUNE V3 — UI.3A.3: Connected Player Modes — Completion Report

**Author:** Antigravity (Google DeepMind)  
**Date:** 2026-11-19  
**Status:** Complete — Verified on Waydroid Runtime & Automated Test Suites  
**Reference Document:** `docs/v3/UI_3A_3_AUDIT_REPORT.md`

---

## 1. Executive Summary

This phase delivers **Connected Player Modes** (`COVER`, `LYRICS`, `QUEUE`) as a single, cohesive, unified full-player shell in ARCLUNE. The player transitions seamlessly between artwork, synchronized lyrics, and the active playback queue without unmounting the persistent shell, interrupting audio playback, or resetting state.

All redundant modal layers—specifically `QueueBottomSheet` (and its dark scrim modal constraint) and `MaximizedLyricsView` (and its nested redundant `MiniPlayer` footer)—have been retired and replaced by a unified, polymorphic central viewport.

---

## 2. Implemented Architecture

### 2.1 Unified Full-Player Shell
- **Single Host Composable**: `PlayerContent` now hosts:
  1. **Persistent Top Bar (`PlayerTopBar`)**: Always visible across all three modes, featuring the collapse chevron (`KeyboardArrowDown`), the accessible polymorphic **Mode Selector** (`PlayerModeSelector`), and the song options popup menu (`MoreVert`).
  2. **Central Content Viewport (`AnimatedContent`)**: Switches fluidly between `COVER`, `LYRICS`, and `QUEUE` with directional horizontal slide + fade transitions (and instant `EnterTransition.None` / `ExitTransition.None` snaps under reduced motion).
  3. **Persistent Playback Cluster**:
     - **`SeekScrubber`**: Drawing-phase 20 Hz isolated slider with elapsed and remaining timestamps, mounted immediately above the transport controls.
     - **`CompactPlaybackControlsRow`**: Persistent 3-button transport row (`[Previous] (( Play/Pause )) [Next]`) across both portrait and landscape layouts.
  4. **Preserved Secondary Functionality**:
     - **Favorite Toggle**: Hoisted directly into `PlayerTopBar`'s `ArcluneDropdownMenu` options menu with dynamic state and heart icon.
     - **Visualizer Settings**: Hoisted directly into `PlayerTopBar`'s `ArcluneDropdownMenu` options menu with `GraphicEq` icon.
     - **Shuffle & Repeat**: Preserved in `PlayerTopBar`'s `ArcluneDropdownMenu` options menu.
     - Zero secondary toolbars or additional rows introduced.
- **Uninterrupted Audio**: ExoPlayer ownership remains exclusively in `ArclunePlaybackService`. Mode changes never alter or pause playback.

### 2.2 Three Connected Modes

1. **Cover Mode (`PlayerMode.COVER`)**:
   - High-fidelity 1024px artwork presentation (`ArtworkPresentation`) with horizontal swipe gestures for track skipping.
   - Preserved UI.3A.1 `.playerSharedArtwork(...)` shared-element transition foundation.
   - `AudioHaloBox` and real-time `VisualizerCanvas` spectrum bars.
   - `TrackMetadataSection` (title, artist, album, and format badge).
   - Polymorphic `ArcluneQueueCard` preview pill at the base of the viewport (tapping switches directly to Queue mode).

2. **Lyrics Mode (`PlayerMode.LYRICS`)**:
   - Embeds the existing, battle-tested `LyricsComponent(isMaximized = true)` directly into the central viewport.
   - Preserves all 7 `LyricsState` variants (Synced, Plain, Searching, TryingAnotherSource, TemporarilyUnavailable, Unavailable, NotFound).
   - Preserves TTML word-level syllable karaoke glow, binary search line tracking, centered auto-scrolling, manual-scroll suspension, and the floating "Sync to Song" recovery button.
   - Preserves manual lyric sync offset adjustment (±5000ms) committed on release via `LyricSyncPanel`.
   - Completely eliminates the redundant modal overlay and nested `MiniPlayer`.

3. **Queue Mode (`PlayerMode.QUEUE`)**:
   - Full-height `PlayerQueueView` occupying the central viewport.
   - Header with track count and "Clear" action.
   - High-performance `LazyColumn` of `QueueTrackRow` items with stable keys (`key = { index, song -> "${song.id.value}_$index" }`).
   - Active track indicator (`GraphicEq` animation + accent row tint + Aero glass border).
   - Track reordering handles (`Move Up` / `Move Down`) with tick haptics and 48dp touch bounds.
   - Track removal button (`Close`) with click haptics and 48dp touch bounds.
   - Tap-to-play row callback (`onPlayQueueIndex`).
   - Completely retires `QueueBottomSheet` and its modal scrim.

### 2.3 Polymorphic Mode Selector (`PlayerModeSelector`)
- **Frutiger Aero**: Translucent glass capsule with specular aqua gradient highlight, glass borders, and subtle sky ambient glow.
- **Legacy Crimson**: Elevated dark surface capsule with deep crimson accent fill (`#E53935`).
- **Sketch**: Bordered capsule with semantic styling. *(Note: The approved product themes are Frutiger Aero, Legacy Crimson, and Editorial Modern. The existing Sketch implementation in the codebase is an existing style variant and is not Editorial Modern. Editorial Modern remains outside this phase.)*
- **Accessibility**: Emits `Role.Tab` semantics with dynamic `selected` state and localized content descriptions (`"Cover mode"`, `"Lyrics mode"`, `"Queue mode"`). Exceeds 48dp interactive touch target bounds.

---

## 3. Gesture Disambiguation & Navigation Hierarchy

```
Touch Gesture Handling:
├── Horizontal Drag on Hero Artwork  --> Track Skip (Next / Previous) [Cover mode only]
├── Vertical Drag Down (>100dp)      --> Player Dismissal to MiniPlayer [Cover mode only]
├── Vertical Drag in Lyrics / Queue  --> LazyList scroll [Zero collision with player dismissal]
└── System Back Press (BackHandler via calculateNextBackMode):
    ├── In LYRICS mode               --> Transitions to COVER mode
    ├── In QUEUE mode                --> Transitions to COVER mode
    └── In COVER mode                --> Dismisses Full Player to MiniPlayer
```

---

## 4. Source Modifications Summary

| File | Change Type | Summary of Changes |
| :--- | :--- | :--- |
| `app/src/main/java/com/arclune/ui/player/PlayerMode.kt` | New File | Canonical `PlayerMode` enum (`COVER`, `LYRICS`, `QUEUE`) with localized display names. |
| `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | Modified | Integrated unified shell, `PlayerModeSelector`, persistent top bar with secondary actions in options menu (including Favorite and Visualizer Settings), central `AnimatedContent` viewport (`PlayerCoverView`, `PlayerLyricsView`, `PlayerQueueView`), persistent `SeekScrubber`, and persistent 3-button `CompactPlaybackControlsRow` (`[Previous] (( Play/Pause )) [Next]`). Extracted production helpers `calculateNextBackMode` and `playerModeTransitionSpec`. Retired `QueueBottomSheet`, `MaximizedLyricsView`, `LyricsPanel`, and old transport rows. Removed erroneous Editorial Modern labels. |
| `app/src/test/java/com/arclune/ui/player/PlayerConnectedModesTest.kt` | New File | Strengthened behavioral test suite directly verifying production helpers (`calculateNextBackMode`, `playerModeTransitionSpec`) and Composable semantics: mode state, `Role.Tab` semantics, back navigation hierarchy, exact 3-button persistent controls, persistent controls across all modes, rapid mode switching resolution, reduced-motion snap policy, theme polymorphism, and full queue operations (select track, move up/down, remove, clear). |

---

## 5. Verification & Test Results

### 5.1 Automated Unit & Behavioral Tests
- **`PlayerConnectedModesTest`**: **9/9 PASSED** (100% success rate)
  - `playerMode_initialState_isCoverMode`: PASSED
  - `playerMode_switchingViaSelector_updatesActiveMode`: PASSED
  - `playerMode_backNavigationHierarchy_productionHelperAndBehavior`: PASSED
  - `playerMode_persistentControls_containsExactlyThreeButtons`: PASSED
  - `playerMode_persistentControls_remainActiveInAllModes`: PASSED
  - `playerMode_rapidModeSwitching_leavesTargetModeSelected`: PASSED
  - `playerMode_reducedMotion_followsProductionTransitionPolicy`: PASSED
  - `playerMode_themePolymorphism_rendersWithoutCrashAcrossThemes`: PASSED
  - `playerMode_queueOperations_inFullQueueMode`: PASSED
- **`PlayerUiLogicTest`**: **PASSED**
- **`LyricsComponentTest`**: **PASSED**
- **`LyricsSynchronizationTest`**: **PASSED**

### 5.2 Build & Git Hygiene
- **`./gradlew assembleDebug`**: **BUILD SUCCESSFUL** (clean compilation)
- **`git diff --check`**: Clean (0 warnings, 0 whitespace errors)

### 5.3 Waydroid ADB Runtime Verification
- **Target Device**: `192.168.240.112:5555` (Waydroid Runtime Environment — Note: Waydroid container target, not physical device verification)
- **APK Installed**: `app-debug.apk` (`com.arclune.redesigned`)
- **Runtime Flow Verified**:
  1. Main player expanded from MiniPlayer.
  2. Verified `PlayerModeSelector` renders `COVER | LYRICS | QUEUE` with Cover mode active.
  3. Tapped `LYRICS` tab: smooth animated transition into full-height `LyricsComponent`. Scrubber and compact 3-button transport row remained permanently mounted and responsive.
  4. Tapped `QUEUE` tab: smooth animated transition into full-height `PlayerQueueView`. Equalizer animation, track metadata, and reorder controls verified active.
  5. Tested hierarchical Back: pressing Android Back in Queue mode returned directly to Cover mode.
  6. Pressed Android Back in Cover mode: smoothly collapsed player back to MiniPlayer.
  7. Audio playback continued uninterrupted through all mode changes and back presses.

---

## 6. Architectural Invariant Check

- [x] **No Direct ExoPlayer in UI**: `ArclunePlaybackService` owns ExoPlayer; UI communicates strictly via `PlaybackController`.
- [x] **Zero Second Playback Engine**: Unified single audio pipeline.
- [x] **20 Hz Recomposition Isolation**: Draw-phase seek progress updates isolated strictly to `SeekScrubber`.
- [x] **3-Button Persistent Transport Row**: Persistent playback row contains exactly Previous, Play/Pause, Next in portrait and landscape.
- [x] **No Secondary Toolbars**: Favorite and Visualizer Settings hoisted into the existing `PlayerTopBar` options dropdown.
- [x] **Theme Taxonomy Cleanliness**: Sketch is not labeled as Editorial Modern; Editorial Modern redesign is kept outside this phase.
- [x] **Production Logic Tested**: Tests directly exercise production helpers `calculateNextBackMode` and `playerModeTransitionSpec`.
- [x] **Artwork Cache Separation**: 1024px hero artwork cache separated from 240px thumbnail cache.
- [x] **UI.3A.1 Foundation Preserved**: `.playerSharedArtwork(...)` shared-element transition intact.
- [x] **WCAG Touch Target Compliance**: All mode tabs, transport buttons, and queue controls strictly meet or exceed 48x48dp.
- [x] **Reduced Motion Compliance**: System reduced-motion preference snaps transitions without stutter.
