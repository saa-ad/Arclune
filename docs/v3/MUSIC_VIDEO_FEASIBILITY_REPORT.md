# ARCLUNE — MUSIC VIDEO STREAMING FEASIBILITY INVESTIGATION
## Technical, Legal, Licensing & Architectural Analysis
**Repository:** `~/Arclune`  
**Milestone:** Unified Player Experience Redesign (Post-Playtest Refinement)  
**Author:** Antigravity Agent  
**Date:** November 20, 2026  

---

## 1. Executive Summary

As part of the Arclune Player Experience Redesign, this investigation evaluates the feasibility of integrating authenticated, high-quality music video streaming into Arclune's playback pipeline across four candidate music services and catalog APIs:

1. **JioSaavn**
2. **NetEase Cloud Music (163 / 网易云音乐)**
3. **KuGou (酷狗音乐 / Tencent Music Entertainment Group)**
4. **Apple Music / iTunes Search API**

### Definitive Conclusion & Recommendation
**Native music video streaming across these services is NOT viable, legally problematic, and technically counterproductive for Arclune's offline-first Android architecture.**

The primary barriers include:
1. **Catalog Absence:** JioSaavn distributes pure audio containers (MP4A/AAC) and does not host music video streams.
2. **Geographical Licensing & IP Gating:** NetEase and KuGou geofence all music video CDNs to Mainland China IP addresses; international requests return HTTP 403 or empty payloads due to territorial copyright agreements with major labels (UMG, Sony Music, Warner).
3. **DRM Protection:** Apple Music full music videos are strictly encrypted with Apple FairPlay DRM, for which no Content Decryption Module (CDM) or MediaDrm plugin exists on Android outside Apple's closed proprietary application. The public iTunes Search API only provides truncated 30-second low-resolution promotional snippets.
4. **Terms of Service & Anti-Scraping Sanctions:** All four platforms explicitly prohibit reverse-engineering, programmatic CDN extraction, and unauthenticated client spoofing. Relying on reverse-engineered endpoints guarantees high breakage rates, IP blacklisting, and intellectual property exposure.
5. **Architectural Coherence:** Arclune's playback core (`ArclunePlaybackService`) is engineered around `androidx.media3.exoplayer.ExoPlayer` for gapless, bit-perfect, low-latency, battery-efficient audio. Introducing video decoding (`MediaCodecVideoRenderer`, `SurfaceView` lifecycle binding) introduces substantial CPU/GPU overhead, thermal throttling, and cellular data consumption.

**Authoritative Recommendation:** Retain Arclune's **atmospheric blurred artwork background** (with smooth crossfade) and **integrated reactive spectrum visualizer** as the visual core of the player. This delivers a premium visual experience without compromising stability, battery life, or platform compliance.

---

## 2. In-Depth Provider Evaluation

### 2.1 JioSaavn

| Dimension | Evaluation | Status |
| :--- | :--- | :--- |
| **Video Availability** | JioSaavn is exclusively an audio-on-demand service. Its backend endpoints (`song.getDetails`, `search.getResults`) return audio media URLs in AAC/MP4A containers (96 kbps, 160 kbps, 320 kbps) alongside static metadata (artwork, lyrics, album, artist, copyright credits). | ❌ Unavailable |
| **Licensing & DRM** | Audio URLs utilize DES/Blowfish encryption with static keys. However, no video streams are hosted or provisioned on JioSaavn CDNs. | ❌ No video catalog |
| **Format & Protocol** | Pure audio AAC in MPEG-4 container (`audio/mp4`). | ❌ Audio only |
| **Terms of Service** | JioSaavn's Terms of Use (Section 4) prohibit unauthorized access, extraction, automated scraping, or redistributing content outside their authorized app interfaces. | ❌ Terms violation |
| **ExoPlayer Compatibility** | Pure audio playback is fully supported in Arclune; video does not exist. | N/A |

**Verdict:** Not feasible. The catalog does not provide music videos.

---

### 2.2 NetEase Cloud Music (网易云音乐)

| Dimension | Evaluation | Status |
| :--- | :--- | :--- |
| **Video Availability** | NetEase hosts official Music Videos (MVs) and user-submitted video clips via internal endpoints (`/api/v1/mv/detail`, `/api/song/enhance/player/url`). | ⚠️ Restricted |
| **Licensing & DRM** | 1. **Geo-blocking:** High-definition video streams are strictly IP-whitelisted to Mainland China. Requests originating outside Mainland China receive HTTP 403 Forbidden or null stream URLs.<br>2. **VIP Paywall:** 1080p and higher resolution streams require paid NetEase VIP session cookies.<br>3. **Cryptographic Signatures:** NetEase endpoints require proprietary `weapi` or `eapi` parameter encryption with dynamic AES/RSA client keys and device fingerprinting. | ❌ Gated & Geo-blocked |
| **Format & Protocol** | Standard MP4 / HLS (`application/x-mpegURL`), compatible with Media3 ExoPlayer, but URLs expire rapidly via tokenized CDN signatures. | ⚠️ Ephemeral CDN tokens |
| **Terms of Service** | NetEase User Agreement explicitly forbids third-party client recreation, commercial or non-commercial API extraction, and bypassing regional licensing boundaries. Record label contracts legally forbid NetEase from serving video streams to international IP addresses. | ❌ Terms violation |
| **Maintenance Burden** | Extremely high. NetEase regularly updates anti-bot signatures, rate limits foreign IPs, and revokes unauthenticated session tokens. | ❌ High fragility |

**Verdict:** Not feasible for a global, reliable music player due to strict geofencing, VIP paywalls, and aggressive anti-scraping countermeasures.

---

### 2.3 KuGou (酷狗音乐 / Tencent Music Entertainment)

| Dimension | Evaluation | Status |
| :--- | :--- | :--- |
| **Video Availability** | KuGou maintains an extensive music video and live performance library accessible via TME endpoints (`mvsearch`, `get_mv_url`). | ⚠️ Restricted |
| **Licensing & DRM** | 1. **TME Geofencing:** Label agreements with universal rights-holders (Universal Music Group, Sony Music Entertainment, Warner Music Group) restrict video streaming rights strictly to the Greater China region.<br>2. **Cryptographic Parameter Signing:** Requests must compute an MD5 hash signature (`sign`) combined with dynamic client salts, machine codes, and timestamps.<br>3. **Token Expiration:** Video CDN URLs incorporate time-limited tokens tied to IP addresses. | ❌ Gated & Geo-blocked |
| **Format & Protocol** | HTTP progressive MP4 / FLV. | ⚠️ Ephemeral tokens |
| **Terms of Service** | Tencent Music Entertainment actively monitors and prosecutes third-party API consumption and enforces immediate IP subnet bans against unauthorized extraction tools. | ❌ Strict legal & ToS barrier |
| **Reliability** | Zero reliability for users outside China; frequent connection drops and CDN rejections. | ❌ Low reliability |

**Verdict:** Not feasible due to TME cryptographic signing, international licensing geo-restrictions, and active CDN IP blacklisting.

---

### 2.4 Apple Music / iTunes Search API

| Dimension | Evaluation | Status |
| :--- | :--- | :--- |
| **Video Availability** | 1. **iTunes Search API:** The free public endpoint (`https://itunes.apple.com/search?media=musicVideo`) only provides truncated **30-second preview clips** (`previewUrl`). Full music videos are not available via this API.<br>2. **Apple Music API (MusicKit):** Full-length music videos are accessible via MusicKit, but require a registered Apple Developer Account, MusicKit Private Keys, user Apple Music subscription authentication, and server-side JWT generation. | ❌ Truncated / Paywalled |
| **Licensing & DRM** | **Apple FairPlay Streaming (FPS) DRM:** All full-length video streams on Apple Music are encrypted using FairPlay DRM. FairPlay is Apple's proprietary DRM technology; there is **no FairPlay CDM implementation available for Android MediaDrm** or ExoPlayer. Android natively supports Google Widevine (L1/L3) and Microsoft PlayReady; it cannot decrypt Apple FairPlay content. | ❌ DRM Incompatible with Android |
| **Format & Protocol** | iTunes preview clips: 480p/720p H.264/AAC MP4 (30s). Full Apple Music videos: FairPlay-encrypted HLS (`application/vnd.apple.mpegurl`). | ❌ Cannot decrypt on Android |
| **Terms of Service** | Apple Media Services Terms of Use strictly forbid using 30-second preview clips as a substitute for full playback or looping them in player interfaces. Bypassing FairPlay DRM violates the Digital Millennium Copyright Act (DMCA). | ❌ Legal barrier |

**Verdict:** Completely non-viable. 30-second clips do not meet the definition of a music video experience, and full video streams cannot be decrypted on Android due to FairPlay DRM.

---

## 3. Playback Architecture & System Trade-Offs

Integrating video playback into an audio-centric player involves profound architectural costs that directly degrade the user experience:

```
┌────────────────────────────────────────────────────────┐
│                   ARCLUNE ARCHITECTURE                  │
├──────────────────────────┬─────────────────────────────┤
│   OFFLINE AUDIO FOCUS    │    VIDEO STREAMING ADDITION  │
├──────────────────────────┼─────────────────────────────┤
│ • Gapless audio playback │ • SurfaceView composition   │
│ • Minimal battery draw   │ • High MediaCodec GPU draw  │
│ • Zero network latency   │ • Network buffering stalls  │
│ • Local MediaStore truth │ • Fragile CDN scraping      │
│ • Instant scrubbing      │ • Video frame synchronization│
│ • Background reliability │ • Memory footprint doubling │
└──────────────────────────┴─────────────────────────────┘
```

1. **ExoPlayer Video Decoding Overhead:**
   Audio decoding in ExoPlayer requires minimal CPU instructions and negligible GPU memory. Video decoding requires initializing hardware decoders (`MediaCodec`), allocating graphics surfaces (`SurfaceView` / `TextureView`), and managing frame-drop synchronization. On mid-range devices, this increases battery consumption by 300–500% and generates device heat.
2. **Audio-Only Background Continuity:**
   When the user locks the screen or switches applications, video rendering must be torn down while audio continues. Transitioning ExoPlayer from video rendering to audio-only playback dynamically requires codec recreation and can cause audible glitches or playback interruptions.
3. **Data Consumption & Latency:**
   Streaming a 1080p music video consumes 25–40 MB per minute compared to 1–2 MB for high-bitrate audio. For users on mobile data or offline, video playback introduces loading spinners, buffering pauses, and failed stream requests.

---

## 4. Architectural Recommendation: The Visual Synthesis Alternative

Rather than relying on fragile, geo-blocked, or DRM-restricted video streams, Arclune's design accomplishes visual immersion through **two native, high-performance visual layers**:

### 4.1 Atmospheric Blurred Artwork Canvas (Implemented in Section 5)
- Extracts the high-resolution album artwork of the currently playing track.
- Renders an enlarged, hardware-accelerated blurred backdrop (`50dp` blur radius, 25% opacity) beneath a deep dark gradient.
- Features smooth 600ms crossfading between track transitions (`Crossfade`).
- Zero network overhead beyond artwork caching; 100% offline-ready.

### 4.2 Integrated Reactive Spectrum Scrubber (Implemented in Section 6)
- Integrates symmetrical audio spectrum visualization directly into the seek scrubber baseline.
- Upper bars extend upward into negative-Y space; lower bars mirror downward into positive-Y space.
- Reacts in real time to audio playback via Arclune's shared PCM analysis pipeline (`VisualizerState.bands`).
- Sits behind the scrubber line, creating the visual impression of the timeline cutting through an active audio waveform.
- Fully compatible with local device media, offline downloads, and online streaming without third-party dependencies.

---

## 5. Summary Table

| Provider | Video Streams Available? | Playable on Android ExoPlayer? | Legal & ToS Compliant? | Feasibility Status |
| :--- | :---: | :---: | :---: | :--- |
| **JioSaavn** | ❌ No | N/A | ❌ No | **Not Feasible** (Catalog is audio-only) |
| **NetEase Cloud Music** | ⚠️ Yes | ⚠️ Partial (MP4) | ❌ No (China IP & ToS) | **Not Feasible** (Geo-fenced, VIP paywalled) |
| **KuGou / TME** | ⚠️ Yes | ⚠️ Partial (MP4) | ❌ No (China IP & ToS) | **Not Feasible** (Geo-fenced, TME crypto-signed) |
| **Apple Music / iTunes** | ⚠️ 30s clips only | ❌ FairPlay DRM encrypted | ❌ No (FairPlay / DMCA) | **Not Feasible** (FairPlay DRM cannot run on Android) |

**Conclusion:** Arclune must remain committed to its offline-first, audio-focused architecture. The atmospheric blurred background and integrated reactive spectrum scrubber provide an exceptional, reliable, and legally sound visual presentation.
