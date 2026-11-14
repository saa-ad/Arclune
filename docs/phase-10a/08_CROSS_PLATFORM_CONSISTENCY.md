# ARCLUNE ANDROID — PHASE 10A
# WORKSTREAM G: CROSS-PLATFORM ARCHITECTURAL CONSISTENCY AUDIT

**Target Package:** `com.arclune.redesigned` (Native Android, Kotlin/Compose)  
**Reference Platform:** `Arclune Web` (`~/Arclune/web`, React/TypeScript/Vite)  
**Backend Platform:** `Arclune Backend Adapter` (`~/Arclune/backend`, Node/Express)  
**Investigation Date:** November 2026  
**Status:** Audit & Architecture Planning Only (No production code modified)

---

## 1. EXECUTIVE SUMMARY & OBJECTIVE

Arclune was conceived as a unified music ecosystem offering an uncompromising, offline-first, crimson-themed music experience across both Web and Android platforms.

While Arclune Web has matured into an agile, highly responsive reference implementation, Arclune Android RC 1.0.0 exhibits significant architectural divergence. Users who test both platforms encounter glaring inconsistencies in search behavior, playback latency, lyrics synchronization, and queue semantics.

This audit contrasts the two implementations subsystem by subsystem, documents the divergence points, and outlines the alignment strategy for Phase 10B.

---

## 2. CROSS-PLATFORM FEATURE MATRIX

| Subsystem / Feature | Arclune Web (`web/src`) | Arclune Android RC 1.0.0 (`app/src`) | Divergence Assessment | Alignment Priority for Phase 10B |
|---|---|---|---|---|
| **Search Scope** | Unified Online (8+ providers) + Local | Local MediaStore/Room only (`SearchScreen`) | **Severe:** Android search tab is completely cut off from online catalog | **P1 (High)** |
| **Search Debouncing** | 350 ms debounced + request cancellation | Manual job cancellation without debounce | Web is noticeably smoother and lighter on network | **P1 (High)** |
| **Search Filtering** | Duration filter (<3m, 3–5m, >5m) + Sort options | None | Web provides granular result discovery | **P2 (Medium)** |
| **Playback Latency** | **< 200 ms** (instant audio dispatch) | **6,000–10,000 ms** (sequential queue resolution + 2s fade-in) | **Critical:** Unacceptable delay on Android | **P0 (Release Blocker)** |
| **Volume Transition** | Instant start, optional 100 ms crossfade | Mandatory 2,000 ms linear fade-in | Audio inaudible for first 1.5s on Android | **P0 (Release Blocker)** |
| **Lyrics Synchronization**| Line-synced with smooth autoscroll | Buggy line sync + plain text dumping | Android drops plain text or fails on word-sync | **P0 (Release Blocker)** |
| **Lyrics Word-Sync** | Experimental TTML syllable parsing | Missing TTML parser; syllable UI unimplemented | Both need AMLL word-level TTML integration | **P0 (Release Blocker)** |
| **Discover Feed** | Streamed via Express backend adapter | 15-second semaphore bottleneck | Android blocks on slowest provider | **P1 (High)** |
| **Library Hierarchy** | Sidebar: Library / Downloads distinct | Top card shelf: Favorites & Downloads | Playlists demoted to tabs on Android | **P2 (Medium)** |
| **Color & Theme** | Locked Crimson `#7A0C16` / `#0A0A0A` | Locked Crimson `#7A0C16` / `#0A0A0A` | **Consistent:** Visual tokens and typography match | **P3 (Locked)** |

---

## 3. DEEP SUBSYSTEM COMPARISON

### 3.1 Search System Divergence

```text
ARCLUNE WEB (Unified Search Architecture):
┌────────────────┐     350ms debounce     ┌───────────────────────┐
│ Search Bar     │ ─────────────────────> │ ProviderService (API) │
└────────────────┘                        └──────────┬────────────┘
                                                     ├─► JioSaavn (300ms)
                                                     ├─► NetEase (400ms)
                                                     ├─► KuGou (350ms)
                                                     └─► Local Tracks
                                                            │
                                                            ▼
                                                   [Unified Results View]

ARCLUNE ANDROID RC 1.0.0 (Fragmented Search Architecture):
┌────────────────┐                        ┌───────────────────────┐
│ SearchScreen   │ ─────────────────────> │ SearchSongsUseCase    │
└────────────────┘                        └──────────┬────────────┘
                                                     ▼
                                           [Room DB / MediaStore ONLY]
                                           ❌ ZERO ONLINE TRACKS

┌────────────────┐                        ┌───────────────────────┐
│ DiscoverScreen │ ─────────────────────> │ SearchDiscoveryUseCase│
└────────────────┘                        └──────────┬────────────┘
                                                     ▼
                                           [15-Second Semaphore Bottleneck]
```

**Architectural Remediation:**
Phase 10B will port the unified search model from Web to Android's `SearchViewModel`, using Kotlin coroutines `Flow.debounce(300L)` and `channelFlow` progressive emission.

---

### 3.2 Playback Pipeline Divergence

- **Web Strategy:**
  Web assigns the target track URL directly to the browser HTML5 `Audio` element. When the user taps a track in a 50-song playlist, song 0 plays immediately. Surrounding songs are resolved only when the queue advances or in an idle background worker.
- **Android Defect:**
  Android's `PlaybackControllerImpl` serializes queue resolution with `playQueueMutex.withLock` and iterates through all 50 tracks sequentially over HTTP before calling `ExoPlayer.prepare()`.
- **Architectural Remediation:**
  Android must adopt the Web's lazy/immediate dispatch pattern: resolve the single tapped track first (<250 ms), pass it to ExoPlayer, and resolve the remainder of the queue in a background coroutine without holding the UI mutex.

---

### 3.3 Lyrics Pipeline Divergence

- **Web Strategy:**
  Web normalizes lyrics into `{ timeMs: number, text: string }[]`. The active line is determined by finding the highest timestamp $\le$ current playback time with an expiration window.
- **Android Defect:**
  Android has two disconnected representations: `LyricsLine` (domain model) and `SyncedLine` (presentation model). When plain lyrics are received, `lyricsStateToLines` drops them to an empty list, triggering a fallback in `PlayerScreen.kt` that dumps unformatted plain text into a vertical scroll column. Furthermore, `findActiveLineIndex` in `LyricsComponent.kt` lacks line end bounds, highlighting stale lines during instrumental breaks.
- **Architectural Remediation:**
  Adopt a unified normalized model supporting both word-level TTML timestamps and line-level LRC with strict end-boundary awareness.

---

## 4. DESIGN TOKEN & TYPOGRAPHY PARITY

Both platforms successfully share the core **Arclune Crimson Master Design Specification**:

- **Primary Crimson Accent:** `#8F1D2C` / `#7A0C16`
- **Surface Background:** `#0A0A0A` (Deep Obsidian Void)
- **Card Surface:** `#141414` with `#262626` 1dp subtle border
- **Active Lyric Glow:** Crimson glow `#FF334B` with scaled bold typography
- **Typography:** Inter / Roboto with monospace timestamps (`TabularNums`)

This visual alignment is frozen and must be preserved throughout Phase 10B.

---

## 5. SUMMARY OF PHASE 10B ALIGNMENT ACTIONS

1. **Unify Android Search**: Bring multi-provider catalog search, duration filters, and provider badges to `SearchScreen`.
2. **Harmonize Playback Latency**: Eliminate sequential queue resolution and artificial volume ramps to match Web's sub-200ms audio response.
3. **Align Lyrics Model**: Implement syllable/word-level TTML synchronization and fix the plain text dumping behavior on Android.
4. **Fix Library Navigation**: Elevate Playlists to the top curations shelf alongside Favorites, mirroring the Web's collection management.
