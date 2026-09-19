# ARCLUNE

ARCLUNE is an offline-first Android music player focused on:
- Local device music playback
- Authorized downloaded music
- Synchronized lyrics (.lrc)
- Real-time audio visualization
- Playlists, favorites, and listening history
- Clean, minimal, atmospheric dark UI
- Zero advertisements & no unnecessary network dependency
- Optimized performance for low/mid-range Android hardware

---

## Architecture Overview

ARCLUNE is built following Clean Architecture + MVVM principles, adhering strictly to modern Android architecture standards.

```
Compose UI  ──>  ViewModel  ──>  Domain UseCases  ──>  Repositories  ──>  Data Sources (MediaStore, Room, DataStore)
     │                                                     │
     ▼                                                     ▼
PlaybackController ──> MediaController ──> MediaSession ──> PlaybackService ──> ExoPlayer
```

### Core Architecture Layers

1. **`core/`**
   - **`common/`**: `Result<T>`, Dispatchers (`@Dispatcher(ArcluneDispatchers.IO)`), and global constants.
   - **`coroutine/`**: `@ApplicationScope` supervisor scope for long-lived application tasks.
   - **`model/`**: Value classes and core wrappers (`MediaId`, `Artwork`, `TimeRange`).
   - **`platform/`**: Contextual permission management (`PermissionManager`, `AndroidVersion`).
   - **`util/`**: Pure utility helpers (`TimeUtils`, `FileUtils`, `UriUtils`).

2. **`domain/`**
   - **`model/`**: Pure Kotlin models (`Song`, `Album`, `Artist`, `Playlist`, `LyricsLine`, `PlaybackState`, `RepeatMode`, `ShuffleState`, `VisualizerFrame`, `DiscoverResult`, `DownloadState`, `SongSource`).
   - **`repository/`**: Abstractions for data access (`MusicRepository`, `LyricsRepository`, `SettingsRepository`).

3. **`playback/`**
   - Application-level playback interface (`PlaybackController`). ExoPlayer is strictly encapsulated within the background service and never instantiated in Compose UI.

4. **`ui/`**
   - **`theme/`**: Design tokens (`Color.kt`, `Type.kt`, `Spacing.kt`, `Theme.kt`) derived directly from the ARCLUNE Master Design Sheet.
   - **`navigation/`**: Multi-destination navigation graph (`ArcluneNavGraph.kt`, `Routes.kt`) supporting bottom navigation across Home, Library, Discover, and Downloads, plus Player, Settings, and Search destinations.
   - **`components/`**: Reusable UI components including `EmptyState` and `MiniPlayer`.
   - **`home/`**, **`library/`**, **`discover/`**, **`downloads/`**, **`player/`**, **`search/`**, **`settings/`**: Modular MVVM screens and ViewModels.

---

## Visual Design Language

ARCLUNE's visual identity is derived directly from the **ARCLUNE Master Design Sheet**:
- **Palette**: Dark atmospheric surfaces (`#101010` primary background, `#1C1C1D` secondary surface, `#262528` elevated surface) with restrained Twilight Blue accent (`#00A7D4`).
- **Typography**: Geometric, light/medium typography hierarchy with ample negative space.
- **Iconography**: Thin-line minimal icons.
- **Empty States**: Elegant, informative states with contextual icons and clear guidance.

---

## Build & Setup

### Prerequisites
- JDK 17 or 21
- Android SDK (API 35, Build Tools 35.0.0)
- Gradle 8.13 (Gradle Wrapper included)

### Building the Project
```bash
./gradlew assembleDebug
```

### Running Unit Tests
```bash
./gradlew testDebugUnitTest
```

---

## Development Roadmap

- **Phase 1: Foundation** (Completed: Gradle, Hilt, Theme, Navigation, Domain Models, Unit Tests)
- **Phase 2: Local Music Library** (MediaStore, Permissions, Audio Metadata, Artwork)
- **Phase 3: Playback Engine** (Media3, ExoPlayer, MediaSession, Background Playback)
- **Phase 4: Main Player UI** (Atmospheric Player, Artwork, Scrubber, Controls)
- **Phase 5: Offline Lyrics** (LRC Parsing, Synchronized Display, Time Offset)
- **Phase 6: Real-time Visualizer** (AudioFX Visualizer, FFT Buffer Reuse, Canvas Rendering)
- **Phase 7: Personal Library** (Room Database, Favorites, Playlists, History)
- **Phase 8: Online Discovery** (Optional Legal Remote Catalog)
- **Phase 9: Authorized Downloads** (Media3 Cache, DownloadManager)
- **Phase 10: Full Offline Mode** (Seamless unification of downloaded and local media)
- **Phase 11: Performance Engineering** (Lazy loading, frame sampling, memory profiling)
- **Phase 12: Reliability & Edge Cases** (Corrupt media, permission revocation, process death)
- **Phase 13: Final UI/UX Polish** (Transitions, accessibility, dark & light themes)
- **Phase 14: Release** (R8/ProGuard, signed release artifacts)
