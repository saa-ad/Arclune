# Stage 18 — Evidence Index and Artifact Catalog

**Device:** Samsung Galaxy M21 (SM-M215F)  
**ADB Serial:** `RZ8N70Z9BEZ`  
**Phase:** 10C  
**Evidence Root:** `docs/phase-10c/evidence/`  

---

## 1. Visual Screenshots (Hardware PNG Captures)

All screenshots were acquired via the non-corrupting two-step capture protocol (`screencap -p /sdcard/...` -> `adb pull` -> `adb shell rm`) and validated for the PNG header.

| Screenshot File | Resolution | Subsystem | Description |
|---|---|---|---|
| `evidence/launch/m21_launch.png` | 1080x2340 | Onboarding / Startup | Initial onboarding presentation upon cold launch on physical M21. |
| `evidence/launch/m21_home.png` | 1080x2340 | Home Screen | Interactive Home screen with Continue Listening, Recently Added, Albums, Artists. |
| `evidence/playback/m21_playback.png` | 1080x2340 | MiniPlayer Playback | MiniPlayer active above bottom navigation with Pause button and track metadata. |
| `evidence/playback/m21_player.png` | 1080x2340 | Full Player | Expanded Full Player showing live timeline (`0:28 / 3:04`), Hindi synchronized lyrics. |
| `evidence/lockscreen/m21_wake.png` | 1080x2340 | Lockscreen / Keyguard | Background playback surviving screen lock and Doze mode. |
| `evidence/search/m21_search_initial.png`| 1080x2340 | Unified Search | Initial search landing page with Quick Search genre tags and filter pills. |
| `evidence/search/m21_search_skyfall.png`| 1080x2340 | Unified Search | Dual-section search results (`Online Catalog (25)`) with provider badges (`NetEase`, `ccMixter`). |
| `evidence/lyrics/m21_lyrics_skyfall.png`| 1080x2340 | Lyrics View | Online track lyrics resolution view. |
| `evidence/lyrics/m21_lyrics_unavailable.png`| 1080x2340 | Lyrics Fallback | Explicit *"Lyrics not available for this track"* clean fallback state. |
| `evidence/visualizer/m21_visualizer.png`| 1080x2340 | Visualizer Settings | Visualizer configuration screen with FFT Spectrum Bars, Audio Halo, Sensitivity. |
| `evidence/visualizer/m21_vis_active.png` | 1080x2340 | Visualizer Rendering | Active audio visualizer rendering concurrently with audio playback. |
| `evidence/discover/m21_discover.png` | 1080x2340 | Discover Screen | Curated genre exploration grid (*Ambient, Classical, Electronic, Lo-Fi, etc.*). |
| `evidence/discover/m21_discover_lofi.png`| 1080x2340 | Discover Progressive | Aggregated multi-provider results (`ONLINE CATALOG (68)` tracks). |
| `evidence/library/m21_library.png` | 1080x2340 | Library Screen | Restructured Library showing top shelf cards (*Favorites, Playlists*) and 4 content tabs. |
| `evidence/library/m21_lib_downloads.png`| 1080x2340 | Downloads Tab | Empty initial Downloads state. |
| `evidence/library/m21_lib_albums.png` | 1080x2340 | Albums Tab | MediaStore albums grid. |
| `evidence/library/m21_lib_artists.png` | 1080x2340 | Artists Tab | MediaStore artists list. |
| `evidence/library/m21_lib_favs.png` | 1080x2340 | Favorites Shelf | Loved tracks collection view. |
| `evidence/library/m21_lib_playlists.png`| 1080x2340 | Playlists Shelf | Custom user playlists view. |
| `evidence/library/m21_downloads_tab.png`| 1080x2340 | Offline Downloads | Downloaded track (`Skyfall Blue Final` • Wyatt) verified under Downloads. |

---

## 2. UI Automator Hierarchy Dumps (XML Evidence)

| XML Dump File | Screen / State | Key Verification Data |
|---|---|---|
| `evidence/launch/m21_dump.xml` | Onboarding | Buttons `Skip` and `Next`, introductory text. |
| `evidence/launch/m21_home_dump.xml` | Home Screen | Indexing of local tracks (`Maikhana`, `Track-4`). |
| `evidence/playback/m21_pb_dump.xml` | MiniPlayer Active | Transport controls: `desc="Pause"`, `desc="Next track"`. |
| `evidence/playback/m21_fullplayer_dump.xml` | Full Player Screen | Hindi Devanagari lyrics text, timeline text `0:28 / 3:04`. |
| `evidence/playback/m21_fg_dump.xml` | Full Player Foreground | Transport buttons (`Pause`, `Next track`, `Previous track`, `Shuffle`). |
| `evidence/search/m21_search_dump.xml` | Search Initial | EditText bounds `[189,104][1038,241]`, quick tags. |
| `evidence/search/m21_search_skyfall.xml` | Search Results | Online tracks, durations, provider pills, download buttons. |
| `evidence/discover/m21_discover_dump.xml` | Discover Initial | Curated genre cards. |
| `evidence/discover/m21_lofi_res.xml` | Discover Loading | Phase 10B loading text: *"Chasing that melody…"*. |
| `evidence/discover/m21_lofi_complete.xml`| Discover Loaded | 68 aggregated remote items from iTunes, ccMixter, Jamendo, JioSaavn. |
| `evidence/library/m21_lib_dump.xml` | Library Default | Top shelf cards and 4 content tabs. |
| `evidence/library/m21_dl_ready.xml` | Search Download Buttons | Verified presence of `desc="Download Skyfall Blue Final"`. |
| `evidence/library/m21_dl_tab.xml` | Downloads Tab Online | Verified track presence in database after WorkManager completion. |
| `evidence/library/m21_dl_off.xml` | Downloads Tab Offline | Verified downloaded track accessible with zero active network connections. |

---

## 3. Logcat and System Instrumentation Telemetry

- **Playback Latency Timestamps:** Local track dispatch in 75ms; ready in 698ms; AudioTrack start in 870ms. Downloaded track ready in 87ms; isPlaying in 88ms.
- **MediaSession Dumpsys:** Verified `state=PLAYING(3)` across backgrounding, lockscreen, and Doze.
- **GFXInfo Frame Stats:** 11,186 frames rendered; 7.21% janky frames; median 36ms; 50th GPU percentile 18ms.
- **Meminfo Telemetry:** Total PSS 253 MB; Java heap 24.9 MB; Native heap 25.1 MB; Graphics 60.1 MB.
- **Thermal Service Telemetry:** Battery temp 36.1°C; BIG core 47.0°C; G3D 45.0°C; Thermal Status 0 (Normal).
