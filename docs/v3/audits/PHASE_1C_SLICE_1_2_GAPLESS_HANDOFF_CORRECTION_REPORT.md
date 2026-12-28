# ARCLUNE V3 — PHASE 1C, SLICE 1.2: GAPLESS HANDOFF RECOVERY GUARD REPORT

- **Date**: 2026-11-18
- **Branch**: `new-arclune-redesigned`
- **Phase**: Phase 1C, Slice 1.2 Gapless Handoff Recovery Guard
- **Status**: COMPLETE & VERIFIED — PENDING REVIEW

---

## 1. Summary of Finding and Correction

### Finding
In `web/src/services/player/PlaybackController.ts`, `handleEnded()` has two next-track transitions:
1. Standard transition via `loadAndPlay(nextTrack)`, which already aborts active recovery and increments `currentRequestId`.
2. Preloaded dual-deck handoff via `audioEngine.handoffToPreloaded()`, which previously published `preResolved` as current track without explicitly aborting active recovery or incrementing `currentRequestId`.

Under race conditions where recovery was pending for the previous track while preloaded gapless handoff executed, the late recovery result could complete after the handoff and overwrite the newly playing track.

### Correction
In `web/src/services/player/PlaybackController.ts`, in `handleEnded()` immediately upon `handoffToPreloaded()` succeeding and before setting `state.currentTrack = preResolved`:
- Invoked `this.abortActiveRecovery()` to trigger the `AbortSignal` of any recovery associated with the ending track.
- Incremented `this.currentRequestId++` to invalidate any in-flight asynchronous operations tied to the previous track's generation.
- Preserved the new track's state publication, duration, position, queue notifications, session persistence, and upcoming preloading.

---

## 2. Exact Files Modified

1. `web/src/services/player/PlaybackController.ts`
   - Added `this.abortActiveRecovery()` and `this.currentRequestId++` in `handleEnded()` directly following `const handedOff = await this.audioEngine.handoffToPreloaded(); if (handedOff) { ... }`.
2. `web/src/tests/PlaybackController.test.ts`
   - Added regression test `Gapless handoff aborts previous track recovery and prevents stale overwrite`:
     1. Starts a JioSaavn track with a second track queued.
     2. Starts recovery for the JioSaavn track with resolver pending.
     3. Preloads the next track and mocks `handoffToPreloaded()` resolving to `true`.
     4. Triggers `handleEnded()`.
     5. Confirms old recovery `AbortSignal` is aborted.
     6. Resolves old recovery promise with stale URL.
     7. Asserts the next track remains current, playing, and unchanged.
   - Added coverage test `Natural queue-end handleEnded aborts pending recovery and resets to idle`:
     1. Starts single-track queue with pending recovery.
     2. Triggers `handleEnded()` with no next track.
     3. Confirms recovery `AbortSignal` is aborted, state transitions to `idle`, `isPlaying: false`, `currentPositionMs: 0`, and audio is paused.

---

## 3. Verification Results

### Focused Test Suites
Command:
```bash
npm test --prefix web -- src/tests/PlaybackController.test.ts src/tests/PlaybackLifecycle.test.ts
```
- `src/tests/PlaybackController.test.ts`: **27/27 passed** (2 new tests added)
- `src/tests/PlaybackLifecycle.test.ts`: **8/8 passed**
- **Total Focused Tests**: **35/35 passed (100%)**.

### Full Web Vitest Suite Run
Command:
```bash
npm test --prefix web
```
- **Test Files**: 33 passed (33 total)
- **Tests**: 306 passed (306 total)
- **Regressions / Failures**: 0

### Production Build & Lint Checks
- **Command**: `npm run build --prefix web` (`tsc && vite build`)
- **Result**: PASSED (exit code 0; 1,640 modules transformed; bundle generated in 9.87s; zero TypeScript errors).
- **Command**: `git diff --check`
- **Result**: PASSED (exit code 0; zero whitespace or line ending issues).

---

## 4. Scope Compliance

- Android playback untouched.
- AudioEngine, backend, Slice 1.1 timeout policy, storage schemas, lyrics, UI, and themes untouched.
- No git commits or pushes executed.
- Phase tracker untouched.
