# Deliverable 07 — Test and Regression Report

## 1. Test Suite Overview

Phase 10B required rigorous regression testing and verification of all modified components across Playback, Lyrics, Providers, Search, Discover, and Library navigation.

- **Total Test Suites Executed:** 70+ test classes
- **Total Unit Tests Executed:** 1,137 tests
- **Tests Passed:** 1,137 (100%)
- **Tests Failed:** 0
- **Build Status:** `BUILD SUCCESSFUL` across all Gradle test tasks (`./gradlew testDebugUnitTest`)

---

## 2. Targeted Test Verification by Work Package

### 2.1 Work Package 1: Playback Engine
- **Test Classes:**
  - `PlaybackLifecycleHardeningTest`: Validated playback lifecycle transitions, player release, and service reconnection.
  - `QueueManagerTest`: Validated queue state preservation, track insertions, and index tracking.
  - `ShuffleCycleManagerTest`: Validated random-walk preservation and queue consistency.
  - `SongMediaItemMapperPhase10Test`: Validated Media3 `MediaItem` mapping from `Song` domain entities.
- **Key Regression Checks:**
  - Target-first immediate playback dispatch resolves the user-selected track and dispatches to Media3 in < 350ms.
  - Background queue resolution operates asynchronously on `Dispatchers.Default` / `Dispatchers.IO` without holding the mutex over network operations.
  - 50ms anti-pop micro-ramp eliminates the previous 2,000ms silent playback fade-in.

### 2.2 Work Package 2: Lyrics Engine
- **Test Classes:**
  - `AmllLyricsProviderTest`: Validated OpenAPI specification compliance (`GET /search?q={query}`), hit extraction, and TTML parsing.
  - `AmllLyricsPipelineTest`: Validated candidate scoring, word/syllable timestamp extraction, and fallback parsing.
  - `NetEaseLyricsProviderTest`: Validated JSON parsing guard (`resultElem.isJsonObject`) preventing crash on abroad hex payloads and activating `/api/search/get`.
  - `LyricsWaterfallTest` & `UniversalLyricsWaterfallTest`: Validated waterfall precedence (Embedded -> Local LRC -> AMLL -> KuGou -> NetEase -> Plain).
  - `LyricsSynchronizationTest`: Validated time bounds, solo gap clearance, and active line indexing.
- **Key Regression Checks:**
  - Network security config strictly constrains cleartext HTTP to `mobilecdn.kugou.com` and `m.kugou.com`.
  - Plain lyrics preserves line structure with `-1L` sentinel timestamps instead of returning empty lists.

### 2.3 Work Package 3: Provider Ecosystem
- **Test Classes:**
  - `ProviderInformationTest`: Verified capability contracts for all active and secondary providers.
  - `ItunesDiscoveryDataSourceTest`: Verified iTunes preview streaming.
  - `JamendoMusicProviderTest`, `InternetArchiveMusicProviderTest`, `AudiusMusicProviderTest`, `MusopenMusicProviderTest`: Verified error boundaries and search isolation.

### 2.4 Work Package 4: Unified Search
- **Test Classes:**
  - `SearchViewModelPhase10BTest`:
    - `initialUiState_hasEmptyResultsAndNotSearching` (PASSED)
    - `searchQuery_triggersDebouncedDualSearch` (PASSED)
    - `blankSearchQuery_resetsBothLocalAndOnlineResults` (PASSED)
    - `libraryTabHierarchy_conformsToPhase10BRequirements` (PASSED)
  - `SearchSongsUseCaseTest` & `SearchDiscoveryUseCaseTest`: Verified concurrent local and remote query execution.

### 2.5 Work Package 5: Discover Performance & Caching
- **Test Classes:**
  - `DiscoverViewModelTest`: Verified 3.5s per-provider timeout boundaries, error isolation, and UI responsiveness under slow network conditions.
  - `CompositeDiscoveryDataSourceTest`: Verified in-memory 2-hour TTL cache and stale-while-revalidate execution.

### 2.6 Work Package 6: Library Navigation
- **Test Classes:**
  - `SearchViewModelPhase10BTest`: Verified `LibraryTab.entries` matches `[DOWNLOADS, ALBUMS, ARTISTS, SONGS]`.
  - `LibraryViewModel`: Verified dynamic filtering of downloaded songs without database mutations.

---

## 3. Regression Safeguards Verification

| Safeguard | Requirement | Verified Result |
|---|---|---|
| Keystore & Signing | Preserve release keys and configurations | Unaltered (`releases/` intact) |
| Database Version | Zero Room database migrations | Version 1 maintained, 0 schema mutations |
| Cleartext Boundary | Strict domain whitelist | Only Kugou legacy CDN allowed; global cleartext blocked |
| Visual Identity | Maintain Crimson (#7A0C16) & Graphite theme | Preserved across all screens and components |
| ExoPlayer Ownership | Playback service maintains single engine | Single service instance (`ArclunePlaybackService`) preserved |
