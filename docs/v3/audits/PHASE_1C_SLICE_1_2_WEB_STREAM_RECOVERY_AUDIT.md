# ARCLUNE V3 — PHASE 1C: SLICE 1.2
# WEB JIOSAAVN EXPIRED STREAM RECOVERY — FORENSIC AUDIT

> **Document Status**: COMPLETED (Read-Only Forensic Audit)  
> **Repository Baseline**: `new-arclune-redesigned` (`~/Arclune`)  
> **Investigation Date**: November 2026  
> **Author**: Antigravity Assistant (Google DeepMind)  
> **Scope**: Arclune Web HTML5 Audio, Queue & Storage Stream Recovery Architecture

---

## 1. Executive Summary

Arclune Web streams music directly in the browser via an HTML5 dual-deck audio engine (`AudioEngine.ts`) coordinated by a centralized state orchestrator (`PlaybackController.ts`). For JioSaavn tracks, audio streams are sourced from JioSaavn's Akamai/Azure CDN edge nodes (`aac.saavncdn.com`). While initial playback of newly searched tracks functions normally, long-lived sessions, saved playlists, restored queues, and backgrounded browser tabs suffer from stream termination due to CDN token expiration and time-limited URL invalidation.

When a JioSaavn stream URL expires:
1. The CDN responds with **HTTP 403 Forbidden**.
2. The browser HTML5 `<audio>` element raises a media error with code 4 (`MEDIA_ERR_SRC_NOT_SUPPORTED`).
3. The browser security model obscures the underlying HTTP 403 status code, presenting identical error codes for expired tokens, CORS rejections, missing codecs, and 404s.
4. `AudioEngine` attempts an ineffective CORS fallback that repeats the request against the same expired URL, creating unnecessary latency.
5. `PlaybackController` attempts an ad-hoc recovery that suffers from critical concurrency races, queue desynchronization, audio playback glitching (playing from 0:00 before seeking), and potential cross-provider track substitution.
6. If the user had saved the track into a Playlist, Favorite, or browser session, the expired `streamUri` is persisted indefinitely in IndexedDB and `sessionStorage`, causing immediate playback failure on subsequent application launches.

This forensic audit investigates the end-to-end lifecycle of audio playback in Arclune Web, documents 7 significant architectural flaws (rated High to Critical), assesses compatibility with Slice 1.1 timeout configurations, evaluates three recovery architectures, and specifies a resilient, race-free state machine for Slice 1.2 implementation.

---

## 2. Exact Files & Functions Inspected

| Component Layer | Exact File Path | Classes / Functions Inspected | Primary Role |
| :--- | :--- | :--- | :--- |
| **Audio Core** | `web/src/services/player/AudioEngine.ts` | `AudioEngine`<br>• `handleError` (L142–176)<br>• `load` (L245–257)<br>• `play` (L262–278)<br>• `seek` (L291–295)<br>• `handoffToPreloaded` (L413–453) | Dual-deck HTML5 Audio & Web Audio API AnalyserNode manager. |
| **Playback Controller** | `web/src/services/player/PlaybackController.ts` | `PlaybackController`<br>• `constructor` (L40–97)<br>• `persistSession` (L198–215)<br>• `preloadUpcomingTrack` (L220–243)<br>• `handleError` (L365–410)<br>• `loadAndPlay` (L429–517)<br>• `play` (L522–540) | Authoritative web playback state coordinator, session persistence, and error handler. |
| **Queue Core** | `web/src/services/player/QueueManager.ts` | `QueueManager`<br>• `playTrack` (L44–60)<br>• `getNextTrack` (L119–152)<br>• `onTrackEnded` (L174–182) | In-memory queue index, history tracking, shuffle, and repeat state manager. |
| **Context & Hooks** | `web/src/services/player/PlaybackContext.tsx` | `getPlaybackController` (L36–45)<br>`PlaybackProvider` (L56–136) | React context binding singleton controller and wiring `providerService.resolveTrackStream`. |
| **Provider Adapter** | `web/src/services/api/ProviderService.ts` | `ProviderService`<br>• `searchAll` (L77–212)<br>• `resolveTrackStream` (L219–351)<br>• `deduplicateTracks` (L358–395) | Multi-provider coordinator, fallback search matcher, and track stream resolver. |
| **Backend Client** | `web/src/services/api/BackendApiClient.ts` | `BackendApiClient`<br>• `getTrack` (L122–148)<br>• `normalizeTrack` (L153–171)<br>• `fetchWithTimeout` (L178–286) | Web HTTP client communicating with backend proxy (`/search`, `/track/:provider/:id`). |
| **IndexedDB Client** | `web/src/services/storage/IndexedDbClient.ts` | `IndexedDbClient`<br>• `performMigrations` (L79–113)<br>• `get` / `put` / `getAll` (L117–150) | Browser IndexedDB wrapper managing object stores (`favorites`, `playlists`, `history`). |
| **Playlists Store** | `web/src/services/storage/PlaylistsRepository.ts` | `PlaylistsRepository`<br>• `getAll` (L79–100)<br>• `addTrack` (L190–211) | Playlist persistence and track collection storage. |
| **Favorites Store** | `web/src/services/storage/FavoritesRepository.ts` | `FavoritesRepository`<br>• `getAll` (L15–28)<br>• `add` (L46–56) | Liked tracks persistence. |
| **History Store** | `web/src/services/storage/HistoryRepository.ts` | `HistoryRepository`<br>• `getAll` (L20–30)<br>• `record` (L38–70) | Listening history persistence and LRU pruning. |
| **Backend Provider** | `backend/src/providers/JioSaavnProvider.ts` | `JioSaavnProvider`<br>• `fetchWithRetry` (L26–101)<br>• `getTrack` (L144–178)<br>• `mapToProviderTrack` (L191–250) | Upstream JioSaavn API handler, DES decryptor, and stream selector. |
| **Type Definitions** | `web/src/types/index.ts`<br>`web/src/services/player/PlaybackTypes.ts` | `Track`<br>`Playlist`<br>`PlaybackState`<br>`PlaybackStatus` | Domain entity definitions and player contracts. |

---

## 3. Complete Playback Lifecycle Diagram

```
[ User Action: Select Track / Next / Play ]
                    │
                    ▼
┌────────────────────────────────────────────────────────┐
│ App.tsx / UI (handlePlayTrack)                         │
│ • Calls usePlayback().playTrack(track, contextTracks)  │
└───────────────────┬────────────────────────────────────┘
                    │
                    ▼
┌────────────────────────────────────────────────────────┐
│ PlaybackController.playTrack(track, contextTracks)     │
│ • QueueManager.playTrack(): Pushes current to history, │
│   sets currentTrack, slices context as upcoming queue   │
│ • Notifies queue subscribers                           │
│ • Calls loadAndPlay(track)                             │
└───────────────────┬────────────────────────────────────┘
                    │
                    ▼
┌────────────────────────────────────────────────────────┐
│ PlaybackController.loadAndPlay(track)                  │
│ • Increments requestId: currentRequestId = ++id        │
│ • Resets retry ledger: retriedTracks.delete(track.id)  │
│ • Sets state: status='loading', isLoading=true         │
│ • Preloads Track N+1: preloadUpcomingTrack()           │
│                                                        │
│ [ Dynamic Resolution Check ]                           │
│ • streamUrl = activeTrack.streamUri || previewUrl      │
│ • IF (!streamUrl && trackResolver) {                   │
│     refreshed = await trackResolver(activeTrack)       │
│   }                                                    │
│   CRITICAL DEFECT: If streamUri is stale/expired,     │
│   !streamUrl evaluates FALSE. Resolution BYPASSED!     │
└───────────────────┬────────────────────────────────────┘
                    │
                    ▼
┌────────────────────────────────────────────────────────┐
│ AudioEngine.load(streamUrl, autoPlay=true)             │
│ • activeAudio.crossOrigin = 'anonymous'                │
│ • activeAudio.src = streamUrl                          │
│ • activeAudio.load()                                   │
│ • await activeAudio.play()                             │
└───────────────────┬────────────────────────────────────┘
                    │
        ┌───────────┴───────────┐
        │ CDN Stream Fetch      │
        ▼                       ▼
┌────────────────┐     ┌─────────────────────────────────────────────────┐
│ HTTP 200 OK    │     │ HTTP 403 Forbidden (CDN Token Expired)          │
│ • <audio> canplay    │ • Browser raises 'error' event on <audio>       │
│ • status='playing'   │ • HTMLAudioElement.error.code = 4               │
│ • Playback streams   │   (MEDIA_ERR_SRC_NOT_SUPPORTED)                 │
└────────────────┘     └────────────────────────┬────────────────────────┘
                                                │
                                                ▼
                       ┌─────────────────────────────────────────────────┐
                       │ AudioEngine.handleError()                       │
                       │ • Checks: if (crossOriginAttempted && src)      │
                       │ • Sets crossOrigin = null (CORS fallback)       │
                       │ • Retries activeAudio.load() with SAME STALE URL│
                       │ • Second error fires: error.code = 4            │
                       │ • callbacks.onError(errorMessage)               │
                       └────────────────────────┬────────────────────────┘
                                                │
                                                ▼
                       ┌─────────────────────────────────────────────────┐
                       │ PlaybackController.handleError(errorMessage)    │
                       │ • Checks: !retriedTracks.has(track.id)          │
                       │ • Sets: isRecoveringStream = true               │
                       │ • resumePos = state.currentPositionMs           │
                       │ • Calls await trackResolver(currentTrack)       │
                       │   ──> providerService.resolveTrackStream()      │
                       │   ──> backendClient.getTrack('jiosaavn', id)    │
                       │                                                 │
                       │ [ Recovery Evaluation ]                         │
                       │ • IF refreshed?.streamUri !== current.streamUri │
                       │   • state.currentTrack = updatedTrack           │
                       │   • audioEngine.load(refreshed.streamUri, true) │
                       │   • IF resumePos > 1000: seek(resumePos)        │
                       │ • ELSE                                          │
                       │   • status = 'error', isPlaying = false         │
                       └─────────────────────────────────────────────────┘
```

---

## 4. Current Failure-Handling Behavior & Code Deficiencies

### Deficiency 4.1: Pointless CORS Fallback on Expired CDN URLs
- **File**: `web/src/services/player/AudioEngine.ts`
- **Lines**: 156–167
- **Severity**: Medium
- **Evidence**:
  ```typescript
  } else if (code === 4 /* MEDIA_ERR_SRC_NOT_SUPPORTED */) {
    // If crossOrigin was set and the stream failed due to missing CORS headers,
    // attempt recovery by reloading without crossOrigin (playback works, visualizer degrades)
    if (this.crossOriginAttempted && this.currentSrc) {
      console.warn('[AudioEngine] Stream failed with crossOrigin=anonymous; retrying with plain streaming fallback.');
      this.crossOriginAttempted = false;
      this.activeAudio.crossOrigin = null;
      this.activeAudio.src = this.currentSrc;
      this.activeAudio.load();
      this.activeAudio.play().catch(e => console.warn('[AudioEngine] Fallback play error:', e.message));
      return;
    }
  ```
- **Analysis**: When a JioSaavn CDN URL returns HTTP 403 Forbidden, `error.code` is 4. `AudioEngine` assumes this may be a CORS issue and re-executes `activeAudio.load()` using the exact same expired URL without CORS. The second request inevitably fails with HTTP 403 again. This introduces an artificial 500ms–1500ms delay, extra network churn, and redundant error cycles before the error reaches `PlaybackController`.

---

### Deficiency 4.2: Direct Resolution Bypass for Stale URLs in `loadAndPlay`
- **File**: `web/src/services/player/PlaybackController.ts`
- **Lines**: 436, 454–472
- **Severity**: High
- **Evidence**:
  ```typescript
  let activeTrack = this.preResolvedTracks.get(track.id) || track;
  let streamUrl = activeTrack.streamUri || activeTrack.previewUrl;
  const requestId = ++this.currentRequestId;
  ...
  // Dynamic resolution if streamUrl is missing
  if (!streamUrl && this.trackResolver) {
    try {
      const resolved = await this.trackResolver(activeTrack);
  ```
- **Analysis**: If a track has an existing `streamUri` (e.g., restored from a playlist or `sessionStorage`), `streamUrl` is truthy. The controller bypasses dynamic resolution completely and attempts to load the expired URL. The player must fail, dispatch an error event, execute the CORS fallback in `AudioEngine`, and trigger `handleError` before any resolution occurs.

---

### Deficiency 4.3: Identical Stream URL Equality Trap in Recovery
- **File**: `web/src/services/player/PlaybackController.ts`
- **Lines**: 387–396
- **Severity**: High
- **Evidence**:
  ```typescript
  const refreshed = await this.trackResolver(currentTrack);
  if (refreshed?.streamUri && refreshed.streamUri !== currentTrack.streamUri) {
    const updatedTrack = { ...currentTrack, ...refreshed };
    this.state.currentTrack = updatedTrack;
    await this.audioEngine.load(refreshed.streamUri, true);
    if (resumePos > 1000) {
      this.audioEngine.seek(resumePos);
    }
    this.isRecoveringStream = false;
    return;
  }
  ```
- **Analysis**: The recovery path strictly requires `refreshed.streamUri !== currentTrack.streamUri`. However:
  1. If `currentTrack` had an expired token embedded in query parameters and JioSaavn's backend returns a fresh URL whose token appears identical or whose path format differs slightly, or if the URL hadn't changed because backend cached it, the equality check fails.
  2. If upstream resolution failed in `ProviderService.resolveTrackStream` (line 319), `resolveTrackStream` returns `track` unmodified. Because `refreshed.streamUri === currentTrack.streamUri`, recovery immediately aborts and enters `'error'` state.

---

## 5. IndexedDB & Stale URL Persistence Findings

An exhaustive trace of all web storage services revealed that expired stream URLs survive indefinitely across browser sessions and restarts.

```
┌────────────────────────────────────────────────────────────────────────────────────────┐
│                                 WEB STORAGE TOPOLOGY                                   │
└──────────────────────────────────────────┬─────────────────────────────────────────────┘
                                           │
             ┌─────────────────────────────┼─────────────────────────────┐
             ▼                             ▼                             ▼
┌───────────────────────────┐ ┌───────────────────────────┐ ┌───────────────────────────┐
│ PlaylistsRepository.ts    │ │ FavoritesRepository.ts    │ │ HistoryRepository.ts      │
│ (IndexedDB: 'playlists')  │ │ (IndexedDB: 'favorites')  │ │ (IndexedDB: 'history')    │
│                           │ │                           │ │                           │
│ Stored: StoredPlaylist    │ │ Stored: StoredTrack       │ │ Stored: HistoryTrack      │
│ • tracks: Track[]         │ │ • StoredTrack extends     │ │ • HistoryTrack extends    │
│   (entire Track object    │ │   Track (entire Track     │ │   Track (entire Track     │
│   including streamUri)    │ │   including streamUri)    │ │   including streamUri)    │
└───────────────────────────┘ └───────────────────────────┘ └───────────────────────────┘
             │                             │                             │
             └─────────────────────────────┼─────────────────────────────┘
                                           │
                                           ▼
┌────────────────────────────────────────────────────────────────────────────────────────┐
│ PlaybackController.ts (sessionStorage: 'arclune_playback_session')                     │
│ • Stores: currentTrack, queue, history, currentPositionMs                              │
│ • Serializes streamUri as raw JSON string on every track change and every 5s           │
│ • On application reload: Restores fullQueue with original stale streamUri              │
└────────────────────────────────────────────────────────────────────────────────────────┘
```

### Detailed Persistence Findings:

1. **`PlaylistsRepository.addTrack(playlistId, track)` (Line 201)**:
   - Stores raw `track` in `existing.tracks`.
   - `streamUri` is persisted directly into the IndexedDB `playlists` store.
   - When the user opens the playlist days or weeks later, all JioSaavn tracks hold expired CDN URLs.

2. **`FavoritesRepository.add(track)` (Line 49–55)**:
   - Clones `{ ...track, isLiked: true, addedAt: Date.now() }`.
   - Stored in IndexedDB `favorites` store with `streamUri` intact.

3. **`HistoryRepository.record(track)` (Line 46–51)**:
   - Clones `{ ...track, playedAt }`.
   - Stored in IndexedDB `history` store with `streamUri` intact.

4. **`PlaybackController.persistSession()` (Line 201–208)**:
   - Serializes `currentTrack`, `queue`, and `history` into `sessionStorage`.
   - On page refresh, constructor (Lines 51–66) restores the session directly.
   - Because `streamUri` is present, `loadAndPlay()` skips dynamic resolution on restore, causing an immediate media error on first play.

> **Forensic Verdict**: Stale CDN URLs **definitely survive application restarts, page reloads, and browser closures**. The existing storage architecture treats `streamUri` as a durable property of `Track`, whereas CDN stream URLs are inherently ephemeral and volatile.

---

## 6. Error-Classification Reliability Analysis

### Browser Media Error Diagnostic Limits

The HTML5 Media specification (`HTMLMediaElement`) defines four numeric error codes on `MediaError`:

| Code | Constant | Meaning | Underlying Causes | Exposes HTTP Status? |
| :---: | :--- | :--- | :--- | :---: |
| **1** | `MEDIA_ERR_ABORTED` | User/browser aborted playback | User clicked pause/skip; script set `src = ''` | No |
| **2** | `MEDIA_ERR_NETWORK` | Network failure during fetch | TCP connection dropped; DNS failure; offline | No |
| **3** | `MEDIA_ERR_DECODE` | Decode corruption | Corrupted bitstream; decoder crashed | No |
| **4** | `MEDIA_ERR_SRC_NOT_SUPPORTED` | Format or source not supported | **HTTP 403 Forbidden** (Expired CDN token)<br>**HTTP 401 Unauthorized**<br>**HTTP 404 Not Found**<br>**HTTP 410 Gone**<br>**HTTP 429 Rate Limited**<br>**HTTP 5xx Server Error**<br>Missing CORS headers (`crossOrigin='anonymous'`)<br>Unsupported container/codec (`.flac` / `.alac`)<br>Mixed Content (`http://` on `https://`) | **NO** |

### Why `MEDIA_ERR_SRC_NOT_SUPPORTED` Is Ambiguous

Under browser security rules for media elements, cross-origin HTTP status codes are masked from the DOM to prevent cross-origin resource leakage. Consequently:
- An expired JioSaavn CDN token returning `HTTP 403 Forbidden` produces **`code = 4`**.
- A deleted song returning `HTTP 404 Not Found` produces **`code = 4`**.
- A CORS origin mismatch produces **`code = 4`**.
- An invalid codec format produces **`code = 4`**.

### Current vs. Required Diagnostic Capability

- **Current Architecture**: `AudioEngine.ts` maps `code = 4` to a single string:
  `'Audio format or stream URL is not supported by this browser'`
  `PlaybackController.ts` receives this string with no error categorization, no HTTP status, and no provider context.
- **Required Diagnostic Architecture**:
  When a JioSaavn track (`provider === 'jiosaavn'`) encounters `code = 4` or `code = 2`, the recovery system cannot rely on the browser `<audio>` element to confirm token expiration.
  Instead, the recovery system must:
  1. Recognize the track as originating from a dynamic-stream provider (`jiosaavn`).
  2. Treat any non-aborted failure (`code = 4` or `code = 2`) as **recovery-eligible**.
  3. Query the authoritative provider (`BackendApiClient.getTrack('jiosaavn', providerTrackId)`) to obtain a fresh, newly authenticated stream URL.

---

## 7. Track Identity & Queue Integrity Analysis

### Deficiency 7.1: Desynchronization Between `PlaybackController` and `QueueManager`
- **File**: `web/src/services/player/PlaybackController.ts` & `QueueManager.ts`
- **Lines**: `PlaybackController.ts` 388–390; `QueueManager.ts` 23–25
- **Severity**: High
- **Evidence**:
  ```typescript
  // PlaybackController.handleError:
  const updatedTrack = { ...currentTrack, ...refreshed };
  this.state.currentTrack = updatedTrack;
  await this.audioEngine.load(refreshed.streamUri, true);
  ```
- **Analysis**: `PlaybackController` mutates its own local `this.state.currentTrack`, but **does not update `QueueManager`**.
  - `QueueManager.getCurrentTrack()` continues returning the stale track.
  - If repeat mode is set to `'one'`, `QueueManager.onTrackEnded()` returns `this.currentTrack` (the stale track), discarding the refreshed stream URL on repeat.
  - If the user inspects queue state, the active track in queue state references stale metadata.

---

### Deficiency 7.2: Danger of Cross-Provider Fallback in `ProviderService`
- **File**: `web/src/services/api/ProviderService.ts`
- **Lines**: 318–348
- **Severity**: Critical
- **Evidence**:
  ```typescript
  // 2. If track already has an existing valid streamUri, keep it
  if (track.streamUri && (track.streamUri.startsWith('http://') || track.streamUri.startsWith('https://'))) {
    return track;
  }

  // 3. Intelligent fallback matching: search providers by "Title Artist"
  if (track.title && track.title !== 'Unknown Title') {
    try {
      const searchQuery = `${track.title} ${track.artist || ''}`.trim();
      const searchResults = await this.searchAll(searchQuery, {
        providerFilter: 'all',
        limitPerProvider: 3,
        signal
      });

      // Find best playable match
      const playableMatch = searchResults.tracks.find(t => t.streamUri && t.playbackType === 'full')
        || searchResults.tracks.find(t => t.streamUri || t.previewUrl);

      if (playableMatch) {
        return {
          ...track,
          streamUri: playableMatch.streamUri || playableMatch.previewUrl,
          artworkUrl: track.artworkUrl || playableMatch.artworkUrl,
          durationMs: track.durationMs || playableMatch.durationMs,
          playbackType: playableMatch.playbackType || 'full'
        };
      }
  ```
- **Analysis**:
  - **Trap 1**: If direct resolution fails and `track.streamUri` is still attached, step 2 returns the stale, expired URL. Recovery fails.
  - **Trap 2**: If `track.streamUri` is cleared and direct JioSaavn resolution fails (e.g. temporary network error or backend timeout), step 3 executes a wildcard cross-provider search across `'all'` providers.
  - If an Indian regional or Bollywood track on JioSaavn fails resolution, `searchAll` searches Audius, iTunes, Jamendo, and Archive.org.
  - An entirely unrelated track or a 30-second low-bitrate iTunes preview can be returned and spliced into `track.streamUri` while preserving the JioSaavn title and artist.
  - The track's duration changes, artwork may change, and the audio element plays an incorrect song.
- **Rule for Slice 1.2**: For stream recovery of an existing provider track, **cross-provider fallback matching MUST be completely disabled**. A JioSaavn track must only recover via `jiosaavn`. If recovery fails, playback must halt cleanly with an appropriate error.

---

## 8. Concurrency & Race-Condition Analysis

### Deficiency 8.1: Unprotected Async Resolution Overwriting Track Skips
- **File**: `web/src/services/player/PlaybackController.ts`
- **Lines**: 365–403
- **Severity**: Critical
- **Evidence**:
  ```typescript
  private handleError = async (errorMessage: string): Promise<void> => {
    ...
    this.isRecoveringStream = true;
    const resumePos = this.state.currentPositionMs;
    try {
      const refreshed = await this.trackResolver(currentTrack);
      if (refreshed?.streamUri && refreshed.streamUri !== currentTrack.streamUri) {
        const updatedTrack = { ...currentTrack, ...refreshed };
        this.state.currentTrack = updatedTrack;
        await this.audioEngine.load(refreshed.streamUri, true);
        if (resumePos > 1000) {
          this.audioEngine.seek(resumePos);
        }
        this.isRecoveringStream = false;
        return;
      }
    }
  ```
- **Analysis**:
  - In `loadAndPlay`, `this.currentRequestId` protects against stale loads:
    ```typescript
    const requestId = ++this.currentRequestId;
    ...
    if (this.currentRequestId !== requestId) return;
    ```
  - **`handleError` has no request ID check whatsoever.**
  - **Scenario**:
    1. Track A fails to stream. `handleError` is invoked and begins `await this.trackResolver(trackA)`. JioSaavn track resolution can take up to 15 seconds.
    2. While waiting, the user presses "Next" (`skipNext()`).
    3. `loadAndPlay(trackB)` executes. Track B begins playing normally.
    4. 8 seconds later, `trackResolver(trackA)` finishes resolving.
    5. `handleError` resumes, sets `this.state.currentTrack = updatedTrackA`, loads Track A's new stream, and begins playing Track A out loud.
    6. **Result**: The user is forcibly ripped away from Track B back to Track A.

---

### Deficiency 8.2: Disregarding User Pause State During Recovery
- **File**: `web/src/services/player/PlaybackController.ts`
- **Lines**: 390
- **Severity**: High
- **Evidence**:
  ```typescript
  await this.audioEngine.load(refreshed.streamUri, true);
  ```
- **Analysis**: `audioEngine.load(..., true)` forces `autoPlay = true`. If the user pauses playback while the error is being recovered (or if the player was already paused when the error occurred), the player resumes playback unconditionally when resolution completes, violating user intent.

---

### Deficiency 8.3: Retry Ledger Reset Flaw
- **File**: `web/src/services/player/PlaybackController.ts`
- **Lines**: 430
- **Evidence**:
  ```typescript
  private async loadAndPlay(track: Track): Promise<void> {
    this.retriedTracks.delete(track.id);
  ```
- **Analysis**: While `retriedTracks.delete(track.id)` correctly prevents a permanent blacklist for user-initiated plays, if `loadAndPlay` is called recursively during automated recovery or retry cascades, it can create an infinite loop. The retry ledger must be bound to a single recovery session per track attempt.

---

## 9. Playback-Position Preservation Analysis

### Deficiency 9.1: Audio Glitch from Unbuffered Seek Timing
- **File**: `web/src/services/player/PlaybackController.ts` & `AudioEngine.ts`
- **Lines**: `PlaybackController.ts` 390–393; `AudioEngine.ts` 251–256, 291–295
- **Severity**: High
- **Evidence**:
  ```typescript
  // PlaybackController.handleError:
  await this.audioEngine.load(refreshed.streamUri, true);
  if (resumePos > 1000) {
    this.audioEngine.seek(resumePos);
  }
  ```
  ```typescript
  // AudioEngine.load:
  this.activeAudio.src = src;
  this.activeAudio.load();
  if (autoPlay) {
    await this.play();
  }
  ```
- **Analysis**:
  1. `audioEngine.load()` assigns `src`, calls `load()`, and immediately calls `play()`.
  2. At the moment `load()` is called, `activeAudio.readyState` resets to `HAVE_NOTHING` (0).
  3. `play()` starts playback from time `0.0`.
  4. The code then calls `audioEngine.seek(resumePos)`.
  5. In many browsers (WebKit, Chromium), calling `currentTime = seconds` when `readyState < HAVE_METADATA` is ignored or reset to 0 once metadata loads.
  6. Even if seeking succeeds, the audio element plays between 50ms and 300ms of audio from the start of the track (0:00) before seeking to `resumePos`. The user hears a jarring audio pop/burst.
- **Required Behavior**:
  The audio element must be loaded muted or paused, await the `loadedmetadata` event, set `currentTime = resumePos`, and only then unmute and resume playback.

---

## 10. Slice 1.1 Compatibility Assessment

Phase 1B, Slice 1.1 implemented specific timeout and retry policies for JioSaavn across both frontend and backend:

| Layer | Configuration | Value | Source File |
| :--- | :--- | :--- | :--- |
| **Backend** | Upstream max retry attempts | **2 attempts** | `backend/src/providers/JioSaavnProvider.ts` |
| **Backend** | Upstream timeout per attempt | **7,000 ms** | `backend/src/providers/JioSaavnProvider.ts` |
| **Backend** | Upstream retry delay | **500 ms** | `backend/src/providers/JioSaavnProvider.ts` |
| **Backend** | Upstream worst-case execution budget | **14,500 ms** (7s + 0.5s + 7s) | Derived |
| **Web Client** | JioSaavn track resolution timeout | **15,000 ms** | `web/src/services/api/ApiConfig.ts` |
| **Web Client** | JioSaavn search timeout | **18,000 ms** | `web/src/services/api/ApiConfig.ts` |
| **Web Client** | Other providers default timeout | **10,000 ms** | `web/src/services/api/ApiConfig.ts` |

### Timeout Interaction & Multiplication Analysis

1. **Envelope Alignment**:
   The Web client's `jiosaavnTrackTimeoutMs` (15,000 ms) perfectly encloses the backend's maximum retry duration (14,500 ms). A track resolution request will not prematurely abort before the backend completes its second attempt.

2. **Timeout Multiplication Risk**:
   If the recovery architecture permits multiple sequential retry attempts on recovery failure:
   - Attempt 1: 15,000 ms
   - Attempt 2: 15,000 ms
   - Total wait: 30,000 ms
   A 30-second stall in the player UI is completely unacceptable to users.
   **Safeguard**: The recovery mechanism must be **strictly single-attempt**. If `BackendApiClient.getTrack` times out or fails after 15 seconds, the recovery state machine must transition directly to `RECOVERY_FAILED` and display a clear user-facing error.

3. **No Code Conflicts**:
   Slice 1.2 requires no changes to `ApiConfig.ts`, `BackendApiClient.ts`, or `JioSaavnProvider.ts`. Slice 1.1 remains untouched and fully compatible.

---

## 11. Recovery Architecture Assessment

We evaluate three potential architectural designs for stream recovery:

```
Option 1: Inside AudioEngine.ts        Option 2: Inside PlaybackController.ts   Option 3: Dedicated StreamRecoveryCoordinator
┌─────────────────────────────┐        ┌───────────────────────────────┐        ┌───────────────────────────────┐
│        AudioEngine          │        │      PlaybackController       │        │      PlaybackController       │
│ • HTML5 Audio Elements      │        │ • Player State Machine        │        │ • Player State Machine        │
│ • Web Audio API             │        │ • Queue Management            │        │ • Queue Management            │
│ • [API Calls to Backend]    │        │ • [Multi-stage recovery logic]│        │        │                      │
│ • [Track Metadata Mapping]  │        │ • [Direct HTTP probing]       │        │        ▼ Delegates            │
│   ❌ Violates Separation    │        │ • [Position restoration]      │        │ ┌───────────────────────────┐ │
└─────────────────────────────┘        │   ⚠️ High File Complexity     │        │ │ StreamRecoveryCoordinator │ │
                                       └───────────────────────────────┘        │ │ • Recovery State Machine  │ │
                                                                                │ │ • Cancellation tokens     │ │
                                                                                │ │ • Position smoothing      │ │
                                                                                │ │ • Direct provider lookup  │ │
                                                                                │ └───────────────────────────┘ │
                                                                                │   ✅ Clean & Modular          │
                                                                                └───────────────────────────────┘
```

| Evaluation Criterion | Option 1: Inside `AudioEngine` | Option 2: Inside `PlaybackController` | Option 3: Dedicated `StreamRecoveryCoordinator` |
| :--- | :--- | :--- | :--- |
| **Separation of Concerns** | **Fails**: `AudioEngine` is an audio sink. Injecting API clients and track metadata destroys modularity. | **Marginal**: Adds ~200 lines to an already dense 762-line controller. | **Passes**: Pure separation. Audio engine plays audio, controller manages playback state, coordinator handles recovery. |
| **Queue Integrity** | **Fails**: `AudioEngine` has no concept of queue, history, or repeat modes. | **Passes**: Has direct access to `QueueManager`. | **Passes**: Interacts cleanly via controller-provided interfaces. |
| **Track Identity Preservation** | **Fails**: Does not track domain `Track` models. | **Passes**: Updates state track model. | **Passes**: Guarantees identical composite ID and preserves user metadata. |
| **Playback Position Preservation** | **Marginal**: Controls HTML audio element directly, but lacks high-level player state awareness. | **Moderate**: Can capture position, but prone to race conditions without formal staging. | **Passes**: Dedicated smooth position restoration using `loadedmetadata` hooks. |
| **Concurrency & Race Safety** | **Fails**: Cannot coordinate across skip, pause, or queue reorder events. | **Moderate**: Requires manual request ID tracking scattered across multiple handlers. | **Passes**: Encapsulated state machine with dedicated `AbortController` and generation token. |
| **Testability** | **Poor**: Requires complex mocking of both Web Audio API and HTTP backends in one test. | **Moderate**: Integration tests required; hard to isolate edge cases. | **Superior**: 100% unit testable with mock audio and mock resolver. |
| **Maintainability** | **Poor** | **Moderate** | **High** |
| **Future Provider Compatibility** | **Poor** | **Moderate** | **High**: Can easily support other expiring stream providers (e.g., KuGou, NetEase). |

---

## 12. Recommended Architecture

### Verdict: Option 3 — Dedicated `StreamRecoveryCoordinator`

We recommend introducing a dedicated, lightweight module:  
`web/src/services/player/StreamRecoveryCoordinator.ts`

### Architectural Responsibilities:

1. **`AudioEngine.ts` (Remains Pure Audio Sink)**:
   - Removes the redundant CORS retry when the stream fails on an expired URL.
   - Adds a clean `loadAtPosition(src: string, positionMs: number, autoPlay: boolean): Promise<void>` method that mutes audio during load, listens for `loadedmetadata`, sets `currentTime = positionMs`, and unmutes when playback starts.

2. **`StreamRecoveryCoordinator.ts` (Specialized Recovery Engine)**:
   - Owns the recovery state machine (`READY` -> `ERROR_DETECTED` -> `RECOVERY_ELIGIBLE` -> `RESOLVING` -> `SOURCE_REPLACEMENT` -> `POSITION_RESTORATION` -> `RESUMED` / `RECOVERY_FAILED`).
   - Maintains an active recovery generation token (`recoveryId`) and an `AbortController`.
   - Strictly enforces **origin-provider resolution only** (calls `backendClient.getTrack('jiosaavn', trackId)` directly, bypassing `ProviderService`'s dangerous cross-provider fallback).
   - Bounds retries to exactly **1 attempt** per playback failure.
   - Cancels immediately if the user skips tracks, clears the queue, or pauses.

3. **`PlaybackController.ts` (Orchestrator)**:
   - Instantiates `StreamRecoveryCoordinator`.
   - On error, delegates to `coordinator.attemptRecovery(currentTrack, error, currentPositionMs, isPlaying)`.
   - Synchronizes `QueueManager` with the refreshed track when recovery succeeds.
   - Cleans up coordinator on `destroy()`.

---

## 13. Proposed Recovery State Machine

```
              ┌──────────────────────────────────────────────┐
              │                    READY                     │
              └──────────────────────┬───────────────────────┘
                                     │ User starts playback
                                     ▼
              ┌──────────────────────────────────────────────┐
              │                   PLAYING                    │
              └──────────────────────┬───────────────────────┘
                                     │ Media error occurs (code 4 or 2)
                                     ▼
              ┌──────────────────────────────────────────────┐
              │                ERROR_DETECTED                │
              └──────────────────────┬───────────────────────┘
                                     │
                                     ▼
              ┌──────────────────────────────────────────────┐
              │            CLASSIFICATION_PENDING            │
              │ • Check: Is track.provider === 'jiosaavn'?    │
              │ • Check: Has track already been retried?     │
              │ • Check: Is recovery generation token fresh? │
              └──────────────┬───────────────────────────────┘
                             │
            ┌────────────────┴────────────────┐
            │ Eligible                        │ Not Eligible / Already retried
            ▼                                 ▼
┌───────────────────────────────┐   ┌───────────────────────────────┐
│       RECOVERY_ELIGIBLE       │   │        RECOVERY_FAILED        │
└──────────────┬────────────────┘   │ • Set player status='error'   │
               │                    │ • Notify UI with user error   │
               ▼                    └───────────────────────────────┘
┌───────────────────────────────┐
│           RESOLVING           │
│ • State: isLoading=true       │
│ • Capture resumePos & wasPlay │
│ • Fetch BackendApiClient.     │
│   getTrack('jiosaavn', tId)   │
│   (Max 15,000ms timeout)      │
└──────────────┬────────────────┘
               │
        ┌──────┴──────────────────────────┐
        │ Resolution Succeeded            │ Resolution Failed / Timed out
        ▼                                 ▼
┌───────────────────────────────┐   ┌───────────────────────────────┐
│      SOURCE_REPLACEMENT       │   │        RECOVERY_FAILED        │
│ • Verify requestId is current │   └───────────────────────────────┘
│ • Update PlaybackController   │
│   and QueueManager tracks     │
│ • Load new URL muted          │
└──────────────┬────────────────┘
               │
               ▼
┌───────────────────────────────┐
│     POSITION_RESTORATION      │
│ • Await loadedmetadata event  │
│ • If resumePos > 1000: seek   │
│ • If wasPlaying: unmute & play│
│ • If wasPaused: leave paused  │
└──────────────┬────────────────┘
               │
               ▼
┌───────────────────────────────┐
│            RESUMED            │
│ • State: isPlaying=wasPlaying │
│ • State: status='playing'     │
│ • Reset isRecovering flag     │
└───────────────────────────────┘
```

### State Machine Transitions & Cancellation Rules:

1. **`READY` -> `PLAYING`**: Normal playback initiation.
2. **`PLAYING` -> `ERROR_DETECTED`**: Triggered by `onError` callback from `AudioEngine`.
3. **`ERROR_DETECTED` -> `CLASSIFICATION_PENDING`**: Verifies whether the error is eligible for recovery (must be non-user-aborted and must belong to an authenticated CDN provider like JioSaavn).
4. **`CLASSIFICATION_PENDING` -> `RECOVERY_ELIGIBLE`**: Validated that track has not already been retried in this playback attempt.
5. **`RECOVERY_ELIGIBLE` -> `RESOLVING`**: Calls `BackendApiClient.getTrack` with a bound signal.
6. **Cancellation at Any State**:
   - If user triggers `skipNext()`, `skipPrevious()`, or `playTrack()`, `currentRequestId` increments, aborting the active resolution immediately.
   - The coordinator discards the result and transitions to `READY`.
7. **`RESOLVING` -> `SOURCE_REPLACEMENT`**: Verifies generation token before touching audio element. Updates both `PlaybackController` and `QueueManager`.
8. **`SOURCE_REPLACEMENT` -> `POSITION_RESTORATION`**: Seamlessly sets position on `loadedmetadata` before unmuting.
9. **`POSITION_RESTORATION` -> `RESUMED`**: Playback continues from the exact second it stalled.

---

## 14. Proposed Safeguards Against Loops & Collisions

1. **Strict Generation Token Matching**:
   Every user action increments `currentRequestId`. If `recoveryRequestId !== this.currentRequestId`, the recovery payload is discarded immediately without state mutation.

2. **Single-Attempt Retry Ledger**:
   A `Map<string, number>` tracking the last recovered timestamp for each `track.id`. A track cannot enter recovery more than once within a 60-second window.

3. **Origin-Provider-Only Resolution**:
   No cross-provider fallback matching in `ProviderService` during stream recovery. A JioSaavn track either refreshes from JioSaavn or fails gracefully.

4. **Zero-Volume Audio Loading**:
   During `loadAtPosition`, the audio element volume is set to 0 until `seek()` confirms the position has been set, eliminating audio pops and 0:00 audio bursts.

5. **Paused-State Invariance**:
   If `wasPlaying` was `false` when the error occurred or if the user pressed pause during recovery, the restored stream remains in `paused` state.

---

## 15. Proposed Focused Implementation Slices

| Slice | Title | Planned Scope | Dependencies |
| :---: | :--- | :--- | :--- |
| **Slice 1.2** | **Web JioSaavn Stream Recovery Implementation** | • Create `StreamRecoveryCoordinator.ts`<br>• Refactor `AudioEngine.ts` to add `loadAtPosition`<br>• Wire recovery into `PlaybackController.ts` with queue synchronization<br>• Enforce origin-provider resolution only<br>• Unit test suite for recovery lifecycle | Slice 1.1 (Approved) |
| **Slice 1.3** | **Web Persistent Storage Ephemeralization** | • Update `PlaylistsRepository`, `FavoritesRepository`, `HistoryRepository` to omit or refresh `streamUri`<br>• Update `PlaybackController.persistSession` to re-resolve on restore | Slice 1.2 |
| **Slice 1.4** | **Web JioSaavn Lyrics Integration** | • Connect web `LyricsService` to backend JioSaavn lyrics proxy (`/lyrics/jiosaavn/:id`)<br>• Waterfall: LRCLIB -> JioSaavn | Phase 1A |

---

## 16. Risks, Limitations & Unresolved Questions

### Risks
1. **Upstream Rate Limiting on Rapid Recovery**: If an entire playlist of JioSaavn tracks has expired URLs and the user skips through them quickly, multiple recovery requests to JioSaavn's API could trigger HTTP 429 rate limits. (Mitigation: Single-attempt bounded timeout with immediate failure on 429).
2. **Cold Start Latency on Free-Tier Backend**: If Render backend has spun down, recovery could take 15s before failing or succeeding. The UI must clearly indicate "Refreshing audio stream..." rather than appearing frozen.

### Limitations
1. Browser HTMLMediaElement cannot distinguish between 403 (expired token) and 404 (deleted track) without an out-of-band HTTP HEAD probe. Given that HEAD requests to JioSaavn CDN might themselves fail CORS, trusting `BackendApiClient.getTrack` as the source of truth is the safest strategy.

### Unresolved Questions for Review
1. Should `PlaylistsRepository` strip `streamUri` at storage time in Slice 1.3, or should `streamUri` be kept as an opportunistic cache with Slice 1.2 handling transparent recovery?
2. Should the web mini-player display a subtle "Refreshing..." indicator in the status bar during `RESOLVING` state?

---
*End of Forensic Audit Report.*
