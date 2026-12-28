# ARCLUNE — Search Ranking, Playability Filtering, Discover Playlists, Your Activity & Settings Audit

> **Repository:** `/home/saad/Arclune`
> **Branch:** `new-arclune-redesigned`
> **Date:** 2026-12-27
> **Phase:** Phase 0 Audit (Pre-Implementation)
> **ADB devices connected:** None (`adb devices` returned empty list)

---

## 1. Search Provider Ranking — Root Cause of Apple Music Dominating

### Observed Defects in Current Source

1. **Continuous-float score comparison makes provider priority effectively dead code (`SearchRanker.kt` lines 61–70).**
   - `SearchRanker.rank(...)` sorts by exact adjusted float score (`score - PREVIEW_RANKING_ADJUSTMENT`), and only invokes `thenByDescending { rankingPlaybackTier(...) }` and `thenBy { providerPrioritySelector(...) }` on **exact floating-point ties**.
   - Because `SearchRelevanceScorer` adds continuous values (`CLEAN_STUDIO_TITLE_BONUS = 15.0`, `EXTRA_TOKEN_PENALTY = 25.0`, `LENGTH_PENALTY_FACTOR = 1.5`, `FUZZY_TITLE_BOOST * sim`), comparably relevant tracks from YTM, JioSaavn, and Apple Music almost never tie to the exact decimal.
2. **Preview adjustment (`25.0`) is far too small (`SearchRanker.kt` line 170).**
   - Apple Music (`itunes`) consistently returns clean studio titles (`"Title"`) and therefore collects `CLEAN_STUDIO_TITLE_BONUS (+15.0)` with zero extra-token or length penalties.
   - YouTube Music tracks frequently carry suffixes or parenthetical metadata (e.g., `(Official Video)`, `(From "Movie")`, featured credits), losing 15–150+ points.
   - Subtracting only `25.0` from Apple Music preview-only items allows a clean 30s preview (e.g. `1165 - 25 = 1140`) to outrank a matching YTM full-track result (`1110` or `980`) and dominate `Top Result` (`DiscoverScreen.kt` selects `uiState.visibleItems.firstOrNull()`).
3. **Inconsistent provider priority tables across call sites.**
   - `DiscoverViewModel.kt` (line 2145): `ytm=1, jiosaavn=2, audius/indie=3, itunes=4, netease=5, kugou=6`.
   - `SearchDiscoveryUseCase.kt` (line 74): `ytm=1, jiosaavn=2, audius/indie=3, itunes=4, internet_archive=5, netease=6, kugou=7`.
   - `CatalogRepositoryImpl.kt` (line 1531 `discoveryTrackPriority`): **omits `ytm` entirely** (`jiosaavn=1, else=2, itunes=3, netease=4, kugou=5`), placing YTM *behind* JioSaavn.
4. **Duplicated playback-tier logic diverges from `SearchDeduplicator.audioCapabilityLevel`.**
   - `SearchRanker.rankingPlaybackTier` (lines 137–146) fails to account for `netease` VIP restriction (`fee != "0"`) and `audius` disallowed flag (`isStreamable == "false"`), whereas `SearchDeduplicator.audioCapabilityLevel` (lines 531–553) already handles both.
5. **Deduplication metadata preference (`metadataPriority`) puts `itunes=1, ytm=5`.**
   - That is acceptable for metadata enrichment *when two items successfully merge* (audio identity stays `ytm` or `jiosaavn`). However, whenever duration differs by >12s or artist credits diverge, YTM and Apple Music do not merge, exposing the unmerged preview-only Apple Music item to the weak `25.0` penalty.

### Root Cause Summary
Apple Music preview-only items beat YTM and JioSaavn because **exact float-score ordering defeats both playback-tier and provider-priority tie-breakers**, combined with a **25-point preview adjustment** smaller than routine title-formatting penalties and **missing `ytm` priority** in `CatalogRepositoryImpl`.

---

## 2. Playability Filtering — How Unplayable Tracks Reach the UI

### Observed Leak Paths

1. **No unplayable-item filter in the search/discovery pipeline.**
   - `SearchRanker.rank(...)`, `DiscoverViewModel.search(...)`, `DiscoverViewModel.loadMoreTracks(...)`, `GetDiscoverFeedUseCase.loadTrendingSection(...)`, `SearchDiscoveryUseCase`, and `CatalogRepositoryImpl` never exclude `audioCapabilityLevel == 0` / confirmed-unplayable results.
2. **Provider mapping leaks dead items with misleading or absent capabilities:**
   - **`JioSaavnNativeProvider.kt` (line 437):** unconditionally emits `capabilities = ["SEARCH", "METADATA", "STREAM", "LYRICS"]` even if DES decryption yields `streamUri == null`.
   - **`AudiusMusicProvider.kt` (line 642):** `mapToProviderTrack` unconditionally sets `streamUri` and `capabilities = [..., "STREAM"]` without checking `is_streamable == false` (unlike `mapJsonToCatalogTrack` right below it).
   - **`OpenverseMusicProvider.kt` (line 154):** omits `capabilities` completely, even when `result.url` is null/invalid.
   - **`ItunesDiscoveryDataSource.kt` (line 129):** emits items even when `dto.previewUrl` is null or blank (strictly unplayable because iTunes is preview-only).
   - **`NetEaseMusicProvider.kt` (lines 247, 538):** emits VIP tracks (`fee != 0`) with `capabilities = ["SEARCH", "METADATA"]` and no `streamUri`/`previewUrl`.
   - **`KuGouMusicProvider.kt` (lines 242, 482):** emits unplayable tracks (`isPlayable = false`) with `capabilities = ["SEARCH", "METADATA"]` and no stream URL.
   - **`CcMixterMusicProvider.kt` (line 125) / `HtmlMusicProvider.kt` (line 111):** emit metadata-only items with `capabilities = ["SEARCH", "METADATA"]` when no playable file/stream URL exists.
3. **`DiscoverViewModel.enrichItems` leaves confirmed-unplayable items in `uiState.items`.**
   - When `getPlaybackCapabilityUseCase(item)` returns `PlaybackCapability.NotPlayable`, lines 1732–1735 remove the key from `fullPlaybackIds`/`previewPlaybackIds` but leave the dead row visible with an `"ONLINE"` badge and inert click action.
4. **Transient errors vs confirmed unavailability are conflated.**
   - `ProviderPlaybackSource.resolveCapability` returns `PlaybackCapability.NotPlayable` for both explicit `StreamResolutionResult.Unavailable` and transient `Result.Error` / `RetryableError`. A safe filter must **never** permanently hide items on transient errors or merely because a lazy provider (`ytm`, `internet_archive`, `musopen`) has not resolved yet, and must avoid N+1 network validation during search rendering.

---

## 3. Discover Playlist Section Correction

### Observed Defects

1. **`GetDiscoverFeedUseCase.kt` (lines 87–90)** mixes ordinary user-created playlists with real curated developer-gift playlists into a single `curatedCollections` list:
   ```kotlin
   musicRepository.getPlaylists().first()
       .filter { it.isCurated || it.songCount > 0 }
       .take(6)
   ```
2. **`SearchDiscoveryComponents.kt` (lines 1084–1087)** renders that mixed list under the misleading heading **`"Curated Collections"`** (`subtitle = "Playlists from ARCLUNE & your library"`).
3. **Impact:** Ordinary personal playlists created by the user appear under a curated collections label, misrepresenting library content as editorial curation.
4. **Genuine curated data exists separately** in `CuratedPlaylistDataSource` (`-101L` `"Dil Se, For You"`, `-102L` `"Somewhere Between"`, `isCurated = true`), synced with `curated_playlists.json`.

### Planned Fix
- Split `GetDiscoverFeedUseCase` output cleanly into:
  - `userPlaylists` (`!it.isCurated && it.songCount > 0`)
  - `curatedCollections` (`it.isCurated` — strictly backed by `CuratedPlaylistDataSource`)
- Rename the ordinary Discover playlist section to **`"Playlists"`** (no `CURATED` micro-tag on personal playlists), preserving cover collages (`PlaylistCoverArt`), `146 × 142 dp` card design, and canonical `Screen.PlaylistDetail.routeFor(id)` navigation.
- Render genuine `isCurated == true` collections separately only when real curated data is present.

---

## 4. Your Activity & Broken Most Played Playlist

### Root Cause of Broken Most Played Playlist

1. **Primary bug — `PlaySongUseCase.kt` (lines 84–87) unconditionally wipes `playlistId` to `null`:**
   ```kotlin
   if (playlistId != null) {
       playbackController.setPlaylistAttribution(playlistId)
   }
   playbackController.playQueue(queue, startIndex)
   ```
   In `PlaybackControllerImpl.kt` (lines 1074–1076), the 2-argument `playQueue(songs, startIndex)` delegates to `playQueue(songs, startIndex, null)`, which overwrites `currentPlaylistId = null` and `activeSessionPlaylistId = null` on **every single playlist playback**.
   Consequently, `playback_sessions.playlistId` is **never persisted** as non-null when playback starts from a playlist.
2. **Secondary bug — inner `JOIN playlists` silently drops curated playlists (`PlaybackSessionDao.kt` lines 97–115):**
   Curated playlists (`-101L`, `-102L`) live in `CuratedPlaylistDataSource`, not in the Room `playlists` table. Even after `playlistId` is persisted correctly, `JOIN playlists p ON ps.playlistId = p.id` excludes curated playlist plays.
3. **Tertiary bug — track transitions overwrite `activeSessionSong` without flushing (`PlaybackControllerImpl.kt` lines 246–251):**
   Advancing to the next track overwrites `activeSessionSong` before flushing accumulated `activeSessionListenedMs` and `isQualifyingPlay` for the previous track, risking dropped plays/seconds near the 30-second qualifying threshold.
4. **Schema check:** `PlaybackSessionEntity` (already in Room v13) **already contains** `playlistId: Long?` with an index (`index_playback_sessions_playlistId`). **No Room schema migration is required.**

### Other Activity Screen / Data Quality Defects

- `ActivityStatsRepositoryImpl.kt` constructs `TopSongItem.song` with `uri = Uri.EMPTY, source = SongSource.DEVICE`, stripping `providerId`, `providerTrackId`, and real playable URIs for downloaded/saved/curated tracks.
- `ActivityPeriod` lacks `Today` and `All time` (currently only `THIS_WEEK`, `THIS_MONTH`, `THIS_YEAR`).
- `ActivityScreen` lacks:
  - Atmospheric artwork-palette backdrop and `TopEdgeFadeScrim`
  - Pull-to-refresh (`ArclunePullToRefreshBox`) wired to real re-querying
  - Overview summary metrics from real DB data (`totalTracksPlayed`, `uniqueArtists`, `uniqueAlbums`)
  - Lightweight daily listening bar summary from real `playback_sessions` rows
  - Featured **Most Played Playlist** card with cover collage (`PlaylistCoverArt`), play count, listened duration, period label, and clear empty state
  - **Recently Played** artwork-led rail and **Recent Listening History** rows
  - **Top Albums** rail from real `playback_sessions` rows
  - **Top Songs / Top Artists** extended below podiums (ranks #4–#5)
  - Proper bottom-bar inset handling (avoiding double `navigationBarsPadding()` because `ArcluneNavGraph` already applies bottom scaffold padding).

---

## 5. Settings Screen Layout Audit

### Current Structure (`SettingsScreen.kt`)
- Single vertically scrolling `Column` containing 6 `CrimsonGroupCard` sections: `Appearance`, `Playback`, `Visualizer`, `Lyrics`, `Download`, `About` (plus optional `Aero` profile card).
- No second Settings sub-screen exists or is warranted (About is already its own destination via `Screen.About`).

### Responsive Layout Decision
- **Interpretation:** "Side by side" means **paired related setting cards/panels** on screens wide enough to stay comfortable and legible — **not** forcing two cramped full pages onto narrow phones.
- **Breakpoints:**
  - **Standard / narrow phones (`screenWidthDp < 600` in portrait):** Keep clean vertical stacking so text, toggles, visualizer modes, and sensitivity slider stay legible with generous `48 dp` minimum touch targets and zero cramped columns. Add visual polish: atmospheric subtle backdrop tint, `TopEdgeFadeScrim`, section header icons, crisp dividers, and proper bottom inset clearance.
  - **Wide phones / tablets / landscape (`screenWidthDp >= 600` or `isLandscape && screenWidthDp >= 560`):** Organize related sections in balanced side-by-side cards:
    - Row 1: `Appearance` | `Playback`
    - Row 2: `Visualizer` (left) | `Column(Lyrics, Download)` (right)
    - Row 3: `About` (full width, or compact horizontal metadata + action link)
- Preserves all existing ViewModel state, persistence, controls, navigation routes (`Downloads`, `About`), and theme variants (`CRIMSON`, `AERO`, etc.).

---

## 6. Files to Change (Scoped Plan)

- **Search Ranking & Playability:**
  - `domain/search/SearchPlayabilityFilter.kt` (new — single shared playability classifier)
  - `domain/search/SearchRanker.kt` (bucketed score comparator, `PREVIEW_SCORE_PENALTY`, reuse `SearchDeduplicator.audioCapabilityLevel`, canonical `defaultTrackProviderPriority`)
  - `domain/usecase/SearchDiscoveryUseCase.kt`
  - `data/repository/CatalogRepositoryImpl.kt`
  - `data/discovery/jiosaavn/JioSaavnNativeProvider.kt`
  - `data/discovery/audius/AudiusMusicProvider.kt`
  - `data/discovery/openverse/OpenverseMusicProvider.kt`
  - `data/discovery/itunes/ItunesDiscoveryDataSource.kt`
  - `ui/discover/DiscoverViewModel.kt`
  - `ui/discover/DiscoverScreen.kt`
- **Discover Playlists Correction:**
  - `domain/usecase/GetDiscoverFeedUseCase.kt`
  - `ui/discover/DiscoverViewModel.kt`
  - `ui/discover/SearchDiscoveryComponents.kt`
  - `ui/discover/DiscoverScreen.kt`
- **Your Activity Redesign & Most Played Playlist Fix:**
  - `domain/usecase/PlaySongUseCase.kt`
  - `playback/PlaybackControllerImpl.kt`
  - `data/db/PlaybackSessionDao.kt`
  - `domain/model/ActivityModels.kt`
  - `core/util/ActivityPeriodUtils.kt`
  - `data/repository/ActivityStatsRepositoryImpl.kt`
  - `ui/activity/ActivityViewModel.kt`
  - `ui/activity/ActivityScreen.kt`
  - `ui/activity/CrimsonPodium.kt`
- **Settings Responsive Layout:**
  - `ui/settings/SettingsScreen.kt`
- **Tests:** Regression unit and Robolectric Compose UI tests covering all 5 areas.
