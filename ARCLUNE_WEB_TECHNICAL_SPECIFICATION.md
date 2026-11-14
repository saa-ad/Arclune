# ARCLUNE WEB — TECHNICAL SPECIFICATION & IMPLEMENTATION ROADMAP
**Document Reference:** `ARCLUNE_WEB_TECHNICAL_SPECIFICATION.md`  
**Phase:** Phase 0 (Repository Audit, Architecture Evaluation & Blueprint)  
**Date:** November 2026  
**Status:** COMPLETE (Planning & Forensic Audit Only — Zero Code Touched)

---

## 1. Executive Summary

### 1.1 Objective
The purpose of this specification is to establish a rigorous, implementation-ready architectural blueprint for **Arclune Web** — a standalone, browser-based desktop/laptop client providing an offline-capable, web-native music streaming experience inspired by the Arclune Android player and desktop streaming web players (such as Spotify Web Player).

### 1.2 Core Architectural Principles & Scope Mandate
1. **Zero Impact on Android**: The existing Android application (`/app`), its Gradle configurations, and its ongoing Phase 6/7/8 redesign roadmap remain 100% untouched.
2. **Backend Reusability First**: The existing Node.js/TypeScript REST adapter (`/backend`) serves as the foundation. It will not be replaced, duplicated, or superseded by a secondary backend. Instead, it will be incrementally enriched with provider extensions and a unified proxy route where browser cross-origin boundaries demand it.
3. **No Cross-Device Coupling**: Arclune Web maintains its own independent playback session, queue state, preferences, and local library. There are no cross-device synchronization sync-loops, accounts, user logins, pairing codes, or remote database dependencies.
4. **Browser-Native Experience**: Rather than attempting a Compose Multiplatform web export or enlarged mobile viewport, Arclune Web features an ergonomic desktop layout (three-column layout with left navigation sidebar, central scrollable stage, right collapsible queue/lyrics pane, and persistent bottom playback bar).
5. **Authentic Visual Language**: Arclune's authoritative **Premium Crimson & Graphite** design system (`#C2183A` Classic Crimson accent on `#121113` Graphite base, with `#18171A` frosted glass panels and `#201E22` elevated surfaces) is faithfully translated into standard CSS variables and tokens.

---

## 2. Actual Existing Repository Architecture

A forensic inspection of the codebase confirms the current multi-platform repository state:

### 2.1 Directory Structure
- `/app`: Android application codebase (Kotlin, Jetpack Compose, AndroidX Media3 / ExoPlayer, Room, Dagger Hilt).
- `/backend`: Node.js / Express / TypeScript REST adapter service (`arclune-media-adapter`).
- `/docs`: Redesign documentation and specifications (`REDESIGN_ROADMAP.md`).
- `/design`: UI/UX design assets and source references (`Brand.png`, `frutiger_aero_design_sheet.png`).
- `/tools`: Auxiliary scripts.

### 2.2 Android Application Subsystems
- **Data & Domain Layer**:
  - `com.arclune.domain.provider.MusicProvider`: Primary provider contract (`search`, `getTrack`, `getPlaybackCapability`, `getDownloadCapability`, `getStreamUrl`, `getDownloadInfo`).
  - `com.arclune.data.discovery.CompositeDiscoveryDataSource`: Concurrent multi-provider catalog search with bounded concurrency (`Semaphore(4)`), isolated error trapping, and deduplication via `SearchDeduplicator`.
  - `com.arclune.domain.search.SearchDeduplicator`: Heuristic cross-provider deduplication collapsing duplicate recordings by normalized title, artist collaboration matching, and duration tolerance (±20s). Prioritizes highest audio quality and richest metadata across providers.
  - `com.arclune.data.lyrics.LyricsCandidateResolver` & `LyricsRepositoryImpl`: Parallel lyrics discovery across multiple network and bundled sources with structured fallback waterfall.
  - `com.arclune.data.db.ArcluneDatabase`: Room database housing local application tables (`favorites`, `history`, `playlists`, `playlist_songs`, `downloads`, `saved_provider_tracks`, `playback_sessions`, `app_usage_sessions`).
- **Playback Architecture**:
  - `com.arclune.playback.service.ArclunePlaybackService`: Foreground service owning `ExoPlayer` and `MediaSessionCompat` / Media3 session. Playback UI and ViewModels never directly manipulate the player engine.
  - `com.arclune.playback.PlaybackControllerImpl`: Dispatches commands (`playQueue`, `skipNext`, `seekTo`, `toggleShuffle`) and exposes reactive `StateFlow<PlaybackState>`.
  - `com.arclune.playback.SongResolver`: Intercepts queued catalog tracks and late-resolves direct streaming CDNs immediately before playback.

---

## 3. Existing Backend Architecture

### 3.1 Backend Configuration & Runtime
- **Location**: `/backend`
- **Engine**: Node.js (v20+) with TypeScript (`tsc`).
- **Framework**: Express (`express@^4.21.2`), CORS (`cors@^2.8.5`), Crypto-JS (`crypto-js@^4.2.0`).
- **Entry Points**:
  - `backend/src/index.ts`: Binds `createApp()` to port `8080` (or `PORT` environment variable) on `0.0.0.0`.
  - `backend/src/app.ts`: Configures Express middleware, routes, and `ProviderRegistry`.

### 3.2 Existing API Routes & Contracts

| Endpoint | Method | Parameters | Description |
|---|---|---|---|
| `/health` | `GET` | None | Returns service status, uptime, and timestamp. |
| `/providers` | `GET` | None | Returns JSON array of registered providers and capabilities (`ProviderInfo[]`). |
| `/search` | `GET` | `q` (string, required), `provider` (string, optional), `limit` (int, default 20) | Executes search against registered provider(s) and returns `ProviderTrack[]`. |
| `/track/:providerId/:trackId` | `GET` | `providerId`, `trackId` (path parameters) | Fetches complete track metadata and direct 320kbps CDN `streamUri`. |

### 3.3 Registered Backend Providers
- Currently, the backend registers only **`JioSaavnProvider`** (`backend/src/providers/JioSaavnProvider.ts`).
- It decrypts DES-ECB media URLs into direct `aac.saavncdn.com` CDN stream links (`.mp4` / `.m4a`).
- Supports byte ranges (`Accept-Ranges: bytes`) and direct HTTP 206 partial responses.

---

## 4. Complete Music Provider Compatibility Matrix

A critical part of this audit was verifying whether existing Android providers can execute directly in the browser or require backend delegation. Browsers enforce Cross-Origin Resource Sharing (CORS), restrict custom headers (such as `Referer` or `User-Agent`), and forbid unproxied raw TCP/socket access.

The following matrix audits all registered and implemented providers in the Arclune ecosystem:

| Provider | Direct Browser Search? | Direct Browser Audio Stream? | Browser CORS Status (Verified) | Codec & Range Compatibility | Browser Direct Feasibility | Recommended Web Architecture |
|---|---|---|---|---|---|---|
| **JioSaavn** | ❌ Blocked by CORS & custom headers | ✅ **Direct Stream Supported** | `c.saavncdn.com` & `aac.saavncdn.com` return `Access-Control-Allow-Origin: *` and `Accept-Ranges: bytes` | AAC / MP4 / M4A; natively streamable via `<audio>` | Partial (Search blocked, Media open) | **Search/Metadata via Backend; Direct Audio in Browser** |
| **Audius** | ✅ **Direct Supported** | ✅ **Direct Supported** | `discoveryprovider.audius.co/v1` returns `Access-Control-Allow-Origin: *` | MP3 / 128-320kbps; natively streamable | Full | **Direct Browser Search & Direct Browser Streaming** |
| **iTunes Preview** | ✅ **Direct Supported** | ✅ **Direct Supported** | `itunes.apple.com/search` & `audio-ssl.itunes.apple.com` return `Access-Control-Allow-Origin: *` | AAC / M4A (30s preview); natively streamable | Full (Preview only) | **Direct Browser Search & Direct Browser Streaming** |
| **Jamendo** | ❌ CORS / API Client Key required | ✅ **Direct Stream Supported** | CDN audio streams allow cross-origin; API queries require protected `client_id` | MP3 / OGG; natively streamable | Partial (API protected, Media open) | **Search/Metadata via Backend; Direct Audio in Browser** |
| **NetEase Cloud Music** | ❌ Blocked by CORS & EAPI Crypto | ⚠️ **CORS Restricted / Expiring URLs** | API and CDNs enforce strict `Referer: music.163.com` and lack wildcard CORS | MP3 / AAC; playback blocked without referrer proxy | Incompatible directly | **Search, Crypto & Audio Proxy via Backend** |
| **KuGou Music** | ❌ Blocked by CORS & Mobile Gateway | ⚠️ **CORS Restricted** | Gateway APIs lack CORS headers; streams require MD5 hash signatures | MP3; playback blocked without proxy | Incompatible directly | **Search & Audio Proxy via Backend** |
| **Internet Archive** | ⚠️ Unreliable CORS on metadata API | ✅ **Direct Stream Supported** | Archive.org CDN files generally support CORS, but search API latency is high (3-8s) | MP3 / VBR / FLAC; HTML5 audio compatible | Partial | **Search via Backend; Direct Audio in Browser** |
| **ccMixter** | ❌ Search API lacks proper CORS headers | ✅ **Direct Stream Supported** | Audio uploads support direct streaming | MP3; natively streamable | Partial | **Search via Backend; Direct Audio in Browser** |
| **Openverse** | ❌ Requires OAuth client credentials | ⚠️ Depends on upstream origin | Audio links redirect to external third-party hosts with variable CORS policies | Variable (MP3/OGG) | Incompatible directly | **Backend Gateway or Disabled for Web** |
| **MP3.pm** | ❌ HTML Scraper (Blocked by CORS) | ⚠️ Unstable third-party CDNs | HTML web scraping directly in the browser is prohibited by CORS | MP3 | Incompatible directly | **Android-only test provider / Disabled for Web** |

### 4.1 Lyrics Provider Browser Compatibility Matrix

| Lyrics Provider | Browser Compatibility | CORS Status | Format Support | Recommendation |
|---|---|---|---|---|
| **LRCLIB** (`lrclib.net`) | ✅ **Full Compatibility** | `Access-Control-Allow-Origin: *` verified | Synchronized LRC, Plain text, Word-by-word YAML | **Primary Browser Lyrics Provider (Direct Client Fetch)** |
| **AMLL** (`lyrics.lyricify.cn`) | ⚠️ Partial | Variable CORS on public mirrors | TTML, Word-by-word synced LRC | Backend proxy recommended or secondary fallback |
| **NetEase Lyrics** | ❌ Blocked by CORS | Requires `music.163.com` referrer | Synced LRC | Proxy through Backend |
| **KuGou Lyrics** | ❌ Blocked by CORS | Requires base64/decryption | Synced LRC | Proxy through Backend |
| **YouTube Music (Search)** | ❌ Blocked by CORS | Scrapes innerTube / web endpoints | Plain text | Android only / Backend proxy |
| **Local Sidecar (.lrc)** | ✅ **Full Compatibility** | Web File System Access API / File input | Plain & Synced LRC | Supported via user file drop / IndexedDB |

---

## 5. Reusable API Inventory & Backend Delta

### 5.1 Endpoints Reusable Directly Without Changes
- `GET /health`: Can be consumed directly for connectivity checks.
- `GET /providers`: Serves provider capability lists to the web client.
- `GET /search?q=&provider=&limit=`: Directly serves JioSaavn catalog results with pre-resolved `streamUri`.
- `GET /track/:providerId/:trackId`: Directly resolves song metadata and audio stream URL.

### 5.2 Required Backend Enhancements (Non-Breaking Extensions)
To provide web parity with the Android experience without altering Android contracts:
1. **Multi-Provider Search Aggregation Route**:
   - `GET /search/composite?q=&providers=&limit=`: Runs server-side multi-provider search across configured providers (JioSaavn, Jamendo, Internet Archive), applying the same deduplication logic found in Android's `SearchDeduplicator`.
2. **Audio Stream Proxy Route (for CORS-Restricted Sources)**:
   - `GET /proxy/stream?url=&headers=`: Lightweight HTTP pipe with `Access-Control-Allow-Origin: *` and support for byte ranges (`206 Partial Content`) for providers like NetEase or KuGou that disallow cross-origin requests.
3. **Lyrics Resolution Route**:
   - `GET /lyrics?title=&artist=&duration=`: Server-side fallback resolving lyrics for providers whose endpoints are CORS-restricted.

---

## 6. Recommended Web Technology Stack

### 6.1 Evaluation & Technology Choices

| Layer | Selected Technology | Alternative Evaluated | Justification |
|---|---|---|---|
| **Framework** | **React 18 / 19** | Svelte / Vue / Solid | Industry standard; richest ecosystem for accessible components, virtualized lists, and stateful audio lifecycles. Matches modern web player standards. |
| **Language** | **TypeScript 5.x** | Vanilla JavaScript | Strict static typing guarantees contract alignment with backend `ProviderTrack` and Android domain models. |
| **Build Tool** | **Vite** | Next.js / Webpack | Blazing fast HMR, zero SSR overhead (offline SPA architecture), clean ESM bundling, and effortless PWA integration. |
| **Audio Engine** | **HTML5 Audio API + Web Audio API (AnalyserNode)** | Howler.js / SoundManager | Zero external dependency overhead. Direct access to `AudioContext` and `createMediaElementSource` enables the real-time FFT visualizer matching Android's canvas visualizer. |
| **Client Storage** | **IndexedDB (via `idb` or `Dexie.js`)** | `localStorage` / SQLite Wasm | `localStorage` has a strict 5MB quota and synchronous blocking I/O. IndexedDB offers asynchronous non-blocking storage, multi-gigabyte capacity for audio caching, playlists, and history. |
| **Styling** | **Tailwind CSS + Pure CSS Tokens** | Styled Components / Emotion | Zero runtime CSS injection overhead; compile-time utility extraction; trivial mapping of Arclune's CSS custom properties (`--crimson-accent`, `--graphite-bg`). |
| **Icons** | **Lucide React** | Material Icons / FontAwesome | Crisp, clean, minimalist SVG line icons matching Arclune's iOS/Apple Music aesthetic. |

---

## 7. Proposed Web Application Architecture

```
┌────────────────────────────────────────────────────────────────────────┐
│                              ARCLUNE WEB                               │
│                         (React + TypeScript)                           │
├────────────────────────────────────────────────────────────────────────┤
│                           PRESENTATION LAYER                           │
│  ┌──────────────────────┬─────────────────────────┬──────────────────┐ │
│  │   NavigationSidebar  │     CentralStageView    │ QueueLyricsPanel │ │
│  │  (Home/Discover/     │ (Home, Search, Albums,  │ (Tabs: Up Next,  │ │
│  │   Search/Library)    │  Artists, Playlists)    │  Live Synced Lrc)│ │
│  └──────────────────────┴─────────────────────────┴──────────────────┘ │
│  ┌───────────────────────────────────────────────────────────────────┐ │
│  │                 Persistent Bottom Playback Bar                    │ │
│  │  (Artwork, Song Info, Play/Pause/Skip, Progress, Volume, Viz)     │ │
│  └───────────────────────────────────────────────────────────────────┘ │
├────────────────────────────────────────────────────────────────────────┤
│                          STATE & CONTEXT LAYER                         │
│   [PlaybackContext]    [QueueContext]    [LibraryContext]  [ThemeCtx]  │
├────────────────────────────────────────────────────────────────────────┤
│                           DOMAIN SERVICES                              │
│   • WebPlaybackEngine (HTMLMediaElement + MediaSession API)            │
│   • AudioVisualizerEngine (AudioContext + AnalyserNode FFT)            │
│   • LyricsSynchronizer (High-frequency clock + binary search active)   │
│   • SearchAggregator (Parallel fetch + Deduplication & Ranking)        │
│   • CatalogResolver (Late stream-URL binder)                           │
├────────────────────────────────────────────────────────────────────────┤
│                          PERSISTENCE & REPO                            │
│   • IndexedDB (Favorites, Custom Playlists, History, Cached Audio)     │
│   • LocalStorage (Playback Volume, Shuffle/Repeat mode, Settings)      │
├────────────────────────────────────────────────────────────────────────┤
│                           DATA SOURCE LAYER                            │
│    Direct Browser APIs (Audius, iTunes, LRCLIB)                        │
│    Arclune Backend Adapter (JioSaavn, Jamendo, Stream Proxy)           │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 8. Proposed Directory Structure

To maintain separation of concerns, the proposed Arclune Web project will reside in `/web` (isolated from `/app` and `/backend`):

```
arclune/
├── app/                             # Android application (UNTROUCHED)
├── backend/                         # Node.js REST Adapter
│   ├── src/
│   │   ├── providers/               # BaseMusicProvider, JioSaavnProvider, etc.
│   │   ├── app.ts
│   │   └── index.ts
│   └── package.json
└── web/                             # Arclune Web client (Proposed)
    ├── index.html
    ├── vite.config.ts
    ├── tsconfig.json
    ├── package.json
    ├── public/
    │   ├── favicon.ico
    │   └── assets/branding/
    └── src/
        ├── assets/                  # SVG icons, splash imagery
        ├── core/                    # Shared types, utilities, normalizers
        │   ├── types/               # ProviderTrack, Song, PlaybackState
        │   ├── normalizers/         # SearchQueryNormalizer, TitleCleaner
        │   └── deduplication/       # SearchDeduplicator
        ├── services/                # Low-level APIs and engines
        │   ├── audio/               # WebAudioEngine, VisualizerController
        │   ├── lyrics/              # LrcParser, LyricsSyncService
        │   ├── storage/             # IndexedDbClient, LocalStorageManager
        │   └── api/                 # BackendApiClient, DirectProvidersClient
        ├── store/                   # Reactive state containers / contexts
        │   ├── PlaybackContext.tsx  # Playback state, track, position, duration
        │   ├── QueueContext.tsx     # Queue list, shuffle cycle, history
        │   └── LibraryContext.tsx   # Favorites, user playlists
        ├── hooks/                   # Custom React hooks (useAudio, useLyrics)
        ├── ui/
        │   ├── theme/               # Color tokens, typography, CSS variables
        │   │   ├── tokens.css       # #C2183A, Graphite, Glassmorphism
        │   │   └── transitions.css
        │   ├── layout/              # AppShell, Sidebar, ContentStage, Panel
        │   ├── components/          # Reusable UI widgets
        │   │   ├── Button/
        │   │   ├── Slider/          # Seek bar & volume slider
        │   │   ├── TrackRow/        # Standard song item row
        │   │   ├── VisualizerCanvas/# Canvas FFT audio spectrum
        │   │   └── Artwork/         # Lazy image with fallback placeholder
        │   ├── views/               # Top-level screen views
        │   │   ├── HomeView/
        │   │   ├── DiscoverView/
        │   │   ├── SearchView/
        │   │   ├── LibraryView/
        │   │   ├── PlaylistView/
        │   │   └── AlbumView/
        │   └── player/              # Playback components
        │       ├── BottomPlayerBar/
        │       ├── QueueDrawer/
        │       └── FullscreenLyrics/
        ├── App.tsx
        └── main.tsx
```

---

## 9. Detailed Feature Feasibility Assessment

### 9.1 Navigation
- **Home**: **Fully Supported**. Editorial shelves, "Recently Played" (from IndexedDB), trending tracks (from Audius/JioSaavn).
- **Discover**: **Fully Supported**. Genre exploration chips, catalog browsing across active providers.
- **Search**: **Fully Supported**. Unified search bar with real-time debounced queries, provider filtering chips, and deduplicated results.
- **Library**: **Fully Supported**. Browser-local collection of Liked Songs, Custom Playlists, and play history stored in IndexedDB.
- **Playlists & Albums**: **Fully Supported**. Dedicated view showing collage artwork, tracklist, total duration, and batch queueing ("Play All" / "Shuffle Play").

### 9.2 Music Player & Audio Engine
- **Persistent Bottom Bar**: **Fully Supported**. Uninterrupted playback across internal route navigation.
- **Playback Controls**: **Fully Supported**. Play, pause, previous, next, scrubber with buffered time display, mute, and volume slider.
- **Queue Management**: **Fully Supported**. Interactive drawer with drag-and-drop reordering, remove item, play now, and clear queue.
- **Shuffle & Repeat**: **Fully Supported**. Complete port of Android's `ShuffleCycleManager` (Fisher-Yates non-repeating cycle) and repeat modes (OFF, ALL, ONE).
- **MediaSession API**: **Fully Supported**. Integrates with operating system media keys (Play/Pause/Skip), notification banners, and lock screens on Windows, macOS, and Linux.
- **Keyboard Shortcuts**: **Fully Supported**. Space (Play/Pause), Arrow Left/Right (Seek ±5s), Arrow Up/Down (Volume ±5%), M (Mute), L (Toggle Lyrics panel), Q (Toggle Queue panel).

### 9.3 Lyrics Subsystem
- **Real-Time Synchronized Lyrics**: **Fully Supported**. Sub-millisecond synchronized scrolling with highlighted active lines and auto-scroll centering.
- **Format Support**: **Fully Supported**. Parser handles standard LRC (`[mm:ss.xx]`), multi-timestamp lines, and plain text.
- **Manual Time Offset**: **Fully Supported**. Micro-adjustment controls (±100ms) stored locally in IndexedDB per track.

### 9.4 Real-Time FFT Visualizer
- **Feasibility**: **Fully Supported**.
- **Implementation**: Web Audio API `AudioContext.createMediaElementSource(audioElement)` connected to an `AnalyserNode`.
- **Canvas Rendering**: 60 FPS requestAnimationFrame rendering on an HTML5 `<canvas>` element using the exact 4-stop Crimson color gradient (`#22060B` → `#6B0E1E` → `#C2183A` → `#FF758F`).

### 9.5 Download Capability Assessment
- **Evaluation**: **Partially Supported (Web-Optimized)**.
- **Direct MP3/M4A File Saving**: The browser can trigger file downloads (`<a download>` or Streams API) for providers with permissive CORS and open licenses (Audius, Jamendo).
- **Offline In-Browser Caching**: Direct audio blobs can be cached in IndexedDB via Cache API / Blob Storage, enabling zero-network playback while inside the browser application.
- **Limitations**: The browser cannot silently write files to external device folders (e.g. `/sdcard/Music`) like Android's `DownloadWorker` does. Explicit user download triggers must be used.

---

## 10. Desktop and Responsive UI/UX Specification

### 10.1 Desktop Layout Blueprint (Viewport >= 1024px)
- **Grid Layout**: Three distinct ergonomic functional regions:
  1. **Left Navigation Sidebar (240px Fixed)**:
     - Arclune brand icon and wordmark.
     - Primary navigation items: *Home*, *Discover*, *Search*, *Library*.
     - Quick links: *Liked Songs*, *Created Playlists*.
  2. **Central Content Stage (Flexible Flex-1)**:
     - Sticky top bar with search input / breadcrumbs and view title.
     - Scrollable viewport rendering shelves, song tables, or grid cards.
  3. **Right Contextual Panel (320px Collapsible)**:
     - Toggleable between *Up Next (Queue)* and *Lyrics (Synced View)*.
  4. **Bottom Playback Bar (84px Fixed Height)**:
     - Left: 56x56 Album Artwork, Track Title, Artist, Like Heart button.
     - Center: Playback buttons (Shuffle, Prev, Play/Pause, Next, Repeat) and full-width scrubbing track.
     - Right: Mini FFT Visualizer, Volume Slider, Queue toggle, Fullscreen lyrics toggle.

### 10.2 Responsive & Laptop Behavior
- **Laptop / Tablet View (768px – 1023px)**:
  - Sidebar collapses to icon-only navigation bar (72px).
  - Right panel collapses into an overlay drawer.
- **Mobile Web View (< 768px)**:
  - Sidebar transforms into a bottom floating navigation bar (matching Android's Phase 2 navigation pill).
  - Bottom player transforms into a 64px MiniPlayer that expands into a full-screen player modal when tapped.

### 10.3 Design System & Theme Translation
- **Base Background**: `#121113` (Authoritative Graphite).
- **Card & Elevated Surface**: `#18171A` and `#201E22`.
- **Accent Primary**: `#C2183A` (Classic Crimson).
- **Interactive Hover**: `#D82246` (Crimson Accent Bright).
- **Atmospheric Glow**: Radial gradient `radial-gradient(circle at 50% 0%, rgba(74, 11, 23, 0.35) 0%, rgba(18, 17, 19, 0) 70%)`.
- **Typography**: Inter / SF Pro Display font stack with `-apple-system, BlinkMacSystemFont, "Segoe UI", Roboto`.

---

## 11. Security and Performance Assessment

### 11.1 Security
- **No Secret Leakage**: No private API keys or tokens are stored in the client-side JavaScript bundle. Any future paid provider integrations remain strictly backend-encapsulated.
- **No Account Infrastructure**: User data resides in local IndexedDB. Zero privacy risk, zero risk of credentials theft, no GDPR database liability.
- **Content Security Policy (CSP)**: The web server will serve strict CSP headers permitting media connections only to verified CDNs (`*.saavncdn.com`, `*.audius.co`, `*.jamendo.com`, `itunes.apple.com`).

### 11.2 Performance & Memory
- **Virtualized Rendering**: Large search results and playlist collections (> 100 items) utilize virtualized list rendering (`@tanstack/react-virtual` or lightweight windowing) to maintain 60 FPS scrolling and negligible memory footprint.
- **Audio Node Cleanup**: On song transition, previous object URLs and buffer references are explicitly dereferenced to prevent browser audio context memory leaks.
- **Debounced Search Dispatch**: Search input queries are debounced at 350ms, eliminating redundant upstream requests.

---

## 12. Technical Risks and Dependencies

| Risk | Severity | Impact | Mitigation Strategy |
|---|---|---|---|
| **Upstream Provider Changes** | Medium | JioSaavn or Audius modifying endpoints or CORS policies | Centralized adapter architecture: backend can transparently switch endpoints or enable proxying without touching frontend code. |
| **Audio Autoplay Policies** | Medium | Modern browsers blocking autoplay before user interaction | Gracefully catch `play()` promise rejections; prompt user with an unobtrusive "Click to play" indicator. |
| **Cross-Origin Audio on Visualizer** | High | Web Audio `createMediaElementSource` fails if CORS headers are missing | Only pipe cross-origin audio through `AnalyserNode` if the audio response headers include `Access-Control-Allow-Origin: *`. If missing, fall back to simulated visualizer or proxy. |
| **IndexedDB Quota Exhaustion** | Low | High-volume offline caching exceeding browser limits | Implement LRU (Least Recently Used) cache eviction policy restricting audio cache to 2GB max. |

---

## 13. Phased Implementation Roadmap

```mermaid
flowchart TD
    P0["Phase 0: Audit & Architecture Blueprint (COMPLETED)"] --> P1["Phase 1: Web Foundation & Design System"]
    P1 --> P2["Phase 2: Backend Connectivity & Provider Integration"]
    P2 --> P3["Phase 3: Discovery, Search & Catalog Resolution"]
    P3 --> P4["Phase 4: Browser Playback Engine & Visualizer"]
    P4 --> P5["Phase 5: Local Library, Playlists & IndexedDB Persistence"]
    P5 --> P6["Phase 6: Synchronized Lyrics & Queue Experience"]
    P6 --> P7["Phase 7: Responsive Refinements, Shortcuts & Accessibility"]
    P7 --> P8["Phase 8: Production Build, Testing & Deployment"]
```

### Phase 1: Web Foundation & Design System
- **Objective**: Scaffold the Vite + React + TypeScript web application in `/web` and implement the authoritative Premium Crimson design system.
- **Scope**:
  - Configure Vite, Tailwind CSS, TypeScript configs.
  - Implement Crimson design tokens (`#C2183A`, `#121113`, glassmorphism, typography).
  - Build responsive application layout (Sidebar, Stage, Right Drawer, Player Bar skeleton).
- **Acceptance Criteria**: App compiles with zero errors, renders the three-pane desktop shell, and matches Arclune's visual identity.

### Phase 2: Backend Connectivity & Provider Integration
- **Objective**: Connect web client to the backend REST adapter and direct provider APIs.
- **Scope**:
  - Implement typed HTTP client for `/health`, `/providers`, `/search`, `/track`.
  - Implement Audius and iTunes direct clients with error isolation.
  - Verify non-breaking backend CORS headers.
- **Acceptance Criteria**: Successfully fetch and display live search results from JioSaavn, Audius, and iTunes in the web client.

### Phase 3: Discovery, Search & Catalog Resolution
- **Objective**: Replicate Android's search deduplication and discovery UX in TypeScript.
- **Scope**:
  - Port `SearchQueryNormalizer` and `SearchDeduplicator` to TypeScript.
  - Implement unified search view with debouncing and provider filter chips.
  - Build Discover view with genre categories and trending tracks.
- **Acceptance Criteria**: Search queries return deduplicated tracks correctly ranked by audio and metadata quality.

### Phase 4: Browser Playback Engine & Visualizer
- **Objective**: Implement robust, persistent HTML5 playback with real-time FFT visualizer.
- **Scope**:
  - Build `WebPlaybackEngine` wrapping HTMLMediaElement.
  - Integrate OS `navigator.mediaSession` (metadata, play, pause, seek, track change).
  - Implement Web Audio `AnalyserNode` FFT canvas rendering with Crimson gradient.
- **Acceptance Criteria**: Continuous audio streaming with seeking, accurate progress tracking, and 60 FPS real-time visualizer.

### Phase 5: Local Library, Playlists & IndexedDB Persistence
- **Objective**: Create browser-local offline library management.
- **Scope**:
  - Implement IndexedDB schema for `favorites`, `playlists`, and `history`.
  - Build "Liked Songs" and "Custom Playlist" creation/management UI.
  - Implement "Recently Played" tracking.
- **Acceptance Criteria**: Users can like songs, create playlists, and reorder tracks with instant persistence across browser restarts.

### Phase 6: Synchronized Lyrics & Queue Experience
- **Objective**: Implement real-time synced lyrics and full queue controls.
- **Scope**:
  - Build LRC parser and high-accuracy lyrics synchronizer.
  - Integrate LRCLIB direct API with manual time-offset adjustment.
  - Implement queue management drawer with drag-and-drop reordering.
- **Acceptance Criteria**: Lyrics automatically scroll in sync with playback; queue can be reordered, cleared, or populated.

### Phase 7: Responsive Refinements, Shortcuts & Accessibility
- **Objective**: Optimize for laptops, tablets, keyboard navigation, and screen readers.
- **Scope**:
  - Implement global keyboard shortcuts (Space, Arrows, M, L, Q).
  - Responsive breakpoints for tablet and mobile viewports.
  - WCAG AA contrast verification and ARIA semantics.
- **Acceptance Criteria**: Full keyboard navigation possible; responsive layout adapts smoothly down to mobile screen sizes.

### Phase 8: Production Build, Testing & Deployment
- **Objective**: End-to-end testing, bundle optimization, and production deployment configuration.
- **Scope**:
  - Unit tests for deduplicator, parser, and queue manager.
  - Production build optimization (code splitting, tree shaking).
  - Docker container configuration for serving backend + web static assets.
- **Acceptance Criteria**: Production build passes all tests, achieves lighthouse score > 90 in performance and accessibility.

---

## 14. Testing and Acceptance Criteria

1. **Isolation Verification**: Android app continues to build (`./gradlew assembleDebug`) and pass unit tests (`./gradlew testDebugUnitTest`) without a single line changed.
2. **Backend Regression Verification**: Existing REST endpoints (`/health`, `/search`, `/track`) maintain identical JSON schemas.
3. **Playback Continuity**: Switching views, opening drawers, and resizing windows does not interrupt audio playback.
4. **Offline Capability**: Local library and previously cached data load immediately when offline.

---

## 15. Decisions Requiring User Approval Before Phase 1

1. **Target Subdirectory**: Confirm placing the web client in `/web` (root sibling to `/app` and `/backend`).
2. **Direct vs. Proxied Search Strategy**: Confirm using direct browser queries for open CORS providers (Audius, iTunes, LRCLIB) while routing JioSaavn and metadata enrichment through `/backend`.
3. **Download Scope for Web**: Confirm that "Download" on the web means triggering browser file downloads / IndexedDB offline cache, rather than background system-level filesystem writes.
