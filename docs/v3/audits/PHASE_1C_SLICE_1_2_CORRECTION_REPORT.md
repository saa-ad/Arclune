# ARCLUNE V3 — PHASE 1C, SLICE 1.2 CORRECTION REPORT
## Web JioSaavn Expired-Stream Recovery — Lifecycle & Cancellation Corrections

- **Date**: 2026-11-17
- **Branch**: `new-arclune-redesigned`
- **Phase**: Phase 1C, Slice 1.2 Correction Pass
- **Status**: COMPLETE & VERIFIED — PENDING REVIEW

---

## 1. Executive Summary

This correction pass addresses subtle concurrency, cancellation, and provider-isolation edge cases identified in the initial Slice 1.2 implementation:

1. **Strict JioSaavn-Only Recovery**: Enforced explicit JioSaavn provider identity (`provider === 'jiosaavn'` or `jiosaavn:` ID convention). Eliminated generic `trackResolver` fallback for recovery, rejecting non-JioSaavn catalog tracks (Audius, Jamendo, Archive.org, and unknown providers) and failing cleanly if no dedicated recovery resolver is configured.
2. **Real AbortSignal Cancellation**: Extended the `recoveryResolver` signature to `(track: Track, signal?: AbortSignal) => Promise<Track | null>` and threaded the active `AbortSignal` through `PlaybackController`, `PlaybackContext`, and `ProviderService.refreshJioSaavnTrackStream()` down to the underlying `fetch` requests. Pending recovery is immediately aborted on track switch, user skip, controller destruction, or newer recovery operations.
3. **Operation-Safe State Ownership**: Replaced global boolean recovery flags with an explicit operation identity (`activeRecoveryOpId`) and tracked the in-flight recovery promise (`activeRecoveryPromise`). Stale or superseded recoveries can never clear a newer recovery's state or overwrite the active track.
4. **Duplicate Error Coalescence**: Duplicate media error events fired while recovery is already in progress now safely join the in-flight `activeRecoveryPromise` rather than prematurely transitioning the player into a terminal error state.
5. **AudioEngine Operation Consistency**: Guarded `loadAtPosition` (both zero-position and non-zero position branches) and `play()` against superseded operations, suppressing errors and preventing stale playback actions.

---

## 2. Exact Files Modified

1. `web/src/services/player/PlaybackController.ts`
   - Added `activeRecoveryOpId`, `activeRecoveryAbortController`, `activeRecoveryPromise`, `activeRecoveryTrackId`, and `activeRecoveryRequestId`.
   - Updated `recoveryResolver` type signature to accept optional `AbortSignal`.
   - Refactored `isRecoveryEligible()` to strictly require explicit JioSaavn provider identity and dedicated `recoveryResolver`.
   - Updated `attemptStreamRecovery()` to join existing in-flight recoveries on duplicate errors, pass `abortController.signal` to `recoveryResolver`, and verify `activeRecoveryOpId` and `currentRequestId` before applying state changes.
   - Guarded cleanup in `finally` so old recoveries cannot clear newer recoveries' active state.
   - Added `abortActiveRecovery()` and invoked it in `loadAndPlay()` and `destroy()`.
   - Removed unused `providerService` import.
2. `web/src/services/player/PlaybackContext.tsx`
   - Updated `getPlaybackController()` and `PlaybackProvider` to propagate `(track, signal) => providerService.refreshJioSaavnTrackStream(track, signal)`.
3. `web/src/services/player/AudioEngine.ts`
   - Hardened `loadAtPosition()`: added generation checks (`activeLoadOperationId === opId` and `!abortController.signal.aborted`) around `this.play()` and `this.pause()` in both zero-position and non-zero position branches.
   - Hardened `play()`: captures `activeLoadOperationId` and suppresses `onError` callbacks when superseded during playback initiation.
   - Incremented `activeLoadOperationId` on `destroy()`.
4. `web/src/tests/PlaybackController.test.ts`
   - Updated tests to assert `AbortSignal` delivery.
   - Added tests for track switching aborting recovery, controller destruction aborting recovery, old recovery not clearing newer recovery active state, duplicate errors joining in-flight recovery without premature error, non-JioSaavn tracks rejection across all providers, and missing recovery resolver failing cleanly.
5. `web/src/tests/AudioEngine.test.ts`
   - Added tests for superseded zero-position load operations and error suppression for superseded play requests.
6. `web/src/tests/StreamUrlLifecycleReliability.test.ts`
   - Updated expired stream tests to use JioSaavn track identity and dedicated `setRecoveryResolver()`.

---

## 3. Root Causes Corrected

| Issue | Root Cause | Correction |
|---|---|---|
| **Non-JioSaavn Generic Fallback** | `isRecoveryEligible` allowed tracks with empty provider or fell back to `this.trackResolver`. | Enforced `(provider === 'jiosaavn' \|\| id.startsWith('jiosaavn:')) && this.recoveryResolver`. Rejected all non-JioSaavn tracks; completely removed `trackResolver` fallback for recovery. |
| **Missing AbortSignal Propagation** | `recoveryResolver` signature omitted `signal`, preventing cancellation of in-flight backend HTTP requests. | Signature updated to `(track, signal) => Promise<Track \| null>`; signal passed to `BackendApiClient.getTrack` via `refreshJioSaavnTrackStream`. |
| **Duplicate Error Sabotage** | While recovery was awaiting network, subsequent media errors from the failing element called `handleError` again, seeing `isRecoveringStream = true` and immediately returning `false`, causing `handleError` to set status `'error'`. | Tracked `activeRecoveryPromise`. Subsequent errors for the same track and generation join the existing promise instead of failing. |
| **Race in Stale Recovery Cleanup** | If recovery 1 finished after recovery 2 started, recovery 1's `isRecoveringStream = false` cleared the recovery lock for recovery 2. | Replaced boolean with `activeRecoveryOpId`. The `finally` cleanup only clears active references if `activeRecoveryOpId === opId`. |
| **Superseded AudioEngine Actions** | In `loadAtPosition(src, 0, true)`, if load 1 was awaiting `activeAudio.play()`, load 2 setting `paused = true` could be undone when load 1's play completed. | Guarded `loadAtPosition` and `play()` with `activeLoadOperationId === opId` checks before and after playback execution; suppressed error callbacks on superseded plays. |

---

## 4. Cancellation & Operation-Ownership Architecture

```
                                [Media Error]
                                      │
                                      ▼
                        PlaybackController.handleError()
                                      │
                         attemptStreamRecovery(reason, pos)
                                      │
                        ┌─────────────┴─────────────┐
                        ▼                           ▼
                 Is recovery already         Start new recovery
                 in-flight for same          opId = ++activeRecoveryOpId
                 track & requestId?          abortActiveRecovery()
                        │                    abortController = new AbortController()
                        │                           │
                        ▼                           ▼
                 Return existing             Invoke recoveryResolver(track, signal)
                 activeRecoveryPromise               │
                                                     ▼
                                            Operation superseded or
                                            aborted (user skip/destroy)?
                                            ├── Yes ──► Discard, return false
                                            └── No  ──► Apply state & queue updates
                                                           │
                                                           ▼
                                                    finally {
                                                      if (activeRecoveryOpId === opId) {
                                                        clearActiveRecoveryState();
                                                      }
                                                    }
```

---

## 5. Verification & Test Suite Results

### Focused Test Suites
Command:
```bash
npm test --prefix web -- src/tests/PlaybackController.test.ts src/tests/AudioEngine.test.ts src/tests/PlaybackLifecycle.test.ts src/tests/StreamUrlLifecycleReliability.test.ts
```
- `src/tests/AudioEngine.test.ts`: **18/18 passed**
- `src/tests/PlaybackController.test.ts`: **24/24 passed**
- `src/tests/PlaybackLifecycle.test.ts`: **8/8 passed**
- `src/tests/StreamUrlLifecycleReliability.test.ts`: **8/8 passed**
- **Total Focused Tests**: **58/58 passed (100%)**.

### Full Web Vitest Suite Run
Command:
```bash
npm test --prefix web
```
- **Test Files**: 33 passed (33 total)
- **Tests**: 297 passed (297 total)
- **Regressions / Failures**: 0

### Production Build & Lint Checks
- **Command**: `npm run build --prefix web` (`tsc && vite build`)
- **Result**: PASSED (exit code 0; 1,640 modules transformed; bundle generated in 9.78s; zero TS errors).
- **Command**: `git diff --check`
- **Result**: PASSED (exit code 0; zero whitespace or formatting errors).

---

## 6. Remaining Limitations

- **Browser Cross-Origin Masking**: HTML5 `HTMLMediaElement` masks cross-origin HTTP status codes under generic error code 4 (`MEDIA_ERR_SRC_NOT_SUPPORTED`). A single token refresh attempt remains the optimal diagnostic recovery mechanism for JioSaavn CDN playback.
- **Provider Parity**: Non-JioSaavn catalog providers (Audius, Jamendo, Archive.org) do not provide short-lived authenticated CDN stream tokens and intentionally bypass this recovery flow, preserving their native stream handling and error boundaries.

---

## 7. Git Working Tree Status

```
 M backend/src/providers/JioSaavnProvider.ts
 M web/src/services/api/ApiConfig.ts
 M web/src/services/api/BackendApiClient.ts
 M web/src/services/api/ProviderService.ts
 M web/src/services/player/AudioEngine.ts
 M web/src/services/player/PlaybackContext.tsx
 M web/src/services/player/PlaybackController.ts
 M web/src/services/player/QueueManager.ts
 M web/src/tests/AudioEngine.test.ts
 M web/src/tests/PlaybackController.test.ts
 M web/src/tests/PlaybackLifecycle.test.ts
 M web/src/tests/StreamUrlLifecycleReliability.test.ts
?? backend/src/tests/jiosaavnRetry.test.ts
?? docs/v3/
?? web/.env.production
?? web/src/tests/JioSaavnTimeoutPolicy.test.ts
```
*(No commits or git pushes executed. Working tree preserved for review.)*
