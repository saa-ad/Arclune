# Arclune Web — Final Playtest Checklist

**Target:** Arclune Web v1.0 Release Candidate  
**Workspace:** `/web`  
**Hosting Environment:** Static Preview (`npm run preview` on `http://127.0.0.1:4173/` or `npm run dev`)  
**Auditor / Tester:** User (Hands-on evaluation)  
**Date:** November 2026  

---

## Instructions for Playtester

This document provides a comprehensive, hands-on playtest procedure to evaluate Arclune Web in real browser conditions before public release.
1. Start the web application:
   ```bash
   cd /home/saad/Arclune/web
   npm run preview
   # Or for development: npm run dev
   ```
2. Open your preferred browser at `http://localhost:4173/` (or `http://localhost:5173/`).
3. Work through each section sequentially, testing both Desktop and Mobile (via browser DevTools device emulation).
4. Mark each test as **[PASS]** or **[FAIL]** and note observations.

---

## 1. First Launch & Onboarding Experience

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 1.1 | **Fresh Session Launch**<br>Open app in an incognito window or clear browser IndexedDB. | Welcome Guide banner displays prominently at top of Home view with Crimson badge, description, and 3 action buttons. | [ ] PASS<br>[ ] FAIL | |
| 1.2 | **One-Click Showcase Play**<br>Click "Play Showcase" on Welcome Banner. | Audio immediately starts playing from curated demonstration tracks; player bar updates with title, artist, and waveform spectrum. | [ ] PASS<br>[ ] FAIL | |
| 1.3 | **Shortcut Cheat Sheet**<br>Inspect bottom row of Welcome Banner. | Keyboard shortcut badges (`Space`, `/`, `Shift + →`, `L`, `Q`) are clearly displayed and readable. | [ ] PASS<br>[ ] FAIL | |
| 1.4 | **Welcome Banner Dismissal**<br>Click the "X" button or "Dismiss Guide" on Welcome Banner. | Banner disappears smoothly. Reload the browser page (`F5`); verify the banner does NOT re-appear (persistent setting stored). | [ ] PASS<br>[ ] FAIL | |

---

## 2. Search & Provider Integrations

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 2.1 | **Search Navigation via `/`**<br>Press `/` key on your keyboard from Home. | View immediately transitions to Search view with search input focused and ready for typing. | [ ] PASS<br>[ ] FAIL | |
| 2.2 | **Debounced Multi-Provider Search**<br>Type a search query (e.g., "Coldplay" or "Arijit"). | Shimmer skeletons appear briefly while query debounces (350ms); tracks load concurrently from JioSaavn, Audius, and iTunes. | [ ] PASS<br>[ ] FAIL | |
| 2.3 | **Provider Source Filtering**<br>Click source filter badges: "All Providers", "Audius", "iTunes", "JioSaavn". | Result list re-filters to display only tracks originating from selected provider. | [ ] PASS<br>[ ] FAIL | |
| 2.4 | **Duration & Sorting Controls**<br>Filter by duration (`< 3m`, `3-5m`, `> 5m`) and Sort by Title or Duration. | Track list dynamically re-sorts and filters without re-fetching network requests. | [ ] PASS<br>[ ] FAIL | |
| 2.5 | **Empty Search & Clear**<br>Search for a random string (e.g., "xyzabc12345nonexistent"). | Displays "No results found" with a "Clear Search" button that restores default discovery state. | [ ] PASS<br>[ ] FAIL | |
| 2.6 | **Preview Track Indication**<br>Locate an iTunes result. | Displays distinct `Preview` badge; duration displays 30 seconds. | [ ] PASS<br>[ ] FAIL | |

---

## 3. Playback Engine & Queue Management

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 3.1 | **Track Selection & Playback**<br>Click any track row in Search or Home. | Track begins playing; Bottom Player Bar shows active artwork, title, artist, animated visualizer, and scrubbing progress bar. | [ ] PASS<br>[ ] FAIL | |
| 3.2 | **Play / Pause Toggle**<br>Click Play/Pause button or press `Space` bar. | Audio pauses immediately; icon toggles to Play. Pressing again resumes playback smoothly. | [ ] PASS<br>[ ] FAIL | |
| 3.3 | **Seeking**<br>Drag the progress scrubber or press `ArrowLeft` / `ArrowRight`. | Playhead jumps cleanly to target timestamp (+/- 5 seconds) without audio distortion or crashes. | [ ] PASS<br>[ ] FAIL | |
| 3.4 | **Track Skipping**<br>Click Next/Previous buttons or press `Shift + ArrowRight` / `Shift + ArrowLeft`. | Advances to next track in queue. Rapidly clicking Next switches tracks safely without stale loads. | [ ] PASS<br>[ ] FAIL | |
| 3.5 | **Volume & Mute**<br>Drag volume slider or press `M` key. | Volume adjusts smoothly; mute icon reflects muted state; volume level persists across page reloads. | [ ] PASS<br>[ ] FAIL | |
| 3.6 | **Shuffle & Repeat Modes**<br>Click Shuffle and Repeat icons. | Shuffle randomizes queue order; Repeat cycles between `off` -> `all` -> `one` -> `off`. State persists across reloads. | [ ] PASS<br>[ ] FAIL | |
| 3.7 | **Up Next Queue Drawer**<br>Press `Q` or click queue icon on Bottom Player Bar. | Right panel opens to "Up Next"; shows currently playing track and list of upcoming songs. | [ ] PASS<br>[ ] FAIL | |
| 3.8 | **Queue Modifications**<br>Click context menu ("...") on a search track -> "Add to Queue" or "Play Next". | Track is appended to queue or inserted right after current song. In queue drawer, click trash icon to remove. | [ ] PASS<br>[ ] FAIL | |
| 3.9 | **Clear Queue**<br>Click "Clear" in the queue header. | Upcoming queue clears; current playing song continues uninterrupted. | [ ] PASS<br>[ ] FAIL | |

---

## 4. Synchronized Lyrics Experience

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 4.1 | **Open Lyrics Panel**<br>Press `L` key or click mic icon on Bottom Player Bar. | Right panel switches to "Lyrics" tab; displays loading spinner while fetching from LRCLIB. | [ ] PASS<br>[ ] FAIL | |
| 4.2 | **Synchronized Line Highlighting**<br>Play a popular song with synchronized lyrics. | Active lyric line glows Crimson with prominent styling and automatically scrolls into view as song plays. | [ ] PASS<br>[ ] FAIL | |
| 4.3 | **Manual Scroll & Sync Button**<br>Scroll away from active lyric line. | Auto-scrolling pauses; a floating "Sync to track" pill appears. Clicking it smoothly jumps back to active line. | [ ] PASS<br>[ ] FAIL | |
| 4.4 | **Interactive Lyric Seeking**<br>Click any lyric line ahead or behind current time. | Audio playhead instantly seeks to that lyric's exact timestamp. | [ ] PASS<br>[ ] FAIL | |
| 4.5 | **Instrumental & Not Found States**<br>Play an instrumental or obscure track. | Displays clean empty state: "Instrumental Piece" or "No Lyrics Available" with a "Try Again" retry action. | [ ] PASS<br>[ ] FAIL | |

---

## 5. Music Discovery & Genre Worlds

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 5.1 | **Navigate to Discover**<br>Click "Discover" in sidebar or bottom nav. | Displays Genre Worlds grid, Audius Trending Waves, iTunes Top Charts, and Editorial Soundscapes. | [ ] PASS<br>[ ] FAIL | |
| 5.2 | **Genre World Selection**<br>Click any genre card (e.g., "Electronic", "Ambient"). | Card highlights with Crimson border; dedicated genre shelf opens below with curated and trending tracks. | [ ] PASS<br>[ ] FAIL | |
| 5.3 | **Keyboard Genre Navigation**<br>Navigate to genre cards using `Tab` and press `Enter`. | Genre activates seamlessly via keyboard alone. | [ ] PASS<br>[ ] FAIL | |
| 5.4 | **Trending Audius Catalog**<br>Play a track from "Trending Waves". | Streams community favorite directly from Audius discovery network. | [ ] PASS<br>[ ] FAIL | |

---

## 6. Favorites & Playlist Management

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 6.1 | **Like / Favorite Song**<br>Click the heart icon on any track row or in the bottom player bar. | Heart fills Crimson immediately. Navigate to "Liked Songs" in sidebar; track is present in list. | [ ] PASS<br>[ ] FAIL | |
| 6.2 | **Create New Playlist**<br>Click `+` in sidebar or "New Playlist" card in Library. | Modal opens with focus on Title input; type title and optional description; click Create. | [ ] PASS<br>[ ] FAIL | |
| 6.3 | **Add Track to Playlist**<br>Click context menu ("...") on any track -> "Add to Playlist". | Modal lists user playlists; selecting a playlist adds the track with a green checkmark confirmation. | [ ] PASS<br>[ ] FAIL | |
| 6.4 | **Playlist Detail View**<br>Click on your new playlist in Library or sidebar. | Displays custom title, description, track count, total calculated duration, and tracks table. | [ ] PASS<br>[ ] FAIL | |
| 6.5 | **Play All & Shuffle**<br>Click "Play All" or "Shuffle" on playlist detail. | Starts playback of all playlist tracks in order or randomized. | [ ] PASS<br>[ ] FAIL | |
| 6.6 | **Edit & Delete Playlist**<br>Click options ("...") on custom playlist header. | Modal allows editing title/description or deleting. System-pinned playlists cannot be deleted. | [ ] PASS<br>[ ] FAIL | |

---

## 7. OS & Browser Integration

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 7.1 | **Hardware Media Keys**<br>Press keyboard Play/Pause, Next, Previous media keys. | OS triggers corresponding action in Arclune Web via Media Session API. | [ ] PASS<br>[ ] FAIL | |
| 7.2 | **OS Notification / Lock Screen Artwork**<br>Check OS media widget (Windows, macOS, Linux, Android notification). | Shows current song title, artist, album, and high-resolution artwork thumbnail. | [ ] PASS<br>[ ] FAIL | |
| 7.3 | **Background Tab Playback**<br>Switch to another browser tab or minimize browser window. | Audio continues playing smoothly without stuttering or stopping. | [ ] PASS<br>[ ] FAIL | |
| 7.4 | **Foreground Tab Reactivation**<br>Switch back to Arclune Web tab after backgrounding. | Web Audio spectrum visualizer resumes animating immediately. | [ ] PASS<br>[ ] FAIL | |

---

## 8. Mobile & Responsive Layouts

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 8.1 | **Mobile Viewport (375x667)**<br>Open browser DevTools and switch to iPhone SE / mobile emulation. | Desktop sidebar and bottom player bar hide cleanly; mobile bottom navigation (Home, Discover, Search, Library) displays. | [ ] PASS<br>[ ] FAIL | |
| 8.2 | **Mini Player**<br>Start audio playback on mobile view. | Compact floating Mini Player docks above the bottom navigation with artwork, title, progress line, and play button. | [ ] PASS<br>[ ] FAIL | |
| 8.3 | **Fullscreen Player Modal**<br>Tap the Mini Player on mobile view. | Fullscreen Crimson atmospheric player slides up with large artwork, seeker, controls, and lyrics toggle. | [ ] PASS<br>[ ] FAIL | |
| 8.4 | **Dismiss Fullscreen Player**<br>Tap chevron-down button or press `Escape`. | Fullscreen modal slides down smoothly; mini player remains active. | [ ] PASS<br>[ ] FAIL | |
| 8.5 | **Touch Targets**<br>Tap all mobile buttons and track rows. | All interactive targets satisfy 44px+ minimum touch guidelines without misclicks. | [ ] PASS<br>[ ] FAIL | |

---

## 9. Error Recovery & Offline Integrity

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 9.1 | **Search Network Error Recovery**<br>Simulate offline mode in DevTools Network tab, perform search. | Displays clear error state with "Retry Search" button. Disable offline mode, click "Retry Search"; results populate immediately. | [ ] PASS<br>[ ] FAIL | |
| 9.2 | **Missing Stream Graceful Failure**<br>Trigger playback on an unreachable or broken audio stream. | Player bar displays inline error badge ("No audio stream available") with a "Retry" link; app does not crash. | [ ] PASS<br>[ ] FAIL | |
| 9.3 | **IndexedDB Private Mode Fallback**<br>Open in a restrictive private window where IndexedDB might be blocked. | Seamlessly falls back to in-memory storage; warning banner in Library explains session state; playback remains functional. | [ ] PASS<br>[ ] FAIL | |
| 9.4 | **Browser Refresh Persistence**<br>Add 2 favorites, 1 playlist, set volume to 50%, refresh browser (`F5`). | All favorites, custom playlists, volume, and dismissed guide state are restored exactly as configured. | [ ] PASS<br>[ ] FAIL | |

---

## 10. Visual Polish & Performance

| # | Feature / Test Procedure | Expected Behavior | Status | Observations |
|:---|:---|:---|:---:|:---|
| 10.1 | **Crimson & Graphite Aesthetic**<br>Inspect colors, borders, cards, and typography. | Colors strictly adhere to Crimson `#E11D48`, dark charcoal `#121113`, and frosted glass cards without visual regressions. | [ ] PASS<br>[ ] FAIL | |
| 10.2 | **Focus Visible Rings**<br>Press `Tab` to navigate through interface elements. | Prominent Crimson outline (`outline: 2px solid var(--color-crimson)`) clearly identifies currently focused element. | [ ] PASS<br>[ ] FAIL | |
| 10.3 | **Reduced Motion Compliance**<br>Enable `prefers-reduced-motion: reduce` in OS or browser. | Animations and transitions are instantly neutralized to instantaneous updates (`0.01ms`). | [ ] PASS<br>[ ] FAIL | |
| 10.4 | **Procedural Artwork Fallback**<br>Inspect tracks without artwork or with broken URLs. | Deterministic gradient covers generate based on song title; never shows broken image icons. | [ ] PASS<br>[ ] FAIL | |

---

## Final Playtest Sign-Off

**Date Completed:** ____________________  
**Overall Verdict:** [ ] PASSED — READY FOR PRODUCTION RELEASE  
[ ] CONDITIONAL — MINOR NON-BLOCKING ITEMS NOTED  
[ ] FAILED — BLOCKING ISSUES FOUND  

**Tester Signature / Notes:**
