# ARCLUNE — BeatWave Offline Download Architecture Comparison & Improvement Audit

> **Status:** Source-code audit only — no production code modified in this phase.
> **Scope:** Compare BeatWave's actual offline download and caching architecture against ARCLUNE's current download pipeline, identify verified reasons for coverage differences, document concrete bugs/limitations, and propose the smallest high-impact legitimate implementation plan.
> **Policy:** No DRM bypass, no `signatureCipher` deobfuscation, no anti-bot/PoToken circumvention, no fake downloads, and no modification of existing uncommitted work.

---

## 1. Executive Summary

BeatWave appears to offer downloads across nearly its entire catalog **not** because every YouTube Music track is guaranteed to download cleanly, but because of **five verified architectural factors**:

1. **Unconditional UI download affordance (enqueue-first, fail-later):** BeatWave's `YouTubeSongMenu` displays the Download button for every track without pre-checking eligibility (`bw_YouTubeSongMenu.kt:487-558`). Failures happen *after* enqueueing and are logged via Timber and `TerminalStateNotificationHelper` — BeatWave's own source comments explicitly reference user reports that *"only half my songs download, and the Hindi ones never do"* (`DownloadUtil.kt:368-374`, `ExoDownloadService.kt:94-97`).
2. **Cache-backed offline storage via Media3 `DownloadService` + `SimpleCache`:** BeatWave does not save standalone `.m4a`/`.webm` files; it writes segmented chunks into a dedicated `NoOpCacheEvictor` `SimpleCache` (`filesDir/download`) and reads through the 1 GB `playerCache` (`filesDir/exoplayer`), reusing already-streamed bytes without re-downloading (`AppModule.kt:74-104`, `DownloadUtil.kt:143-178`).
3. **Shared multi-source resolver (`YTPlayerUtils.playerResponseForPlayback`):** Streaming and downloading share the same resolver, which tries **alternative audio backends** (JioSaavn when enabled; 8spine/TIDAL on streaming only with `allowLossless = false` for downloads) plus **13 InnerTube client profiles** (`YTPlayerUtils.kt:123-172, 209-221, 230-840`).
4. **Unofficial/restricted YouTube stream mechanisms:** BeatWave additionally bundles `CipherDeobfuscator`, `EjsNTransformSolver`, `NewPipeExtractor`, and WebView-based `PoTokenGenerator` (`YTPlayerUtils.kt:45-51, 942, 1111, 1177, 1451-1474`). ARCLUNE intentionally **does not** copy these mechanisms due to authorization, anti-circumvention, reliability, and maintenance constraints.
5. **Parallelism & Android `PlatformScheduler`:** `DownloadManager` runs `maxParallelDownloads = 3` with `PlatformScheduler` and explicit bulk state predicates in `DownloadActions.kt` (`DownloadUtil.kt:335-343`, `DownloadActions.kt:47-68`).

Meanwhile, ARCLUNE's offline playback core (`DownloadedMediaDataSource` → `SongResolver` → `ArclunePlaybackService`) is **architecturally cleaner for true standalone offline files** (real `.m4a`/`.webm` files inside self-contained song packages with optional `.lrc`/`.json` sidecars, strict non-zero + completeness validation, and zero network access after cold restart in airplane mode). However, the audit uncovered **concrete, fixable ARCLUNE gaps** unrelated to DRM/ciphers — including missing `"webm"` in `FileUtils.isAudioFile()`, cross-provider cover filename collisions, no reuse of `playback_stream_cache`, synchronous `IllegalArgumentException` on enqueue failures without surfacing retryable UI state, no automatic WorkManager backoff retry on transient failures, no multi-provider fallback across authorized downloadable sources (`alternateProviders`), and no magic-byte/container validation.

---

## 2. BeatWave Source & Version Inspected

| Property | Value |
|---|---|
| Repository | `https://github.com/vortexapps67/BeatWave` |
| Branch / Commit SHA | `main` @ `98f638a9bcc52f4193966640284370f65414091c` |
| Commit Date | `2026-12-23T03:50:05Z` |
| Commit Message | `Merge pull request #68 from yasikhn/feature/sleep-timer-presets` |
| `version.properties` | `VERSION_MAJOR=6`, `VERSION_MINOR=1`, `VERSION_PATCH=1` (`6.1.1`) |
| Latest GitHub Release | `v6.1.1` (published `2026-10-18T08:15:59Z`) |
| Version Caveat | `main` contains commits after the `v6.1.1` release tag (up to `2026-12-23`), so an installed `v6.1.1` APK may differ from the exact `main` source inspected here. No installed BeatWave APK was inspected on a device. |

**BeatWave files inspected:**
- `app/src/main/kotlin/com/beatwave/music/di/AppModule.kt` (lines 1–118)
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadUtil.kt` (lines 1–418)
- `app/src/main/kotlin/com/beatwave/music/playback/ExoDownloadService.kt` (lines 1–117)
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadActions.kt` (lines 1–131)
- `app/src/main/kotlin/com/beatwave/music/playback/MusicService.kt` (lines 49–106, 407–514, 795–858, 1617–1710, 2817–2885, 3257–3675, 4682)
- `app/src/main/kotlin/com/beatwave/music/utils/YTPlayerUtils.kt` (lines 1–320, 408–1324 structural scan, 1330–1506)
- `app/src/main/kotlin/com/beatwave/music/utils/BotDetectionMitigator.kt` (lines 1–45)
- `app/src/main/kotlin/com/beatwave/music/db/entities/FormatEntity.kt` (lines 1–26)
- `app/src/main/kotlin/com/beatwave/music/ui/menu/YouTubeSongMenu.kt` (lines 210–559)

---

## 3. ARCLUNE Current Download Architecture

> Paths below verified against the current `/home/saad/Arclune` working tree (including Phase 9.3 uncommitted changes).

| Layer | File | Responsibility |
|---|---|---|
| UI — Search | `app/src/main/java/com/arclune/ui/search/SearchScreen.kt` | Renders `OnlineSearchResultRow` using `item.toCatalogTrack().downloadSupported` and live `songDownloads` status (`QUEUED`/`DOWNLOADING` spinner, `COMPLETED` check, `FAILED` retry icon). |
| UI — Discover | `app/src/main/java/com/arclune/ui/discover/DiscoverViewModel.kt`, `DiscoverScreen.kt` | Eager `downloadableIds` includes `ytm` items (`DiscoverViewModel.kt:1280-1285`). `enqueue()` calls `getDownloadCapabilityUseCase` then `enqueueDownloadUseCase`, catching exceptions silently. |
| UI — Downloads | `app/src/main/java/com/arclune/ui/downloads/DownloadsScreen.kt`, `DownloadsViewModel.kt` | Observes Room `downloads` flow, strips volatile byte counters for diffing, supports Play/Pause/Cancel/Retry/Delete. |
| Helper | `app/src/main/java/com/arclune/ui/downloads/SongDownloadHelper.kt` | Shared entry point for context menus; swallows exceptions and returns `Boolean`. |
| Domain Mapper | `app/src/main/java/com/arclune/domain/catalog/DiscoveryCatalogMappers.kt` | Sets `downloadSupported = true` for `ytm`, `jiosaavn` (with stream), `internet_archive`, `musopen`, or explicit download flags (`DiscoveryCatalogMappers.kt:207-213`). |
| Capability Routing | `app/src/main/java/com/arclune/data/download/DefaultAuthorizedDownloadSource.kt` | Checks `DemoAuthorizedDownloadSource` first, then `ProviderDownloadSource`. |
| Capability Resolution | `app/src/main/java/com/arclune/data/download/ProviderDownloadSource.kt` | Blocks `mp3pm`, iTunes-only previews, and NetEase paid (`fee != 0`). Delegates `ytm` to `YouTubeMusicProvider` without caching `NotDownloadable` and skips redundant `getTrack()` when title/artist exist (`ProviderDownloadSource.kt:117-155`). |
| YTM Provider | `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicProvider.kt` | Resolves direct non-DRM audio streams and returns stable lazy handle `ytm:<videoId>` with `.webm`/`.m4a` filename. |
| YTM Stream Resolver | `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicStreamResolver.kt` | Bounded in-memory cache (`MAX_TRANSIENT_STREAM_CACHE = 64`) keyed by `videoId`, never persists expiring URLs to Room. |
| YTM HTTP Client | `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicClient.kt` | 8 InnerTube client profiles (`ANDROID_VR_1_43_32`, `VISIONOS`, `IOS`, `ANDROID_VR_1_61_48`, `ANDROID`, `ANDROID_CREATOR`, `TVHTML5_SIMPLY_EMBEDDED_PLAYER`, `WEB_REMIX`), `visitorData` rotation, ranked candidate format validation with matching `User-Agent` and `HEAD` → `Range: bytes=0-0` `GET` fallback (`YouTubeMusicClient.kt:230-430`). |
| Repository | `app/src/main/java/com/arclune/data/repository/DownloadRepositoryImpl.kt` | Deduplicates by canonical `(provider, providerItemId)`, resets stuck `DOWNLOADING` → `QUEUED` on init, enqueues `OneTimeWorkRequestBuilder<DownloadWorker>` with `ExistingWorkPolicy.REPLACE`. |
| Worker | `app/src/main/java/com/arclune/data/download/DownloadWorker.kt` | Resolves `ytm:<videoId>` lazily, refreshes once on HTTP `403`/`410`, supports `206` `Range` resume (up to `MAX_DOWNLOAD_ATTEMPTS = 3`), reconciles `.webm`/`.m4a` extension, rejects non-audio `Content-Type`, validates `downloadedBytes >= totalBytes`, downloads cover + optional lyrics sidecars, verifies ARCLUNE-owned non-zero file before Room `COMPLETED` upsert. |
| Storage Layout | `app/src/main/java/com/arclune/data/download/DownloadPackage.kt` | Self-contained folder `filesDir/downloads/<package>/<audio>.<ext>` (+ optional `.lrc`/`.json`). Covers saved separately at `filesDir/covers/${providerItemId}.jpg`. |
| Reconciliation | `app/src/main/java/com/arclune/data/download/DownloadReconciler.kt` | Startup non-destructive check of `COMPLETED` rows against disk; zero-byte or missing files flip `isDownloaded = false` (`"File missing"`) without deleting Room rows. |
| Library Source | `app/src/main/java/com/arclune/data/download/DownloadedMediaDataSource.kt` | Converts valid `COMPLETED` rows (`length() > 0L`) into `SongSource.ARCLUNE_DOWNLOAD` with `MediaId("download_${id}")`, linear-time deduplication. |
| Playback Resolver | `app/src/main/java/com/arclune/playback/SongResolver.kt` | Plays valid `file://` URIs directly with zero network calls; falls back to provider stream if local file was deleted externally. |
| Playback Service | `app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt` | Single `ExoPlayer`, `OkHttpDataSource` → `SimpleCache` (100 MB LRU `cacheDir/playback_stream_cache`) → `ResolvingDataSource`. Bypasses `ytmStreamResolver` for `file://` and `content://` (`ArclunePlaybackService.kt:240-281`). |
| Path Helper | `app/src/main/java/com/arclune/core/util/FileUtils.kt` | Resolves `file://` and raw paths. `isAudioFile()` currently lists `mp3, flac, wav, m4a, aac, ogg, opus` (**missing `webm`** at line 18). |

---

## 4. Full Download Lifecycle Diagrams

### 4.1 BeatWave Download Lifecycle (Cache-Backed Media3 `DownloadService`)

```mermaid
flowchart TD
    A["YouTubeSongMenu / Auto-download on Like<br/>(unconditional download action)"] --> B["DownloadService.sendAddDownload<br/>(DownloadRequest id=videoId, key=videoId)"]
    B --> C["ExoDownloadService -> DownloadManager<br/>(maxParallelDownloads=3, PlatformScheduler)"]
    C --> D{"playerCache.isCached<br/>(1 GB LRU filesDir/exoplayer)?"}
    D -- Yes --> G["Copy cached chunks into<br/>downloadCache (NoOpEvictor, filesDir/download)"]
    D -- No --> E["YTPlayerUtils.playerResponseForPlayback<br/>(allowLossless=false)"]
    E --> E1["1. JioSaavn intercept (if enabled)"]
    E1 -- Miss --> E2["2. 13 InnerTube client profiles<br/>(ANDROID_VR, VISIONOS, IOS, WEB_REMIX, ...)<br/>+ unofficial cipher/PoToken/NewPipe paths"]
    E2 --> F["Append &range=0-contentLength (YT only)<br/>Upsert FormatEntity & SongEntity<br/>Pre-cache thumbnail + canvas"]
    F --> G
    G --> H{"Download state"}
    H -- STATE_COMPLETED --> I["DB: isDownloaded=true, dateDownload=now"]
    H -- STATE_FAILED --> J["DB: isDownloaded=false<br/>TerminalStateNotificationHelper + Timber log"]
    I --> K["MusicService.createDataSourceFactory<br/>checks downloadCache.isCached(mediaId)<br/>BEFORE effKey (#flac) / network"]
```

### 4.2 ARCLUNE Download Lifecycle (Standalone Files via WorkManager + Room)

```mermaid
flowchart TD
    A["SearchScreen / DiscoverScreen / SongContextMenu<br/>(downloadSupported=true for YTM)"] --> B["DownloadRepositoryImpl.enqueue(item)"]
    B --> C["ProviderDownloadSource.getCapability(item)"]
    C --> D["YouTubeMusicProvider.getDownloadCapability<br/>(resolves live non-DRM direct URL across 8 profiles)"]
    D -- Unavailable/Retryable --> X["Throws IllegalArgumentException<br/>(silently caught by helper; no queue row!)"]
    D -- Downloadable(ytm:videoId) --> E["Insert/dedup DownloadEntity in Room<br/>(sourceUrl='ytm:videoId', status=QUEUED)"]
    E --> F["WorkManager OneTimeWorkRequest<br/>(ExistingWorkPolicy.REPLACE)"]
    F --> G["DownloadWorker.doWork()"]
    G --> H["Resolve fresh URL + UA via YouTubeMusicStreamResolver<br/>(reconcile .webm/.m4a extension)"]
    H --> I["HTTP GET (Range resume if .tmp exists,<br/>403/410 single refresh, up to 3 attempts)"]
    I --> J{"Valid audio Content-Type<br/>AND downloadedBytes >= totalBytes?"}
    J -- No --> K["Delete .tmp (on HTTP/invalid payload)<br/>Room status=FAILED + errorMessage"]
    J -- Yes --> L["Rename .tmp -> filesDir/downloads/pkg/file.ext<br/>Verify ARCLUNE-owned & length > 0"]
    L --> M["Download cover + optional .lrc/.json sidecars<br/>Verify row still exists (no resurrection)"]
    M --> N["Room status=COMPLETED, isDownloaded=true<br/>DownloadedMediaDataSource -> SongSource.ARCLUNE_DOWNLOAD"]
    N --> O["SongResolver -> file:// directly<br/>ArclunePlaybackService bypasses network"]
```

---

## 5. Side-by-Side Comparison Table

| Area | BeatWave Implementation (`main` @ `98f638a9`) | ARCLUNE Implementation | Verified Gap | Recommended Improvement |
|---|---|---|---|---|
| **Provider integration** | YouTube Music (InnerTube) + optional JioSaavn (stream/download), TIDAL & 8spine (stream-only, `allowLossless=false` on download). | Multi-provider: iTunes (metadata/preview), JioSaavn, Audius, Internet Archive, Musopen, ccMixter, Openverse, NetEase, KuGou, MP3.pm (no download), YouTube Music (non-DRM direct streams). | ARCLUNE has *more* authorized download providers, but `DownloadRepositoryImpl` does not fall back to them for the same recording. | Add an authorized multi-provider fallback resolver for downloads (using existing `alternateProviders` + `RecordingIdentityMatcher`). |
| **Track matching** | Matches YTM track title/artist/duration against JioSaavn/TIDAL/8spine inside `YTPlayerUtils` (noise stripping). | Uses `SearchDeduplicator`, `RecordingIdentityMatcher`, and canonical provider IDs. | Matching exists for search/playback resolution, not download fallback. | Reuse `RecordingIdentityMatcher` when looking up an authorized downloadable alternate source. |
| **Stream resolution** | Shared `YTPlayerUtils.playerResponseForPlayback` across 13 client profiles + unofficial `CipherDeobfuscator`, `EjsNTransformSolver`, `NewPipeExtractor`, WebView `PoTokenGenerator`. | `YouTubeMusicClient.resolveDirectAudioStreamOutcome` across 8 profiles; non-DRM, non-ciphered direct URLs only; `visitorData` rotation. | Fewer non-ciphered client profiles tried (no `IPADOS`, `TVHTML5`, `ANDROID_VR_NO_AUTH`, `MOBILE` probes). ARCLUNE intentionally excludes DRM/cipher/PoToken circumvention. | Benchmark/add only safe non-ciphered InnerTube client profiles if empirically confirmed to return direct URLs; never add cipher/DRM/PoToken extraction. |
| **Download eligibility** | Unconditional: Download button always shown (`YouTubeSongMenu.kt:530-557`). No pre-check. | Eager UI flag (`downloadSupported = true` for `ytm`), followed by strict pre-enqueue `getDownloadCapability()` call. | Pre-enqueue live resolution throws on transient errors and leaves no retryable queue entry in `DownloadsScreen`. | Enqueue `ytm:<videoId>` as `QUEUED` immediately (or record a `FAILED` retryable row on failure) and surface clear UI error/status messages. |
| **Audio format support** | Ranks original audio + Opus WebM (`+10240`), stores `FormatEntity` (`itag`, `mimeType`, `codecs`, `bitrate`, `sampleRate`, `contentLength`, `loudnessDb`), supports `AudioQuality` (AUTO/HIGH/LOW + metered check). | Ranks original audio + Opus WebM (`+10240`), always selects highest bitrate; reconciles `.webm`/`.m4a` extension on download; `FileUtils.isAudioFile()` omits `"webm"`. | Missing `"webm"` in `FileUtils.isAudioFile()`; no user-selectable download quality or metered-network preference; no persisted codec/bitrate/sampleRate metadata. | Add `"webm"` to `FileUtils.isAudioFile()`; consider optional `AudioQuality` / Wi-Fi-only WorkManager constraint and format metadata columns (later migration). |
| **Request headers** | Omits `Cookie` (`YTPlayerUtils.kt:1396`). **Note:** `validateStatus()` still uses `USER_AGENT_WEB` (`YTPlayerUtils.kt:1394`). | `DownloadWorker` and `YouTubeMusicClient.validateStreamUrl` send the exact matching `profile.userAgent` and omit `Referer`/`Cookie` for YTM. | ARCLUNE is actually **ahead** of BeatWave here after Phase 9.3 fixes. | Add HTTP `Origin`/header configurability per provider contract for future authorized sources (no hardcoding `ccmixter.org` inside `DownloadWorker`). |
| **Download execution** | Media3 `DownloadService` (`ExoDownloadService`) + `DownloadManager` (`maxParallelDownloads = 3`) + `PlatformScheduler`. | WorkManager `OneTimeWorkRequestBuilder<DownloadWorker>` (unique per download ID, `ExistingWorkPolicy.REPLACE`). | No WorkManager network constraints (`NetworkType.CONNECTED`), no `Result.retry()` backoff for transient failures. | Add `Constraints(requiredNetworkType = CONNECTED)` and return `Result.retry()` with exponential backoff for retryable 429/5xx/IO errors. |
| **URL expiry handling** | In-memory `songUrlCache` with absolute deadline; appends `&range=0-contentLength` for YT streams; `onPlayerError` clears cache and re-resolves on 403/416. | Stores stable `ytm:<videoId>` in Room (never expiring URLs); `YouTubeMusicStreamResolver` has 90s expiry safety margin; `DownloadWorker` refreshes once on `403`/`410`. | Solid design; however `refreshedYtmUrl` only allows one refresh per worker run (if a long download expires twice or rotates on chunk 2 after a drop). | Allow bounded per-attempt refresh (with cooldown) on `403`/`410` instead of a single boolean across the whole loop. |
| **Retry and resume** | Media3 `DownloadManager` handles segmented cache resume automatically; `DownloadActions` avoids re-queueing `COMPLETED`. | In-worker resume loop (`MAX_DOWNLOAD_ATTEMPTS = 3`) with `Range: bytes=<offset>-`, `Content-Range` total parsing on all `206` responses, `416` reset. Deletes `.tmp` on fatal `IOException` / `PAUSE` / `CANCEL`. | Pause deletes `.tmp`, so resuming a paused large download restarts from byte 0. No automatic WorkManager retry on transient network drops. | Preserve `.tmp` on `PAUSE` (delete only on `CANCEL`/`REMOVE`/`416`/corrupt payload) so pause/resume truly continues from offset. |
| **HTTP response validation** | `validateStatus()` does `HEAD`-only check (`res.isSuccessful`, `YTPlayerUtils.kt:1388-1408`). | `validateStreamUrl()` does `HEAD` → `Range: bytes=0-0` `GET` fallback; `DownloadWorker` rejects `text/*`, JSON, XML, XHTML content types. | ARCLUNE is **ahead** of BeatWave on response validation. | Add optional magic-byte sniffing (e.g., `ftyp` for MP4/M4A, `0x1A45DFA3` EBML for WebM, `ID3`/`0xFF 0xFB` for MP3, `fLaC`, `OggS`) before finalizing. |
| **File integrity** | Media3 `SimpleCache` span tracking (`isCached(key, 0L, contentLength)`). No separate standalone file validation. | Verifies `tempFile` exists, `downloadedBytes >= totalBytes`, ARCLUNE-owned canonical path, `isFile && length() > 0L`; `DownloadReconciler` re-checks on startup. | Does not verify container magic bytes or audio decodability (only size + `Content-Type`). `covers/${providerItemId}.jpg` can collide across providers. | Namespace cover cache as `${canonicalProvider}_${providerItemId}.jpg` (with legacy fallback) and add lightweight container header verification. |
| **Local storage** | Two Media3 `SimpleCache` stores: `filesDir/exoplayer` (1 GB LRU default, user-configurable) + `filesDir/download` (`NoOpCacheEvictor`). Not user-accessible standalone files. | `cacheDir/playback_stream_cache` (100 MB LRU) isolated from permanent `filesDir/downloads/<pkg>/<file>.<ext>` (+ `.lrc`/`.json` sidecars). | `DownloadWorker` does **not** reuse already-cached bytes from `playback_stream_cache`, causing duplicate bandwidth on stream-then-download. | Keep permanent standalone packages, and optionally read-through `playback_stream_cache` when a YTM track is already fully cached there (or expose cache-hit copy with full integrity verification). |
| **Room state** | `SongEntity.isDownloaded`/`dateDownload` + `FormatEntity` + separate Media3 `DownloadIndex`. | Unified `downloads` table (`DownloadEntity`) with status, progress, bytes, metadata, paths, unique `(provider, providerItemId)`. | Missing `mimeType`/`codec`/`bitrate` columns if users want format transparency. | Keep `downloads` as single source of truth; optionally add format metadata in a future schema migration. |
| **Offline playback** | `MusicService.createDataSourceFactory()` checks `downloadCache.isCached(mediaId)` before `#flac` namespace or network (`MusicService.kt:3503-3511`). Thumbnail pre-cached under raw URL key. | `DownloadedMediaDataSource` → `SongResolver` returns local `file://` directly with zero network; `ArclunePlaybackService` skips `ytmStreamResolver` for `file://`/`content://`. | Cold-restart airplane-mode path is sound architecturally, but **has not been runtime-verified on an ADB device** in this session. | Run real-device airplane-mode cold-start verification matrix covering `.webm`, `.m4a`, `.mp3`, artwork, and `.lrc` sidecars. |
| **UI states** | Shows Download / Spinner / Offline icon; `DownloadActions.kt` protects `COMPLETED` items from bulk cancel/re-queue. | `SearchScreen` now shows live Download / Spinner / Check / Retry icons. `DiscoverScreen` still shows only Download / `"Queued"` text and catches enqueue errors silently. | `DiscoverScreen` lacks live `DOWNLOADING`/`COMPLETED`/`FAILED` status mirroring `Downloads` and shows no error feedback when enqueue fails. | Wire `DownloadsViewModel` / `ObserveDownloadsUseCase` status map + error snackbar into `DiscoverScreen` (matching `SearchScreen`). |
| **Error reporting** | `TerminalStateNotificationHelper` posts system notification including `finalException?.message`; Timber logs `id`, `title`, `failureReason`. | `DownloadsScreen` displays `"Failed: ${errorMessage}"`, but no system failure notification; `SongDownloadHelper` swallows enqueue errors silently. | Silent enqueue failures and no completion/failure notification for background downloads. | Surface enqueue failures via snackbar/toast and add optional completion/failure notification in `DownloadWorker`. |
| **Provider-specific limitations** | Relies on unofficial InnerTube + cipher/PoToken/NewPipe + optional JioSaavn/TIDAL/8spine; breaks when YouTube rotates `player.js`, flags IPs, or restricts tracks. | Relies on non-DRM direct InnerTube URLs (plus authorized open/regional providers); rejects cipher-only/DRM/unplayable tracks honestly. | Any YTM track returning only `signatureCipher` or requiring DRM/auth/PoToken cannot be downloaded without circumvention. | Focus coverage gains on authorized downloadable alternate providers (Audius, JioSaavn, Internet Archive, Musopen, ccMixter) and rock-solid direct-stream download handling. |

---

## 6. Verified Reasons for Download Coverage Differences

Based strictly on inspected source code:

1. **Alternative audio source fallback (legitimate):** BeatWave's `YTPlayerUtils.playerResponseForPlayback` can substitute a **JioSaavn** stream for a YouTube Music track when the toggle is enabled (`YTPlayerUtils.kt:230-234, 778-840`). ARCLUNE already integrates JioSaavn, Audius, Internet Archive, Musopen, and ccMixter, yet does **not** fall back across them during download enqueue/execution.
2. **Cache-backed storage & `playerCache` reuse (legitimate):** BeatWave stores downloads in Media3 `DownloadCache` and reads through a 1 GB `playerCache` (`AppModule.kt:74-104`, `DownloadUtil.kt:143-178`). Any song the user streamed is already locally cached and finishes downloading rapidly without re-fetching bytes.
3. **Permissive UI gating (UX difference, not actual higher success):** BeatWave always shows the Download button without verifying downloadability (`bw_YouTubeSongMenu.kt:530-557`). Users perceive broader availability before tapping, even though BeatWave's own comments document frequent failures (`DownloadUtil.kt:368-374`).
4. **Additional InnerTube profiles (partial legitimate factor):** BeatWave tries 13 client profiles vs ARCLUNE's 8 (`YTPlayerUtils.kt:123-172` vs `YouTubeMusicClient.kt:230-240`). Some extra profiles (e.g., `IPADOS`, `TVHTML5`) may occasionally return direct non-ciphered URLs on tracks another client flags, though BeatWave's own comment notes `IPADOS` answered 0/5 in their probe (`YTPlayerUtils.kt:157`).
5. **Unofficial/restricted YouTube mechanisms (NOT adopted):** BeatWave runs `CipherDeobfuscator`, `EjsNTransformSolver`, `NewPipeExtractor`, and WebView `PoTokenGenerator` for protected/ciphered/bot-flagged YouTube streams. Those are unofficial circumvention mechanisms with legal/ToS, IP/rate-limit, breakage, and WebView reliability costs — ARCLUNE intentionally excludes them.

---

## 7. Confirmed Bugs & Limitations in ARCLUNE

| ID | Severity | Location | Finding |
|---|---|---|---|
| **A1** | Medium | `FileUtils.kt:18` | `isAudioFile()` omits `"webm"`, even though YTM downloads prefer Opus `.webm`. |
| **A2** | High | `DownloadRepositoryImpl.kt:79-83`, `SongDownloadHelper.kt:46-52`, `DiscoverViewModel.kt:1439-1444` | Pre-enqueue `getDownloadCapability()` throws `IllegalArgumentException` on transient failures and callers catch silently — zero queue row, zero retry button, zero user feedback. |
| **A3** | High | `DownloadWorker.kt:326` (via `DownloadRepositoryImpl.kt:326-331`) | WorkManager request sets no `NetworkType.CONNECTED` constraint and returns `Result.failure()` immediately instead of `Result.retry()` with backoff on transient 429/5xx/network errors. |
| **A4** | Medium | `DownloadRepositoryImpl.kt:226-237` | `pause()` deletes `.tmp`, discarding progress on large downloads so resume restarts from byte 0. |
| **A5** | Medium | `DownloadWorker.kt:157, 173` | `refreshedYtmUrl` is a single boolean across all attempts rather than bounded per-attempt refresh, so a second expiry on a dropped multi-chunk download cannot refresh again. |
| **A6** | Medium | `DownloadWorker.kt:238-246`, `DownloadsScreen.kt:175` | Cover artwork saved at `filesDir/covers/${providerItemId}.jpg` without provider prefix — two providers sharing an ID overwrite each other's offline artwork. |
| **A7** | Medium | `DownloadWorker.kt:309-319` | File validation checks existence, size > 0, `totalBytes`, and `Content-Type`, but performs no container magic-byte check (MP4 `ftyp`, WebM EBML, MP3 `ID3`/sync, FLAC `fLaC`, Ogg `OggS`). |
| **A8** | Medium | `DiscoverScreen.kt`, `DiscoverViewModel.kt` | Discover rows track only in-memory `enqueuedIds` (`"Queued"`) instead of observing canonical `downloads` flow (`DOWNLOADING %`, `COMPLETED`, `FAILED` + retry). |
| **A9** | Low–Medium | `DownloadWorker.kt` vs `ArclunePlaybackService.kt:252-257` | Worker does not reuse fully cached bytes from `playback_stream_cache`, re-downloading tracks the user already streamed. |
| **A10** | Low | `DownloadWorker.kt:126-130` | Provider-specific `Referer` rule (`ccmixter.org`) is hardcoded inside `DownloadWorker` instead of coming from a provider-neutral header map on `DownloadInfo`/`DownloadCapability`. |
| **A11** | External / Fundamental | `YouTubeMusicClient.kt` | Tracks returning only DRM-protected or `signatureCipher` responses, or `UNPLAYABLE`/age/geo/member restrictions, cannot be downloaded without bypassing protection mechanisms. |

---

## 8. Improvements Ranked by Impact & Effort

| Rank | Improvement | Impact | Effort | Addresses |
|---|---|---|---|---|
| **1** | Stop silent enqueue failures: persist retryable `FAILED`/`QUEUED` row on transient errors + surface snackbar feedback + wire live `downloads` state into `DiscoverScreen` | High | Small | A2, A8 |
| **2** | Add `Constraints(NetworkType.CONNECTED)` + WorkManager `Result.retry()` backoff for transient 429/5xx/network errors + bounded `403`/`410` refresh | High | Small | A3, A5 |
| **3** | Add `"webm"` to `FileUtils.isAudioFile()` + container magic-byte validation before marking `COMPLETED` | High | Small | A1, A7 |
| **4** | Preserve `.tmp` on `PAUSE` (delete only on `CANCEL`/`REMOVE`/`416`/corrupt payload) | Medium | Small | A4 |
| **5** | Namespace cover files as `${canonicalProvider}_${providerItemId}.jpg` (with read fallback to legacy path) | Medium | Small | A6 |
| **6** | Add provider-neutral optional request headers map on `DownloadCapability` / `DownloadInfo` (move `ccmixter.org` `Referer` out of `DownloadWorker`) | Medium | Small | A10 |
| **7** | Authorized multi-provider download fallback using existing `alternateProviders` + `RecordingIdentityMatcher` (e.g., if a YTM track is restricted, check downloadable JioSaavn/Audius/Archive.org/Musopen/ccMixter matches) | High | Medium | Coverage gap |
| **8** | Optional read-through/copy from `playback_stream_cache` when a YTM track is already 100% cached locally | Medium | Medium | A9 |
| **9** | Download progress/completion/failure notifications + optional quality/Wi-Fi-only settings | Medium | Medium | UX parity |
| **10** | Real-device cold-start airplane-mode verification across `.webm`, `.m4a`, `.mp3`, artwork, and `.lrc` sidecars | High | Small (requires ADB device) | Verification |

---

## 9. Recommended Implementation Plan (Smallest High-Impact Next Phase)

**Phase 9.4 — Download Reliability, Honest Feedback & Integrity Hardening** (no schema migration, no new dependencies, no DRM/cipher circumvention):

1. Add `"webm"` to `FileUtils.isAudioFile()` (`FileUtils.kt:18`).
2. Add container magic-byte validation helper in `DownloadWorker` before `tempFile.renameTo(finalFile)` (`ftyp` for MP4/M4A, `0x1A45DFA3` for WebM, `ID3`/MPEG frame sync for MP3, `fLaC`, `OggS`, `RIFF`).
3. Add `Constraints(requiredNetworkType = NetworkType.CONNECTED)` in `DownloadRepositoryImpl.enqueueWork()` and return `ListenableWorker.Result.retry()` (bounded by `runAttemptCount < 3`) for transient network/429/5xx failures in `DownloadWorker`.
4. Replace single `refreshedYtmUrl` boolean with a bounded counter (`maxRefreshes = 2`) in `DownloadWorker`.
5. Keep `.tmp` intact on `PAUSE` in `DownloadRepositoryImpl.pause()` and `DownloadWorker` `PAUSED` handling so paused downloads genuinely resume.
6. Namespace newly written cover artwork as `${canonicalProvider}_${providerItemId}.jpg` while keeping legacy `${providerItemId}.jpg` read fallback in `DownloadedMediaDataSource`, `DownloadRepositoryImpl`, and `DownloadsScreen`.
7. Wire live `ObserveDownloadsUseCase` state and enqueue error snackbar feedback into `DiscoverViewModel`/`DiscoverScreen`, and surface a clear failure message from `SongDownloadHelper` instead of silently swallowing errors.

**Follow-up Phase 9.5 (Authorized Multi-Provider Fallback):**
- When the primary provider cannot supply a downloadable non-DRM audio file, query `alternateProviders` (and registered authorized download providers) through `RecordingIdentityMatcher` so tracks available on JioSaavn/Audius/Internet Archive/Musopen/ccMixter download reliably with accurate provenance.

---

## 10. Tests Needed to Prove Improvements

1. `FileUtils.isAudioFile("track.webm")` returns `true`.
2. `DownloadWorker` magic-byte verification accepts valid MP4/WebM/MP3/FLAC/Ogg/WAV headers and rejects spoofed audio `Content-Type` containing random/ASCII/HTML/JSON bytes.
3. `DownloadWorker` returns `Result.retry()` on HTTP `429`/`503` and transient `IOException` when `runAttemptCount < 3`, and `Result.failure()` on HTTP `404`/`410`-permanent or after max attempts.
4. `DownloadWorker` refreshes an expired `ytm:` URL on chunk 2 after a prior refresh earlier in a long transfer (bounded refresh counter).
5. `DownloadRepositoryImpl.pause()` preserves `.tmp` so a subsequent `retry()` sends `Range: bytes=<offset>-` and completes without re-downloading byte `0..<offset>`.
6. Cover artwork saved under `${provider}_${providerItemId}.jpg` does not collide across two providers sharing the same `providerItemId`; legacy cover paths still render.
7. `DiscoverViewModel` reflects live `DOWNLOADING`/`COMPLETED`/`FAILED` status from `ObserveDownloadsUseCase` and surfaces an error message when enqueue fails.
8. Real-device ADB test: download a `.webm` and `.m4a` YTM track + an Audius/JioSaavn track → enable Airplane Mode → force-stop app → cold launch → confirm Library & Downloads list entries, artwork, lyrics sidecar, and full playback with seek.

---

## 11. Unresolved Questions & Technical Limitations

- **BeatWave installed APK vs `main`:** Latest release tag is `v6.1.1` (`2026-10-18`), while `main` (`98f638a9`) has commits through `2026-12-23`. Exact runtime behavior of an installed BeatWave APK was not inspected.
- **No connected ADB device:** Real-device streaming/download success rates, airplane-mode cold-start playback, and live YouTube HTTP status distribution (`OK` vs `signatureCipher` vs `LOGIN_REQUIRED`/`403`) were not measured in this audit.
- **Inherent YTM provider restriction:** YouTube/YouTube Music offers no official public third-party offline download API. Tracks serving only DRM-protected or cipher-protected streams remain genuinely non-downloadable in ARCLUNE without circumvention.
- **JioSaavn/alternate-provider overlap:** How often a restricted YTM track has an exact authorized match on JioSaavn/Audius/Internet Archive/Musopen/ccMixter has not yet been benchmarked quantitatively.

---

## 12. Source Reference Index

### BeatWave (`vortexapps67/BeatWave` @ `98f638a9bcc52f4193966640284370f65414091c`)
- `app/src/main/kotlin/com/beatwave/music/di/AppModule.kt:74-104` — `PlayerCache` (1 GB default LRU, `filesDir/exoplayer`) & `DownloadCache` (`NoOpCacheEvictor`, `filesDir/download`).
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadUtil.kt:103-141` — Auto-download-on-like observer.
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadUtil.kt:143-199` — `CacheDataSource(playerCache)` read-through + `YTPlayerUtils.playerResponseForPlayback(..., allowLossless = false)`.
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadUtil.kt:202-259` — `FormatEntity` upsert, `SongEntity` backfill, thumbnail pre-cache with raw `diskCacheKey`.
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadUtil.kt:314-328` — `&range=0-contentLength` suffix for YT streams, skipped for JioSaavn/TIDAL/Spine; absolute expiry deadline.
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadUtil.kt:335-402` — `DownloadManager` (`maxParallelDownloads = 3`), `TerminalStateNotificationHelper`, failure logging comment.
- `app/src/main/kotlin/com/beatwave/music/playback/ExoDownloadService.kt:27-109` — Foreground `DownloadService`, `PlatformScheduler`, terminal failure notification with exception message.
- `app/src/main/kotlin/com/beatwave/music/playback/DownloadActions.kt:47-131` — Pure predicates protecting `COMPLETED` items from bulk cancel/re-queue.
- `app/src/main/kotlin/com/beatwave/music/playback/MusicService.kt:2817-2885` — `onPlayerError` recovery routing (403, 416, parsing, network wait).
- `app/src/main/kotlin/com/beatwave/music/playback/MusicService.kt:3270-3321` — Read-only `downloadCache` → `playerCache` → `OkHttpDataSource` chain.
- `app/src/main/kotlin/com/beatwave/music/playback/MusicService.kt:3467-3639` — `ResolvingDataSource`, plain `mediaId` lookup before `#flac` namespace, `CHUNK_LENGTH` subrange (`4682`).
- `app/src/main/kotlin/com/beatwave/music/utils/YTPlayerUtils.kt:123-172` — 13-client InnerTube profile list & probe notes (`IPADOS` 0/5).
- `app/src/main/kotlin/com/beatwave/music/utils/YTPlayerUtils.kt:230-840` — 8spine/TIDAL/JioSaavn intercepts.
- `app/src/main/kotlin/com/beatwave/music/utils/YTPlayerUtils.kt:942, 1111, 1177, 1451-1474` — Unofficial `PoTokenGenerator`, `EjsNTransformSolver`, `CipherDeobfuscator`, `NewPipeExtractor` paths.
- `app/src/main/kotlin/com/beatwave/music/utils/YTPlayerUtils.kt:1349-1408` — `findFormat` (`isOriginal` fallback, Opus `+10240`) and `HEAD`-only `validateStatus`.
- `app/src/main/kotlin/com/beatwave/music/ui/menu/YouTubeSongMenu.kt:487-558` — Unconditional Download menu entry.
- `app/src/main/kotlin/com/beatwave/music/db/entities/FormatEntity.kt:12-26` — Persisted audio format metadata schema.

### ARCLUNE (`/home/saad/Arclune` current working tree)
- `app/src/main/java/com/arclune/core/util/FileUtils.kt:16-19` — `isAudioFile()` missing `"webm"`.
- `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicClient.kt:230-430, 933` — 8 client profiles, ranked validation with matching `User-Agent` and `HEAD` → `Range: bytes=0-0` fallback, `EXPIRY_SAFETY_MARGIN_SEC = 90L`.
- `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicStreamResolver.kt:79-98` — `YTM_SCHEME = "ytm"`, transient memory cache (`64`).
- `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicProvider.kt` — `getDownloadCapability`, `getDownloadInfo`, `downloadSupported = true`.
- `app/src/main/java/com/arclune/data/download/ProviderDownloadSource.kt:117-155` — Unblocked `ytm`, skips redundant `getTrack()`, avoids caching `NotDownloadable` for `ytm`.
- `app/src/main/java/com/arclune/data/download/DownloadPackage.kt:1-61` — Self-contained song package directory layout.
- `app/src/main/java/com/arclune/data/download/DownloadWorker.kt:56, 92, 150-319, 463-481` — Lazy `ytm:` resolution, extension reconciliation, `MAX_DOWNLOAD_ATTEMPTS = 3`, `isInvalidAudioContentType`, `Content-Range` parsing, `tempFile.renameTo`, error handling.
- `app/src/main/java/com/arclune/data/repository/DownloadRepositoryImpl.kt:48-59, 94-110, 201-258, 309-331, 410` — Recovery on init, metadata backfill, `pause()`/`.tmp` deletion, `enqueueWork` without network constraints.
- `app/src/main/java/com/arclune/data/download/DownloadReconciler.kt:1-229` — Non-destructive startup reconciliation and legacy package migration.
- `app/src/main/java/com/arclune/data/download/DownloadedMediaDataSource.kt` — `COMPLETED` + `length() > 0L` → `SongSource.ARCLUNE_DOWNLOAD`.
- `app/src/main/java/com/arclune/playback/SongResolver.kt` — Direct offline `file://` playback resolution with streaming fallback when missing.
- `app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt:220-281, 555-556` — 100 MB LRU `playback_stream_cache`, `YTM_CHUNK_LENGTH = 10 MB`, `file://`/`content://` bypass.
- `app/src/main/java/com/arclune/domain/catalog/DiscoveryCatalogMappers.kt:207-213` — `downloadSupported` logic.
- `app/src/main/java/com/arclune/ui/downloads/DownloadsScreen.kt:175` — Cover path lookup; UI states.
- `app/src/main/java/com/arclune/ui/downloads/SongDownloadHelper.kt:46-52` — Silent catch returning `false`.
- `app/src/main/java/com/arclune/ui/discover/DiscoverViewModel.kt:1280-1285, 1439-1444` — Eager `downloadableIds` and silent `enqueue()` catch.
- `app/src/main/java/com/arclune/ui/search/SearchScreen.kt` — Live `songDownloads` status rendering in `OnlineSearchResultRow`.

---

## 13. Phase 9.4 Addendum — Stream Cache Reuse Verdict & BeatWave Extraction Analysis

### 13.1 Stream Cache Reuse Investigation (`cacheDir/playback_stream_cache`)

**Verdict: Deferred (not safely implementable without a dedicated cache provenance & ownership refactor).**

Inspected `ArclunePlaybackService.kt:252-282`:
- `playbackCache` is a `SimpleCache` (100 MB `LeastRecentlyUsedCacheEvictor`) created and owned inside `ArclunePlaybackService`, not injected into `DownloadWorker` / Hilt graph.
- Cache entries are keyed only by `"ytm:$ytmVideoId"` with `YTM_CHUNK_LENGTH = 10 MB` and `CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR`.
- **No format/MIME/bitrate/etag provenance** is stored alongside cache entries — two resolutions of the same `videoId` (e.g., Opus WebM vs AAC MP4) share the same key.
- **No completeness guarantee across partial seeks**: a user who jumped from `0:00` to `2:30` leaves disjoint cached spans in `SimpleCache`, and `ContentMetadata.getContentLength()` is not guaranteed present for every cached entry.
- **LRU eviction race**: `LeastRecentlyUsedCacheEvictor` can evict spans concurrently while `DownloadWorker` attempts to read them.
- **Safety decision**: Because assembling partial/mismatched cache spans could silently produce corrupt standalone files, cache reuse is intentionally left unimplemented in Phase 9.4. Implementing it safely in a future phase would require (a) a Hilt-managed shared cache instance, (b) format-qualified cache keys (`ytm:$videoId:$itag:$mime`), and (c) verified contiguous `0..contentLength` span checks + `DownloadIntegrity.validateAudioContainer()` before promotion.

### 13.2 BeatWave Extraction Mechanisms — Role, Status, Dependencies & Limitations

All findings verified from `vortexapps67/BeatWave` (`main` @ `98f638a9bcc52f4193966640284370f65414091c`). Documented strictly for architectural understanding; **none of the unofficial YouTube circumvention components were implemented in ARCLUNE**.

| Component | Official / Unofficial | Output Form | Dependencies & Runtime Cost | Role, Failure Modes & Limitations |
|---|---|---|---|---|
| **`CipherDeobfuscator`** (`utils/cipher/CipherDeobfuscator.kt`) | Unofficial | Deobfuscated HTTPS URL string | Hidden Android `WebView` (`CipherWebView`) + live download of YouTube's `player.js` | Evaluates YouTube's obfuscated `signatureCipher` JS when a player response omits a direct `url`. High memory/cold-start cost (hence BeatWave's `prewarm()` hook); breaks whenever YouTube restructures `player.js`; fails on WebView-less/restricted devices. Circumvents YouTube's stream-protection layer. |
| **`EjsNTransformSolver`** (`utils/sabr/EjsNTransformSolver.kt`) | Unofficial | Transformed URL `n` parameter | Hidden Android `WebView` + bundled JS AST parser assets (`assets/solver/meriyah.js`, `astring.js`, `yt.solver.core.js`) | Mirrors `yt-dlp`'s AST-based `n`-parameter transform solver for SABR streaming URLs to avoid server throttling. Heavy asset/JS evaluation overhead, brittle against `player.js` AST changes, relies on WebView availability. |
| **`NewPipeExtractor`** (`YTPlayerUtils.kt:11, 1416, 1470`) | Unofficial | Stream URL / signature timestamp | External Java extractor library (Rhino JS engine) | Secondary fallback for signature timestamp lookup and stream URL extraction when primary cipher extraction fails; skipped on age-restricted items (`skipNewPipe`). Carries heavy Rhino footprint and lags upstream YouTube rotations. |
| **`PoTokenGenerator` & `PoTokenWebView`** (`utils/potoken/PoTokenGenerator.kt`, `PoTokenWebView.kt`) | Unofficial | `poToken` query param (`?pot=...`) | Hidden Android `WebView` + `CookieManager` + `assets/po_token.html` + `MainScope` + `OkHttpClient` | Generates client-side Proof-of-Origin anti-bot tokens for flagged/bot-checked requests. Explicitly tracks `webViewBadImpl` and `recreateNext` flags because the WebView frequently hangs/times out in background services. Attempts to evade YouTube's anti-bot enforcement. |
| **Alternative audio resolution** (`YTPlayerUtils.kt:230-840`) | Multi-source intercept (uses JioSaavn; optional TIDAL / 8spine modules) | Direct audio HTTPS URL (`isSaavnStream`, `isTidalStream`, `isSpineStream`) | JioSaavn service, optional user-configured TIDAL instance, or dynamic 8spine QuickJS modules | Legitimate architectural pattern when pointing to **authorized** catalogs: matches track title/artist/duration against secondary sources when the primary source fails. Downloads pass `allowLossless = false` so offline cache keys don't mix FLAC and Opus bytes. Risks mismatches on covers/remixes if duration/artist matching isn't strict. |
| **Media3 `DownloadService` + `SimpleCache`** | Official AndroidX Media3 API | Cache spans inside `filesDir/download` (not standalone audio files) | `androidx.media3:media3-exoplayer` offline module, `PlatformScheduler` | Provides built-in parallel downloads (`maxParallelDownloads = 3`), background foreground service, and span-level caching. Trade-off vs ARCLUNE: files are opaque cache chunks rather than clean standalone `.m4a`/`.webm`/`.mp3` song packages with `.lrc`/`.json` sidecars. |

### 13.3 Why ARCLUNE Retains Its Standalone File Architecture

- Produces genuine, self-contained song packages (`filesDir/downloads/<pkg>/<file>.<ext>` + optional `.lrc`/`.json` sidecars) with clear magic-byte validation (`DownloadIntegrity`).
- Plays cleanly offline via standard `file://` URIs in `DownloadedMediaDataSource` → `SongResolver` → `ArclunePlaybackService`, with zero cache-span ambiguity or `#flac`/Opus collision risk.
- Zero WebView memory overhead, zero bundled JS solver assets, zero anti-bot/DRM circumvention code.
- Adoption path for broader coverage without circumvention: Phase 9.4 hardens reliability/integrity/UI/pause-resume/retry/headers; a future Phase 9.5 can add **authorized multi-provider fallback** (using ARCLUNE's existing `alternateProviders` + `RecordingIdentityMatcher` against downloadable Audius/JioSaavn/Internet Archive/Musopen/ccMixter tracks).


## 14. Phase 9.5 — Authorized Multi-Provider Download Fallback

Added an authorized, conservative multi-provider fallback inside ARCLUNE's existing download pipeline without adding a second download manager, new dependencies, or a Room schema migration.

### 14.1 Fallback Architecture
- **Entry point**: `DownloadRepositoryImpl.enqueue()` calls `authorizedDownloadSource.resolveCapabilityWithDetails(item)`.
- **Fast path preserved**: When the item's own provider returns `DownloadCapability.Downloadable` (or a merged `streamUri` is already present with no registered own provider), fallback is **never invoked**.
- **Fallback trigger**: `ProviderDownloadSource` invokes `AuthorizedDownloadFallbackResolver.findDownloadableFallback()` only when the primary provider is missing, blocked (`itunes` preview-only, `netease` VIP), fails `getTrack()`, or returns `NotDownloadable`.
- **Single-flight deduplication**: Per-canonical-key `Mutex` guards in both `ProviderDownloadSource` and `AuthorizedDownloadFallbackResolver` ensure concurrent download requests for the same unavailable track share one fallback search without cross-cancelling callers.
- **Reused infrastructure**: Selected fallback candidates download through the existing `DownloadRepositoryImpl` → WorkManager (`NetworkType.CONNECTED`, exponential backoff) → `DownloadWorker` → `DownloadIntegrity` → `DownloadPackage` → `DownloadedMediaDataSource` pipeline, preserving pause/resume, bounded YTM URL refresh, container validation, namespaced covers, and sanitized optional `requestHeaders`.
- **Hard authorization boundary**: `mp3pm` remains strictly blocked without fallback bypass. No DRM bypass, `signatureCipher` deobfuscation, PoToken/anti-bot circumvention, or unauthorized scraping is performed.

### 14.2 Provider Eligibility & Priority Ordering
- **Excluded**: `itunes` (preview-only), `mp3pm` (unauthorized), `local`, and the original failed provider itself.
- **Candidate-level guards**: NetEase rejects `isFreeTrial == "true"` and `fee != 0`; Audius rejects `isDownloadable == "false"`.
- **Deterministic order**:
  1. Valid downloadable providers listed in `item.extra["alternateProviders"]` (preserving hint order).
  2. Remaining registered eligible providers in fixed order: `jiosaavn`, `audius`, `ytm`, `netease`, `kugou`, `ccmixter`, `musopen`, `internet_archive`, `openverse`, then any future provider alphabetically.
- **Bounded resource usage**: `Semaphore(3)` concurrent searches, limit `8` candidates/provider, `6s` search timeout, `6s` capability timeout, max `5` `getDownloadCapability()` checks on accepted candidates only. Full audio files are never downloaded to compare candidates.

### 14.3 Matching Confidence & Mismatch Safeguards
- Reuses `RecordingIdentityMatcher.evaluate(identity, candidate)` (`arePlaybackVariantsCompatible` rejects studio/remix/cover/live/acoustic/instrumental/karaoke/sped-up/slowed/tribute/parody/edit/music-video mismatches, plus artist and title floors).
- Additional conservative offline-download guards when `!isrcMatched`:
  - `DOWNLOAD_CONFIDENCE_THRESHOLD = 0.72` (stricter than playback's `0.68`).
  - `DOWNLOAD_MAX_DURATION_DELTA_MS = 25_000L` and `DOWNLOAD_MAX_DURATION_RATIO = 1.20` (synthetic 30s iTunes preview durations are already zeroed by `DiscoveryItem.toRecordingIdentity()`).
- Deterministic tie-breaking: `isrcMatched` desc → `alternateProviders` hint desc → `confidence` desc → provider priority asc → `providerTrackId` asc.

### 14.4 Canonical Identity & Source Tracking (No Room Migration)
- `DownloadEntity.provider` / `providerItemId` and all display metadata (`title`, `artist`, `album`, `artworkUrl`, `durationMs`, etc.) remain locked to the **original requested canonical song identity**, preserving the unique `(provider, providerItemId)` index and preventing duplicate fallback rows.
- `DownloadEntity.sourceUrl` stores the actual downloadable source URL (or `ytm:<videoId>` lazy handle when a fallback selects YouTube Music).
- A lightweight sibling sidecar `<baseName>.source.json` (`DownloadSourceMetadata`) inside `DownloadPackage` records `requestedProvider`, `requestedItemId`, `sourceProvider`, `sourceTrackId`, `confidence`, `isrcMatched`, and `fallbackUsed`. Written atomically at enqueue time, surfaced via `Download.sourceProvider` / `Download.sourceTrackId` / `Download.isFallbackSource`, and deleted on `remove()`, `clearCompleted()`, and worker orphan cleanup.
- Cover artwork remains keyed to the canonical requested identity via `DownloadIntegrity.namespacedCoverFileName(entity.provider, entity.providerItemId)`.

### 14.5 User-Facing Behavior
- `DownloadUnavailableException` (subclass of `IllegalArgumentException`) carries honest failure messages distinguishing no alternate providers, no accurate match, matching candidate without downloadable source, alternate network failure, and HTTP 429 rate limiting.
- `SongDownloadHelper` returns `DownloadUnavailableException.userMessage` directly to `SearchScreen` / `SearchViewModel`.
- `DiscoverViewModel` / `DiscoverScreen` displays a concise non-disruptive snackbar (`downloadStatusMessage`) when downloading a verified match from an alternate provider (e.g., `"Original source unavailable — downloading verified match from JioSaavn."`).
- `DownloadsScreen` appends `" • via <Provider>"` to the status line when `download.isFallbackSource` is true.

### 14.6 Limitations & Assumptions
- Verified against ARCLUNE's unit/Robolectric tests with deterministic fake providers only; **no live third-party provider calls** were made in tests.
- Actual alternate coverage depends on whether third-party catalogs carry the same recording with an accessible, non-restricted downloadable stream at download time.
- Combined real-device end-to-end verification is deferred to the user's manual pass after implementation phases complete.
- Note on `DiscoverViewModel.enqueue()`: it preserves its pre-existing `getDownloadCapabilityUseCase(item)` check for compatibility with existing tests (`Phase94DownloadReliabilityTest`); successful `Downloadable` resolutions hit `ProviderDownloadSource.capabilityCache` on the subsequent `enqueue()` call with no extra network traffic.

### 14.7 Test Coverage
- Added `app/src/test/java/com/arclune/data/download/Phase95DownloadFallbackTest.kt` covering:
  - Direct source available (no fallback invoked) and direct unavailable (fallback invoked)
  - Exact alternate match & deterministic ISRC tie-breaking
  - Rejections: wrong artist, duration mismatch, live, remix, cover, karaoke
  - Failure modes: no alternates, all searches failed, rate-limited (429), matching candidate `NotDownloadable`, capability resolution exception
  - Repository integration: canonical identity lock, `.source.json` provenance sidecar, duplicate prevention, optional request header forwarding, cleanup on `remove()`
  - Prompt `CancellationException` propagation
  - `SongDownloadHelper` honest failure message surfacing & `DiscoverViewModel` fallback status message
  - `mp3pm` strictly blocked without fallback; `iTunes` preview-only item falling back cleanly
  - NetEase VIP & Audius non-downloadable candidate skipping + concurrent single-flight deduplication
