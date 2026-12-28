# ARCLUNE — Major Visual Redesign Specification
## Artist, Album, and Full Player Visual & UX Architecture

> **Status**: Implementation-Ready Authoritative Specification (Amended with Premium Motion & Animation)  
> **Scope**: Artist Experience, Album Experience, Full Player Integration, Motion System & Shared Navigation Flows  
> **Repository**: `/home/saad/Arclune` · **Branch**: `new-arclune-redesigned` · **App Package**: `com.arclune.redesigned`  
> **Visual Baseline**: Dark Crimson & Graphite ([Color.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Color.kt), [Type.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt), [Design_Sheet/ARCLUNEDS.png](file:///home/saad/Arclune/Design_Sheet/ARCLUNEDS.png))  
> **Technical Baseline**: Phase A Shared Catalogue Identity, Provenance & Route Resolution

---

## Executive Intent & Scope Boundaries

Artist (`ArtistDetailScreen`) and Album (`AlbumDetailScreen`) pages currently read as utilitarian metadata views: a centered thumbnail/avatar over an unadorned vertical gradient, symmetric pill buttons, and flat track rows. By contrast, `PlayerScreen` establishes an artwork-led atmosphere via `ArtworkPalette` and `CinematicBackground`.

This specification defines the complete redesign of:
1. **Shared Artist Experience** (`Screen.ArtistDetail`)
2. **Shared Album Experience** (`Screen.AlbumDetail`)
3. **Full Player Catalogue Integration** (`UnifiedPlayerSheet` / `PlayerScreen`)
4. **Shared Visual Components, Motion, Accessibility & Samsung M21 Performance Budget**

**Out of scope for this document & its immediate visual phases (B/C/D)**:
- Full visual redesigns of **Home** and **Discover** (their relationship and future entry points are documented in Section D.4 & Section E).
- Automated cross-provider artist/release/recording matching and stream escalation (Phase G catalogue intelligence).
- Replacing `ArclunePlaybackService`, `PlaybackController`, `QueueManager`, or `MediaSession` ownership.

---

## Locked Product Decisions & Visual Reference Synthesis

### Locked Product Rules
1. **Single Canonical Destination**: All entry points (Library, Search, Discover, Home, Activity, Full Player) resolve to one shared `ArtistDetailScreen` and one shared `AlbumDetailScreen`.
2. **Persistent Library Features**: Save Album and Follow Artist are persistent Room-backed features (implemented in their respective visual/persistence slices, not ephemeral UI state).
3. **Optional Developer-Configured Providers**: Jamendo and Openverse remain optional (`BuildConfig` developer-configured); UI must never assume or fabricate credentials or availability.
4. **Playback Provenance & Non-Substitution**: Full Player and detail track rows preserve playback-provider provenance independently of canonical metadata identity (established in Phase A) and never silently substitute a different recording.
5. **Navigation Shell**: Bottom navigation remains **Home · Discover · Library · Activity** (`Screen.bottomNavItems`); **Downloads** remains accessible via **Library** and **Settings**.

### Visual Reference Extraction (Non-Cloning Policy)

| Reference | Source / Product Pattern Observed | Principle Adapted for Arclune | What Is Explicitly Rejected |
|---|---|---|---|
| **Spotify** | Progressive artist hubs separating *Popular* tracks from categorized release types, subtle inline Play/Follow hierarchy, smooth sticky header transitions | Clear category prioritization on Artist (`Popular` → `Releases` → `Complete Catalogue`), scannable action density | Repetitive rounded dark-gray cards (`#282828`), bright green CTAs, generic chip walls, algorithm-promo banners |
| **Apple Music** | Editorial typography scale, large gallery-style square album presentation, release provenance line (`Album · 2021 · 12 tracks`), clean disc headers | Typographic discipline over bordered boxes; hairline section separators (`CrimsonHairline`); dedicated multi-disc grouping and editorial release footer | White/light-mode chrome, bright red system navigation accents, iOS modal sheet affordances |
| **BeatWave** | FOSS Android YouTube Music client (`github.com/vortexapps67/BeatWave`) featuring *"Liquid Glass"* UI: artwork-adaptive fluid backdrop glow, translucent layered controls, spring physics, non-Material canvas | Artwork-derived ambient depth blending smoothly into obsidian graphite, crisp foreground typography contrast over dark translucent scrims, damped spring feedback | Full-surface glassmorphism blurs inside `LazyColumn` scroll containers (excessive GPU fill-rate on Mali-G72 / Android <12), translucent white panels, pastel theme shifts |

---

## A. Design Philosophy and Visual Language

### A.1 Visual Identity: Atmospheric Editorial Crimson & Graphite
Arclune pairs **clinical dark graphite architecture** with **artwork-driven lighting** and **restrained Classic Crimson (`#C2183A`) accents**. Surfaces do not imitate stacked paper cards; hierarchy comes from **scale contrast, negative space, hairline rules, and ambient tonal falloff** from extracted album or artist imagery.

### A.2 Exact Color Tokens & Extension Rules

#### Locked Base Tokens ([Color.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Color.kt) & `ArcluneColorScheme.CrimsonDark` in [Type.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt))

| Token | Hex | Role | Usage Rule |
|---|---|---|---|
| `primaryBg` | `#121113` | Obsidian Graphite base | Screen canvas below atmospheric hero falloff |
| `secondaryBg` | `#18171A` | Deep Graphite secondary | Recessed sections, inactive seekbar/pill trough, credits well |
| `elevatedSurface` | `#201E22` | Graphite elevated | Sticky bars, contextual rows, secondary CTA pill fill |
| `cardSurface` | `#28262B` | Graphite modal/chip | Shimmer base, active chips, overflow menus/dialogs |
| `frostedGlass` | `#E618171A` | Top-bar translucent scrim | Pinned top app bar after hero collapses (90% opacity) |
| `accent` | `#C2183A` | Classic Crimson | Primary Play CTA, active playing bar indicator, Save/Follow active state |
| `accentBright` | `#D82246` | Active Crimson highlight | Pressed CTA state, playing track title emphasis |
| `deep` | `#4A0B17` | Deep Wine | Fallback hero aura when artwork is absent |
| `atmosphere` | `#4A0B17` | Root atmospheric bloom | Shared root canvas ambient horizon |
| `primaryText` | `#F7F2F3` | Primary content (>12:1 on base) | Hero display titles, track titles, primary labels |
| `secondaryText` | `#BDB2B4` | Secondary metadata (~7.5:1) | Artist names, release metadata line, bio body |
| `mutedText` | `#8E8285` | Tertiary caption (>4.5:1 AA) | Track numbers, durations, release dates, section counts |
| `border` | `#3A2228` | Subtle Crimson hairline | Optional active pill borders and top-bar hairline (`22%`–`55%` alpha) |
| `borderStrong` | `#2D2B30` | Graphite structural border | Subtle separation around compact thumbnails or secondary pills (`<= 1dp`) |
| `error` / `warning` / `success` | `#D94F4F` / `#E5A93C` / `#34C759` | Semantic states | Inline retry banners, partial tracklist notice, downloaded tick |

#### Artwork-Derived Atmospheric Colors ([ArtworkPalette.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/ArtworkPalette.kt))
Reuse `rememberArtworkPalette(artworkUri)` (`LruCache(32)`, 32×32 downsample off-main-thread, `400ms` color tween):
- **Palette Extraction Rules**:
  - **Luminance Clamp**: Bright artwork peaks (`dominantColor` / `gradientTop`) MUST be darkened/attenuated behind text using multi-stop vertical scrims (`#121113` at bottom stop, `#99000000` behind hero text) so foreground `#F7F2F3` text **always guarantees >= 4.5:1 contrast** even on pure white album covers.
  - **Fallback Aura**: When `artworkUri == null` or fails to decode, `gradientTop` resolves to `Color(0xFF4A0B17).copy(alpha = 0.45f)` (`CrimsonDeep`) bleeding smoothly into `#121113`, never neutral muddy gray (`ArtworkPalette.Default` gray only where intentional in mini-player).
  - **Hero Tint**: `accent` stays locked to Classic Crimson (`#C2183A`) for primary CTAs—artwork colors drive atmospheric lighting and radial glow, **never overriding brand crimson buttons** with neon magenta/yellow that breaks brand cohesion.

### A.3 Typography Hierarchy ([Type.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt))

| Visual Role | Style Token | Size / Line / Weight / Tracking | Notes |
|---|---|---|---|
| **Hero Display Title** (Artist Name / Album Title) | `displayMedium` (phones) / `displayLarge` (tablet & crisp short titles) | `28.sp / 34.sp` (`SemiBold`, `-0.3.sp`) or `34.sp / 42.sp` (`Bold`, `-0.4.sp`) | Max 2 lines (`Ellipsis`); scales cleanly down to `24.sp` for long titles without clipping |
| **Section Header** | `headlineSmall` (`sectionHeading`) | `18.sp / 24.sp` (`SemiBold`, `0.sp`) or `titleLarge` `17.sp` | Paired with optional trailing count/action (`"See all"`) in `labelMedium` |
| **Primary Row Title** (Track / Card Title) | `titleMedium` (`songTitle`) | `15.sp / 20.sp` (`Medium`, `0.sp`) | Active playing row turns `accentBright` (`#D82246`) |
| **Metadata / Eyebrow** (`ALBUM · 2021 · 12 TRACKS`) | `labelMedium` / `labelSmall` (`metaDetail`) | `11.sp / 14.sp` (`Medium`, `0.3.sp`) | Uppercase type pill / dot-separated summary |
| **Secondary Row / Artist Attribution** | `bodyMedium` / `bodySmall` (`artistSubtitle`) | `14.sp / 20.sp` / `12.sp / 16.sp` (`Normal`) | High readability for guest/featured credits and years |
| **Bio / Liner Editorial Copy** | `bodyMedium` | `14.sp / 21.sp` (`Normal`, `0.15.sp`) | Constrained max line length (`62ch`) on wide screens; collapsed at 4 lines with `"Read more"` |
| **Track Numbers & Durations** | `bodySmall` + `fontFeatureSettings = "tnum"` | `12.sp / 16.sp` (`Normal`) | Tabular numerals prevent horizontal jitter across tracks `1`–`99` and `03:45` |

### A.4 Spacing, Surfaces & Hairline Discipline
Reuse `ArcluneSpacing` (`4.dp`, `8.dp`, `16.dp`, `24.dp`, `32.dp`, `48.dp`, `64.dp`) and `ArcluneAdaptiveLayout`:
- **Horizontal Page Gutter**: `20.dp` on standard phones (`< 600dp`), `28.dp` on large phones (`600–839dp`), `40.dp` on tablets (`>= 840dp`) with `contentMaxWidth` (`560.dp` / `720.dp` via `CollectionDetailCenteredBox`).
- **No Card-Box Clutter**: Tracklists, Popular Tracks, and Discography shelves live **directly on the primary dark canvas**, separated by `16.dp`–`24.dp` vertical breathing room and crisp `CrimsonHairline` dividers (`#3A2228` at `35%–55%` alpha). Reserve `cardSurface` / `elevatedSurface` containers strictly for compact contextual badges, filter pills, inline error/retry strips, and secondary chips.
- **No Button Walls**: Maximum **2 primary/secondary buttons + 1 compact icon action** (`Save` / `Overflow`) in any hero header. Action affordances inside rows stay uncluttered (`<= 1` visible trailing icon button + row tap).

### A.5 Artwork, Iconography, Buttons & Dividers
- **Artwork Corners & Framing**:
  - Album Hero Artwork: crisp `RoundedCornerShape(16.dp)` with soft tonal shadow (`ambientColor = palette.dominantColor`, `12.dp` elevation) and subtle `1.dp` `#26FFFFFF` inner rim.
  - Artist Hero Portrait: wide atmospheric edge-blended portrait (`16:10` / `4:3` upper backdrop dissolving via gradient scrim) **or** clean `156.dp`–`180.dp` circular portrait crest when photo crop cannot fill wide edge-to-edge cleanly without severe distortion.
  - Track/Card Thumbnails: `48.dp` (`8.dp` radius) on Artist track lists; **omitted** on Album tracklists so track numbers drive visual rhythm cleanly; `148.dp`–`164.dp` square (`12.dp` radius) on discography shelves.
- **Iconography**: Medium-weight `Icons.Outlined.*` for standard controls; filled `Icons.Filled.*` (`PlayArrow`, `Bookmark`/`Favorite`) strictly for high-hierarchy primary actions and active states. Minimum `48.dp × 48.dp` hit target on every icon control.
- **Buttons**:
  - **Primary CTA**: Classic Crimson (`#C2183A`) stadium/12dp pill (`48.dp` height, `#F7F2F3` label/icon).
  - **Secondary CTA**: Graphite elevated (`#201E22`) pill with subtle `#3A2228` border (`48.dp` height).
  - **Save / Follow**: Compact outlined-to-filled icon pill (`BookmarkBorder`/`Bookmark` or `PersonAdd`/`Check`) integrated next to Play/Shuffle, never competing at identical width with `Play`.
- **Dividers**: Use `CrimsonHairline` (`height = 0.5.dp`) below section headers and between multi-disc blocks or footer metadata; **no dividers between individual track rows** (rely on `56.dp–60.dp` vertical rhythm + subtle playing state fill).

### A.6 Loading & Light/Dark Architecture
- **Dark-First Single Canonical Identity**: Per `ArcluneThemeVariant.fromPersisted`, Arclune runs exclusively dark Crimson & Graphite in production (`CrimsonDark`). Do not design a competing light-mode palette or theme switcher.
- **Loading Treatments**: Use `CollectionDetailSkeleton` / `crimsonShimmer` shaped to mirror the exact target geometry (portrait/backdrop vs square cover + title bar + 2 pills + numbered rows). Static `#28262B` blocks when `isReducedMotion == true`.

---

## B. Artist Experience — Complete Screen Specification (`ArtistDetailScreen`)

### Design Thesis
The Artist destination is an **editorial monograph and discography hub**. Users arriving from a single song, search query, library card, or activity podium immediately recognize the performer through an atmospheric portrait hero, see top playable tracks without scrolling, and can explore categorized releases cleanly via progressive disclosure without facing an overwhelming scroll wall.

### Top-to-Bottom Section Specification

#### 1. Pinned Translucent Top Bar
- **Purpose**: Persistent back navigation, collapsed artist title reveal, and secondary menu.
- **Visual Composition**: Full-width bar transparent over hero at `scrollOffset == 0`, crossfading to `frostedGlass` (`#E618171A`) + hairline `#3A2228` once hero title scrolls under status bar.
- **Dimensions**: `TopAppBar` height (`56.dp`) + `statusBarsPadding()`; `48.dp` back button and `48.dp` overflow menu (`Refresh`, `View Metadata Sources`, `Clear Offline Cache` if relevant—only real actions).
- **Missing/Responsive**: Centered/start-aligned single-line `titleLarge` crossfades only when scrolled past hero.

#### 2. Immersive Artist Hero
- **Purpose**: Establish immediate emotional identity and visual scale.
- **Visual Composition**:
  - *When `artworkUrl` is present*: Atmospheric wide image layer (`height = 300.dp` compact phone / `340.dp` portrait, clamped `220.dp` landscape) paired with a crisp foreground portrait crest (`132.dp` circular avatar with `2.dp` `#33F7F2F3` rim when landscape/wide or low-res source photo to prevent pixelated full-bleed upscaling!) OR full-bleed upper canvas with `Brush.verticalGradient` scrim (`0.0f Transparent -> 0.55f #CC121113 -> 1.0f #FF121113`) directly hosting identity typography at the bottom edge.
  - *Smart Resolution Guard*: If image resolution is low (`<= 240px` local album cover fallback) or missing, use radial `ArtworkPalette.gradientTop` / `CrimsonDeep` glow behind an elevated `140.dp` circular portrait or refined Crimson monogram crest (`DisplayLarge` initials inside `#28262B` circle with subtle `#3A2228` ring).
- **Parallax Scroll Behavior**: Image layer translates at `0.35x` vertical scroll factor and fades opacity (`1f -> 0f`) over `220.dp` scroll (disabled under `ReducedMotion`).

#### 3. Artist Name & Identity Metadata
- **Content Hierarchy**:
  1. Artist Name (`displayLarge` `34.sp` / scales to `26.sp`, max 2 lines).
  2. Verified / Metadata Eyebrow (`labelMedium`, `secondaryText`):
     - Verified badge (`Icons.Filled.Verified` `14.dp` in `accentBright` **strictly ONLY** when explicit provider `isVerified == true` is confirmed—never fabricated for iTunes/local!).
     - Compact summary: e.g., `"Rock · Alternative"` (top 2 genres) or `"Local Library · 14 tracks"` / provenance label (`"Apple Music"` / `"Audius"`).
- **Missing Metadata**: Omit genres, origin, or verification badge silently if empty; never display `"Unknown Genre"` or mock listener counts.

#### 4. Primary Actions & Quick-Category Jump Bar
- **Action Row (`horizontalPadding` margins, `16.dp` below title)**:
  - **Play Top Tracks** (`ArcluneButton PRIMARY`, Crimson `#C2183A`, `132.dp+ × 48.dp`, disabled/hidden cleanly if 0 playable tracks).
  - **Shuffle** (`ArcluneButton SECONDARY`, Graphite `#201E22`, `120.dp+ × 48.dp`).
  - **Follow / Save Artist** (`48.dp` circular toggle icon button next to Shuffle — *Note*: wired to Room-backed Follow Artist in Phase B+ per Locked Decision 2; hidden until its persistence slice lands).
- **Progressive Disclosure Navigation Strip (`Discography Jump Pills`)**:
  - Single horizontally scrollable row of compact Graphite filter/anchor chips (`height = 34.dp`, `touchTarget = 48.dp` padded): rendered **only** when `>= 2` non-empty lower sections exist:
    `Popular` · `Albums` · `Singles & EPs` · `Compilations` · `Appearances` · `All Songs` · `About`
  - Tapping a chip calls `LazyListState.animateScrollToItem(sectionIndex)` cleanly (instant `scrollToItem` under reduced motion). Prevents endless vertical hunting!

#### 5. Popular Tracks
- **Purpose**: Immediate one-tap playback of the artist's highest-priority songs.
- **Visual Composition**: Section header `"Popular"` (optional subtle `"Playable"` or source hint) + **5 tracks initially visible**, with compact `"Show more (up to 10)"` text action below row 5 if `popularTracks.size > 5`.
- **Track Row Design (`ArtistTrackRow`)**:
  - `1..5` tabular rank numeral (`24.dp` width, `mutedText`, turns into animated Crimson equalizer icon or static `GraphicEq` when active) + `48.dp` square release thumbnail (`8.dp` radius) + Title (`titleMedium`) / Album + Year subtitle (`bodySmall`, `secondaryText`) + optional compact `"Preview"` pill (only when `isPreviewOnly`) or download dot + `48.dp` `MoreVert` menu trigger.
- **Interaction**: Tapping row plays track in the Popular queue (`PlaySongUseCase`). Overflow opens Play Next, Add to Queue, Favorite, Add to Playlist, Go to Album (using Phase A canonical album link!), Download, Track Details.
- **States**:
  - *Loading*: 5 `SongRowSkeleton` rows.
  - *Section Failed (Phase 2F.3B)*: Compact inline `elevatedSurface` error banner (`"Couldn't load artist tracks"`) + Crimson `"Retry"` pill without hiding Albums!
  - *Empty / No playable tracks*: Show `"Tracks unavailable from this catalogue source"` muted caption or omit cleanly if albums exist.

#### 6. Categorized Discography Shelves (Sections 6–9)
Instead of one mixed horizontal list, `ArtistDetailViewModel` categorizes releases transparently (using `CatalogCanonicalFactory.classifyReleaseEdition` and provider `collectionType`):
- **Section 6: Albums** (studio LPs)
- **Section 7: Singles & EPs** (with crisp `"SINGLE"` / `"EP"` caption when tagged)
- **Section 8: Compilations** (`Greatest Hits`, `Anthology`, explicit `COMPILATION` type)
- **Section 9: Collaborations & Appearances** (tracks/releases where this artist is featured or secondary credit rather than primary owner; omitted completely if zero verified data)
- **Layout & Dimensions**:
  - Each non-empty category renders its own `CollectionDetailSectionHeader` (`"Albums"`, trailing count `"6"` or `"See all"` if `albumsHasMore`) + a `LazyRow` (`horizontalArrangement = spacedBy(14.dp)`, `contentPadding = horizontalPadding`).
  - **Release Card (`DiscographyCard`)**: Minimalist non-boxed composition (no heavy outer `Card` border!): `144.dp` (phone) / `164.dp` (tablet) crisp square artwork (`RoundedCornerShape(12.dp)`), `8.dp` gap, 2-line release title (`bodyMedium.SemiBold`), single-line metadata `"2022 · Album"` or `"2023 · Deluxe Edition"` (`labelMedium`, `mutedText`). When `albumsHasMore == true`, final card in Albums shelf is a crisp Graphite `+ Load more` pill tile (`144.dp × 144.dp`) triggering `viewModel.loadMoreAlbums()`.
- **Strict Non-Empty Rule**: Categories with **0 releases** are completely omitted from the vertical tree—never empty horizontal shelves. If an artist has *only* Singles, `"Singles & EPs"` appears cleanly without a dead `"Albums"` header.

#### 10. Complete Track Catalogue
- **Purpose**: Access the full local + paginated remote tracklist without crowding the initial viewport.
- **Visual Composition**: Compact section row below Discography (`elevatedSurface` subtly recessed band with `CrimsonHairline` borders):
  - Title: `"Complete Catalogue"` · Subtitle: `"X loaded tracks"` (or `"Tap to browse full catalog"`).
  - **Inline Progressive Reveal**: Expanding or tapping `"Browse all tracks"` unfolds the paged track list (wired directly to `ArtistDetailViewModel.loadMoreTracks()`) or pushes a focused filterable view if > 30 tracks—preserving jump-navigation fluidity!

#### 11. Biography & Verified Credits
- **Visual Composition**: Placed cleanly in a recessed Graphite editorial well (`#18171A`, `16.dp` internal padding, zero outer card shadow):
  - *Biography*: Shown **ONLY** when provider supplies verified non-blank bio text (e.g., Audius `bio` once mapped). Truncated at 4 lines with inline `"Read more"` Crimson toggle. **Omitted completely** if unavailable (e.g., local library / iTunes).
  - *Verified Credits & Facts*: Key-value pairs rendered strictly for verified fields: Catalogue Span (`"2014 – 2024"` computed strictly when `albums` carry valid years), Primary Genres, Verified Attribution / External Source Link (`Jamendo` website / CC provenance where exposed).

#### 12. Related Artists
- **Strict Anti-Fabrication Rule**: Rendered **ONLY** when `RelatedArtistsCapable` returns non-empty verified artists (or strong local library co-credit artists once explicitly supported). Currently `NetworkModule` has an empty `Set<RelatedArtistsCapable>`, so this section stays cleanly omitted until verified data exists.
- **Layout when available**: `LazyRow` of `88.dp` circular portraits + 2-line centered artist name routing directly to canonical `Screen.ArtistDetail`.

### Partial-Metadata Resilience Summary (Artist)
- **Local-only / Minimal ID3 tags**: Hero uses best album cover (or monogram crest) + Crimson aura → Play/Shuffle → Albums (sorted newest first) → Local Songs → Active years derived from track tags. No empty Bio/Related boxes.
- **Remote Metadata-only (e.g., iTunes without full stream)**: Tracks show explicit `Preview` pills; tapping plays 30s preview via `PlaybackController` without falsely claiming full stream.
- **Network partial failure**: Section-scoped error state keeps Hero + loaded Albums interactive while offering localized Retry on the failed Tracks or Albums fetch (preserving Phase 2F.3B resilience).

---

## C. Album Experience — Complete Screen Specification (`AlbumDetailScreen`)

### Design Thesis
An album is a **bounded, ordered artistic work**, NOT a mini artist page and NOT a generic playlist. Its visual language is **centered, physical, gallery-like**: large razor-sharp square cover art bathed in its own ambient palette bloom, unambiguous release/edition metadata (`Original`, `Deluxe`, `Remastered`), deliberate Play/Shuffle/Save controls, numbered tracklist rhythm **without redundant per-row thumbnails**, reliable multi-disc chapters, and a grounded liner-note footer.

### Top-to-Bottom Section Specification

#### 1. Pinned Translucent Top Bar
- Transparent over top gradient until user scrolls past album title (`derivedStateOf` > `200.dp`), then crossfades to `#E618171A` with Back arrow (`48.dp`), truncated Album Title, and Overflow Menu (`Add All to Queue`, `Play Next`, `Save / Unsave Album`, `Go to Artist`, `Release Details`).

#### 2. Immersive Album Artwork Hero
- **Visual Composition**:
  - **Portrait Phones (`< 600dp`)**: Full-width ambient `ArtworkPalette` radial + vertical gradient canvas bleeding from status bar down behind a generous centered square cover (`240.dp`–`268.dp`, `artworkWidthFraction` clamped cleanly, `RoundedCornerShape(16.dp)`), subtly elevated with palette-tinted shadow and delicate `1.dp` `#26FFFFFF` top highlight bevel.
  - **Landscape / Tablet (`>= 600dp` or landscape)**: **Split Asymmetric Hero** — Square cover (`180.dp`–`224.dp`) pinned left alongside right-aligned Title, Artist chip, Metadata bar, and Action controls (preserving `useHorizontalHero` from `CollectionDetailLayoutMetrics`!).
  - *Missing Artwork Fallback*: Stylized Deep Crimson / Graphite vinyl-monogram album placeholder (`240.dp`) with centered `Icons.Outlined.Album` + subtle radial vignette so layout geometry never collapses.

#### 3. Album Title & Artist Identity
- **Visual Hierarchy** (`Alignment.CenterHorizontally` on compact portrait; `Alignment.Start` on landscape/tablet):
  1. **Album Title**: `displayMedium` (`28.sp`, `Bold`), max 2 lines (`Ellipsis`), with explicit edition styling when tagged (`edition.editionTag != null` renders title cleanly without stripping `(Deluxe)` or `(Remastered)`).
  2. **Artist Identity Line**: Interactive tappable row (`>= 48.dp` min touch height) showing tiny `20.dp` circular artist icon/avatar + primary artist name in `titleMedium` (`#F7F2F3` / `accentBright` subtle indicator + `ChevronRight` when navigable).
     - Tapping routes via canonical Artist resolver (`artistId`) to `Screen.ArtistDetail`. Non-navigable compilations (`"Various Artists"`) render in `secondaryText` without chevron.

#### 4 & 5. Release Type, Year, Track Count & Total Duration
- Compact single centered metadata eyebrow (`labelMedium`, `secondaryText`, `tabular numerals`):
  - Format: `"{RELEASE_TYPE} · {YEAR_OR_DATE} · {TRACK_COUNT} tracks · {TOTAL_DURATION}"`
  - Example: `ALBUM · 2021 · 12 tracks · 44 min` or `DELUXE EDITION · 2022 · 18 tracks · 1 hr 2 min`
  - **Omission rule**: Omit year if `<= 0`; omit duration if total known duration is `<= 0L`; show reported count vs loaded count honestly (`"12 tracks"` or `"8 of 12 tracks loaded"`).

#### 6. Primary Play, Shuffle & Save Album Actions
- **Composition**: Single compact horizontal row (never stacked full-width button bars!):
  - **Play** (`ArcluneButton PRIMARY`, Classic Crimson `#C2183A`, `132.dp+ × 48.dp`, leading `PlayArrow`).
  - **Shuffle** (`ArcluneButton SECONDARY`, Graphite `#201E22`, `124.dp+ × 48.dp`, leading `Shuffle`).
  - **Save Album** (`48.dp × 48.dp` circular/squircle icon button alongside Play/Shuffle: `Icons.Outlined.BookmarkAdd` → filled `Icons.Filled.BookmarkAdded` in `accent` when saved to Library; *wired in Phase C when Room `SavedAlbumEntity` is added*).
  - **Partial/Preview Banner** *(conditional)*: Subtle recessed pill strip *only* shown when `incompleteTracklistNote != null` (`"Showing 10 of 14 tracks from Audius"`) or when tracks are preview-only (`"30s previews via Apple Music"`). Never disguised as full tracks.

#### 7 & 8. Ordered Tracklist & Multi-Disc Grouping
- **Why No Track Thumbnails**: Every track shares the album cover already commanding the viewport above. Replacing 48dp thumbnails with crisp **tabular track numbers** (`32.dp` fixed width, `mutedText`, swaps to Crimson active indicator bar/icon on current song) gives AlbumDetail an unmistakable physical liner-list identity distinct from Search, Playlist, and Artist Popular tracks!
- **Multi-Disc Grouping**:
  - Tracks are pre-sorted strictly `(discNumber, trackNumber)` (Phase A `LocalMusicSource.sortAlbumSongs` + remote equivalent).
  - Whenever `distinctPositiveDiscNumbers.size > 1`: insert unboxed editorial chapter headers above each disc:
    - Compact `Row`: `Icons.Outlined.Album` (`16.dp`, `mutedText`) + `"Disc 1"` (`titleSmall.SemiBold`, `primaryText`) + trailing disc track/duration summary (`"7 tracks"` in `labelMedium`) + `CrimsonHairline` underneath (`16.dp` top spacing, `6.dp` bottom).
- **Track Row (`ReleaseTrackRow`)**:
  - Min height `56.dp`; full-width tap plays track within the full Album queue context (`startIndex` preserved).
  - Column 1 (`32.dp`): Track index (`"01"` or `"1"`, tabular) or animated playing indicator; dashed `"—"` if `trackNumber <= 0`.
  - Column 2 (`weight(1f)`): Track Title (`titleMedium`, max 1–2 lines) + optional secondary line shown **ONLY** when useful:
    - Featured/guest artist differing from album owner (e.g., `"feat. Pharrell"` or `track.artist` when compilation).
    - Availability chip/caption when relevant (`"Preview"`, `"Metadata only"`, `"Unavailable"`, or local download tick icon).
  - Column 3: Tabular duration (`"04:12"`, `bodySmall`, `mutedText`) + `48.dp` `MoreVert` button (opens `CollectionDetailSongDialogs`: Play Next, Favorite, Add to Playlist, Go to Artist, Download, Song Info).
- **Audius / Remote Load More**: Subtle secondary `"Load remaining tracks"` hairline row at bottom of incomplete tracklists (calling `AlbumDetailViewModel.loadMoreTracks()`).

#### 9 & 10. Release Information & Verified Credits Footer
- Placed at bottom of tracklist inside a calm recessed `#18171A` block (`horizontalPadding` gutters, `24.dp` top spacing, `16.dp` vertical padding):
  - **Release Date**: Exact formatted date if `releaseDate` exists, else year if `> 0`.
  - **Edition & Runtime**: `"Standard Album"` / `"Deluxe Edition"` · `N tracks` · exact `HH:MM:SS` or `MM min`.
  - **Genres**: Compact text list (`"Pop · Electronic"`) if non-empty.
  - **Provider & License Provenance**: Source badge (`"Metadata: Apple Music"` or `"On This Device"`) + clickable/readable CC license URL when exposed (`Archive.org`, `Jamendo`, `Musopen`, `ccMixter`).
  - **Track/Contributor Credits**: Aggregated verified featured performers or composer/label metadata when present on provider tracks. Absent fields are omitted cleanly—no empty rows!

#### 11. Alternative Versions & Editions *(Verified Only)*
- **Edition Isolation Rule**: `"Moonlight"`, `"Moonlight (Deluxe Edition)"`, and `"Moonlight (2024 Remaster)"` keep **distinct canonical/route IDs** and never merge tracklists.
- **Conditional Shelf**: Shown below the Release Footer **strictly** when other distinct editions of the same `(normalizedBaseTitle, ownerArtist)` are verified in Library or fetched catalog (`Albums` with different `editionTag` or `collectionType`). Compact `120.dp` horizontal thumbnails labeled with edition tag (`"Deluxe"`, `"Remaster"`, `"Live"`); hidden cleanly if no alternate edition is known.

### Album Loading, Empty & Error States
- **Loading**: `CollectionDetailSkeleton(isCircularHero = false)` showing `240.dp` rounded cover shimmer + centered title/meta bars + 2 button shimmers + 6 numbered row shimmers.
- **Permission Required**: Clean local storage CTA banner when opening local `album_<sha16>` without `READ_MEDIA_AUDIO`.
- **Empty / Unavailable**: Centered `ArcluneEmptyState` (`Icons.Outlined.Album`) with Back action and optional Retry if transient remote failure.

---

## D. Full Player Integration (`UnifiedPlayerSheet` / `PlayerScreen`)

### D.1 Preserving the Playback Benchmark & Ownership
- `PlayerScreen`'s primary canvas (hero artwork carousel/frame, `DirectionalMetadataHeader`, seekbar, transport controls, visualizer ribbon, `PlayerQueueView` sheet, lyrics view) remains visually authoritative.
- **Zero Engine Changes**: `ArclunePlaybackService` owns ExoPlayer & `MediaSession`; `PlaybackController` remains the UI bridge; `QueueManager` owns queue state. Tapping any Artist or Album link **must NEVER pause, seek, reload, or interrupt playback**.

### D.2 Interactive Metadata Surfaces & Hierarchy
1. **Top Player Header (`DirectionalMetadataHeader`)**:
   - Line 1: Song Title (`21.sp Bold`).
   - Line 2: **Clickable Artist Attribution** (`48.dp` min vertical hit padding around text, `textSecondary`/`textMuted` with subtle tap ripple):
     - Multi-artist/featured credit handling: If `song.artist` contains featured performers (e.g., `"Artist A feat. Artist B"`), primary Artist tap navigates immediately to primary Artist via Phase A target resolution; credits card exposes individual chips when separable.
2. **Below-the-Fold Information Scroll Area** (inside `PlayerScreen`'s vertical scroll beneath transport controls):
   - **Canonical Artist Bridge Card** (upgraded `AboutArtistCard`):
     - `elevatedSurface` (`#201E22`) subtle horizontal band (NOT an oversized generic box) with `48.dp` circular artist portrait/monogram, Artist Name (`titleMedium`), accurate context line (`"Explore discography & tracks"` for remote/preview, or `"12 songs in your library"` when local-only), and trailing `ChevronRight` → collapses `UnifiedPlayerSheet` smoothly and opens shared `Screen.ArtistDetail`.
   - **Canonical Release Bridge Card** (upgraded `AlbumContextCard`):
     - `48.dp` square release artwork (`8.dp` radius), `"From the release"` eyebrow (`labelSmall`, `accentBright`), Album Title (`titleMedium`), year & source cue (`bodySmall`) → collapses `UnifiedPlayerSheet` smoothly and opens shared `Screen.AlbumDetail`.
   - **Credits & Source Provenance Card** (upgraded `TrackCreditsCard`):
     - Displays **explicit separated provenance** from Phase A `Song.metadataProvenance`:
       - *Primary Artist* (tappable → ArtistDetail)
       - *Release / Album* (tappable → AlbumDetail)
       - *Metadata Source* (e.g. `"Apple Music"`, `"On Device"`)
       - *Playback Source* (e.g. `"JioSaavn Stream"`, `"Downloaded"`, `"30s Preview"`, `"On Device File"`) — shown honestly whenever playback differs from metadata provider per Locked Decision 4 & 7!
       - *Year*, *Track / Disc*, *Duration*, and *License* (when present).
   - **Lyrics Mode Header (`PlayerCinematicLyricsScreen`)**:
     - Tapping artist name below song title in lyrics view invokes the identical `onArtistClick` resolver, collapsing both lyrics overlay and player sheet cleanly into `ArtistDetail`.

### D.3 Transition Choreography & Reduced Motion
1. User taps Artist or Album in Full Player (Header artist row, `AboutArtistCard`, `AlbumContextCard`, `TrackCreditsCard`, or `PlayerCinematicLyricsScreen` artist chip).
2. `ArcluneNavGraph` resolves target synchronously via `MainPlayerViewModel.resolveArtistDetailId(currentSong)` / `resolveAlbumDetailId(currentSong)` (in-memory target lookup; zero blocking network call before transitioning).
3. `playerSheetState.collapse()` initiates sheet collapse (`PLAYER_EXIT_MILLIS = 200ms` exit curve per [ReducedMotionPolicy.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt), or `0ms` snap when `isReducedMotion == true`) **while `ArclunePlaybackService` continues audio without pause, seek, or queue reset**.
4. `navController.navigate(Screen.ArtistDetail.routeFor(id))` (or `AlbumDetail`) enters immediately with `detailEnterSpec` (`260ms`, `FastOutSlowInEasing`, or `tween(0)` under reduced motion), allowing Mini-Player to dock seamlessly at bottom as the sheet settles.
5. Artwork and palette continuity bridge visually without jarring re-loads (`ArtworkPalette` + shared image memory cache key; see Section G.2.5 and Motion Diagram M4).

### D.4 Relationship to Future Home & Discover Redesigns
Once Home and Discover receive their dedicated visual specifications in later phases:
- **Home** (8-section personal + discovery environment: *Recently played, Continue listening, Favourites & saved albums, Featured listening, Your rotation, Made for you, From your artists, Explore something new*) will reuse **`DiscographyCard`**, **`CollectionAtmosphericBackdrop` gradients**, and **canonical `arclune_cat:`/`arclune_canon:` route tokens** directly from Sections B/C/F to link Saved Albums, From Your Artists, and Featured Spotlight straight into these exact Artist and Album screens.
- **Discover** (browse-first editorial/trending/genre hub separated from Search) will link every New Release card, Trending album, Spotlight artist, and Track Details dialog into these identical `AlbumDetail` and `ArtistDetail` destinations.

---

## E. Navigation and Interaction Specification

### Complete 12-Path Routing Matrix

All navigation calls converge into `Screen.ArtistDetail` (`"artist_detail/{artistId}"`) and `Screen.AlbumDetail` (`"album_detail/{albumId}"`), decoded by `CatalogCollectionRoute` ([CatalogCollectionRoute.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/CatalogCollectionRoute.kt)).

| # | Origin Entry Point | Target | ID / Token Format Supplied | Destination Behavior & Fallback |
|---|---|---|---|---|
| 1 | **Library → Artist** | `ArtistDetail` | Local SHA-16 (`artist_<hex16>`) or `arclune_canon:` (when saved tracks also carry metadata IDs) | Loads unified local/saved songs & albums immediately |
| 2 | **Library → Album** | `AlbumDetail` | Local SHA-16 (`album_<hex16>`) or `arclune_canon:` | Loads disc-sorted local/saved tracks; merges editions distinctly |
| 3 | **Search → Artist** | `ArtistDetail` | `artist_<hex16>` (local), `arclune_cat:artist:...` (supported remote) | Remote providers unsupported for Artist detail (`jiosaavn` etc.) render non-clickable badge instead of broken route |
| 4 | **Search → Album** | `AlbumDetail` | `album_<hex16>` (local), `arclune_cat:album:...` (supported remote) | Tracks from supported catalogs open rich remote release; unsupported stay inert with explicit label |
| 5 | **Discover → Artist** | `ArtistDetail` | `artist_<hex16>` (local result) or `resolveArtistRouteForDiscoveryItem(item)` via metadata provenance | Opens `ArtistDetail`; if Track Details lacks artist ID, row remains non-link text |
| 6 | **Discover → Album** | `AlbumDetail` | `album_<hex16>` (local result) or `resolveAlbumRouteForDiscoveryItem(item)` via metadata provenance | Opens `AlbumDetail`; preserves canonical metadata provider over stream provider |
| 7 | **Home → Artist** | `ArtistDetail` | Local `artist_<hex16>` ("Artists") or `arclune_cat:artist:...` ("Discover Artists" / future "From your artists") | Identical shared `ArtistDetail` |
| 8 | **Home → Album** | `AlbumDetail` | Local `album_<hex16>` ("Albums" / Spotlight) or `arclune_cat:album:...` ("Discover Albums" / Remote Spotlight) | Identical shared `AlbumDetail` |
| 9 | **Activity → Artist** | `ArtistDetail` | `ActivityViewModel.resolveArtistDetailId(topArtist)` (`artist_<hex16>` or `arclune_canon:`) | If top artist has tracks in Library/Saved → `ArtistDetail`; if missing locally & non-placeholder → `Screen.Search(artistName)`; placeholder → no-op |
| 10 | **Activity → Album** | `AlbumDetail` | Via `TopSongsPodium` track context / future album stats via `resolvePlayerCollectionTargets(song, library)` | Same canonical `AlbumDetail` or Search fallback if purely transient history without ID |
| 11 | **Full Player → Artist** | `ArtistDetail` | `resolvePlayerCollectionTargets`: `arclune_canon:` (saved/downloaded + remote), `arclune_cat:` (preview or stream with provider IDs), `artist_<hex16>` (device local) | Collapses sheet; never uses Search when any valid detail ID resolves; Search fallback only when ID absent & name non-placeholder |
| 12 | **Full Player → Album** | `AlbumDetail` | `resolvePlayerCollectionTargets`: `arclune_canon:`, `arclune_cat:`, or `album_<hex16>` | Collapses sheet without interrupting audio; `arclune_canon:` falls back to `localId` if remote fetch fails offline |

### Back Stack, Bottom Bar & Error Fallback Rules
- **Back Navigation**: `AlbumDetail` ↔ `ArtistDetail` preserves full NavHost backstack (e.g., `Library → AlbumDetail → ArtistDetail → another AlbumDetail → Back × 3 → Library`). Detail screens hide the bottom navigation pill (`showBottomBar = false`) and dock the slim `MiniPlayer` cleanly above system navigation bar (`navigationBarsPadding()`).
- **Malformed / Invalid IDs**: `CatalogCollectionRoute` rejects malformed `arclune_cat:` or `arclune_canon:` payloads as `CatalogCollectionTarget.Invalid`, displaying an honest `ArcluneEmptyState` with **Go Back** instead of crashing or silently opening unrelated local data.
- **Unavailable / Blank Entities**: Blank IDs render clean Empty state; placeholder names (`"Unknown Artist"`, `"Various Artists"`, `"<unknown>"`) disable clickable links rather than launching useless searches.

---

## F. Design System and Reusable Components

Reuse and extend existing primitives rather than duplicating theme/graphics infrastructure:

| Component | Existing Baseline | Responsibility & Redesign Spec | Inputs / Contract | Reuse Scope |
|---|---|---|---|---|
| **ArtworkPalette / Extractor** | [ArtworkPalette.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/ArtworkPalette.kt) | Off-main-thread 32×32 sampling (`LruCache(32)`), 400ms tween, dark contrast clamp | `artworkUri: Uri?` → `ArtworkPalette` | **Shared** across Player, Artist, Album, Home Spotlight |
| **AdaptiveAtmosphereBackdrop** | Extends `CollectionAtmosphericBackdrop` ([CollectionDetailComponents.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt)) | Single pinned upper gradient + radial palette bloom + subtle blurred backdrop (API 31+ only; soft low-res gradient on API < 31) | `artworkUri: Uri?, palette: ArtworkPalette, height: Dp` | **Shared** by Artist, Album, PlaylistDetail |
| **ImmersiveCollectionHero** | New shared layout (`ui/components/catalog/`) | Switches cleanly between **Editorial Portrait Artist Hero** and **Gallery Square Album Hero**, handling portrait vs split landscape (`CollectionDetailLayoutMetrics`), parallax offset, and contrast scrims | `style: HeroStyle (PORTRAIT_CREST / SQUARE_RELEASE)`, `artworkUri`, `title`, `eyebrow`, `actions`, `scrollState` | **Shared** by Artist & Album (distinct visual personalities parameterized) |
| **CollectionDetailTopBar** | [CollectionDetailComponents.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt) | Floating transparent app bar crossfading to `frostedGlass` + `CrimsonHairline` + overflow slot | `title, showTitle, onBack, actions` | **Shared** |
| **CollectionActionGroup** | Extends `CollectionDetailPlayShuffleRow` | Asymmetric CTA group: Crimson `Play`, Graphite `Shuffle`, optional compact `Save/Follow` toggle | `canPlay, compact, playLabel, isSaved, showSave, onPlay, onShuffle, onToggleSave` | **Shared** (Artist, Album, Playlist) |
| **CategoryJumpStrip** | New lightweight horizontal pill row | Anchor shortcuts for Artist sections (`Popular`, `Albums`, `Singles & EPs`, `Compilations`, `Appearances`, `All Songs`, `About`) | `sections: List<SectionAnchor>, activeKey, onSelect` | **Artist-specific** (reusable chip style `ArcluneChip`) |
| **ArtistTrackRow** | Adapts `SongItemRow` ([SongItemRow.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/SongItemRow.kt)) | Numbered rank + `48.dp` art thumbnail + title + album/year/preview metadata + `MoreVert` | `rank: Int?, entry: AlbumDetailTrackEntry, isPlaying, onClick, onMoreClick` | **Artist** Popular & Complete track rows |
| **ReleaseTrackRow** | Dedicated Album row (`ui/library/`) | Tabular track number (no thumbnail clutter) + title + guest/availability subtitle + tabular duration + `MoreVert` | `entry: AlbumDetailTrackEntry, showArtistCredit, isPlaying, isDownloaded, onClick, onMoreClick` | **Album-specific** |
| **DiscSectionHeader** | Clean chapter header inside `AlbumDetailScreen` | Album icon + `Disc N` + track count summary + `CrimsonHairline` | `discNumber: Int, trackCount: Int` | **Album-specific** |
| **DiscographyShelf** | `LazyRow` + `CollectionDetailSectionHeader` | Borderless editorial artwork tiles (`144.dp`/`164.dp`) + 2-line title + `"Year · Type"` + optional `"Load more"` end tile | `title, items: List<DiscographyUiItem>, hasMore, isLoadingMore, onItemClick, onLoadMore` | **Shared** (Artist categories, Album Alternate Editions, future Home/Discover) |
| **EditorialMetadataBlock** | Recessed `#18171A` info/credits section | Collapsible bio (`maxLines=4` toggle) + key-value verified metadata & CC/provider provenance | `bio: String?, facts: List<MetadataFact>, credits: List<CreditRow>` | **Shared** (Artist About, Album Release Footer) |
| **PlayerBridgeCards** | Upgraded `AboutArtistCard`, `AlbumContextCard`, `TrackCreditsCard` (`PlayerScreen.kt`) | Compact clickable entity bridges & separated provenance rows | `song: Song, targets: PlayerCollectionTargets, onArtistClick, onAlbumClick` | **Player-specific** |
| **Skeletons / Status** | `CollectionDetailSkeleton`, `SongListSkeleton`, `ArcluneEmptyState` ([ShimmerSkeleton.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/ShimmerSkeleton.kt)) | Matched loading placeholders, inline section error + Retry strip, and full empty/error views | `isCircularHero, isReducedMotion` | **Shared** |

---

## G. Motion and Animation System

Motion is a core signature of Arclune's physical, crimson-and-graphite experience: layered, responsive, and unhurried—never decorative clutter, never a 20-row list waterfall, and **strictly decoupled from ExoPlayer's 20 Hz playback position ticker**. Every transition builds cleanly upon Arclune's existing animation backbone ([Type.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt), [ReducedMotionPolicy.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt), [PlayerTransitionFoundation.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt), [ArclunePrimitives.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/ArclunePrimitives.kt), and [DirectionalMetadataHeader.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/components/DirectionalMetadataHeader.kt)).

### G.1 Motion Design Tokens

#### Confirmed Existing Tokens (`ArcluneMotion` & `ReducedMotionPolicy`)

| Token | Existing Value / Formula | Source File | Usage Scope |
|---|---|---|---|
| `fast` | `tween(120)` | `Type.kt` (`ArcluneMotion`) | Sticky topbar alpha fade, color transitions, active pill highlight |
| `medium` / `expandShort` | `tween(200)` (`IntSize` / `Float`) | `Type.kt` (`ArcluneMotion`) | Bio / catalogue disclosure expansion, skeleton-to-content swap |
| `detailEnter` / `DETAIL_ENTER_MILLIS` | `tween(260, FastOutSlowInEasing)` (`260ms`) | `Type.kt` & `ReducedMotionPolicy.kt` | Pushed Artist / Album route enter (horizontal 25% slide + fade) |
| `detailExit` / `DETAIL_EXIT_MILLIS` | `tween(220, FastOutSlowInEasing)` (`220ms`) | `Type.kt` & `ReducedMotionPolicy.kt` | Popped Artist / Album route exit |
| `playerEnterSpec` / `playerSlideExitSpec` | `300ms` enter / `200ms` collapse (`FastOutSlowInEasing`) | `ReducedMotionPolicy.kt` | Full Player vertical sheet expand / collapse handoff |
| `slow` | `tween(350)` | `Type.kt` (`ArcluneMotion`) | Save / Follow burst ring expansion + radial fade (`FastOutSlowInEasing`) |
| `paletteCrossfade` / hero `Crossfade` | `tween(400)` | `CinematicBackground.kt` | `ArtworkPalette` backdrop tint & cover crossfade |
| `shimmerDurationMillis` | `1200ms` linear sweep | `Type.kt` (`ArcluneMotion`) | Active only while screen state is `Loading` |
| `springPress` | `spring(DampingRatioLowBouncy, StiffnessMediumLow)` | `Type.kt` (`ArcluneMotion`) | `Modifier.arclunePress(0.96f)` tactile recovery on buttons/cards |
| `springBounce` | `spring(DampingRatioMediumBouncy, StiffnessLow)` | `Type.kt` (`ArcluneMotion`) | `ArcluneFavoriteButton` Save/Follow icon spring pop (`0.82f -> 1.0f`) |
| `springArtwork` | `spring(DampingRatioMediumBouncy, StiffnessLow)` | `Type.kt` & `PlayerTransitionFoundation.kt` | `playerArtworkBoundsTransform` shared artwork geometry morph (~`350ms`) |
| `directionalMetadata` | `spring(DampingRatioNoBouncy, stiffness = 340f)` + `220ms` fade | `DirectionalMetadataHeader.kt` | Snappy forward/backward track metadata cross-slide without overshoot |

#### Proposed Redesign Motion Tokens *(Phase B–D Extensions)*

| Proposed Token Name | Value / Spec | Easing / Constraint | Applies To |
|---|---|---|---|
| `heroCollapseParallaxRatio` | `0.35f` vertical lag (`maxShift <= 64.dp`) | Linear to scroll delta in `graphicsLayer` only | Artist crest & Album gallery artwork while scrolling `0..240.dp` |
| `heroArtworkScaleRange` | `1.0f -> 0.86f` | Clamped linear interpolation over `scrollRangePx` | Smooth hero depth compression before scrolling beneath sticky bar |
| `stickyBarRevealWindow` | `titleExitOffset` (fade title `0.70..0.95` collapse progress) → `barEnterAlpha` (`tween(120, FastOutSlowInEasing)`) | Strict `derivedStateOf` hysteresis prevents flicker | Artist/Album sticky title bar reveal (never overlaps hero title vertically) |
| `sectionEntranceSpec` | `fadeIn(tween(220, EaseOutCubic)) + slideInVertically(tween(260, EaseOutCubic)) { 18.dp }` | Single coordinated container reveal (`<= 2` top-level blocks) | Popular block, Album Tracklist block on first data readiness |
| `shuffleSpinKickSpec` | `0° -> 18° -> 0°` rotation over `180ms` (`EaseOutCubic`) | Only on explicit user tap | Distinguishes Shuffle action cleanly from Play |
| `collectionSharedKey(kind, canonicalOrUriKey)` | `"collection_${kind}_${canonicalKeyOrUriHash}"` | Shared bounds transform (`springArtwork`) when source & destination share aspect/URI | Library / Search / Discover / Home / Artist ↔ Album cover transitions |
| `reducedMotionOverride` | `tween(0)` / `snap()` / `parallax = 0f` | Driven strictly by `LocalReducedMotion.current` | Every spec above collapses cleanly to zero duration & static surfaces |

---

### G.2 Required Motion Experiences

#### 1. Shared Artwork Transitions
- **Continuity Rule**: Whenever the originating surface renders the exact target artwork (e.g., Library album tile → `AlbumDetail`, Artist discography card → `AlbumDetail`, Search/Home/Discover card → `ArtistDetail`/`AlbumDetail`, Mini-Player / Full Player → playing Album), share artwork cleanly across `NavHost` destinations using `LocalSharedTransitionScope` + `LocalNavAnimatedVisibilityScope` (extending [PlayerTransitionFoundation.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt)).
- **Shared Key Alignment**: Set explicit Coil `memoryCacheKey` + `placeholderMemoryCacheKey` on both source card (`DiscographyShelf`, Library grid, Search card, `PlayerScreen` hero) and destination hero so bitmap decoding **never blinks or pops back to grey**.
- **Shape & Aspect Discipline**: Interpolate `RoundedCornerShape` cleanly (`12.dp` card → `16.dp` Album cover; circular tile → `CircleShape` Artist crest) using `ContentScale.Crop` on both ends. Avoid exaggerated `> 1.15x` overshoot zoom or aspect distortion; if originating card and destination use different images (e.g., track thumb vs artist portrait), skip `sharedElement` and use subtle `detailEnterSpec` slide/fade + `400ms` palette crossfade instead.

#### 2. Immersive Hero Scroll Behavior (Collapsing Choreography)
- **Strict Layout-Phase Isolation**: Scroll-linked motion reads `LazyListState.firstVisibleItemScrollOffset` exclusively inside **`Modifier.graphicsLayer { ... }`** and boolean **`derivedStateOf`** flags. Zero `State<Float>` recompositions per scroll pixel!
- **Coordinated Collapse Physics** (`0%` → `100%` over `heroCollapseRangePx`, ~`200.dp`–`240.dp` scrolled):
  1. **Ambient Backdrop (`z = 0`)**: Translates upward gently at `0.25f * scrollOffset` (capped `<= 48.dp`) while radial bloom fades `alpha: 1.0f -> 0.15f` so tracklists stay dark & readable below.
  2. **Foreground Artwork (`z = 1`)**: Translates upward at `0.35f * scrollOffset`, scales gently `1.0f -> 0.86f`, and fades `alpha: 1.0f -> 0.0f` between `45%` and `92%` scroll progress (cleanly vanishing *before* touching the status-bar top bar).
  3. **Hero Title (`z = 2`)**: Scrolls naturally at `1.0f` speed without artificial vertical bounce, fading `1.0f -> 0.0f` from `65%` to `95%` of its exit beneath the top bar zone.
  4. **Pinned Sticky Top Bar (`z = 10`)**: At `collapseProgress >= 0.88f` (`derivedStateOf` boolean crossfade, `120ms FastOutSlowInEasing`), frosted `#E618171A` fill + `CrimsonHairline` bottom rule + compact Title fade into view smoothly so hero text and bar title **never double-stack**.
- **Anti-Jitter Limit**: Zero scroll-driven font-size morphing animations, zero width jumps, zero rubber-band overscroll stretching on low-end GPUs.

#### 3. Artist Screen Motion
- **Hero & Palette Establish Identity**: Screen enters with `260ms` `detailEnterSpec`; backdrop palette warms over `400ms` (`rememberArtworkPalette`) as portrait/monogram stabilizes.
- **Restrained Section Entrance**: *Popular* tracks and the *Albums* shelf appear together as cohesive section containers (`sectionEntranceSpec`: `220ms` fade + `18.dp` vertical lift, `EaseOutCubic`). Individual rows inside `Popular` do **not** waterfall one-by-one.
- **Category Jump Pills**: Tapping a pill triggers immediate press feedback (`120ms` background tint morph `#201E22 -> #C2183A` + white text), followed by bounded `LazyListState.animateScrollToItem(targetIndex)` (clamped or instant jump if distance > 20 sections or reduced motion enabled).
- **Full Catalogue Expansion**: Tapping `"Show all N popular tracks"` or `"Complete Catalogue"` animates expansion smoothly via `animateContentSize(expandShort)` (`200ms`) + `fadeIn(160ms)`, smoothly pushing lower sections downward without sudden jumps.
- **Follow & Playback Feedback**: `Follow` uses `ArcluneFavoriteButton` burst + haptic click; Play / Shuffle confirm immediately without waiting for network prefetch spinners when playable items exist.

#### 4. Album Screen Motion
- **Gallery-First Establishment**: Album cover lands via shared-element spring (`~350ms`) or subtle anchored entrance (`0.94f -> 1.0f` scale + `fadeIn` over `260ms EaseOutCubic`), while `ArtworkPalette` radial bloom illuminates upper canvas (`400ms`).
- **Coordinated Tracklist Entry**: All visible `ReleaseTrackRow` items enter cleanly inside a single calm container reveal (`fadeIn(200ms EaseOutCubic)`)—zero staggered cascades across 12–24 rows so liner-note rhythm stays calm and scannable.
- **Multi-Disc & Section Expansion**: Paged `"Load remaining tracks"` appends new rows cleanly beneath existing items via `fadeIn(180ms)` while keeping scroll anchor stable; `"Read more"` liner notes & `"Other Editions"` appear cleanly without shifting active track scroll position.
- **Distinct Play, Shuffle & Save Feedback**:
  - **Play**: Classic Crimson pill (`0.96f` spring press, `PlayArrow -> Pause` `ArcluneCrossfadeIcon` `160ms` when playing current album).
  - **Shuffle**: Graphite pill (`0.96f` spring press + crisp `180ms` `0° -> 18° -> 0°` icon tilt + subtle click haptic).
  - **Save Album**: Squircle/circle button uses `0.82f -> 1.0f` `springBounce` + expanding `#C2183A` radial halo (`350ms FastOutSlowInEasing`) when toggled Saved (`BookmarkAdd` ↔ `BookmarkAdded`).

#### 5. Full Player Continuity & Zero-Delay Controls
- **Sheet-to-Destination Choreography**: Tapping Artist or Album in Full Player invokes synchronous target lookup, triggers `playerSheetState.collapse()` (`PLAYER_EXIT_MILLIS = 200ms`), and simultaneously pushes `Screen.ArtistDetail` / `Screen.AlbumDetail` (`detailEnter = 260ms`).
- **Continuous Playback Guarantee**: Neither sheet collapse nor screen transition interrupts `ArclunePlaybackService`, `QueueManager`, or ExoPlayer buffering; Mini-Player smoothly takes visual baton at the bottom gutter during the `200–260ms` handoff.
- **Instant Control Responsiveness**: Transport controls (Play/Pause, Skip, Seekbar, Back, Overflow) remain interactive on frame 0—no entrance transition locks hit-testing or forces users to wait `300ms` before tapping.
- **Shared Visual Identity**: Navigating to the *currently playing* Album reuses Full Player's warm `ArtworkPalette` values from memory (`LruCache(32)`), avoiding color flash from neutral Graphite to Crimson bloom.

#### 6. Micro-Interaction Specification Matrix

| Control / Event | Visual Feedback & Kinematics | Timing & Easing | Haptics / Reduced Motion |
|---|---|---|---|
| **Press & Release** (buttons, cards, links) | `Modifier.arclunePress(0.96f)` uniform downscale + subtle surface highlight; desktop/pointer `1.02f` hover (`150ms`) | Immediate press (~`60ms` down) → `springPress` release (~`120ms`) | Subtle haptic on CTA buttons; scale locked `1.0f` in reduced motion |
| **Play / Pause Toggle** | `ArcluneCrossfadeIcon` crossfade (`160ms` in / `120ms` out, `EaseOutCubic`, optional `1.5.dp` blur morph) + `0.92f -> 1.0f` beat; active track crimson bar fades in | `120ms–160ms EaseOutCubic` | Confirmation haptic (`LONG_PRESS` / subtle click); instant icon swap in reduced motion |
| **Shuffle Toggle / Action** | `0.96f` press + icon tilt `0° -> 18° -> 0°`; Shuffle pill toggles crimson outline/tint when album queue is active in Shuffle mode | `180ms EaseOutCubic` | Light tick haptic; tilt disabled in reduced motion |
| **Save Album / Follow Artist** | `scale.snapTo(0.82f)` → `springBounce` (`1.0f`) + circular crimson ring expansion (`0.4f -> 1.5f` radius, alpha `0.7f -> 0f`) | `350ms FastOutSlowInEasing` (ring) + `springBounce` (icon) | Crisp favorite haptic; instant icon fill toggle in reduced motion |
| **Track Row Selection** | Instant subtle `#1FC2183A` ripple wash across full `56.dp` row → playing row swaps track index/thumb indicator cleanly to `CrimsonAccentBright` bar + text tint | `120ms` highlight settle | Row height stays immutable (`>= 56.dp`); never animates height on select |
| **Category Jump Pill Selection** | Pill container fills `#C2183A` (`border` disappears), active text `#FFFFFF` (`120ms` color tween) + scroll container glides cleanly to section anchor | `120ms` pill + `<= 300ms` scroll | Snap pill & instant `scrollToItem` in reduced motion |
| **Navigation Push / Pop** | `slideInHorizontally(initialOffsetX = { +it / 4 }) + fadeIn` on push; reverse `slideOutHorizontally` on pop | `260ms` enter / `220ms` exit (`FastOutSlowInEasing`) | `tween(0)` instant screen swap |
| **Loading → Loaded / Error Recovery** | `1200ms` linear skeleton shimmer crossfades smoothly (`200ms`) into content; Retry icon rotates once (`360°`, `320ms EaseOutCubic`) on tap and fades inline error banner cleanly into loaded rows | `200ms` swap / `320ms` retry spin | Static `#28262B` surface during loading; instant replacement on load/retry |

---

### G.3 Motion Accessibility & Hardware Guardrails (Samsung Galaxy M21)

1. **`ReducedMotionPolicy` Parity**: Observe `LocalReducedMotion.current` (system `ANIMATOR_DURATION_SCALE == 0`) everywhere. When active:
   - Hero parallax factor locks strictly to `0f` (`translationY = 0f`, `scale = 1.0f`).
   - All screen/sheet transitions resolve via `ReducedMotionPolicy` to `tween(0)`.
   - All shimmers, icon morphs, tilt kicks, and Save bursts freeze to immediate deterministic state changes.
2. **Never Gate Information on Motion**: Track titles, Availability chips (`Preview`, `Metadata only`), Save/Follow states, and navigation targets are rendered immediately on layout with readable opacity; animations enrich spatial transitions rather than hiding UI before completion.
3. **Zero Coupling to 20 Hz Playback Ticks**: `PlayerPlaybackTick` (`currentPositionMs` every `50ms`) is strictly isolated inside `PlayerSeekBar` and `MiniPlayer` progress indicator. **Album tracks, Artist tracks, hero collapse, active row glow, and `ArtworkPalette` depend strictly on `currentSongId` and `isPlaying` booleans—never `currentPositionMs`**, guaranteeing zero per-tick recompositions during fling/scroll.
4. **Zero Idle / Continuous Loops**: Once `uiState` leaves `Loading`, **zero** `rememberInfiniteTransition` loops remain active on Artist or Album (no pulsing ambient halos, no animated gradient waves, no rotating vinyl borders).
5. **Single Backdrop & Zero List-Item Offscreen Blurs**: Only root layer `z = 0` paints atmospheric bloom/gradient once; `LazyColumn` / `LazyRow` cards and track rows use simple opaque/alpha fills and hardware-accelerated `graphicsLayer` transforms (avoiding `.blur()` and `CompositingStrategy.Offscreen` per list item to maintain `< 16.67ms/frame` on Mali-G72 MP3).

---

## H. Responsive Layout and Performance (Samsung M21 Hardware Class)

Target baseline: **Samsung Galaxy M21 (Exynos 9611, Mali-G72 MP3, 4/6 GB RAM, `minSdk = 26` → Android 11/12+/15)**, maintaining **60 FPS (`<= 16.67ms/frame`)**.

### H.1 Adaptive Breakpoints ([Theme.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Theme.kt) & [CollectionDetailComponents.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt))

| Viewport Profile | Hero Composition | Artwork Size | Gutter / Max Width | Text & Shelf Tuning |
|---|---|---|---|---|
| **Compact Phone (`360–412dp`)** | Centered Portrait Hero (`Column`) | Album `232–248.dp` square; Artist `300.dp` wide backdrop / `140.dp` crest | `20.dp` gutter / full width | Title max 2 lines (`26–28.sp`); 2 discography cards visible + 3rd peeking (`144.dp`) |
| **Large Phone (`600–839dp`)** | Centered or Split Hero | Album `180–216.dp`; Artist `140–156.dp` | `28.dp` gutter / `560.dp` centered column | 3+ shelf items visible comfortably |
| **Tablet (`>= 840dp`)** | **Split Horizontal Hero** (Cover Left, Metadata + Actions Right) | Album `216–240.dp`; Artist `168.dp` | `40.dp` gutter / `720.dp` centered column | Release footer switches to 2-column grid for metadata vs credits |
| **Landscape (`height < 500dp`)** | **Compact Split Hero** | Album `120–136.dp`; Artist `104.dp` | `20.dp` gutter | Collapses vertical padding so tracks start visible above the fold |

### H.2 GPU Fill-Rate & API 26–31 Blur Budget
1. **Single Atmospheric Backdrop Per Screen**: Pin ONE `AdaptiveAtmosphereBackdrop` at the root `Box` (behind `LazyColumn`), fading cleanly into solid `#121113` within the top `360.dp`. **Never** place `.blur()` or `CompositingStrategy.Offscreen` (`DstIn`) inside repeating `LazyColumn` / `LazyRow` items!
2. **OS-Aware Blur Guard**:
   - **Android 12+ (`API >= 31`)**: Safe to apply subtle hardware `RenderEffect` `.blur(18.dp)` on the single pinned hero backdrop (`ARTWORK_BACKGROUND_SIZE_PX = 480px`).
   - **Android 8.0–11 (`API 26–30`)**: **Do NOT run software `Modifier.blur(...)`** over large viewports; instead decode a `48×48` or `64×64` Coil thumbnail scaled to hero width + `ArtworkPalette` multi-stop vertical & radial gradient scrims (`zero` blur shader overhead, smooth visual equivalence).
3. **Scroll & Memory Discipline**:
   - Every `LazyColumn` and `LazyRow` item MUST specify deterministic `key` and `contentType` (`"hero"`, `"section_header"`, `"track_row"`, `"disc_header"`, `"discography_card"`, `"footer"`) so Compose recycles compositions instead of tearing down nodes.
   - Reuse Coil's existing resolution-tiered keys (`artworkMemoryCacheKey`: `240px` for track rows & shelf thumbs, `480px` backdrop, `1024px` Album hero cover) with `artworkPlaceholderMemoryCacheKey` for instant perceived load from cached thumbnails when entering Album Detail from Search/Home/Mini-Player.
   - **High-Frequency State Isolation**: Artist and Album track rows derive `isPlaying` strictly against `currentPlayingSongId == entrySongId` without reading `currentPositionMs` (`20Hz` seekbar ticks never touch `ArtistDetailScreen` or `AlbumDetailScreen`).

---

## I. Data Availability and UI Behavior Matrix

**Golden Rule**: Visual polish MUST NEVER rely on fabricated metadata. Every optional block checks real availability (`null` / empty checks) and collapses cleanly without empty boxes or fake placeholders.

### I.1 Artist Detail Section Matrix

| Artist Section | Required | Optional / Provider-Dependent | Verified Sources Today | Behavior When Unavailable |
|---|---|---|---|---|
| **Hero Portrait & Backdrop** | Artist `name` | `artworkUrl` (`iTunes` album cover fallback, `Audius` profile, `Jamendo` image), `isVerified` | Local derived covers, `ItunesCatalogAdapter`, `AudiusMusicProvider`, `JamendoMusicProvider` | Fall back to first album artwork, else refined monogram crest over `#4A0B17` Crimson radial glow; **hide** verified icon unless explicitly `true` |
| **Popular Tracks** | Non-empty track list OR albums | `durationMs`, `year`, `artworkUrl`, `Preview` vs `Streamable` vs `Local` | Local unified library + `iTunes`/`Audius`/`Jamendo` `getArtistTracksPage` | Show track availability badge (`Preview` if 30s only); if tracks endpoint fails, show localized Retry card while preserving Albums; if artist has 0 tracks cleanly, hide section |
| **Albums / Singles & EPs / Compilations** | Released items list | `collectionType` (`Album`, `Single`, `EP`, `Compilation`), `year`, `releaseDate`, `trackCount` | `ItunesCatalogAdapter` (`collectionType` & `releaseDate`), `Audius` (`is_album`), `Jamendo`, Local albums | Categorize conservatively using verified `collectionType` / release-edition classifier; omit any category with 0 entries |
| **Collaborations & Appearances** | Distinct secondary/featured artist credit | Guest `providerArtistId` / credit role | **Currently partial/limited** (local multi-artist strings; remote endpoints return primary-artist releases primarily) | **Omit section completely** when no verified secondary appearances exist |
| **Complete Track Catalogue** | Same as Popular + paged cursor | `tracksHasMore`, `tracksNextCursor` | Local `sortArtistSongs` + Phase 2F.3B `loadMoreTracks()` | Show `"Browse all N tracks"` only when total > Popular preview count or `tracksHasMore == true` |
| **Biography & Credits** | Provenance / Source label | Editorial `bio`, website link, CC license, active years from releases | **Bio: currently unsupported** on iTunes/Local (Audius `bio` & Jamendo `website`/`joindate` require DTO mapping if desired); genres on iTunes/Jamendo | **Never fabricate bio text.** Hide Biography sub-block completely if `bio.isNullOrBlank()`; show verified Genres, active album-year span, and provider attribution only |
| **Related Artists** | Related entity list | Similarity/provenance reason | `RelatedArtistsCapable` (**0 providers implemented currently**) | **Hide section cleanly** until a `RelatedArtistsCapable` provider supplies verified entries |

### I.2 Album Detail Section Matrix

| Album Section | Required | Optional / Provider-Dependent | Verified Sources Today | Behavior When Unavailable |
|---|---|---|---|---|
| **Album Cover Hero** | Album `title` | High-res `artworkUrl` / `artworkUri` | Local MediaStore/saved art, `iTunes`, `Audius`, `Jamendo`, `Archive.org`, `Musopen` | Render `#28262B` / `#4A0B17` centered disc monogram placeholder; never stretch pixelated small bitmaps |
| **Artist Identity Link** | Primary `artist` string | Canonical `artistId` route (`local` SHA-16, `arclune_cat:`, or `arclune_canon:`) | Phase A `CollectionDetailSupport` + `CatalogCollectionRoute` | If `"Unknown Artist"`, `"Various Artists"`, or unnavigable provider, render static `secondaryText` without click ripple or chevron |
| **Metadata Line** | `title`, track count (when > 0) | `releaseType` (`Album`/`Single`/`EP`), `year`/`releaseDate`, `totalDurationMs` | `CatalogAlbum` + local `Song` tags | Omit missing segments dynamically (`year == 0` → no dot/year; `totalDurationMs == 0` → omit runtime); never show `"0 tracks"` or `"Year 0"` |
| **Play / Shuffle / Save** | At least 1 playable track for Play/Shuffle | Album bookmark persistence (`SavedAlbum` Room entity in Phase C) | `PlaySongUseCase` (`PlaybackController`) | Disable Play/Shuffle gracefully if all tracks are `MetadataOnly`/`Unavailable` and display clear explanatory caption |
| **Ordered Tracklist & Discs** | Track `title` | `discNumber`, `trackNumber`, `artist` (guest), `durationMs`, `availability` | Local `(discNumber, trackNumber)` sorted in Phase A + remote track order | Use `"—"` if `trackNumber <= 0`; hide `Disc N` header unless >= 2 distinct positive `discNumber`s exist; display incomplete notice banner whenever `tracks.size < reportedTrackCount` |
| **Release Info & Credits Footer** | Source / Provider attribution | Exact `releaseDate`, `genres`, CC `licenseUrl`, label/copyright string | `CatalogAlbum` (`genres`, `releaseDate`) + track license URLs (`Jamendo`, `ArchiveOrg`, `Musopen`) | Render only non-blank fields; hide entire Credits subsection if only raw title/artist exist (already visible in hero) |
| **Alternative Editions** | Verified edition siblings | Distinct `CanonicalRelease` entries sharing normalized `(baseTitle, ownerArtist)` with differing `editionTag` | Local distinct album titles / search results | **Omit shelf cleanly** when no alternate edition is verified; **never** merge tracks across `(Standard)` and `(Deluxe)` |

---

## J. Implementation Blueprint (Mapped to Existing Architecture)

Visual execution maps cleanly into **Phases B, C, and D** from our roadmap without touching ExoPlayer or waiting on Phase G cross-provider matching:

### J.1 Mapping by Phase & Architectural Layer

| Phase | Target Scope | Modified Existing Files | New Files / Components | Data Contract Updates (UI/ViewModel Only — No Phase G Matching) |
|---|---|---|---|---|
| **Phase B: Immersive Artist Experience** | Screen + ViewModel + Categorization | [ArtistDetailScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/ArtistDetailScreen.kt), [ArtistDetailViewModel.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/ArtistDetailViewModel.kt), [CollectionDetailComponents.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/CollectionDetailComponents.kt) *(optionally map already-exposed Audius/Jamendo verified fields in DTOs if desired)* | `ui/components/catalog/ImmersiveCollectionHero.kt`, `DiscographyShelf.kt`, `CategoryJumpStrip.kt`, `ArtistTrackRow.kt`, `EditorialMetadataBlock.kt` | Extend `ArtistDetailContentState.Loaded` with categorized release lists (`albums`, `singlesAndEps`, `compilations`, `appearances`), `popularTracks`, `genres`, `bio: String?`, `verified: Boolean = false`, `relatedArtists` (empty cleanly until supported). Keep existing `albums` / `songs` compatibility accessors for existing tests. |
| **Phase C: Immersive Album Experience** | Screen + ViewModel + Saved Albums (Room v12) | [AlbumDetailScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/AlbumDetailScreen.kt), [AlbumDetailViewModel.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/library/AlbumDetailViewModel.kt), [ArcluneDatabase.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/data/db/ArcluneDatabase.kt) *(strictly additive Room table `SavedAlbumEntity` + `Migration` in Phase C, NOT now)*, `LibraryScreen`/`LibraryViewModel` | `ReleaseTrackRow.kt`, `DiscSectionHeader.kt`, `ui/library/AlbumActionsUseCase` | Extend `AlbumDetailContentState.Loaded` with `releaseEdition: ReleaseEdition`, `releaseDate: String?`, `genres: List<String>`, `isSavedAlbum: Boolean`, `discGroups`, `alternateEditions`, `licenseInfo`. *(If Follow Artist is persisted alongside Save Album in Phase B/C, group cleanly in one single DB version bump.)* |
| **Phase D: Full Player Integration** | Player info cards & visual cohesion | [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt) (`AboutArtistCard`, `AlbumContextCard`, `TrackCreditsCard`), [DirectionalMetadataHeader.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/components/DirectionalMetadataHeader.kt) | None required (refined composables inline or `PlayerBridgeCards.kt`) | Read `Song.metadataProvenance` (already populated by Phase A!) and `MainPlayerViewModel.collectionNavigationTargets` to render separated *Metadata* vs *Playback Source* rows and multi-credit chips without touching `PlaybackController` / `ArclunePlaybackService`. |

### J.2 Testing Requirements per Implementation Phase
- **Unit / ViewModel Tests**:
  - `ArtistDetailViewModelTest`: categorization (`Album` vs `Single`/`EP` vs `Compilation`), empty category omission, partial network failure keeping Popular/Albums usable, Phase 2F.3B `loadMoreAlbums`/`loadMoreTracks` appending cleanly without duplicating categories.
  - `AlbumDetailViewModelTest`: multi-disc grouping order, `incompleteTracklistNote` visibility (`tracks.size < trackCount`), Save Album persistence, distinct edition isolation (`Album` vs `Album (Deluxe)`), metadata omission (zero year/duration).
- **Compose Semantics / Robolectric Tests**:
  - Verify >= `48.dp` touch target bounds on Back, Play, Shuffle, Save, Track rows, Artist chip, Album cards.
  - Verify `ReducedMotionPolicy` disables shimmer/parallax animations (`tween(0)` / static state).
  - Verify Full Player card taps route cleanly via Phase A resolver without invoking `play`/`pause`/`seekTo` on `PlaybackController`.
- **Database Migration Tests (`Phase C`)**:
  - Room `MigrationTestHelper` validating `v11 -> v12` additive migration preserves all existing `saved_provider_tracks`, `favorites`, `playlists`, `downloads`, and `history`.
- **Real-Device Samsung M21 Verification (Post-Implementation)**:
  - `./gradlew testDebugUnitTest && ./gradlew assembleDebug` + `adb shell dumpsys gfxinfo com.arclune.redesigned` verifying `< 16.67ms` 90th/95th percentile frame times across scroll & hero collapse on Artist/Album.

---

## K. Acceptance Criteria (Testable Verification Gates)

Implementation is complete **only** when every criterion below passes verification:

1. **Artist Visual Quality & Completeness**:
   - Artist hero displays `ArtworkPalette` backdrop + artist portrait/monogram + `displayLarge`/`displayMedium` name with `>= 4.5:1` contrast on bright and dark imagery alike.
   - Popular tracks show max 5 rows initially (with Show more if `> 5`); Albums, Singles & EPs, Compilations, and Collaborations appear under distinct headers and **never render empty category sections**.
   - Progressive jump chips scroll to non-empty sections cleanly via `LazyListState`.
2. **Album Visual Quality & Uniqueness**:
   - Album screen uses square gallery cover (`>= 232.dp` portrait, split left on tablet/landscape), release metadata line (`TYPE · YEAR · COUNT · DURATION`), Play/Shuffle/Save row, **thumbnail-free** tabular-numbered `ReleaseTrackRow`s, and recessed release footer.
   - Tracks from `(Standard)`, `(Deluxe)`, and `(Remastered)` editions never combine into one `AlbumDetail` screen.
3. **Full Player Integration**:
   - Header artist, `AboutArtistCard`, `AlbumContextCard`, credits card, and Lyrics artist label navigate directly to canonical `ArtistDetail` / `AlbumDetail` for device songs, downloads, remote streams, and preview tracks with metadata IDs.
   - `TrackCreditsCard` displays *Playback Source* separately from *Metadata Source* whenever they differ.
4. **Consistent Navigation**:
   - All 12 navigation paths (Library, Search, Discover, Home, Activity, Full Player → Artist/Album) open identical `ArtistDetailScreen` / `AlbumDetailScreen` layouts via `CatalogCollectionRoute`; back button returns accurately up multi-step chains (`Library → Album → Artist → Album → Library`).
5. **Loading, Empty & Error States**:
   - Initial load shows geometry-matched `CollectionDetailSkeleton` shimmer (static under Reduced Motion); invalid tokens render recoverable error UI with Back navigation; partial section errors on Artist allow retrying only the failed section without wiping already-loaded releases/tracks.
6. **Missing Metadata**:
   - Absent biography, `isVerified == false`, empty `RelatedArtistsCapable`, `year == 0`, and `durationMs == 0` omit their respective fields cleanly—zero `"N/A"`, zero `"0 tracks"`, zero fabricated bios or listener metrics.
   - `tracks.size < reportedTrackCount` displays the exact partial-tracklist notice and Load More control when paged.
7. **Multi-Disc Albums**:
   - Albums with `>= 2` distinct positive `discNumber`s sort strictly `(discNumber, trackNumber)` and render `Disc 1`, `Disc 2` chapter headers with per-disc track counts; single-disc (`discNumber <= 1`) albums suppress disc headers cleanly.
8. **Playback Continuity**:
   - Navigating `Full Player → ArtistDetail → AlbumDetail` never calls `play`, `playQueue`, `pause`, or `seekTo`, preserves active queue index and playback position, and docks `MiniPlayer` cleanly below detail content.
9. **Motion Fidelity & Reduced Motion**:
   - Artist & Album hero collapse executes smoothly via `graphicsLayer` + `derivedStateOf` with zero sticky-title double-overlap; shared artwork transitions preserve Coil memory cache without flash; Play/Shuffle/Save/Follow/Jump pills produce specified feedback cleanly.
   - With `Settings.Global.ANIMATOR_DURATION_SCALE = 0` (`LocalReducedMotion.current == true`), all screen transitions, shared artwork springs, hero parallax (`0f`), crossfades, tilt kicks, press scales, and loading shimmers collapse to `tween(0)` / static states with zero infinite loops.
10. **Samsung M21 Performance & 20 Hz Ticker Isolation**:
    - Screen uses `<= 1` pinned root atmospheric backdrop; zero `.blur()` or `CompositingStrategy.Offscreen` inside scrolling track/card items; `< 16.67ms` frame time maintained during rapid fling and hero collapse; Album/Artist rows, hero collapse, and `ArtworkPalette` trigger **zero recompositions** on 20 Hz `currentPositionMs` playback ticks.
11. **Accessibility & Touch Targets**:
    - Every clickable control (Back, Play, Shuffle, Save, Jump chips, Artist/Album links, `MoreVert`, track rows) satisfies `>= 48.dp × 48.dp` minimum touch area and exposes clear TalkBack semantics (`"Track 1, Title, Duration, Preview"`).

---

## Visual Deliverables — Wireframes & Architecture Diagrams

### Diagram 1: Artist Screen — Initial Viewport (`360–412dp` Portrait)
```text
┌────────────────────────────────────────────────────────┐
│ [ ← ]   (transparent overlay at scroll = 0)     [ ⋮ ]  │  56dp + status bar
│                                                        │
│        ░░░░░░  ARTWORK / CRIMSON RADIAL GLOW  ░░░░░░    │
│                 ┌──────────────────┐                   │  140dp Portrait Crest
│                 │   (  Portrait )  │                   │  (or 300dp wide bleed
│                 │     or Crest     │                   │   scrimmed hero)
│                 └──────────────────┘                   │
│   #121113 vertical scrim fade ensuring >=4.5:1 contrast │
│   KAAVISH                                         ✓    │  displayLarge 34sp (✓ iff verified)
│   Pop · Acoustic · Apple Music                         │  labelMedium secondaryText
│                                                        │
│   [ ▶  Play       ]  [ 🔀 Shuffle   ]  [ ♡ Follow ]    │  48dp Crimson / Graphite + 48dp icon
│   ──────────────────────────────────────────────────   │
│   (Popular)  (Albums)  (Singles & EPs)  (All Songs)    │  34dp jump pills (conditional >=2)
│                                                        │
│   POPULAR                                              │  headlineSmall + CrimsonHairline
│   ──────────────────────────────────────────────────   │
│    1   [art]  Faasle                       [Prev]  ⋮   │  56dp ArtistTrackRow (5 visible)
│               Gunkali · 2020 · 04:36                   │
│    2   [art]  Nindiya Re                           ⋮   │
│               Single · 2018 · 05:12                    │
│    3   [art]  Dekho                                ⋮   │
│    4   [art]  Tere Pyaar Mein              [Prev]  ⋮   │
│    5   [art]  Moray Saiyaan                        ⋮   │
│        Show all 10 popular tracks ›                    │  progressive disclosure link
└────────────────────────────────────────────────────────┘
```

### Diagram 2: Artist Screen — Discography & Lower Content
```text
┌────────────────────────────────────────────────────────┐
│ [ ← ]  Kaavish  (frosted #E618171A + hairline)  [ ⋮ ]  │  Pinned collapsed top bar
├────────────────────────────────────────────────────────┤
│   ALBUMS                                            4  │  CollectionDetailSectionHeader
│   ──────────────────────────────────────────────────   │
│   ┌──────────────┐  ┌──────────────┐  ┌──────────────┐ │
│   │              │  │              │  │              │ │  144dp borderless square tiles
│   │  Cover Art   │  │  Cover Art   │  │  Cover Art   │ │  (12dp radius + ArtworkPalette)
│   └──────────────┘  └──────────────┘  └──────────────┘ │
│   Gunkali           Semiternal Live   Early Works      │  2-line title + Year · Edition
│   2020 · Album      2022 · Live       2014 · Album     │
│                                                        │
│   SINGLES & EPs                                     6  │
│   ──────────────────────────────────────────────────   │
│   ┌──────────────┐  ┌──────────────┐  ┌──────────────┐ │
│   │   Single 1   │  │     EP 1     │  │  + Load more │ │  LazyRow horizontal shelf
│   └──────────────┘  └──────────────┘  └──────────────┘ │
│                                                        │
│   (COMPILATIONS / APPEARANCES — omitted cleanly if 0)  │
│                                                        │
│   ┌──────────────────────────────────────────────────┐ │
│   │ Complete Catalogue                               │ │  Subtle recessed #18171A band
│   │ 34 tracks loaded · Tap to browse all tracks    › │ │  Expands paged track catalogue
│   └──────────────────────────────────────────────────┘ │
│                                                        │
│   ABOUT & CREDITS   (recessed #18171A editorial block) │
│   Catalogue span: 2014 – 2024                          │  Strictly verified fields only
│   Genres: Pop · Acoustic · Classical Fusion            │  (Bio block shown iff non-blank)
│   Source: Apple Music · Unified Library                │
│                                                        │
│   (RELATED ARTISTS — rendered ONLY when provider feeds)│
│                                                        │
│  [ mini art ] Current Playing Track       ⏮  ▶  ⏭     │  Docked MiniPlayer (above nav bar)
└────────────────────────────────────────────────────────┘
```

### Diagram 3: Album Screen — Initial Viewport (`360–412dp` Portrait vs Landscape Split)
```text
Portrait (<600dp):                                       Tablet / Landscape (>=600dp or split):
┌────────────────────────────────────────────────────┐   ┌────────────────────────────────────────────┐
│ [ ← ]      (transparent over hero)          [ ⋮ ]  │   │ [ ← ]                                [ ⋮ ] │
│        ░░░ ArtworkPalette Ambient Bloom ░░░        │   │  ┌─────────────┐  GUNKALI                  │
│             ┌────────────────────────┐             │   │  │   Square    │  [○] Kaavish            ›  │
│             │                        │             │   │  │   Cover     │  ALBUM · 2020 · 10 · 44m   │
│             │   240–260dp Gallery    │             │   │  │   180–216dp │                            │
│             │     Square Cover       │             │   │  └─────────────┘  [▶ Play] [🔀] [🔖 Save]  │
│             │    (16dp + shadow)     │             │   ├────────────────────────────────────────────┤
│             └────────────────────────┘             │   │  01  Intro                         02:14 ⋮ │
│                                                    │   │  02  Faasle  feat. Guest           04:36 ⋮ │
│                Gunkali (Deluxe)                    │   └────────────────────────────────────────────┘
│                 [○] Kaavish  ›                     │   48dp tappable Artist credit link
│         DELUXE · 2020 · 14 tracks · 54 min         │   labelMedium tabular summary
│                                                    │
│       [ ▶ Play ]   [ 🔀 Shuffle ]   [ 🔖 Save ]    │   Primary Play + Secondary Shuffle + Save
│   ┄┄ Showing 12 of 14 tracks · 30s previews ┄┄     │   (Conditional notice banner ONLY if partial/prev)
├────────────────────────────────────────────────────┤
│   01   Intro                              02:14  ⋮ │   ReleaseTrackRow (NO redundant row art)
│   02   Faasle  (feat. Guest Artist)       04:36  ⋮ │   active track highlighted CrimsonAccentBright
└────────────────────────────────────────────────────┘
```

### Diagram 4: Album Screen — Multi-Disc Tracklist & Lower Release Footer
```text
┌────────────────────────────────────────────────────────┐
│ [ ← ]  Gunkali (Deluxe)  (frosted #E618171A)    [ ⋮ ]  │  Sticky collapsed header
├────────────────────────────────────────────────────────┤
│   💿  Disc 1                                7 tracks   │  DiscSectionHeader
│   ──────────────────────────────────────────────────   │
│    1   Overture                           03:10  ⋮     │
│    2   Bachpan                            04:48  ⋮     │
│        feat. Collaborator                  [Preview]   │  shown ONLY if differs from album artist
│   ...                                                  │
│                                                        │
│   💿  Disc 2                                7 tracks   │  Deterministic (discNumber, trackNumber) order
│   ──────────────────────────────────────────────────   │
│    1   Unplugged Session (Live)           05:02  ⋮     │
│   ...                                                  │
│   [ Load remaining tracks ]                            │  (Audius / paged sources when hasMoreTracks)
│                                                        │
│   RELEASE INFORMATION         (recessed #18171A block) │
│   Released: November 14, 2020                          │
│   Edition: Deluxe Edition · 14 tracks · 54 min 18 sec  │
│   Genres: Pop · Acoustic                               │
│   Metadata: Apple Music · 12 downloaded on device      │
│                                                        │
│   OTHER EDITIONS                                       │  (Rendered ONLY if distinct editions verified)
│   ┌──────────────┐  ┌──────────────┐                   │
│   │  Cover Art   │  │  Cover Art   │                   │  120dp cards (never merged into current LP)
│   └──────────────┘  └──────────────┘                   │
│   Gunkali           Gunkali (Remaster)                 │
│   2020 · Standard   2024 · Remastered                  │
└────────────────────────────────────────────────────────┘
```

### Diagram 5: Full Player — Metadata & Canonical Artist/Album Information Area
```text
┌────────────────────────────────────────────────────────┐
│              [ Hero Artwork & Controls ]               │  Locked benchmark canvas (top viewport)
│   Gunkali (Remastered)                             ♡   │  21sp Bold (Title)
│   Kaavish  ›                 (48dp clickable row)  ⋮   │  DirectionalMetadataHeader -> ArtistDetail
│   ───●──────────────────────────────────────────────   │  20Hz isolated seekbar
│              ⏮        ( ▶ / ⏸ )        ⏭               │
│                 [ Lyrics ]  [ Queue ]                  │
├═══════════════════ Scroll Below Fold ══════════════════┤
│                                                        │
│  ┌──────────────────────────────────────────────────┐  │  Elevated Artist Bridge Card (#201E22)
│  │  ( ○ )   Kaavish                              ›  │  │  Tapping collapses sheet cleanly
│  │          View artist discography & tracks        │  │  without interrupting ExoPlayer
│  └──────────────────────────────────────────────────┘  │
│                                                        │
│  ┌──────────────────────────────────────────────────┐  │  Elevated Album Bridge Card (#201E22)
│  │  [art]   FROM THE RELEASE                        │  │
│  │          Gunkali (Remastered) · 2020          ›  │  │  -> Canonical AlbumDetail
│  └──────────────────────────────────────────────────┘  │
│                                                        │
│  [ Horizontal Similar / Queue Recommendations ]        │
│                                                        │
│  TRACK CREDITS & PROVENANCE         (Recessed well)    │
│  Primary Artist       Kaavish (tappable link)          │  Phase A CatalogProvenance separation:
│  Release              Gunkali (Remastered) (link)      │  Canonical display metadata preserved
│  Metadata Source      Apple Music                      │  independently from stream provider!
│  Playback Source      JioSaavn Stream (or On Device)   │
│  Release Year         2020   ·   Duration   04:36      │
└────────────────────────────────────────────────────────┘
```

### Diagram 6: Unified Artist & Album Navigation Flow (All Entry Points)
```mermaid
flowchart LR
    Lib["Library\n(Albums / Artists / Songs)"]
    Search["Search\n(Local + Remote Cards)"]
    Discover["Discover\n(Results + Track Details)"]
    Home["Home\n(Albums / Artists / Spotlight)"]
    Activity["Activity\n(Top Artists Podium)"]
    Player["Full Player\n(Header / Bridge Cards / Credits / Lyrics)"]

    Resolver["Shared Route Resolver\n(CatalogCollectionRoute + CollectionDetailSupport)"]

    ArtistDest["Canonical ArtistDetailScreen\n(Shared Immersive Artist Experience)"]
    AlbumDest["Canonical AlbumDetailScreen\n(Shared Immersive Album Experience)"]
    SearchFallback["Search Fallback\n(Only when no collection ID exists & name valid)"]
    NoOp["Inert / Unavailable\n(Placeholder or Unsupported Provider)"]

    Lib -->|"artist_<hex16> / album_<hex16>"| Resolver
    Search -->|"local ID or arclune_cat:"| Resolver
    Discover -->|"local ID or provenance metadata ID"| Resolver
    Home -->|"local ID, Spotlight or arclune_cat:"| Resolver
    Activity -->|"resolveArtistDetailId(topArtist)"| Resolver
    Player -->|"resolvePlayerCollectionTargets(song, library)"| Resolver

    Resolver -->|"Local, RemoteArtist, or CanonicalArtist\n(tries remote + falls back local offline)"| ArtistDest
    Resolver -->|"Local, RemoteAlbum, or CanonicalAlbum\n(tries remote + falls back local offline)"| AlbumDest
    Resolver -->|"Missing collection ID & non-placeholder name"| SearchFallback
    Resolver -->|"Blank / Unknown / Unsupported provider"| NoOp

    ArtistDest <-->|"Release Card tap / Owner Artist chip"| AlbumDest
```

---

## Motion Visual Deliverables — Timelines & State Choreography (M1–M6)

### Motion Deliverable M1: Artist Hero Collapse Sequence (`0% -> 100%` Scroll Progress)

```text
Scroll Range: 0.dp ─────────────────── 100.dp ────────────────── 180.dp ─────────────── 220.dp+
Progress (p): 0.00                     0.45                      0.82                   1.00
              │                        │                         │                      │
Backdrop Bloom│ alpha = 1.0f           │ 0.62f (lags 0.25x)      │ 0.28f                │ 0.15f settle
Portrait Crest│ scale 1.0f, alpha 1.0f │ scale 0.94f, lag 0.35x  │ scale 0.88f, α 0.18f │ alpha 0.0f (hidden)
Artist Title  │ alpha 1.0f (scrolls 1x)│ scrolling toward header │ alpha 0.25f fade-out │ alpha 0.0f (cleared)
Sticky TopBar │ transparent (0% tint)  │ transparent             │ bar crossfade starts │ #E618171A + Title + Hairline
Jump Pills    │ pinned below CTA row   │ rises smoothly w/ flow  │ docks below StickyBar│ cleanly anchored for tap

Timing & Curves:
- Scroll response: Immediate per-frame inside graphicsLayer {} (0 recompositions)
- Sticky TopBar crossfade (p >= 0.88f derivedStateOf): 120ms FastOutSlowInEasing (0ms if Reduced Motion)
- Zero simultaneous display of Hero Display Title and Sticky Bar Title (overlap guard at p = 0.82..0.88)
```

### Motion Deliverable M2: Album Hero Collapse Sequence (Portrait & Split Contrast)

```text
Portrait Hero Scroll: 0.dp ────────── 115.dp ─────────── 205.dp ────────── 245.dp+
Progress (p):         0.00            0.47               0.84              1.00
                      │               │                  │                 │
Ambient Palette Wash  │ 1.0f glow     │ 0.55f (0.25x lag)│ 0.22f           │ 0.12f graphite base
Square Gallery Cover  │ 1.0f, r=16dp  │ 0.93f, lag 0.35x │ 0.87f, α 0.14f  │ 0.86f, α 0.0f
Album Title & Artist  │ crisp center  │ approaches bar   │ α 1.0->0.0 fade │ hidden cleanly
Sticky Bar (#E618171A)│ transparent   │ transparent      │ fades in 120ms  │ pinned: [←] Album Title [⋮]
Play / Shuffle / Save │ full row vis  │ glides upward    │ crosses fold    │ scrolls naturally above disc 1

Tablet / Landscape Split (>= 600dp):
- Left column (Artwork + Play/Shuffle/Save) remains pinned in split pane while right-pane tracklist scrolls cleanly;
  top bar stays minimal without redundant artwork fade so gallery cover anchors the entire session.
```

### Motion Deliverable M3: Artist ↔ Album Transitions (Shared Artwork & Cross-Route Flow)

```text
Time (ms):   0ms              60ms                  200ms               260ms              350ms
             │                │                     │                   │                  │
Action:      Tap Album Card   NavHost starts push   Old hero settles    Detail settled     Artwork spring finishes
Origin Card: arclunePress     sharedElement key     (stays cached in    N/A                N/A
(Artist)     (0.96f spring)   hands off cover URI   Coil MemoryCache)
Target Dest: Allocated off-   slideIn(+25% -> 0)    Tracklist block     All controls       PlayerArtworkBoundsTransform
(Album)      main Palette     + fadeIn(FastOutSlow) fades in (200ms)    100% interactive   (MediumBouncy/Low) locks 16dp cover
                                                                                           Ambient Palette finishes (400ms)

Reverse (Album → Artist Owner Chip):
- Identical timeline in reverse; if Album artwork differs from Artist portrait URI, sharedElement is skipped cleanly
  and replaced by 260ms detailEnterSpec + 400ms ArtworkPalette crossfade (never stretching wrong image).
- Back Stack: Hardware/TopBar Back triggers detailExit (220ms FastOutSlowInEasing) restoring exact scroll index on Artist/Album.
```

### Motion Deliverable M4: Full Player → Artist / Album Transitions (Audio Continuity Track)

```text
Time (ms):     0ms                100ms                 200ms              260ms              400ms
               │                  │                     │                  │                  │
ExoPlayer /    PLAYING UNCHANGED  ───────────────────>  PLAYING UNCHANGED  ────────────────>  PLAYING (Zero stall!)
QueueManager   (0 pauses/seeks)                         (20Hz tick detached from detail UI)

Player Sheet:  User taps Artist/  Collapsing downward   Sheet collapsed    Docked cleanly as  MiniPlayer active at bottom
(UnifiedSheet) Album bridge link  (PLAYER_EXIT=200ms)   (MiniPlayer shows) MiniPlayer bar     above system nav bar

Destination:   Sync target lookup detailEnter (260ms,   Slide & fade-in    Detail screen 100% Warm Palette from Player
(Artist/Album) (resolvePlayer...  FastOutSlowInEasing)  mid-flight         interactive        stays anchored on Album (400ms)
                no network block)

Reduced Motion Path (isReducedMotion == true):
0ms: Sheet snaps collapsed (0ms) + NavHost swaps to ArtistDetail/AlbumDetail (0ms) + MiniPlayer visible immediately.
```

### Motion Deliverable M5: Track-Row Interaction States (`ArtistTrackRow` & `ReleaseTrackRow`)

```mermaid
stateDiagram-v2
    [*] --> Idle: Layout settled (height >= 56.dp, immutable)
    Idle --> Pressed: Touch down (arclunePress 0.985f row subtle feedback, 60ms)
    Pressed --> Idle: Touch cancel / drag scroll starts
    Pressed --> SelectedStarting: Tap release (Crimson highlight wash 120ms, PlaybackController starts track/queue)
    SelectedStarting --> ActivePlaying: currentSongId == row.id && isPlaying (Index/Thumb -> Crimson bar + bright accent text, 160ms fade)
    ActivePlaying --> ActivePaused: Playback paused (!isPlaying, static Crimson bar accent preserved)
    ActivePaused --> ActivePlaying: Resume tapped
    ActivePlaying --> Idle: Another track becomes currentSongId
    Idle --> PreviewRestricted: isPreviewOnly == true (Renders subtle "Preview" badge immediately, no motion dependency)
    Idle --> UnavailableMuted: !canPlay (Muted text 0.55f alpha, zero press scale; Overflow allows Song Info)
```

### Motion Deliverable M6: Play, Shuffle, Save & Follow Interaction States

| Control | State Sequence & Transition Spec | Visual Result | Duration & Easing |
|---|---|---|---|
| **Play CTA** | `Idle (Crimson #C2183A)` → `Pressed (scale 0.96f)` → `PlayingActive` (on active collection match) | Pill scales smoothly via `springPress`; leading icon morphs `PlayArrow ↔ Pause` (`ArcluneCrossfadeIcon`) | ~`120ms` press release + `160ms EaseOutCubic` icon crossfade |
| **Shuffle CTA** | `Idle (Graphite #201E22)` → `Pressed (scale 0.96f)` → `TriggerKick` → `Settled / ShuffleActive` | Surface presses cleanly while shuffle glyph performs crisp `0° -> +18° -> 0°` directional tilt + subtle crimson border tint if Shuffle stays active | `180ms EaseOutCubic` tilt + `120ms` border color tween |
| **Save Album / Follow Artist** | `Unsaved (Outline)` → `Downscale snapTo(0.82f)` → `BurstActive` → `Saved (Filled CrimsonAccent)` | Icon bounces `0.82f -> 1.0f` (`springBounce`, `MediumBouncy/Low`) while `#C2183A` ring expands radially `0.4f -> 1.5f` radius fading `0.7f -> 0f` alpha; toggles icon cleanly back `200ms` on unsave | `350ms FastOutSlowInEasing` burst + `springBounce` pop (`0ms` snap in Reduced Motion) |

---

## Pre-Finish Verification Checklist
- [x] Sections A through K are present and internally consistent with Phase A identity/provenance foundations.
- [x] Motion & Animation System (Section G) defines short/medium/long durations, easings, springs, scroll collapse limits, shared artwork keys, 6 required motion experiences, 8 micro-interactions, Reduced Motion parity, Samsung M21 GPU limits, and 20 Hz ticker decoupling.
- [x] All 12 entry-point navigation paths resolve into single shared Artist & Album destinations without Search overriding valid routes.
- [x] Zero unavailable metadata fabrication rules defined across every Artist, Album, and Player table.
- [x] Distinct Album edition preservation and multi-disc grouping specified cleanly.
- [x] All 6 structural diagrams + all 6 required motion deliverables (M1–M6) included.
- [x] Zero source code, Gradle, database, navigation, playback, or `.env` modifications made.
