# ARCLUNE V3 — PHASE 1C, SLICE 1.2 IMPLEMENTATION REPORT
## Web JioSaavn Expired-Stream Recovery — Scoped Implementation

- **Date**: 2026-11-17
- **Branch**: `new-arclune-redesigned`
- **Phase**: Phase 1C, Slice 1.2
- **Status**: COMPLETE & VERIFIED — PENDING USER REVIEW

---

## 1. Executive Summary

Phase 1C, Slice 1.2 implements safe, robust stream recovery for Web JioSaavn playback when cached or current CDN stream URLs expire (HTTP 403 / token expiration) or encounter network-level disconnects.

The implementation strictly honors all architectural constraints from the Slice 1.2 Forensic Audit:
1. **Same-Provider Recovery**: Exclusively queries JioSaavn via `backendClient.getTrack('jiosaavn', id)` without fallback or fuzzy catalog search.
2. **Track Identity Preservation**: Preserves original track identity, metadata (title, artist, album, duration), queue index, and provider binding.
3. **Playback Position & Intent Restoration**: Uses `AudioEngine.loadAtPosition()` with metadata and seek gating; honors user pause intent so recovering paused tracks stays paused.
4. **Race-Condition & Stale Invalidation**: Bound to generation counter `currentRequestId`; late recoveries cannot overwrite newly selected tracks or skips.
5. **Bounded Retries**: At most one recovery attempt per playback action; deliberate replay resets the recovery budget.
6. **Dual-Deck & Preload Coherence**: Background preloads verify generation tokens; queue current track is atomically synchronized via `QueueManager.updateCurrentTrack()`.

---

## 2. Modified and Added Files

### Implementation Files (Web Source)
1. `web/src/services/player/QueueManager.ts`
   - Added `updateCurrentTrack(track: Track): void` allowing in-place updating of the currently playing track's metadata and stream URL without mutating queue order, history, shuffle sequence, or repeat mode.
2. `web/src/services/api/ProviderService.ts`
   - Added `refreshJioSaavnTrackStream(track: Track, signal?: AbortSignal): Promise<Track | null>`.
   - Resolves solely via `this.backendClient.getTrack('jiosaavn', providerTrackId)`.
   - Never calls `searchAll()` or wildcard fallback.
   - Merges fresh `streamUrl` and `streamQuality` onto the original track object, preventing track identity contamination.
3. `web/src/services/player/AudioEngine.ts`
   - Removed the obsolete code-4 CORS retry (`crossOrigin = null` reload) that created audio element thrashing and masked CDN errors.
   - Added `loadAtPosition(src: string, positionMs?: number, autoPlay?: boolean): Promise<void>` with:
     - Pre-seek metadata awaiting (`loadedmetadata` / `canplay`).
     - Seek completion awaiting (`seeked`).
     - Gated `play()` only when `autoPlay === true`.
     - Request cancellation support via internal `AbortController` and operation counter `activeLoadOperationId`.
     - Event listener cleanup on success, cancellation, or error.
   - Refactored `load(src, autoPlay)` to delegate directly to `loadAtPosition(src, 0, autoPlay)`.
   - Cleaned up obsolete private properties (`currentSrc`, `crossOriginAttempted`).
4. `web/src/services/player/PlaybackController.ts`
   - Injected optional `recoveryResolver?: (track: Track) => Promise<Track | null>` in constructor; added `setRecoveryResolver()`.
   - Added `isRecoveryEligible(track: Track | null, errorMessage: string): boolean`:
     - Verifies track belongs to JioSaavn (`track.provider === 'jiosaavn' || track.id.startsWith('jiosaavn:')`).
     - Filters out non-recoverable client/user errors (e.g. autoplay policy blocks, user aborts, decode corruption).
   - Added `attemptStreamRecovery(errorReason: string, positionMs: number): Promise<boolean>`:
     - Uses `currentRequestId` generation token to discard stale recoveries.
     - Enforces single recovery attempt per playback action (`this.recoveryAttempted = true`).
     - Checks user pause intent: if user paused while recovery was resolving, audio is loaded paused (`playAfterLoad = this.userWantsPlayback && this.currentRequestId === requestId`).
     - Atomically updates `this.state.currentTrack`, `this.queueManager.updateCurrentTrack(refreshedTrack)`, and `this.preResolvedTracks`.
   - Consolidated `handleError()` and `loadAndPlay()` failure branches to route through `attemptStreamRecovery()`.
   - Updated `preloadUpcomingTrack()` to abort application if `this.currentRequestId !== preloadRequestId` or if the upcoming track identity shifted.
   - Reset playback state on controller destruction (`this.state.isPlaying = false; if (this.state.status === 'playing') this.state.status = 'idle'`).
5. `web/src/services/player/PlaybackContext.tsx`
   - Wired `(track) => providerService.refreshJioSaavnTrackStream(track)` into `new PlaybackController` for both `getPlaybackController()` singleton and `PlaybackProvider` component instance.

### Test Files (Extended Suites)
1. `web/src/tests/AudioEngine.test.ts`
   - Replaced old CORS retry assertion with verification that code-4 errors invoke `callbacks.onError` directly without reloads.
   - Added `Slice 1.2 — Position Restoration & Lifecycle Suite` (4 new tests).
2. `web/src/tests/PlaybackController.test.ts`
   - Added `Slice 1.2 — JioSaavn Expired Stream Recovery Suite` (10 new tests).
3. `web/src/tests/PlaybackLifecycle.test.ts`
   - Added `Slice 1.2 — Recovery and Queue / Deck Coherence Suite` (3 new tests).

---

## 3. Recovery Lifecycle & Cancellation Behavior

```
               [Audio Playback / HTMLMediaElement Error]
                                  │
                                  ▼
                    PlaybackController.handleError()
                                  │
                       isRecoveryEligible()?
                       ├── No ──► emitErrorState() / autoSkip
                       └── Yes ─► attemptStreamRecovery()
                                        │
                         Check generation token (requestId)
                         Check recoveryAttempted flag (max 1)
                                        │
                                        ▼
                   providerService.refreshJioSaavnTrackStream()
                                        │
                                        ▼
                  Was track switched, skipped, or destroyed?
                  ├── Yes ─► Discard result immediately (no-op)
                  └── No  ─►
                         Update state.currentTrack
                         Update QueueManager.updateCurrentTrack()
                         Update preResolvedTracks cache
                                        │
                                        ▼
                           AudioEngine.loadAtPosition()
                           (Seek to previous position,
                            Play only if userWantsPlayback)
                                        │
                                        ▼
                         Playback resumed / paused cleanly
```

### Generation Invalidation
Every track transition, user skip, or playback initiation increments `this.currentRequestId`.
When `attemptStreamRecovery` runs asynchronously:
- Before resolving: records `const requestId = this.currentRequestId`.
- After resolving: verifies `if (this.currentRequestId !== requestId || this.activeAbortController.signal.aborted) return false;`.
- If the user skipped to Track B while Track A was recovering, Track A's resolution completes in the background and is discarded silently without touching audio elements or queue state.

### Bounded Retries
`this.recoveryAttempted` is set to `true` upon the first recovery attempt. If the refreshed URL also fails or recovery fails:
- `isRecoveryEligible` returns `false`.
- The controller halts playback and sets status to `'error'`.
- Infinite retry loops are physically impossible.
- A deliberate user action (calling `playTrack()` or `resume()`) resets `this.recoveryAttempted = false`, granting a fresh attempt for user-initiated replays.

---

## 4. Same-Provider Identity-Preserving Resolution

`ProviderService.refreshJioSaavnTrackStream()`:
- Extracts provider ID: checks `track.providerTrackId`, falls back to stripping `'jiosaavn:'` prefix from `track.id`.
- Directly invokes `this.backendClient.getTrack('jiosaavn', providerTrackId, signal)`.
- Rejects missing or unplayable stream URLs.
- Returns a merged copy retaining:
  - `id: track.id` (preserves playlist/queue item identity)
  - `title: track.title`
  - `artist: track.artist`
  - `album: track.album`
  - `duration: track.duration`
  - `provider: 'jiosaavn'`
  - `streamUrl: refreshed.streamUrl`
  - `streamQuality: refreshed.streamQuality`
- **Zero Cross-Provider Fallback**: Unlike `resolveTrackStream()`, it never invokes `searchAll('all')` or matches fuzzy candidate tracks from YouTube, Audius, or iTunes.

---

## 5. Queue and Preload Synchronization

- **Queue Integrity**: `QueueManager.updateCurrentTrack(track)` updates the track object at `this.queue[this.currentIndex]` without altering history, queue ordering, shuffle indices, or repeat state. It notifies all queue subscribers of the updated track.
- **Pre-resolved Cache**: `this.preResolvedTracks.set(refreshedTrack.id, refreshedTrack.streamUrl)` keeps the cache up to date.
- **Preload Guard**: In `preloadUpcomingTrack()`, resolution results check `if (this.currentRequestId !== preloadRequestId || currentUpcoming?.id !== upcoming.id) return;`. Stale preload resolutions cannot overwrite newer upcoming tracks or pollute standby audio decks.

---

## 6. Audio Position & Pause Restoration

`AudioEngine.loadAtPosition(src, positionMs, autoPlay)`:
1. Cancels any in-flight load via `this.activeLoadAbortController?.abort()`.
2. Sets `audio.crossOrigin = 'anonymous'`, assigns `audio.src = src`, and calls `audio.load()`.
3. If `positionMs > 0`:
   - Waits for metadata (`loadedmetadata` or `canplay`).
   - Sets `audio.currentTime = positionMs / 1000`.
   - Waits for `seeked` event before attempting playback.
4. If `autoPlay === true`: calls `audio.play()`.
5. If `autoPlay === false`: remains in paused state at `positionMs`.
6. Preserves volume and muted state on the active audio element.
7. Ensures cleanup of all event listeners even on error or abort.

---

## 7. Verification & Test Results

### Focused Test Suites
- `web/src/tests/PlaybackController.test.ts`: **10/10 passed** (all 20 tests in file passed)
- `web/src/tests/AudioEngine.test.ts`: **4/4 passed** (all 16 tests in file passed)
- `web/src/tests/PlaybackLifecycle.test.ts`: **3/3 passed** (all 13 tests in file passed)
- `web/src/tests/StreamUrlLifecycleReliability.test.ts`: **4/4 passed**
- Total focused tests: **53/53 passed**.

### Full Web Test Suite Run (Vitest)
- **Test Files**: 33 passed (33 total)
- **Tests**: 292 passed (292 total)
- **Duration**: 24.12s
- **Failures / Regressions**: 0

### Production Build & Lint Checks
- **Command**: `npm run build --prefix web` (`tsc && vite build`)
- **Result**: PASSED cleanly (exit code 0; 1,640 modules transformed; bundle generated in 11.54s).
- **Command**: `git diff --check`
- **Result**: PASSED cleanly (exit code 0; zero whitespace or formatting errors).

---

## 8. Known Limitations

- **Browser MediaError Masking**: HTML5 `HTMLMediaElement` masks detailed HTTP network responses (such as HTTP 403 Forbidden vs. HTTP 404 Not Found vs. CORS preflight errors) under generic error code 4 (`MEDIA_ERR_SRC_NOT_SUPPORTED`) for cross-origin audio elements. Therefore, error classification must treat `MEDIA_ERR_SRC_NOT_SUPPORTED` on JioSaavn tracks as a signal to attempt a single token refresh. If the refresh fails or the refreshed URL also produces an error, playback cleanly stops.

---

## 9. Confirmation of Scope Exclusions

The following areas were **strictly untouched**:
- **Android Playback / ExoPlayer**: Zero changes in `app/` or Android modules.
- **Backend JioSaavn Upstream Retry / Slice 1.1**: Slice 1.1 configuration intact.
- **Storage Ephemeralization (Slice 1.3)**: No schema changes to IndexedDB, playlists, favorites, or history.
- **Lyrics (Slice 1.4)**: Untouched.
- **Git Commit / Push**: No commits or git pushes were executed. Working tree is preserved for user review.
