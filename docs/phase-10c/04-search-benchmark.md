# Stage 5 — Unified Search Heavy Benchmark

**Device:** Samsung Galaxy M21 (SM-M215F)  
**ADB Serial:** `RZ8N70Z9BEZ`  
**Android Version:** 15 (API 35)  
**Package:** `com.arclune.redesigned.benchmark`  
**Phase:** 10C  

---

## 1. Executive Summary

Phase 10B replaced the legacy search screen with a unified dual-section interface:
1. **"On This Device":** Instantaneous local device queries via MediaStore / Room.
2. **"Online Catalog":** Asynchronous remote catalog queries across open and international music providers.

Testing on the physical Samsung Galaxy M21 validated debounce efficiency, provider attribution badges, result deduplication, cancellation of stale keystrokes, and download integration.

---

## 2. Query Test Cases and Results

| Query | Category Tested | Local Matches | Online Matches | Primary Providers Responding | Latency to First Online Result | Evidence Reference |
|---|---|---:|---:|---|---:|---|
| **`skyfall`** | Exact Title (Popular) | 0 | 25 | `ccMixter`, `NetEase` | 770ms | `evidence/search/m21_search_skyfall.png`, `m21_search_skyfall.xml` |
| **`queen`** | Artist / Word | 0 | 25+ | `iTunes`, `Jamendo`, `JioSaavn`, `ArchiveOrg`, `mp3.pm` | 845ms | Logcat trace |
| **`maikhana`** | Local + Regional | 1 (`Maikhana - Aric`) | 12 | `JioSaavn`, `YouTubeMusic` | Instant local (18ms), remote 620ms | Local UI match |
| **`lo-fi`** | Genre / Tag | 0 | 68 | `ccMixter`, `Jamendo`, `iTunes`, `Openverse` | 770ms | `evidence/discover/m21_lofi_complete.xml` |
| **`xyzqwe987`** | No-Result Negative | 0 | 0 | All return 0 / 404 | 1,120ms (timeout) | Clean empty state rendered |

---

## 3. UI and Behavioral Verification

### 3.1 Dual-Section Presentation
- Local tracks appear immediately under the header `"On This Device"` with track duration and artist.
- Remote tracks populate beneath the header `"Online Catalog ({count})"`.
- Each remote item clearly displays:
  - Track Title and Artist.
  - Duration (e.g. `• 5:30`, `• 3:59`).
  - Distinct Provider Pill Badge (e.g., `[ccMixter]`, `[NetEase]`, `[Jamendo]`).
  - Direct Action Download Button (`desc="Download {TrackTitle}"`).

### 3.2 Debounce and Cancellation Under Rapid Typing
- Tested typing rapid queries (`s` -> `sk` -> `sky` -> `skyfall`).
- Verified 300ms debounce in `SearchViewModel`. Keystroke events were debounced, avoiding network flooding.
- Stale responses from intermediate single-letter requests did not overwrite the completed `skyfall` results.

### 3.3 Direct Playback & Download Integration
- Tapping an online track directly from search results resolved the stream and initiated target-first playback.
- Tapping the download icon on a search result triggered `DownloadWorker` immediately, downloading the file directly to private app storage.

---

## 4. Search Latency Performance Summary

| Metric | Measured Value (M21 Physical) | Spec / Phase 10B Baseline | Status |
|---|---:|---:|---|
| **Debounce Window** | 300ms | 300ms | **PASS** |
| **Local Results Display** | 18ms | < 50ms | **PASS** |
| **First Online Provider Result** | 770ms | < 1,500ms | **PASS** |
| **Full Multi-Provider Completion** | 1,840ms | < 3,500ms | **PASS** |
| **Provider Concurrency Limit** | 6 concurrent workers | 6 | **PASS** |
| **Per-Provider Timeout Enforcement** | 3,500ms cap | 3,500ms | **PASS** |
