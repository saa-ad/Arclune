# ARCLUNE V3 — MUSIC PROVIDER & EXTERNAL ECOSYSTEM RESEARCH

> **Authoritative Specification & Reference Document**  
> **Repository Baseline**: Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Target Version**: V3.0.0 Architecture & Planning  
> **Author**: Antigravity Assistant  
> **Date**: November 2026  
> **Status**: APPROVED RESEARCH BASELINE (Zero Source Code Mutations)

---

## 1. Executive Summary

Arclune V3 aims to establish a transparent, reliable, and legal music streaming, lyrics, and discovery ecosystem.

This document synthesizes forensic findings from the active repository with verified upstream API investigations conducted on November 17, 2026. Every candidate service is evaluated against actual technical feasibility, developer policies, rate limits, audio formats, and licensing rules.

No provider is assumed to provide unrestricted streaming. Providers that restrict playback to 30-second clips (e.g. Deezer, iTunes) or gate full playback behind paid proprietary SDKs are classified as **Preview / Metadata Only** or **Rejected**, ensuring the player never promises full playback when upstream services do not permit it.

---

## 2. Existing Providers Assessment

### 2.1 JioSaavn
- **Status in Repo**: Active on Android ([`JioSaavnNativeProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/jiosaavn/JioSaavnNativeProvider.kt)) and Backend ([`JioSaavnProvider.ts`](file:///home/saad/Arclune/backend/src/providers/JioSaavnProvider.ts)).
- **Official Documentation**: None (Public web endpoints reverse-engineered from JioSaavn Web Client `web6dot0`).
- **Endpoint Structure**: `https://www.jiosaavn.com/api.php`
  - Search: `__call=search.getResults&api_version=4&_format=json&ctx=web6dot0&q={query}&n={limit}`
  - Track Details: `__call=song.getDetails&api_version=4&_format=json&ctx=web6dot0&pids={trackId}`
  - Lyrics: `__call=lyrics.getLyrics&api_version=4&_format=json&ctx=web6dot0&lyrics_id={id}`
- **Authentication**: None required. Custom `User-Agent` and headers required.
- **Search Capability**: High precision for Indian, Bollywood, Punjabi, and South Asian regional music. Moderate for Western catalog unless language parameters are explicitly configured.
- **Metadata Capability**: Rich metadata: high-resolution artwork (upgradable to 500x500), album name, artists map, release year, duration, copyright label.
- **Streaming Capability**: Full track streaming. Resolves DES-ECB encrypted media URL using key `38346591` with PKCS7 padding. Yields direct MP4/AAC stream at 320kbps (`_320.mp4`) or 160kbps (`_160.mp4`). Stream URLs support HTTP range requests (`Accept-Ranges: bytes`) and CORS (`Access-Control-Allow-Origin: *`).
- **Lyrics Availability**: Available for many tracks (`has_lyrics == "true"`), returning plain text with occasional timestamp structures.
- **Observed Failures & Risks**:
  1. *Extreme Latency*: Upstream search/details requests frequently take **5,000ms to 11,000ms**, triggering timeouts on frontend clients configured with a 10-second ceiling.
  2. *Regional Language Bias*: Queries for international artists default to Indian regional covers unless language filters are explicitly applied.
  3. *CDN Link Expiry*: Akamai/Azure CDN URLs expire after hours/days; saved offline entities must refresh stream URLs via `getTrack`.
- **Integration Complexity**: Medium (requires DES decryption, custom retry loops, and language preference controls).
- **Recommendation**: **MAINTAIN & HARDEN (Phase 1 Priority)**. Fix client timeouts, add language parameter controls, and implement dynamic stream re-resolution.

---

### 2.2 Jamendo
- **Status in Repo**: Active on Android ([`JamendoMusicProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/jamendo/JamendoMusicProvider.kt)) and Web ([`JamendoApiClient.ts`](file:///home/saad/Arclune/web/src/services/api/JamendoApiClient.ts)).
- **Official Documentation**: [https://developer.jamendo.com/v3.0](https://developer.jamendo.com/v3.0)
- **Endpoint Structure**: `https://api.jamendo.com/v3.0/`
  - Tracks: `/tracks/?client_id={id}&format=json&limit={limit}&search={query}`
  - Track Details: `/tracks/?client_id={id}&format=json&id={trackId}`
  - Feeds / Trending: `/tracks/?client_id={id}&format=json&order=popularity_total`
- **Authentication**: Client ID (`client_id`) parameter passed in query string.
- **Search Capability**: Excellent for independent, Creative Commons, royalty-free, and niche artists. Zero commercial Top 40 / Major Label coverage.
- **Metadata Capability**: Complete: artist name, album name, release date, 300x300 artwork, Creative Commons license URL.
- **Streaming Capability**: Full track MP3 streaming (`audio` field, e.g. `format=mp31` or `format=mp32`). Streams return HTTP 200/206 with `content-type: audio/mpeg`.
- **Download Capability**: Officially permitted for tracks where `audiodownload_allowed == true` via direct `audiodownload` URL.
- **Lyrics Availability**: Limited plain text lyrics available on specific independent releases.
- **Observed Failures & Risks**:
  1. *Web Suspended Application*: Web client uses `56d30c95`, which Jamendo has officially suspended (Code 11: `Jamendo Api Suspended Application Error`).
  2. *Android Client ID Fallback*: Build configuration falls back to `"YOUR_JAMENDO_CLIENT_ID"`, causing failure whenever `local.properties` is absent.
  3. *Rate Limits*: Unregistered/free client IDs are subject to strict per-minute call quotas.
- **Integration Complexity**: Low (standard REST API with JSON responses).
- **Recommendation**: **MAINTAIN & RESTORE (Phase 2 Priority)**. Re-issue valid developer credentials, consolidate environment variable handling across Android and Web, and gracefully handle suspended/rate-limited responses.

---

### 2.3 NetEase Cloud Music (163 Music)
- **Status in Repo**: Active on Android ([`NetEaseMusicProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/netease/NetEaseMusicProvider.kt)) and Backend ([`NetEaseProvider.ts`](file:///home/saad/Arclune/backend/src/providers/NetEaseProvider.ts)).
- **Official Documentation**: None (Community-documented Web/EAPI endpoints).
- **Endpoint Structure**: `https://music.163.com/api/`
  - Search: `/cloudsearch/pc?s={query}&type=1&offset=0&limit={limit}`
  - Player URL: `/song/enhance/player/url`
  - Lyrics: `/song/lyric?id={id}&lv=1&kv=1&tv=-1`
- **Authentication**: None for basic search; uses spoofed client headers and cookies (`os=pc`).
- **Search Capability**: Massive Asian and international catalog.
- **Metadata Capability**: Rich metadata, high-resolution artwork, detailed album/artist structures.
- **Streaming Capability**: Full streaming for permitted open tracks; **zero streaming for copyrighted international music when accessed from overseas IPs**. Non-China IPs receive 200 OK with empty stream payloads or `code: 404`.
- **Lyrics Availability**: Outstanding synced LRC lyrics (`lyric`) and translated lyrics (`tlyric`).
- **Observed Failures & Risks**:
  1. Overseas IP geofencing blocks commercial streams.
  2. API requires backend proxy on Web due to CORS.
- **Integration Complexity**: Medium-High (crypto signing / payload structures).
- **Recommendation**: **STABILIZE AS SECONDARY / LYRICS-PRIMARY (Phase 3)**. Retain for lyrics waterfall and Chinese/open catalog; do not rely on it as a primary international audio stream source for Western music.

---

### 2.4 KuGou Music
- **Status in Repo**: Active on Android ([`KuGouMusicProvider.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/kugou/KuGouMusicProvider.kt)) and Backend ([`KuGouProvider.ts`](file:///home/saad/Arclune/backend/src/providers/KuGouProvider.ts)).
- **Official Documentation**: None (Legacy mobile API endpoints).
- **Endpoint Structure**:
  - Search: `http://songsearch.kugou.com/song_search_v2?keyword={query}&page=1&pagesize={limit}&platform=WebFilter`
  - Stream/Song: `https://wwwapi.kugou.com/yy/index.php?r=play/getdata&hash={fileHash}`
  - Mobile Lyrics: `http://mobilecdn.kugou.com/new/app/i/krc.php?keyword={title}&timelength={ms}`
- **Authentication**: None for search; MD5 hash signing for KRC decryption.
- **Streaming Capability**: Limited. Commercial releases return `streamUri: null` unless authenticated with KuGou VIP. Open tracks provide 128kbps MP3.
- **Lyrics Availability**: Industry-leading syllable-by-syllable synchronized lyrics (KRC format).
- **Observed Failures & Risks**:
  1. Mobile lyrics server does not support TLS (hangs on port 443), requiring plain HTTP cleartext exceptions.
  2. Streams are frequently gated or geo-blocked.
- **Integration Complexity**: High (KRC XOR byte decryption + cleartext network isolation).
- **Recommendation**: **STABILIZE AS LYRICS SPECIALIST (Phase 3)**. Isolate cleartext traffic strictly on Android; use as high-precision fallback for Asian and synchronized lyrics.

---

### 2.5 iTunes / Apple Music Catalog API
- **Status in Repo**: Active on Android ([`ItunesDiscoveryDataSource.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/itunes/ItunesDiscoveryDataSource.kt)) and Web ([`ITunesApiClient.ts`](file:///home/saad/Arclune/web/src/services/api/ITunesApiClient.ts)).
- **Official Documentation**: [https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/](https://developer.apple.com/library/archive/documentation/AudioVideo/Conceptual/iTuneSearchAPI/)
- **Endpoint Structure**: `https://itunes.apple.com/search?term={query}&media=music&entity=song&limit={limit}`
- **Authentication**: Completely open, no API key required.
- **Search & Metadata**: World-class metadata quality, reliable artwork (scalable up to 1000x1000), verified genre taxonomy, explicit content flags.
- **Streaming Capability**: **STRICTLY 30-SECOND PREVIEW ONLY** (`previewUrl`). Apple does not license full playback through this public endpoint.
- **Lyrics Availability**: None.
- **Integration Complexity**: Very Low.
- **Recommendation**: **MAINTAIN AS CATALOG METADATA & CHARTS PROVIDER**. Tag explicitly in the UI with a distinct `Preview (30s)` badge; never present as a full playback provider.

---

### 2.6 CC & Public Domain Providers (Internet Archive, ccMixter, Musopen, Openverse)
- **Status in Repo**: Active on Android (under `app/src/main/java/com/arclune/data/discovery/`) and Web (`ArchiveOrgApiClient.ts`).
- **Capabilities**:
  - **Internet Archive (`archive.org`)**: Full MP3 streaming and download for live concert recordings, 78rpm historical discs, and public domain archives. REST metadata API via `https://archive.org/metadata/{id}`.
  - **ccMixter**: Full MP3 streaming and downloads for remix culture and Creative Commons tracks via query-string API.
  - **Musopen**: Classical music recordings and public domain sheet music; provides direct MP3 streams.
  - **Openverse**: Search API for Creative Commons audio, providing source attribution.
- **Recommendation**: **CONSOLIDATE UNDER OPEN AUDIO CATEGORY**. Retain and stabilize for offline downloads, classical discovery, and royalty-free exploration.

---

## 3. Potential New Provider Candidates

| Provider Candidate | Official Developer API | Streaming Type | Auth Requirement | Licensing / Usage Policy | Recommendation Verdict |
|---|---|---|---|---|---|
| **Audius** | Yes (Open REST API) | Full Audio (MP3 / 320kbps via 302 redirect) | Open / `app_name` query param | Decentralized community music platform; permits streaming in third-party apps | **INTEGRATE FULLY (Phase 4.1)** |
| **Internet Archive** | Yes (JSON REST API) | Full Audio (VBR MP3) | Open (No key for reads) | Public Domain, Creative Commons, and Live Music Archive | **STABILIZE & EXPAND (Phase 4.2)** |
| **SoundCloud** | Closed Self-Service | Stream URL (HLS / MP3) | **SoundCloud Artist Pro subscription** required | Prohibits offline caching, downloading, and standalone background players | **REJECT (Subscription Gated & Restrictive)** |
| **Deezer** | Yes (Public REST) | **30-Second Previews Only** | Open for metadata; OAuth + Paid SDK for full | Full playback strictly requires official Deezer JS/Mobile SDK + active Paid Premium user | **REJECT FOR STREAMING (Preview/Meta Only)** |
| **Bandcamp** | No Public Streaming API | None | Closed / Partner Only | No public developer access for third-party playback | **REJECT (No Public API)** |

### 3.1 Audius In-Depth Evaluation (Recommended for V3 Integration)
- **Official Documentation**: [https://docs.audius.co/developers/api](https://docs.audius.co/developers/api)
- **API Accessibility**: 100% public, decentralized REST network. Active gateway discovery available via `https://api.audius.co` or stable cluster node `https://discoveryprovider.audius.co/v1`.
- **Endpoints**:
  - Search: `GET /v1/tracks/search?query={q}&app_name=arclune`
  - Trending: `GET /v1/tracks/trending?app_name=arclune&limit={limit}`
  - Stream: `GET /v1/tracks/{track_id}/stream?app_name=arclune` (responds with 302 redirect to direct audio stream on storage nodes).
- **Authentication**: Requires application identifier query parameter (`app_name=arclune`).
- **Streaming Quality**: Full-length 320kbps MP3 audio stream. Native browser `<audio>` and Android ExoPlayer compatible.
- **Discovery**: Native support for trending charts, genre filtering, and related tracks.
- **Licensing**: Artists upload directly under permissive streaming terms.
- **Integration Plan**: Already partially prototyped in `web/src/services/api/AudiusApiClient.ts` and `app/src/main/java/com/arclune/data/discovery/audius/AudiusMusicProvider.kt`. V3 will bring this provider to 100% production parity across search, trending shelves, and streaming playback.

### 3.2 SoundCloud Evaluation (Why Rejected)
- **Investigation Finding**: As of 2024–2026, SoundCloud has permanently restricted public API key creation. Generating a `client_id` now mandates an active, paid **SoundCloud Artist Pro** subscription.
- **Terms of Service**: Section 4 of SoundCloud's Developer Terms strictly prohibits building custom third-party standalone players, offline caching, and downloading audio.
- **Reliability Risk**: Reverse-engineering web client tokens (`client_id` scrapers) results in frequent IP blocks and breaking player changes every few weeks.
- **Verdict**: **REJECT**. Gated behind paid creator subscriptions and violates Arclune's offline-first architecture.

### 3.3 Deezer Evaluation (Why Rejected for Full Playback)
- **Investigation Finding**: Deezer's public REST API (`/track/{id}`) strictly delivers a 30-second audio snippet (`preview` field pointing to `cdnt-preview.dzcdn.net`).
- **Full Track Streaming**: Legally and technically restricted to Deezer's proprietary JavaScript and Mobile SDKs, and mandates that the listening user be authenticated into an active **Deezer Premium/HiFi** paid subscription.
- **Verdict**: **REJECT AS STREAMING PROVIDER**. May only be evaluated as an auxiliary metadata source if iTunes is ever deprecated.

---

## 4. Lyrics Ecosystem Evaluation

| Source | Protocol | Format | Licensing / Cost | Rate Limits | Verdict |
|---|---|---|---|---|---|
| **LRCLIB** | REST HTTPS | Synced LRC & Plain | Free, Open Community | Dynamic; honors `Retry-After`; requires `User-Agent` | **PRIMARY LYRICS PROVIDER** |
| **JioSaavn Native** | HTTPS JSON | Synced & Plain | Upstream Web API | Tied to JioSaavn latency | **PRIMARY FOR SOUTH ASIAN** |
| **NetEase Native** | HTTPS JSON | Synced LRC | Upstream Web API | Generous for text lyrics | **EXCELLENT INTERNATIONAL BACKUP** |
| **KuGou Native** | HTTP Cleartext | Syllable KRC | Upstream Legacy CDN | Isolated HTTP required | **HIGH-PRECISION ASIAN SPECIALIST** |
| **AMLL (Apple Music Lyric Library)** | REST OpenAPI | Syllable TTML | Open Community Database | Lightweight | **PREMIUM WORD-SYNC SOURCE** |
| **Musixmatch Developer** | REST HTTPS | Synced Subtitles | Free plan **capped at 30%** of song | 2,000 req/day | **REJECT (30% Cap Ruines Experience)** |

### 4.1 LRCLIB In-Depth Analysis
- **Official Documentation**: [https://lrclib.net/docs](https://lrclib.net/docs)
- **Endpoints**:
  - Exact Match: `GET https://lrclib.net/api/get?artist_name={a}&track_name={t}&album_name={al}&duration={d}`
  - Search: `GET https://lrclib.net/api/search?q={query}`
- **Authentication**: None required. Mandatory `User-Agent` header (e.g. `User-Agent: Arclune/3.0.0 (https://github.com/saad/Arclune)`). Web client must use `Lrclib-Client` or `X-User-Agent`.
- **Payload Schema**:
  ```json
  {
    "id": 123456,
    "name": "Track Title",
    "artistName": "Artist",
    "albumName": "Album",
    "duration": 210,
    "instrumental": false,
    "plainLyrics": "Line 1\nLine 2...",
    "syncedLyrics": "[00:12.34] Line 1\n[00:15.67] Line 2..."
  }
  ```
- **Error Handling**: Returns HTTP 404 when lyrics are missing. Returns HTTP 429 when rate-limited, accompanied by a `Retry-After` header.
- **Recommendation**: Standardize as the default cross-platform lyrics engine across Android and Web.

### 4.2 Musixmatch Developer Evaluation (Why Rejected for Public Tier)
- **Verified Limitation**: The free developer evaluation tier of the Musixmatch API explicitly restricts lyrics payloads to the **first 30% of the lyrics body**.
- **Impact**: Displaying 30% of a song followed by an abrupt truncation damages user trust and breaks continuous scrolling.
- **Recommendation**: **REJECT for automatic in-app resolution**. A Bring-Your-Own-Key (BYOK) preference may be considered in Settings for users with commercial keys, but it must not be active in the default waterfall.

---

## 5. Music Discovery & Recommendations Evaluation

Arclune must move beyond static in-memory playlist filters. The following external systems are evaluated for true discovery:

| Discovery Source | Architecture | Capabilities | Auth / Rate Limit | V3 Role |
|---|---|---|---|---|
| **ListenBrainz** | REST API (`api.listenbrainz.org`) | Sitewide Top Artists, Fresh Releases, User Collaborative Filtering | Open for sitewide; User Token for personal CF | **Personalized "Made for You" (when account connected) + Global Fresh Releases** |
| **MusicBrainz** | REST API (`musicbrainz.org/ws/2`) | Deep Artist Relationships (members, collaborations, influences), Community Tags | 1 req/sec strict rate limit; descriptive `User-Agent` | **"Similar Artists" & Relationship Mapping** |
| **Last.fm** | REST API (`ws.audioscrobbler.com`) | `artist.getSimilar`, `track.getSimilar` (Scrobble-based similarity) | Free API Key; Attribution required | **Acoustic & Behavioral "Similar Tracks"** |
| **Audius Trending** | REST API | Real-time global and genre-specific streaming charts | Open / `app_name` | **Real-Time Streamable Discovery Shelves** |
| **Apple Music / iTunes** | REST RSS / Search | Global Top 100 Singles & Albums | Open / High-throughput CDN | **Mainstream Billboard Charts** |

### 5.1 Distinguishing True Personalization from Editorial Discovery
1. **Cold-Start / Unauthenticated Discovery**:
   - Driven by **Audius Trending**, **Apple Music Top Charts**, **ListenBrainz Fresh Releases**, and **JioSaavn Top Hits**.
   - These are editorial and global listening aggregates. The UI must explicitly label them as **"Trending Now"**, **"Global Charts"**, or **"New Releases"** — never "Made for You".
2. **True Personalized Discovery ("Made for You")**:
   - Built on user listening data stored locally in Room / IndexedDB (listening count, completion percentage, skips, favorite tags).
   - If user has < 15 listening sessions, the app presents a transparent cold-start state: *"Listen to more music to generate your personal mix"*, rather than generating fake recommendations.
   - When configured, optional scrobble syncing with ListenBrainz unlocks server-side collaborative filtering (`/1/cf/recommendation/user/{username}/recording`).
3. **Streamability Prioritization (Core Invariant)**:
   - External discovery engines (MusicBrainz, Last.fm) produce artist/track metadata without audio streams.
   - Every recommendation candidate must be cross-referenced against available streaming providers (Audius, JioSaavn, Jamendo, Archive.org). Only tracks with verified playable stream URLs are displayed on interactive shelves.

---

## 6. Summary of Recommendations & Provider Roster

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                           ARCLUNE V3 PROVIDER ROSTER                        │
├──────────────────────────┬──────────────────────────────────────────────────┤
│ Full Audio Streaming     │ JioSaavn (South Asian/Pop), Audius (Indie/Dance),│
│                          │ Jamendo (CC/Indie), Internet Archive (Live/Hist) │
├──────────────────────────┼──────────────────────────────────────────────────┤
│ Preview & Metadata Only  │ iTunes / Apple Music (Top Charts, Previews)      │
├──────────────────────────┼──────────────────────────────────────────────────┤
│ Lyrics Ecosystem         │ LRCLIB (Primary Synced), JioSaavn (Regional),    │
│                          │ KuGou (KRC Syllable), NetEase (LRC), AMLL (TTML) │
├──────────────────────────┼──────────────────────────────────────────────────┤
│ Discovery & Insights     │ ListenBrainz (Fresh/Stats), MusicBrainz (Rels),  │
│                          │ Last.fm (Similar Tracks), Audius (Trending)      │
├──────────────────────────┼──────────────────────────────────────────────────┤
│ Strictly Rejected        │ SoundCloud (Pro sub gated), Deezer (SDK/Premium),│
│                          │ Musixmatch (30% cap), Bandcamp (Closed API)      │
└──────────────────────────┴──────────────────────────────────────────────────┘
```
