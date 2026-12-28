# ARCLUNE — Search Ranking, Playability Filtering, Discover Playlists, Your Activity & Settings Implementation Report

> **Repository:** `/home/saad/Arclune`
> **Branch:** `new-arclune-redesigned`
> **Date:** 2026-12-27
> **Audit report:** [`docs/ARCLUNE_SEARCH_RANKING_PLAYABILITY_ACTIVITY_AUDIT.md`](ARCLUNE_SEARCH_RANKING_PLAYABILITY_ACTIVITY_AUDIT.md)
> **Room schema migration:** None required (Room v13 already defines `playback_sessions.playlistId` and `index_playback_sessions_playlistId`)
> **New dependencies:** None added
> **ADB devices connected:** None (`adb devices` returned empty list)

---

## 1. Audit Findings Summary

Full pre-implementation findings are recorded in [`docs/ARCLUNE_SEARCH_RANKING_PLAYABILITY_ACTIVITY_AUDIT.md`](ARCLUNE_SEARCH_RANKING_PLAYABILITY_ACTIVITY_AUDIT.md). In summary:

- **Search ranking:** Continuous-float score comparison made provider priority dead code on non-identical floats; a `25.0`-point preview adjustment failed to overcome routine title-formatting bonuses; `CatalogRepositoryImpl` omitted `ytm` entirely from `discoveryTrackPriority`; `SearchRanker` duplicated tier logic without NetEase VIP / Audius `is_streamable` checks.
- **Playability filtering:** No search/discovery filter removed confirmed-unplayable or invalid entries; `JioSaavnNativeProvider` unconditionally claimed `STREAM` when decryption produced no URL; `AudiusMusicProvider.mapToProviderTrack` ignored `is_streamable == false`; `OpenverseMusicProvider` omitted `capabilities`; `DiscoverViewModel` could leave `NotPlayable` rows with inert actions.
- **Discover playlists:** `GetDiscoverFeedUseCase` mixed personal playlists (`!isCurated && songCount > 0`) with curated developer-gift playlists (`isCurated == true`) under `curatedCollections`, and `SearchCuratedCollectionsShelf` labeled them all `"Curated Collections"`.
- **Your Activity & Most Played Playlist:** `PlaySongUseCase` called `setPlaylistAttribution(playlistId)` followed by 2-arg `playQueue(queue, startIndex)`, which delegated to `playQueue(queue, startIndex, null)` and **wiped `playlistId` to `null` on every playlist play**. In addition, `PlaybackSessionDao.observeTopPlaylists` used an inner `JOIN playlists`, dropping curated playlists (`-101L`, `-102L`), and `PlaybackControllerImpl` overwrote `activeSessionSong` on track transitions without flushing the outgoing track.
- **Settings:** Single stacked column across all screen sizes; no second Settings sub-screen exists or was needed.

---

## 2. Root Cause of Apple Music Dominating Results

1. `SearchRanker.rank(...)` sorted on exact continuous floats (`CLEAN_STUDIO_TITLE_BONUS = 15.0`, `EXTRA_TOKEN_PENALTY = 25.0`, `LENGTH_PENALTY_FACTOR = 1.5`, fuzzy similarity fractions). Playback tier and provider priority tie-breakers almost never fired.
2. `PREVIEW_RANKING_ADJUSTMENT = 25.0` was too small to keep clean Apple Music (`itunes`) 30s preview metadata below matching YTM/JioSaavn tracks that carry suffixes like `(Official Video)`.
3. `CatalogRepositoryImpl.discoveryTrackPriority` omitted `"ytm"`, placing YTM behind JioSaavn.
4. `DiscoverScreen` selects `uiState.visibleItems.firstOrNull()` as `Top Result`, so any unmerged Apple Music preview scoring higher became `Top Result`.

---

## 3. Final Provider Ranking Policy

Centralized in `SearchRanker.defaultTrackProviderPriority(provider)` and applied consistently across `SearchDiscoveryUseCase`, `CatalogRepositoryImpl` (both `searchTracks` and `searchTracksPage`), `DiscoverViewModel.search`, and `DiscoverViewModel.loadMoreTracks`:

1. **YouTube Music (`ytm`)** — priority `1`
2. **JioSaavn (`jiosaavn`)** — priority `2`
3. **Other full-track playable providers** (`audius`, `mp3pm`, `musopen`, `ccmixter`, `openverse`, `jamendo`) — priority `3`
4. **Internet Archive (`internet_archive`)** — priority `4`
5. **NetEase (`netease`)** — priority `5`
6. **KuGou (`kugou`)** — priority `6`
7. **Apple Music / iTunes (`itunes`, preview-only)** — priority `7`

**Transitive deterministic comparator (`SearchRanker.rank`):**
1. `relevanceBucket(adjustedScore)` descending (`100`-pt buckets; preview-only items with `audioCapabilityLevel == 1` receive `PREVIEW_RANKING_ADJUSTMENT = 450.0`, clamped to `>= 1.0` for positive scores).
   - Matching full-track YTM/JioSaavn results lead over preview-only Apple Music matches, even with `(Official Video)` presentation noise.
   - Exact Apple Music previews still outrank unrelated zero/weak-match tracks from higher-priority providers.
2. `SearchDeduplicator.audioCapabilityLevel(item)` descending (`2` full/lazy-full > `1` preview > `0` none).
3. `providerPrioritySelector(provider)` ascending (`ytm=1 < jiosaavn=2 < ... < itunes=7`).
4. Exact adjusted score descending.
5. Known duration (`> 0`), non-blank artwork, non-blank preview URL, stable `providerItemId`.

Deduplication runs **before** playability filtering so metadata-only items (such as preview-less iTunes entries) can still enrich artwork/album metadata on matching playable YTM/JioSaavn tracks before standalone unplayable entries are excluded.

Albums/artists metadata ranking (`metadataPriority`) remains unchanged to preserve existing catalog metadata behavior.

---

## 4. Playability Validation and Filtering Approach

Introduced [`SearchPlayabilityFilter.kt`](../app/src/main/java/com/arclune/domain/search/SearchPlayabilityFilter.kt) (zero network calls, no N+1 validation, safe off-main-thread execution inside ranking pipelines):

- **`DiscoveryPlayabilityState`:**
  - `FULL_TRACK_PLAYABLE`: valid HTTP(S) stream URL (or `ytm:` lazy handle) on a non-restricted source.
  - `PREVIEW_ONLY_PLAYABLE`: valid HTTP(S) `previewUrl` (e.g., iTunes 30s preview or NetEase trial).
  - `RESOLVABLE_ON_DEMAND`: lazy full-track provider (`ytm`, `internet_archive`, `musopen`) or item advertising `STREAM` capability awaiting on-demand resolution.
  - `UNKNOWN`: unhydrated item lacking an explicit `capabilities` key — safely retained so unresolved or transient states do not hide legitimate songs.
  - `CONFIRMED_UNPLAYABLE`: excluded (`itunes` without valid preview URL; `netease` VIP `fee != 0` without preview; `audius` with `isStreamable == "false"` without preview; explicit `capabilities` containing neither `STREAM` nor `PREVIEW` and no valid URL; explicit `unplayable = "true"` / `isPlayable = "false"`).
  - `INVALID`: excluded (blank provider, blank/`"null"` `providerItemId`, or blank `title`).

**Source-level accuracy fixes:**
- `JioSaavnNativeProvider.mapToProviderTrack`: emits `"STREAM"` only when DES decryption produces a non-blank `streamUri`.
- `AudiusMusicProvider.mapToProviderTrack`: reads `is_streamable`; omits `streamUri`/`previewUrl`/`"STREAM"` when explicitly `false`.
- `OpenverseMusicProvider.mapToProviderTrack`: emits `capabilities` based on presence of a valid HTTP(S) audio URL.
- `ItunesDiscoveryDataSource`: intentionally left emitting DTOs with optional `previewUrl` so existing contract tests pass and metadata enrichment can run before `SearchPlayabilityFilter` removes preview-less standalone entries.

**UI capability safeguards:**
- `DiscoverViewModel.initialCapabilityIds` validates URLs via `SearchPlayabilityFilter.isPlayableHttpUrl(...)` and forces `itunes` items strictly to `previewPlayback`.
- `DiscoveryItemRow` and `SearchTopResultDiscoveryCard` gate click/play affordances on `effectiveFull || isPreviewOnly` and hide download controls for `itunes` and preview-only tracks.
- `GetDiscoverFeedUseCase.loadTrendingSection` filters trending results through `SearchPlayabilityFilter.filterPlayable`.

---

## 5. Discover Playlist Section Correction

- Split `GetDiscoverFeedUseCase` output into:
  - `userPlaylists`: strictly `!it.isCurated && it.songCount > 0`.
  - `curatedCollections`: strictly `it.isCurated == true` (backed only by `CuratedPlaylistDataSource`: `"Dil Se, For You"`, `"Somewhere Between"`).
- Updated `DiscoverViewModel` and `DiscoverScreen`:
  - Renders ordinary user playlists under **`"Playlists"`** (`subtitle = "Your playlists"`, `showCuratedBadge = false`).
  - Renders genuine curated collections separately under **`"Featured Collections"`** (`subtitle = "Curated collections from ARCLUNE"`, `showCuratedBadge = true`) only when real `isCurated` entries exist.
  - Preserves `146 × 142 dp` `PlaylistCoverArt` / 4-tile collages (loaded for both user and curated playlists) and canonical `onOpenPlaylist(playlist.id)` navigation.

---

## 6. Your Activity Redesign & Section Hierarchy

Redesigned [`ActivityScreen.kt`](../app/src/main/java/com/arclune/ui/activity/ActivityScreen.kt) (with [`CrimsonPodium.kt`](../app/src/main/java/com/arclune/ui/activity/CrimsonPodium.kt), [`ActivityViewModel.kt`](../app/src/main/java/com/arclune/ui/activity/ActivityViewModel.kt), [`ActivityStatsRepositoryImpl.kt`](../app/src/main/java/com/arclune/data/repository/ActivityStatsRepositoryImpl.kt)) reusing ARCLUNE's Graphite & Classic Crimson design system, pure gradient atmospheric backdrop tinted by `rememberArtworkPalette`, `TopEdgeFadeScrim`, and `ArclunePullToRefreshBox`:

1. **Header & Period Selector:** Scrollable pills for `Today`, `This week`, `This month`, `This year`, and `All time` (`44 dp+` touch targets, real DB date ranges in `ActivityPeriodUtils`).
2. **Listening Overview Hero Card:** Prominent total listening time (`SUM(listenedMs)`), clearly separated foreground `App usage` pill, and real counts for `Tracks played`, `Artists`, and `Albums` (no fake percentages or trends).
3. **Listening Rhythm Strip:** Lightweight rounded Compose bars computed strictly from real `playback_sessions` daily buckets (7-day Mon–Sun view for `This week`; up to 7 recent active days for other periods; hidden when empty).
4. **Most Played Playlist Spotlight:** Featured card with `PlaylistCoverArt` / collage, artwork-palette gradient, `#1 PLAYLIST • <PERIOD>`, title, play count, listened duration, and navigation to `PlaylistDetail` — plus ranked runners-up (`#2–#5`) when present, and an honest empty state CTA when no playlist-attributed plays exist.
5. **Recently Played Rail:** Horizontal artwork-led cards with direct playback.
6. **Top Songs:** Top-3 crimson podium + ranked `#4–#5` rows with hydrated playable `Song` objects.
7. **Favorite Artists:** Circular portrait top-3 podium + ranked `#4–#5` rows with `ArtistDetail` resolution (Search fallback when no local/supported artist ID exists).
8. **Most Played Albums:** Cover-led horizontal rail with `AlbumDetail` resolution (`ArcluneNavGraph` wired to `viewModel.resolveAlbumDetailId`, falling back to Search).
9. **Listening History:** Up to 6 recent timestamped session rows with relative labels (`Just now`, `5m ago`, `Yesterday`, etc.) and listened duration.
10. **Pull-to-refresh & state:** `ActivityViewModel.refresh()` increments `_refreshTick`, re-querying Room flows with updated `[startMs, now]` bounds and clearing `isRefreshing`. Removed double `navigationBarsPadding()` so `ArcluneNavGraph`'s bottom scaffold padding handles mini-player and bottom nav clearance cleanly.

---

## 7. Most Played Playlist Definition & Implementation

**Definition:** *The playlist (user-created or curated) that contributed the greatest number of qualifying track plays (`isQualifyingPlay = 1`) to listening history during the selected period, using recorded playback provenance (`playback_sessions.playlistId`).*

- **Root fix 1 (`PlaySongUseCase.kt`):** Passes `playlistId` directly to 3-arg `playbackController.playQueue(queue, startIndex, playlistId)` when `playlistId != null`, preventing the 2-arg overload from overwriting `currentPlaylistId` and `activeSessionPlaylistId` to `null`. (Retains 2-arg `playQueue(queue, startIndex)` when `playlistId == null` for full backward compatibility.)
- **Root fix 2 (`PlaybackControllerImpl.kt`):** Flushes accumulated `lastPlayTimestamp` delta and calls `flushActivePlaybackSession(final = true)` on `EVENT_MEDIA_ITEM_TRANSITION` before replacing `activeSessionSong`, preserving outgoing track duration and qualifying play status.
- **Root fix 3 (`PlaybackSessionDao.kt` & `ActivityStatsRepositoryImpl.kt`):** Added `observeTopPlaylistAttributions` using `LEFT JOIN playlists`, then resolves user playlists from `MusicRepository.getPlaylists()` and curated playlists (`-101L`, `-102L`) from `CuratedPlaylistDataSource`, skipping deleted user playlists with no surviving metadata.
- **Hydration fix:** `TopSongItem.song` and `ListeningHistoryEntry.song` hydrate against `MusicRepository.getSongs()` so tapping a top/history track plays the real URI/source/provider track instead of `Uri.EMPTY` / `SongSource.DEVICE`.

---

## 8. Room Migration

**No Room schema migration was needed.** Room v13 (`ArcluneDatabase`) already defines `playback_sessions.playlistId` and `index_playback_sessions_playlistId`. All new DAO queries operate on the existing `playback_sessions`, `playlists`, and `app_usage_sessions` tables.

---

## 9. Settings Responsive Layout Changes

Refined [`SettingsScreen.kt`](../app/src/main/java/com/arclune/ui/settings/SettingsScreen.kt) with an adaptive layout helper `shouldUsePairedSettingsLayout(screenWidthDp, isLandscape)`:

- **Standard / narrow portrait phones (`< 600 dp`):** Clean single-column vertical stack so labels, descriptions, toggles, visualizer modes, and sensitivity slider remain comfortable and uncramped.
- **Wide screens / tablets / landscape (`>= 600 dp`, or landscape `>= 560 dp`):** Paired side-by-side cards:
  - Row 1: `Appearance` | `Playback`
  - Row 2: `Visualizer` (left) | `Lyrics` + `Download` stacked (right)
  - Row 3: `About` (full width)
- Added subtle atmospheric top gradient, scroll-linked `TopEdgeFadeScrim`, `WindowInsets(0, 0, 0, 0)` + bottom clearance, and `48 dp` minimum touch targets on interactive rows (`Open Downloads`, `View Credits & Licenses`, theme rows).
- No second Settings sub-screen was fabricated; all existing ViewModel state, persistence, theme variants (including `AERO` profile card), and navigation callbacks are preserved.

---

## 10. Files Changed

### Created
- `app/src/main/java/com/arclune/domain/search/SearchPlayabilityFilter.kt`
- `app/src/test/java/com/arclune/domain/search/SearchRankingAndPlayabilityRegressionTest.kt`
- `app/src/test/java/com/arclune/ui/activity/ActivityRedesignAndProvenanceTest.kt`
- `app/src/test/java/com/arclune/ui/settings/SettingsResponsiveLayoutTest.kt`
- `docs/ARCLUNE_SEARCH_RANKING_PLAYABILITY_ACTIVITY_AUDIT.md`
- `docs/ARCLUNE_SEARCH_RANKING_PLAYABILITY_ACTIVITY_IMPLEMENTATION.md`

### Modified
- `app/src/main/java/com/arclune/domain/search/SearchRanker.kt`
- `app/src/main/java/com/arclune/domain/usecase/SearchDiscoveryUseCase.kt`
- `app/src/main/java/com/arclune/data/repository/CatalogRepositoryImpl.kt`
- `app/src/main/java/com/arclune/data/discovery/jiosaavn/JioSaavnNativeProvider.kt`
- `app/src/main/java/com/arclune/data/discovery/audius/AudiusMusicProvider.kt`
- `app/src/main/java/com/arclune/data/discovery/openverse/OpenverseMusicProvider.kt`
- `app/src/main/java/com/arclune/domain/usecase/GetDiscoverFeedUseCase.kt`
- `app/src/main/java/com/arclune/ui/discover/DiscoverViewModel.kt`
- `app/src/main/java/com/arclune/ui/discover/SearchDiscoveryComponents.kt`
- `app/src/main/java/com/arclune/ui/discover/DiscoverScreen.kt`
- `app/src/main/java/com/arclune/domain/usecase/PlaySongUseCase.kt`
- `app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt`
- `app/src/main/java/com/arclune/data/db/PlaybackSessionDao.kt`
- `app/src/main/java/com/arclune/domain/model/ActivityModels.kt`
- `app/src/main/java/com/arclune/core/util/ActivityPeriodUtils.kt`
- `app/src/main/java/com/arclune/data/repository/ActivityStatsRepositoryImpl.kt`
- `app/src/main/java/com/arclune/ui/activity/ActivityViewModel.kt`
- `app/src/main/java/com/arclune/ui/activity/CrimsonPodium.kt`
- `app/src/main/java/com/arclune/ui/activity/ActivityScreen.kt`
- `app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt`
- `app/src/main/java/com/arclune/ui/settings/SettingsScreen.kt`
- `app/src/test/java/com/arclune/domain/usecase/SearchDiscoveryUseCaseTest.kt`
- `app/src/test/java/com/arclune/ui/discover/DiscoverViewModelTest.kt`

---

## 11. Tests Run and Results

1. **Targeted suite (`task-204`):** `209` tests across `domain.search.*`, `Phase4DiscoverFeedTest`, `SearchDiscoveryUseCaseTest`, `ui.discover.*`, `ui.activity.*`, `ActivityStatsRepositoryTest`, `ui.settings.*`, `PhaseASharedIdentityAndNavigationTest`, `AudiusMusicProviderTest`, `JioSaavnNativeProviderTest`, `OpenverseAudioMusicProviderTest`, `ItunesDiscoveryDataSourceTest`, and `ux.*`.
   - `192/209` passed immediately (including all new `SearchRankingAndPlayabilityRegressionTest` and `SettingsResponsiveLayoutTest` tests, plus `SearchRankerTest`, `SearchRankingIntegrationTest`, `DiscoverPlaybackIntegrityTest`, `DiscoverProviderActionRegressionTest`, `Phase4DiscoverFeedTest`, `ImmersiveSearchExperienceTest`, `ActivityStatsRepositoryTest`, `PhaseASharedIdentityAndNavigationTest`, and all provider tests).
   - `17` failed due to outdated preview-less iTunes mock fixtures (`SearchDiscoveryUseCaseTest`: 3, `DiscoverViewModelTest`: 13) and `WhileSubscribed` collection timing in `ActivityRedesignAndProvenanceTest` (1).
2. **Follow-up re-run (`task-231`):** After adding valid `previewUrl`s to iTunes mock fixtures, updating `SearchDiscoveryUseCaseTest`'s priority expectation to `ytm > jiosaavn > jamendo > internet_archive > netease > itunes`, and fixing `ActivityRedesignAndProvenanceTest`:
   - `52/53` passed (`DiscoverViewModelTest`, `ActivityRedesignAndProvenanceTest`, `SearchRankingAndPlayabilityRegressionTest`, `SettingsResponsiveLayoutTest` all green).
   - Only `SearchDiscoveryUseCaseTest.allProviders_ranksTextualRelevanceFirst_andUsesProviderPriorityOnlyAsTieBreaker` failed because its `jiosaavn`/`jamendo`/`netease` fixtures lacked `capabilities = "STREAM"`, placing lazy full-stream `internet_archive` ahead of them as tier 2 vs tier 0.
3. **Final test run (`task-242`):** Added `capabilities = "STREAM"` to those three fixtures and re-ran `SearchDiscoveryUseCaseTest` + `git diff --check`:
   - **6/6 passed — `BUILD SUCCESSFUL`**.
   - **`git diff --check`:** exit code `0` (zero whitespace/patch errors).

---

## 12. Build Result

- `./gradlew assembleDebug` (executed in `task-231`): **`BUILD SUCCESSFUL`**.
- New deprecation warnings introduced in `ActivityScreen.kt`, `CrimsonPodium.kt`, and `ActivityStatsRepositoryImpl.kt` (`crimsonPress`, `Icons.Outlined.QueueMusic`, redundant null check) were cleaned up before `task-231`.
- Pre-existing compiler warnings in untouched code (`DiscoverViewModel.kt:686`, `Kapt` language version fallback, and `Resources` constructor deprecation in existing test files) were left untouched.

---

## 13. Remaining Limitations

- **No ADB device connected:** Runtime audio playback, playlist provenance recording end-to-end with ExoPlayer, pull-to-refresh feel, mini-player clearance, and visual layout on real phone/tablet screens have **not** been playtested on a device.
- **Full unmodified app-wide unit test suite:** Only the targeted regression suites above were executed; unrelated packages were not re-run.
- **Pre-existing non-streaming history rows:** Previously recorded `playback_sessions` created before the `PlaySongUseCase` fix have `playlistId = NULL` and cannot be retroactively attributed to a playlist without guessing; new plays started from any user or curated playlist will record `playlistId` accurately.
- **Album navigation from Activity:** Resolves directly to `AlbumDetail` when a matching library/supported provider album exists, and falls back honestly to Search (`Screen.Discover.routeFor(albumName)`) otherwise.

---

## 14. Device Playtest Checklist

- [ ] Search a mainstream track (e.g., `"Kesariya"` or `"Faasle"`) and verify **YouTube Music** full-track results lead, **JioSaavn** ranks above **Apple Music**, and Apple Music preview-only items never replace a valid full-track Top Result.
- [ ] Verify exact title matches from Apple Music previews still outrank completely unrelated tracks when no higher-priority match exists.
- [ ] Verify confirmed-unplayable items (Apple Music without preview, NetEase VIP without preview, metadata-only entries) do not appear in Search results or `Trending & Charts`.
- [ ] Verify `FULL PLAY` vs `PREVIEW` badges remain distinct, preview-only items show no download button, and pagination (`Load more tracks`) preserves provider ranking.
- [ ] Open Search landing page with personal playlists present: confirm they appear under **`Playlists`** (never `"Curated Collections"` and without `CURATED` micro-tags), with cover collages intact and cards opening the exact playlist detail.
- [ ] Confirm genuine curated collections (`"Dil Se, For You"`, `"Somewhere Between"`) appear separately under **`Featured Collections`** with `CURATED` tags intact.
- [ ] Play several tracks (>= 30s each) from both a user playlist and a curated playlist, advance tracks cleanly, then open **Activity**: confirm **Most Played Playlist** shows the correct playlist, artwork collage, play count, and listened time, and opens the right playlist detail screen.
- [ ] Switch Activity periods (`Today`, `This week`, `This month`, `This year`, `All time`), pull to refresh, verify Listening Rhythm bars, Recently Played rail, Top Songs/Artists podiums + `#4–#5` rows, Top Albums rail, and Listening History rows.
- [ ] Tap a Top Song / Recently Played / Listening History track (local, downloaded, and curated/saved) and confirm real playback starts.
- [ ] Open **Settings** on a standard portrait phone (`< 600 dp`) and confirm clean single-column readability and `48 dp` touch targets.
- [ ] Rotate to landscape or open on a tablet/foldable (`>= 600 dp`) and confirm balanced paired side-by-side cards (`Appearance | Playback`, `Visualizer | Lyrics + Download`, `About`).
- [ ] Toggle visualizer on/off, switch visualizer modes, drag sensitivity slider, and verify `Open Downloads` and `View Credits & Licenses` work properly.

---

## 15. Preservation of Previous Changes

- Zero commits were created.
- Zero `git reset`, `git checkout`, `git revert`, `git stash`, or `git clean` commands were executed.
- All pre-existing uncommitted work across the repository (including the prior Search & Discover redesign, Home, Library, Full Player, downloads, lyrics, providers, and docs) was preserved intact.
