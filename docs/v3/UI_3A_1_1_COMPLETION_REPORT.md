# Arclune V3 — UI.3A.1.1: Artwork Cache Identity & Transition Verification — Completion Report

**Slice:** UI.3A.1.1  
**Repository:** `~/Arclune`  
**Branch:** `new-arclune-redesigned`  
**Package:** `com.arclune` / Application ID: `com.arclune.redesigned`  
**Status:** COMPLETE & VERIFIED  

---

## 1. Executive Summary

UI.3A.1.1 is a narrowly scoped corrective slice to UI.3A.1 addressing two specific areas:
1. **Coil 2.7.0 Artwork Cache Identity & Placeholder Semantics:** Resolving the potential cache collision where a URI-only key could allow a 240px thumbnail bitmap to satisfy a 1024px full-player request, while ensuring the 240px bitmap correctly serves as an instant placeholder for the 1024px decode.
2. **Behavioral & Regression Test Suite:** Upgrading the test coverage in `PlayerExpansionTransitionTest.kt` from structural smoke tests to genuine behavioral assertions on observable Compose transition states, real `NavHostController` backstack single-top enforcement, and Coil `ImageRequest` cache key properties.

---

## 2. Root Cause Analysis & Coil 2.7.0 Bytecode Verification

### The Risk of URI-Only Cache Keys
In Coil 2.7.0 (`coil-base:2.7.0`), inspecting `coil.memory.MemoryCacheService` reveals:
- When a custom `memoryCacheKey` is set on `ImageRequest`, Coil returns that key verbatim as the `MemoryCache.Key` without appending size constraints.
- In `isSizeValid(request, key, value, size, scale)`:
  - If a cached bitmap was sampled down during decode (`isSampled == true`), Coil checks if `sizeMultiplier > 1`. If `sizeMultiplier > 1` (e.g. cached at 240px, requested at 1024px), it rejects the cache entry.
  - However, if `isSampled == false` (e.g., source file was already small or uncompressed so `inSampleSize == 1`), `isSizeValid` returns `true` (lines 539-541 of `MemoryCacheService`).
  - Therefore, using a uniform `cacheKey = artworkUri.toString()` for both 240px and 1024px requests risked returning the low-resolution 240px bitmap as the permanent `SuccessResult` for the full player without upscaling or re-decoding.

### Coil 2.7.0 Placeholder Semantics
In `coil.RealImageLoader`:
- Lines 316-361 of `RealImageLoader.executeMain` inspect `request.placeholderMemoryCacheKey`.
- If present, Coil performs `memoryCache.get(request.placeholderMemoryCacheKey)` synchronously during request initiation and uses that bitmap as the initial placeholder drawable before launching the async decode for the main request.

---

## 3. Resolution-Aware Cache Strategy

To satisfy all constraints without introducing a custom image loader, global cache, or extra abstractions:

### Key Derivation Functions in `ArcluneArtwork.kt`
```kotlin
const val ARTWORK_THUMBNAIL_SIZE_PX: Int = 240
const val ARTWORK_HERO_SIZE_PX: Int = 1024

fun artworkMemoryCacheKey(artworkUri: Uri, targetSize: Int?): String {
    return if (targetSize != null) {
        "${artworkUri}_size_${targetSize}"
    } else {
        "${artworkUri}_size_orig"
    }
}

fun artworkPlaceholderMemoryCacheKey(artworkUri: Uri, targetSize: Int?): String? {
    return if (targetSize != null && targetSize > ARTWORK_THUMBNAIL_SIZE_PX) {
        "${artworkUri}_size_${ARTWORK_THUMBNAIL_SIZE_PX}"
    } else {
        null
    }
}
```

### Behavioral Guarantees
1. **Cache Isolation:** `"${uri}_size_240"` and `"${uri}_size_1024"` are strictly distinct in `MemoryCache`. A 240px request can never be mistaken for or satisfy a 1024px hero request.
2. **Instant Bitmap Continuity:** When `PlayerScreen` loads (1024px), its `placeholderMemoryCacheKey` points to `"${uri}_size_240"`. Coil fetches the in-memory 240px bitmap that `MiniPlayer` already decoded and displays it immediately as a placeholder while the 1024px image decodes in the background. Zero fallback flash.
3. **No Redundant Placeholders:** Thumbnail requests (`targetSize <= 240`) receive `null` for `placeholderMemoryCacheKey`, avoiding circular or self-referential cache lookups.
4. **Deterministic Track Separation:** When the track advances, `artworkUri` changes, ensuring new cache keys and preventing stale placeholder cross-contamination.
5. **Reduced-Motion Respect:** Crossfade is set to `0ms` when `ArcluneTheme.isReducedMotion` is active, and `150ms` otherwise.

---

## 4. Exact Files Changed

1. `app/src/main/java/com/arclune/ui/components/ArcluneArtwork.kt`
   - Added `ARTWORK_THUMBNAIL_SIZE_PX` and `ARTWORK_HERO_SIZE_PX` constants.
   - Added pure functions `artworkMemoryCacheKey` and `artworkPlaceholderMemoryCacheKey`.
   - Updated `ArcluneArtwork` to bind resolution-aware `memoryCacheKey` and conditional `placeholderMemoryCacheKey`.
2. `app/src/test/java/com/arclune/ui/player/PlayerExpansionTransitionTest.kt`
   - Overhauled the verification suite to 13 thorough unit and Compose/Robolectric behavioral tests.

---

## 5. Tests Added and What Each Genuinely Verifies

The updated test suite in `PlayerExpansionTransitionTest.kt` contains 13 focused tests (100% passing):

| Test Case | What It Genuinely Verifies |
| :--- | :--- |
| `artworkMemoryCacheKey_generatesResolutionSpecificKeys_preventingLowResSatisfaction` | Verifies that `artworkMemoryCacheKey(uri, 240)` (`"${uri}_size_240"`) != `artworkMemoryCacheKey(uri, 1024)` (`"${uri}_size_1024"`), mathematically preventing low-res satisfaction. |
| `artworkPlaceholderMemoryCacheKey_pointsToThumbnailForHero_andNullForThumbnail` | Verifies hero request placeholder points to thumbnail cache key, while thumbnail requests receive `null` to avoid self-referential lookup. |
| `coilImageRequest_propertiesMatchCacheAndPlaceholderIdentity` | Builds real Coil `ImageRequest` instances using `ImageRequest.Builder` and asserts `fullRequest.placeholderMemoryCacheKey == miniRequest.memoryCacheKey`. |
| `artworkCacheKeys_changeDeterministicallyWhenArtworkUriChanges` | Asserts disjoint URIs produce disjoint cache and placeholder keys across track changes. |
| `playerArtworkSharedKey_producesConsistentKeyForValidSongId` | Confirms production helper generates `"player_artwork_$songId"`. |
| `playerArtworkSharedKey_returnsNullForNullOrBlankSongId` | Asserts `null`, `""`, and `"   "` safely disable shared-element matching. |
| `playerArtworkSharedKey_updatesOnTrackChange_preventingStaleSharedBinding` | Asserts `track_alpha` and `track_beta` produce distinct shared keys. |
| `playerArtworkBoundsTransform_standardMotion_usesMediumBouncySpring` | Asserts standard motion selects `SpringSpec<Rect>` with `DampingRatioMediumBouncy` and `StiffnessLow`. |
| `playerArtworkBoundsTransform_reducedMotion_snapsImmediatelyWithZeroDuration` | Asserts reduced motion selects `TweenSpec<Rect>` with `0ms` duration. |
| `sharedTransition_bothEndpointsParticipateWithMatchingKeys` | In Compose/Robolectric, mounts mini and full endpoints inside `SharedTransitionLayout` and asserts both register identical `SharedContentState.key`, updating upon track change. |
| `animatedVisibility_expansionAndCollapseProducesObservableTargetStateChanges` | Inspects real `EnterExitState` in Compose: when `visible = true`, `targetState == Visible`; when `false`, content is unmounted. |
| `navHostController_expansionGuardingPreventsDuplicateDestinationsOnRapidTaps` | Uses real `NavHostController` and `ComposeNavigator`: asserts expansion navigates to `"player"`, rapid taps are blocked by guard, `launchSingleTop` prevents duplicate stack entries, and back pops to `"home"`. |
| `sharedTransitionModifier_gracefullyDegradesWhenScopesOrSongIdNull` | Asserts modifier returns receiver cleanly without throwing when scopes or songId are null. |

---

## 6. Tests That Remain Unimplemented and Technical Reasons

1. **Continuous Mid-Flight Spring Interpolation Coordinate Assertions:**
   - *Reason:* Robolectric 4.13 without an active display pipeline and choreographer pump does not emulate continuous 60fps frame rendering loops for physics springs. Attempting to assert intermediate bounding box pixels mid-flight requires instrumented `androidTest` with `createAndroidComposeRule` on a physical device/emulator.
   - *Mitigation:* The discrete endpoints, bounds specs (`SpringSpec` vs `TweenSpec`), and target states are thoroughly verified.
2. **End-to-End Coil Bitmap Decoding in Unit Tests:**
   - *Reason:* Local disk/network decoding involves OS-level `BitmapFactory` decoders that require Android framework image decoding runtimes.
   - *Mitigation:* Coil's `ImageRequest` metadata, keys, and placeholder pointers were asserted directly on Coil's production model classes.

---

## 7. Build & Regression Results

1. **Focused Test Suite:**
   ```fish
   ./gradlew testDebugUnitTest --tests com.arclune.ui.player.PlayerExpansionTransitionTest
   ```
   *Result:* 13/13 tests passed (BUILD SUCCESSFUL in 33s).
2. **Navigation & Player Regressions:**
   ```fish
   ./gradlew testDebugUnitTest --tests "com.arclune.ui.navigation.*" --tests "com.arclune.ui.player.*"
   ```
   *Result:* All navigation and player tests passed (BUILD SUCCESSFUL in 43s).
3. **Debug APK Build:**
   ```fish
   ./gradlew :app:assembleDebug
   ```
   *Result:* BUILD SUCCESSFUL in 9s.
4. **Git Diff Check:**
   ```fish
   git diff --check
   ```
   *Result:* 0 errors, completely clean.

---

## 8. Confirmation of Safety & Invariants

- All existing tracked and untracked files across web, backend, and app were strictly preserved.
- No secrets or `.env` files were inspected or copied.
- ExoPlayer ownership in `ArclunePlaybackService` was untouched.
- 20Hz progress isolation and BackHandler hierarchy remain intact.
- No changes made outside permitted scope.
