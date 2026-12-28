# Arclune V3 — UI.3A.1: Mini-Player Expansion & Shared Artwork Foundation — Completion Report

**Slice:** UI.3A.1  
**Repository:** `~/Arclune`  
**Branch:** `new-arclune-redesigned`  
**Package:** `com.arclune` / Application ID: `com.arclune.redesigned`  
**Status:** COMPLETE & VERIFIED  

---

## 1. Executive Summary

UI.3A.1 establishes the foundational transition layer connecting the Android mini-player and the full-screen player. Prior to this slice, tapping the mini-player triggered an independent vertical slide-in of `PlayerScreen`, while the mini-player faded out underneath. The album artwork on `PlayerScreen` reloaded from scratch via Coil, briefly flashing a placeholder icon before decoding, while rapid taps could push duplicate `Screen.Player` destinations onto the backstack.

In this slice:
1. **Continuous Artwork Identity:** Integrated Compose 1.7.5's native `SharedTransitionLayout` across the navigation hierarchy using `LocalSharedTransitionScope` and `LocalNavAnimatedVisibilityScope`. Mini-player artwork (42dp) and full-player hero artwork (hero presentation) now share a unified `SharedContentState` keyed by the active song ID.
2. **Instant Bitmap Continuity (Zero Flashing):** Aligned Coil memory cache configuration across both surfaces. By specifying `memoryCacheKey` and `placeholderMemoryCacheKey` derived from the artwork Uri, `PlayerScreen` instantly reuses the bitmap loaded in memory by `MiniPlayer` from frame 0 of the transition.
3. **Controlled Expansion & Collapse Motion:** Replaced the previous 25% partial offset slide with a complete bottom-origin vertical translation (`initialOffsetY = { it }`, `targetOffsetY = { it }`) matched with an overlay clip and medium-bouncy spring bounds transform.
4. **Accessible Reduced-Motion Snapping:** When `ArcluneTheme.isReducedMotion` is active, the artwork bounds transform instantly snaps via `tween<Rect>(0)` and Coil crossfading is disabled (`0ms`), adhering to WCAG and Android accessibility standards.
5. **Single-Top Navigation Hardening:** Mini-player click handler now enforces `launchSingleTop = true` and guards against navigation if the current destination is already `Screen.Player.route`.
6. **Strict Invariant Preservation:** `ArclunePlaybackService` remains the sole owner of ExoPlayer; `QueueManager` synchronization is untouched; the 20Hz recomposition isolation strategy is completely preserved.

---

## 2. Architecture Chosen & Dependency Feasibility Evidence

### Dependency Audit
Before making code changes, the existing dependency graph was inspected:
- **Compose BOM:** `2024.10.01` (resolving to Jetpack Compose `1.7.5`)
- **Navigation Compose:** `androidx.navigation:navigation-compose:2.8.4`
- **Compiler:** Kotlin `2.0.21`

### Architectural Viability Gate
Compose `1.7.5` natively provides `androidx.compose.animation.SharedTransitionLayout`, `androidx.compose.animation.SharedTransitionScope`, and `Modifier.sharedElement`. Furthermore, `SharedTransitionLayout` supports coordinating shared elements across different composable scopes (such as an `AnimatedVisibility` inside `Scaffold.bottomBar` and a `NavHost` destination in the content area) by providing `SharedTransitionScope` at the root and propagating destination scopes via `CompositionLocal`.

No dependency upgrades were necessary or performed.

### Chosen Pattern: Root CompositionLocal Scope Distribution
```
Scaffold Root (ArcluneNavGraph.kt)
  └─ SharedTransitionLayout
       └─ CompositionLocalProvider(LocalSharedTransitionScope provides this)
            ├─ bottomBar
            │    └─ AnimatedVisibility(visible = showMiniPlayer)
            │         └─ CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this)
            │              └─ MiniPlayer
            │                   └─ ArcluneArtwork(modifier = Modifier.playerSharedArtwork(...))
            └─ NavHost
                 └─ composable(Screen.Player.route)
                      └─ CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides this)
                           └─ PlayerScreen
                                └─ ArtworkPresentation
                                     └─ ArcluneArtwork(modifier = Modifier.playerSharedArtwork(...))
```

---

## 3. Files Created and Modified

### Created Files
1. `app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt` (70 lines)
   - Defines `LocalSharedTransitionScope` and `LocalNavAnimatedVisibilityScope`.
   - Implements `playerArtworkSharedKey(songId: String?): String?`.
   - Implements `playerArtworkBoundsTransform(isReducedMotion: Boolean): FiniteAnimationSpec<Rect>`.
   - Implements `Modifier.playerSharedArtwork(songId, shape, ...)`.
2. `app/src/test/java/com/arclune/ui/player/PlayerExpansionTransitionTest.kt` (228 lines)
   - Unit and Compose/Robolectric test suite verifying shared element keys, bounds transform specs, reduced motion, navigation single-top guarding, Coil cache key parity, and fallback degradation.

### Modified Files
1. `app/src/main/java/com/arclune/ui/components/ArcluneArtwork.kt`
   - Added `.memoryCacheKey(cacheKey)` and `.placeholderMemoryCacheKey(cacheKey)` to Coil's `ImageRequest.Builder`.
   - Added conditional `.crossfade(if (isReducedMotion) 0 else 150)`.
2. `app/src/main/java/com/arclune/ui/components/MiniPlayer.kt`
   - Added `songId: String? = null` parameter to `MiniPlayer`.
   - Attached `.playerSharedArtwork(songId = songId, shape = artworkShape)` to mini-player artwork.
   - Added `@OptIn(ExperimentalSharedTransitionApi::class)`.
3. `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt`
   - Attached `.playerSharedArtwork(songId = song.id.value, shape = heroShape)` to hero artwork in both standard and Sketch theme presentation branches.
   - Added `@OptIn(ExperimentalSharedTransitionApi::class)` to `ArtworkPresentation`.
4. `app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt`
   - Enclosed root layout in `SharedTransitionLayout` providing `LocalSharedTransitionScope`.
   - In `bottomBar`: wrapped `MiniPlayer` in `AnimatedVisibility(visible = showMiniPlayer)` providing `LocalNavAnimatedVisibilityScope`.
   - Passed `songId = currentSong?.id?.value` into `MiniPlayer`.
   - Hardened `onExpand`: guarded navigation with `if (currentRoute != Screen.Player.route)` and `launchSingleTop = true`.
   - In `composable(Screen.Player.route)`: updated enter/exit slide offset to `{ it }` (full bottom origin) and provided `LocalNavAnimatedVisibilityScope provides this`.

---

## 4. Artwork Continuity & Transition Mechanics

### Shared Element Key Contract
The shared-element key is formatted as:
```kotlin
"player_artwork_${songId}"
```
- If `songId` is null or blank, `playerArtworkSharedKey` returns `null`, gracefully falling back to standard fade/slide animations without registering shared content state.
- When the track advances, the key immediately changes to `"player_artwork_${newSongId}"`, preventing stale visual binding or cross-track distortion.

### Shape & Bounds Interpolation
- Mini-player artwork uses `RoundedCornerShape(8.dp)`.
- Full-player hero artwork uses `RoundedCornerShape(20.dp)`.
- `OverlayClip(shape)` ensures clipping occurs cleanly during flight across intermediate bounds.
- Motion spec uses `spring<Rect>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)` for natural deceleration.

### Coil Memory Cache Synchronization
Previous implementation requested `size(240)` in MiniPlayer and `size(1024)` in PlayerScreen with no memory cache keys. Even though the file URI was the same, Coil treated them as distinct cache entries, causing `SubcomposeAsyncImage` in `PlayerScreen` to display the fallback placeholder icon until the 1024px version was decoded.
With `placeholderMemoryCacheKey(artworkUri.toString())`, Coil immediately displays the existing in-memory bitmap from the mini-player during transition, scaling smoothly into the higher-resolution target without flashing.

---

## 5. Reduced-Motion & Accessibility Support

In compliance with Arclune design tokens and accessibility guidelines:
- `playerArtworkBoundsTransform` checks `ArcluneTheme.isReducedMotion`:
  - Standard motion: `SpringSpec<Rect>` (medium bouncy, low stiffness).
  - Reduced motion: `TweenSpec<Rect>(durationMillis = 0)` (immediate snap).
- Navigation transitions utilize `ReducedMotionPolicy.playerSlideEnterSpec(reducedMotion)` and `ReducedMotionPolicy.playerEnterSpec(reducedMotion)`.
- Coil crossfade is reduced from 150ms to 0ms when reduced motion is enabled.

---

## 6. Navigation & BackHandler Preservation

- **Opening Full Player:** Mini-player tap triggers `navController.navigate(Screen.Player.route) { launchSingleTop = true }`, guarded by checking that the route is not already `"player"`.
- **Dismissing Full Player:** `PlayerScreen`'s top-bar back chevron, downward drag gestures, and system back trigger `navController.popBackStack()`.
- **BackHandler Hierarchy:** The BackHandler priority stack remains completely intact:
  1. Maximized Lyrics (`isLyricsMaximized` back handler in `PlayerScreen`)
  2. Queue Sheet (`showQueueSheet` back handler in `PlayerScreen`)
  3. Full Player destination pop (`popBackStack()`)
  4. System Navigation Back

---

## 7. Verification Results

### 1. Focused Unit & Robolectric Tests
Executed: `./gradlew testDebugUnitTest --tests com.arclune.ui.player.PlayerExpansionTransitionTest`
**Result:** 10/10 tests passed (BUILD SUCCESSFUL in 53s).
- `playerArtworkSharedKey_producesConsistentKeyForValidSongId` (PASSED)
- `playerArtworkSharedKey_returnsNullForNullOrBlankSongId` (PASSED)
- `playerArtworkSharedKey_updatesOnTrackChange_preventingStaleSharedBinding` (PASSED)
- `playerArtworkBoundsTransform_standardMotion_usesMediumBouncySpring` (PASSED)
- `playerArtworkBoundsTransform_reducedMotion_snapsImmediatelyWithZeroDuration` (PASSED)
- `miniPlayerVisibility_hiddenOnPlayerRoute_visibleOnOtherRoutesWhenSongPresent` (PASSED)
- `singleTopGuard_preventsDuplicateNavigationWhenAlreadyOnPlayerRoute` (PASSED)
- `coilMemoryCacheKey_preservesBitmapIdentityBetweenMiniAndFullSurfaces` (PASSED)
- `sharedTransitionModifier_rendersWithoutCrashInRobolectric` (PASSED)
- `sharedTransitionModifier_gracefullyDegradesWhenScopesOrSongIdNull` (PASSED)

### 2. Navigation & Player Regression Suite
Executed: `./gradlew testDebugUnitTest --tests "com.arclune.ui.navigation.*" --tests "com.arclune.ui.player.*"`
**Result:** All tests in navigation and player suites passed (BUILD SUCCESSFUL in 44s).

### 3. Full Debug APK Build
Executed: `./gradlew assembleDebug`
**Result:** BUILD SUCCESSFUL in 37s (44 actionable tasks: 5 executed, 39 up-to-date).

### 4. Git Diff Check
Executed: `git diff --check`
**Result:** Clean; 0 whitespace or formatting issues.

---

## 8. Critical Invariants Confirmed Preserved

| Invariant | Status | Verification Evidence |
| :--- | :--- | :--- |
| `ArclunePlaybackService` sole ExoPlayer owner | PRESERVED | No changes to playback service, controller, or view model ownership |
| `QueueManager` & service synchronization | PRESERVED | Unmodified; queue operations remain strictly within `QueueManager` |
| 20Hz recomposition isolation | PRESERVED | `MiniPlayer` and `PlayerScreen` progress providers retain lambda read boundaries |
| BackHandler priority ordering | PRESERVED | Max lyrics -> Queue -> Player popBackStack -> Nav graph intact |
| Playback uninterrupted on nav changes | PRESERVED | Service and controller lifecycle isolated from navigation transitions |
| No new playback engine created | PRESERVED | Exclusively uses existing `PlaybackController` / `ArclunePlaybackService` |

---

## 9. Boundaries for Subsequent Slices

### What Was Completed in UI.3A.1:
- Root shared-element transition layout across mini-player and full player.
- Continuous artwork identity with medium-bouncy spring and shape interpolation.
- Coil memory cache key alignment to eliminate artwork reload flash.
- Single-top navigation guarding.
- Reduced-motion accessibility snapping.

### What is Explicitly Deferred to UI.3A.2 and Later:
- **UI.3A.2:** Three connected modes architecture (Cover, Lyrics, Queue horizontal pager/surface model).
- **UI.3A.3:** Fluid gesture system (interactive vertical pull-down dismiss gesture, horizontal mode swiping, drag-to-reorder queue integration).
- **UI.3A.4:** Multi-theme parity (Editorial Modern and Frutiger Aero full-player styling).

---

## 10. Exact Git Status

```
On branch new-arclune-redesigned
Your branch is up to date with 'origin/new-arclune-redesigned'.

Changes not staged for commit:
	modified:   app/src/main/java/com/arclune/ui/components/ArcluneArtwork.kt
	modified:   app/src/main/java/com/arclune/ui/components/MiniPlayer.kt
	modified:   app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt
	modified:   app/src/main/java/com/arclune/ui/player/PlayerScreen.kt
	[pre-existing untracked/modified files in web, backend, and app preserved]

Untracked files:
	app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt
	app/src/test/java/com/arclune/ui/player/PlayerExpansionTransitionTest.kt
	docs/v3/UI_3A_1_COMPLETION_REPORT.md
```
