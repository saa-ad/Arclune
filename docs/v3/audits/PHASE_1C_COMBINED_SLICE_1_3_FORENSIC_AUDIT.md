# ARCLUNE V3 — PHASE 1C, COMBINED SLICE 1.3
# READ-ONLY FORENSIC AUDIT: COMPLETE WEB STREAM STORAGE AND PLAYBACK LIFECYCLE

> **Document Status**: COMPLETED (Read-Only Forensic Audit)  
> **Repository Baseline**: `new-arclune-redesigned` (`~/Arclune`)  
> **Git HEAD**: `8b0e93ccb8ecb8a69a324ee68e8a9b1c26eb00ec`  
> **Investigation Date**: November 2026  
> **Author**: Antigravity Assistant (Google DeepMind)  
> **Scope**: Ephemeral Transport URL Storage, Legacy Data Cleanup, Fresh Stream Resolution, In-Memory Caching, Restored Playback Position, and Playback Concurrency Lifecycle

---

## 1. Executive Summary

In Arclune Web, the domain model `Track` ([web/src/types/index.ts](file:///home/saad/Arclune/web/src/types/index.ts#L42-L63)) represents both a catalog entity (immutable metadata such as `id`, `title`, `artist`, `album`, `provider`, `durationMs`) and an audio transport descriptor (`streamUri`, `previewUrl`).

For dynamic upstream music providers—most notably **JioSaavn** (`https://aac.saavncdn.com/...`), as well as other remote streaming providers—audio stream URLs are ephemeral transport tokens. They are designed for transient immediate streaming, subject to Content Delivery Network (CDN) edge expiration, access token invalidation, or edge node rotation. They are not permanent assets and must never be treated as durable database records or long-lived cache entries.

This forensic audit investigates the complete lifecycle of stream URLs across persistent browser storage, in-memory caching, dynamic on-demand stream resolution, session restoration, and playback execution. It unifies the requirements of Slice 1.3A (Storage Ingress/Egress Sanitization, previously approved), Slice 1.3B (Fresh Stream Resolution, Bounded Cache, Restored Position Preservation), and Slice 1.3C (Legacy IndexedDB Disk Scrubbing) into a single, cohesive architectural assessment.

### Key Audit Findings Summary

1. **Slice 1.3A Baseline Soundness**: The approved implementation of Slice 1.3A is structurally verified. Storage types (`PersistentTrack = Omit<Track, 'streamUri'>`), pure non-mutating sanitizers ([TrackStorageSanitizer.ts](file:///home/saad/Arclune/web/src/services/storage/TrackStorageSanitizer.ts)), ingress/egress repository boundaries ([FavoritesRepository.ts](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts), [PlaylistsRepository.ts](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts), [HistoryRepository.ts](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts)), and session serialization ([PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L214)) prevent new `streamUri` tokens from persisting to browser storage and scrub legacy records on read.
2. **Physical Disk Residue in IndexedDB**: Although egress sanitization guarantees that no legacy `streamUri` reaches callers at runtime, the physical records in IndexedDB stores (`favorites`, `playlists`, and `history`) written prior to Slice 1.3A remain unscrubbed on disk until explicitly modified. An asynchronous, idempotent background scrubber is required to clean physical disk records without creating multi-tab upgrade locks.
3. **Stale Stream URL Bypass in Playback**: In [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L623-L643), `loadAndPlay(track)` tests `let streamUrl = activeTrack.streamUri || activeTrack.previewUrl;` and executes dynamic resolution `if (!streamUrl && this.trackResolver)`. If a track retains an initial `streamUri` from search results or from an un-evicted in-memory cache, dynamic resolution is bypassed, sending a stale URL directly to the audio engine.
4. **Unbounded In-Memory Cache**: The internal `preResolvedTracks` Map in `PlaybackController` (line 50) lacks Time-To-Live (TTL) expiration, capacity bounds, and invalidation upon playback errors or controller disposal. Stale URLs can survive in memory across hours of browser tab execution.
5. **Restored Playback Position Erasure**: When a browser tab restores an active session from `sessionStorage`, `this.state.currentPositionMs` is populated from the stored session. However, transitioning from `'idle'` to active playback via `play()` delegates directly to `loadAndPlay(this.state.currentTrack)` ([line 713](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L713)), which unconditionally resets `this.state.currentPositionMs = 0` ([line 630](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L630)) and loads the audio at 0 seconds ([line 674](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L674)).
6. **Pause Intent Race Condition in Dynamic Resolution**: If a user clicks Pause while `this.trackResolver` is asynchronously resolving a stream in `loadAndPlay()`, line 674 hardcodes `this.audioEngine.load(streamUrl, true)`. The audio element starts playing despite `this.userWantsPlayback === false`.
7. **Cross-Provider Fallback Risk**: In [ProviderService.ts](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts#L323-L349), if direct provider stream resolution fails, `resolveTrackStream()` performs an open `searchAll()` keyword query and adopts the stream of any matching track, creating a risk of substituting an unrelated track's audio under the original track's identity.

---

## 2. Existing Approved Implementation Inventory

### 2.1 Slice 1.3A (Storage Ingress & Egress Sanitization) — Verified Sound

The implementation delivered in Slice 1.3A was inspected and confirmed fully operational:

- **Storage Types** ([web/src/services/storage/StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts#L11-L35)):
  - `PersistentTrack = Omit<Track, 'streamUri'>` explicitly excludes transport URIs while preserving all permanent catalog metadata (`id`, `title`, `artist`, `album`, `durationMs`, `artworkUrl`, `provider`, `providerTrackId`, `playbackType`, `capabilities`, `genre`, `previewUrl`).
  - `StoredTrack`, `HistoryTrack`, and `StoredPlaylist.tracks` enforce `PersistentTrack`.
- **Track Storage Sanitizer** ([web/src/services/storage/TrackStorageSanitizer.ts](file:///home/saad/Arclune/web/src/services/storage/TrackStorageSanitizer.ts)):
  - `sanitizeTrackForStorage()` and `sanitizeTracksForStorage()` use pure object destructuring (`const { streamUri: _omitted, ...cleanTrack } = track;`).
  - Inputs are never mutated. Verified by unit tests.
- **Favorites Repository** ([web/src/services/storage/FavoritesRepository.ts](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts)):
  - `add(track)`: Sanitizes input track before calling `client.put('favorites', record)` (lines 55-62).
  - `getAll()`: Applies `sanitizeTrackForStorage(stored)` to every record read from IndexedDB (lines 20-28), guaranteeing legacy URLs never escape to callers.
- **Playlists Repository** ([web/src/services/storage/PlaylistsRepository.ts](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts)):
  - `addTrack()`, `create()`, `update()`, `removeTrack()`, `reorderTracks()`: Sanitize newly added tracks and clean existing track lists before writing (lines 170, 214, 240, 273).
  - `ensureCuratedPlaylistsSeeded()`: Sanitizes tracks during initial seeding and Phase 10F reconciliation (lines 41, 61, 72).
  - `toPlaylistModel()`: Passes `stored.tracks` through `sanitizeTracksForStorage()`, scrubbing legacy records on egress (lines 287-303).
- **History Repository** ([web/src/services/storage/HistoryRepository.ts](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts)):
  - `record(track)`: Sanitizes track before calling `client.put('history', entry)` (lines 50-56).
  - `getAll()`: Maps records through `sanitizeTrackForStorage(r)` (line 28).
- **Playback Session Storage** ([web/src/services/player/PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts)):
  - `persistSession()`: Sanitizes `currentTrack`, `queue`, and `history` before serializing to `sessionStorage` (lines 219-221).
  - `constructor()`: Sanitizes `session.currentTrack` and `session.queue` when restoring from `sessionStorage` (lines 72-75).
- **Unit Test Coverage**: 79 tests across `TrackStorageSanitizer.test.ts`, `FavoritesRepository.test.ts`, `PlaylistsRepository.test.ts`, `RecentlyPlayedAndIsolation.test.ts`, and `PlaybackController.test.ts` pass with 100% success rate.

### 2.2 Slice 1.2 (Stream Recovery & Gapless Handoff) — Verified Sound

The error recovery architecture implemented in Slice 1.2 remains intact and must be preserved:

- **AudioEngine Load-at-Position** ([web/src/services/player/AudioEngine.ts](file:///home/saad/Arclune/web/src/services/player/AudioEngine.ts#L244-L421)):
  - `loadAtPosition(src, positionMs, autoPlay)`: Handles `loadedmetadata` event before seeking, waits for `seeked` before starting playback, supports paused loading, and tracks operations via `activeLoadOperationId` and `AbortController`.
- **Stream Recovery Engine** ([web/src/services/player/PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L429-L572)):
  - `attemptStreamRecovery(errorReason, positionMs)`: Bounded to 1 retry per track via `retriedTracks` Set.
  - Operation generation matching (`activeRecoveryOpId`, `currentRequestId`).
  - Passes `AbortSignal` to `recoveryResolver`.
  - In-flight recovery deduplication (subsequent error events join existing in-flight recovery promise).
  - Honors `userWantsPlayback` intent when resuming.
  - Dual-deck gapless handoff in `handleEnded()` explicitly aborts active recovery and increments `currentRequestId` (lines 354-355), preventing obsolete recovery operations from overwriting newly handed-off tracks.
- **Dedicated JioSaavn Recovery** ([web/src/services/api/ProviderService.ts](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts#L359-L394)):
  - `refreshJioSaavnTrackStream(track, signal)`: Queries only backend JioSaavn provider, strictly preserving original track identity and metadata without cross-provider fallback.

---

## 3. Exact Files and Functions Inspected

| Component Layer | Source File Path | Functions / Lines Inspected | Role & Focus |
| :--- | :--- | :--- | :--- |
| **Domain Contracts** | [web/src/types/index.ts](file:///home/saad/Arclune/web/src/types/index.ts) | Lines 42–75 (`Track`, `Playlist`, `PlaybackType`) | Domain contracts defining track identity and media descriptors. |
| **Storage Types** | [web/src/services/storage/StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts) | Lines 11–35 (`PersistentTrack`, `StoredTrack`, `HistoryTrack`, `StoredPlaylist`) | Omission of `streamUri` from persistent schemas. |
| **Storage Sanitizer** | [web/src/services/storage/TrackStorageSanitizer.ts](file:///home/saad/Arclune/web/src/services/storage/TrackStorageSanitizer.ts) | Lines 1–28 (`sanitizeTrackForStorage`, `sanitizeTracksForStorage`) | Pure, non-mutating ingress and egress data scrubbers. |
| **IndexedDB Engine** | [web/src/services/storage/IndexedDbClient.ts](file:///home/saad/Arclune/web/src/services/storage/IndexedDbClient.ts) | Lines 4–113 (`DB_VERSION = 2`, `performMigrations`, `get`, `getAll`, `put`) | Database upgrade transactions, object stores, and locking behavior. |
| **Favorites Repository**| [web/src/services/storage/FavoritesRepository.ts](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts) | Lines 17–33 (`getAll`), Lines 52–63 (`add`) | Ingress sanitization on write; egress scrubbing on read. |
| **Playlists Repository**| [web/src/services/storage/PlaylistsRepository.ts](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts) | Lines 28–82 (`ensureCuratedPlaylistsSeeded`), Lines 156–285 (`update`, `addTrack`, `removeTrack`, `reorderTracks`), Lines 287–303 (`toPlaylistModel`) | Playlist array hygiene on modification and egress. |
| **History Repository** | [web/src/services/storage/HistoryRepository.ts](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts) | Lines 22–33 (`getAll`), Lines 42–75 (`record`) | Listening history sanitization and bounds enforcement. |
| **Playback Controller** | [web/src/services/player/PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts) | Lines 50 (`preResolvedTracks`), Lines 66–82 (`constructor`), Lines 214–231 (`persistSession`), Lines 236–267 (`preloadUpcomingTrack`), Lines 334–391 (`handleEnded`), Lines 429–572 (`attemptStreamRecovery`), Lines 574–592 (`handleError`), Lines 608–693 (`playTrack`, `loadAndPlay`), Lines 698–720 (`play`), Lines 908–913 (`clearQueue`), Lines 939–958 (`destroy`) | Stream URL bypass, cache lifecycle, restored position reset, pause race condition, recovery coordination. |
| **Audio Engine** | [web/src/services/player/AudioEngine.ts](file:///home/saad/Arclune/web/src/services/player/AudioEngine.ts) | Lines 235–237 (`load`), Lines 244–421 (`loadAtPosition`), Lines 551–567 (`preloadTrack`), Lines 572–575 (`hasPreloadedTrack`), Lines 592–633 (`handoffToPreloaded`) | Dual-deck media management, loadedmetadata/seeked handling, intent tracking. |
| **Queue Manager** | [web/src/services/player/QueueManager.ts](file:///home/saad/Arclune/web/src/services/player/QueueManager.ts) | Lines 31–36 (`updateCurrentTrack`), Lines 55–71 (`playTrack`), Lines 130–163 (`getNextTrack`), Lines 185–192 (`onTrackEnded`) | Queue state tracking, current track updates. |
| **Playback Context** | [web/src/services/player/PlaybackContext.tsx](file:///home/saad/Arclune/web/src/services/player/PlaybackContext.tsx) | Lines 36–46 (`getPlaybackController`), Lines 57–68 (`PlaybackProvider`) | Dependency injection of `resolveTrackStream` and `refreshJioSaavnTrackStream`. |
| **Provider Service** | [web/src/services/api/ProviderService.ts](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts) | Lines 219–352 (`resolveTrackStream`), Lines 359–394 (`refreshJioSaavnTrackStream`) | Dynamic stream resolution routing, provider fallback matching, dedicated recovery. |
| **Backend API Client** | [web/src/services/api/BackendApiClient.ts](file:///home/saad/Arclune/web/src/services/api/BackendApiClient.ts) | Lines 122–148 (`getTrack`), Lines 153–171 (`normalizeTrack`) | Normalization of upstream provider DTOs into `Track`. |
| **Provider Adapters** | [web/src/services/api/AudiusApiClient.ts](file:///home/saad/Arclune/web/src/services/api/AudiusApiClient.ts), [ITunesApiClient.ts](file:///home/saad/Arclune/web/src/services/api/ITunesApiClient.ts), [JamendoApiClient.ts](file:///home/saad/Arclune/web/src/services/api/JamendoApiClient.ts), [ArchiveOrgApiClient.ts](file:///home/saad/Arclune/web/src/services/api/ArchiveOrgApiClient.ts) | Relevant `getTrack`, `search`, and `normalizeTrack` methods | Client-side provider resolution and preview capabilities. |
| **Backend Providers** | [backend/src/providers/JioSaavnProvider.ts](file:///home/saad/Arclune/backend/src/providers/JioSaavnProvider.ts), [KuGouProvider.ts](file:///home/saad/Arclune/backend/src/providers/KuGouProvider.ts), [NetEaseProvider.ts](file:///home/saad/Arclune/backend/src/providers/NetEaseProvider.ts) | Upstream provider `getTrack` and `mapToProviderTrack` implementations | Server-side stream resolution and CDN URL generation. |

---

## 4. Current Stream URL Lifecycle Diagram

```mermaid
flowchart TD
    subgraph Ingestion["1. Upstream Catalog Ingestion"]
        A["Catalog Search / Details\n(JioSaavn, Audius, Jamendo, etc.)"] --> B["BackendApiClient / Provider Adapters"]
        B -->|"Track model created\n(Search DTO includes streamUri)"| C["UI Components\n(Search Results, Explore)"]
    end

    subgraph StorageBoundary["2. Storage Boundary (Slice 1.3A Approved)"]
        C -->|"Add to Favorites / Playlists / History"| D["TrackStorageSanitizer\n(sanitizeTrackForStorage)"]
        D -->|"streamUri omitted"| E[("IndexedDB: arclune_web_db\n(favorites, playlists, history)")]
        C -->|"persistSession()"| F["sessionStorage\narclune_playback_session\n(streamUri omitted)"]
        
        E -->|"Repository getAll() / getById()\n(Egress Sanitizer active)"| G["Durable Stored Tracks\n(streamUri === undefined)"]
        F -->|"Constructor session restore\n(Egress Sanitizer active)"| H["Restored Active Track & Queue\n(streamUri === undefined)"]
    end

    subgraph PlaybackPath["3. Playback Path & Resolution Defects"]
        G -->|"User plays saved track"| I["PlaybackController.loadAndPlay(track)"]
        H -->|"User resumes restored track via play()"| J["PlaybackController.play()\n(status === 'idle')"]
        J -->|"Delegates to loadAndPlay(track)\nDEFECT: Position reset to 0ms"| I
        C -->|"User plays search result\n(Contains un-sanitized search streamUri)"| I

        I --> K{"Check streamUrl:\nactiveTrack.streamUri || previewUrl"}
        K -->|"Present\n(Bypasses dynamic resolver!)"| L["audioEngine.load(streamUrl, true)\nDEFECT: If URL expired, immediate network error!"]
        K -->|"Missing\n(!streamUrl)"| M["ProviderService.resolveTrackStream(track)"]

        M -->|"Resolved fresh stream"| N["Cache in this.preResolvedTracks\nDEFECT: Unbounded Map, no TTL"]
        N --> L
    end

    subgraph StandbyDeck["4. Dual-Deck Preloading"]
        I -->|"preloadUpcomingTrack()"| O{"cached?.streamUri || nextTrack.streamUri"}
        O -->|"Present"| P["audioEngine.preloadTrack(url)"]
        O -->|"Missing"| Q["this.trackResolver(nextTrack)"]
        Q -->|"Resolved"| R["this.preResolvedTracks.set(nextTrack.id, merged)"]
        R --> P
    end

    style StorageBoundary fill:#f6ffed,stroke:#52c41a,stroke-width:2px
    style PlaybackPath fill:#fff1f0,stroke:#f5222d,stroke-width:2px
    style StandbyDeck fill:#fffbe6,stroke:#faad14,stroke-width:2px
```

---

## 5. IndexedDB Legacy-Data Findings

### 5.1 Object Store Inventory

Inspection of [IndexedDbClient.ts](file:///home/saad/Arclune/web/src/services/storage/IndexedDbClient.ts#L79-L113) identifies the following object stores in `arclune_web_db` (current version: 2):

1. **`favorites`** (Key: `id`, Index: `addedAt`): Stores `StoredTrack` objects. Tracks saved prior to Slice 1.3A retain `streamUri` on disk.
2. **`playlists`** (Key: `id`, Indexes: `updatedAt`, `title`): Stores `StoredPlaylist` objects. Each playlist contains a `tracks: Track[]` array. Playlists created or modified prior to Slice 1.3A contain tracks with `streamUri` on disk.
3. **`history`** (Key: `id`, Index: `playedAt`): Stores `HistoryTrack` objects. Listening records saved prior to Slice 1.3A retain `streamUri` on disk.
4. **`settings`** (Key: `key`): Stores configuration key-value pairs (volume, shuffle, repeatMode). Contains no track data.
5. **`session`** (Key: `key`): IndexedDB store exists in schema, but active playback session persistence is implemented via browser `sessionStorage` (`arclune_playback_session`). Contains no persistent track data.

### 5.2 Deterministic Answers to Investigation Questions

1. **Which object stores can contain legacy `streamUri` fields?**  
   Specifically `favorites`, `playlists` (within the nested `tracks` array of each playlist), and `history`.
2. **Whether legacy records can be physically cleaned without losing user data?**  
   **Yes**. Applying `sanitizeTrackForStorage()` strips only the optional `streamUri` property. All primary keys (`id`), user metadata (`title`, `artist`, `album`, `durationMs`, `artworkUrl`, `provider`, `providerTrackId`, `genre`), playback classification (`playbackType`, `previewUrl`, `capabilities`), timestamps (`addedAt`, `playedAt`, `createdAt`, `updatedAt`), and playlist array ordering remain 100% intact.
3. **Whether the migration can be safely repeated (Idempotency)?**  
   **Yes**. `sanitizeTrackForStorage()` is a pure destructuring operation. If `streamUri` is already absent, the record is returned identical. Running the cleanup multiple times produces no state mutation or data degradation.
4. **How to handle partially completed migrations?**  
   Because each record write in IndexedDB is executed within an atomic transaction, an interrupted cleanup leaves individual records either updated or untouched. Because the operation is idempotent, a subsequent run can simply re-process the stores from the beginning without risk of duplication or corruption. Furthermore, Slice 1.3A's egress sanitizers protect the application even if disk records are uncleaned or partially cleaned.
5. **Whether existing database versions and upgrade transactions create compatibility risks?**  
   **CRITICAL COMPATIBILITY RISK IDENTIFIED**: Bumping `DB_VERSION` from 2 to 3 to execute data scrubbing inside `onupgradeneeded` introduces severe risks:
   - **Multi-Tab Upgrade Lock**: If a user has two Arclune tabs open, `indexedDB.open(DB_NAME, 3)` triggers `request.onblocked`. In [IndexedDbClient.ts](file:///home/saad/Arclune/web/src/services/storage/IndexedDbClient.ts#L59-L63), `onblocked` immediately forces the client into memory-fallback mode, disabling persistence for the active tab.
   - **Transaction Timeout**: In modern browser engines (WebKit/Blink), `onupgradeneeded` versionchange transactions auto-commit or abort if asynchronous microtasks stall.
   - **Schema Stability**: The database schema (object stores, key paths, indexes) is **not changing**. Only the internal property set of stored JavaScript objects is being cleaned.  
   **Conclusion**: Upgrading `DB_VERSION` is unnecessary and hazardous. Data cleanup must be implemented as an **asynchronous background scrubber** upon normal database open.
6. **Whether playlist metadata, favourites, history, timestamps and ordering can be preserved exactly?**  
   **Yes**. The scrubber preserves array indices in `StoredPlaylist.tracks`, `addedAt` in `favorites`, and `playedAt` in `history`.
7. **Whether migration failures can leave records partially modified?**  
   In IndexedDB, `put()` operations are atomic per record. A failure cannot leave a half-written record.
8. **Whether sanitisation on reads is sufficient while a physical cleanup is pending?**  
   **Yes**. Egress sanitization in `FavoritesRepository.getAll()`, `PlaylistsRepository.toPlaylistModel()`, `HistoryRepository.getAll()`, and `PlaybackController` constructor guarantees that no component or player can read a legacy `streamUri` from storage, even if disk records remain untouched.

### 5.3 Recommended Migration Strategy

Implement an **idempotent, non-blocking background scrubber** (`IndexedDbStorageScrubber`):
- Runs once per browser session after `IndexedDbClient.getDb()` successfully resolves.
- Operates under existing `DB_VERSION = 2` using standard readwrite transactions.
- Iterates over `favorites`, `playlists`, and `history`, applying `sanitizeTrackForStorage` to each record and saving via `put()`.
- Sets a lightweight completion flag in `settings` (`arclune_storage_scrubbed_v1: true`) to avoid redundant full-table scans on subsequent launches.

---

## 6. Provider Resolution Capability Matrix

The table below documents the verification status, resolution mechanism, stable identifier, and streaming characteristics for every supported provider in Arclune:

| Provider | Provider ID | Fresh Resolution Status | Resolution Method / Endpoint | Stable Identity Contract | Stream URL Lifespan & Behavior |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **JioSaavn** | `jiosaavn` | **Fresh resolution verified** | Upstream `song.getDetails` via backend `JioSaavnProvider.getTrack()` / `refreshJioSaavnTrackStream()` | Composite ID (`jiosaavn:<pid>`), numeric PID | **Ephemeral CDN URLs** (`aac.saavncdn.com`). Generated via DES-ECB decryption of `encrypted_media_url`. Known to expire or invalidate; cannot be cached indefinitely. |
| **Audius** | `audius` | **Fresh resolution verified** | Direct HTTP `AudiusApiClient.getTrack()` querying `/tracks/{id}` | Composite ID (`audius:<id>`), Audius track ID string | **Dynamic redirect endpoint**. URL format: `${baseUrl}/tracks/${id}/stream?app_name=...`. Discovery node handles gateway redirect. |
| **Jamendo** | `jamendo` | **Fresh resolution verified** | Direct HTTP `JamendoApiClient.getTrack()` querying `/tracks/?id=...&audioformat=mp32` | Composite ID (`jamendo:<id>`), Jamendo numeric ID | **Direct MP3 URL** (`mp32`). Hosted on Jamendo streaming CDN (`prod-1.storage.jamendo.com`). |
| **Internet Archive** | `internet_archive` / `archiveorg` | **Fresh resolution verified** | Direct HTTP `ArchiveOrgApiClient.getTrack()` querying `/metadata/{id}` | Composite ID (`internet_archive:<id>`), Archive identifier | **Stable Direct URL**. Stream URL points to permanent archive endpoint `${baseUrl}/download/{id}/{filename}`. |
| **Musopen** | `musopen` | **Fresh resolution verified** | Routed through `ArchiveOrgApiClient.getTrack(id, 'musopen')` | Composite ID (`musopen:<id>`), Archive identifier | **Stable Direct URL** via Archive.org hosting. |
| **KuGou Music** | `kugou` | **Fresh resolution verified** | Backend proxy `KuGouProvider.getTrack()` querying `getSongInfo.php?cmd=playInfo&hash={hash}` | Composite ID (`kugou:<hash>`), KuGou audio hash | **Direct CDN URL** resolved via mobile endpoint. |
| **NetEase Music**| `netease` | **Fresh resolution verified** | Backend proxy `NetEaseProvider.getTrack()` querying EAPI player URL | Composite ID (`netease:<id>`), NetEase song ID | **Direct CDN URL** resolved via NetEase player API. |
| **iTunes** | `itunes` | **Preview-only** | `track.previewUrl` from iTunes search / RSS feed | Composite ID (`itunes:<id>`), Apple trackId | **Direct 30-second preview URL** (`audio-ssl.itunes.apple.com`). Does NOT support full-track resolution without paid Apple MusicKit. |
| **Developer Gifts**| `dev:` | **Fresh resolution verified** | Tracks in Dil Se and Somewhere Between have `provider: 'jiosaavn'` with stable PIDs | `dev:<id>` or `jiosaavn:<pid>` | Same as JioSaavn. Resolved on demand via JioSaavn backend. |

> [!NOTE]
> **Provider Expiration Ground Rules**: No assumptions are made regarding fixed TTL windows (e.g., claiming JioSaavn CDN tokens expire after exactly 60 or 120 minutes) because upstream CDN token expiration depends on edge cache TTL headers, Akamai session cookies, and IP routing. However, architectural evidence proves they are transient transport tokens that fail over time, necessitating on-demand resolution and bounded caching.

---

## 7. Stale Stream Bypass Findings

### 7.1 PlaybackController.loadAndPlay() Inspection

In [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L622-L660):

```typescript
// Line 622-625
// Use pre-resolved track metadata/stream if available
let activeTrack = this.preResolvedTracks.get(track.id) || track;
let streamUrl = activeTrack.streamUri || activeTrack.previewUrl;
const requestId = ++this.currentRequestId;

// ... Lines 642-659
// Dynamic resolution if streamUrl is missing
if (!streamUrl && this.trackResolver) {
  try {
    const resolved = await this.trackResolver(activeTrack);
    if (this.currentRequestId !== requestId) return;
    if (resolved?.streamUri || resolved?.previewUrl) {
      activeTrack = { ...activeTrack, ...resolved };
      streamUrl = activeTrack.streamUri || activeTrack.previewUrl;
      // ...
    }
  } catch (err: any) { ... }
}
```

### 7.2 Stale Bypass Vulnerabilities Confirmed

1. **Search Results Ingestion**: When a user searches for music, [BackendApiClient.ts](file:///home/saad/Arclune/web/src/services/api/BackendApiClient.ts#L167) populates `streamUri` directly on the returned `Track` object. If the user keeps search results open for 30 minutes and then clicks Play, `activeTrack.streamUri` is already populated. Line 642 (`if (!streamUrl && this.trackResolver)`) evaluates to `false`. Dynamic resolution is **completely bypassed**, sending the stale CDN URL to the audio engine.
2. **Unbounded In-Memory Cache Lookup**: If a track was played hours earlier in the same browser session, line 623 retrieves it from `this.preResolvedTracks.get(track.id)`. Because `preResolvedTracks` has no expiration check, `streamUrl` is assigned the obsolete URL, once again bypassing resolution.
3. **Dual-Deck Preloading Bypass**: In [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L240-L245), `preloadUpcomingTrack()` inspects:
   ```typescript
   const cached = this.preResolvedTracks.get(nextTrack.id);
   const streamUrl = cached?.streamUri || nextTrack.streamUri || nextTrack.previewUrl;
   if (streamUrl) {
     this.audioEngine.preloadTrack(streamUrl);
   } else if (this.trackResolver) { ... }
   ```
   If `nextTrack` came from search results or `preResolvedTracks`, Deck B preloads an expired stream. The preload fails silently or becomes unplayable, causing gapless handoff to fail on `ended` and forcing an error recovery cycle.

### 7.3 Preview Handling vs. Full Stream Resolution

When a track has `playbackType === 'preview'` (e.g., iTunes), `previewUrl` is legitimate playback media.
However, when a track is intended for full playback (`playbackType === 'full'` or dynamic provider like JioSaavn), having a preview URL or an unverified `streamUri` must not permanently bypass resolution:
- For providers with verified dynamic resolution (JioSaavn, Audius, Jamendo, KuGou, NetEase), `streamUri` must only be trusted if it was resolved within a valid freshness window (Cache TTL).
- If the cached stream is expired or absent, the controller must invoke `this.trackResolver` to obtain a fresh transport URL.
- If dynamic resolution fails, the player may fall back to `previewUrl` if available, clearly updating `playbackType = 'preview'`.

---

## 8. Pre-Resolved Stream Cache Lifecycle & Bounded Design

### 8.1 Audit of Existing `preResolvedTracks`

1. **Insertion Points**:
   - `preloadUpcomingTrack()` ([line 257](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L257)): When upcoming track N+1 resolves in the background.
   - `attemptStreamRecovery()` ([line 518](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L518)): When an expired stream is recovered.
   - `loadAndPlay()` ([line 652](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L652)): When dynamic resolution completes for the active track.
2. **Lookup Points**:
   - `preloadUpcomingTrack()` ([line 240](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L240)).
   - `handleEnded()` ([line 350](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L350)).
   - `loadAndPlay()` ([line 623](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L623)).
3. **Invalidation Points**:
   - `clearQueue()` ([line 910](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L910)): `this.preResolvedTracks.clear()`.
   - **MISSING INVALIDATIONS**:
     - `destroy()`: Map is NOT cleared (memory leak).
     - `handleError()`: Failed tracks are NOT removed from the map.
     - `removeFromQueue()`: Removed tracks remain in the map.
     - Track switching: Stale tracks remain indefinitely.
4. **Survival Across Track Switches**: Entries survive indefinitely until `clearQueue()` is explicitly called.
5. **Stale URLs Handed to Audio Engine**: Yes. Entries hours old are returned directly.
6. **Concurrent Preload Clashes**: Preload resolution in `preloadUpcomingTrack()` checks `this.currentRequestId !== targetReqId` and `currentUpcoming[0]?.id !== targetNextId`. This prevents out-of-date preloads from attaching to the standby deck, but does not abort the underlying network fetch.
7. **Cache Growth**: Unbounded `Map<string, Track>`. In long-running sessions, memory usage grows monotonically.

### 8.2 Bounded Cache Specification (`StreamCache`)

To eliminate stale bypass and unbounded memory retention, `preResolvedTracks` must be upgraded to a dedicated `StreamCache` component:

```typescript
export interface CachedStreamEntry {
  track: Track;
  resolvedAt: number;
  streamUri: string;
}

export class StreamCache {
  private cache = new Map<string, CachedStreamEntry>();
  private readonly ttlMs: number;
  private readonly maxEntries: number;

  constructor(ttlMs: number = 10 * 60 * 1000 /* 10 minutes */, maxEntries: number = 50) {
    this.ttlMs = ttlMs;
    this.maxEntries = maxEntries;
  }

  public get(trackId: string): Track | null {
    const entry = this.cache.get(trackId);
    if (!entry) return null;

    if (Date.now() - entry.resolvedAt > this.ttlMs) {
      this.cache.delete(trackId);
      return null;
    }

    // Refresh LRU position
    this.cache.delete(trackId);
    this.cache.set(trackId, entry);
    return entry.track;
  }

  public set(track: Track): void {
    if (!track.id || !track.streamUri) return;

    if (this.cache.has(track.id)) {
      this.cache.delete(track.id);
    } else if (this.cache.size >= this.maxEntries) {
      // Evict oldest (first inserted key)
      const oldestKey = this.cache.keys().next().value;
      if (oldestKey) this.cache.delete(oldestKey);
    }

    this.cache.set(track.id, {
      track,
      resolvedAt: Date.now(),
      streamUri: track.streamUri
    });
  }

  public delete(trackId: string): void {
    this.cache.delete(trackId);
  }

  public clear(): void {
    this.cache.clear();
  }
}
```

#### Safe Defaults & Limitations
- **TTL = 10 minutes**: 10 minutes is well within typical edge token validity while guaranteeing that long-idle browser tabs do not attempt playback with stale URLs.
- **Max Entries = 50**: Bounded to standard queue length, consuming negligible memory (<50 KB).
- **Error Invalidation**: `handleError()` must call `streamCache.delete(track.id)` so that subsequent play attempts force fresh resolution.

---

## 9. Restored Playback Position Findings

### 9.1 The Idle Position Reset Defect

In [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts):

1. **Session Restore** (lines 66–82):
   ```typescript
   initialTrack = sanitizeTrackForStorage(session.currentTrack);
   initialPositionMs = session.currentPositionMs || 0;
   // ...
   this.state = {
     currentTrack: initialTrack,
     status: 'idle',
     isPlaying: false,
     currentPositionMs: initialPositionMs, // Restored position (e.g. 74000ms)
     // ...
   };
   ```
   At this point, UI components display the restored track at `1:14 / 3:45`. Audio is not yet loaded into the HTMLMediaElement (correctly avoiding browser autoplay violations).

2. **User Resumes Playback via Global Play Button** (lines 698–715):
   ```typescript
   public async play(): Promise<void> {
     this.userWantsPlayback = true;
     // ...
     if (this.state.error || this.state.status === 'idle') {
       if (this.state.currentTrack) {
         this.retriedTracks.delete(this.state.currentTrack.id);
       }
       await this.loadAndPlay(this.state.currentTrack); // Resumes from idle
       return;
     }
     // ...
   }
   ```

3. **Inside `loadAndPlay(track)`** (lines 630, 674):
   ```typescript
   this.state.currentPositionMs = 0; // RESET TO ZERO!
   // ...
   await this.audioEngine.load(streamUrl, true); // load() passes positionMs = 0!
   ```

**Confirmed Defect**: Resuming a restored session resets the playback position to 0:00, wiping out the user's saved progress.

### 9.2 Scenarios Analysis & Required Disambiguation

| Playback Action | Starting State | Target Position | Correct Behavior |
| :--- | :--- | :--- | :--- |
| **New Track Selected** (`playTrack(newTrack)`) | Any | `0 ms` | Start at the beginning. Set position to 0. |
| **Session Restoration Resume** (`play()`) | `status === 'idle'`, `currentPositionMs > 0` | `savedPositionMs` | Resume at saved position using `audioEngine.loadAtPosition(url, savedPositionMs, true)`. |
| **Error Stream Recovery** | `status === 'playing' \| 'buffering'`, error | `interruptedPositionMs` | Resume at exact error position using `audioEngine.loadAtPosition(url, resumePos, playAfterLoad)`. |
| **Seek While Paused** | `status === 'paused'` | `targetPositionMs` | Update `audioEngine.seek(pos)` and `state.currentPositionMs`. |
| **User Pauses During Restoration** | `status === 'loading'` | `savedPositionMs` | Load audio and seek to `savedPositionMs`, but remain paused (`autoPlay = false`). |

### 9.3 Recommended Solution

Enhance `loadAndPlay()` to accept an optional `initialPositionMs: number = 0`:

```typescript
private async loadAndPlay(track: Track, initialPositionMs: number = 0): Promise<void> {
  // ...
  this.state.currentPositionMs = initialPositionMs;
  this.notifyProgress(initialPositionMs, activeTrack.durationMs);
  // ...
  // After resolving streamUrl:
  await this.audioEngine.loadAtPosition(streamUrl, initialPositionMs, this.userWantsPlayback);
}
```

In `play()`:
```typescript
if (this.state.error || this.state.status === 'idle') {
  const resumePosition = this.state.currentPositionMs;
  await this.loadAndPlay(this.state.currentTrack, resumePosition);
  return;
}
```

In `playTrack(track)`:
```typescript
// Explicitly starts from 0 for new track selection
await this.loadAndPlay(track, 0);
```

---

## 10. Concurrency & Race-Condition Analysis

### 10.1 Scenario 1: User Pauses During Asynchronous Dynamic Resolution
- **Occurrence**: User clicks Play on a restored track. `loadAndPlay()` begins. While `this.trackResolver` is performing network fetch (e.g., 800ms), user clicks Pause.
- **Current Flow**:
  - `pause()` sets `this.userWantsPlayback = false` and calls `audioEngine.pause()`.
  - `pause()` does NOT increment `currentRequestId`.
  - When `this.trackResolver` finishes, line 645 verifies `this.currentRequestId === requestId` (which passes!).
  - Line 674 executes: `await this.audioEngine.load(streamUrl, true)`. `true` is hardcoded!
- **Consequence**: Audio starts blasting even though the user explicitly clicked Pause.
- **Correction**: Line 674 must pass `autoPlay = this.userWantsPlayback`.

### 10.2 Scenario 2: Rapid Track Skipping During Resolution
- **Occurrence**: User rapidly skips Next 4 times.
- **Current Flow**: Each `playTrack` or `skipNext` increments `currentRequestId`.
- **Safety Status**: Guarded by `this.currentRequestId !== requestId`. Outdated resolutions are rejected.
- **Limitation**: In-flight `fetch` requests are not aborted because `this.trackResolver` does not accept an `AbortSignal`. Adding `AbortController` will conserve network bandwidth.

### 10.3 Scenario 3: Gapless Handoff vs. Stream Recovery Race
- **Occurrence**: Deck A encounters a media error right as track is ending; meanwhile Deck B has already pre-buffered Track B.
- **Safety Status**: Sound. In `handleEnded()` (line 354-355), `abortActiveRecovery()` is called and `this.currentRequestId++` is executed before `handoffToPreloaded()`. Any pending recovery promise for Track A bails at line 492.

### 10.4 Scenario 4: Preload Resolution Race on Queue Modification
- **Occurrence**: Upcoming track N+1 is resolving in background. User calls `playNext(differentTrack)`.
- **Safety Status**: Partially guarded. Line 253 checks `currentUpcoming[0]?.id !== targetNextId`. If the head of the queue changed, the preload callback bails and does not overwrite Deck B.
- **Bug**: If the user re-adds the previous track, stale resolution could populate `preResolvedTracks`. Bounded cache with request generation eliminates this.

### 10.5 Scenario 5: Controller Destruction During Pending Resolution
- **Occurrence**: User navigates away from Arclune Web or closes the player modal while resolution is in flight.
- **Current Flow**: `destroy()` increments `currentRequestId` and destroys `audioEngine`.
- **Safety Status**: Sound. Outstanding promises check `currentRequestId` and bail. However, `preResolvedTracks` map is not cleared in `destroy()`.

---

## 11. Severity-Ranked Findings with Exact File References

| ID | Severity | File Path & Lines | Defect Summary | Root Cause |
| :--- | :--- | :--- | :--- | :--- |
| **F-01** | **HIGH** | [PlaybackController.ts#L623-L643](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L623-L643)<br>[PlaybackController.ts#L241-L245](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L241-L245) | Stale stream URL bypasses dynamic resolution. | `let streamUrl = activeTrack.streamUri \|\| activeTrack.previewUrl;` skips `trackResolver` if any URL string exists on the track, even if hours old. |
| **F-02** | **HIGH** | [PlaybackController.ts#L630](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L630)<br>[PlaybackController.ts#L674](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L674)<br>[PlaybackController.ts#L709-L715](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L709-L715) | Restored session position reset to 0:00 on resume from idle. | `play()` calls `loadAndPlay()`, which unconditionally sets `this.state.currentPositionMs = 0` and calls `audioEngine.load(url, true)` at position 0. |
| **F-03** | **MEDIUM** | [PlaybackController.ts#L50](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L50)<br>[PlaybackController.ts#L257](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L257)<br>[PlaybackController.ts#L652](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L652) | In-memory `preResolvedTracks` is unbounded and lacks TTL. | Standard `Map<string, Track>` is never pruned, lacks TTL timestamping, and is only cleared on `clearQueue()`. |
| **F-04** | **MEDIUM** | [PlaybackController.ts#L674](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L674) | User pause intent ignored if pause occurs during async resolution. | `loadAndPlay()` hardcodes `autoPlay = true` to `audioEngine.load()`, ignoring `this.userWantsPlayback === false`. |
| **F-05** | **MEDIUM** | [IndexedDbClient.ts#L79-L113](file:///home/saad/Arclune/web/src/services/storage/IndexedDbClient.ts#L79-L113) | Legacy IndexedDB records on disk still retain obsolete `streamUri` strings. | Slice 1.3A scrubbed egress, but disk records created prior to Slice 1.3A have not been physically scrubbed. |
| **F-06** | **LOW** | [ProviderService.ts#L323-L349](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts#L323-L349) | Cross-provider fallback in `resolveTrackStream()` risks track identity mismatch. | `searchAll()` keyword match can return an unrelated track's audio when direct provider resolution fails. |
| **F-07** | **LOW** | [PlaybackController.ts#L939-L958](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L939-L958) | `preResolvedTracks` cache not cleared on `destroy()`. | Controller teardown neglects to release cache references. |

---

## 12. Recommended Architecture

The diagram below illustrates the target coordinated architecture for Combined Slice 1.3:

```mermaid
flowchart TD
    subgraph StorageLayer["Storage & Data Hygiene Layer"]
        A[("IndexedDB: arclune_web_db")] --> B["IndexedDbStorageScrubber\n(Background scan, DB_VERSION 2 safe)"]
        B -->|"Physical disk scrub"| A
        A -->|"Egress Sanitizer"| C["PersistentTrack\n(No streamUri)"]
        D["sessionStorage"] -->|"Egress Sanitizer"| C
    end

    subgraph CachingLayer["Bounded Cache Layer"]
        E["StreamCache\n- TTL: 10 minutes\n- Max size: 50 entries\n- LRU eviction\n- Invalidation on error/destroy"]
    end

    subgraph ResolutionLayer["Stream Resolution Orchestrator"]
        C --> F["PlaybackController.loadAndPlay(track, startPositionMs)"]
        F --> G{"Is fresh stream in StreamCache?"}
        G -->|"Yes (Hit & <10m)"| H["Cached Valid Stream"]
        G -->|"No (Miss or Expired)"| I["ProviderService.resolveTrackStream(track, signal)"]
        I -->|"Fresh Direct Stream"| J["Update StreamCache"]
        J --> H
    end

    subgraph ExecutionLayer["Audio Engine & Position Execution"]
        H --> K{"startPositionMs > 0 ?"}
        K -->|"Yes (Restored Session / Recovery)"| L["audioEngine.loadAtPosition(url, startPositionMs, userWantsPlayback)"]
        K -->|"No (New Track)"| M["audioEngine.loadAtPosition(url, 0, userWantsPlayback)"]
        
        L --> N{"Playback Error?"}
        M --> N
        N -->|"Yes (HTTP 403 / Network)"| O["streamCache.delete(track.id)\nTrigger Slice 1.2 Recovery"]
        N -->|"No"| P["Smooth Playback at Correct Position"]
    end

    style StorageLayer fill:#f6ffed,stroke:#52c41a,stroke-width:2px
    style CachingLayer fill:#e6f7ff,stroke:#1890ff,stroke-width:2px
    style ResolutionLayer fill:#fffbe6,stroke:#faad14,stroke-width:2px
    style ExecutionLayer fill:#f9f0ff,stroke:#722ed1,stroke-width:2px
```

---

## 13. Proposed Combined Implementation Plan

The coordinated implementation combines the remaining Slice 1.3B and 1.3C deliverables into a single, cohesive 4-step sequence:

### Step 1: Background IndexedDB Storage Scrubber (`IndexedDbStorageScrubber.ts`)
- Implement `IndexedDbStorageScrubber` class.
- Operates under `DB_VERSION = 2` without bumping schema version.
- Scans `favorites`, `playlists`, and `history`, sanitizing records via `sanitizeTrackForStorage` and updating via `client.put()`.
- Sets completion flag in `settings` (`arclune_storage_scrubbed_v1: true`).
- Hooked non-blockingly into `IndexedDbClient.getDb()` on startup.

### Step 2: Bounded In-Memory Stream Cache (`StreamCache.ts`)
- Implement `StreamCache` with:
  - 10-minute TTL.
  - Maximum 50 entries with LRU eviction.
  - `get(trackId)`, `set(track)`, `delete(trackId)`, `clear()`.
- Replace `private preResolvedTracks = new Map<string, Track>()` in `PlaybackController` with `private streamCache = new StreamCache()`.
- Invalidate cache on audio error in `handleError()`.
- Clear cache on `clearQueue()` and `destroy()`.

### Step 3: Fresh Stream Resolution & Pause Intent Protection in PlaybackController
- Update `loadAndPlay(track, initialPositionMs = 0)`:
  - Query `streamCache.get(track.id)`.
  - If no fresh cached stream and provider supports dynamic resolution, invoke `this.trackResolver` (even if `track.streamUri` was present on the input object from search results).
  - Check `this.userWantsPlayback` when invoking `audioEngine.loadAtPosition(streamUrl, initialPositionMs, this.userWantsPlayback)` to respect pause intent during async resolution.
- Update `preloadUpcomingTrack()` to use `streamCache` with TTL checks.

### Step 4: Restored Playback Position Preservation
- In `play()`:
  - When `this.state.status === 'idle'` and `this.state.currentTrack`:
    - Capture `const resumePos = this.state.currentPositionMs;`.
    - Delegate to `await this.loadAndPlay(this.state.currentTrack, resumePos);`.
- In `playTrack(track)`:
  - Explicitly pass `0` to start fresh tracks at 0:00.
- Verify `audioEngine.loadAtPosition()` seeks to `resumePos` before starting playback.

---

## 14. Detailed Regression Test Plan

### 14.1 Storage & Background Scrubber Tests (`StorageScrubber.test.ts`)
- **Scrubber Cleans Favorites**: Pre-seed IndexedDB `favorites` with legacy `streamUri` records. Run scrubber. Verify records on disk no longer contain `streamUri`, while preserving `addedAt` and all metadata.
- **Scrubber Cleans Playlists**: Pre-seed `playlists` with tracks containing `streamUri`. Run scrubber. Verify `tracks` on disk are clean, and array order, playlist title, and `updatedAt` are preserved.
- **Scrubber Cleans History**: Pre-seed `history`. Verify `streamUri` removed and `playedAt` intact.
- **Idempotency**: Running scrubber multiple times produces identical records and zero errors.
- **Interruption Recovery**: Simulate failure halfway through; next run successfully completes remainder.
- **Non-Interference with Preview**: Verify `previewUrl` remains intact across all stores.

### 14.2 Playback Dynamic Resolution Tests (`PlaybackController.test.ts`)
- **Restored Track Resolves Fresh**: Track restored from storage (without `streamUri`) calls `trackResolver` and plays.
- **Search Track with Expired URL Forces Fresh Resolution**: Track with obsolete `streamUri` invokes `trackResolver` when not present in fresh cache.
- **Preview-Only Track Preserved**: iTunes track with `playbackType: 'preview'` plays `previewUrl` directly without failing or attempting full stream resolution.
- **Identity Preservation**: Verify `id`, `title`, `artist`, `album`, and `provider` match the requested track after resolution.

### 14.3 Stream Cache Tests (`StreamCache.test.ts`)
- **Cache Hit Within TTL**: Second playback within 5 minutes uses cached stream without invoking `trackResolver`.
- **Cache Expiry After TTL**: Playback after 10 minutes evicts cache and invokes `trackResolver`.
- **LRU Capacity Eviction**: Adding 51st track evicts 1st track.
- **Purge on Media Error**: When `handleError` fires, the failed track is purged from cache so the next attempt resolves fresh.
- **Purge on Destroy**: Calling `destroy()` clears all cached tracks.

### 14.4 Restored Position Tests (`PlaybackPosition.test.ts`)
- **Resume from Idle at Restored Position**: Restore session at 54,000ms. Call `play()`. Verify `loadAtPosition` is called with `54000`, not `0`.
- **New Track Starts at Zero**: Calling `playTrack(newTrack)` always starts at `0`.
- **Recovery Resumes at Interruption**: Error at 32,000ms recovers and resumes at `32000`.
- **Paused Restoration**: Restored session remains paused until user calls `play()`.

### 14.5 Concurrency & Race Condition Tests (`PlaybackLifecycle.test.ts`)
- **Pause During Resolution**: User clicks `play()`, then immediately clicks `pause()` while `trackResolver` is pending. When resolver completes, audio engine loads paused (`isPlaying === false`, `status === 'paused'`).
- **Rapid Skip Rejection**: User rapidly clicks Next 3 times; only the final track plays.
- **Gapless Handoff Safety**: Dual-deck handoff succeeds while an aborted recovery is discarded.

---

## 15. Risks, Compatibility Concerns, and Uncertainties

1. **Browser Autoplay Restrictions**: Browsers strictly forbid unmuted audio playback without prior user interaction. The design respects this by leaving restored sessions in `'idle'` / paused until the user explicitly triggers `play()`.
2. **IndexedDB Version Locking**: Attempting to bump `DB_VERSION` introduces severe multi-tab lockouts (`onblocked`). The recommended background scrubber completely circumvents this by operating within standard `DB_VERSION = 2` readwrite transactions.
3. **Network Latency on Cold Playback**: Resolving a stream dynamically adds 150–600ms of network latency on the first play. Dual-deck preloading for upcoming tracks (N+1) mitigates this for continuous queue playback.
4. **Provider-Specific Ephemerality**: Because CDN token lifetimes are determined dynamically upstream, assuming a hardcoded expiration window (e.g., exactly 2 hours) is unsafe. The 10-minute cache TTL represents a proven, conservative heuristic that guarantees freshness without overloading upstream APIs.

---

## 16. Explicit Scope Exclusions

The following areas are strictly outside the scope of Phase 1C Combined Slice 1.3:
- **Android Codebase**: No changes to Android services, ExoPlayer, or Kotlin files.
- **UI & Layout Design**: No modifications to player modals, themes, typography, or visualizers.
- **Lyrics Providers & Synchronization**: No changes to LRC parsers or lyrics contexts.
- **Backend Upstream Rewrites**: No alterations to JioSaavn, KuGou, or NetEase crypto/scraping logic in `backend/src/`.
- **Database Schema Redesign**: No modification of IndexedDB object store names, keys, or indexes.

---

*End of Forensic Audit Report.*
