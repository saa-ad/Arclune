# Arclune V3 — Phase 1C, Slice 1.4: Web JioSaavn Lyrics Fallback Implementation Report

## 1. Executive Summary

Phase 1C, Slice 1.4 implements a reliable, non-intrusive plain-lyrics fallback for JioSaavn tracks in Arclune Web when the primary lyrics provider (LRCLIB) does not provide usable synchronized or plain lyrics.

Because JioSaavn's public API (`https://www.jiosaavn.com/api.php`) does not emit CORS (`Access-Control-Allow-Origin`) headers, direct browser fetches from Web clients fail immediately with browser-level CORS errors. Slice 1.4 introduces a dedicated, strictly gated proxy endpoint in the `arclune-media-adapter` backend (`localhost:8080`), integrating upstream call parsing, HTML entity decoding, newline translation, error isolation, and timeout protection. On the Web client, `LyricsService` was upgraded with strict provider validation, deterministic in-flight request deduplication, external cancellation handling, and stale-write race prevention during rapid track transitions.

All existing Slice 1.1, Slice 1.2, and Slice 1.3 protections (ephemeral stream URL handling, IndexedDB storage scrubbing, audio engine intent guards, recovery generation counter, and stream caching) remain completely preserved. Android source code, playback engine internals, audio visualizer, UI themes, and deployment scripts were untouched.

---

## 2. Exact Files Changed and Why

### Backend (`arclune-media-adapter`)

1. **`backend/src/utils/htmlEntities.ts`**
   - **Reason**: JioSaavn returns lyrics with HTML entities including named XML entities (`&quot;`, `&apos;`, `&amp;`, `&lt;`, `&gt;`), numeric decimal entities (`&#(\d+);`, e.g. `&#039;`), numeric hex entities (`&#x([0-9a-fA-F]+);`), and non-breaking space entities (`&nbsp;`).
   - **Changes**: Extended `cleanHtmlText()` regex replacements to safely unescape all decimal and hex character references into unicode characters alongside `&nbsp;`.

2. **`backend/src/providers/BaseMusicProvider.ts`**
   - **Reason**: Standardize the music provider contract for lyrics extraction across present and future providers.
   - **Changes**: Added optional `getLyrics?(trackId: string, options?: { signal?: AbortSignal; timeoutMs?: number }): Promise<string | null>;` to the `BaseMusicProvider` interface.

3. **`backend/src/providers/JioSaavnProvider.ts`**
   - **Reason**: Encapsulate JioSaavn's upstream `lyrics.getLyrics` API call, response parsing, and error semantics within the provider.
   - **Changes**:
     - Implemented `getLyrics(trackId: string, options)`.
     - Validates track IDs (must be non-empty, alphanumeric plus hyphen/underscore, length $\le 64$).
     - Constructs upstream request: `https://www.jiosaavn.com/api.php?__call=lyrics.getLyrics&lyrics_id={trackId}&ctx=web6dot0&api_version=4&_format=json&_marker=0`.
     - Utilizes `fetchWithRetry()` with 7000ms default timeout.
     - Parses JSON regardless of the `Content-Type` header (upstream frequently returns `Content-Type: text/html; charset=UTF-8` with valid JSON payload).
     - Inspects response: returns `null` if upstream responds with `status: "failure"`, empty payload, or missing/blank `lyrics` property.
     - Normalizes lyrics: converts HTML break tags (`<br\s*\/?>`) to standard `\n`, decodes HTML entities with `cleanHtmlText()`, and trims whitespace.
     - Maps upstream 404 to `null`; lets upstream 5xx and timeouts throw for upstream error translation.

4. **`backend/src/app.ts`**
   - **Reason**: Expose dedicated REST route for lyrics fallback.
   - **Changes**:
     - Registered `GET /lyrics/jiosaavn/:trackId` and `GET /lyrics/jiosaavn?lyrics_id=...` / `GET /lyrics?provider=jiosaavn&trackId=...`.
     - Validates track ID: length $\le 64$, non-empty, regex `^[a-zA-Z0-9_-]+$`; returns `HTTP 400 Bad Request` for invalid/malformed IDs.
     - Calls `jioSaavnProvider.getLyrics(trackId)`. Returns `HTTP 200 OK` with `{ provider: 'jiosaavn', lyrics }` on success, or `HTTP 404 Not Found` with `{ provider: 'jiosaavn', lyrics: null, message: 'Lyrics not found' }` if unavailable.
     - Catches upstream errors: maps `TimeoutError` to `HTTP 504 Gateway Timeout`, and upstream 5xx/network errors to `HTTP 502 Bad Gateway`.
     - Registered wildcard `GET /lyrics/:providerId/:trackId?` returning `HTTP 400 Bad Request` (`Only 'jiosaavn' lyrics fallback is currently supported`) to reject unsupported providers explicitly.

5. **`backend/src/tests/jiosaavnLyrics.test.ts`** *(New File)*
   - **Reason**: Comprehensive automated test coverage for backend provider and route semantics.
   - **Changes**: Added 14 unit and integration tests covering valid lyrics, HTML content-type resilience, failure payloads, missing fields, invalid JSON, 404s, 500s, timeouts, ID validation, route parameter parsing, and error mapping.

### Web Client (`arclune-web`)

6. **`web/src/services/api/BackendApiClient.ts`**
   - **Reason**: Provide typed HTTP client interface for calling backend lyrics routes.
   - **Changes**:
     - Added `getLyrics(providerId: string, trackId: string, signal?: AbortSignal): Promise<string | null>`.
     - Routes request to `${API_BASE_URL}/lyrics/${providerId}/${trackId}` with `signal` support and default 5000ms timeout.
     - Distinguishes genuine cancellation (`AbortError` returns `null` silently) from 404s (returns `null` cleanly) and unexpected network errors (logs warning and returns `null`).

7. **`web/src/services/lyrics/LyricsService.ts`**
   - **Reason**: Integrate the secondary fallback step into the lyrics resolution lifecycle while maintaining LRCLIB priority and protecting against race conditions.
   - **Changes**:
     - Added `LyricsFallbackClient` interface and constructor injection (`fallbackClient: LyricsFallbackClient = new BackendApiClient()`).
     - Enhanced `inFlightRequests` storage to track `{ promise: Promise<LyricsData>; controller: AbortController }`, tracking specific controllers per track.
     - Added `extractJioSaavnTrackId(track: Track): string | null` with strict validation: requires `track.provider === 'jiosaavn'` or `track.id.startsWith('jiosaavn:')`, extracts provider track ID, and asserts length $\le 64$ with alphanumeric validation. Rejects foreign providers (Jamendo, Audius, local).
     - Added `setCachedIfCurrent()` check: ensures only the active, non-superseded controller can write results into `this.cache`.
     - Updated `forceRefresh` handling: immediately aborts any prior in-flight controller for that track so obsolete operations cannot overwrite refreshed state.
     - Step E Fallback Execution: if LRCLIB returns `not_found`, `rate_limited` (429), or error, queries `fallbackClient.getLyrics('jiosaavn', jioId)`. If successful, returns `status: 'plain'`, `provider: 'jiosaavn'`. If fallback fails with genuine not found, returns `status: 'not_found'` and caches it. If fallback fails transiently, returns `status: 'not_found'` without caching. If track is not a JioSaavn track, returns LRCLIB's result directly.
     - Event listener cleanup: guarantees external abort listener is removed in a `finally` block to prevent memory leaks.

8. **`web/src/tests/JioSaavnLyricsFallback.test.ts`** *(New File)*
   - **Reason**: Complete lifecycle, ordering, and concurrency test suite for Web lyrics fallback.
   - **Changes**: Added 15 comprehensive unit tests verifying LRCLIB priority, instrumental bypass, 404 fallback, non-JioSaavn exclusion, exact track ID isolation, transient error non-caching, rate-limit recovery, external abort handling, track switching race prevention, promise deduplication, and in-flight cleanup safety.

---

## 3. Backend Route and Response Contract

### Route: `GET /lyrics/jiosaavn/:trackId` (and `GET /lyrics/jiosaavn?lyrics_id=...`)

| Parameter | Type | Validation | Behavior |
| :--- | :--- | :--- | :--- |
| `:trackId` / `lyrics_id` | string | Length $\le 64$, non-empty, regex `^[a-zA-Z0-9_-]+$` | Required. Represents the exact JioSaavn track identifier. |

### Response Contract

- **200 OK (Lyrics Found)**
  ```json
  {
    "provider": "jiosaavn",
    "lyrics": "Line 1\nLine 2\nLine 3"
  }
  ```
- **404 Not Found (Lyrics Unavailable Upstream)**
  ```json
  {
    "provider": "jiosaavn",
    "lyrics": null,
    "message": "Lyrics not found for track 8msKqEsu"
  }
  ```
- **400 Bad Request (Invalid / Malformed / Unsupported Provider)**
  ```json
  {
    "error": "Track ID must be a non-empty string under 64 characters"
  }
  ```
- **504 Gateway Timeout (Upstream Timeout)**
  ```json
  {
    "error": "Upstream lyrics request timed out"
  }
  ```
- **502 Bad Gateway (Upstream Server Error)**
  ```json
  {
    "error": "Upstream lyrics service failed"
  }
  ```

---

## 4. Upstream Parsing and Error Handling

1. **Content-Type Agnostic Parsing**:
   Upstream JioSaavn API responses return `Content-Type: text/html; charset=UTF-8` even when the body is JSON. `JioSaavnProvider.getLyrics` reads the response as text and executes `JSON.parse()`. If parsing fails, it safely handles the error and returns `null`.
2. **Failure Payload Detection**:
   When JioSaavn does not have lyrics for a track ID, it returns HTTP 200 with JSON payload `{"status":"failure","error":{"msg":"Something went wrong please try again"}}`. The parser detects `status === 'failure'` and returns `null`.
3. **HTML Newline Normalization**:
   JioSaavn encodes line breaks as `<br>` or `<br/>`. The parser converts all occurrences of `<br\s*\/?>` into standard newline characters (`\n`).
4. **HTML Entity Decoding**:
   Lyrics text contains HTML entities (such as `&#039;` for apostrophes, `&amp;` for ampersands, `&quot;` for quotes). `cleanHtmlText()` transforms numeric decimal, hex, and named entities into unicode characters.
5. **Upstream Error and Timeout Mapping**:
   Transient upstream 5xx errors and network timeouts (7000ms limit via `fetchWithRetry`) are propagated through `TimeoutError` and caught in `app.ts`, returning HTTP 504 and HTTP 502 instead of crashing or returning misleading 404s.

---

## 5. Web Fallback Ordering and Provider-ID Gating

1. **LRCLIB Precedence**:
   - Step A: In-memory cache checked.
   - Step B: Active in-flight requests deduplicated.
   - Step C: LRCLIB queried first (exact lookup followed by search lookup).
   - Step D: If LRCLIB returns `synced`, `plain`, or `instrumental`, that result is immediately returned and cached. JioSaavn is never queried.
2. **Provider Gating (`isJioSaavnTrack`)**:
   - JioSaavn fallback is strictly restricted to tracks where `track.provider === 'jiosaavn'` or `track.id.startsWith('jiosaavn:')`.
   - Tracks from Jamendo, Audius, or local media never trigger the JioSaavn fallback. This prevents ID collisions and unwanted network traffic.
3. **Exact ID Isolation**:
   - The fallback queries using the sanitized JioSaavn provider track ID (`track.providerTrackId` or stripped `id`).
   - Metadata searches (title, artist, album) are never passed to JioSaavn's track-ID endpoint, preventing spurious lookups.

---

## 6. Request Lifecycle, Deduplication, and Concurrency Protections

1. **In-Flight Request Deduplication**:
   Concurrent requests for the same track ID share the same in-flight `Promise<LyricsData>`.
2. **Controller Tracking & Stale Result Prevention (`A → B → A`)**:
   Each in-flight request tracks its own `AbortController`. When switching tracks (e.g., from Track A to Track B), `service.getLyrics(trackB)` aborts the controller for Track A.
   If the user navigates back to Track A before the first request settles (`A → B → A`), `LyricsService` detects that the prior controller was aborted, replaces it with a fresh controller, and does not return the aborted promise.
3. **Cache Mutation Protection (`setCachedIfCurrent`)**:
   Before writing a resolved result to `this.cache`, `LyricsService` verifies that the settling promise corresponds to the active in-flight controller (`this.inFlightRequests.get(trackId)?.controller === controller`). Aborted, superseded, or obsolete requests cannot corrupt the cache.
4. **Transient Error Handling**:
   Transient errors (502, 504, network dropouts) return `status: 'not_found'` to the caller but are **not** committed to `this.cache`. This allows subsequent requests or retries to fetch lyrics successfully once connectivity is restored.
5. **Resource Cleanup**:
   External `AbortSignal` listeners attached during request execution are unregistered in a `finally` block, preventing event listener memory leaks.

---

## 7. Automated Test Suite and Results

### Backend Suite (`backend/src/tests/jiosaavnLyrics.test.ts`)
14 focused tests verifying:
1. `JioSaavnProvider.getLyrics`: parses valid lyrics, replaces `<br>` with `\n`, decodes HTML entities.
2. `JioSaavnProvider.getLyrics`: parses JSON correctly despite `Content-Type: text/html`.
3. `JioSaavnProvider.getLyrics`: returns `null` when upstream returns `status: failure`.
4. `JioSaavnProvider.getLyrics`: returns `null` when `lyrics` field is missing or empty.
5. `JioSaavnProvider.getLyrics`: returns `null` when upstream body is invalid JSON.
6. `JioSaavnProvider.getLyrics`: returns `null` on upstream 404 client error.
7. `JioSaavnProvider.getLyrics`: throws on upstream 500 server error.
8. `JioSaavnProvider.getLyrics`: throws `TimeoutError` on timeout.
9. `JioSaavnProvider.getLyrics`: rejects invalid, blank, or oversized track IDs without network calls.
10. `REST App`: `GET /lyrics/jiosaavn/:trackId` returns 200 with lyrics when found.
11. `REST App`: `GET /lyrics/jiosaavn/:trackId` returns 404 when lyrics not found.
12. `REST App`: `GET /lyrics/jiosaavn` returns 400 for missing, blank, malformed, or oversized IDs.
13. `REST App`: rejects arbitrary/unsupported provider names with 400.
14. `REST App`: maps upstream timeout to 504 and upstream error to 502.

**Backend Test Result**: **40 passed, 0 failed** across all test suites (including live integration tests).

### Web Client Suite (`web/src/tests/JioSaavnLyricsFallback.test.ts`)
15 focused tests verifying:
1. LRCLIB synchronized lyrics take precedence over JioSaavn fallback.
2. LRCLIB plain lyrics take precedence when usable.
3. LRCLIB instrumental status takes precedence and bypasses fallback.
4. JioSaavn fallback runs when LRCLIB has no usable result (404 not found).
5. Non-JioSaavn tracks (e.g. Jamendo) NEVER invoke the JioSaavn fallback.
6. Passes exact JioSaavn provider track ID, never LRCLIB ID or title/artist.
7. JioSaavn failure (`null`) returns `not_found` and is not reported as successful lyrics.
8. Transient JioSaavn fallback failure (network/server error) is NOT cached as `not_found`.
9. JioSaavn fallback recovers when LRCLIB returns `rate_limited` (HTTP 429).
10. Cancellation is propagated and returns `idle` without caching.
11. Track switching aborts older track request and prevents stale results.
12. In-flight request deduplication reuses same promise for identical track.
13. `A → B → A` transition does NOT reuse aborted in-flight entry for A.
14. Older request cleanup does not delete a newer in-flight entry.
15. External abort listener is removed upon request completion.

**Web Test Result**: **398 passed, 0 failed** across all 39 test files.

---

## 8. Full Verification Summary

| Suite / Check | Command | Result |
| :--- | :--- | :--- |
| **Backend TypeScript Compilation** | `npm --prefix backend run build` | Passed (0 errors) |
| **Backend Test Suite** | `npm --prefix backend test` | Passed (40 passed, 0 failed) |
| **Web Production Build** | `npm --prefix web run build` | Passed (0 errors, Vite production bundle generated) |
| **Web Unit & Regression Suite** | `npm --prefix web test` | Passed (39 files, 398 passed, 0 failed) |
| **Focused Web Fallback Tests** | `npm --prefix web test src/tests/JioSaavnLyricsFallback.test.ts` | Passed (15 passed, 0 failed) |
| **Git Whitespace & Syntax Check** | `git diff --check` | Passed (0 issues) |

---

## 9. Known Limitations

1. **No Independent Track Identity in Upstream Lyrics Response**:
   The upstream JioSaavn `lyrics.getLyrics` endpoint returns `{ lyrics, script_tracking_url, lyrics_copyright, snippet }` without echoing back the track title, artist name, or track ID. As a result, the backend and web client cannot cross-verify whether the lyrics returned by JioSaavn match the track's metadata. Strict track-ID isolation (`extractJioSaavnTrackId`) and provider gating prevent cross-provider contamination.
2. **Plain Lyrics Only**:
   JioSaavn's `lyrics.getLyrics` API returns unsynchronized text without timestamps (`[mm:ss.xx]`). When resolved via JioSaavn fallback, the UI displays clean plain lyrics without synchronized karaoke scrolling.

---

## 10. Boundaries and Preservation Confirmation

- **Android Scope**: Zero Android files were inspected, modified, or altered.
- **Playback & AudioEngine**: AudioEngine, PlaybackController, dual-deck crossfader, and MediaSession logic were left untouched.
- **Storage & Cache**: IndexedDB schemas, TrackStorageSanitizer, IndexedDbStorageScrubber, and StreamCache policies remain intact.
- **UI & Redesign**: No visual components, layout styles, or theme tokens were altered.
- **Git State**: No commits or pushes were executed. Working tree changes remain clean and unstaged.
