# ARCLUNE V3 — PHASE 1C: SLICE 1.4
# WEB JIOSAAVN LYRICS FALLBACK — READ-ONLY FORENSIC AUDIT

> **Document Status**: COMPLETED (Read-Only Forensic Audit)  
> **Repository Baseline**: `new-arclune-redesigned` (`~/Arclune`)  
> **Investigation Date**: November 2026  
> **Author**: Antigravity Assistant (Google DeepMind)  
> **Scope**: Web Lyrics Pipeline, Android Reference Architecture, Backend Adapter Capabilities, CORS Constraints, and Fallback State Machine

---

## 1. Executive Summary

Arclune Web displays real-time synchronized and plain lyrics via a dedicated lyrics pipeline (`LyricsService.ts`, `LyricsContext.tsx`). Currently, the Web client relies exclusively on LRCLIB (`https://lrclib.net/api`) for all lyrics queries across all music providers. While LRCLIB offers extensive coverage and synchronized timestamps for western music, it frequently lacks lyrics for Indian regional, Bollywood, and catalog tracks sourced via JioSaavn.

This read-only forensic audit investigates how to reliably integrate a **JioSaavn lyrics fallback** on Web when LRCLIB yields no match, times out, or encounters errors.

### Key Forensic Discoveries

1. **Browser CORS Blocker (Critical Upstream Constraint)**:
   The upstream JioSaavn API endpoint (`https://www.jiosaavn.com/api.php?__call=lyrics.getLyrics&lyrics_id={id}&_format=json&api_version=4&ctx=web6dot0`) does **not** emit `Access-Control-Allow-Origin` headers. Direct browser `fetch()` invocations from Arclune Web (whether `localhost:5173` or production origins) are unconditionally blocked by browser Same-Origin Policy (SOP). Native Android did not experience this limitation because native OkHttp bypasses browser CORS. Therefore, a backend proxy route on the Arclune media adapter (`localhost:8080`) is **architecturally mandatory** for Web.

2. **Backend Route Gap**:
   Inspection of `backend/src/app.ts` reveals only four registered routes (`/health`, `/providers`, `/search`, `/track/:providerId/:trackId`). There is **no `/lyrics` route** currently registered. Although Android's `JioSaavnLyricsProvider.kt` attempts to query a wrapper endpoint at `http://10.0.2.2:8080/lyrics?id={trackId}`, this endpoint currently returns HTTP 404 on the backend, forcing Android to fall back to direct native OkHttp calls.

3. **Backend Provider Gap**:
   `backend/src/providers/JioSaavnProvider.ts` lists `supportedCapabilities: ProviderCapability[] = ['SEARCH', 'METADATA', 'STREAM', 'LYRICS']` and correctly detects `has_lyrics: "true"` in `more_info` during track mapping, but lacks a `getLyrics(trackId)` implementation. Neither `BaseMusicProvider.ts` nor `JioSaavnProvider.ts` provides a method to resolve lyrics.

4. **Data Format & Synchronization Asymmetry**:
   LRCLIB provides word-synced (`word_synced`) or line-synced (`synced`) lyrics, with plain text as a fallback. In contrast, JioSaavn natively provides **strictly un-synchronized plain text** formatted with HTML line-break tags (`<br>`, `<br/>`) and escaped HTML entities (`&quot;`, `&#039;`, `&amp;`, etc.).

5. **Cross-Provider Mismatch & Vacuous Identity Risk**:
   JioSaavn lyrics IDs are provider-specific numeric or alphanumeric PIDs (e.g., `aRZbUYD7`, `rjkrTnma`). Attempting JioSaavn lyrics lookups for non-JioSaavn tracks (e.g., Jamendo `jamendo:123`, Audius, or local device songs) using raw numeric IDs will query arbitrary IDs on JioSaavn and risk returning lyrics for completely unrelated songs. A strict provider identity gate (`track.provider === 'jiosaavn'`) is essential.

6. **UI Layer Readiness**:
   Both `RightPanel.tsx` and `FullscreenPlayerModal.tsx` already natively support rendering `status === 'plain'` with proper typography, line breaks, and provider attribution badges (`JIOSAAVN`). No UI redesign is required.

7. **Lifecycle & Race-Condition Protection**:
   `LyricsContext.tsx` already uses `currentTrackIdRef` to discard stale in-flight results when users switch songs. `LyricsService.ts` implements in-flight deduplication and aborts superseded track lookups. The JioSaavn fallback must bind to this same `AbortSignal` hierarchy so track changes immediately cancel pending requests across both primary and fallback tiers.

---

## 2. Existing Web Lyrics Architecture & Exact Source References

The Web lyrics architecture is divided into four distinct layers:

```mermaid
flowchart TD
    subgraph UI ["UI Layer"]
        RightPanel["RightPanel.tsx (L48, L356-465)"]
        Modal["FullscreenPlayerModal.tsx (L94, L340-395)"]
    end

    subgraph State ["State & Coordination Layer"]
        Context["LyricsContext.tsx<br>• currentTrackIdRef guard<br>• Real-time timestamp sync"]
        PlaybackContext["PlaybackContext.tsx (currentTrack, positionMs)"]
    end

    subgraph Service ["Service & Client Layer"]
        ServiceClass["LyricsService.ts<br>• Bounded Cache (max 50)<br>• In-flight Deduplication<br>• AbortController Cancellation"]
        LrcClient["LrcLibClient.ts<br>• getExact() (L23)<br>• search() (L113)<br>• pickBestCandidate() (L164)"]
        Parser["LrcParser.ts<br>• parse() (L20)<br>• findActiveLyricIndex() (L145)"]
    end

    PlaybackContext -->|currentTrack change| Context
    Context -->|getLyrics(track)| ServiceClass
    ServiceClass -->|1. getExact<br>2. exact retry<br>3. search| LrcClient
    LrcClient -->|Raw LRC / JSON| ServiceClass
    ServiceClass -->|Normalize & Parse| Parser
    ServiceClass -->|LyricsData| Context
    Context --> UI
```

### 2.1 Type Contracts
File: [`web/src/services/lyrics/LyricsTypes.ts`](file:///home/saad/Arclune/web/src/services/lyrics/LyricsTypes.ts)
- `LyricsStatus` (Lines 3–13): Discriminated union `'idle' | 'loading' | 'synced' | 'word_synced' | 'plain' | 'instrumental' | 'not_found' | 'rate_limited' | 'error'`.
- `LyricsData` (Lines 14–25): Carries `status`, `trackId`, `provider`, optional `syncedLines: SyncedLyricLine[]`, optional `plainLyrics: string`, `isInstrumental`, `errorMessage`, `fetchedAt`, `retryAttempt`, and `maxRetries`.
- `GetLyricsOptions` (Lines 27–31): Accepts `forceRefresh?: boolean`, `signal?: AbortSignal`, and `onRetry?: (attempt, maxAttempts) => void`.
- `LyricsMetadataQuery` (Lines 47–52): Metadata passed to lyrics search: `{ title, artist, album?, durationMs? }`.

### 2.2 LRCLIB Client Layer
File: [`web/src/services/lyrics/LrcLibClient.ts`](file:///home/saad/Arclune/web/src/services/lyrics/LrcLibClient.ts)
- `baseUrl`: Defaults to `'https://lrclib.net/api'` (Line 15).
- `getExact(query, signal)` (Lines 23–108):
  - Sanitizes title and artist by removing noise tags (e.g., `(feat. ...)`, `[Official Audio]`, `[Remastered]`) (Lines 28–33).
  - Sends `GET /get?track_name=...&artist_name=...&album_name=...&duration=...`.
  - Fallback on HTTP 404: Automatically strips `duration` and retries (Lines 55–67); if still 404, strips `album_name` and retries (Lines 70–82).
  - Handles rate limits: HTTP 429 throws an error with `statusCode = 429` (Lines 62–66, 88–91).
- `search(query, signal)` (Lines 113–159):
  - Sends `GET /search?track_name=...&artist_name=...`.
  - Parses candidate array and delegates to `pickBestCandidate()` (Line 151).
- `pickBestCandidate(candidates, query)` (Lines 164–227):
  - Heuristic scoring: exact title (+40) / substring title (+25), exact artist (+30) / substring artist (+15), duration proximity within ±2s (+25) / ±5s (+15) / >12s (-20), word sync bonus (+15), synced lyrics bonus (+10), instrumental bonus (+5). Minimum score threshold is 30.
- `fetchWithTimeout(url, externalSignal)` (Lines 229–267):
  - Enforces 8000ms default timeout via linked `AbortController`.
  - Distinguishes between internal timeouts (`TimeoutError`) and external aborts (`AbortError`).

### 2.3 Lyrics Service Layer
File: [`web/src/services/lyrics/LyricsService.ts`](file:///home/saad/Arclune/web/src/services/lyrics/LyricsService.ts)
- `cache`: In-memory `Map<string, LyricsData>` bounded by `maxCacheSize = 50` (Lines 8, 14, 224–232). Uses FIFO eviction of the oldest key when capacity is reached.
- `inFlightRequests`: `Map<string, Promise<LyricsData>>` (Lines 9, 68–70, 91, 97) deduplicates concurrent lookups for the identical track ID.
- `activeAbortController` / `activeTrackId` (Lines 10–11, 73–80): Cancels the active request when switching to a different track ID (`this.activeTrackId !== track.id`).
- `getLyrics(track, options)` (Lines 46–102):
  1. Checks in-memory cache (Lines 58–62).
  2. Reuses in-flight promise if available (Lines 68–70).
  3. Aborts previous track's controller if track changed (Lines 73–76).
  4. Chains caller's `externalSignal` if provided (Lines 83–88).
  5. Executes `executeFetch` with cleanup in `finally` block (Lines 93–101).
- `executeFetch(track, controller, onRetry)` (Lines 104–222):
  - Retries up to 3 attempts with exponential backoff (1500ms, 3000ms) for transient network/timeout errors (Lines 119, 192–210).
  - Cascade sequence:
    1. Step A: `client.getExact(query, signal)` (Line 130).
    2. Step B: `client.getExact({ title, artist }, signal)` if Step A returned null (Lines 137–145).
    3. Step C: `client.search(query, signal)` if Step B returned null (Lines 152–154).
  - Rate limiting (HTTP 429): Returns `status: 'rate_limited'` immediately without backoff retries (Lines 181–189).
  - Processing: `processRawResponse()` converts raw response into `word_synced`, `synced`, `plain`, `instrumental`, or `not_found` (Lines 237–306).
  - Definitive results (including `not_found`) are cached in memory (Line 168). Transient errors (`error`, `rate_limited`) are **never** cached.

### 2.4 React Context & Lifecycle Synchronization
File: [`web/src/services/lyrics/LyricsContext.tsx`](file:///home/saad/Arclune/web/src/services/lyrics/LyricsContext.tsx)
- Consumes `currentTrack` and `currentPositionMs` from `PlaybackContext` (Lines 20–22).
- `currentTrackIdRef` (Line 35): Tracks the active song ID synchronously.
- `loadLyricsForTrack(track, forceRefresh)` (Lines 45–119):
  - Sets `lyricsData` to `status: 'loading'`, `provider: 'lrclib'` (Lines 73–77).
  - Invokes `lyricsService.getLyrics(track)`.
  - Verification guard (Lines 96–97): `if (currentTrackIdRef.current === track.id)` ensures that responses arriving after a song switch are silently discarded and never overwrite new track state.
- Track change effect (Lines 122–128): Fires `loadLyricsForTrack` whenever `currentTrack.id` changes.
- Real-time timestamp synchronization (Lines 131–145): Calculates `activeLyricIndex` using `LrcParser.findActiveLyricIndex()` based on `currentPositionMs`. For plain lyrics or instrumental tracks, `activeLyricIndex` remains `-1`.

### 2.5 UI Consumers
- [`web/src/components/layout/RightPanel.tsx`](file:///home/saad/Arclune/web/src/components/layout/RightPanel.tsx):
  - Lines 361–367: Displays header label ("Word-Synced Lyrics", "Synchronized Lyrics", or "Plain Lyrics").
  - Lines 370–374: Renders provider tag pill (e.g., `JIOSAAVN` or `LRCLIB`).
  - Lines 453–460: Renders `lyricsData.plainLyrics` with `whitespace-pre-line text-sm text-arclune-text-secondary leading-relaxed select-text font-sans`.
- [`web/src/components/player/FullscreenPlayerModal.tsx`](file:///home/saad/Arclune/web/src/components/player/FullscreenPlayerModal.tsx):
  - Lines 340–348: Identical clean rendering of plain unsynchronized lyrics with pre-wrap line formatting.

---

## 3. Android Reference Implementation

Android implements multi-provider lyrics resolution in `app/src/main/java/com/arclune/data/lyrics/`.

### 3.1 JioSaavnLyricsProvider
File: [`app/src/main/java/com/arclune/data/lyrics/JioSaavnLyricsProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/lyrics/JioSaavnLyricsProvider.kt)

```kotlin
// Lines 58-62: Base URLs
const val ID = "jiosaavn"
const val DEFAULT_WRAPPER_BASE_URL = "http://10.0.2.2:8080"
const val DEFAULT_NATIVE_BASE_URL = "https://www.jiosaavn.com/api.php"
```

- **Lookup Strategy (`getLyrics`, Lines 67–86)**:
  1. Primary: Queries wrapper endpoint `http://10.0.2.2:8080/lyrics?id={providerTrackId}`.
  2. Fallback: If wrapper fails or returns 404, queries native JioSaavn API directly: `https://www.jiosaavn.com/api.php?__call=lyrics.getLyrics&lyrics_id={trackId}&_format=json&api_version=4&ctx=web6dot0`.
- **Strict Provider Gate (`search`, Lines 101–103)**:
  ```kotlin
  if (!metadata.provider.equals("jiosaavn", ignoreCase = true) &&
      !metadata.provider.equals("jio", ignoreCase = true)
  ) return emptyList()
  ```
  *Forensic Note from Android source*: "Phase 1.4: the provider gate is strict — a null/foreign provider never reaches the lyrics API. Otherwise any non-blank track id (e.g. a device song id) would query lyrics for an unrelated id, and the echoed identity would validate vacuously as the requested song."
- **Text & HTML Cleaning (`cleanLyricsText`, Lines 208–219)**:
  - Replaces `<br>`, `<br/>`, and `<br />` with standard `\n` line breaks.
  - Calls `DesDecoderUtil.decodeHtmlEntities(sanitized)` to decode standard (`&amp;`, `&quot;`, `&#039;`, `&apos;`, `&lt;`, `&gt;`, `&nbsp;`) and numeric/hex entities (`&#(\d+);`, `&#x([0-9a-fA-F]+);`).
  - Returns `LyricsState.Plain(cleanedLyrics)`.

### 3.2 Architectural Portability: Android vs. Web

| Feature / Mechanism | Android Implementation | Web Implementation Feasibility | Reason / Constraint |
| :--- | :--- | :--- | :--- |
| **Direct Upstream Call** | Native OkHttp queries `jiosaavn.com/api.php` directly | **Impossible** (Must use Backend) | Browser enforces Same-Origin Policy; JioSaavn returns no CORS headers. |
| **Wrapper Endpoint** | Calls `/lyrics?id={trackId}` | **Directly Applicable** | Backend Express proxy already handles CORS with `app.use(cors())`. |
| **Provider Gating** | Rejects if provider is not `jiosaavn` or `jio` | **Directly Applicable & Mandatory** | Prevents numeric ID collisions across providers (e.g. Jamendo, Audius). |
| **HTML Sanitization** | Regex line-breaks + `DesDecoderUtil` entity decode | **Directly Applicable** | Plain text lyrics on Web need identical `<br>` -> `\n` and entity unescaping. |
| **State Output** | `LyricsState.Plain(text)` | `LyricsData` with `status: 'plain'` | Web UI already natively renders `plain` lyrics status. |
| **Authority Guard** | Long generation token (`authorityLock`) | React `useRef` (`currentTrackIdRef`) | Discards responses from previous songs during rapid track switching. |

---

## 4. Actual Backend Implementation & Upstream Forensics

### 4.1 Route Registration
File: [`backend/src/app.ts`](file:///home/saad/Arclune/backend/src/app.ts)

The backend Express application registers only four endpoints:
```typescript
// Lines 22-93 of backend/src/app.ts:
app.get('/health', ...)                          // Service health & uptime
app.get('/providers', ...)                       // Available provider list
app.get('/search', ...)                          // Catalog search
app.get('/track/:providerId/:trackId', ...)      // Track details & refreshed streamUri
```
**Finding**: There is **no `/lyrics` route** anywhere in `backend/src/app.ts`. Android's call to `/lyrics?id={id}` currently produces:
`HTTP 404 Cannot GET /lyrics?id=...`

### 4.2 Backend Provider Interface
File: [`backend/src/providers/BaseMusicProvider.ts`](file:///home/saad/Arclune/backend/src/providers/BaseMusicProvider.ts)
```typescript
export interface BaseMusicProvider {
  readonly providerId: string;
  readonly providerName: string;
  readonly supportedCapabilities: ProviderCapability[];

  search(query: string, limit?: number): Promise<ProviderTrack[]>;
  getTrack(trackId: string): Promise<ProviderTrack | null>;
  resolveStream(trackId: string): Promise<string | null>;
}
```
**Finding**: `BaseMusicProvider` contains no `getLyrics()` declaration.

### 4.3 JioSaavnProvider Implementation
File: [`backend/src/providers/JioSaavnProvider.ts`](file:///home/saad/Arclune/backend/src/providers/JioSaavnProvider.ts)
- Line 9: `readonly supportedCapabilities: ProviderCapability[] = ['SEARCH', 'METADATA', 'STREAM', 'LYRICS'];`
- Lines 26–101: `fetchWithRetry()` implements resilient upstream fetching with a 7000ms timeout per attempt, bounded retries (max 2 attempts), 500ms backoff, and socket resource cleanup (`response.body.cancel()`).
- Lines 235–237: `if (moreInfo?.has_lyrics === 'true') { capabilities.push('LYRICS'); }`
- **Finding**: Despite declaring the `'LYRICS'` capability and identifying whether tracks have lyrics, `JioSaavnProvider.ts` does **not** implement a method to fetch or parse lyrics.

### 4.4 Upstream JioSaavn Lyrics API Forensics

Live HTTP probing of upstream endpoint `https://www.jiosaavn.com/api.php?__call=lyrics.getLyrics&lyrics_id={id}&_format=json&api_version=4&ctx=web6dot0` produced the following verified behaviors:

#### 1. CORS Verification (Direct Browser Request Failure)
```http
HTTP/2 200
content-type: text/html; charset=UTF-8
x-frame-options: DENY
cache-control: max-age=0, no-cache, no-store
content-security-policy: object-src 'none'; ...
```
**Notice**: The response contains **no `Access-Control-Allow-Origin` header**. Any browser-initiated `fetch()` from `http://localhost:5173` fails with:
`Access to fetch at 'https://www.jiosaavn.com/api.php?...' from origin 'http://localhost:5173' has been blocked by CORS policy: No 'Access-Control-Allow-Origin' header is present on the requested resource.`

#### 2. Upstream Success Payload (Track `aRZbUYD7` "Tum Hi Ho")
```json
{
  "lyrics": "Hum Tere Bin Ab Reh Nahi Sakte<br>Tere Bina Kya Wajood Mera<br>Hum Tere Bin Ab Reh Nahi Sakte<br>Tere Bina Kya Wajood Mera<br><br>Tujhse Juda Agar Ho Jayenge<br>Toh Khud Se Hi Ho Jayenge Judaa<br><br>Kyunki Tum Hi Ho, Ab Tum Hi Ho<br>Zindagi Ab Tum Hi Ho<br>Chain Bhi, Mera Dard Bhi<br>Meri Aashiqui Ab Tum Hi Ho<br><br>...",
  "script_tracking_url": "https://www.jiosaavn.com/stats.php?ev=lyrics.track?source=saavn",
  "lyrics_copyright": "Lyrics powered by JioSaavn",
  "snippet": "Tere Bina Kya Wajood Mera"
}
```

#### 3. Upstream Failure / Missing Lyrics Payload (Track `rjkrTnma` "Kesariya" where `has_lyrics: "false"`)
```json
{
  "status": "failure",
  "error": {
    "msg": "Something went wrong please try again"
  }
}
```

#### 4. HTML Entities in Lyrics
Upstream lyrics contain HTML entities such as `&quot;`, `&#039;`, `&apos;`, `&amp;`, `&lt;`, `&gt;`, and `<br>` tags that require sanitization before presentation in the UI.

---

## 5. Failure-Mode & Lifecycle Analysis

A resilient fallback pipeline must handle every combination of primary and fallback states without dropping user intent, leaking memory, or introducing race conditions.

| Failure / Scenario | Current LRCLIB Behavior | Desired Fallback Behavior | Resulting State & Provider |
| :--- | :--- | :--- | :--- |
| **LRCLIB Returns No Match (404)** | Returns `status: 'not_found'` | If `track.provider === 'jiosaavn'`, query JioSaavn fallback. If JioSaavn has lyrics, return plain lyrics. If not, return `not_found`. | `status: 'plain'` (JioSaavn) or `status: 'not_found'` (LRCLIB) |
| **LRCLIB Times Out (>8000ms)** | Retries 3x, then returns `status: 'error'` | For JioSaavn tracks, if LRCLIB times out or fails 5xx, attempt JioSaavn fallback before conceding error. | `status: 'plain'` (JioSaavn) or `status: 'error'` |
| **LRCLIB Rate Limited (HTTP 429)** | Returns `status: 'rate_limited'` immediately without retry | For JioSaavn tracks, proceed directly to JioSaavn fallback so users still get lyrics while LRCLIB is throttled. | `status: 'plain'` (JioSaavn) or `status: 'rate_limited'` |
| **Non-JioSaavn Track 404** (e.g. Jamendo, Audius) | Returns `status: 'not_found'` | **Bypass JioSaavn fallback completely**. Never query JioSaavn for non-JioSaavn tracks. | `status: 'not_found'` (LRCLIB) |
| **JioSaavn Returns `status: "failure"`** | N/A | Return definitive `status: 'not_found'`. Cache result in memory to prevent repeated futile lookups. | `status: 'not_found'` (JioSaavn) |
| **Backend Proxy Unreachable** (e.g. 500/ECONNREFUSED) | N/A | Catch error gracefully; return original LRCLIB result (`not_found` or `error`). Do not throw uncaught exceptions. | `status: 'not_found'` / `'error'` |
| **Rapid Track Switch During Fetch** | Aborts active request; `currentTrackIdRef` guard in Context | Shared `AbortController` aborts both LRCLIB and in-flight JioSaavn requests immediately. Stale promise resolves to `idle` and is discarded. | No stale overwrite; clean cancellation |
| **Force Refresh Triggered** | Bypasses cache, refetches LRCLIB | Bypasses cache, refetches LRCLIB primary, and falls back to JioSaavn if needed. | Fresh state |

---

## 6. Track Identity & Matching Risks

### 6.1 The Cross-Provider Collision Danger
In Arclune Web, different providers utilize different ID schemes:
- **JioSaavn**: Alphanumeric PIDs (e.g., `rjkrTnma`, `aRZbUYD7`) or numeric PIDs (e.g., `543210`).
- **Jamendo**: Numeric IDs (e.g., `123456`, `789012`).
- **Audius**: Base58 hashes or alphanumeric IDs.
- **Local Media / Uploads**: Arbitrary integer IDs (e.g., `1`, `42`).

If a Jamendo song has `track.providerTrackId = "123456"` and LRCLIB has no lyrics, querying JioSaavn with `lyrics_id=123456` will cause JioSaavn to interpret `123456` as its own PID. If a JioSaavn song with that numeric ID exists, JioSaavn will return the lyrics for an unrelated Hindi, Tamil, or regional song. The user would see lyrics that do not match the audio playing.

### 6.2 The Provider Identity Gate
To prevent vacuous validation and ID collision, the fallback must enforce an exact provider check:
```typescript
const isJioSaavnTrack = 
  track.provider?.toLowerCase() === 'jiosaavn' ||
  track.id.startsWith('jiosaavn:') ||
  Boolean(track.providerTrackId && track.provider?.toLowerCase() === 'jiosaavn');
```
If `!isJioSaavnTrack`, the fallback must be skipped entirely.

### 6.3 Track ID Extraction
When `isJioSaavnTrack` is true:
- Preferred ID: `track.providerTrackId` (e.g., `aRZbUYD7`).
- Fallback ID: If `track.providerTrackId` is empty but `track.id` begins with `jiosaavn:`, extract `track.id.replace(/^jiosaavn:/, '')`.
- If no valid non-empty track ID can be extracted, skip the fallback.

---

## 7. Recommended Minimal Architecture (For Implementation Phase)

The recommended architecture adds a lightweight, robust fallback path requiring **no UI changes** and preserving all existing LRCLIB capabilities.

```mermaid
sequenceDiagram
    autonumber
    participant UI as FullscreenPlayer / RightPanel
    participant Ctx as LyricsContext.tsx
    participant Svc as LyricsService.ts
    participant Lrc as LrcLibClient.ts
    participant API as BackendApiClient.ts
    participant BE as Backend (/lyrics/jiosaavn/:id)
    participant Upstream as JioSaavn API

    UI->>Ctx: Track active (e.g. jiosaavn:aRZbUYD7)
    Ctx->>Svc: getLyrics(track)
    Svc->>Lrc: 1. getExact() / search()
    Lrc-->>Svc: 404 Not Found (or 429/timeout)
    
    alt Track is NOT JioSaavn
        Svc-->>Ctx: LyricsData (status: 'not_found', provider: 'lrclib')
    else Track IS JioSaavn
        Svc->>API: getLyrics('jiosaavn', providerTrackId, signal)
        API->>BE: GET /lyrics/jiosaavn/aRZbUYD7
        BE->>Upstream: __call=lyrics.getLyrics&lyrics_id=aRZbUYD7
        Upstream-->>BE: 200 JSON { lyrics: "Hum Tere Bin...<br>..." }
        BE->>BE: Clean HTML (<br> -> \n, decode entities)
        BE-->>API: 200 JSON { lyrics: "Hum Tere Bin...\n..." }
        API-->>Svc: Cleaned plain lyrics text
        Svc->>Svc: Cache result in memory (Map)
        Svc-->>Ctx: LyricsData (status: 'plain', provider: 'jiosaavn')
    end
    
    Ctx->>UI: Update lyricsData -> Render Plain Lyrics
```

### 7.1 Backend Changes
1. **Extend `BaseMusicProvider.ts`**:
   Add optional method:
   ```typescript
   getLyrics?(trackId: string): Promise<string | null>;
   ```
2. **Implement in `JioSaavnProvider.ts`**:
   ```typescript
   async getLyrics(trackId: string): Promise<string | null> {
     if (!trackId || !trackId.trim()) return null;
     const url = new URL(this.baseUrl);
     url.searchParams.set('__call', 'lyrics.getLyrics');
     url.searchParams.set('lyrics_id', trackId.trim());
     url.searchParams.set('_format', 'json');
     url.searchParams.set('api_version', '4');
     url.searchParams.set('ctx', 'web6dot0');

     const response = await this.fetchWithRetry(url.toString());
     if (!response.ok) return null;

     const data = await response.json();
     if (data?.status === 'failure' || !data?.lyrics) return null;

     return this.cleanLyrics(data.lyrics);
   }

   private cleanLyrics(raw: string): string {
     const withNewlines = raw.replace(/<br\s*\/?>/gi, '\n');
     return cleanHtmlText(withNewlines);
   }
   ```
3. **Register Route in `backend/src/app.ts`**:
   Consistent with existing `/track/:providerId/:trackId` REST scheme:
   ```typescript
   // GET /lyrics/:providerId/:trackId
   app.get('/lyrics/:providerId/:trackId', async (req: Request, res: Response) => {
     const { providerId, trackId } = req.params;
     const provider = providerRegistry.get(providerId);
     if (!provider || typeof provider.getLyrics !== 'function') {
       res.status(404).json({ error: `Lyrics provider '${providerId}' not supported` });
       return;
     }

     try {
       const lyrics = await provider.getLyrics(trackId);
       if (!lyrics) {
         res.status(404).json({ error: `Lyrics not found for track '${trackId}'` });
         return;
       }
       res.json({ lyrics });
     } catch (err: any) {
       res.status(500).json({ error: `Failed to fetch lyrics: ${err.message}` });
     }
   });
   ```

### 7.2 Web Client Changes
1. **Extend `BackendApiClient.ts`**:
   Add method calling `/lyrics/:providerId/:trackId`:
   ```typescript
   async getLyrics(providerId: string, trackId: string, signal?: AbortSignal): Promise<string | null> {
     const url = `${this.baseUrl}/lyrics/${encodeURIComponent(providerId)}/${encodeURIComponent(trackId)}`;
     const response = await this.fetchWithTimeout(url, signal, this.timeoutMs);
     try {
       if (!response.ok) return null;
       const data = await response.json();
       return typeof data?.lyrics === 'string' ? data.lyrics : null;
     } finally {
       (response as any).cleanup?.();
     }
   }
   ```
2. **Update `LyricsService.ts`**:
   - Accept optional `backendClient?: BackendApiClient` in constructor (defaulting to singleton instance).
   - In `executeFetch()`, when LRCLIB returns `not_found`, `rate_limited`, or exhausts retries:
     ```typescript
     if (this.isEligibleForJioSaavnFallback(track)) {
       const jioLyrics = await this.fetchJioSaavnFallback(track, controller.signal);
       if (jioLyrics) {
         const result: LyricsData = {
           status: 'plain',
           trackId: track.id,
           provider: 'jiosaavn',
           plainLyrics: jioLyrics,
           fetchedAt: Date.now()
         };
         this.setCached(track.id, result);
         return result;
       }
     }
     ```
3. **UI Components**:
   - Zero modifications required. `RightPanel.tsx` and `FullscreenPlayerModal.tsx` already handle `status: 'plain'` and show `lyricsData.provider`.

---

## 8. Exact Proposed Files Likely to Change in Implementation Phase

| Component | Exact File Path | Proposed Scope of Change |
| :--- | :--- | :--- |
| **Backend Types** | `backend/src/providers/BaseMusicProvider.ts` | Add optional `getLyrics?(trackId: string): Promise<string | null>` contract. |
| **Backend Provider** | `backend/src/providers/JioSaavnProvider.ts` | Implement `getLyrics(trackId)` with upstream call, 7s timeout, and HTML tag/entity cleaning. |
| **Backend Server** | `backend/src/app.ts` | Register `GET /lyrics/:providerId/:trackId` endpoint with 404/500 error mapping and CORS support. |
| **Backend Tests** | `backend/src/tests/adapter.test.ts` | Add test cases for `/lyrics/jiosaavn/:trackId` (success, 404, error). |
| **Web API Client** | `web/src/services/api/BackendApiClient.ts` | Add `getLyrics(providerId, trackId, signal)` method. |
| **Web Lyrics Service** | `web/src/services/lyrics/LyricsService.ts` | Integrate JioSaavn fallback logic with provider gating and in-memory caching. |
| **Web Unit Tests** | `web/src/tests/LyricsService.test.ts` | Add unit tests for JioSaavn fallback (LRCLIB 404, LRCLIB 429, non-JioSaavn exclusion, cancellation). |
| **Web Regression Suite** | `web/src/tests/LyricsLifecycleRegression.test.ts` | Add end-to-end regression tests verifying stale cancellation and cache consistency. |

---

## 9. Test Coverage Requirements

The future implementation must satisfy the following targeted test suites:

### 9.1 Backend Test Cases
1. `GET /lyrics/jiosaavn/:trackId` returns 200 with `{ lyrics: "..." }` when upstream has lyrics.
2. `GET /lyrics/jiosaavn/:trackId` returns 404 when upstream returns `status: "failure"`.
3. `GET /lyrics/jiosaavn/:trackId` converts `<br>`, `<br/>`, and `<br />` to newline characters `\n`.
4. `GET /lyrics/jiosaavn/:trackId` properly unescapes HTML entities (`&quot;`, `&apos;`, `&#039;`, `&amp;`).
5. `GET /lyrics/:unsupportedProvider/:trackId` returns 404 with unsupported provider error message.
6. Upstream timeout or connection failure gracefully returns HTTP 500 without crashing the process.

### 9.2 Web LyricsService Test Cases
1. **Fallback on LRCLIB 404**: When LRCLIB returns 404 for a JioSaavn track, `LyricsService` invokes backend JioSaavn lyrics and returns `status: 'plain'`, `provider: 'jiosaavn'`.
2. **Fallback on LRCLIB 429 (Rate Limit)**: When LRCLIB returns 429 for a JioSaavn track, `LyricsService` seamlessly falls back to JioSaavn plain lyrics.
3. **Fallback on LRCLIB Timeout / 5xx**: When LRCLIB fails all retry attempts for a JioSaavn track, `LyricsService` recovers via JioSaavn fallback.
4. **Non-JioSaavn Isolation**: When LRCLIB returns 404 for a Jamendo or Audius track, `LyricsService` NEVER queries JioSaavn and returns `status: 'not_found'`.
5. **Memory Caching**: Resolved JioSaavn plain lyrics are stored in the bounded in-memory cache and served immediately on subsequent queries without hitting the network.
6. **Cancellation & Staleness**: Switching tracks while a JioSaavn fallback request is in flight triggers `AbortSignal` and discards the result without updating state.
7. **Synced Priority**: If LRCLIB provides synced lyrics for a JioSaavn track, the synced lyrics are preferred over JioSaavn's plain lyrics.

---

## 10. Risks, Unresolved Questions, and Explicit Out-of-Scope Items

### 10.1 Identified Risks & Mitigations
- **Risk**: Upstream JioSaavn rate-limiting or blocking backend IP addresses.
  - *Mitigation*: JioSaavnProvider already uses bounded retries (max 2 attempts) with backoff and 7000ms timeouts. In-memory caching on Web prevents duplicate lookups.
- **Risk**: User expectation of synchronized scrolling for plain lyrics.
  - *Mitigation*: The UI already differentiates between "Word-Synced", "Synchronized", and "Plain Lyrics" in the header subtitle. For plain lyrics, auto-scroll is disabled and manual scrolling is provided.

### 10.2 Explicit Out-of-Scope Items
- Modifying Android source code or dependencies.
- Modifying UI components (`FullscreenPlayerModal.tsx`, `RightPanel.tsx`).
- Implementing AI forced-alignment or algorithmic audio-to-text synchronization for plain text lyrics.
- Adding lyrics support for other secondary providers (NetEase, KuGou, QQ Music) in this slice.
- Modifying audio playback engines, queues, or IndexedDB schemas.

---

## 11. Conclusion & Next Steps

This forensic audit confirms that:
1. Browser CORS prevents direct Web client queries to JioSaavn's upstream lyrics endpoint.
2. A lightweight backend proxy route (`GET /lyrics/:providerId/:trackId`) with strict provider identity gating is the cleanest, most resilient solution.
3. The existing Web UI and `LyricsContext` are already 100% compatible with plain lyrics and provider badges.

**Recommendation**: Await user review of this forensic audit before proceeding with the implementation of Phase 1C, Slice 1.4.
