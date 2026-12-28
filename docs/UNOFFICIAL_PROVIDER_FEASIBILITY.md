# Unofficial Spotify & YouTube Music Provider Feasibility Audit (Phase C/D)

> **Scope:** Technical feasibility, functionality, reliability, and Media3/ExoPlayer integration audit for unofficial, community-developed, open-source Spotify and YouTube Music implementations in Arclune.
> **Constraints Verified:** Single `ExoPlayer` owned by `ArclunePlaybackService`, `PlaybackController` UI bridge, `QueueManager` authoritative queue, existing Room v12 schema (`arclune.db`), canonical identity & metadata/playback provenance separation.

---

## Executive Summary & Verdict

| Provider | Best Technical Candidate | Full-Track Audio? | Fits Single ExoPlayer? | Backend Required? | Verdict |
|---|---|---|---|---|---|
| **Spotify** | `devgianlu/go-librespot` (playback) + `SpotAPI` / Pathfinder (metadata) | **Conditional / Broken for many users:** Requires Premium account; newer accounts fail server-side audio-key exchange (`audio key 0 1`); streams are AES-128-CTR encrypted Ogg Vorbis with custom `0xa7` header | **Not directly:** No plain HTTP audio URLs; requires custom decrypting `DataSource` or local HTTP proxy bridging native Go/Rust code | Optional (or native Rust JNI / Go `gomobile` `.aar` on Android) | **NOT VIABLE** |
| **YouTube Music** | `MetrolistGroup/innertubex` + `quackjs` (with `NewPipeExtractor` as reference/fallback) | **Yes:** Returns adaptive M4A/Opus audio streams (`googlevideo.com` / SABR-UMP) without user login | **Yes:** Integrates cleanly into `ArclunePlaybackService`'s single `ExoPlayer` via `ResolvingDataSource` / `PlaybackResolutionCoordinator` | **No** (runs natively in Kotlin on Android via Ktor/OkHttp; optional backend/WebView only if `poToken` challenges escalate) | **READY WITH CONDITIONS** |

---

## Capability Comparison Table

| Capability | Spotify (Unofficial Open-Source) | YouTube Music (Unofficial Open-Source) |
|---|---|---|
| **Search** | Possible via internal GraphQL (`api-partner.spotify.com/pathfinder/v1/query`), fragile persisted `sha256Hash` queries; anonymous `get_access_token` disrupted by TOTP checks | **Full:** InnerTube `WEB_REMIX` `/youtubei/v1/search` with track/song, video, album, artist, and playlist filters |
| **Artist catalogue** | Metadata via `spclient` / Pathfinder (discography, top tracks, related artists) when authenticated | **Full:** InnerTube `browse` returns top songs, albums, singles/EPs, videos, bio, and related artists |
| **Album catalogue** | Metadata via `spclient` / Pathfinder (`hm://metadata/4/album` migrated to `spclient.wg.spotify.com`), multi-disc tracklists | **Full:** InnerTube `browse` returns complete tracklists, album art, year, and track order |
| **Track metadata** | Rich (`title`, `artist`, `album`, `durationMs`, `trackNumber`, `discNumber`, **ISRC** on catalog metadata) | Rich (`videoId`, `title`, `artist`, `album`, `durationMs`, `thumbnails`, `musicVideoType` ATV vs OMV); **no ISRC** |
| **Full-track playback** | **Severely restricted:** Strictly requires **Spotify Premium**; fails on many post-cutoff accounts (`audio key 0 1` error); Free accounts cannot stream decrypted tracks | **Yes:** Full-length adaptive audio (`mp4a`/AAC & `opus`/WebM) via InnerTube `/player` + cipher/n-param deobfuscation |
| **ExoPlayer compatibility** | **Low:** Encrypted CDN blobs require `AccessPoint` AES-128 key exchange, AES-128-CTR decryption, and stripping Spotify's `0xa7` Ogg header before ExoPlayer can decode | **High:** Direct HTTP `googlevideo.com` URLs or SABR/UMP chunks feed `ExoPlayer` via a `ResolvingDataSource` / `PlaybackDataSource` |
| **Android integration** | Heavy native bridge (`librespot` Rust JNI or `go-librespot` `gomobile` `.aar`), or remote backend proxy; `librespot-java` is archived/deprecated | **Native Kotlin:** `innertubex` (KMP/Android, Ktor + `quackjs` pure-Kotlin cipher solver) or `NewPipeExtractor` (Java/JVM) |
| **Authentication** | Mandatory user Spotify Premium session (`login5` / OAuth / `sp_dc` cookie / Zeroconf); no reliable anonymous playback | **Unauthenticated works** for search, metadata, and playback (`WEB_REMIX` + `ANDROID_VR`/client fallback); optional Google login only for user library |
| **Maintenance** | High churn: `librespot-java` deprecated; TOTP token checks broke web token scraping; server-side audio-key blocking remains unresolved for newer accounts | Active but requires ongoing updates: YouTube rotates `player.js` ciphers and `poToken` anti-bot checks, mitigated via `innertubex`/`quackjs` updates |

---

## Provider A — Spotify Deep Dive

### 1. Candidate Projects & Repository Links
1. **`librespot-org/librespot`** — `https://github.com/librespot-org/librespot` (Rust)
2. **`devgianlu/go-librespot`** — `https://github.com/devgianlu/go-librespot` (Go, `v0.10.x` series)
3. **`librespot-org/librespot-java`** — `https://github.com/librespot-org/librespot-java` (Java — **deprecated/archived**)
4. **`mopidy/mopidy-spotify`** — `https://github.com/mopidy/mopidy-spotify` (Python + GStreamer `gst-plugins-rs` / `spotifyaudiosrc`)
5. **`SpotAPI` (`Aran404/SpotAPI` / PyPI `spotapi`)** — `https://github.com/Aran404/SpotAPI` (Python)
6. **Android / Cross-Platform Clients Examined:**
   - **`team-spotube/spotube`** — `https://github.com/team-spotube/spotube` (Flutter/Compose Multiplatform)
   - **`brahmkshatriya/echo` + `echo-spotify-extension`** — `https://github.com/brahmkshatriya/echo` (Kotlin/Compose Android extension player)
   - **`vhaudiquet/BladePlayer`** — `https://github.com/vhaudiquet/BladePlayer` (Java Android player)

### 2. Verified Capabilities (Demonstrated vs. Assumed)
- **`librespot-org/librespot` (Rust):**
  - *Demonstrated:* Authenticates via `login5`/OAuth/Zeroconf; fetches track/album/artist/playlist metadata over `spclient.wg.spotify.com` (`librespot-metadata`); resolves CDN URLs (`FileId`), fetches 16-byte AES keys, decrypts AES-128-CTR chunks, strips Spotify's custom `0xa7`-byte Ogg Vorbis header (`AudioDecrypt` / `AudioFile`), and decodes Ogg Vorbis to PCM via `symphonia` (`librespot-playback` -> `rodio`/`cpal`/pipe sink).
  - *Not equivalent to HTTP stream providers:* Does **not** return a playable HTTP URL for ExoPlayer.
- **`devgianlu/go-librespot` (Go):**
  - *Demonstrated:* Pure-Go (`CGO_ENABLED=0`) modular subpackages (`ap`, `apresolve`, `login5`, `spclient`, `audio`). Fetches `spclient` metadata, includes experimental Pathfinder GraphQL search (`/search/tracks`, `/search/albums`), performs AES-128-CTR decryption, and strips Spotify's custom Ogg header.
  - *Limitation:* Designed as a Spotify Connect speaker daemon outputting to OS audio backends or pipes, not as a drop-in Android ExoPlayer URL provider.
- **`librespot-org/librespot-java` (Java):**
  - *Demonstrated:* Officially **deprecated/archived**; breaks on modern Spotify authentication/Mercury-to-SpClient migrations.
- **`mopidy/mopidy-spotify` (Python):**
  - *Demonstrated:* Requires Mopidy >= 4.0 and delegates 100% of audio streaming to GStreamer's Rust plugin `gst-plugins-rs` (`spotifyaudiosrc`, backed by `librespot`). Refresh tokens expire ~every 6 months and often require manual `librespot` `credentials.json` generation. Completely unsuitable for Android or ExoPlayer.
- **`SpotAPI` (Python):**
  - *Demonstrated:* Queries public/web Spotify endpoints (`pathfinder/v1/query`) for search/metadata/credits without a developer API key, using persisted GraphQL hashes or `sp_dc` cookies. Explicitly **does not** decrypt or stream full audio tracks.
- **`Spotube` & `Echo` (`echo-spotify-extension`):**
  - *Demonstrated reality:* `Spotube` does **not** stream audio from Spotify—it uses Spotify for metadata/playlists and resolves audio from YouTube / JioSaavn (the exact pattern Arclune is already building with Apple Music + full-stream providers). `Echo` users face persistent `librespot`/key errors on Spotify extensions and commonly fall back to metadata-only Spotify + YouTube Music playback via its Combine extension.

### 3. Search & Catalogue Support
- `librespot` (Rust) focuses on URI-based `spclient` metadata resolution (`Track`, `Album`, `Artist`, `Playlist`) rather than full consumer discovery search.
- `go-librespot` and `SpotAPI` access Spotify's internal `api-partner.spotify.com/pathfinder/v1/query` GraphQL endpoint for search, artist discographies, and album tracklists.
- **Fragility:** Pathfinder relies on client-versioned persisted `sha256Hash` query IDs that break when Spotify updates its web bundle, and anonymous token bootstrap (`open.spotify.com/get_access_token`) has been disrupted by server-side TOTP challenge checks (`400 Invalid TOTP`).

### 4. Full-Track Playback Support
- **Premium-only:** Neither `librespot` nor `go-librespot` supports Spotify Free accounts for on-demand decrypted streaming.
- **Server-side account cutoff (`audio key 0 1` error):** Spotify's backend enforces key-delivery restrictions where accounts created after server-side cutoffs fail to obtain decryption keys via `librespot` (`librespot_core::audio_key error audio key 0 1` / `Unable to load key`). This is a server-side gate, not a client bug.
- **No unauthenticated playback:** Cannot act as a background full-track resolver for arbitrary Arclune users searching `"ABC"` without forcing every user to log into a compatible legacy Spotify Premium account.

### 5. ExoPlayer Integration Feasibility
- **Incompatible with standard HTTP `ExoPlayer` (`DefaultHttpDataSource`):** Spotify CDN files are encrypted Ogg Vorbis blobs (`FileId`) requiring an active `AccessPoint` TCP/TLS session (`apresolve` + `login5`) to request per-track AES-128 decryption keys, decrypt bytes with AES-128-CTR, and strip the custom `0xa7` Ogg header.
- Using `librespot-playback` (`symphonia` -> PCM) directly would create a **second playback engine** outside `ArclunePlaybackService`, violating Arclune's architecture rules (`ArclunePlaybackService` sole `ExoPlayer` owner, `TeeAudioProcessor` visualizer, `QueueManager`).
- Feeding ExoPlayer would require compiling `go-librespot` (`gomobile` `.aar`) or `librespot` (Rust NDK JNI `.so`) and implementing a custom `DataSource` / local `127.0.0.1` HTTP decrypting stream bridge serving decrypted Ogg Vorbis bytes to ExoPlayer.

### 6. Authentication Requirements
- Requires end-user **Spotify Premium** login via `login5` / OAuth / Zeroconf or browser `sp_dc` cookie extraction.
- Anonymous web-player token retrieval is unreliable due to TOTP checks.

### 7. Android Integration Strategy (If Ever Pursued)
- Cannot run pure-Kotlin/JVM on Android because `librespot-java` is archived/broken.
- Would require either:
  1. Cross-compiling `devgianlu/go-librespot` subpackages (`ap`, `login5`, `spclient`, `audio`) via `gomobile` into an `.aar` exposing a stream reader to a custom ExoPlayer `DataSource`, OR
  2. Running a self-hosted backend service (extending Arclune's `backend/`) with a Premium account—which breaks multi-user isolation and still fails on newer accounts' `audio key` checks.

### 8. Maintenance & Compatibility Assessment
- `librespot-org/librespot` (Rust) and `devgianlu/go-librespot` (Go) are actively maintained, while `librespot-java` is dead.
- Despite active client maintenance, Spotify's server-side `audio key` restrictions and web TOTP token checks make unofficial playback unreliable across user accounts.

### 9. Technical Blockers
1. **No anonymous or Free-tier full playback** (fails Arclune's Search-to-Full-Playback goal where users play any searched song without external Premium credentials).
2. **Server-side `audio key 0 1` decryption failures** on newer Spotify accounts.
3. **`librespot-java` deprecated/archived** — no maintained JVM/Kotlin implementation exists.
4. **Encrypted custom-header Ogg format** incompatible with ExoPlayer without native Rust/Go JNI + custom `DataSource`/proxy.
5. **Fragile Pathfinder GraphQL persisted hashes & TOTP checks** for unauthenticated search/metadata.

### 10. Recommended Adapter Architecture (Spotify)
- **Recommendation: Do NOT implement an unofficial Spotify playback adapter.**
- Arclune's existing Apple Music / iTunes metadata + catalog architecture already fulfills Spotify's metadata role cleanly without login or fragile GraphQL hashes.
- **Verdict: `NOT VIABLE: no sufficiently workable implementation identified.`**

---

## Provider B — YouTube Music Deep Dive

### 1. Candidate Projects & Repository Links
1. **`MetrolistGroup/innertubex`** (+ `MetrolistGroup/quackjs`) — `https://github.com/MetrolistGroup/innertubex` (Kotlin Multiplatform, used by `MetrolistGroup/Metrolist` — `https://github.com/MetrolistGroup/Metrolist`)
2. **`TeamNewPipe/NewPipeExtractor`** — `https://github.com/TeamNewPipe/NewPipeExtractor` (Java/Kotlin, `v0.27.0`+)
3. **`z-huang/InnerTune` / `OuterTune/OuterTune` / `maxrave-dev/SimpMusic`** — `https://github.com/maxrave-dev/SimpMusic` (Kotlin Android FOSS YouTube Music clients using InnerTube + `NewPipeExtractor`/forks)
4. **`LuanRT/YouTube.js`** — `https://github.com/LuanRT/YouTube.js` (TypeScript/Node.js, with `@luanrt/googlevideo` for SABR/UMP)
5. **`sigma67/ytmusicapi`** — `https://github.com/sigma67/ytmusicapi` (Python)

### 2. Verified Capabilities (Demonstrated vs. Assumed)
- **`MetrolistGroup/innertubex` + `quackjs` (Kotlin):**
  - *Demonstrated:* Powers `Metrolist` on Android in production. Uses Ktor (OkHttp/CIO) to call YouTube Music's InnerTube endpoints (`/youtubei/v1/search`, `browse`, `next`, `player`), parses songs/albums/artists/playlists, deobfuscates `player.js` signature ciphers and `n`-transform throttling parameters in pure Kotlin (`quackjs`) without V8/JNI, and supports multi-client resolution (`WEB_REMIX`, `ANDROID_VR`, etc.) and SABR/UMP streaming into Media3 `ExoPlayer`.
- **`TeamNewPipe/NewPipeExtractor` (Java):**
  - *Demonstrated:* Mature JVM extractor supporting YouTube/YTM search, channel/artist, playlist, and `YoutubeStreamExtractor` audio stream extraction (`mp4a` / `opus`). Removed legacy Android/iOS client `PoTokenProvider` helpers in `v0.27.0` (Nov 2025) and appends `?pot=` tokens when supplied. Note: carries a heavy Rhino JS dependency and historically lagged behind cipher/poToken shifts compared to `innertubex` (prompting `Metrolist` to migrate from `NewPipeExtractor` to `innertubex` + `quackjs`).
- **`sigma67/ytmusicapi` (Python):**
  - *Demonstrated:* Metadata, search, artist/album/playlist browsing, and lyrics **only**. Explicitly **does not** extract or decrypt audio playback streams (requires pairing with `yt-dlp` on a backend).
- **`LuanRT/YouTube.js` (TypeScript/Node.js):**
  - *Demonstrated:* Full InnerTube client + `@luanrt/googlevideo` UMP/SABR streaming in Node/TypeScript. Could run inside Arclune's `backend/` Express adapter (`backend/package.json`), **not** natively in Android Kotlin.

### 3. Search & Catalogue Support
- **Search (`WEB_REMIX`):** `innertubex` supports scoped searches for Songs (`EgWKAQIIAWoKEAoQAxAEEAkQBQ%3D%3D`), Videos, Albums, Artists, and Playlists, cleanly separating official Audio Tracks (`ATV` / Song shelf) from user-uploaded music videos (`OMV`).
- **Artist & Album Catalogue:** InnerTube `browse` endpoints return Artist pages (top songs, albums, singles/EPs, related artists, thumbnails) and Album pages (ordered tracklists, release year, artist browse IDs).
- **Identifier caveat:** InnerTube does **not** return ISRCs. Matching against Apple Music/iTunes metadata must use Arclune's multi-signal `RecordingIdentityMatcher` (title, primary artist, duration `<= 10s`, album context, and strict exclusion of covers/remixes/live/karaoke/videos).

### 4. Full-Track Playback Support
- **Unauthenticated playback works:** Calling InnerTube `/youtubei/v1/player` with music-compatible client contexts (e.g., `ANDROID_VR` / `WEB_REMIX` + `quackjs` signature & `n`-parameter deobfuscation) returns full-length adaptive audio streams (`itag 140` M4A/AAC ~128kbps, `itag 251` Opus ~128–160kbps, or SABR/UMP segments).
- **Operational constraints:**
  - Direct `googlevideo.com` URLs carry an `expire` timestamp (~3–6 hours) and are **IP-bound** (Wi-Fi <-> Cellular switches can trigger `HTTP 403`).
  - YouTube increasingly tests `poToken` (Proof of Origin) anti-bot enforcement on certain client profiles/IPs, which can cause `HTTP 403` or `LOGIN_REQUIRED` on datacenter/flagged IPs if only `WEB_REMIX` is used without client fallback or a `poToken` generator.

### 5. ExoPlayer Integration Feasibility
- **High compatibility with `ArclunePlaybackService`:**
  - `ExoPlayer` natively plays adaptive M4A (`audio/mp4`) and Opus/WebM (`audio/webm`) streams over HTTPS.
  - Because `googlevideo.com` URLs expire and are IP-bound, **static URL caching breaks mid-queue**. Instead, `ArclunePlaybackService`'s existing `DefaultMediaSourceFactory` should wrap `DefaultHttpDataSource.Factory` with Media3's `ResolvingDataSource.Factory` (the exact pattern proven in `Metrolist`/`OuterTune`), resolving/refreshing the stream URI on demand when ExoPlayer opens the media item or retries after an HTTP `403` expiry—keeping **one** `ExoPlayer`, **one** `QueueManager`, and **one** `TeeAudioProcessor` visualizer pipeline.
  - Note: Also decouple `ArclunePlaybackService`'s currently hardcoded `"Referer" to "https://ccmixter.org/"` (`ArclunePlaybackService.kt:219`) so non-ccMixter streams (including `googlevideo.com`) receive appropriate headers.

### 6. Authentication Requirements
- **Optional (Not required for search, catalogue, or playback):** Works anonymously via unauthenticated InnerTube client contexts.
- User Google account cookies (`SAPISID`/`VisitorData`) are only needed for private library sync, which Arclune does not need (Arclune owns library state in Room v12).

### 7. Android Integration Strategy
- **On-device Kotlin (No backend required):**
  - Arclune **already** implements a partial `WEB_REMIX` InnerTube client in `app/src/main/java/com/arclune/data/lyrics/YouTubeMusicSearchLyricsProvider.kt` using existing OkHttp/Gson dependencies.
  - **Recommended path:** Integrate `MetrolistGroup/innertubex` + `quackjs` (or extract a clean, minimal Kotlin InnerTube `MusicProvider` + cipher module modeled on `innertubex` using OkHttp/Ktor) inside `app/` behind Arclune's `MusicProvider` + `CatalogCapabilities` interfaces.
  - **Backend fallback option:** Arclune's existing Node/TypeScript `backend/` (`express` 4.21) can optionally host `LuanRT/YouTube.js` as a secondary resolver if on-device cipher/`poToken` shifts temporarily break, though **IP-locking** on `googlevideo.com` means server-resolved URLs must either be proxied by the backend or resolved directly on the Android device's IP (making on-device Kotlin resolution strongly preferable).

### 8. Maintenance & Compatibility Assessment
- `MetrolistGroup/innertubex` + `quackjs` (`v0.13.x` / `0.1.4`) and `TeamNewPipe/NewPipeExtractor` (`v0.27.0`) are actively maintained against YouTube's 2025–2026 cipher and `poToken` changes.
- Because `innertubex` isolates InnerTube endpoints and `quackjs` isolates `player.js` cipher deobfuscation, upstream YouTube breakages typically require only bumping the `innertubex`/`quackjs` version or adjusting client context parameters without touching Arclune's UI, queue, or Room layers.

### 9. Technical Blockers & Mitigations
1. **Stream URL expiry (~3–6h) & IP-binding (`403 Forbidden`):**
   - *Mitigation:* Never store `googlevideo.com` URLs in Room or long-lived caches; store only `providerId = "ytm"` + `videoId` (`providerTrackId`) with a short in-memory TTL (`<= 2h`) and resolve dynamically via `SongResolver` + Media3 `ResolvingDataSource` on `403` / open.
2. **YouTube `player.js` cipher & `poToken` churn:**
   - *Mitigation:* Use `quackjs` for cipher/`n`-param deobfuscation, prioritize resilient music player clients (e.g., `ANDROID_VR` / fallback client rotation as in `innertubex`), and isolate provider failures in `PlaybackResolutionCoordinator` so other providers (`JioSaavn`, `Audius`, `Jamendo`, `Archive.org`, `NetEase`, `KuGou`) remain unaffected.
3. **Video/Cover/UGC pollution in search:**
   - *Mitigation:* Filter InnerTube search to official Songs (`ATV`) / Albums, extract duration & channel/artist, and enforce Arclune's `RecordingIdentityMatcher` strict variant rejection (rejecting live, remix, cover, karaoke, sped-up, and non-matching durations).
4. **Existing repo teardown test:**
   - *Codebase note:* `app/src/test/java/com/arclune/data/discovery/YouTubeTeardownVerificationTest.kt` currently asserts `NetworkModule.provideMusicProviderList` contains no `"youtube"` / `"youtubemusic"` provider. Integrating YouTube Music in Phase D requires intentionally updating/removing that guard test.

### 10. Recommended Adapter Architecture (YouTube Music)
```
[Apple Music / iTunes Metadata] (Selected Search Result — Source of Truth)
        │
        ▼ (CanonicalRecordingQuery: title, artist, album, durationMs)
[PlaybackResolutionCoordinator]
        │  concurrent fan-out alongside JioSaavn, Audius, Jamendo, etc.
        ▼
[YouTubeMusicProvider : MusicProvider, AlbumSearchCapable, AlbumDetailCapable,
                         ArtistSearchCapable, ArtistDetailCapable, ArtistAlbumsCapable, ArtistTracksCapable]
        │  backed by InnerTubeX / QuackJS (on-device Kotlin, OkHttp/Ktor)
        ├─► Search Songs (ATV only) -> RecordingIdentityMatcher (strict title+artist+duration+variant check)
        └─► Return PlaybackCandidate(providerId = "ytm", providerTrackId = videoId)
                │  (Metadata remains locked to Apple Music!)
                ▼
[PlaybackControllerImpl -> SongResolver -> ArclunePlaybackService (Single ExoPlayer)]
        └─► Media3 ResolvingDataSource resolves fresh googlevideo.com stream URI
            for "ytm:<videoId>" on playback start / 403 refresh
```

- **Verdict: `READY WITH CONDITIONS: viable with identified limitations.`**

---

## Final Summary & Next Phase Recommendation

1. **Best Spotify candidate:** `devgianlu/go-librespot` (for decrypted `spclient` playback) paired with Pathfinder/`SpotAPI` (for metadata) — **rejected as `NOT VIABLE`** for Arclune due to mandatory Premium login, server-side `audio key 0 1` blocks on newer accounts, deprecated `librespot-java`, and encrypted custom-header Ogg streams incompatible with ExoPlayer's HTTP pipeline.
2. **Best YouTube Music candidate:** **`MetrolistGroup/innertubex` + `MetrolistGroup/quackjs`** (`READY WITH CONDITIONS`), running natively in Kotlin on Android without a backend and feeding adaptive M4A/Opus audio directly into `ArclunePlaybackService`'s single `ExoPlayer` via `ResolvingDataSource`.
3. **Backend necessity:** **Not required** for YouTube Music (on-device IP resolution is actually superior because `googlevideo.com` URLs are IP-bound).
4. **Recommended next implementation phase:**
   - Proceed with **Checkpoint A (Search Relevance & Metadata Foundations)**, **Checkpoint G (Artwork Ambience Correction)**, and **Checkpoint B (Unified Playback Resolution Pipeline & Non-Blocking Status UI)** first, keeping Spotify excluded (`Checkpoint C = Deferred/Not Viable`), and then execute **Checkpoint D (YouTube Music `innertubex` Adapter + `ResolvingDataSource` + `YouTubeTeardownVerificationTest` update)** plugged directly into Checkpoint B's `PlaybackResolutionCoordinator`.
