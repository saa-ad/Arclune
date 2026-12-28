# ARCLUNE V3 — PHASE 1C, SLICE 1.3
# EPHEMERAL STREAM URL STORAGE FORENSIC AUDIT

> **Document Status**: COMPLETED (Read-Only Forensic Audit)  
> **Repository Baseline**: `new-arclune-redesigned` (`~/Arclune`)  
> **Investigation Date**: November 2026  
> **Author**: Antigravity Assistant (Google DeepMind)  
> **Scope**: Ephemeral Stream URL Persistence, IndexedDB Repositories, Session Storage, In-Memory Caching, and Playback Resolution Dynamics

---

## 1. Executive Summary

In Arclune Web, audio tracks are represented by the unified domain model `Track`, defined in [web/src/types/index.ts](file:///home/saad/Arclune/web/src/types/index.ts#L42-L63). The `Track` model serves dual roles: it functions as a lightweight catalog entity (containing immutable metadata such as `id`, `title`, `artist`, `album`, `provider`, and `durationMs`) and as a media transport descriptor containing active streaming URIs (`streamUri` and `previewUrl`).

For dynamic upstream providers—most notably **JioSaavn**—audio streams are delivered via third-party Content Delivery Networks (CDNs), specifically Akamai and Cloudflare edge servers (`aac.saavncdn.com`). These CDN URLs are inherently ephemeral: they are subject to time-limited edge tokens, Akamai cookie/token expirations, edge node path deprecations, and upstream IP/session invalidations. They are valid for transient immediate playback, but invalid for long-term storage.

This forensic audit investigates how Arclune Web persists, restores, caches, and consumes these temporary streaming URLs across the entire application lifecycle.

### Key Audit Findings

1. **Repository Write-Through Leakage**: All three primary client-side persistence repositories—[FavoritesRepository.ts](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts#L49), [PlaylistsRepository.ts](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts#L201), and [HistoryRepository.ts](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts#L46)—perform raw object spread (`...track`) when writing to IndexedDB (`arclune_web_db` stores: `favorites`, `playlists`, and `history`). Ephemeral `streamUri` strings are serialized verbatim to persistent disk storage.
2. **Dynamic Resolution Bypass in Playback**: In [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L617-L623), `loadAndPlay(track)` tests `let streamUrl = activeTrack.streamUri || activeTrack.previewUrl;`. The dynamic resolver `this.trackResolver` is executed **only if `!streamUrl`**. Because previously persisted tracks re-hydrate with their stale `streamUri` intact, dynamic resolution is completely bypassed. The player attempts to stream from an expired CDN URL, resulting in an immediate network error and forcing the player into an expensive, disruptive error recovery cycle.
3. **Session Storage Contamination**: In [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L208-L225), `persistSession()` serializes the active track, queue, and playback history directly into browser `sessionStorage` under `arclune_playback_session`. Restoring this session on tab reload re-injects dead CDN URLs directly into the active playback deck and queue.
4. **Stale Dual-Deck Preloading**: In [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L242), `preloadUpcomingTrack()` checks `cached?.streamUri || nextTrack.streamUri || nextTrack.previewUrl`. If an upcoming queue item was restored from IndexedDB or `sessionStorage`, Deck B preloads an expired stream URL, guaranteeing that gapless handoff will fail and trigger a playback abort.
5. **Unbounded In-Memory Map**: [PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L27) maintains an internal `preResolvedTracks = new Map<string, Track>()` without a Time-To-Live (TTL) or eviction strategy. In long-running sessions, tracks resolved hours earlier remain in memory with dead URLs.
6. **Sufficient Metadata for On-Demand Resolution**: Every track in Arclune has an immutable composite `id` (e.g., `jiosaavn:65287614`), a distinct `provider` string, and a `providerTrackId`. This metadata is fully sufficient to resolve a fresh, valid stream URL on demand at the moment of playback without ever persisting transport tokens.

---

## 2. Exact Files & Functions Inspected

The following table details every source file, function, and schema inspected during this forensic investigation:

| Component Layer | File Path | Functions / Lines Inspected | Role in Ephemeral Storage Lifecycle |
| :--- | :--- | :--- | :--- |
| **Domain Contracts** | [web/src/types/index.ts](file:///home/saad/Arclune/web/src/types/index.ts) | `Track` (L42–63), `Playlist` (L65–75) | Defines unified track model containing both permanent metadata and transport `streamUri`. |
| **Storage Schema** | [web/src/services/storage/StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts) | `StoredTrack` (L11–13), `HistoryTrack` (L15–17), `StoredPlaylist` (L19–30) | Types representing data persisted to IndexedDB. Currently extend `Track` without omitting `streamUri`. |
| **IndexedDB Engine** | [web/src/services/storage/IndexedDbClient.ts](file:///home/saad/Arclune/web/src/services/storage/IndexedDbClient.ts) | `performMigrations` (L40–72), `get` / `put` / `getAll` (L117–150) | Manages `arclune_web_db` (version 2) with stores: `favorites`, `playlists`, `history`, `settings`, `session`. |
| **Favorites Store** | [web/src/services/storage/FavoritesRepository.ts](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts) | `getAll` (L18–29), `add` (L42–53), `remove` (L55–66) | Persists user favorite tracks to IndexedDB. Line 49 spreads full `track` with `streamUri`. |
| **Playlists Store** | [web/src/services/storage/PlaylistsRepository.ts](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts) | `getAll` (L16–30), `getById` (L32–47), `addTrack` (L192–212) | Persists user playlists. Line 201 pushes full `track` into `playlist.tracks` array. |
| **Gift Playlists** | [web/src/services/storage/DeveloperGiftPlaylists.ts](file:///home/saad/Arclune/web/src/services/storage/DeveloperGiftPlaylists.ts) | `DIL_SE_TRACKS` (L9–155), `SOMEWHERE_BETWEEN_TRACKS` (L156–290) | Seeded developer gift playlists. Correctly omit `streamUri`, but user additions append full `Track` objects. |
| **History Store** | [web/src/services/storage/HistoryRepository.ts](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts) | `getAll` (L16–27), `record` (L36–64) | Persists listening history. Line 46 spreads full active `track` into `HistoryTrack`. |
| **App Playback Binding**| [web/src/App.tsx](file:///home/saad/Arclune/web/src/App.tsx) | History subscriber effect (L84–91) | Subscribes to `playbackStarted` and immediately sends the playing track (with active `streamUri`) to `recordHistory()`. |
| **Playback Controller** | [web/src/services/player/PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts) | `constructor` (L60–76), `persistSession` (L208–225), `preloadUpcomingTrack` (L230–260), `loadAndPlay` (L616–636) | Manages session persistence, queue hydration, preloading, and stream resolution bypass. |
| **Backend API Client** | [web/src/services/api/BackendApiClient.ts](file:///home/saad/Arclune/web/src/services/api/BackendApiClient.ts) | `getTrack` (L122–148), `normalizeTrack` (L153–171) | Normalizes backend DTOs into `Track`. Attaches `streamUri` immediately on search response. |
| **Provider Service** | [web/src/services/api/ProviderService.ts](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts) | `resolveTrackStream` (L95–127), `refreshJioSaavnTrackStream` (L129–170) | Orchestrates dynamic stream resolution and dedicated JioSaavn recovery. |
| **JioSaavn Backend** | [backend/src/providers/JioSaavnProvider.ts](file:///home/saad/Arclune/backend/src/providers/JioSaavnProvider.ts) | `search` (L106–139), `getTrack` (L144–178), `mapToProviderTrack` (L189–250) | Upstream provider. Resolves and decrypts DES-ECB CDN URLs on search and metadata calls. |
| **Crypto Utilities** | [backend/src/utils/crypto.ts](file:///home/saad/Arclune/backend/src/utils/crypto.ts) | `decryptMediaUrl` (L11–32), `selectBitrateUrl` (L45–61) | Decrypts JioSaavn CDN URLs and generates `_320.mp4` / `_160.mp4` streaming endpoints. |

---

## 3. Persistence Lifecycle Architecture Diagram

The diagram below illustrates how ephemeral CDN stream URLs are ingested, persisted across client storage layers, and subsequently cause resolution bypass and playback failures:

```mermaid
flowchart TD
    subgraph Ingestion["1. Ingestion Phase"]
        A["JioSaavn Upstream API\n(song.getDetails / search.getResults)"] -->|"DES-ECB encrypted_media_url"| B["JioSaavnProvider / Backend\n(decryptMediaUrl)"]
        B -->|"Ephemeral CDN Stream URL\n(aac.saavncdn.com/..._320.mp4)"| C["BackendApiClient.normalizeTrack()\nTrack.streamUri populated"]
    end

    subgraph Memory["2. In-Memory Operations"]
        C --> D["Search Results UI\n(Track with streamUri)"]
        D -->|"User plays track"| E["PlaybackController.loadAndPlay()"]
        E -->|"Cached in unbounded Map"| F["PlaybackController.preResolvedTracks\n(No TTL / Never evicted)"]
    end

    subgraph StorageLeak["3. Storage Persistence Leak (Defect F-02 & F-03)"]
        D -->|"User likes track"| G["FavoritesRepository.add(track)\n...track spread"]
        D -->|"User adds to playlist"| H["PlaylistsRepository.addTrack(track)\ntracks.push(track)"]
        E -->|"playbackStarted event"| I["HistoryRepository.record(track)\n...track spread"]
        E -->|"persistSession()"| J["sessionStorage.setItem('arclune_playback_session')\ncurrentTrack & queue saved with streamUri"]

        G -->|"IndexedDB 'favorites'"| K[("IndexedDB: arclune_web_db")]
        H -->|"IndexedDB 'playlists'"| K
        I -->|"IndexedDB 'history'"| K
    end

    subgraph Egress["4. Egress & Hydration (Days/Weeks Later)"]
        K -->|"FavoritesRepository.getAll()"| L["StoredTrack[] with Stale streamUri"]
        K -->|"PlaylistsRepository.getById()"| M["StoredPlaylist.tracks with Stale streamUri"]
        K -->|"HistoryRepository.getAll()"| N["HistoryTrack[] with Stale streamUri"]
        J -->|"Browser reload / tab reopen"| O["PlaybackController restored from sessionStorage"]
    end

    subgraph PlaybackFailure["5. Playback Failure Cycle (Defect F-01 & F-04)"]
        L -->|"User selects track"| P["PlaybackController.loadAndPlay(track)"]
        M -->|"User selects track"| P
        N -->|"User selects track"| P
        O -->|"Auto-restored currentTrack"| P

        P --> Q{"streamUrl = track.streamUri\nIs streamUrl present?"}
        Q -->|"YES (Stale CDN URL present)"| R["BYPASS Dynamic Resolver!\nthis.trackResolver SKIPPED"]
        Q -->|"NO (Empty)"| S["Invoke this.trackResolver(track)\nFetch fresh stream URL"]

        R --> T["AudioEngine.load(staleUrl)"]
        T --> U["HTMLMediaElement requests expired CDN URL"]
        U -->|"HTTP 403 Forbidden / Akamai Token Expired"| V["MEDIA_ELEMENT_ERROR\nPlayback Aborts"]
        V --> W["Slice 1.2 Recovery Triggered\n(Laggy recovery, position re-seek)"]

        O -->|"preloadUpcomingTrack()"| X["Deck B preloads stale nextTrack.streamUri"]
        X --> Y["Gapless handoff fails on ended"]
    end

    style StorageLeak fill:#fff1f0,stroke:#f5222d,stroke-width:2px
    style PlaybackFailure fill:#fffbe6,stroke:#faad14,stroke-width:2px
    style Ingestion fill:#f6ffed,stroke:#52c41a,stroke-width:2px
```

---

## 4. Forensic Findings with Severity & Source References

### F-01 (CRITICAL): Stale `streamUri` Bypasses Dynamic Stream Resolution

- **Location**: [web/src/services/player/PlaybackController.ts#L617-L623](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L617-L623)
- **Code Inspection**:
  ```typescript
  // PlaybackController.ts lines 617-623
  let streamUrl = activeTrack.streamUri || activeTrack.previewUrl;

  // If track has no direct stream, attempt dynamic resolution via registered resolver
  if (!streamUrl && this.trackResolver) {
    this.playbackStatus = 'loading';
    this.notifyState();
    const resolved = await this.trackResolver(activeTrack);
    // ...
  }
  ```
- **Architectural Impact**:
  When a track is retrieved from IndexedDB (`favorites`, `playlists`, `history`) or reloaded from `sessionStorage`, it already contains whatever `streamUri` was active when it was stored. Because `streamUrl` evaluates to `truthy`, the condition `if (!streamUrl && this.trackResolver)` evaluates to `false`.
  The controller **completely bypasses the resolver**, blindly passing the expired URL to `this.audioEngine.load(streamUrl, ...)`.
- **User Impact**:
  Every playback from a saved playlist, favorite, or history item triggers an avoidable network request to an expired CDN URL, a media error event, an error recovery invocation, and an audio restart. If recovery fails or times out, playback crashes entirely.

---

### F-02 (CRITICAL): Unsanitized Persistence of Ephemeral `streamUri` Across IndexedDB Repositories

- **Locations**:
  - `FavoritesRepository`: [web/src/services/storage/FavoritesRepository.ts#L46-L53](file:///home/saad/Arclune/web/src/services/storage/FavoritesRepository.ts#L46-L53)
  - `PlaylistsRepository`: [web/src/services/storage/PlaylistsRepository.ts#L198-L205](file:///home/saad/Arclune/web/src/services/storage/PlaylistsRepository.ts#L198-L205)
  - `HistoryRepository`: [web/src/services/storage/HistoryRepository.ts#L43-L50](file:///home/saad/Arclune/web/src/services/storage/HistoryRepository.ts#L43-L50)
  - `StorageTypes`: [web/src/services/storage/StorageTypes.ts#L11-L22](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts#L11-L22)
- **Code Inspection**:
  ```typescript
  // FavoritesRepository.ts lines 48-52
  const stored: StoredTrack = {
    ...track,
    savedAt: Date.now()
  };
  await this.db.put('favorites', stored);

  // PlaylistsRepository.ts lines 200-204
  playlist.tracks.push(track);
  playlist.updatedAt = Date.now();
  await this.db.put('playlists', playlist);

  // HistoryRepository.ts lines 45-49
  const record: HistoryTrack = {
    ...track,
    playedAt: Date.now()
  };
  await this.db.put('history', record);
  ```
- **Architectural Impact**:
  `StoredTrack` extends `Track`, and `StoredPlaylist.tracks` is typed as `Track[]`. None of the repositories strip, sanitize, or delete `streamUri` before saving records to IndexedDB.
  Furthermore, `DeveloperGiftPlaylists.ts` defines static seeded tracks (`DIL_SE_TRACKS` and `SOMEWHERE_BETWEEN_TRACKS`) without `streamUri`. But the moment a user creates a custom playlist or favorites a searched song, the raw in-memory object (with `streamUri`) is permanently committed to disk.
- **Data Contamination**:
  Any user who has favorited tracks, created playlists, or listened to music in Arclune Web currently has persistent IndexedDB records containing expired `https://aac.saavncdn.com/...` URLs.

---

### F-03 (HIGH): `PlaybackController.persistSession()` Leaks Ephemeral Stream URLs into `sessionStorage`

- **Location**: [web/src/services/player/PlaybackController.ts#L208-L225](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L208-L225)
- **Code Inspection**:
  ```typescript
  // PlaybackController.ts lines 211-218
  const session = {
    currentTrack: this.currentTrack,
    currentPositionMs: this.currentPositionMs,
    queue: this.queueManager.getQueue(),
    history: this.queueManager.getHistory(),
    repeatMode: this.queueManager.getRepeatMode(),
    isShuffled: this.queueManager.isShuffled(),
    volume: this.audioEngine.getVolume()
  };
  sessionStorage.setItem(SESSION_STORAGE_KEY, JSON.stringify(session));
  ```
- **Architectural Impact**:
  `sessionStorage` is tab-scoped and survives page reloads (F5 / Ctrl+R) or navigation away and back within the same tab session.
  When `PlaybackController` initializes in its constructor ([lines 60-76](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L60-L76)), it deserializes `currentTrack` and `queue` directly from `sessionStorage`. If the tab was open for longer than the CDN token lifetime (or reopened after several hours), the restored `currentTrack` and every track in the restored queue retain stale `streamUri` strings.

---

### F-04 (HIGH): `preloadUpcomingTrack()` Preloads Expired Stale URLs into Deck B

- **Location**: [web/src/services/player/PlaybackController.ts#L230-L260](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L230-L260)
- **Code Inspection**:
  ```typescript
  // PlaybackController.ts lines 241-244
  const cached = this.preResolvedTracks.get(nextTrack.id);
  const streamUrl = cached?.streamUri || nextTrack.streamUri || nextTrack.previewUrl;

  if (streamUrl) {
    await this.audioEngine.preload(streamUrl, nextTrack.id);
  }
  ```
- **Architectural Impact**:
  Deck B preloading relies directly on `nextTrack.streamUri`. If the queue was populated from a playlist or favorites list, `nextTrack.streamUri` is present but expired.
  `AudioEngine.preload()` assigns the expired URL to the inactive audio element deck. The inactive element errors out or remains in an unplayable state. When the active track ends, `AudioEngine.handoffToPreloaded()` fails, falling back to a full reload and aborting gapless playback.

---

### F-05 (MEDIUM): Unbounded In-Memory `preResolvedTracks` Map Lacks TTL Eviction

- **Location**: [web/src/services/player/PlaybackController.ts#L27](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L27)
- **Code Inspection**:
  ```typescript
  private preResolvedTracks: Map<string, Track> = new Map();
  ```
- **Architectural Impact**:
  Tracks resolved via `this.trackResolver` or recovery are stored in `preResolvedTracks`.
  There is no timestamping, TTL check, or maximum size constraint on this Map. In a long-running single-page application session (e.g. Arclune left running in a background tab for days), a track that was played once will remain cached indefinitely in `preResolvedTracks`. If the user plays the same track again later, the controller serves the expired `streamUri` from `preResolvedTracks`.

---

### F-06 (MEDIUM): Position Loss on Session Restoration When Transitioning from Idle via `play()`

- **Location**: [web/src/services/player/PlaybackController.ts#L522-L540](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts#L522-L540)
- **Code Inspection**:
  ```typescript
  async play(): Promise<void> {
    if (this.playbackStatus === 'paused') {
      await this.audioEngine.play();
      return;
    }
    if (this.playbackStatus === 'idle' && this.currentTrack) {
      await this.loadAndPlay(this.currentTrack);
      return;
    }
  }
  ```
- **Architectural Impact**:
  When a session is restored from `sessionStorage`, `this.playbackStatus` is set to `'idle'` and `this.currentPositionMs` is restored from the stored session.
  However, when the user subsequently clicks the global Play button, `play()` checks `if (this.playbackStatus === 'idle')` and delegates to `this.loadAndPlay(this.currentTrack)`. Inside `loadAndPlay()`, line 609 resets `this.currentPositionMs = 0;`.
  As a result, the saved playback position is erased, and the track restarts from 0:00 instead of resuming from the user's restored position.

---

### F-07 (LOW): No Database Migration / Sanitization for Existing Stored Records

- **Location**: [web/src/services/storage/IndexedDbClient.ts#L40-L72](file:///home/saad/Arclune/web/src/services/storage/IndexedDbClient.ts#L40-L72)
- **Architectural Impact**:
  The IndexedDB schema is currently at version 2 (`DB_VERSION = 2`). The database stores arbitrary JavaScript objects under `keyPath: 'id'`.
  Even if new writes to `FavoritesRepository` and `PlaylistsRepository` are sanitized going forward, any existing database records created by users in previous versions will retain expired `streamUri` properties unless a migration or on-read sanitization pass is performed.

---

## 5. Provider Stream URL Classification & Longevity Matrix

To establish the correct sanitization boundary, we evaluated the stream URL characteristics of every provider integrated into Arclune:

| Provider | ID Scheme | Stream URI Scheme / Host | URL Longevity & Token Expiration | Persistence Recommendation |
| :--- | :--- | :--- | :--- | :--- |
| **JioSaavn** | `jiosaavn:<pid>` | `https://aac.saavncdn.com/..._<bitrate>.mp4` | **Ephemeral (Minutes to Hours)**. Hosted on Akamai edge CDN. Subject to edge auth tokens, IP invalidation, and media path rotations. Returns 403 Forbidden on expiration. | **NEVER PERSIST**. Strip `streamUri` at storage ingress. Always resolve fresh via `ProviderService.refreshJioSaavnTrackStream()` on demand. |
| **Audius** | `audius:<id>` | `https://<discovery_node>/v1/tracks/<id>/stream?app_name=...` | **Semi-Persistent REST Redirect**. Points to discovery API route which 302-redirects to IPFS nodes. URL remains valid as long as the discovery node is alive. | **DO NOT PERSIST**. Strip `streamUri` at storage ingress. Route can be reconstructed cleanly from `providerTrackId`. |
| **Jamendo** | `jamendo:<id>` | `https://prod-1.storage.jamendo.com/?trackid=...` | **Bounded Lifespan**. Direct storage link tied to `client_id`. Does not carry short-lived tokens, but URLs may rotate. | **DO NOT PERSIST**. Strip `streamUri` at storage ingress. Resolve via `JamendoApiClient.getTrack()` on demand. |
| **Archive.org** | `internet_archive:<id>`<br>`musopen:<id>` | `https://archive.org/download/<id>/<filename>` | **Permanent Public Archive**. Static file downloads. URLs remain valid indefinitely unless the item is removed. | **SAFE TO PERSIST OR RECONSTRUCT**. However, stripping `streamUri` maintains architectural uniformity. |
| **iTunes** | `itunes:<trackId>` | *No full stream* (`playbackType: 'preview'`). `previewUrl`: `https://audio-ssl.itunes.apple.com/...` | **Long-Lived Apple CDN Preview**. 30-second preview URL. Valid across extended periods. | **PRESERVE `previewUrl`**. `previewUrl` is a static preview link, not a full ephemeral stream. |
| **NetEase** (Backend) | `netease:<id>` | Decrypted EAPI audio URL | **Ephemeral**. Tied to session cookies and time-bound keys. (Backend search explicitly sets `streamUri: null`). | **NEVER PERSIST**. |
| **KuGou** (Backend) | `kugou:<hash>` | Volatile CDN URL (`backup_url`) | **Ephemeral**. (Backend search explicitly sets `streamUri: null`). | **NEVER PERSIST**. |

---

## 6. Existing-Record Compatibility & Migration Risk Analysis

### The Dual-Threat Problem

Fixing only the repository `add()` / `save()` methods is insufficient. There are two distinct storage surfaces that must be addressed:

```
[ New Writes ] ───────────► Must NOT write streamUri to IndexedDB or sessionStorage
[ Existing Records ] ─────► Already contain stale streamUri in user browsers!
```

If an existing user opens Arclune with 20 tracks saved in a "My Favorites" playlist from last week, their IndexedDB contains 20 records with expired `aac.saavncdn.com` URLs.
If our fix only modifies the write path, reading those existing tracks will still output `streamUri`, still bypass `this.trackResolver`, and still fail.

### Migration Strategies Evaluated

| Strategy | Implementation Details | Pros | Cons | Recommendation |
| :--- | :--- | :--- | :--- | :--- |
| **Option A: IndexedDB Schema Bump (`DB_VERSION = 3`)** | Bump version to 3 in `IndexedDbClient.ts`. In `onupgradeneeded`, open cursors on `favorites`, `playlists`, `history` and `delete track.streamUri`. | Clean, one-time schema upgrade executed by the browser engine before application code starts. | If migration aborts or encounters unexpected data, database can enter `versionchange` lockup. Requires careful cursor handling. | **Viable, but risky as a standalone solution**. |
| **Option B: Read-Time Sanitization (Egress Scrubbing)** | In `FavoritesRepository.getAll()`, `PlaylistsRepository.getAll()`, `PlaylistsRepository.getById()`, and `HistoryRepository.getAll()`, delete `streamUri` from returned objects. | Zero migration overhead. 100% backwards-compatible. Instantly neutralizes all legacy records on read. | Does not clean the physical IndexedDB records on disk; stale data remains stored until rewritten. | **Essential Defence-in-Depth Layer**. |
| **Option C: Playback Boundary Resolution Guard** | In `PlaybackController.loadAndPlay(track)`, never trust `track.streamUri` for remote providers (`jiosaavn`, etc.) unless tagged with an active session timestamp. | Bulletproof protection at the exact execution boundary. Resolves dynamically regardless of how the track entered the player. | Changes playback resolution contract; must avoid duplicate network calls when stream was just resolved. | **Essential Core Requirement**. |
| **Option D: Comprehensive Multi-Layer Architecture (Recommended)** | 1. **Ingress Sanitization**: Strip `streamUri` on write to IndexedDB & `sessionStorage`.<br>2. **Egress Sanitization**: Strip `streamUri` on read from IndexedDB & `sessionStorage`.<br>3. **Playback Boundary Guard**: Resolve fresh streams in `PlaybackController` when `streamUri` is missing or expired.<br>4. **Background Scrub**: Asynchronous, non-blocking cleanup of legacy IndexedDB records on app startup. | Complete isolation. Zero risk of version locks. Guarantees fresh streams across all user workflows. | Requires clean cross-module coordination. | **RECOMMENDED APPROACH**. |

---

## 7. Recommended Target Architecture

### 7.1 Separation of Domain Metadata vs. Ephemeral Transport Tokens

The root cause of this architectural flaw is that `Track.streamUri` conflates **track identity and metadata** with **transient network transport state**.
To enforce strict boundary separation:

1. **Storage Models**:
   Update `StoredTrack` and `StoredPlaylist` in [web/src/services/storage/StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts#L11-L22):
   ```typescript
   /**
    * Pure persistent track representation.
    * Ephemeral transport properties (streamUri) must never be stored.
    */
   export type StoredTrack = Omit<Track, 'streamUri'> & {
     savedAt: number;
   };

   export interface StoredPlaylist {
     id: string;
     name: string;
     description?: string;
     createdAt: number;
     updatedAt: number;
     isSystem?: boolean;
     tracks: Omit<Track, 'streamUri'>[];
   }
   ```

2. **Ingress Helper**:
   Introduce a pure sanitization helper `sanitizeTrackForStorage(track: Track): Omit<Track, 'streamUri'>`:
   ```typescript
   export function sanitizeTrackForStorage(track: Track): Omit<Track, 'streamUri'> {
     const { streamUri: _omitted, ...cleanTrack } = track;
     return cleanTrack;
   }
   ```

3. **Egress Sanitization**:
   In `FavoritesRepository.getAll()`, `PlaylistsRepository.getAll()`, and `HistoryRepository.getAll()`, ensure tracks are re-hydrated with `streamUri: undefined`.

4. **Session Storage Sanitization**:
   In `PlaybackController.persistSession()`, sanitize `currentTrack`, `queue`, and `history` before stringifying to `sessionStorage`.

### 7.2 Resolution Freshness & Cache Management in PlaybackController

1. **Resolver Invocation Contract**:
   `PlaybackController.loadAndPlay(track)` must check whether the track requires dynamic resolution. If `track.streamUri` is missing (which will be true for all stored/restored tracks) and `this.trackResolver` is available, invoke `this.trackResolver(activeTrack)`.
2. **TTL for `preResolvedTracks`**:
   Refactor `preResolvedTracks` from a raw `Map<string, Track>` to a timestamped cache:
   ```typescript
   interface CachedStream {
     track: Track;
     resolvedAt: number;
   }
   // Maximum TTL: 10 minutes (well within CDN token lifespan)
   const STREAM_CACHE_TTL_MS = 10 * 60 * 1000;
   ```
   Before using any cached stream in `preloadUpcomingTrack()` or `loadAndPlay()`, verify `Date.now() - entry.resolvedAt < STREAM_CACHE_TTL_MS`. If expired, evict and re-resolve.
3. **Session Restoration Position Preservation**:
   In `PlaybackController.play()`, when transitioning from `'idle'` with a restored `currentPositionMs > 0`, pass the target position to `loadAndPlay(track, this.currentPositionMs)` or `loadAtPosition()` rather than resetting to 0.

---

## 8. Proposed Implementation Slices with Explicit Boundaries

To maintain high stability and avoid regression, implementation should be divided into three discrete, testable sub-slices:

```
┌──────────────────────────────────────────────────────────┐
│                   SLICE 1.3 ROADMAP                      │
├──────────────────────────────────────────────────────────┤
│  Slice 1.3A: Storage Ingress & Egress Sanitization       │
│  - StorageTypes definition updates                       │
│  - FavoritesRepository: write/read sanitization          │
│  - PlaylistsRepository: write/read sanitization          │
│  - HistoryRepository: write/read sanitization            │
│  - PlaybackController.persistSession: sanitize payload   │
├──────────────────────────────────────────────────────────┤
│  Slice 1.3B: Playback & Preload Freshness Safeguards     │
│  - PlaybackController.loadAndPlay: resolution contract   │
│  - PlaybackController.preloadUpcomingTrack: resolve deck B│
│  - Timestamped TTL on preResolvedTracks cache            │
│  - Session restore position preservation in play()       │
├──────────────────────────────────────────────────────────┤
│  Slice 1.3C: Legacy Storage Scrubber & Compatibility     │
│  - Asynchronous IndexedDB storage scrubber on app init   │
│  - Cleans legacy streamUri from existing user databases  │
└──────────────────────────────────────────────────────────┘
```

### Slice 1.3A Scope (Storage Boundary)
- Update [web/src/services/storage/StorageTypes.ts](file:///home/saad/Arclune/web/src/services/storage/StorageTypes.ts).
- Add `sanitizeTrackForStorage()` helper.
- Update `FavoritesRepository.add()`, `getAll()`.
- Update `PlaylistsRepository.addTrack()`, `createPlaylist()`, `getAll()`, `getById()`.
- Update `HistoryRepository.record()`, `getAll()`.
- Update `PlaybackController.persistSession()`.
- Add unit tests verifying `streamUri` is omitted on write and absent on read.

### Slice 1.3B Scope (Playback & Preload Boundary)
- Update [web/src/services/player/PlaybackController.ts](file:///home/saad/Arclune/web/src/services/player/PlaybackController.ts).
- Ensure `loadAndPlay(track)` correctly invokes `trackResolver` when receiving stored/deserialized tracks without `streamUri`.
- Ensure `preloadUpcomingTrack()` resolves the next track via `trackResolver` if its stream is missing or expired, before passing to `AudioEngine.preload()`.
- Implement `STREAM_CACHE_TTL_MS` (10 minutes) on `preResolvedTracks`.
- Fix position preservation on idle session resume in `play()`.
- Add unit tests covering dynamic resolution of restored tracks, preload re-resolution, and TTL expiration.

### Slice 1.3C Scope (Legacy Compatibility & Verification)
- Add a lightweight, idempotent storage scrubbing utility in `IndexedDbClient.ts` or `StorageContext.tsx`.
- Runs once on library initialization, opening cursor over `favorites`, `playlists`, `history` and deleting any residual `streamUri` properties.
- Full regression suite execution (`npm run test`, `npm run build`).

---

## 9. Test Coverage Recommendations

Prior to implementation, the following unit and integration test matrices should be established:

| Test Target | Test Scenario | Expected Assertion |
| :--- | :--- | :--- |
| **FavoritesRepository** | Add track with active `streamUri` | Record in IndexedDB contains metadata, but `streamUri` is `undefined`. |
| **FavoritesRepository** | Read legacy record manually seeded with `streamUri` | Returned `Track` has `streamUri === undefined`. |
| **PlaylistsRepository** | Add track with active `streamUri` to playlist | Stored playlist track array contains track with `streamUri === undefined`. |
| **PlaylistsRepository** | Read playlist seeded with legacy `streamUri` | Returned tracks all have `streamUri === undefined`. |
| **HistoryRepository** | Record track playback with active `streamUri` | Stored `HistoryTrack` has `streamUri === undefined`. |
| **sessionStorage** | `persistSession()` called with playing track | `sessionStorage.getItem('arclune_playback_session')` JSON string does NOT contain `streamUri`. |
| **PlaybackController** | `loadAndPlay(track)` called with stored track (`streamUri === undefined`) | Invokes `trackResolver`, sets resolved `streamUri`, and plays without error. |
| **PlaybackController** | Preload next track from queue when next track lacks `streamUri` | Resolves next track via `trackResolver` before calling `audioEngine.preload()`. |
| **PlaybackController** | Cached track in `preResolvedTracks` older than 10 minutes | Cache miss: re-resolves via `trackResolver` rather than reusing stale entry. |
| **PlaybackController** | Session restored with `currentPositionMs = 45000`, user clicks `play()` | Resumes playback at 45000ms rather than resetting to 0. |

---

## 10. Known Uncertainties and Limitations

1. **Network Dependency for Offline Libraries**:
   Arclune Web is an online streaming web application. Unlike Arclune Android (which stores local audio files via MediaStore and Room), Arclune Web does not currently store raw audio blobs in IndexedDB/CacheStorage. Therefore, playing a track from Favorites or Playlists always requires network connectivity to resolve a fresh stream URL. Stripping `streamUri` does not impact offline capabilities because expired CDN URLs would have failed anyway.
2. **Third-Party CDN Lifetime Variance**:
   While JioSaavn CDN URLs typically fail within hours or days, edge token expiration can vary depending on Akamai server location, network topology, and whether the CDN node invalidated edge caches. Setting an in-memory cache TTL of 10 minutes strikes the optimal balance between minimizing upstream API calls and avoiding expired stream playback.
3. **Tab Isolation in `sessionStorage`**:
   `sessionStorage` is strictly scoped to the active browser tab. If a user opens Arclune in two tabs, each tab maintains its own independent playback session. Changes to queue or playback in Tab A will not contaminate Tab B.

---

## 11. Terminal Inspection Commands (Fish & Bash Compatible)

The following commands can be executed in a fish or bash shell to verify the exact findings documented in this audit:

### Verify Repository Write-Through Spread
```bash
# Verify FavoritesRepository spreads track without stripping streamUri
grep -n -C 5 "put('favorites'" web/src/services/storage/FavoritesRepository.ts

# Verify PlaylistsRepository appends raw track
grep -n -C 5 "tracks.push" web/src/services/storage/PlaylistsRepository.ts

# Verify HistoryRepository spreads playing track
grep -n -C 5 "put('history'" web/src/services/storage/HistoryRepository.ts
```

### Verify Resolution Bypass Condition in PlaybackController
```bash
# Inspect loadAndPlay resolution bypass check
sed -n '615,635p' web/src/services/player/PlaybackController.ts
```

### Verify Session Storage Serialization in PlaybackController
```bash
# Inspect persistSession and session restore
sed -n '60,76p' web/src/services/player/PlaybackController.ts
sed -n '208,225p' web/src/services/player/PlaybackController.ts
```

### Verify Preload Dependency on `nextTrack.streamUri`
```bash
# Inspect preloadUpcomingTrack
sed -n '235,255p' web/src/services/player/PlaybackController.ts
```

### Verify JioSaavn Search Decryption Emits `streamUri` Immediately
```bash
# Inspect JioSaavnProvider mapping
grep -n -C 5 "selectBitrateUrl" backend/src/providers/JioSaavnProvider.ts
```
