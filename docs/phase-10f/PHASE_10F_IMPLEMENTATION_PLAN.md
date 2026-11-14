# ARCLUNE — PHASE 10F IMPLEMENTATION PLAN
## Corrective Implementation, Functional Completion & Independently Verifiable Validation

**Document Location:** `docs/phase-10f/PHASE_10F_IMPLEMENTATION_PLAN.md`  
**Date:** 2026-11-11  
**Repository:** `~/Arclune` (`/home/saad/Arclune`)  
**Active Git Branch:** `new-arclune-redesigned`  
**Authoritative Audit Reference:** `docs/phase-10e2/PHASE_10E2_WEB_FORENSIC_AUDIT.md`

---

## 1. Confirmed Problems to Resolve

From the forensic audit (Phase 10E.2), seven technical defects were established:

1. **Frontend Build & Deployment Staleness:**
   - `npm run preview` was serving `web/dist` compiled on Nov 9, 2026 (`index-uZFYctmy.js`).
   - Phase 10D and Phase 10E source changes from Nov 10 were never built into `dist`.
   - No build metadata (commit, timestamp, version) was exposed to detect stale bundles.
2. **Hardcoded API Origin on LAN:**
   - `ApiConfig.ts` hardcodes `http://localhost:8080`, breaking access from mobile or secondary devices over LAN (`http://192.168.0.114:4173/`).
3. **Dil Se For You Playlist Exclusions Missing Database Reconciliation:**
   - Tracks `dev:bairagi-ashman` and `jiosaavn:fBTGFtki` were deleted from source seed array, but existing browser IndexedDB installations retained them.
   - `PlaylistsRepository.ts` lacks reconciliation logic for already-seeded playlists.
4. **Inter-Track Playback Gap (Single AudioElement Limitation):**
   - Single `HTMLAudioElement` tears down decoder and pipeline on `.src` change after `ended`, introducing an audible 500ms–1500ms delay.
   - Preload into a detached element did not feed active decoder buffers.
5. **Brittle Single-Attempt Lyrics Retrieval:**
   - `LyricsService.ts` makes a single 5000ms request; under cold connection or media download contention, it aborts, marks `status: 'error'`, and gives up permanently.
   - Manual "Try Again" succeeds only because buffering contention has subsided.
6. **Manual Queue Reordering Inaccessible in UI:**
   - `QueueManager.ts` has `reorderQueue()`, but `RightPanel.tsx` and `FullscreenPlayerModal.tsx` have zero drag handles or move buttons.
7. **Web Recommendation System Non-Existent:**
   - 0 lines of recommendation code exist in `web/src`. Android has `PlaylistRecommendationEngine.kt`, but Web was never implemented.
8. **JioSaavn Cold Connection Failure:**
   - Cold TLS handshake to JioSaavn API takes >5.6s; Node `fetch` fails; backend provider logs error and returns `null` with zero retries.

---

## 2. Relevant Source Files & Planned Modifications

| Component | Target Files | Nature of Changes |
|---|---|---|
| **Build Integrity** | `web/package.json`, `web/vite.config.ts`, `web/src/views/MiscellaneousView.tsx`, `web/src/types/index.ts` | Inject `__BUILD_INFO__` (git hash, timestamp, version). Add `build` before `preview` or expose script. Expose build details in UI. |
| **API Origin** | `web/src/services/api/ApiConfig.ts`, `web/vite.config.ts` | Dynamic origin resolution using `window.location.hostname` + port 8080 for LAN support. Configure Vite proxy for local dev/preview. |
| **Playlist Migration** | `web/src/services/storage/PlaylistsRepository.ts`, `web/src/services/storage/DeveloperGiftPlaylists.ts` | Idempotent reconciliation in `ensureCuratedPlaylistsSeeded()` targeting `dev-gift-dil-se`, removing `dev:bairagi-ashman` and `jiosaavn:fBTGFtki`. |
| **Audio Engine & Gapless** | `web/src/services/player/AudioEngine.ts`, `web/src/services/player/PlaybackController.ts` | Dual-Element Ping-Pong architecture (Deck A and Deck B). Background buffering on standby deck. Seamless handoff on track completion without volume dips. |
| **Lyrics Retries** | `web/src/services/lyrics/LyricsService.ts`, `web/src/services/lyrics/LrcLibClient.ts`, `web/src/services/lyrics/LyricsContext.tsx` | Increase timeout to 8,000ms. Implement bounded exponential-backoff retry manager (3 automatic attempts). Clean track cancellation. Informative retry UI. |
| **Queue Reorder UI** | `web/src/components/layout/RightPanel.tsx`, `web/src/components/player/FullscreenPlayerModal.tsx` | HTML5 Drag-and-Drop handles + accessible Move Up / Move Down controls. Wire to `reorderQueue()`. Ensure playback continuity and preload invalidation. |
| **Web Recommendations** | `web/src/services/recommendation/RecommendationEngine.ts`, `web/src/views/PlaylistDetailView.tsx` | TypeScript port of multi-signal similarity scoring (artist 0.25, album 0.10, duration 0.15) with max-2 diversity cap. UI shelf with play/add actions. |
| **JioSaavn Resilience** | `backend/src/providers/JioSaavnProvider.ts` | 8-second request timeout with 2-attempt exponential retry loop. Transparent error reporting (`err.cause`). |

---

## 3. Architectural Decisions & Justifications

### 3.1 Playback: Dual-Element Ping-Pong vs. Web Audio API / MSE
- **Web Audio API (`decodeAudioData`):** Requires downloading the ENTIRE audio file into an `ArrayBuffer` in memory before decoding. Highly problematic for full-length 320kbps songs on mobile devices and violates instant stream start requirements.
- **MediaSource Extensions (MSE):** Requires raw byte demuxing and custom MP4/AAC container parsing in JavaScript (e.g. via mux.js or hls.js). Overly complex and fragile for direct remote HTTP MP3/AAC streams.
- **Dual-Element Ping-Pong (`Deck A` and `Deck B`):**
  - Industry gold standard used by Spotify Web, SoundCloud, Howler.js.
  - Deck A plays track $N$. Deck B loads stream URL for track $N+1$, starts buffering, and waits in paused state with audio pipeline primed.
  - At track end, Deck B calls `.play()` immediately and Deck A is paused. Zero delay, zero decoder teardown, full volume steady state, zero crossfade or overlap.

### 3.2 Lyrics: Bounded Backoff with Stale Abort Guards
- Default request timeout: 8,000ms.
- Retry policy: Up to 3 automatic attempts spaced at 1.5s, 3.5s, 7.0s intervals.
- If track ID changes during retries, in-flight AbortController immediately cancels.
- "Unable to load lyrics" only displays after all retries are exhausted.
- Manual retry ("Try Again") triggers the same resilient pipeline.

### 3.3 Database Migration: Surgical In-Place Playlist Reconciliation
- When `ensureCuratedPlaylistsSeeded()` runs, it checks whether `dev-gift-dil-se` exists in IndexedDB.
- If it contains `dev:bairagi-ashman` or `jiosaavn:fBTGFtki`, it filters them out and writes the updated playlist back to IndexedDB.
- Never touches user playlists, favorites, library, or settings.

---

## 4. Testing & Validation Strategy

1. **Layer A — Unit Testing:**
   - Test playlist reconciliation with existing, fresh, and edge-case IndexedDB states.
   - Test dual-deck `AudioEngine` handoff logic and state synchronization.
   - Test `LyricsService` retry manager with transient mock failures.
   - Test `RecommendationEngine` scoring, diversity capping, and deduplication.
   - Test `JioSaavnProvider` retry loop.
2. **Layer B — Integration Testing:**
   - Full Vitest suite (`npm test`) across all 31+ test files.
   - Backend adapter test suite (`npm test`).
   - TypeScript strict compiler check (`tsc --noEmit`).
3. **Layer C — Real Browser Playtesting (Chromium):**
   - Verify fresh build served on `localhost:4173`.
   - Verify LAN accessibility (`192.168.0.114:4173`).
   - Verify Dil Se playlist contents in IndexedDB.
   - Measure real inter-track transition gap.
   - Test queue drag-and-drop and up/down movement during playback.
   - Test automatic lyrics recovery on transient delay.
   - Test recommendation selection and playback.

---

## 5. Implementation Sequence

1. **Build & Config:** Build metadata, LAN origin resolution, Vite config.
2. **Database Migration:** Dil Se playlist reconciliation in `PlaylistsRepository.ts`.
3. **Core Playback:** Dual-element ping-pong in `AudioEngine.ts` and `PlaybackController.ts`.
4. **Lyrics:** Resilient retry manager in `LyricsService.ts` and UI updates in `LyricsContext.tsx`.
5. **Queue Reorder UI:** Visual handles and accessible buttons in `RightPanel.tsx` & `FullscreenPlayerModal.tsx`.
6. **Web Recommendations:** `RecommendationEngine.ts` and UI integration in `PlaylistDetailView.tsx`.
7. **Backend Resilience:** JioSaavn timeout and retry wrapper in `JioSaavnProvider.ts`.
8. **Verification:** Unit tests, integration tests, clean production build, real Chromium playtest.
