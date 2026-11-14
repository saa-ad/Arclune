# ARCLUNE ANDROID — PHASE 10B
# DELIVERABLE 00: IMPLEMENTATION BASELINE & AUDIT INTEGRATION

**Package:** `com.arclune.redesigned`  
**Branch:** `new-arclune-redesigned`  
**Platform:** Android (API 26–35)  
**Execution Environment:** Waydroid Container (`192.168.240.112:5555`, x86_64, Android 13) & Physical Reference (Galaxy M21, SM-M215F, Android 15)  
**Phase:** 10B — Implementation & Consolidated Verification  
**Date:** November 2026

---

## 1. REPOSITORY & WORKING TREE STATE

- **Active Branch:** `new-arclune-redesigned`
- **Working Tree:** Contains uncommitted modifications from release candidate 1.0.0 (including visualizer, branding, and playback tweaks). In strict compliance with Phase 10B boundaries, all uncommitted user files are preserved and will not be overwritten, reset, or destroyed.
- **Signing & Keystore:** Preserved in `releases/` and `app/build.gradle.kts`. No signing credentials or keystores are altered.
- **Audit Deliverables:** All 12 deliverables from Phase 10A (`docs/phase-10a/00` through `11`) are verified present and serve as the technical foundation for this phase.

---

## 2. APPROVED ARCHITECTURAL DECISIONS

1. **Audio Start Transition (Work Package 1):**
   - Immediate playback at full volume (`1.0f`) upon audio engine ready.
   - Removal of the 2,000 ms linear mute fade-in (`fadeInJob`) in `ArclunePlaybackService.kt`.
   - 50 ms anti-pop micro-ramp applied to eliminate speaker clicks without delaying playback.
2. **Lyrics Synchronization Model (Work Package 2):**
   - Strict synchronization hierarchy: Word-level (syllable) -> Line-level -> Plain text.
   - Syllable-level progressive gradient fill animation in Jetpack Compose UI (Apple Music style).
   - Fixed line end-boundary gap bug in `LyricsComponent.kt` (`findActiveLineIndex`).
   - Plain lyrics mapped into readable, structured rows (no raw text dumping).
   - Upstream AMLL API query parameter fixed (`q=` instead of `musicName`).
   - KuGou cleartext network security configuration added for `mobilecdn.kugou.com`.
   - NetEase abroad encrypted hex payload fallback handling.
3. **Unified Search System (Work Package 4):**
   - Sectioned layout: "On This Device" (local Room/MediaStore tracks) prioritized at top, followed by "Online Catalog" (remote multi-provider tracks).
   - 300 ms debounced query flow with `flatMapLatest` and active coroutine cancellation.
   - Provider badges, duration chips, and shimmer loading skeletons.
4. **Discover Feed Performance & Caching (Work Package 5):**
   - Progressive `channelFlow` streaming (results emit as each provider returns, eliminating the 15-second `awaitAll()` / `Semaphore(4)` global barrier).
   - 3.5s isolated per-provider timeout.
   - Stale-while-revalidate caching with a 2-hour TTL and manual swipe-to-refresh.

---

## 3. IMPLEMENTATION PLAN & WORK PACKAGES

- **WP1: Playback Engine Responsiveness**: Target-first queue resolution, background coroutine queue stream population, removal of 2s volume fade-in, and pre-warmed MediaController.
- **WP2: Lyrics Engine Overhaul**: AMLL `q` parameter fix, KuGou cleartext config, NetEase fallback, TTML word-level syllable parser, normalized `LyricTrack`/`WordLyric` models, gap-aware active line calculation, and syllable progressive fill in Compose UI.
- **WP3: Provider Ecosystem**: Normalized provider interfaces, error isolation, and graceful fallback.
- **WP4: Unified Search**: Integrating `SearchDiscoveryUseCase` into `SearchViewModel.kt`, sectioned Compose UI ("On This Device" / "Online Catalog"), debouncing, and provider pills.
- **WP5: Discover Progressive Flow**: Refactoring `CompositeDiscoveryDataSource.kt` to `channelFlow`, 3.5s provider timeouts, and 2-hour caching.
- **WP6: Library Navigation Hierarchy**: Promoting Playlists to top card shelf alongside Favorites, moving Downloads into `LibraryTab.DOWNLOADS` content tab, with zero database migrations.
- **WP7: Consolidated Testing & Verification**: Unit tests, Compose UI tests, Waydroid runtime latency benchmarks (<500ms tap-to-audio), and physical device playtesting checklist.
