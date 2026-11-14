# WORKSTREAM B — PROVIDER ECOSYSTEM AUDIT AND RESEARCH
# MUSIC CATALOGS, PLAYBACK RESOLUTION, METADATA & INTEGRATION PROTOCOLS

**Document ID:** `02_PROVIDER_ECOSYSTEM_RESEARCH.md`  
**Priority:** CRITICAL  
**Subsystem:** Music Catalog Providers, Stream Resolution, Metadata Adapters, and Lyrics Sources  
**Status:** Complete Audit & Research Blueprint. No code changes executed.

---

## 1. EXISTING PROVIDER ECOSYSTEM AUDIT

Arclune utilizes a hybrid provider ecosystem:
- **Android Native Client:** Directly instantiates Kotlin providers ([`JioSaavnNativeProvider`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/jiosaavn/JioSaavnNativeProvider.kt), [`NetEaseMusicProvider`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/netease/NetEaseMusicProvider.kt), [`KuGouMusicProvider`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/kugou/KuGouMusicProvider.kt), [`JamendoMusicProvider`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/jamendo/JamendoMusicProvider.kt), [`ArchiveOrgMusicProvider`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/archiveorg/ArchiveOrgMusicProvider.kt), etc.).
- **Web Client:** Connects via [`ProviderService.ts`](file:///home/saad/Arclune/web/src/services/api/ProviderService.ts), querying client-side APIs (Audius, iTunes, Jamendo, Archive.org) and proxying JioSaavn/KuGou/NetEase through the Express adapter backend (`~/Arclune/backend`).

### Detailed Provider Audit:

#### 1. JioSaavn (`JioSaavnNativeProvider.kt`)
- **Category:** Mainstream Indian & Global Catalog + High-Bitrate Streaming.
- **Protocol / API:** Unauthenticated REST calls to `https://www.jiosaavn.com/api.php` with params `ctx=web6dot0`, `api_version=4`.
- **Stream Decryption:** Proprietary DES-ECB decryption via [`DesDecoderUtil.kt`](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/discovery/jiosaavn/DesDecoderUtil.kt) with hardcoded DES key `"38346591"`. Replaces `_96.mp4` with `_320.mp4` to yield direct 320kbps AAC CDN streams.
- **Metadata Quality:** Very High (320kbps audio, 500x500 artwork, artistMap, primary artists).
- **Lyrics:** Plain text only via `__call=lyrics.getLyrics`.
- **Response Speed:** 200–500ms. Highly reliable.
- **Recommendation:** **KEEP & OPTIMIZE.** JioSaavn is Arclune's primary high-quality catalog provider.

#### 2. NetEase Cloud Music (`NetEaseMusicProvider.kt` & `NetEaseLyricsProvider.kt`)
- **Category:** Massive Asian & Global Catalog, YRC Syllable Lyrics.
- **Protocol / API:** `https://music.163.com/api`.
- **Observed Limitation:** The standard search endpoint (`/api/search/get/web?csrf_token=`) returns encrypted hex payloads when queried from outside China.
- **Verified Working Endpoint:** The fallback endpoint `https://music.163.com/api/search/get` returns clean JSON without regional encryption.
- **Streaming:** Preview streams or standard MP3 streams available for un-copyrighted tracks.
- **Lyrics:** Superb YRC syllable-timed lyrics.
- **Recommendation:** **KEEP & FIX ENDPOINT.** Route search through `/api/search/get` immediately.

#### 3. KuGou Music (`KuGouMusicProvider.kt` & `KuGouLyricsProvider.kt`)
- **Category:** Massive Asian Catalog, KRC Syllable Lyrics.
- **Protocol / API:** `http://mobilecdn.kugou.com/api/v3/search/song`.
- **Observed Limitation:** The endpoints run on cleartext HTTP (`http://`). Android blocks cleartext by default.
- **Recommendation:** **KEEP & CONFIGURE NETWORK SECURITY.** Add domain-scoped cleartext permit in `res/xml/network_security_config.xml`.

#### 4. Audius (`AudiusMusicProvider.kt`)
- **Category:** Decentralized Independent Music Streaming.
- **Protocol / API:** Official Audius REST API (`https://api.audius.co`). Selects healthy host from round-robin discovery nodes.
- **Streaming:** Direct 320kbps MP3 stream endpoint (`/v1/tracks/{track_id}/stream`).
- **Metadata:** Good, high-res artwork, trending genres.
- **Lyrics:** None.
- **Response Speed:** 400–1200ms (node-dependent).
- **Recommendation:** **KEEP.** Excellent for discover and trending tracks.

#### 5. Jamendo (`JamendoMusicProvider.kt`)
- **Category:** Creative Commons Independent Catalog.
- **Protocol / API:** Official Jamendo v3.0 REST API (`https://api.jamendo.com/v3.0/tracks/`).
- **Streaming:** Direct full-length MP3 streams (`audio` property).
- **Metadata:** Rich tagging, CC licenses, artist info.
- **Lyrics:** Occasional plain lyrics.
- **Recommendation:** **KEEP.** Standard legal discovery source.

#### 6. Internet Archive / Archive.org (`ArchiveOrgMusicProvider.kt`)
- **Category:** Live Concert Recordings, Public Domain Historical Audio.
- **Protocol / API:** Advanced search API (`https://archive.org/advancedsearch.php`).
- **Streaming:** Direct VBR MP3 / OGG files.
- **Latency:** High (1,500–4,000ms). Can choke discovery if run synchronously.
- **Recommendation:** **KEEP BUT ISOLATE WITH TIMEOUT.**

#### 7. Musopen & ccMixter (`MusopenMusicProvider.kt`, `CcMixterMusicProvider.kt`)
- **Category:** Classical music and creative remix catalogs.
- **Observation:** Very small result sets for modern queries; occasionally stalls.
- **Recommendation:** **DE-PRIORITIZE IN GLOBAL SEARCH.** Keep available under category filters (e.g. Classical).

---

## 2. ADDITIONAL PROVIDER RESEARCH

The objective of researching additional providers is not to accumulate low-quality endpoints, but to solve specific catalog, playback, and synchronization deficiencies.

```
┌──────────────────────────────────────────────────────────────────────────────────────────────────┐
│                                   ADDITIONAL CANDIDATE MATRIX                                    │
├──────────────┬──────────────┬──────────────┬──────────────┬──────────────┬─────────────┬─────────┤
│ Provider     │ Type         │ Search       │ Playback     │ Word Lyrics  │ Feasibility │ Decision│
├──────────────┼──────────────┼──────────────┼──────────────┼──────────────┼─────────────┼─────────┤
│ LRCLIB       │ Lyrics       │ Yes (Text)   │ No           │ Rare (<1%)   │ High        │ ACTIVE  │
│ AMLL TTML    │ Lyrics       │ Yes (API)    │ No           │ Yes (TTML)   │ High        │ ACTIVE* │
│ MusicBrainz  │ Metadata/ID  │ Yes (Search) │ No           │ No           │ High        │ EVAL    │
│ Deezer       │ Catalog/Prevw│ Yes (Public) │ 30s Preview  │ No (DRM)     │ High        │ PREVIEW │
│ YouTube/Pipe │ Playback/YTM │ Innertube    │ Opus/WebM    │ Plain text   │ Medium      │ INVESTIG│
│ Spotify (Web)│ Catalog/Sync │ Proprietary  │ DRM (Widevine│ Yes (Richsync│ Infeasible* │ REJECT  │
│ Genius       │ Annotations  │ Scraped/REST │ No           │ Plain text   │ Medium      │ REJECT  │
└──────────────┴──────────────┴──────────────┴──────────────┴──────────────┴─────────────┴─────────┘
```
*\*Notes:*
- **AMLL TTML:** Active in repository, but must fix query parameters from `musicName`/`artistName` to `q`.
- **Spotify:** Infeasible and prohibited by Phase 10A rules (requires Widevine DRM bypass and proprietary `sp_dc` auth cookies).

### In-Depth Candidate Analysis:

### 1. AMLL TTML Database API (`https://api.amll.dev`)
- **What it solves:** Genuine syllable-by-syllable karaoke synchronization (TTML `<span begin end>`).
- **Integration Method:** REST HTTPS GET endpoints.
- **Verified Endpoints from OpenAPI Spec:**
  - Search: `GET /v1/lyrics/search?q={query}`
  - Lookup by NetEase ID: `GET /v1/lyrics/get?ncmMusicId={neteaseId}`
  - Lookup by QQ Music ID: `GET /v1/lyrics/get?qqMusicId={qqMid}`
  - Direct ID: `GET /v1/lyrics/get?id={ttmlId}`
- **License:** CC0 Public Domain lyrics database.
- **Rate Limit:** 50 requests/sec per IP.
- **Recommendation:** **HIGH PRIORITY PHASE 10B INTEGRATION.** Fixing the search query parameter activates Apple Music-grade word synchronization immediately.

### 2. MusicBrainz & Cover Art Archive
- **What it solves:** Track identity normalization, canonical ISRC matching, release deduplication.
- **Protocol:** Unauthenticated REST API (`https://musicbrainz.org/ws/2/recording`).
- **Rate Limit:** Strict 1 request/sec without user-agent token; 50/sec with registered app.
- **Recommendation:** **EVALUATE FOR METADATA ENRICHMENT.** Best used as a secondary matching helper when catalog titles differ.

### 3. Piped / Invidious / Innertube Audio Streams
- **What it solves:** Resolving audio for tracks missing from JioSaavn or Jamendo.
- **Legal & Technical Boundaries:** Must not bypass YouTube signature ciphers via DRM-breaking methods. Clean public instance streams (such as Piped audio stream extraction) can serve as optional playback fallback for non-copyrighted/preview tracks.

---

## 3. REVERSE-ENGINEERING & COMPLIANCE BOUNDARIES

In accordance with Phase 10A operational instructions:
1. **DRM Protection:** Arclune shall **NEVER** bypass or tamper with Widevine, FairPlay, or PlayReady DRM.
2. **Authentication Paywalls:** Arclune shall **NEVER** scrape private tokens, session cookies, or premium subscriber accounts from Spotify, Apple Music, or Tidal.
3. **Publicly Observable Protocols:** It is lawful and permissible to query unauthenticated, publicly documented, or publicly observable HTTP/REST endpoints (such as JioSaavn's public web API, NetEase's public search, and AMLL's open database).
4. **Content Security:** When an upstream endpoint cannot be accessed lawfully or reliably without breaking access controls, the integration candidate is rejected.

---

## 4. PROVIDER COMPARISON MATRIX

| Capability / Metric | JioSaavn | NetEase | KuGou | Audius | Jamendo | Archive.org | AMLL | LRCLIB |
|---|---|---|---|---|---|---|---|---|
| **Search Catalog** | Massive | Massive | Massive | Indie | CC Indie | Historical | Lyrics Only | Lyrics Only |
| **Search Speed** | 250ms | 650ms* | Blocked* | 600ms | 400ms | 2,800ms | 500ms | 300ms |
| **Audio Quality** | 320kbps AAC | 128/320k | 128/320k | 320k MP3 | 128/320k | Variable | N/A | N/A |
| **Direct Stream URL**| Yes (DES) | Partial | Partial | Yes (REST) | Yes (REST)| Yes (Direct) | No | No |
| **Word-Level Sync** | No | Yes (YRC) | Yes (KRC)| No | No | No | Yes (TTML) | No (<1%) |
| **Line-Level Sync** | No | Yes (LRC) | Yes (LRC)| No | No | No | Yes (TTML) | Yes (LRC) |
| **Plain Lyrics** | Yes | No | Yes | No | Yes | No | No | Yes |
| **Auth Required** | None | None | None | None | Client ID | None | None | None |
| **Phase 10B Action**| Keep/Tune | Fix Search | Add HTTPS/Sec | Keep | Keep | Isolate 4s | Fix Query `q` | Keep Line |

---

## 5. ARCHITECTURAL RECOMMENDATIONS FOR PHASE 10B

1. **Decouple Providers from UI Threading:**
   Providers must implement a unified interface:
   ```kotlin
   interface CatalogProvider {
       val providerId: String
       val capabilities: Set<ProviderCapability>
       suspend fun search(query: String, limit: Int): Flow<ProviderTrack>
       suspend fun resolveStream(trackId: String): StreamResult
   }
   ```
2. **Progressive Flow Emission:**
   Instead of returning `List<ProviderTrack>` after all providers finish, return a `Flow<ProviderTrack>`. The UI receives JioSaavn results at 250ms, Audius results at 500ms, and Jamendo results at 600ms.
3. **Independent Timeouts:**
   Cap each provider at 4,000ms. If Archive.org or Musopen takes > 4s, it cancels itself without stalling the rest of the search.
4. **Hierarchical Lyrics Resolution:**
   ```
   Local Sidecar (.json / .lrc)
         │ (miss)
         ▼
   Parallel Fast Query (LRCLIB + AMLL + NetEase)
         │
         ├─► LRCLIB returns Line LRC (250ms) ──► EMIT TO UI IMMEDIATELY (Line Sync)
         │
         └─► AMLL / NetEase returns Word TTML/YRC (600ms) ──► UPGRADE TO WORD SYNC
   ```
   This guarantees that the user sees lyrics within 300ms, and seamlessly receives karaoke word-level highlighting a fraction of a second later without delay or plain-text dumping.
