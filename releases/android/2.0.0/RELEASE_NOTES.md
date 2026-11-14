# Arclune Android Release Notes — V2.0.0

**Release Tag:** `v2.0.0`  
**Package Name / Application ID:** `com.arclune.redesigned`  
**Version Code:** `2`  
**Version Name:** `2.0.0`  
**Minimum Android Version:** Android 8.0 Oreo (API Level 26)  
**Target Android Version:** Android 15 (API Level 35)  
**Release Artifact:** `releases/android/2.0.0/Arclune-Android-2.0.0.apk`  
**SHA-256 Checksum:** `8fa6b6c356b5a40ac10c733306864c12782c4f2d5c6d28fee73fd6769dbf2c42`  
**Signing Certificate SHA-256 Digest:** `8fad5ada8f693418cd01fa3b5d6582c39c26226c7e612bf89c7b2f11ba128994`  

---

## 1. Overview & Major User-Facing Improvements

Arclune V2.0.0 is the official production release of the Arclune Redesign, establishing a refined offline-first Android music experience.

Key highlights include:
- **Atmospheric Visual Identity:** Dark graphite surfaces (`#121113`) coupled with classic crimson accents (`#C2183A`), custom Frutiger-Aero inspired glass cards, subtle blur backdrops, and fluid layout hierarchy.
- **Hardware-Accelerated Real-Time Visualizer:** Zero-allocation 60 FPS PCM/FFT spectrum visualizer directly coupled to ExoPlayer audio session output with customizable sensitivity and rendering modes (Spectrum Bars, Audio Halo, Oscilloscope).
- **Curated Playlists & Onboarding:** Seamless synchronization of developer-curated playlists directly from the shared web single-source-of-truth, alongside custom playlist creation and track management.
- **Unified MediaStore & Local Storage Management:** Deep indexing of internal device storage, instant cold launch, and robust permission handling for Android 8.0 up to Android 15.

---

## 2. Playback & Queue Improvements

- **Dedicated Foreground Media Service:** `ArclunePlaybackService` securely controls ExoPlayer and Android `MediaSessionCompat`, ensuring persistent background playback across system sleep and app switching.
- **Unbiased Queue Cycling:** Continuous Fisher-Yates cycle shuffle manager with repetition boundary defense, preventing repeat tracks across shuffle loops while maintaining natural navigation order.
- **Gapless & Non-Corrupting Playback:** Defensive stream URI resolution prevents playback crashes when external streams or corrupted audio files are encountered.
- **System Media Integration:** Lockscreen controls, notification shade media actions, Bluetooth AVRCP metadata sync, and graceful audio focus handling (pause on disconnect/ducking on notifications).

---

## 3. Lyrics Engine & Synchronization

- **Multi-Provider Waterfall Pipeline:** Automatic fallback architecture querying AMLL, LRCLIB, JioSaavn, NetEase, KuGou, and Jamendo.
- **Word-by-Word & Line-by-Line Tracking:** Syllable-accurate TTML parser and LRC synchronized lyric engine with active line auto-scrolling and manual line scrubbing.
- **Manual Lyrics Search & Offset Correction:** In-player lyrics chooser allowing users to manually search alternate lyrics candidates or apply millisecond time offset corrections.
- **Domain-Scoped Transport Isolation:** Cleartext network exceptions for legacy mobile lyric CDNs (e.g., KuGou) are strictly sandboxed in `network_security_config.xml`.

---

## 4. Recommendation System Status & Limitations

- **Engine Architecture:** Offline-first, client-side heuristic engine (`PlaylistRecommendationEngine`) executing multi-factor affinity scoring based on:
  - Genre, mood, and style keywords (+0.35)
  - Artist affinity (+0.25)
  - Tempo / duration similarity proxy (+0.15)
  - Lyrical presence match (+0.15)
  - Album affinity (+0.10)
- **Diversity Rules:** Enforces a maximum cap of two tracks per artist to preserve playlist freshness, with dynamic composition fingerprint caching.
- **Known Limitations:** The recommendation system operates purely locally over cached candidates and device library media. If the device library is small or tags lack metadata, recommendation diversity is limited to the available local pool.

---

## 5. Network Provider Status & Availability

- **Jamendo API:** Operational. Successfully tested and responding with valid search payloads using authorized client ID credentials.
- **iTunes Search API:** Operational. High availability global preview stream search.
- **ccMixter & Internet Archive:** Operational. Creative Commons streaming and public domain catalog queries.
- **JioSaavn:** Operational. High-speed Indian regional catalog queries and streaming previews.
- **NetEase Music:** Operational with overseas limitations. International copyright-restricted catalog entries may return empty playback URLs for overseas IPs; the player safely detects and reports these without playback failure.
- **KuGou Mobile CDN:** Operational over domain-isolated HTTP port 80; mobile lyrics resolve in ~236ms.

---

## 6. Installation & Verification

- **Package Identity:** `com.arclune.redesigned`
- **Version:** `2.0.0` (Version Code `2`)
- **Compatibility:** Android 8.0 (API 26) through Android 15 (API 35)
- **Upgrade Path:** Direct in-place upgrade over V1.0.0 (`com.arclune.redesigned`, versionCode 1). Preserves all Room database tables, user playlists, favorites, and settings.
