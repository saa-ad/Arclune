# ARCLUNE V3 — MASTER ARCHITECTURE MAP & FLOW SPECIFICATION

> **Authoritative Specification & Reference Document**  
> **Repository Baseline**: Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Target Version**: V3.0.0 Architecture & Planning  
> **Author**: Antigravity Assistant  
> **Date**: November 2026  
> **Status**: APPROVED ARCHITECTURAL SPECIFICATION (Zero Source Code Mutations)

---

## 1. System Topology Overview

Arclune is structured across three execution environments designed for low latency, offline autonomy, and broad device accessibility:

```mermaid
graph TB
    subgraph Client_Android ["Android Device (Min API 26 / Target API 35)"]
        A_UI["Jetpack Compose UI Layer"]
        A_VM["AAC ViewModels & StateFlow"]
        A_UC["Domain Use Cases & Repositories"]
        A_DB[("Room Database & MediaStore")]
        A_Media["MediaSession & MediaController"]
        A_Svc["ArclunePlaybackService (ExoPlayer)"]
        A_AudioFX["AudioFX FFT Visualizer (20 Hz)"]
        
        A_UI --> A_VM --> A_UC --> A_DB
        A_VM --> A_Media --> A_Svc --> A_AudioFX
    end

    subgraph Client_Web ["Web Client (Browser SPA - Desktop & Mobile)"]
        W_UI["React 18 SPA (Tailwind + Lucide)"]
        W_State["Context State (Storage, Playback, Lyrics)"]
        W_IDB[("IndexedDB (Playlists, Faves, History)")]
        W_Audio["Dual-Deck AudioEngine (HTMLAudioElement)"]
        W_Analyser["Web Audio API AnalyserNode (64 FFT)"]
        
        W_UI --> W_State --> W_IDB
        W_State --> W_Audio --> W_Analyser
    end

    subgraph Cloud_Infrastructure ["Backend Microservices & Cloudflare"]
        CF_Pages["Cloudflare Pages (Web Static Hosting)"]
        Render_BE["Render Express Adapter (Proxy / Decryption)"]
        
        CF_Pages -.-> W_UI
        W_State -- "CORS-Gated Calls" --> Render_BE
    end

    subgraph Upstream_Services ["Upstream Music, Lyrics & Metadata Services"]
        JioSaavn_CDN["JioSaavn API & Akamai/Azure CDN"]
        Jamendo_API["Jamendo v3.0 REST API"]
        Audius_Net["Audius Decentralized Discovery Network"]
        LrcLib_API["LRCLIB Crowdsourced Lyrics API"]
        Archive_API["Internet Archive Audio Metadata & Storage"]
        iTunes_CDN["Apple Music / iTunes Top Charts & Previews"]
        ListenBrainz_API["ListenBrainz / MusicBrainz Metadata"]
    end

    A_UC -- "Direct OkHttp Calls" --> Upstream_Services
    W_State -- "Direct CORS Calls" --> Audius_Net
    W_State -- "Direct CORS Calls" --> Jamendo_API
    W_State -- "Direct CORS Calls" --> Archive_API
    W_State -- "Direct CORS Calls" --> iTunes_CDN
    W_State -- "Direct CORS Calls" --> LrcLib_API
    Render_BE --> JioSaavn_CDN
```

---

## 2. Platform Architecture Specifications

### 2.1 Android Architecture (`app/`)

The Android application strictly adheres to Clean Architecture + MVVM + MVI unidirectional state flow:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                            COMPOSE UI LAYER                                 │
│  Home | Discover | Library | Settings | Full Player | MiniPlayer | Lyrics   │
└──────────────────────────────────────┬──────────────────────────────────────┘
                                       │ Observes StateFlow / Dispatches Intents
┌──────────────────────────────────────▼──────────────────────────────────────┐
│                            VIEWMODEL LAYER                                  │
│  HomeViewModel | DiscoverViewModel | LibraryViewModel | PlayerViewModel    │
└──────────────────────────────────────┬──────────────────────────────────────┘
                                       │ Calls Use Cases
┌──────────────────────────────────────▼──────────────────────────────────────┐
│                             DOMAIN LAYER                                    │
│  Use Cases: SearchDiscovery, PlaySong, GetLyrics, EnqueueDownload           │
│  Domain Models: Song, ProviderTrack, LyricsState, PlaybackState, Download   │
└──────────────────┬───────────────────────────────────┬──────────────────────┘
                   │                                   │
┌──────────────────▼──────────────────┐ ┌──────────────▼──────────────────────┐
│      PLAYBACK SUBSYSTEM             │ │        DATA REPOSITORIES            │
│  PlaybackControllerImpl              │ │  MusicRepository, LyricsRepository │
│  SongResolver, PreloadManager       │ │  SettingsRepository, DownloadRepo   │
│  MediaControllerClient              │ └──────────────┬──────────────────────┘
└──────────────────┬──────────────────┘                │
                   │ IPC via MediaSession              ▼
┌──────────────────▼──────────────────┐ ┌─────────────────────────────────────┐
│    ARCLUNE PLAYBACK SERVICE         │ │         DATA SOURCES                │
│  AndroidX Media3 MediaSessionService│ │  - Room DB (User Playlists, Faves)  │
│  ExoPlayer Instance (Single Engine) │ │  - MediaStore (Local Device Tracks) │
│  AudioSessionBroadcaster (Visualizer│ │  - 10 Native Kotlin MusicProviders  │
└─────────────────────────────────────┘ └─────────────────────────────────────┘
```

#### Key Invariants:
1. **ExoPlayer Encapsulation**: Neither Jetpack Compose UI nor ViewModels ever hold a direct reference to `ExoPlayer`. All playback operations dispatch through `PlaybackController`, which communicates across the `MediaSession` boundary to `ArclunePlaybackService`.
2. **MediaStore Authority**: The local device library is populated strictly from Android's `MediaStore.Audio.Media` query engine. Device audio files are never duplicated into Room.
3. **Unified Media Identity**: Downloaded media (`SongSource.ARCLUNE_DOWNLOAD`) and device files (`SongSource.DEVICE`) are modeled with identical `Song` structures, allowing seamless offline queueing.

---

### 2.2 Web Architecture (`web/`)

The Web client mirrors the capabilities of the Android application within standard browser security sandboxes:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                             REACT 18 UI LAYER                               │
│  AppShell | Header | Sidebar | MiniPlayer | BottomPlayerBar | Fullscreen    │
│  HomeView | DiscoverView | LibraryView | SearchView | PlaylistDetailView    │
└──────────────────────────────────────┬──────────────────────────────────────┘
                                       │ Context Hooks
┌──────────────────────────────────────▼──────────────────────────────────────┐
│                             REACT CONTEXTS                                  │
│  StorageContext (DB) | PlaybackContext (Audio) | LyricsContext (Sync)       │
└──────────────────┬───────────────────────────────────┬──────────────────────┘
                   │                                   │
┌──────────────────▼──────────────────┐ ┌──────────────▼──────────────────────┐
│         AUDIO ENGINE                │ │       STORAGE REPOSITORIES          │
│  Dual-Deck HTMLAudioElement         │ │  PlaylistsRepo, FavoritesRepo       │
│  (Active Deck + Standby Preload)    │ │  HistoryRepo, SettingsRepo          │
│  Web Audio API AnalyserNode (FFT)   │ └──────────────┬──────────────────────┘
│  MediaSessionManager (OS Lockscreen)│                │
└─────────────────────────────────────┘                ▼
                                        ┌─────────────────────────────────────┐
                                        │          INDEXEDDB (idb)            │
                                        │  Stores: playlists, favorites,      │
                                        │          history, settings          │
                                        └─────────────────────────────────────┘
```

#### Key Invariants:
1. **Dual-Deck Gapless Playback**: `AudioEngine.ts` maintains an active audio deck and a standby preloading deck. When a track completes, the standby deck begins playing instantly, preventing buffering delays.
2. **CORS Isolation**: Browser-executable API calls (Audius, iTunes, Jamendo, Archive.org, LRCLIB) execute client-side. Requests requiring header manipulation, CORS bypass, or crypto decryption route through the backend adapter.

---

## 3. End-to-End Data & Control Flows

### 3.1 Music Playback Flow (Android vs. Web)

```mermaid
sequenceDiagram
    autonumber
    actor User
    participant UI as UI Layer (Compose / React)
    participant Ctrl as Playback Controller
    participant Resolver as Song / Stream Resolver
    participant Backend as Backend Adapter (Web only)
    participant Engine as Playback Engine (ExoPlayer / AudioEngine)
    participant Viz as Audio Visualizer (AudioFX / WebAudio)

    User->>UI: Taps track in search/shelf
    UI->>Ctrl: playTrack(track, queue)
    Ctrl->>Resolver: resolveStreamUrl(track)
    
    alt Track has valid local file:// URI
        Resolver-->>Ctrl: Local file path
    else Track is cloud stream with expired/missing URI
        alt Platform is Android
            Resolver->>Resolver: Direct provider getTrack(id)
            Resolver-->>Ctrl: Decrypted stream URL (320kbps)
        else Platform is Web
            Resolver->>Backend: GET /track/:providerId/:trackId
            Backend-->>Resolver: ProviderTrack with streamUri
            Resolver-->>Ctrl: Direct stream URL
        end
    end

    Ctrl->>Engine: prepareMediaSource(url) & play()
    Engine-->>Ctrl: Buffering / Playing state change
    Ctrl-->>UI: Update Player UI state (PlaybackState)
    Engine->>Viz: Feed PCM / FFT audio stream
    Viz-->>UI: Emit spectrum frequency bins (20 Hz)
    UI-->>User: Active playback + synchronized visualizer bars
```

---

### 3.2 Lyrics Resolution & Synchronization Flow

```mermaid
sequenceDiagram
    autonumber
    participant Playback as Playback State (Track Change)
    participant Service as Lyrics Service / Resolver
    participant Cache as In-Memory & DB Cache
    participant Water as Multi-Provider Waterfall
    participant Ranker as Lyrics Ranker & Validator
    participant UI as Synchronized Lyrics UI

    Playback->>Service: onTrackChanged(trackMetadata)
    Service->>Cache: checkCached(trackId)
    
    alt Lyrics Cached
        Cache-->>Service: Return parsed LyricsData
    else Cache Miss
        Service->>Water: Query providers (Parallel / Bounded Timeout)
        Note over Water: 1. LRCLIB API<br/>2. JioSaavn / NetEase / KuGou Native<br/>3. AMLL TTML Database
        Water-->>Ranker: Raw candidates array
        Ranker->>Ranker: Validate lines, score duration match, strip noise
        Ranker-->>Service: Winner candidate selected
        Service->>Cache: Store validated lyrics in cache
    end

    Service-->>UI: Emit SynchronizedLines (timestamp + text)
    loop Position Updates (every 50ms)
        Playback->>UI: emitCurrentPosition(positionMs)
        UI->>UI: Calculate active line index (binary search)
        UI-->>UI: Smooth scroll active line to center with glow
    end
```

---

### 3.3 Music Discovery & Recommendation Flow

```mermaid
flowchart TD
    Start["User Opens Discover Screen"] --> CheckHistory{"Does User Have >= 15 Listening Sessions?"}
    
    CheckHistory -- "Yes" --> Personalized["Generate 'Made for You' Shelf"]
    Personalized --> LocalEngine["Local Multi-Factor Scorer (Artist, Genre, Tempo, Skips)"]
    LocalEngine --> CrossRef["Cross-Reference Candidate Tracks Against Providers"]
    
    CheckHistory -- "No (Cold Start)" --> ColdStart["Display 'Trending Now' & Global Shelves"]
    ColdStart --> FetchTrending["Fetch Real-Time Trends (Audius Trending + iTunes Charts)"]
    FetchTrending --> CrossRef
    
    CrossRef --> StreamCheck{"Does Track Have Verified Stream URL?"}
    StreamCheck -- "Yes" --> RenderShelf["Render Interactive Discovery Card with Provider Pill"]
    StreamCheck -- "No" --> Discard["Filter Out Unplayable Track"]
    
    RenderShelf --> UserTap["User Taps Play / Add to Playlist"]
```

---

## 4. Current vs. V3 Proposed Theme Architecture

### 4.1 Current Legacy State (Ad-Hoc Conditional Approach)

The existing codebase embeds exploratory theme variants directly into UI rendering logic, leading to deep coupling and technical debt:

```mermaid
flowchart TD
    subgraph Current_Tangled_Theme ["Current Legacy Architecture (To Be Replaced)"]
        TypeEnum["enum class ArcluneThemeVariant { CRIMSON, AERO, MIDNIGHT, SKETCH }"]
        ThemeConfig["ArcluneThemeConfig.variant"]
        DeadAssets["Dead Assets (SketchPrimitives.kt, SketchAssets.kt)"]
        
        TypeEnum --> ThemeConfig
        ThemeConfig --> Screen1["DiscoverScreen.kt: if (isSketch) ... else ..."]
        ThemeConfig --> Screen2["PlayerScreen.kt: if (isSketch) ... else ..."]
        ThemeConfig --> Screen3["LyricsComponent.kt: if (isSketch) ... else ..."]
        ThemeConfig --> Screen4["30+ UI Components with Hardcoded Branches"]
        DeadAssets -.-> Screen4
    end
```

---

### 4.2 Proposed V3 Modular Theme Engine Architecture

In V3, theme styling is completely decoupled from UI components. Components consume abstract semantic tokens, while the `ThemeRegistry` provides pluggable theme packages:

```mermaid
flowchart TD
    subgraph V3_Theme_Engine ["Arclune V3 Modular Theme Architecture"]
        Contract["interface ArcluneThemeContract"]
        
        Contract --> Palettes["Color Tokens (Background, Surface, Accent, Visualizer)"]
        Contract --> Surfaces["Surface Tokens (Corner Radius, Blur, Borders, Glass)"]
        Contract --> Typography["Typography Tokens (Fonts, Weights, Letter Spacing)"]
        Contract --> Effects["Effect Tokens (Atmosphere, Glow, Radial Backdrop)"]
        Contract --> Motion["Motion Tokens (Spring Physics, Durations, Easing)"]
        
        subgraph Concrete_Themes ["Pluggable Concrete Themes"]
            Crimson["1. Classic Crimson (Authoritative Baseline)"]
            Aero["2. Frutiger Aero (Gloss, Aqua, Nature, Glass)"]
            Editorial["3. Editorial Modern (Swiss Typography, High-Contrast)"]
        end
        
        Crimson -.-> Contract
        Aero -.-> Contract
        Editorial -.-> Contract
        
        Registry["ArcluneThemeRegistry"]
        Concrete_Themes --> Registry
        
        Registry --> Controller["ThemeController & DataStore Persistence"]
        Controller --> Provider["CompositionLocalProvider (Android) / ThemeProvider (Web)"]
        
        Provider --> CleanUI["Clean UI Components (Zero 'if/else' checks)"]
    end
```

---

## 5. Concrete Specifications for Initial V3 Themes

### 5.1 Theme 1: Classic Crimson (Default Baseline)
- **Visual Character**: High-contrast, dark-first premium audio player inspired by iOS/Apple Music dark mode with intense deep crimson highlights.
- **Surface Foundations**:
  - Primary Background: `#121113` (Dark Graphite)
  - Secondary Surface: `#18171A` (Graphite Surface)
  - Elevated Surface: `#201E22` (Card / Sheet)
- **Accent & Highlights**:
  - Primary Accent: `#C2183A` (Classic Crimson)
  - Interactive Bright: `#D82246`
  - Container Deep: `#4A0B17`
  - Peak Rose Highlight: `#FF758F`
- **Visualizer Ramp**: Semantic 4-stop ramp: Dark Wine (`#22060B`) → Deep Crimson (`#6B0E1E`) → Classic Crimson (`#C2183A`) → Rose Peak (`#FF758F`).
- **Surfaces & Borders**: Subtle hairlines (`#3A2228`), frosted glass overlays (`rgba(24, 23, 26, 0.85)`), 16dp rounded card corners, 28dp pill badges.
- **Typography**: Clean modern sans-serif with light/medium weights and generous line-heights.

### 5.2 Theme 2: Frutiger Aero
- **Visual Character**: Mid-2000s humanistic tech aesthetic celebrating sky, water, nature, and glossy tactile transparency.
- **Surface Foundations**:
  - Light Variant: Crisp cloud white (`#F7FFFF`), soft atmospheric sky wash (`#E9FAFF`).
  - Dark Variant: Deep oceanic night (`#0A0E16`), deep navy surface (`#111822`).
- **Accent & Highlights**:
  - Primary Sky: `#62CFF5`
  - Deep Sky Accent: `#168DCC`
  - Aqua / Water: `#39D6D0`
  - Fresh Leaf Green Highlight: `#67D56B`
- **Surfaces & Effects**:
  - Translucent glassmorphism (`backdrop-filter: blur(20px)`), glossy convex gradients with top highlight reflection lines, water droplets / bubble atmospheric particles.
  - Borders: 1px semi-transparent white/cyan glassy outlines (`rgba(255, 255, 255, 0.4)`).
- **Visualizer Ramp**: Aqua Foam (`#F7FFFF`) → Sky Blue (`#62CFF5`) → Deep Sky (`#168DCC`) → Fresh Green (`#67D56B`).
- **Typography**: Rounded geometric humanist sans-serif with friendly kerning and vibrant blue-green titles.

### 5.3 Theme 3: Editorial Modern
- **Visual Character**: High-end editorial print and Swiss typography aesthetic. Sharp, disciplined hierarchy, asymmetric composition, and restrained monochrome surfaces.
- **Surface Foundations**:
  - Primary Base: `#0D0D0E` (Obsidian Paper)
  - Elevated Base: `#171719` (Restrained Card)
  - Text Primary: `#FFFFFF` (Crisp Editorial White, 15:1 contrast)
  - Text Secondary: `#A0A0A5`
- **Accent & Highlights**:
  - Accent: `#E23E57` (Sculptural Vermilion) or Crisp Pure White (`#FFFFFF`).
  - Subtle Gold / Ochre badge accents (`#E5A93C`).
- **Surfaces & Effects**:
  - Zero blur / zero faux-glass. Pure flat editorial surfaces separated by 1px ultra-crisp hairline dividers (`#252528`).
  - Square or micro-radius corners (4dp to 6dp maximum, no bubbly pills).
  - Prominent typography scales with dramatic contrast between oversized titles and ultra-compact metadata labels.
- **Visualizer Ramp**: Monochrome stark white ramp with subtle vermilion peak indicators.
- **Typography**: Distinct editorial serif or high-contrast grotesque typography for track headlines, paired with technical monospace labels for timestamps and bitrates.

---

## 6. Theme Switching & Persistence Contract

1. **Storage**:
   - Android: `SettingsRepository` backed by `DataStore<Preferences>`, persisting `selected_theme_id` ("crimson", "aero", "editorial").
   - Web: `SettingsRepository` backed by `IndexedDB` and localStorage for instant pre-render initialization.
2. **Preview Mode**:
   - The Theme Selector UI provides an interactive preview card displaying the target palette, typography sample, and mini-visualizer before committing the change.
   - The user must explicitly press "Apply Theme" to persist the choice.
3. **Hot-Swapping**:
   - Switching themes updates the root `CompositionLocalProvider` (Android) or root HTML CSS variables (Web) without restarting the application or interrupting ongoing audio playback.
