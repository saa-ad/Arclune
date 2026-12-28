# ARCLUNE V3 — PHASE 1C, COMBINED SLICE 1.3
# COMPLETE WEB STREAM STORAGE AND PLAYBACK LIFECYCLE — IMPLEMENTATION REPORT

> **Document Status**: COMPLETED & VERIFIED (Includes Consolidated Correctness Corrections, Final Scrubber Invariant Corrections, and Strict Provider Identity Corrections)  
> **Repository Baseline**: `new-arclune-redesigned` (`~/Arclune`)  
> **Git HEAD**: `8b0e93ccb8ecb8a69a324ee68e8a9b1c26eb00ec`  
> **Implementation Date**: November 2026  
> **Author**: Antigravity Assistant (Google DeepMind)  
> **Scope**: Legacy IndexedDB Physical Scrubbing, Authoritative Completion Marker Management, Evidence-Based Provider Fresh Resolution, Strict Exact Provider Identity Validation, Bounded In-Memory Caching with Monotonic Invalidation, Restored Playback Position Preservation, AudioEngine Playback Intent Race Protection, and Removal of Unsafe Cross-Provider Track Substitution.

---

## 1. Executive Summary

Phase 1C, Combined Slice 1.3 establishes a unified, durable, and race-resilient stream lifecycle across Arclune Web. Building on the approved foundations of Slice 1.2 (Stream Recovery Engine & Gapless Handoff) and Slice 1.3A (Storage Ingress/Egress Sanitization), this implementation systematically resolves every vulnerability identified in the forensic audit ([PHASE_1C_COMBINED_SLICE_1_3_FORENSIC_AUDIT.md](file:///home/saad/Arclune/docs/v3/audits/PHASE_1C_COMBINED_SLICE_1_3_FORENSIC_AUDIT.md)), the consolidated correctness pass, the scrubber invariant pass, and the final strict identity correction pass.

### Prior Vulnerabilities & Deficiencies Resolved:
1. **Physical Disk Residue in IndexedDB**: Although Slice 1.3A scrubbed records on repository reads, legacy `streamUri` tokens written before Slice 1.3A remained physically on disk in IndexedDB (`favorites`, `playlists`, and `history`).
2. **IndexedDB Completion Marker Authority**: Scrubber checks previously allowed a non-authoritative `localStorage` flag to declare persistent scrubbing complete even when the underlying IndexedDB `settings` marker was absent or unverified.
3. **AudioEngine Playback-Intent Races**: `AudioEngine.loadAtPosition()` captured `autoPlay` at operation start. If a user paused while metadata loading, seeking, or `HTMLAudioElement.play()` was pending, trailing branches could re-evaluate stale intent and erroneously restart playback.
4. **Inconsistent Provider Freshness Classification**: `ProviderService.resolveTrackStream()` supported provider-specific resolution across seven providers, but dynamic stream checks initially marked only JioSaavn, allowing other ephemeral CDN URLs to bypass fresh resolution.
5. **Permissive Resolver Identity Validation**: Initial validation allowed resolved tracks with missing provider properties to be accepted if track IDs matched. Strict exact provider equality now enforces that missing or mismatched providers are rejected.
6. **StreamCache Generation Invalidation Collisions**: Monotonic invalidation generations were conflated between playback request IDs and queue lifecycle events, risking invalidation of active playback or blocking of subsequent valid preloads.
7. **IndexedDB Scrubber Scoping & Memory Isolation**: Scrubber instances lacked direct coupling to injected repository database clients and risked setting persistent completion markers when operating under in-memory test/fallback modes.
8. **Restored Playback Position Erasure**: Restoring an active session from `sessionStorage` populated `currentPositionMs`, but calling `play()` when status was `'idle'` unconditionally reset the position to 0ms and loaded at 0:00.
9. **Unsafe Cross-Provider Audio Substitution**: In `ProviderService.resolveTrackStream()`, failed direct resolutions fell back to an open `searchAll()` keyword query, risking silent substitution of unrelated tracks under the original track's identity.

Combined Slice 1.3 and its correction passes resolve all issues with zero breaking changes to existing architecture or database schemas (`DB_VERSION = 2` strictly preserved).

---

## 2. Exact Modified and Created Files

| File Path | Status | Role & Summary of Changes |
| :--- | :---: | :--- |
| [web/src/services/player/ProviderFreshnessPolicy.ts](file:///home/saad/Arclune/web/src/services/player/ProviderFreshnessPolicy.ts) | **Created** | Dedicated policy engine establishing evidence-based classification (`refresh_required`, `stable_direct`, `preview_only`, `unsupported`), strict exact provider equality validation (`isResolverIdentityValid`), and non-destructive track stream merging (`mergeResolvedTrackStream`). |
| [web/src/services/storage/IndexedDbStorageScrubber.ts](file:///home/saad/Arclune/web/src/services/storage/IndexedDbStorageScrubber.ts) | **Created** | Background scrubber for legacy `streamUri` fields in IndexedDB. Authoritative `settings` store completion marker (`SCRUBBER_FLAG_KEY`); `localStorage` convenience mirror only; memory mode isolation; injected-client scoping; Web Locks coordination for modern scrubber instances. |
| [web/src/services/player/AudioEngine.ts](file:///home/saad/Arclune/web/src/services/player/AudioEngine.ts) | Modified | Playback-intent race correction. Evaluates `this.currentPlaybackIntent` at zero-position, metadata-wait, seek-completion, and play-promise stages. Ensures pauses during async steps cannot be undone, and superseded loads never interrupt newer intentional autoplays. |
| [web/src/services/player/StreamCache.ts](file:///home/saad/Arclune/web/src/services/player/StreamCache.ts) | **Created** | Bounded LRU in-memory stream cache (10-minute TTL, 50-entry max capacity) with monotonic generation checks (`generation <= lastInvalidated`), preview rejection, and granular invalidation. |
| [web/src/services/player/PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts) | Modified | Integrated `ProviderFreshnessPolicy` and `StreamCache`; added monotonic `streamOperationCounter`; preserved restored position in `play()` from idle; guarded playback intent (`userWantsPlayback`); protected active playing track cache on queue clear; cancelled standby deck on head changes; rejected mismatched resolver identities. |
| [web/src/services/storage/StorageContext.tsx](file:///home/saad/Arclune/web/src/services/storage/StorageContext.tsx) | Modified | Instantiates `IndexedDbStorageScrubber` using the injected `dbClient` passed via props, executing non-blocking background scrub on initialization. |
| [web/src/services/api/ProviderService.ts](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts) | Modified | Eliminated open `searchAll` cross-provider fallback; restricted fallback matching to unmapped/local tracks with strict normalized title and artist validation; preserved permanent direct URLs (Archive.org). |
| [web/src/tests/ProviderFreshResolution.test.ts](file:///home/saad/Arclune/web/src/tests/ProviderFreshResolution.test.ts) | **Created** | 22 regression tests covering evidence-based freshness classification, strict exact provider identity validation (rejection of missing resolved provider, rejection of mismatched provider, acceptance of exact matching provider), metadata preservation, dynamic provider fresh resolution, direct playback, preview playback, and cross-provider substitution prevention. |
| [web/src/tests/IndexedDbStorageScrubber.test.ts](file:///home/saad/Arclune/web/src/tests/IndexedDbStorageScrubber.test.ts) | **Created** | 12 tests covering authoritative IndexedDB completion marker in `settings` vs localStorage, memory mode isolation, settings read failure handling, persistent IndexedDB cleanup across favorites/playlists/history, metadata preservation, clean record bypassing, idempotency, Web Lock concurrency, and failure recovery. |
| [web/src/tests/AudioEngine.test.ts](file:///home/saad/Arclune/web/src/tests/AudioEngine.test.ts) | Modified | Added 5 deterministic unit tests covering pause during metadata wait, pause during seek wait, pause during pending HTMLAudioElement.play(), explicit later play resumption, and superseded load autoplay protection. (29 tests total). |
| [web/src/tests/StreamCache.test.ts](file:///home/saad/Arclune/web/src/tests/StreamCache.test.ts) | **Created** | 16 tests covering TTL expiration, LRU capacity limit (50 entries), LRU access recency refresh, preview rejection, generation invalidation, queue removal, queue clear with active track retention, and reorder standby deck handling. |
| [web/src/tests/PlaybackPositionPreservation.test.ts](file:///home/saad/Arclune/web/src/tests/PlaybackPositionPreservation.test.ts) | **Created** | 5 tests verifying restored position resume from idle, fresh track zero-reset, skip/ended zero-reset, mid-stream recovery position preservation, and pause-during-resolution intent. |
| [web/src/tests/PlaybackController.test.ts](file:///home/saad/Arclune/web/src/tests/PlaybackController.test.ts) | Modified | Preserved Slice 1.2 recovery suite, error deduplication, retry bounds, and verified fresh resolution integration (30 tests total). |
| [web/src/tests/PlaybackLifecycle.test.ts](file:///home/saad/Arclune/web/src/tests/PlaybackLifecycle.test.ts) | Modified | Verified race condition prevention, rapid skipping, and gapless handoff protections (8 tests total). |

---

## 3. Implementation A: Legacy IndexedDB Storage Scrubber

- **Module**: [IndexedDbStorageScrubber.ts](file:///home/saad/Arclune/web/src/services/storage/IndexedDbStorageScrubber.ts)
- **Database Version**: Strictly kept at `DB_VERSION = 2`. No schema migration or version bump was introduced, avoiding browser `onblocked` deadlocks across multiple tabs.

### Architecture and Operation
1. **Authoritative Completion Marker Authority**:
   - When persistent IndexedDB is available, the `settings` object store's `SCRUBBER_FLAG_KEY` record is authoritative.
   - `isScrubbed()` never returns `true` solely because `localStorage` contains the completion flag.
   - If the IndexedDB marker is missing, `isScrubbed()` returns `false`, causing `startScrubbing()` to run the scrubber again even if `localStorage` has `true`.
   - `localStorage` mirrors the authoritative IndexedDB marker as a convenience only.
   - If `this.client.get('settings', SCRUBBER_FLAG_KEY)` fails or throws, `isScrubbed()` safely returns `false`.
2. **Memory Mode Isolation**:
   - In memory mode (`client.getStatus().mode === 'memory'`), `isScrubbed()` unconditionally returns `false`.
   - `performScrub()` cleans in-memory Maps and exits cleanly **without** writing the completion marker `arclune_storage_scrubbed_v1` to `settings` or `localStorage`.
   - Temporary sessions running under memory fallback (e.g. unit tests, SSR, private browsing) never falsely report persistent IndexedDB as scrubbed.
3. **Injected Client Scoping**:
   - The scrubber receives the exact `IndexedDbClient` instance used across repositories via [StorageContext.tsx](file:///home/saad/Arclune/web/src/services/storage/StorageContext.tsx#L76-L80).
4. **Cursor Readwrite Transactions**:
   - For real IndexedDB storage, creates `readwrite` transactions across `favorites`, `playlists`, and `history`.
   - Iterates records using `store.openCursor()`.
   - Checks `'streamUri' in value`. If present:
     - Applies `sanitizeTrackForStorage(value)` or `sanitizeTracksForStorage(value.tracks)`.
     - Calls `cursor.update(cleanValue)`.
     - Preserves all other attributes (`addedAt`, `playedAt`, `id`, `title`, `artist`, `album`, `artworkUrl`, `isPinned`, `isCurated`, playlist track ordering).
   - If no `streamUri` is present, `cursor.continue()` advances without performing a write, avoiding unnecessary disk churn.
5. **Precise Operational Guarantee**:
   - Successful transactions physically scrub records encountered during the pass.
   - The completion flag is written to `settings` only after all target stores complete without errors.
6. **Non-Blocking Execution**:
   - Application startup, UI hydration, and initial playback proceed immediately without awaiting scrubber completion.

---

## 4. Implementation B: Evidence-Based Provider Freshness Policy

- **Module**: [ProviderFreshnessPolicy.ts](file:///home/saad/Arclune/web/src/services/player/ProviderFreshnessPolicy.ts)
- **Role**: Replaced ad-hoc controller string checks with an evidence-based classification engine.

### Classification Matrix & Protocol Constraints

```
┌─────────────────────────────────┬───────────────────┬─────────────────────────────────────────────────────────────┐
│ Provider Category               │ Policy Category   │ Protocol Constraint / Evidence Rationale                    │
├─────────────────────────────────┼───────────────────┼─────────────────────────────────────────────────────────────┤
│ JioSaavn                        │ refresh_required  │ Signed ephemeral tokens on saavncdn.com; edge TTL expired.  │
│ KuGou                           │ refresh_required  │ Ephemeral session-scoped player CDN URLs (kugou.com).       │
│ NetEase                         │ refresh_required  │ Ephemeral encrypted EAPI player CDN tokens (126.net/163.com)│
│ Jamendo (with streamUri)        │ stable_direct     │ Official mp32 stream links are direct storage cluster URLs  │
│                                 │                   │ (storage.jamendo.com); eligible for direct reuse under      │
│                                 │                   │ current policy (not permanently valid; recovery handles).   │
│ Jamendo (without streamUri)     │ refresh_required  │ Requires API resolution via JamendoApiClient.getTrack().    │
│ Audius (with streamUri)         │ stable_direct     │ Stream URL is a redirect endpoint (/tracks/:id/stream)      │
│                                 │                   │ followed directly by browser audio element; eligible for    │
│                                 │                   │ direct reuse (recovery handles node failure/rotation).      │
│ Audius (without streamUri)      │ refresh_required  │ Requires host resolution via AudiusApiClient.getTrack().    │
│ Archive.org (with streamUri)    │ stable_direct     │ Public HTTP download URLs (archive.org/download/); eligible │
│                                 │                   │ for direct reuse under current application policy.          │
│ Archive.org (without streamUri) │ refresh_required  │ Requires metadata resolution to format direct file URL.     │
│ iTunes                          │ preview_only      │ 30-second preview URL (audio-ssl.itunes.apple.com).         │
│ Local / Device                  │ stable_direct     │ Permanent device / blob / custom HTTP audio links.          │
│ Unmapped / Custom               │ stable_direct     │ Direct HTTP link if present; unsupported if missing.        │
└─────────────────────────────────┴───────────────────┴─────────────────────────────────────────────────────────────┘
```

> **Direct Playback Semantics (`stable_direct`)**:  
> In Arclune Web, `stable_direct` designates that a track's existing `streamUri` is eligible for direct playback without requiring an upfront fresh resolution roundtrip. It is **not** a guarantee of permanent validity. Upstream CDN nodes (Jamendo storage clusters or Audius decentralized nodes) may rotate, rate limit, or experience outages. When direct playback fails, the existing Slice 1.2 error recovery engine automatically intercepts the failure, invalidates the cache, resolves a fresh stream URL, and resumes playback at the exact point of interruption.

### Application in PlaybackController
In `PlaybackController.ts`:
1. **Initial Load (`loadAndPlay`)**:
   - If `category === 'preview_only'`, adopts `previewUrl` directly.
   - If `category === 'stable_direct'`, adopts `streamUri` directly.
   - If `cachedTrack` exists in `StreamCache`, adopts cached stream URL.
   - If `category === 'refresh_required'`, incoming `track.streamUri` is **prohibited** from bypassing resolution. Enforces invocation of `this.trackResolver(activeTrack)`.
2. **Preloading (`preloadUpcomingTrack`)**:
   - Uses the identical policy. Stable direct tracks are preloaded into standby deck; dynamic tracks are resolved afresh before caching and standby loading.

---

## 5. Implementation C: Resolver Identity Validation & Metadata Protection

- **Module**: [ProviderFreshnessPolicy.ts](file:///home/saad/Arclune/web/src/services/player/ProviderFreshnessPolicy.ts#L120-L200)

### Identity Validation Rules (`isResolverIdentityValid`)
1. **Exact Provider Identity Equality**: If the requested track belongs to an identified provider (`jiosaavn`, `kugou`, `netease`, `jamendo`, `audius`, `itunes`, `archiveorg`), the resolved track provider must be present and must exactly match (`resProvider === reqProvider`).
   - A missing resolved provider (`!resProvider`) is strictly **rejected**, even if the track ID matches.
   - A resolved track with a different provider is strictly **rejected**, even if numerical or string IDs match.
2. **Track ID Matching**: The resolved track's ID or `providerTrackId` must match the requested track's ID or `providerTrackId`.
3. **Missing Identity Rejection**: Resolvers returning objects missing both `id` and `providerTrackId` are rejected.
4. **Playable Stream Presence**: Resolved track must contain at least one valid audio URI (`streamUri` or `previewUrl`).

### Non-Destructive Merging (`mergeResolvedTrackStream`)
When a valid resolution is accepted, `mergeResolvedTrackStream(requestedTrack, resolvedTrack)`:
- **Preserves**: `id`, `provider`, `providerTrackId`, `title`, `artist`, `album`, and user-curated metadata from `requestedTrack`.
- **Adopts**: `streamUri`, `bitrate`, `durationMs` (if updated), and `artworkUrl` (if higher resolution) from `resolvedTrack`.
- Guarantees that upstream metadata alterations or spelling variations do not overwrite user-facing track details.

---

## 6. Implementation D: AudioEngine Playback-Intent Race Correction

- **Module**: [AudioEngine.ts](file:///home/saad/Arclune/web/src/services/player/AudioEngine.ts#L262-L281, #L403-L444)

### Defect Identified in Forensic Audit
`loadAtPosition()` captured `autoPlay` as a parameter at operation start. If the user paused while metadata loading or seeking was in flight, `this.currentPlaybackIntent` became `false`, but trailing branches (`if (autoPlay) this.play()`) relied on the initial parameter and restarted audio playback.

### Corrections Applied
1. **Dynamic Intent Checks at All Stages**:
   - At zero-position path (`loadAtPosition` lines 262–281):
     ```typescript
     if (this.currentPlaybackIntent) {
       this.play();
     } else {
       this.pause();
     }
     ```
   - At seek-completion path (`loadAtPosition` lines 403–420):
     ```typescript
     if (this.currentPlaybackIntent) {
       this.play();
     } else {
       this.pause();
     }
     ```
2. **In-Flight `play()` Protection**:
   - In `AudioEngine.play()`:
     ```typescript
     if (!this.currentPlaybackIntent && this.activeAudio && !this.activeAudio.paused) {
       this.activeAudio.pause();
       return;
     }
     ```
   - When an asynchronous play promise resolves after user pause, audio is immediately paused.
3. **Superseded Load Autoplay Protection**:
   - When a load operation completes but is superseded (`this.activeLoadOperationId !== opId`), it only pauses if `!this.currentPlaybackIntent`.
   - An older paused operation can never pause or cancel a newer intentional autoplay operation.
4. **Deterministic Verification**:
   - Added 5 deterministic unit tests in [AudioEngine.test.ts](file:///home/saad/Arclune/web/src/tests/AudioEngine.test.ts):
     - Test 1: Pause while metadata pending -> remains paused after metadata load.
     - Test 2: Pause while seek completion pending -> remains paused after seek completion.
     - Test 3: Pause while `HTMLAudioElement.play()` pending -> remains paused after promise resolves.
     - Test 4: Explicit later `play()` successfully starts audio.
     - Test 5: Older superseded load cannot interrupt a newer intentional autoplay.

---

## 7. Implementation E: StreamCache Monotonic Generation Invalidation

- **Modules**: [StreamCache.ts](file:///home/saad/Arclune/web/src/services/player/StreamCache.ts), [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts)

### Generation Mechanics
1. **Monotonic Operation Counter**:
   - `PlaybackController` maintains `streamOperationCounter: number = 0`.
   - Every stream resolution, preload, track skip, and queue modification increments this counter.
2. **Generation Rejection in Cache**:
   - `StreamCache.set(track, generation)` requires `generation > lastInvalidated` for the track ID and `generation > globalInvalidationGeneration`.
   - In-flight resolutions initiated before an invalidation or track removal are rejected upon return.
   - Subsequent legitimate operations increment the counter and succeed immediately.
3. **Preload Lifecycle Ownership**:
   - `preloadUpcomingTrack()` attaches `targetPreloadOpId`. When async resolution completes, verifies `this.activePreloadOpId === targetPreloadOpId` before setting cache or preloading the standby deck.
4. **Queue Lifecycle Protection**:
   - `removeFromQueue(index)`: Deletes cached stream for the removed track. If the removed track was preloaded in the standby deck, standby deck is cleared.
   - `clearQueue()`: Increments operation counter, clears standby deck, clears cache, and immediately re-caches the currently playing track with a fresh generation so active playback continues uninterrupted.
   - `reorderQueue()`: Resets standby deck and restarts preload for the new queue head.

---

## 8. Implementation F: Restored Playback Position Preservation

- **Module**: [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L685-L849)

### Architecture
1. **Resume from Idle**:
   - When restoring an active session from `sessionStorage`, `state.currentPositionMs` is populated with the persisted timestamp (e.g. 54,000ms), and controller status initializes to `'idle'`.
   - In `play()`:
     ```typescript
     if (this.state.error || this.state.status === 'idle') {
       const resumePos = this.state.currentPositionMs || 0;
       await this.loadAndPlay(this.state.currentTrack, resumePos);
       return;
     }
     ```
2. **Routing to `loadAtPosition`**:
   - If `resumePos > 0`, delegates to `audioEngine.loadAtPosition(streamUrl, resumePos, shouldAutoPlay)`.
   - AudioEngine waits for `loadedmetadata`, seeks to `targetSeconds`, waits for `seeked`, and resumes playback at the exact saved position.
3. **Zero-Reset on Explicit Actions**:
   - `playTrack(newTrack)` passes `0ms`.
   - `skipNext()`, `skipPrevious()`, and `handleEnded()` explicitly pass `0ms` to guarantee fresh tracks start at 0:00.

---

## 9. Implementation G: Removal of Unsafe Cross-Provider Track Substitution

- **Module**: [ProviderService.ts](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts#L318-L375)

### Problem Solved
Prior implementation performed an open `searchAll(query)` fallback when a track failed direct stream resolution, adopting any search result with audio. This created a severe data integrity risk: if JioSaavn failed to resolve a song, a different song from another provider could be silently played under the original song's title and metadata.

### Correction Applied
1. **Elimination of Fallback for Known Providers**:
   - If a track has an identified provider (`jiosaavn`, `audius`, `jamendo`, `kugou`, `netease`, `itunes`, `archiveorg`), and primary resolution fails or returns null, `ProviderService.resolveTrackStream()` returns `null`.
   - It **never** triggers an open `searchAll` cross-provider fallback.
2. **Strict Matching for Unmapped / Local Tracks Only**:
   - Fallback is strictly restricted to unmapped or local tracks: `(!provider || provider === 'local')`.
   - Validates both normalized title **and** normalized artist against candidate results before adopting audio.

---

## 10. Multi-Tab Safety, Web Locks, and Concurrency Boundaries

1. **Web Locks Scrubber Coordination**:
   - `IndexedDbStorageScrubber` uses `navigator.locks.request('arclune_storage_scrubber_lock', { ifAvailable: true }, async (lock) => { ... })`.
   - This coordinates **scrubber instances with each other** across modern tabs. If another tab is already running a scrub pass, `lock === null`, and the current tab gracefully skips execution without blocking.
   - Web Locks do **not** coordinate ordinary repository writes or older application tabs.
2. **Cursor Transactions & Legacy Tab Concurrency Boundaries**:
   - Records are updated record-by-record via `cursor.update(cleanValue)` during the scrubber's pass.
   - Cursor transactions update records encountered during that scan, but do **not** prevent an older open tab (running legacy code) from later writing or restoring a legacy `streamUri` to an already-visited record.
   - Current Slice 1.3A repository sanitizers (`TrackStorageSanitizer`, `FavoritesRepository`, `PlaylistsRepository`, `HistoryRepository`) prevent current-version tabs from writing or exposing `streamUri`. However, cross-tab writes from obsolete open tabs remain an inherent architectural compatibility limitation under `DB_VERSION = 2`.
   - The scrubber does not claim that stores remain permanently clean against older tabs, nor does it claim stores are verified unless an explicit verification pass is executed. The guarantee is strictly: **successful transactions scrub all records encountered during the pass**.
3. **Session Restoration Concurrency**:
   - Each browser tab maintains its own isolated `sessionStorage`. Cross-tab actions in one tab do not clobber the active queue or playback state of another tab.

---

## 11. Preservation of Previous Work

### 11.1 Preservation of Slice 1.2 (Stream Recovery & Handoff)
- **Retry Limiting**: Retains `retriedTracks: Set<string>` bounding recovery to 1 attempt per track.
- **Generation Tracking**: Retains `activeRecoveryOpId`, `currentRequestId`, and generation matching.
- **AbortSignal Delivery**: Passes `activeRecoveryAbortController.signal` to `recoveryResolver`.
- **Deduplication**: In-flight recovery promises are joined by concurrent error events.
- **Gapless Dual-Deck Handoff**: `handleEnded()` preserves cancellation of obsolete recoveries before deck swap, preserving gapless audio continuity.
- **Dedicated JioSaavn Refresh**: `refreshJioSaavnTrackStream` preserved with exact metadata integrity.

### 11.2 Preservation of Slice 1.3A (Storage Ingress/Egress Sanitization)
- `PersistentTrack = Omit<Track, 'streamUri'>` retained in [StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts).
- Pure non-mutating helpers in [TrackStorageSanitizer.ts](file:///home/saad/Arclune/web/src/services/storage/TrackStorageSanitizer.ts) retained.
- Repository ingress and egress sanitization in `FavoritesRepository`, `PlaylistsRepository`, and `HistoryRepository` retained untouched.
- `previewUrl` and all catalog metadata preserved across all operations.

---

## 12. Comprehensive Test Results & Metrics

### Full Repository Verification
All 38 test suites across Arclune Web pass with 100% success rate:

```
Test Files  38 passed (38)
     Tests  383 passed (383)
  Duration  47.62s
```

### Breakdown of Slice 1.3 Core Test Suites (122 tests)

| Test Suite File | Tests | Status | Key Validations |
| :--- | :---: | :---: | :--- |
| [ProviderFreshResolution.test.ts](file:///home/saad/Arclune/web/src/tests/ProviderFreshResolution.test.ts) | 22 | **PASSED** | Freshness classification matrix across 7 providers; strict exact provider identity equality; rejection of matching ID but missing resolved provider; rejection of matching providerTrackId but missing resolved provider; acceptance of exact matching provider; rejection of mismatched provider; metadata non-destructive merge; dynamic fresh resolution; direct playback; preview playback; cache hit re-use; and substitution prevention. |
| [IndexedDbStorageScrubber.test.ts](file:///home/saad/Arclune/web/src/tests/IndexedDbStorageScrubber.test.ts) | 12 | **PASSED** | Authoritative IndexedDB completion marker in `settings` vs localStorage (tests 9–10); memory mode isolation never reporting persistent completion (test 11); IndexedDB read failure safely returning false (test 12); favorites/playlists/history cleaned; metadata/order preserved; clean records untouched; idempotency; Web Lock concurrency; failure recovery; and current-version repository sanitization. |
| [AudioEngine.test.ts](file:///home/saad/Arclune/web/src/tests/AudioEngine.test.ts) | 29 | **PASSED** | Dual-deck transitions, seek-to-position, volume/mute handling, error reporting, pause during metadata wait, pause during seek wait, pause during in-flight play(), explicit later play resume, and superseded load autoplay protection. |
| [StreamCache.test.ts](file:///home/saad/Arclune/web/src/tests/StreamCache.test.ts) | 16 | **PASSED** | TTL expiration, LRU capacity limit (50 entries), LRU access recency refresh, preview rejection, generation invalidation, queue removal, queue clear with active track cache retention, and queue reorder standby deck handling. |
| [PlaybackPositionPreservation.test.ts](file:///home/saad/Arclune/web/src/tests/PlaybackPositionPreservation.test.ts) | 5 | **PASSED** | Resuming restored session from idle at exact saved position (42,000ms), new track selection resets to 0ms, skipNext resets to 0ms, stream error recovery preserves interruption position (35,000ms), and pause during dynamic resolution preserves paused state. |
| [PlaybackController.test.ts](file:///home/saad/Arclune/web/src/tests/PlaybackController.test.ts) | 30 | **PASSED** | Core playback controls, queue management, session persistence/restoration, Slice 1.2 JioSaavn recovery suite, error deduplication, retry bounds, and Slice 1.3 fresh resolution. |
| [PlaybackLifecycle.test.ts](file:///home/saad/Arclune/web/src/tests/PlaybackLifecycle.test.ts) | 8 | **PASSED** | Rapid track switching race condition prevention, visibility state audio context reactivation, recovery isolation during subsequent track switch, and gapless handoff intent. |

---

## 13. Build & TypeScript Verification

The TypeScript compiler (`tsc`) and Vite production bundler execute cleanly with zero errors:

```
> arclune-web@1.0.0 build
> tsc && vite build

vite v6.4.5 building for production...
✓ 1644 modules transformed.
dist/index.html                   0.67 kB │ gzip:   0.40 kB
dist/assets/index-ByOwapuA.css   55.00 kB │ gzip:   9.57 kB
dist/assets/index-BB1m0GEr.js   452.86 kB │ gzip: 119.74 kB
✓ built in 13.28s
```

`git diff --check` executes with zero errors (no whitespace warnings or conflict markers).

---

## 14. Remaining Limitations and Architectural Boundaries

1. **Older-Tab Concurrency Limitation**:
   - Web Locks coordinate modern scrubber instances with each other, not ordinary repository writes or older application tabs running pre-Slice-1.3 code.
   - Cursor transactions update records encountered during the pass, but cannot prevent an older tab from writing a legacy `streamUri` to an already-visited record.
   - Current repository sanitizers reduce this risk for modern tabs by stripping `streamUri` before write and after read, but cannot guarantee compatibility with old tabs still executing legacy code in an unrefreshed browser window.
   - Successful transactions guarantee that records encountered during the pass are scrubbed; later legacy writes from obsolete tabs remain an inherent compatibility limitation.
2. **Third-Party CDN Expiration Variance**:
   - Although `StreamCache` enforces a conservative 10-minute TTL, upstream CDNs (such as JioSaavn or NetEase) may occasionally rotate edge tokens on varying schedules.
   - *Mitigation*: If an active stream token expires mid-listen, Slice 1.2 error recovery automatically catches the error, purges the cached entry via `streamCache.delete()`, requests a fresh stream URL, and resumes playback seamlessly at the exact interruption timestamp.
3. **Decentralized Node Availability in Audius**:
   - Decentralized Audius content nodes can go offline or experience latency.
   - *Mitigation*: Audius streams use standard HTTP redirect endpoints. On playback error, `PlaybackController` initiates fresh resolution to acquire a healthy node redirect.

---

## 15. Conclusion

Phase 1C, Combined Slice 1.3, its Consolidated Correctness Corrections pass, its Final Scrubber Invariant Corrections pass, and its Strict Provider Identity Corrections pass are fully implemented, verified, and complete:
- Strict exact provider identity equality enforced; missing resolved providers are rejected.
- Direct playback semantics (`stable_direct`) accurately documented as eligible for direct reuse without claims of permanent validity.
- The persistent `settings` store's `SCRUBBER_FLAG_KEY` is authoritative; `localStorage` mirrors it as a convenience only.
- In-memory mode never reports persistent scrubbing as complete.
- Older-tab concurrency boundaries transparently documented.
- Zero breaking changes to existing architecture or schemas (`DB_VERSION = 2` preserved).
- 100% test pass rate across 38 suites (383 tests) and clean production build.

*End of Implementation Report.*
