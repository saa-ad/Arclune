# ARCLUNE

> **Latest Local Debug Playtest Build — `v2.1.0` (`versionCode = 3`)**
>
> Local APK: `debugAPK/arclune-redesigned-v2.1.0-vc3-queue-reorder-settings-debug.apk` (`com.arclune.redesigned` • `v2.1.0`, versionCode `3`) — not yet pushed to a GitHub release/branch.
> Previous published GitHub test release: [`Arclune-V3`](https://github.com/shamshir-ke-abba/Arclune/releases/tag/Arclune-V3) (`v2.0.0`, versionCode `2`).
>
> Installs side-by-side with the stable `com.arclune` build.

ARCLUNE is an offline-first Android music player built with Jetpack Compose, Material 3, Media3/ExoPlayer, Room, and Hilt, accompanied by an optional web client in [`web/`](web/).

---

## Key Features

- **Unified Local Library** — Device music (MediaStore) and ARCLUNE downloads share one unified library with deduplication and offline-first playback.
- **Immersive Collection Screens** — Artwork-tinted atmospheric backdrops and smooth scroll-linked collapsing headers shared across **Album Detail**, **Artist Detail**, and **Playlist Detail** (with reduced-motion support).
- **Playlists & Curated Collections** — Create, rename, delete, set custom covers, auto-generate collages, add songs, reorder tracks (persisted in Room), bookmark playlists, and get playlist-aware recommendations. Curated gift playlists remain clearly separated from personal playlists.
- **Unified Bookmarks** — Single Room-backed source of truth (`bookmarks`, DB v14) covering **Songs, Albums, Artists, and Playlists** with deduplication, accurate live counts (`All`, `Songs`, `Albums`, `Artists`, `Playlists`), sorting (`Recently bookmarked`, `Alphabetical`, `Recently released`), and offline metadata fallback.
- **Discover & Search** — Provider-prioritized search ranking (YouTube Music > JioSaavn > secondary providers > Apple Music preview), playability filtering so confirmed-unplayable results are excluded, preview indicators, download eligibility gating, and search history.
- **Your Activity Dashboard** — Real listening history insights including total listening time, tracks played, daily activity strip, **Most Played Playlist** with playback provenance (`playlistId`), recently played rail, top songs/artists podiums, and top albums.
- **Synchronized Lyrics** — `.lrc` parsing, synchronized playback tracking, timing offset adjustment, and immersive lyrics view.
- **Real-Time Audio Visualizer** — FFT spectrum analyzer with buffer reuse and reactive Canvas rendering.
- **Adaptive Settings & UI** — Responsive single-column layout on narrow phones and paired side-by-side cards on wider/landscape screens, preserving full touch-target accessibility.

---

## Navigation

Primary 4-tab bottom navigation:
1. **Home** — Personalized overview, quick resume, recent music, and local recommendations.
2. **Discover** — Search, landing collections, and playlists.
3. **Library** — Songs, Albums, Artists, Downloads, Playlists, and **Bookmarks**.
4. **Activity** — Listening statistics, history, and Most Played Playlist.

Secondary destinations include **Playlist Detail**, **Album Detail**, **Artist Detail**, **Bookmarks**, **Playlists**, **Downloads**, **Settings**, **About**, and the expandable **Full Player** sheet.

---

## Architecture

```
Compose UI  ──>  ViewModel  ──>  Domain UseCases  ──>  Repositories  ──>  Data Sources (MediaStore, Room, DataStore)
     │                                                     │
     ▼                                                     ▼
PlaybackController ──> MediaController ──> MediaSession ──> ArclunePlaybackService ──> ExoPlayer
```

### Module Structure (`app/src/main/java/com/arclune/`)
- **`core/`** — Dispatchers, `Result`, value classes (`MediaId`), permission helpers, and pure utilities (`TimeUtils`).
- **`data/`** — Room database (`ArcluneDatabase` v14 with migrations `1→2` through `13→14`), DAOs, MediaStore/download/saved-track data sources, catalog providers, and repository implementations.
- **`domain/`** — Pure Kotlin models (`Song`, `Album`, `Artist`, `Playlist`, `BookmarkModels`, `PlaybackState`), search ranking & playability filtering, recommendation engine, repository interfaces, and use cases.
- **`playback/`** — `PlaybackController`, `PlaybackResolutionCoordinator`, and `ArclunePlaybackService` (sole owner of `ExoPlayer` and `MediaSession`).
- **`ui/`** — Jetpack Compose screens and ViewModels (`home`, `discover`, `library`, `playlists`, `bookmarks`, `activity`, `player`, `downloads`, `settings`, `navigation`, `components`, `theme`).

### Other Directories
- **`web/`** — ARCLUNE Web client implementation and docs.
- **`backend/`** — Supporting backend services.
- **`debugAPK/`** — Phase-specific debug APK workflow for manual device playtesting.
- **`docs/`** — Engineering audits, implementation reports, and release checklists.

---

## Build & Test

### Prerequisites
- JDK 17 or 21
- Android SDK (API 35, `minSdk 26`)
- Gradle 8.13 (Gradle Wrapper included)

### Commands
```bash
# Build debug APK
./gradlew assembleDebug

# Run all unit tests
./gradlew testDebugUnitTest

# Install debug build via ADB
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

---

## Test Release Installation

1. Open the [`Arclune-V3` release page](https://github.com/shamshir-ke-abba/Arclune/releases/tag/Arclune-V3) on your Android device (or download the APK directly).
2. Install `arclune-redesigned-v2.0.0-vc2-playlist-bookmarks-debug.apk` (allow *Install unknown apps* if prompted).
3. Because the debug application ID is `com.arclune.redesigned`, it will not overwrite a stable `com.arclune` installation.

---

## Licenses

See [`LICENSE`](LICENSE) and [`THIRD_PARTY_LICENSES.md`](THIRD_PARTY_LICENSES.md).
