# ARCLUNE V3 — PHASE 1C, SLICE 1.2: HANDOFF IN-FLIGHT RECOVERY RACE CORRECTION REPORT

- **Date**: 2026-11-18
- **Branch**: `new-arclune-redesigned`
- **Phase**: Phase 1C, Slice 1.2 Handoff In-Flight Recovery Race Correction
- **Status**: COMPLETE & VERIFIED — PENDING REVIEW

---

## 1. Summary of Defect and Correction

### Defect
In `web/src/services/player/PlaybackController.ts`, `handleEnded()` previously awaited `audioEngine.handoffToPreloaded()` before calling `abortActiveRecovery()` and incrementing `currentRequestId`.

Because `handoffToPreloaded()` awaits `incoming.play()` asynchronously prior to swapping audio decks, an in-flight recovery on the ending track could resolve during that await interval, pass generation checks, mutate playback state, and call `loadAtPosition()` on the active deck with a stale stream URL.

### Correction
In `web/src/services/player/PlaybackController.ts`, in `handleEnded()`, as soon as a valid preloaded stream URL is detected on the standby deck and before initiating the asynchronous handoff:
1. `this.abortActiveRecovery()` is called immediately to abort the `AbortSignal` of the ending track's recovery.
2. `this.currentRequestId++` is incremented immediately, invalidating any in-flight asynchronous operations tied to the ending track.
3. `await this.audioEngine.handoffToPreloaded()` is then called and awaited.
4. The now-redundant post-handoff invalidation was removed.
5. All downstream behavior (failed-handoff fallback to `loadAndPlay(nextTrack)`, state publication, duration, position, queue notifications, session persistence, and upcoming preload) remains preserved.

---

## 2. Exact Files Modified

1. `web/src/services/player/PlaybackController.ts`
   - Relocated `this.abortActiveRecovery()` and `this.currentRequestId++` to execute before `await this.audioEngine.handoffToPreloaded()`.
2. `web/src/tests/PlaybackController.test.ts`
   - Added focused regression test `Pending handoff interval aborts recovery before handoff promise resolves`:
     1. Starts a JioSaavn track with `nextTrack` queued.
     2. Initiates recovery for the JioSaavn track with resolver pending.
     3. Preloads `nextTrack`.
     4. Mocks `handoffToPreloaded()` returning a deferred promise.
     5. Triggers `handleEnded()` without awaiting completion.
     6. Verifies that the recovery `AbortSignal` is aborted while the handoff promise remains pending.
     7. Resolves the old recovery promise with a stale stream URL during the pending handoff interval.
     8. Asserts that `loadAtPosition` is not called with the stale URL and current-track state is not mutated by the stale recovery.
     9. Resolves the handoff promise successfully.
     10. Asserts that `nextTrack` remains current and playing.

---

## 3. Verification Results

### Focused Test Suites
Command:
```bash
npm test --prefix web -- src/tests/PlaybackController.test.ts src/tests/PlaybackLifecycle.test.ts
```
- `src/tests/PlaybackController.test.ts`: **28/28 passed** (1 new test added)
- `src/tests/PlaybackLifecycle.test.ts`: **8/8 passed**
- **Total Focused Tests**: **36/36 passed (100%)**.

### Full Web Vitest Suite Run
Command:
```bash
npm test --prefix web
```
- **Test Files**: 33 passed (33 total)
- **Tests**: 307 passed (307 total)
- **Regressions / Failures**: 0

### Production Build & Lint Checks
- **Command**: `npm run build --prefix web` (`tsc && vite build`)
- **Result**: PASSED (exit code 0; 1,640 modules transformed; bundle generated in 8.38s; zero TypeScript errors).
- **Command**: `git diff --check`
- **Result**: PASSED (exit code 0; zero whitespace or line ending issues).

---

## 4. Scope Compliance

- Android playback untouched.
- AudioEngine, backend, Slice 1.1 timeout policy, storage schemas, lyrics, UI, and themes untouched.
- No git commits or pushes executed.
- Phase tracker untouched.
