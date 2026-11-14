# ARCLUNE WEB — PHASE 5: SYNCHRONIZED LYRICS, ENHANCED DISCOVERY & EXTENDED SEARCH
**Report Date:** November 9, 2026  
**Repository:** `~/Arclune`  
**Branch:** `new-arclune-redesigned`  
**Workspace:** `/web`  
**Status:** Completed & Fully Verified  

---

## 1. Executive Summary

Phase 5 introduces a synchronized lyrics engine, a multi-feed discovery experience, and an extended search system to **Arclune Web**, bringing browser-based playback parity to the Android application. Implemented entirely inside `/web` without modifying Android application code or backend microservices, Phase 5 fulfills all specifications for:
1. **Real-time Synchronized Lyrics Engine (`/web/src/services/lyrics/`):** Dedicated parser, LRCLIB client, caching orchestrator, and reactive context delivering real-time highlighting and auto-scrolling with zero unnecessary React re-renders during 60Hz playback updates.
2. **Robust Track Matching & Provider Fallbacks:** Multi-stage resolution querying exact metadata matches, un-scoped fallbacks, and candidate search scoring by duration and title similarity. Gracefully handles synchronized LRC, unsynchronized plain text, instrumental tracks, missing lyrics, and network timeouts.
3. **Interactive Lyrics Presentation:** Full integration into `RightPanel.tsx` (desktop) and `FullscreenPlayerModal.tsx` (mobile). Includes smooth auto-scrolling, manual scroll detection, "Return to track" sync action, clickable lyrics seeking, and reduced-motion respect.
4. **Enhanced Discovery Experience (`DiscoverView.tsx`):** Added live community trending from Audius decentralized nodes, top global chart releases via Apple Music/iTunes chart feeds, interactive genre world explorations, and clearly labeled atmospheric editorial showcases with independent failure isolation.
5. **Extended Search Experience (`SearchView.tsx`):** Added duration filtering (< 3 min, 3–5 min, > 5 min), multi-criteria sorting (Relevance, Title A-Z, Artist A-Z, Shortest/Longest duration), quick genre discovery tags, and provider latency diagnostics.
6. **Provider Reliability & Clean Isolation:** Isolated failure domains across providers; requests can be cancelled cleanly with `AbortController` preventing race conditions or stale response overwrite.
7. **Automated Verification:** 16 test suites and 114 unit tests passing at 100% success; TypeScript strict mode passing with 0 errors; production bundle verified.

---

## 2. Initial Audit Findings & Architectural Decisions

### Provider & Lyrics Audit:
- **LRCLIB Investigation:** LRCLIB (`https://lrclib.net/api`) provides native open CORS (`access-control-allow-origin: *`) headers without requiring authentication or private API keys. It returns standard LRC formatted `syncedLyrics`, `plainLyrics`, and `instrumental` indicators.
- **Backend & Android Lyrics Providers:** Android incorporates NetEase and KuGou; however, their native endpoints enforce CORS restrictions on browser origins. Rather than exposing insecure open proxies or embedding unauthorized keys, LRCLIB was chosen as the primary browser-compatible lyrics source.
- **Discovery Capabilities:** Audius provides native `/tracks/trending` with optional `genre` filtering. Apple Music/iTunes provides public RSS top songs feeds (`https://itunes.apple.com/us/rss/topsongs/limit=X/json`) with direct 30-second AAC audio enclosures.

---

## 3. Synchronized Lyrics Engine Architecture

Built under `/web/src/services/lyrics/`:

### A. LRC Parser (`LrcParser.ts`)
- **Timestamp Parsing:** Supports standard two-digit (`[mm:ss.xx]`), three-digit (`[mm:ss.xxx]`), and single-digit milliseconds.
- **Multiple Timestamps Per Line:** Parses lines with repeated tags (e.g., `[00:10.00][00:20.00]Chorus line`) into independent chronological entries.
- **Metadata Extraction & Offset Support:** Extracts `[ar:]`, `[ti:]`, `[al:]` and applies `[offset:+/-ms]` adjustments to all timestamps.
- **Tag Stripping:** Cleans inline word-level tags (`<mm:ss.xx>`) so displayed text remains pristine.
- **Chronological Sorting & Error Tolerance:** Sorts parsed lines ascending by `timeMs`; skips malformed or garbage lines without throwing errors.
- **Active Line Binary Search:** Employs $O(\log n)$ binary search to find the active lyric line for any given millisecond timestamp.

### B. LRCLIB Client (`LrcLibClient.ts`)
- Queries `GET https://lrclib.net/api/get` with `track_name`, `artist_name`, `album_name`, and `duration`.
- Normalizes search queries by removing noisy tags (e.g., `(Remastered)`, `[Official Video]`, `(feat. ...)`).
- Candidate ranking algorithm: scores candidates by title overlap (40 pts), artist overlap (30 pts), duration proximity within $\pm 2$ to $\pm 10$ seconds (up to 25 pts), and sync availability.
- Handles AbortSignal cancellation and configurable request timeouts.

### C. Lyrics Service (`LyricsService.ts`)
- Manages an in-memory `Map<string, LyricsData>` cache.
- Manages an active `AbortController`: cancels in-flight fetches when the user skips or changes tracks, preventing stale lyric responses from overwriting current playback.
- Resolves tracks through a 3-stage waterfall:
  1. Exact metadata match (Title + Artist + Album + Duration).
  2. Broad exact match (Title + Artist).
  3. Fuzzy search query with candidate ranking.
- Normalizes raw responses into a strongly-typed discriminated union (`synced`, `plain`, `instrumental`, `not_found`, `error`, `loading`, `idle`).

### D. Lyrics Context (`LyricsContext.tsx`)
- Coordinates state between `usePlayback()` and UI components.
- **Render Throttling:** `activeLyricIndex` is memoized against a ref. Even though playback position updates continuously (100–250ms), state updates only dispatch when the active lyric line index actually changes, avoiding 60Hz re-render cascades.
- Detects manual scrolling and provides `returnToCurrentLine()` to re-sync auto-scrolling.

---

## 4. UI Presentation & Lyrics Synchronization

### RightPanel (`RightPanel.tsx`)
- **Active Line Glow:** Current line highlighted in `#E11D48` crimson with bold typography, subtle scaling (`scale-[1.03]`), and crimson accent border.
- **Smooth Auto-Scroll:** Automatically scrolls the active line into center view (`scrollIntoView({ behavior: 'smooth', block: 'center' })`).
- **Interactive Seeking:** Clicking any lyric line immediately jumps playback to that timestamp via `onSeek(line.timeMs)`.
- **Manual Scroll Detachment:** If the user scrolls manually, auto-scroll pauses and a floating `"Sync to track"` button appears at the bottom. Clicking it smoothly recenters the active line.
- **States Handled:** Dedicated UI treatments for loading skeleton, synchronized lines, plain text paragraphs, instrumental pieces, not found, and error with retry action.

### FullscreenPlayerModal (`FullscreenPlayerModal.tsx`)
- Toggleable lyrics mode on mobile viewports.
- Renders synchronized lyrics with auto-scroll and line-click seeking.

---

## 5. Enhanced Discovery Experience

In `DiscoverView.tsx`, discovery was broadened into four isolated sections:
1. **Genre Worlds Grid:** 6 curated soundscape categories. Clicking any category now activates live filtering, fetching real tracks matching that genre from Audius and iTunes with an active filter chip and clear button.
2. **Trending Waves (Live from Audius):** Live community favorites streamed directly from decentralized Audius nodes (`/tracks/trending`).
3. **Top Chart Hits (Apple Music / iTunes Previews):** Top global releases parsed from Apple Music's public RSS top songs feed with 30-second AAC previews.
4. **Atmospheric Soundscapes (Editorial Showcase):** Curated demonstration catalog clearly labeled as editorial focus music.
5. **Full Playback Integration:** All discovery tracks integrate with playback, queue management ("Play Next", "Add to Queue"), favorites ("Like"), and playlists ("Add to Playlist").

---

## 6. Extended Search Experience

In `SearchView.tsx`:
- **Duration Filter Pills:** "All", "< 3m", "3–5m", "> 5m" allowing immediate refinement of retrieved results.
- **Sort Dropdown:** Options for "Relevance", "Title (A-Z)", "Artist (A-Z)", "Duration (Shortest)", and "Duration (Longest)".
- **Genre Quick-Pills:** Quick tags ("Rock", "Electronic", "Pop", "Acoustic", "Ambient", "Classical") to instantly trigger search queries.
- **Provider Status Diagnostics:** Live indicators showing response times (ms) and track counts per provider, with failure badges if any provider is unreachable.
- **Cancellation & Stale Prevention:** In-flight network requests are aborted via `AbortController` on new keystrokes.

---

## 7. Verification & Automated Test Results

### Automated Test Suites:
- `LrcParser.test.ts`: **14/14 passed** (standard LRC, multi-timestamp, metadata, offset, word tags, sorting, malformed input, active line binary search, seek jumps)
- `LrcLibClient.test.ts`: **7/7 passed** (exact match, 404 handling, candidate scoring, duration proximity, fuzzy search)
- `LyricsService.test.ts`: **7/7 passed** (cache hit, stale request abort, instrumental detection, plain lyrics fallback, not found, error handling)
- `SearchAndDiscovery.test.ts`: **5/5 passed** (Audius genre trending, iTunes RSS charts, duration filters, multi-criteria sorting)
- Regression Suites (Phases 1–4): **81/81 passed** (AudioEngine, PlaybackController, QueueManager, IndexedDb, Repositories, Visualizer, API clients)
- **Total Test Results:** **16 test suites, 114 tests passing (100% success)**

### Type Check & Build:
- `tsc --noEmit`: **0 errors** (strict TypeScript compliance)
- `vite build`: **Clean production bundle** generated in 6.21s:
  - `dist/index.html`: 0.67 kB (gzip: 0.40 kB)
  - `dist/assets/index-DJc_fDAW.css`: 45.97 kB (gzip: 8.18 kB)
  - `dist/assets/index-CJyCmCVs.js`: 306.67 kB (gzip: 85.41 kB)

### Visual Headless Inspection:
Screenshots captured and verified at 1440x900 resolution:
1. `web/screenshots/phase5_desktop_discover.png`: Verified Genre Worlds, Audius Trending Waves, iTunes Top Charts, and Curated Showcase.
2. `web/screenshots/phase5_desktop_search.png`: Verified duration filter pills, sort dropdown, quick genre tags, and provider diagnostics.
3. `web/screenshots/phase5_desktop_lyrics.png`: Verified RightPanel synchronized lyrics with active line highlighting and track sync.

---

## 8. Preserved Application & Aesthetic Integrity

- **Visual Continuity:** Strict adherence to the Master Design Specification (Dark Crimson & Graphite palette, `#E11D48` accents, `#0F172A` surfaces, `#020617` backgrounds).
- **Zero Modifications Outside `/web`:** Backend microservice (`/backend`) and Android application (`/app`) remain untouched.

---

## 9. Readiness & Conclusion

Phase 5 completes the synchronized lyrics engine, enhanced discovery catalog, and extended search experience. Arclune Web is now a browser-based music player with catalog search, multi-provider discovery, full queue & audio engine playback, persistent IndexedDB libraries & playlists, and real-time synchronized lyrics.
