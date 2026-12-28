# ARCLUNE V3 — MASTER PHASE & TASK TRACKER

> **Authoritative Phase Execution Dashboard**  
> **Repository Baseline**: Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Target Version**: V3.0.0 Execution Tracking  
> **Author**: Antigravity Assistant  
> **Date**: November 2026  
> **Status**: ACTIVE TRACKING DASHBOARD (Zero Implementation Code)

---

## 1. Governance & Lifecycle Rules

Every phase and subtask follows the mandatory 5-step engineering lifecycle:
`AUDIT` → `FINDINGS & PLAN` → `IMPLEMENTATION` → `VERIFICATION` → `REPORT`

*Allowed Status Values*:
- `NOT STARTED`: Task has not been initiated.
- `AUDIT IN PROGRESS`: Investigation is actively underway (zero code edits allowed).
- `AUDIT COMPLETED`: Forensic investigation document is complete.
- `PLAN APPROVED`: Findings and implementation plan have been reviewed and approved by the user.
- `IN PROGRESS`: Authorized code implementation is underway.
- `VERIFIED`: Automated tests, live playback, UI inspection, and evidence are verified.
- `COMPLETED`: Dedicated completion report has been delivered and signed off.
- `BLOCKED`: Work cannot proceed due to external or architectural prerequisites.

---

## 2. Master Phase Dashboard

| Phase ID | Phase Name | Primary Owner | Status | Target Deliverables | Blockers |
|:---:|:---|:---:|:---:|:---|:---:|
| **PHASE 0** | Project Baseline & Forensic Audit | Lead / Assistant | `AUDIT COMPLETED` | Baseline inventory, tri-platform mapping, debt register | None |
| **PHASE 1** | JioSaavn Latency & Playback Repair | Audio & Network | `AUDIT COMPLETED` | Upstream latency fix, Render keep-alive, stream re-resolution | Phase 1B approval |
| **PHASE 2** | Jamendo Credential & Playback Restore | Security & Network | `NOT STARTED` | Suspended key fix (Code 11), Android fallback, download audit | Phase 0 sign-off |
| **PHASE 3** | Existing Provider Stability (NetEase/KuGou)| Security & Audio | `NOT STARTED` | Overseas DRM handling, cleartext HTTP isolation | Phase 0 sign-off |
| **PHASE 4** | New Provider Research & Integration | Provider Ecosystem | `NOT STARTED` | Audius integration, Archive.org stabilization, CC cleanup | Phases 1–3 stability |
| **PHASE 5** | Lyrics Ecosystem Enhancement | Lyrics Subsystem | `NOT STARTED` | LRCLIB standard, provider native sync, manual search UI | Phase 0 sign-off |
| **PHASE 6** | Music Discovery & True Recommendations | Discovery Engine | `NOT STARTED` | Trending endpoints, ListenBrainz/MusicBrainz, Made for You | Phases 1–4 active |
| **PHASE 7** | New Modular Theme Architecture | UI & Design System | `NOT STARTED` | Prune dead sketch code, Crimson lock, Aero & Editorial | Phase 0 sign-off |
| **PHASE 8** | Animation & Interaction Polish | Motion & UX | `NOT STARTED` | Player expansion spring physics, queue drag-and-drop | Phase 7 theme engine |
| **PHASE 9** | Full QA & Release Readiness | Release & QA | `NOT STARTED` | Regression testing, real-device stress benchmark, signed APK | All prior phases |

---

## 3. Detailed Subtask Breakdown & Execution Status

### PHASE 0 — PROJECT BASELINE & FORENSIC AUDIT

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **0.1** | Repository & Dependency Audit | `COMPLETED` | `COMPLETED` | N/A (Audit only) | `VERIFIED` | Android API 35 / Vite 5 / Node 22 mapped |
| **0.2** | Baseline Test Execution Verification | `COMPLETED` | `COMPLETED` | N/A (Audit only) | `VERIFIED` | 154 Android tests, 32 Web tests, 19 Backend tests green |
| **0.3** | Legacy Remnants & Debt Register | `COMPLETED` | `COMPLETED` | N/A (Audit only) | `VERIFIED` | Dead Sketch code (22KB) and variant enums cataloged |
| **0.4** | Planning Artifacts & Baseline Audit | `COMPLETED` | `COMPLETED` | N/A (Audit only) | `VERIFIED` | `docs/v3/audits/PHASE_0_BASELINE_AUDIT.md` delivered |

---

### PHASE 1 — JIOSAAVN INVESTIGATION & PLAYBACK REPAIR

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **1.1** | Upstream Latency & Timeout Audit | `COMPLETED` | `COMPLETED` | N/A (Audit only) | `VERIFIED` | Profiled 10.8s upstream latency spikes, Render cold boot (30.1s), 10s ceiling mismatch documented in Phase 1A report |
| **1.2** | Resilient Client Timeout & Keep-Alive | `COMPLETED` | `COMPLETED` | `IN PROGRESS` | `VERIFIED` | Slice 1.1 Complete: Web JioSaavn timeouts rebalanced (18s search, 15s track), backend retry budget bounded to 14.5s (2 attempts x 7s) |
| **1.3** | Language Preference & Query Filter | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Prevent international queries returning regional covers |
| **1.4** | Dynamic Stream Re-Resolution & Bitrate | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Handle expired CDN tokens on playlist queue replay |
| **1.5** | Verification & Playback Benchmark | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Real-device LTE & Wi-Fi streaming tests |

---

### PHASE 2 — JAMENDO CREDENTIAL & PLAYBACK RESTORATION

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **2.1** | Credential & Application Status Audit | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Resolve suspended Web ID `56d30c95` (Code 11) |
| **2.2** | Safe Credential & Build Fallback | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Eliminate dummy fallback `"YOUR_JAMENDO_CLIENT_ID"` |
| **2.3** | Upstream Error Classification | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Surface friendly error cards instead of silent fails |
| **2.4** | Stream & Download Capability Validation | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Validate `storage.jamendo.com` direct MP3 streams |
| **2.5** | Verification & Playback Testing | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Cross-platform playback and download testing |

---

### PHASE 3 — EXISTING PROVIDER STABILITY (NETEASE & KUGOU)

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **3.1** | Overseas IP DRM & Geofence Audit | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Document NetEase empty stream payloads abroad |
| **3.2** | KuGou Cleartext HTTP Security Isolation| `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Verify strict domain scoping in Android XML |
| **3.3** | Playability Tagging & Fallback Matching | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Tag unplayable songs; fallback to playable providers |
| **3.4** | Stability & Playback Verification | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Confirm unplayable tracks do not stall player queue |

---

### PHASE 4 — NEW PROVIDER RESEARCH & STAGED INTEGRATION

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **4.1** | Audius Full Production Integration | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Full search, trending, and 320kbps MP3 streaming |
| **4.2** | Internet Archive Audio Stabilization | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Metadata extraction and Live Music Archive streams |
| **4.3** | Creative Commons Provider Consolidation | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | ccMixter, Musopen, Openverse licensing attribution |
| **4.4** | Rejected Provider Documentation | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Formally document SoundCloud & Deezer constraints |

---

### PHASE 5 — LYRICS ECOSYSTEM ENHANCEMENT

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **5.1** | LRCLIB Integration & Parity | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Primary open source; handle 429 Retry-After |
| **5.2** | Provider Native Lyrics Consolidation | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | JioSaavn, NetEase, KuGou KRC, AMLL TTML sync |
| **5.3** | Musixmatch Policy & Integration Decision| `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Enforce prohibition on 30% truncated lyrics |
| **5.4** | Manual Lyrics Search & Selection UI | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Allow user to override mismatched lyrics |
| **5.5** | Misattribution Guard & Offset Storage | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Duration mismatch validation; save +/- offset |
| **5.6** | Lyrics Verification & Playback Sync | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Verify word-sync and auto-scroll across 20 tracks |

---

### PHASE 6 — MUSIC DISCOVERY & TRUE RECOMMENDATIONS

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **6.1** | Dynamic Provider Discovery Shelves | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Audius trending, Apple Music charts, JioSaavn hits |
| **6.2** | ListenBrainz & MusicBrainz Integration | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Fresh releases, artist relations, 1 req/s rate limit |
| **6.3** | Authentic "Made for You" Recommendation| `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Local history scorer; transparent cold-start state |
| **6.4** | Acoustic / Behavioral "Similar Tracks" | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Last.fm `track.getSimilar` with attribution links |
| **6.5** | Streamability Prioritization Filter | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Filter out unstreamable candidate tracks from shelves |
| **6.6** | Discovery Benchmark & Verification | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Test loading times and streamability on Discover tab |

---

### PHASE 7 — NEW MODULAR THEME ARCHITECTURE

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **7.1** | Obsolete Theme System Forensic Audit | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Map `ArcluneThemeVariant` and 30+ `isSketch` checks |
| **7.2** | Crimson Baseline Preservation Lock | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Extract pure tokens; generate golden screenshots |
| **7.3** | Modular Theme Contract Design | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Design `ArcluneThemeDefinition` & `ThemeRegistry` |
| **7.4** | Safe Removal of Obsolete Sketch Code | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Prune `SketchPrimitives.kt` (22KB) and dead assets |
| **7.5** | Crimson Migration to Modular Engine | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Re-register Crimson as default; verify zero drift |
| **7.6** | Frutiger Aero Theme Implementation | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Implement Sky/Aqua palette, glass, and gloss |
| **7.7** | Editorial Modern Theme Implementation | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Implement Swiss typography and monochrome base |
| **7.8** | Theme Selector UI & Live Preview Card | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Interactive preview card in Settings; DataStore save |
| **7.9** | Cross-Platform CSS Variable Parity | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Mirror theme tokens to Web custom CSS variables |
| **7.10**| Theme Engine Verification & Profiling | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Verify hot-swapping during playback without stalls |

---

### PHASE 8 — ANIMATION & INTERACTION POLISH

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **8.1** | Player Sheet Expansion Spring Physics | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Mini-player to full player transform; 60fps budget |
| **8.2** | Shared Element & Artwork Transitions | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Smooth thumbnail-to-hero crossfade and parallax |
| **8.3** | Queue Drag-and-Drop Interaction | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Reorderable lists on Android and Web |
| **8.4** | Synchronized Lyrics Auto-Scroll & Glow | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Spring scroll centering and active line emphasis |
| **8.5** | Reduced-Motion Policy & M21 Profiling | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Zero-animation compliance and memory leak profiling |

---

### PHASE 9 — FULL APPLICATION QUALITY ASSURANCE & RELEASE READINESS

| Task ID | Subtask Description | Audit Status | Findings Status | Implementation Status | Verification Status | Notes / Evidence |
|:---:|:---|:---:|:---:|:---:|:---:|:---|
| **9.1** | Full Automated Regression Execution | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | 100% pass across Android, Web, and Backend |
| **9.2** | Physical Device Stress Benchmark | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | 60-min continuous playback on Samsung Galaxy M21 |
| **9.3** | Provider Reliability Matrix Sign-Off | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Validate search, stream, and lyrics across providers |
| **9.4** | Production Build & Release Artifacts | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Build signed Android APK and Web bundle |
| **9.5** | Master V3 Completion Report | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | `NOT STARTED` | Final documentation, evidence index, and tag |
