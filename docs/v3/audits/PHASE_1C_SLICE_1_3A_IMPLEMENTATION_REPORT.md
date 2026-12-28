# ARCLUNE V3 — PHASE 1C, SLICE 1.3A
# STORAGE INGRESS & EGRESS SANITIZATION — IMPLEMENTATION REPORT

> **Document Status**: COMPLETED  
> **Repository Baseline**: `new-arclune-redesigned` (`~/Arclune`)  
> **Implementation Date**: November 2026  
> **Author**: Antigravity Assistant (Google DeepMind)  
> **Scope**: Storage Ingress & Egress Sanitization (Favorites, Playlists, History, and Session Storage)

---

## 1. Executive Summary

Phase 1C, Slice 1.3A implements strict storage boundary sanitization across Arclune Web. Prior to this slice, temporary upstream CDN streaming URLs (`Track.streamUri`), particularly those from JioSaavn (`https://aac.saavncdn.com/...`), leaked into persistent browser storage layers (`IndexedDB` stores: `favorites`, `playlists`, and `history`) and `sessionStorage.arclune_playback_session`.

When these stored tracks were subsequently re-hydrated, the presence of expired `streamUri` strings bypassed dynamic stream resolution in `PlaybackController.loadAndPlay()`, resulting in immediate network failure, broken gapless preloads, and forced recovery cycles.

With Slice 1.3A:
1. **Storage Types**: Persistent models (`StoredTrack`, `HistoryTrack`, and `StoredPlaylist.tracks`) explicitly omit `streamUri` via `PersistentTrack = Omit<Track, 'streamUri'>`, preserving all permanent metadata (`id`, `title`, `artist`, `album`, `durationMs`, `artworkUrl`, `provider`, `providerTrackId`, `playbackType`, `capabilities`, `genre`) and `previewUrl`.
2. **Track Storage Sanitizer**: Implemented pure, non-mutating helpers in [TrackStorageSanitizer.ts](file:///home/saad/Arclune/web/src/services/storage/TrackStorageSanitizer.ts) (`sanitizeTrackForStorage`, `sanitizeTracksForStorage`) that strip `streamUri` without mutating input objects.
3. **Repository Ingress & Egress**:
   - [FavoritesRepository.ts](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts): Sanitizes tracks on `add()` and scrubs legacy records on `getAll()`.
   - [PlaylistsRepository.ts](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts): Sanitizes tracks on `addTrack()`, `create()`, `update()`, `removeTrack()`, `reorderTracks()`, and strips legacy `streamUri` from all returned tracks in `toPlaylistModel()`.
   - [HistoryRepository.ts](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts): Sanitizes tracks on `record()` and scrubs legacy records on `getAll()`.
4. **Playback Session Storage**: [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts) sanitizes `currentTrack`, `queue`, and `history` in `persistSession()`, and sanitizes restored tracks in the constructor upon reading `sessionStorage`.

---

## 2. Exact Modified and Created Files

| File Path | Action | Description |
| :--- | :--- | :--- |
| [web/src/services/storage/StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts) | Modified | Defined `PersistentTrack = Omit<Track, 'streamUri'>`; updated `StoredTrack`, `HistoryTrack`, and `StoredPlaylist.tracks`. |
| [web/src/services/storage/TrackStorageSanitizer.ts](file:///home/saad/Arclune/web/src/services/storage/TrackStorageSanitizer.ts) | **Created** | Implemented `sanitizeTrackForStorage()` and `sanitizeTracksForStorage()`. Non-mutating, preserves `previewUrl` and all metadata. |
| [web/src/services/storage/FavoritesRepository.ts](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts) | Modified | Added ingress sanitization to `add()` and egress sanitization to `getAll()`. |
| [web/src/services/storage/PlaylistsRepository.ts](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts) | Modified | Added ingress sanitization to `addTrack()`, `update()`, `removeTrack()`, `reorderTracks()`, and egress sanitization to `toPlaylistModel()`. |
| [web/src/services/storage/HistoryRepository.ts](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts) | Modified | Added ingress sanitization to `record()` and egress sanitization to `getAll()`. |
| [web/src/services/player/PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts) | Modified | Sanitized `currentTrack`, `queue`, and `history` in `persistSession()`; sanitized restored session tracks in constructor. |
| [web/src/tests/TrackStorageSanitizer.test.ts](file:///home/saad/Arclune/web/src/tests/TrackStorageSanitizer.test.ts) | **Created** | Focused unit tests for storage sanitizer (metadata preservation, non-mutation, array handling). |
| [web/src/tests/FavoritesRepository.test.ts](file:///home/saad/Arclune/web/src/tests/FavoritesRepository.test.ts) | Modified | Added tests verifying write omission, legacy read scrubbing, and non-mutation. |
| [web/src/tests/PlaylistsRepository.test.ts](file:///home/saad/Arclune/web/src/tests/PlaylistsRepository.test.ts) | Modified | Added tests for write omission, legacy read scrubbing, update sanitization, and track mutation protection. |
| [web/src/tests/RecentlyPlayedAndIsolation.test.ts](file:///home/saad/Arclune/web/src/tests/RecentlyPlayedAndIsolation.test.ts) | Modified | Added tests for history write omission and legacy read scrubbing. |
| [web/src/tests/PlaybackController.test.ts](file:///home/saad/Arclune/web/src/tests/PlaybackController.test.ts) | Modified | Added tests for session persistence serialization omission and session restore sanitization. |

---

## 3. Storage Type Changes

In [web/src/services/storage/StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts#L11-L35):

```typescript
/**
 * Persistent track representation that omits ephemeral transport URIs (streamUri).
 */
export type PersistentTrack = Omit<Track, 'streamUri'>;

export interface StoredTrack extends PersistentTrack {
  addedAt: number;
}

export interface HistoryTrack extends PersistentTrack {
  playedAt: number;
}

export interface StoredPlaylist {
  id: string;
  title: string;
  description: string;
  subtitle?: string;
  coverUrl?: string;
  isPinned?: boolean;
  isCurated?: boolean;
  createdAt: number;
  updatedAt: number;
  tracks: PersistentTrack[];
}
```

Because `streamUri?: string` is optional on the global `Track` interface, any `PersistentTrack` is structurally assignable to `Track`, ensuring 100% backward compatibility with consumers expecting `Track` without allowing transport tokens into storage.

---

## 4. Ingress & Egress Sanitization Implementation Details

### 4.1 TrackStorageSanitizer
- **Implementation**: [web/src/services/storage/TrackStorageSanitizer.ts](file:///home/saad/Arclune/web/src/services/storage/TrackStorageSanitizer.ts)
- **Methodology**: Uses object destructuring `const { streamUri: _omitted, ...cleanTrack } = track; return cleanTrack;`.
- **Properties**:
  - Pure function, zero side-effects.
  - Returns a new object reference; does not mutate the input track.
  - Strips the `streamUri` key entirely (`'streamUri' in cleanTrack === false`).
  - Preserves `previewUrl`, `id`, `provider`, `providerTrackId`, `title`, `artist`, `album`, `durationMs`, `artworkUrl`, `playbackType`, `capabilities`, `genre`, and custom fields (`addedAt`, `playedAt`).

### 4.2 FavoritesRepository
- **Ingress (`add`)**: Strips `streamUri` from the track before wrapping it into `StoredTrack` and writing to `this.client.put('favorites', record)`.
- **Egress (`getAll`)**: Applies `sanitizeTrackForStorage(stored)` to all records fetched from IndexedDB. Even if the database contains records created before Slice 1.3A, legacy `streamUri` properties are removed before exposing tracks to the application.

### 4.3 PlaylistsRepository
- **Ingress (`addTrack`, `create`, `update`, `removeTrack`, `reorderTracks`, seeding)**:
  - Input tracks added via `addTrack()` are sanitized.
  - Any operation modifying or rewriting playlist tracks (`update`, `removeTrack`, `reorderTracks`) passes `existing.tracks` through `sanitizeTracksForStorage()`, cleaning out legacy `streamUri` strings from disk during normal user activity.
- **Egress (`getAll`, `getById`)**: `toPlaylistModel()` passes `stored.tracks` through `sanitizeTracksForStorage()`, guaranteeing that no legacy `streamUri` can ever escape to views or players.

### 4.4 HistoryRepository
- **Ingress (`record`)**: Strips `streamUri` before saving `HistoryTrack` to IndexedDB.
- **Egress (`getAll`)**: Sanitizes records returned from IndexedDB before returning them to callers or publishing to history subscribers.

### 4.5 Playback Session Storage
- **Serialization (`persistSession`)**:
  - `session.currentTrack = sanitizeTrackForStorage(this.state.currentTrack)`
  - `session.queue = sanitizeTracksForStorage(this.queueManager.getQueue())`
  - `session.history = sanitizeTracksForStorage(this.queueManager.getHistory())`
  - `session.currentPositionMs = this.state.currentPositionMs`
  - Serialized via `window.sessionStorage.setItem('arclune_playback_session', JSON.stringify(session))`.
- **Restoration (`constructor`)**:
  - Parses session from `window.sessionStorage.getItem('arclune_playback_session')`.
  - Sanitizes `session.currentTrack` and `session.queue` before passing them to `QueueManager` and initial state.
  - Ensures previously stored session records in user browser tabs cannot inject stale `streamUri` values on startup.

---

## 5. Verification & Test Results

### 5.1 Focused Unit Test Suite

Executed:
```bash
npx --prefix web vitest run \
  src/tests/TrackStorageSanitizer.test.ts \
  src/tests/FavoritesRepository.test.ts \
  src/tests/PlaylistsRepository.test.ts \
  src/tests/RecentlyPlayedAndIsolation.test.ts \
  src/tests/PlaybackController.test.ts
```

**Results**:
- `TrackStorageSanitizer.test.ts`: 5 passed (5 tests)
- `FavoritesRepository.test.ts`: 10 passed (10 tests)
- `PlaylistsRepository.test.ts`: 18 passed (18 tests)
- `RecentlyPlayedAndIsolation.test.ts`: 16 passed (16 tests)
- `PlaybackController.test.ts`: 30 passed (30 tests)
- **Total**: 5 test files, 79 tests passed (100% pass rate).

### 5.2 Required Test Coverage Checklist

| # | Requirement | Status | Test Location |
| :--- | :--- | :--- | :--- |
| 1 | Favorites writes omit `streamUri` | Verified | `FavoritesRepository.test.ts:119` |
| 2 | Favorites reads remove legacy `streamUri` | Verified | `FavoritesRepository.test.ts:133` |
| 3 | Playlist writes omit `streamUri` | Verified | `PlaylistsRepository.test.ts:275` |
| 4 | Playlist reads remove legacy `streamUri` from every track | Verified | `PlaylistsRepository.test.ts:297` |
| 5 | Unrelated playlist updates do not reintroduce legacy URLs | Verified | `PlaylistsRepository.test.ts:326` |
| 6 | History writes omit `streamUri` | Verified | `RecentlyPlayedAndIsolation.test.ts:128` |
| 7 | History reads remove legacy `streamUri` | Verified | `RecentlyPlayedAndIsolation.test.ts:149` |
| 8 | Session serialization does not contain `streamUri` | Verified | `PlaybackController.test.ts:850` |
| 9 | Session restoration removes legacy `streamUri` from current track, queue, history | Verified | `PlaybackController.test.ts:909` |
| 10 | `previewUrl` and all other metadata remain intact | Verified | `TrackStorageSanitizer.test.ts:33`, `FavoritesRepository.test.ts:148` |
| 11 | Sanitization does not mutate original input objects | Verified | `TrackStorageSanitizer.test.ts:47`, `FavoritesRepository.test.ts:159` |

### 5.3 Full Web Test Suite

Executed:
```bash
npm --prefix web test
```
**Results**:
- **Test Files**: 34 passed (34 files)
- **Tests**: 323 passed (323 tests)
- **Duration**: 47.45s

### 5.4 Production Web Build & Formatting

Executed:
```bash
npm --prefix web run build
git diff --check
```
**Results**:
- TypeScript type-checking: Passed with 0 errors.
- Vite production bundling: Built in 13.55s with 0 errors (`dist/index.html`, `dist/assets/index-DvYRlct1.js`).
- `git diff --check`: Clean, zero whitespace or formatting issues.

---

## 6. Strict Scope Boundaries & Confirmation

The following components were intentionally untouched in Slice 1.3A, adhering strictly to the phase boundary:
- **`PlaybackController.loadAndPlay()` & `preloadUpcomingTrack()`**: Untouched (scheduled for Slice 1.3B).
- **Stream URL TTL & In-Memory Cache Eviction**: Untouched (scheduled for Slice 1.3B).
- **Session Restored Position Reset on Idle Resume**: Untouched (scheduled for Slice 1.3B).
- **IndexedDB Schema Version & Async Storage Scrubber**: Untouched (scheduled for Slice 1.3C).
- **AudioEngine & QueueManager**: Untouched.
- **Backend / Providers / Android / UI**: Untouched.
- **Git Repository**: No commits or pushes made.

---

## 7. Remaining Limitations & Next Steps

1. **Resolution on Restored Tracks (Slice 1.3B)**:
   Because stored tracks and restored session tracks now correctly lack `streamUri`, `PlaybackController.loadAndPlay()` and `preloadUpcomingTrack()` must handle dynamic stream resolution cleanly without regressions.
2. **In-Memory Cache Freshness (Slice 1.3B)**:
   `PlaybackController.preResolvedTracks` remains an unbounded in-memory cache without TTL; Slice 1.3B will add a 10-minute TTL to prevent stale URLs from surviving in long-running browser tabs.
3. **Database Disk Cleanup (Slice 1.3C)**:
   While egress sanitization guarantees legacy records cannot deliver `streamUri` to callers, the raw IndexedDB records created prior to Slice 1.3A still retain the obsolete property on disk until rewritten. Slice 1.3C will provide an idempotent background scrubber.
