# ARCLUNE V3 — PROJECT CONTEXT & FORENSIC BASELINE

> **Authoritative Specification & Reference Document**  
> **Repository Baseline**: Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Target Version**: V3.0.0 Architecture & Planning  
> **Author**: Antigravity Assistant  
> **Date**: November 2026  
> **Status**: APPROVED PLANNING BASELINE (Investigation Only — Zero Source Code Mutations)

---

## 1. Executive Summary & Purpose

Arclune is an offline-first music streaming and local audio playback application developed across Android, Web, and Backend microservice tiers.

The application has evolved through multiple historical milestones:
1. **Arclune V1**: An offline-only Android music player focused on local storage playback (`MediaStore`), synchronized `.lrc` lyrics parsing, real-time AudioFX FFT audio visualization, and a Twilight Blue (`#00A7D4`) design language.
2. **Phase 10 Redesign (Redesign Baseline)**: Transitioned Arclune into a hybrid local-and-cloud player, introducing multi-provider catalog search, online streaming resolution, download reconciliation, an expanded lyrics waterfall, and the authoritative **Classic Crimson** (`#C2183A`) on Graphite design system inspired by modern iOS aesthetics.
3. **Arclune Web Client & Media Adapter**: Introduced a desktop/mobile browser client implemented with React, Vite, Tailwind CSS, and a Dual-Deck Web Audio engine, complemented by a TypeScript Node.js/Express backend adapter deployed on Render and Cloudflare Pages/Workers to proxy CORS-restricted media services.

The purpose of **Arclune V3** is to transition from this transitional, partially fragmented state into a robust, unified, multi-theme music platform. V3 addresses major operational failures in existing streaming integrations (JioSaavn, Jamendo), establishes legitimate discovery and recommendation infrastructure beyond static pools, standardizes a multi-source lyrics ecosystem, and replaces the obsolete legacy theme experiments with an extensible, clean-slate theme architecture (featuring **Crimson**, **Frutiger Aero**, and **Editorial Modern**).

---

## 2. Existing Architecture & Platform Separation

Arclune comprises three distinct codebases within the single monorepo:

```
Arclune Repository Root (~/Arclune)
├── app/       ── Android Native Client (Kotlin, Jetpack Compose, Media3/ExoPlayer, Room, Hilt)
├── web/       ── Web Client (React 18, TypeScript, Vite, Tailwind CSS, Web Audio API, IndexedDB)
└── backend/   ── Media Adapter Microservice (Node.js, Express, TypeScript, Render / Cloudflare)
```

```mermaid
flowchart TD
    subgraph Android_Client ["Android Native Client (app/)"]
        ComposeUI["Jetpack Compose UI (Crimson)"] --> ViewModels["AAC ViewModels"]
        ViewModels --> UseCases["Domain Use Cases"]
        UseCases --> Repositories["Data Repositories"]
        Repositories --> RoomDB[("Room Database (App State)")]
        Repositories --> MediaStore[("MediaStore (Local Audio)")]
        Repositories --> KotlinProviders["Native Kotlin Providers (OkHttp)"]
        ViewModels --> PlaybackCtrl["PlaybackController"]
        PlaybackCtrl --> MediaCtrl["MediaController"]
        MediaCtrl -.-> PlaybackSvc["ArclunePlaybackService (ExoPlayer)"]
    end

    subgraph Web_Client ["Web Client (web/)"]
        ReactUI["React 18 SPA (Tailwind + Lucide)"] --> StorageCtx["StorageContext (IndexedDB)"]
        ReactUI --> PlaybackCtx["PlaybackContext (AudioEngine)"]
        PlaybackCtx --> DualDeck["Dual-Deck HTMLAudioElement"]
        PlaybackCtx --> WebAudio["Web Audio AnalyserNode (FFT)"]
        ReactUI --> ProviderSvc["ProviderService.ts"]
        ProviderSvc --> DirectWebAPIs["Direct Web APIs (Audius, iTunes, Jamendo, Archive.org)"]
        ProviderSvc --> BackendClient["BackendApiClient.ts"]
    end

    subgraph Backend_Adapter ["Backend Adapter Microservice (backend/)"]
        BackendClient --> ExpressAPI["Express REST API (Render / localhost:8080)"]
        ExpressAPI --> ProviderReg["ProviderRegistry"]
        ProviderReg --> JioSaavnBE["JioSaavnProvider.ts (DES Decrypt)"]
        ProviderReg --> KuGouBE["KuGouProvider.ts"]
        ProviderReg --> NetEaseBE["NetEaseProvider.ts"]
    end

    KotlinProviders --> UpstreamCDNs["Upstream CDNs & APIs"]
    DirectWebAPIs --> UpstreamCDNs
    JioSaavnBE --> UpstreamCDNs
    KuGouBE --> UpstreamCDNs
    NetEaseBE --> UpstreamCDNs
```

### 2.1 Android Architecture (`app/`)
- **UI Layer**: 100% Jetpack Compose using Material 3 foundation tokens customized to the Classic Crimson design sheet. Screens are decoupled from business logic via Android Architecture Components (AAC) `ViewModel`s and unidirectional state flows (`StateFlow<UiState>`).
- **Domain Layer**: Clean Architecture use cases (`SearchDiscoveryUseCase`, `PlaySongUseCase`, `GetPlaybackCapabilityUseCase`, etc.) encapsulating domain rules. Domain models (`Song`, `Album`, `Artist`, `Playlist`, `ProviderTrack`, `LyricsState`) are pure Kotlin models free of framework imports.
- **Data Layer**:
  - `MediaStore`: Sole authoritative source of truth for local audio tracks on device storage.
  - `Room Database` (`ArcluneDatabase`): Stores app-owned state only: custom playlists, favorites, listening history, listening insights sessions, downloaded media metadata (`DownloadedTrackEntity`), and saved provider entities.
  - `Network Providers`: Injected via Dagger Hilt (`NetworkModule`). Each provider implements the `MusicProvider` interface (`search`, `getTrack`, `getPlaybackCapability`, `getDownloadCapability`).
- **Playback Engine**: Strictly encapsulated within `ArclunePlaybackService` extending AndroidX `MediaSessionService`. ExoPlayer is never owned or instantiated in UI code. The UI interacts with playback via `PlaybackControllerImpl` which connects to the service through a `MediaController`.

### 2.2 Web Architecture (`web/`)
- **UI Layer**: React 18 single-page application built with Vite and styled with Tailwind CSS, utilizing custom CSS variables matching the Crimson design tokens.
- **Client Storage**: `IndexedDB` accessed via `idb` wrappers in `IndexedDbClient.ts`. Mirroring the Android Room schema, it maintains stores for `favorites`, `playlists`, `history`, and `settings`.
- **Playback Engine**: `AudioEngine.ts` implements a dual-deck audio architecture (`activeAudio` and `standbyAudio` `HTMLAudioElement` instances) coupled with the Web Audio API `AudioContext` and `AnalyserNode` for real-time canvas spectrum visualization.
- **Network Architecture**: Browsers enforce strict Cross-Origin Resource Sharing (CORS). Providers supporting CORS (Audius, iTunes, Jamendo, Archive.org) are queried directly from the browser. Providers lacking CORS headers or requiring proprietary payload decryption (JioSaavn, NetEase, KuGou) are proxied through the backend adapter.

### 2.3 Backend Adapter (`backend/`)
- **Technology Stack**: Node.js, Express, TypeScript.
- **Deployment**: Hosted on Render (`https://arclune-backend.onrender.com`), with local fallback (`http://localhost:8080`).
- **Core Functions**:
  - Encapsulates JioSaavn DES-ECB URL decryption (using key `38346591` and PKCS7 unpadding) and 320kbps bitrate switching.
  - Proxies KuGou and NetEase catalog queries to bypass browser CORS headers.
  - Normalizes heterogenous upstream payloads into the canonical `ProviderTrack` JSON schema.

---

## 3. Historical Context & Technical Evolution

### 3.1 The Redesign Phase & The Crimson Baseline
During the Phase 10 Redesign (documented in [REDESIGN_ROADMAP.md](file:///home/saad/Arclune/docs/REDESIGN_ROADMAP.md)), the project underwent an intensive UI overhaul:
- **Visual Baseline**: The exploratory themes from previous experiments were discarded. The **Classic Crimson** palette (`#C2183A` on `#121113` Graphite) was established and locked as the visual source of truth, mirroring `Design_Sheet/ARCLUNEDS.png`.
- **Navigation**: Shifted to a 4-tab bottom navigation topology (Home, Discover, Library, Settings), integrated with an elevated floating pill bar and a persistent mini-player.
- **Playback**: Implemented target-first resolution, ahead-of-time preloading, continuous Fisher-Yates shuffle cycling, and listening insights tracking.

### 3.2 The Obsolete Theme Remnants (The Technical Debt Anomaly)
While Phase 10 locked Crimson as the authoritative visual identity, the underlying theme codebase was not cleanly refactored. Instead, exploratory code from abandoned theme concepts was left in place:
- `app/src/main/java/com/arclune/ui/theme/Type.kt` retains the enum `ArcluneThemeVariant` with values `CRIMSON`, `AERO`, `MIDNIGHT`, and `SKETCH`.
- `app/src/main/java/com/arclune/ui/theme/` contains dead assets: `SketchPrimitives.kt` (22KB of hand-drawn vector paths), `SketchAssets.kt`, and `SketchAssetGeometry.kt`.
- Over 30 Compose UI files (e.g. `DiscoverScreen.kt`, `PlayerScreen.kt`, `LyricsComponent.kt`, `ArclunePrimitives.kt`, `CrimsonComponents.kt`, `SongItemRow.kt`) contain ad-hoc conditional branches checking:
  ```kotlin
  val isSketch = ArcluneTheme.config.variant == ArcluneThemeVariant.SKETCH
  ```
- **V3 Mandatory Rule**: The previous theme system was a tangled set of procedural `if/else` checks within individual components. It is **NOT** to be restored. V3 must cleanly excise these obsolete sketch artifacts and build a true, modular theme engine from scratch while preserving Crimson 100% intact.

---

## 4. Existing Functionality Matrix

The following matrix documents the verified functional parity and divergence between Android, Web, and Backend:

| Feature Area | Android Native (`app/`) | Web Client (`web/`) | Backend Adapter (`backend/`) | Parity Status |
|---|---|---|---|---|
| **Local Music Playback** | Full MediaStore scanner, artwork extraction, folder browsing | None (Cloud/Stream only) | N/A | By design (Android native offline) |
| **Catalog Search** | Unified search across 10 native Kotlin providers | Unified search via direct APIs + Backend client | REST `/search` across JioSaavn, KuGou, NetEase | Partial parity (different provider subsets) |
| **Audio Streaming** | AndroidX Media3 / ExoPlayer with preloading | Dual-deck HTML5 Audio with gapless handoff | Direct stream URI decryption | Parity in playback, divergent audio engines |
| **Audio Visualizer** | Android AudioFX FFT visualizer (20Hz loop) | Web Audio API `AnalyserNode` (64 FFT) | N/A | Parity in visualization concept |
| **Offline Downloads** | DownloadReconciler + Background download worker | None (IndexedDB stores metadata only) | N/A | Android only |
| **Lyrics Resolution** | 10-provider waterfall with ranker & TTML word-sync | LrcLib-only client with single retry | N/A | Major divergence (Web lacks multi-provider) |
| **Playlists & Library** | Room DB, gift playlists, SQLite indexes | IndexedDB stores, DeveloperGiftPlaylists | N/A | Schema parity across Room and IndexedDB |
| **Listening Insights** | Room session tracking, podiums, genres | In-memory session stats | N/A | Android has persistent DB; Web is volatile |
| **Recommendations** | In-memory heuristic scorer on local track pool | In-memory heuristic scorer on local track pool | None | Parity in limitation (neither has real discovery) |
| **Theme System** | Hardcoded Crimson with dead Sketch branches | Hardcoded Crimson CSS variables | N/A | Both locked to Crimson; legacy debt on Android |

---

## 5. Detailed Investigation of Known Failures

Real-environment investigation on November 17, 2026 uncovered the exact root causes of recently reported failures:

### 5.1 Jamendo Provider Failure
- **Web Client Suspended Credential (Code 11)**:
  - In `web/src/services/api/ApiConfig.ts` (line 34), `jamendoClientId` defaults to `'56d30c95'`.
  - Upstream query:
    ```bash
    curl -s "https://api.jamendo.com/v3.0/tracks?client_id=56d30c95&format=json&limit=2"
    ```
    Returns:
    ```json
    {
      "headers": {
        "status": "failed",
        "code": 11,
        "error_message": "Jamendo Api Suspended Application Error: Your application has been suspended, please contact Jamendo"
      },
      "results": []
    }
    ```
  - **Verdict**: The client ID shipped with the web client was suspended by Jamendo. Every Jamendo call on Web immediately returns an error.
- **Android Missing Client ID Fallback**:
  - In `app/build.gradle.kts` (line 22), `jamendoClientId` reads from `local.properties`. If missing, it defaults to `"YOUR_JAMENDO_CLIENT_ID"`.
  - While local development currently contains an active key (`73a65209`), any clean build, CI pipeline, or developer checkout lacking `local.properties` silently compiles with the dummy string, breaking Jamendo search and streaming.
- **Track Download Gating**:
  - In `JamendoMusicProvider.kt`, tracks without `audiodownload_allowed == true` or lacking an explicit `audiodownload` URL are correctly marked non-downloadable. However, because search results fail or return incomplete metadata, users perceive downloads as broken.

### 5.2 JioSaavn Latency, Timeout & Playback Failures
- **Severe Upstream Latency vs. Frontend Timeouts**:
  - JioSaavn's public API (`https://www.jiosaavn.com/api.php`) suffers from extreme latency variability. In live verification tests, single search queries took **10,832 ms** (~11 seconds).
  - In `web/src/services/api/ApiConfig.ts`, `defaultTimeoutMs` is set to **10,000 ms** (10 seconds).
  - When JioSaavn takes >10 seconds, `BackendApiClient.ts` aborts via `AbortController`, logging `AbortError` / Timeout, causing JioSaavn to fail 100% of the time on cold upstream responses.
- **Render Free Tier Cold-Start Lag**:
  - The backend adapter is hosted on Render's free tier (`https://arclune-backend.onrender.com`).
  - Render spins down containers after 15 minutes of inactivity. Cold start takes **45 to 50 seconds**.
  - When a user loads the Web client after inactivity, any search involving JioSaavn, KuGou, or NetEase triggers the 10-second client timeout long before Render finishes booting, presenting the user with an apparent total backend failure.
- **Missing Language Parameters in Search**:
  - JioSaavn API defaults to regional Indian languages (Hindi, Tamil, Punjabi) unless specific language cookies or parameters are passed.
  - Searching for international artists (e.g., "Adele", "The Weeknd") returns regional covers or unrelated Indian tracks unless explicitly configured with language parameters.
- **CDN Media Stream Token Expiration**:
  - Decrypted media stream URLs (`https://aac.saavncdn.com/..._320.mp4`) are served from Akamai/Azure CDNs. While the audio stream supports byte ranges (`Accept-Ranges: bytes`) and CORS (`Access-Control-Allow-Origin: *`), the stream URLs contain ephemeral session parameters or expire after time windows, causing cached or saved queue items to fail playback on replay.

### 5.3 NetEase & KuGou Overseas DRM & Transport Restrictions
- **NetEase Overseas Copyright DRM**:
  - Verified live: Searching for international commercial songs (e.g. "Adele") via NetEase returns HTTP 200 OK with `[]` (empty results) or empty stream URLs. NetEase strictly geofences international commercial catalog tracks to mainland China IPs.
- **KuGou VIP Restrictions & Cleartext HTTP**:
  - Searching KuGou returns metadata, but commercial tracks return `streamUri: null` because full playback requires KuGou VIP authentication.
  - KuGou's mobile CDN lyrics server (`mobilecdn.kugou.com`) refuses TLS connections on port 443 (timeout/handshake failure). Android requires domain-isolated cleartext HTTP permissions in `network_security_config.xml`. Web cannot make plain HTTP calls from an HTTPS site due to browser Mixed Content blocking.

---

## 6. Technical Constraints & Invariants

All V3 development planning must strictly honor the following architectural invariants:

1. **Non-Destructive Development Lifecycle**:
   - Every task must strictly execute: **Audit → Findings & Plan → Implementation → Verification → Report**.
   - No code modifications without prior audit and plan approval.
2. **Authoritative Crimson Baseline**:
   - Classic Crimson (`#C2183A`) on Graphite (`#121113`) is the visual source of truth.
   - V3 must never alter, degrade, or replace Crimson as the primary default identity.
3. **Clean Architecture Boundaries**:
   - UI → ViewModel → Use Case → Repository → Data Source.
   - UI and ViewModels must never own `ExoPlayer` or native audio sinks directly.
   - `ArclunePlaybackService` owns ExoPlayer and Android MediaSession.
   - `AudioEngine` owns HTMLAudioElement and Web Audio AnalyserNode.
4. **Data Ownership**:
   - `MediaStore` is the sole source of truth for device audio.
   - `Room` and `IndexedDB` store app-owned state only.
   - Downloaded media and local media are unified under `SongSource.DEVICE` and `SongSource.ARCLUNE_DOWNLOAD`.
   - Streaming catalog items are transient unless explicitly saved by the user.
5. **Hardware Constraints**:
   - Performance baseline: Samsung Galaxy M21 (Exynos 9611, 4GB RAM, Android 12-15).
   - Recomposition rate during playback must not exceed 20 Hz.
   - Memory footprint must remain stable under continuous playback and queue cycling.
   - Reduced-motion system settings (`Settings.Global.ANIMATOR_DURATION_SCALE == 0` or `prefers-reduced-motion: reduce`) must be strictly honored across all transitions and visualizers.
6. **Cross-Platform Consideration**:
   - Android and Web have distinct runtime capabilities (background services, CORS, local storage). Where logic must diverge, it must be cleanly encapsulated behind common repository interfaces.
