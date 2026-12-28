# ARCLUNE V3 — MASTER DEVELOPMENT ROADMAP

> **Authoritative Specification & Execution Blueprint**  
> **Repository Baseline**: Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Target Version**: V3.0.0 Master Architecture  
> **Author**: Antigravity Assistant  
> **Date**: November 2026  
> **Status**: APPROVED PLANNING SPECIFICATION (Strict Investigation Baseline — Zero Implementation Code)

---

## Instructions for AI Agents & Developers

> [!IMPORTANT]
> **MANDATORY PROTOCOL FOR ALL V3 SESSIONS**
> 1. **Strict 5-Step Lifecycle**: Every implementation assignment MUST strictly follow:
>    `AUDIT` → `FINDINGS & PLAN` → `IMPLEMENTATION` → `VERIFICATION` → `REPORT`.
> 2. **Explicit User Authorization**: Never begin an implementation step without explicit user review and approval of the Audit and Implementation Plan.
> 3. **Non-Destructive Operations**: Never reset, clean, or discard user files. Never run `git reset --hard` or `git clean -fd`.
> 4. **No Code Modification During Planning**: This roadmap is an investigation and planning deliverable. No source code changes are authorized until Phase 0 is formally signed off.
> 5. **Preserve Crimson Baseline**: The current Classic Crimson (`#C2183A`) visual identity is the authoritative baseline and must never be broken or visually regressed.
> 6. **Verification Integrity**: Compilation alone (`assembleDebug` or `tsc`) does NOT constitute completion. Real-device execution, automated tests, and live network playback verification are mandatory.

---

## 1. V3 Product Objectives

Arclune V3 delivers structural upgrades across five core pillars:

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                            ARCLUNE V3 CORE PILLARS                          │
├──────────────────────────┬──────────────────────────────────────────────────┤
│ 1. Music Provider        │ Resolve JioSaavn & Jamendo failures; integrate   │
│    Ecosystem             │ Audius & Archive.org; verify independent playback│
├──────────────────────────┼──────────────────────────────────────────────────┤
│ 2. Lyrics Ecosystem      │ LRCLIB standard; native sync (KRC/LRC/TTML);     │
│    Enhancement           │ manual search & selection; misattribution guard  │
├──────────────────────────┼──────────────────────────────────────────────────┤
│ 3. True Discovery &      │ ListenBrainz/MusicBrainz stats; Audius trending; │
│    Recommendations       │ local history "Made for You"; streamability gate │
├──────────────────────────┼──────────────────────────────────────────────────┤
│ 4. Modular Theme         │ Excise dead sketch code; preserve Crimson;       │
│    Architecture          │ implement Frutiger Aero & Editorial Modern       │
├──────────────────────────┼──────────────────────────────────────────────────┤
│ 5. Animation &           │ Smooth player expansion; queue drag-and-drop;    │
│    Interaction Polish    │ 60fps low-end budget; reduced-motion compliance  │
└──────────────────────────┴──────────────────────────────────────────────────┘
```

---

## 2. Strictly Enforced Development Lifecycle

Every phase and subtask in this roadmap must execute through five mandatory steps:

```mermaid
flowchart LR
    Step1["Step 1: AUDIT<br/>(Forensic inspection, zero code changes)"] --> 
    Step2["Step 2: FINDINGS & PLAN<br/>(Root causes, file changes, acceptance criteria)"] --> 
    Gate{{"User Sign-off<br/>Gate"}} --> 
    Step3["Step 3: IMPLEMENTATION<br/>(Scoped code execution, no scope creep)"] --> 
    Step4["Step 4: VERIFICATION<br/>(Unit tests, real playback, UI inspection)"] --> 
    Step5["Step 5: REPORT<br/>(Changes made, proof evidence, limitations)"]
```

### Step 1: AUDIT
- Inspect existing codebase, logs, and network behavior before altering files.
- Document: existing architecture, relevant files, observed symptoms, dependencies, existing tests, and regression risks.
- **Rule**: Absolutely zero code modifications during audit.

### Step 2: FINDINGS AND IMPLEMENTATION PLAN
- Distinguish confirmed root causes from hypotheses based on evidence.
- Produce exact implementation proposal: files to modify, new files to create, APIs touched.
- Define explicit acceptance criteria and dependencies.
- **Rule**: Plan must be presented to and approved by the user before moving to implementation.

### Step 3: IMPLEMENTATION
- Implement strictly the approved task scope.
- Do not refactor unrelated classes or introduce future-phase features.
- Preserve existing working behavior and architecture invariants.

### Step 4: VERIFICATION
- Execute automated tests (`./gradlew testDebugUnitTest`, `npm test` in web and backend).
- Real-device runtime verification: execute playback, network handover, and UI rendering on physical device (e.g. Samsung Galaxy M21 via ADB) or browser.
- Capture logs, network traces, and evidence.
- **Rule**: Compilation success alone does not count as completion.

### Step 5: REPORT
- Produce a dedicated completion report detailing: files modified, root causes resolved, test results, performance impact, remaining issues, and known limitations.
- Update tracking documents (`V3_PHASE_TRACKER.md`).

---

## 3. Master Phase Structure & Execution Blueprint

```
Phase 0: Project Baseline & Environment Audit
    │
    ├── Phase 1: JioSaavn Investigation, Latency & Playback Repair
    │       │
    │       └── Phase 2: Jamendo Credential, License & Playback Restoration
    │               │
    │               └── Phase 3: Existing Provider Stability (NetEase & KuGou)
    │                       │
    │                       └── Phase 4: New Provider Research & Staged Integration
    │                               │
    ├── Phase 5: Lyrics Ecosystem Enhancement ◄───────────────────┘
    │       │
    ├── Phase 6: Music Discovery & True Recommendations
    │       │
    ├── Phase 7: New Theme Architecture & Clean-Slate Engine
    │       │
    ├── Phase 8: Animation & Micro-Interaction Polish
    │       │
    └── Phase 9: Full Application Quality Assurance & Release Readiness
```

---

### PHASE 0 — PROJECT BASELINE & FORENSIC AUDIT

**Goal**: Establish complete codebase truth, verify test suites, catalog technical debt, and establish the signed baseline.

#### Subtasks:
- **0.1 Codebase & Dependency Audit**:
  - Audit Android build (`app/build.gradle.kts`, target SDK 35, Hilt, Media3 1.5.x, Room 2.6.x).
  - Audit Web build (`web/package.json`, Vite 5, React 18, Tailwind 3.4).
  - Audit Backend adapter (`backend/package.json`, Express 4, Node.js 22).
- **0.2 Baseline Test Execution**:
  - Run and verify all 154 Android unit test files (`./gradlew testDebugUnitTest`).
  - Run and verify all 32 Web test files (`cd web && npm test`).
  - Run and verify all 19 Backend test files (`cd backend && npm test`).
- **0.3 Technical Debt & Legacy Remnants Register**:
  - Catalog legacy `ArcluneThemeVariant` and sketch assets across Android.
  - Document CORS and proxy dependencies between Web and Backend.
  - Document Render free-tier cold-start latencies and timeout risks.
- **0.4 Baseline Sign-off Report**:
  - Produce initial baseline sign-off artifact.

**Acceptance Criteria**:
- Complete inventory of all source files and test suites.
- 100% green test execution recorded across all three sub-projects.
- Zero source code changes introduced.

---

### PHASE 1 — JIOSAAVN INVESTIGATION & PLAYBACK REPAIR

**Goal**: Troubleshoot and resolve JioSaavn upstream timeouts, regional language bias, and CDN link expiration.

#### Subtasks:
- **1.1 JioSaavn Latency & Timeout Audit**:
  - Profile upstream API response times for `search.getResults` and `song.getDetails`.
  - Audit frontend `BackendApiClient` timeout configurations (10s limit vs 11s spikes).
  - Profile Render spin-down recovery impact on Web client requests.
- **1.2 Resilient Client Timeout & Keep-Alive Architecture**:
  - Implement progressive streaming search indicators and increase client timeout ceiling to 15s with exponential backoff retry.
  - Evaluate lightweight backend keep-alive ping or edge proxy migration (e.g. Cloudflare Worker) to eliminate 45-second Render cold starts.
- **1.3 Language Preference & Search Disambiguation**:
  - Add configurable language preference headers/parameters (`hindi`, `english`, `punjabi`, `tamil`, `telugu`) to prevent international artist queries from returning unwanted regional covers.
- **1.4 Dynamic Stream Re-Resolution & CDN Bitrate Selection**:
  - Verify DES decryption (`DesDecoderUtil.kt` on Android, `crypto.ts` on backend).
  - Implement dynamic on-demand stream re-resolution when replaying cached tracks with expired CDN tokens.
  - Standardize adaptive bitrate fallback (320kbps → 160kbps).
- **1.5 Verification & Benchmark**:
  - Verify live playback on Android ExoPlayer and Web HTML5 audio.
  - Verify search latency, cancel-in-flight behavior, and network handover.

**Acceptance Criteria**:
- Zero 10-second client timeout aborts on warm or cold JioSaavn searches.
- English and international search queries return authentic track matches.
- Audio playback initiates in < 1,200ms on broadband and < 2,500ms on cellular LTE.
- Expired CDN stream links recover transparently without breaking playlist queues.

---

### PHASE 2 — JAMENDO CREDENTIAL & PLAYBACK RESTORATION

**Goal**: Resolve the Jamendo API suspension on Web, fix Android fallback defaults, and restore legitimate streaming and downloading.

#### Subtasks:
- **2.1 Credential & Application Status Audit**:
  - Confirm Jamendo developer account status and register official non-suspended client credentials.
  - Audit credential distribution: `local.properties` (Android), `web/.env.production` (Web), and CI secrets.
- **2.2 Safe Credential Management & Build Fallback**:
  - Eliminate `"YOUR_JAMENDO_CLIENT_ID"` compile failure path; implement clean error states when keys are missing.
  - Securely wire the updated client ID into Vite build configuration (`VITE_JAMENDO_CLIENT_ID`).
- **2.3 Upstream Error Classification**:
  - Update `JamendoApiClient.ts` and `JamendoMusicProvider.kt` to explicitly parse Jamendo header error codes (Code 11: Suspended, Code 12: Rate Limited).
  - Surface friendly UI messaging: *"Jamendo service temporarily unavailable; please check back shortly"* instead of silent failures.
- **2.4 Stream Resolution & Download Validation**:
  - Validate direct MP3 streaming from `storage.jamendo.com`.
  - Validate download capability check (`audiodownload_allowed == true` and valid `audiodownload` URL).
- **2.5 Verification & Playback Testing**:
  - Execute end-to-end playback and download verification across Android and Web.

**Acceptance Criteria**:
- Jamendo API returns HTTP 200 with `status: "success"` (zero Code 11 suspended errors).
- Tracks stream reliably on both Android ExoPlayer and Web Dual-Deck audio.
- Permitted Creative Commons tracks download successfully to local storage on Android.

---

### PHASE 3 — EXISTING PROVIDER STABILITY (NETEASE & KUGOU)

**Goal**: Address overseas DRM geofencing, cleartext security isolation, and error classification for NetEase and KuGou.

#### Subtasks:
- **3.1 Overseas IP DRM Audit**:
  - Profile NetEase behavior for non-China IPs on commercial vs. open catalog tracks.
  - Profile KuGou search and stream availability for commercial songs.
- **3.2 Cleartext Security Enforcement (KuGou)**:
  - Audit Android `network_security_config.xml` to ensure cleartext HTTP for `mobilecdn.kugou.com` remains strictly domain-scoped (`includeSubdomains="false"`).
  - Ensure Web client never initiates mixed-content cleartext requests; route through backend adapter.
- **3.3 Playability Tagging & Fallback Matching**:
  - When NetEase or KuGou returns an unstreamable commercial track (`streamUri: null`), mark the item as `Unplayable (Overseas Restricted)` in search results.
  - Implement automatic waterfall matching: if an unplayable track is queued, search JioSaavn or Audius for an alternative playable stream.
- **3.4 Verification**:
  - Verify that unplayable tracks do not crash or stall the player queue.
  - Verify cleartext quarantine via network security audit.

**Acceptance Criteria**:
- Non-streamable overseas songs cleanly reject playback with user-facing explanation (`"Song unavailable due to regional licensing"`).
- KuGou cleartext lyrics function reliably on Android without exposing general traffic.
- Zero audio buffer stalls or infinite loading spinners on unplayable tracks.

---

### PHASE 4 — NEW PROVIDER RESEARCH & STAGED INTEGRATION

**Goal**: Integrate approved streaming and open audio providers independently, with dedicated audits and verification for each.

#### Subtasks:
- **4.1 Audius Full Integration**:
  - *Audit*: Evaluate public REST endpoints, rate limits, `app_name` requirement, and storage node 302 redirects.
  - *Plan & Implementation*: Implement `AudiusMusicProvider` on Android and update `AudiusApiClient` on Web. Expose full search, trending charts, and 320kbps MP3 streaming.
  - *Verification*: Playback test 10 trending Audius tracks on Android and Web; verify seek, pause, and gapless handoff.
- **4.2 Internet Archive Audio Stabilization**:
  - *Audit*: Evaluate Live Music Archive and 78rpm collection search schemas.
  - *Plan & Implementation*: Stabilize metadata extraction and direct VBR MP3 streaming. Implement download capability for public domain concerts.
  - *Verification*: Verify audio stream latency and file download integrity.
- **4.3 Creative Commons Ecosystem Consolidation**:
  - *Audit*: Review ccMixter and Musopen endpoints.
  - *Plan & Implementation*: Consolidate open audio into an "Open Library" category with clear Creative Commons attribution badges.
  - *Verification*: Verify licensing strings and streaming reliability.
- **4.4 Rejected Provider Documentation**:
  - Formally record the technical justification for rejecting SoundCloud (Artist Pro subscription gating) and Deezer (30-second preview limit).

**Acceptance Criteria**:
- Audius provides high-quality 320kbps streams across search and discovery on both platforms.
- Internet Archive live concert tracks play and download seamlessly.
- Every provider is integrated and verified in its own independent git commit.

---

### PHASE 5 — LYRICS ECOSYSTEM ENHANCEMENT

**Goal**: Build a resilient, accurate, and multi-source lyrics infrastructure with manual search and misattribution protection.

#### Subtasks:
- **5.1 LRCLIB Integration & Cross-Platform Parity**:
  - *Audit*: Evaluate LRCLIB rate limits, dynamic thresholds, and required `User-Agent` / `Lrclib-Client` headers.
  - *Plan & Implementation*: Standardize LRCLIB as the primary open lyrics source. Add automated backoff on HTTP 429 (`Retry-After`). Upgrade Web client to match Android's candidate resolver.
- **5.2 Provider Native Lyrics Consolidation**:
  - Integrate native provider lyrics: JioSaavn (synced/plain), NetEase (synced LRC), KuGou (KRC syllable sync), and AMLL (TTML syllable sync).
  - Implement ranker preference: Syllable TTML > Syllable KRC > Synced LRC > Plain Text.
- **5.3 Musixmatch Policy & Integration Decision**:
  - Formally evaluate Musixmatch free-tier 30% truncation policy.
  - Reject default automated querying of Musixmatch to prevent truncated lyrics from ruining user experience. Implement optional user BYOK preference in Settings.
- **5.4 Manual Lyrics Search & Selector UI**:
  - Build UI dialog allowing users to manually search lyrics when automatic matching fails or pairs the wrong track.
  - Allow user to pick from a candidate list with live preview.
- **5.5 Misattribution Protection & Offset Persistence**:
  - Validate candidate duration against track duration (reject candidates with > 8-second duration mismatch unless manually confirmed).
  - Implement persistent manual time offset slider (`+/- 3000ms` in 50ms increments) saved per track ID in Room / IndexedDB.
- **5.6 Verification**:
  - Verify lyrics synchronization across 20 diverse tracks.
  - Verify manual search, selection, and offset persistence.

**Acceptance Criteria**:
- Automatic lyrics resolution achieves > 85% success on catalog tracks.
- Zero truncated 30% lyrics displayed.
- Manual lyrics search allows selecting and binding alternative lyrics.
- User-adjusted offsets persist across track replays and app restarts.

---

### PHASE 6 — MUSIC DISCOVERY & TRUE RECOMMENDATIONS

**Goal**: Replace hardcoded genre strings with real discovery feeds, trending endpoints, and genuine history-based recommendations.

#### Subtasks:
- **6.1 Provider-Driven Discovery Shelves**:
  - Integrate real-time trending endpoints: Audius Trending, Apple Music Top Charts, JioSaavn Top Hits, and Jamendo Featured.
  - Replace static `DiscoverEditorialLanding` hardcoded chips with live dynamic shelves.
- **6.2 ListenBrainz & MusicBrainz Integration**:
  - *ListenBrainz*: Integrate sitewide top artists, fresh release radar, and optional user scrobble account linking for collaborative filtering.
  - *MusicBrainz*: Query artist relationship graphs (`inc=artist-rels`) and community tags for deep "Similar Artists" discovery. Honor 1 req/sec rate limit.
- **6.3 Authentic "Made for You" Recommendation Engine**:
  - Build genuine local recommendation algorithm driven by Room / IndexedDB listening history: completed plays (+3), repeat plays (+5), favorited (+4), skipped within 10s (-3).
  - Transparent cold-start state: explicitly show *"Listen to at least 15 songs to unlock your personal mix"* when listening data is insufficient. Never generate fake personalized recommendations.
- **6.4 Acoustic & Behavioral "Similar Tracks" (Last.fm)**:
  - Integrate Last.fm `track.getSimilar` and `artist.getSimilar` API methods using free developer key with mandatory attribution links.
- **6.5 Streamability Prioritization Filter**:
  - Filter all recommendation candidate lists against active streaming providers. Never recommend an unplayable track.
- **6.6 Verification**:
  - Benchmark Discover screen loading times (< 1,500ms).
  - Verify cold-start transparency vs. active listening recommendations.

**Acceptance Criteria**:
- Discover tab renders dynamic, live trending audio from multiple providers.
- "Made for You" is powered by actual listening history with clear cold-start messaging.
- 100% of recommended tracks shown on interactive shelves have playable audio streams.

---

### PHASE 7 — NEW MODULAR THEME ARCHITECTURE

**Goal**: Safely excise obsolete theme experiments, lock the Crimson baseline, and build an extensible modular theme architecture supporting **Crimson**, **Frutiger Aero**, and **Editorial Modern**.

#### Subtasks:
- **7.1 Obsolete Theme Forensic Audit**:
  - Inventory every occurrence of `ArcluneThemeVariant` in Android code.
  - Map all 30+ UI components containing `if (isSketch)` branches.
  - Catalog dead assets (`SketchPrimitives.kt`, `SketchAssets.kt`, `SketchAssetGeometry.kt`).
- **7.2 Crimson Baseline Preservation Lock**:
  - Extract pure, frozen Crimson tokens, colors, surfaces, typography, and visualizer ramps.
  - Create golden UI screenshot snapshots to prevent any visual drift.
- **7.3 Modular Theme Contract Design**:
  - Define clean abstract theme contract:
    - `ArcluneThemeDefinition`
    - `ArcluneColorTokens`
    - `ArcluneSurfaceTokens`
    - `ArcluneTypographyTokens`
    - `ArcluneEffectTokens`
    - `ArcluneMotionTokens`
    - `ArcluneVisualizerTokens`
  - Design `ThemeRegistry` supporting dynamic theme registration without modifying UI screens.
- **7.4 Safe Removal of Obsolete Code**:
  - Prune `SketchPrimitives.kt` (22KB) and associated sketch assets.
  - Refactor UI components to remove conditional `if (isSketch)` branches, replacing them with semantic token reads from `ArcluneTheme`.
- **7.5 Crimson Migration to New Engine**:
  - Re-register Classic Crimson as the default Theme 1 in the new architecture.
  - Verify zero visual regression against golden snapshots.
- **7.6 Frutiger Aero Theme Implementation**:
  - Implement Theme 2: Sky/Aqua palette, translucent glass surfaces, gloss highlight overlays, atmospheric reflections, and friendly humanist typography.
  - Support both Light and Dark Aero variants.
- **7.7 Editorial Modern Theme Implementation**:
  - Implement Theme 3: High-contrast monochrome foundation with sculptural vermilion accents, Swiss typographic hierarchy, flat surfaces, crisp hairline borders, and zero faux-glass.
- **7.8 Theme Selector UI & Live Preview**:
  - Build Theme Selector in Settings displaying live preview cards (palette swatches, typography specimen, mini visualizer) before applying.
  - Persist selection in `DataStore` (Android) and `IndexedDB` (Web).
- **7.9 Cross-Platform CSS Variable Parity**:
  - Map theme tokens to CSS custom variables in `web/src/theme/` to ensure Web and Android share identical visual themes.
- **7.10 Verification**:
  - Verify hot-swapping themes during active playback without audio interruption.
  - Inspect visual presentation on physical Samsung Galaxy M21 and desktop/mobile browsers.

**Acceptance Criteria**:
- All dead sketch assets and `if (isSketch)` branches completely excised from codebase.
- Classic Crimson appearance is 100% byte-for-byte and pixel-for-pixel preserved.
- Users can preview and select Crimson, Frutiger Aero, and Editorial Modern.
- Theme switching is instantaneous, hot-swappable, and persists across restarts.
- New themes can be added by creating a single definition file without altering existing UI components.

---

### PHASE 8 — ANIMATION, MOTION & INTERACTION POLISH

**Goal**: Refine application micro-interactions, gestures, and animations across player expansion, queue management, and lyrics, optimized for low-end hardware.

#### Subtasks:
- **8.1 Player Sheet Expansion & Collapse Physics**:
  - Tune spring physics, velocity thresholds, and touch tracking for the MiniPlayer to Full Player transition.
  - Ensure zero frame drops on Samsung Galaxy M21 (Exynos 9611).
- **8.2 Shared Element & Artwork Transitions**:
  - Smooth crossfade transitions between mini-player thumbnail and fullscreen hero album art.
  - Implement subtle parallax scale during scrubber seeking.
- **8.3 Queue Drag-and-Drop Interaction**:
  - Implement intuitive touch-drag handles for queue reordering on Android (`LazyColumn` with reorderable modifier).
  - Implement full drag-and-drop queue reordering on Web (`RightPanel` and fullscreen modal).
- **8.4 Synchronized Lyrics Motion & Focus Glow**:
  - Refine spring-based auto-scrolling to keep active line centered with a smooth, readable motion.
  - Implement gentle glowing text emphasis on active syllable/line.
- **8.5 Reduced-Motion Policy & Hardware Profiling**:
  - Enforce `ReducedMotionPolicy.isReducedAnimationScale()` on Android: snap transitions instantly when system animation scale is 0.
  - Enforce `prefers-reduced-motion: reduce` on Web CSS.
  - Profile CPU and memory consumption during 30-minute continuous playback stress test.

**Acceptance Criteria**:
- Smooth 60fps animations on mid-range hardware (M21); zero memory leaks.
- Queue items can be reordered via drag-and-drop on both Android and Web.
- Reduced-motion system preferences disable all bouncy springs and auto-scroll animations instantly.

---

### PHASE 9 — FULL APPLICATION QUALITY ASSURANCE & RELEASE READINESS

**Goal**: Conduct exhaustive cross-platform regression testing, stress benchmarks, and release packaging.

#### Subtasks:
- **9.1 Full Regression Suite Execution**:
  - Execute 100% of Android unit tests (`./gradlew testDebugUnitTest`).
  - Execute 100% of Web unit tests (`npm test` in `web/`).
  - Execute 100% of Backend adapter unit tests (`npm test` in `backend/`).
- **9.2 Physical Device Stress Benchmark**:
  - 60-minute playback test on physical Samsung Galaxy M21 over Wi-Fi and LTE.
  - Network transition test: Wi-Fi to cellular handover, airplane mode toggling, headset disconnect (audio must pause immediately).
  - Memory leak verification via Android Studio Profiler / heap dumps.
- **9.3 Provider Reliability Matrix Sign-Off**:
  - Validate search, streaming, and metadata across all providers (JioSaavn, Jamendo, Audius, Archive.org, iTunes, LRCLIB).
- **9.4 Production Build & Artifact Generation**:
  - Verify release build configuration (`isMinifyEnabled`, ProGuard rules, R8 optimization).
  - Build signed release APK (`./gradlew assembleRelease`).
  - Build optimized Web production bundle (`npm run build` in `web/`).
- **9.5 V3 Master Release Report**:
  - Produce comprehensive V3 completion report with evidence index and release checklist.

**Acceptance Criteria**:
- Zero P0 or P1 defects across all test categories.
- Signed Android release APK and optimized Web production distribution verified.
- Full verification signed off by user before tagging release.

---

## 4. Phase Dependencies & Execution Matrix

| Phase | Description | Prerequisites / Dependencies | Risk Level | Can Run In Parallel? |
|:---:|:---|:---|:---:|:---:|
| **Phase 0** | Project Baseline & Audit | None | Low | No (Must complete first) |
| **Phase 1** | JioSaavn Latency & Playback | Phase 0 sign-off | Medium | No (Ecosystem foundational) |
| **Phase 2** | Jamendo Credential & Restore | Phase 0 sign-off | Medium | Can run after Phase 1 |
| **Phase 3** | NetEase & KuGou Stability | Phase 0 sign-off | Low-Med | Can run after Phase 2 |
| **Phase 4** | New Providers (Audius, Archive) | Phases 1–3 stability | Medium | Yes (per-provider subtasks) |
| **Phase 5** | Lyrics Ecosystem Enhancement | Phase 0 sign-off | Medium | Parallel with Phase 4 |
| **Phase 6** | Discovery & Recommendations | Phases 1–4 active | High | Requires stable streaming |
| **Phase 7** | Modular Theme Architecture | Phase 0 sign-off | High | Parallel with Phase 5/6 |
| **Phase 8** | Animation & Interaction Polish | Phase 7 token baseline | Medium | Runs after Phase 7 engine |
| **Phase 9** | Full QA & Release Readiness | All prior phases complete | High | Final phase |

---

## 5. Definition of Done (DoD)

A phase or subtask is considered **COMPLETE** if and only if:
1. An approved Audit and Implementation Plan was logged and reviewed.
2. The implementation was strictly confined to the approved scope.
3. Focused and project-wide automated test suites passed with 100% success.
4. Physical device verification (ADB) or live browser playtesting confirmed zero regression in playback, UI responsiveness, or offline handling.
5. A comprehensive Report was produced and logged in documentation.
6. The Phase Tracker (`V3_PHASE_TRACKER.md`) was updated.
