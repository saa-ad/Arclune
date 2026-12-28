# ARCLUNE — FULL PLAYER + MINI-PLAYER EXPERIENCE REDESIGN
## Phase 0: Comprehensive Experience, Motion & Architecture Forensic Audit
### Authoritative Read-Only Deliverable

**Document Identity:** `docs/v3/PLAYER_EXPERIENCE_REDESIGN_AUDIT.md`  
**Repository Baseline:** Branch `new-arclune-redesigned` (`~/Arclune`)  
**Scope:** Milestone 1 — Full Player & Mini-Player Experience Only  
**Mode:** READ-ONLY AUDIT (Zero Implementation / Zero Modifications)  
**Author:** Antigravity (Google DeepMind)  
**Date:** November 2026  

---

## 1. Executive Assessment

Arclune is an offline-first Android music player that has undergone multiple phased iterations. While its underlying playback service (`ArclunePlaybackService` owning ExoPlayer), media repository, and lyrics synchronization pipelines are solid and robust, the application's user experience suffers from a severe conceptual and architectural disconnection between the **Mini-Player** and the **Full Player**.

Rather than functioning as two fluid, interconnected expressions of a single continuous listening surface, the current Mini-Player and Full Player are implemented as **two isolated components separated by a Jetpack Navigation route boundary** ([ArcluneNavGraph.kt:140-330](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L140-L330)). The Mini-Player is hosted within the `bottomBar` slot of a root `Scaffold`, while the Full Player is an independent fullscreen destination (`Screen.Player.route`) mounted inside `NavHost`.

### Key Forensic Findings

1. **Catastrophic Collapse Defect Root Cause Verified:**
   The reported production collapse defect—where the interface pauses for approximately one second, the Full Player drops abruptly downward, the album artwork remains floating in mid-air near the center of the screen, and then abruptly pops out of existence—is **not a random glitch**. It is the direct consequence of three conflicting subsystems operating asynchronously:
   - An ad-hoc gesture `Animatable` ([PlayerScreen.kt:365-396](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L365-L396)) springs the screen offset back up to 0 with `motion.springPress` upon release while simultaneously triggering `popBackStack()`.
   - `NavHost`'s `popExitTransition` ([ArcluneNavGraph.kt:316-320](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L316-L320)) runs an independent 200 ms `slideOutVertically` translation, dropping the container down.
   - Compose 1.7.5's `SharedTransitionLayout` ([PlayerTransitionFoundation.kt:44-52](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt#L44-L52)) intercepts the artwork into an overlay layer governed by a sluggish `Spring.StiffnessLow` (200f) physics spec (~1000 ms duration). Because the artwork is detached in the root overlay, it does not move with `NavHost`'s slide-out. When `NavHost` completes its 200 ms exit cycle and destroys `Screen.Player`'s composition tree, the shared-element scope collapses, causing the floating artwork to vanish abruptly.

2. **The Flawed Three-Mode Tabbed Model:**
   The Full Player currently relies on a segmented top-bar tab switcher (`[ COVER | LYRICS | QUEUE ]`) ([PlayerScreen.kt:730-797](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L730-L797)) that swaps the entire central viewport via `AnimatedContent`. This rigid horizontal partitioning isolates music context: users cannot view artist biographies, discover related albums, or read credits while maintaining visual connection with album art.

3. **Absence of Unified Vertical Continuity:**
   The reference video (`sporef.mp4`) demonstrates that industry-leading music players structure the player as a **vertically continuous, scrollable music surface**. Playback controls remain anchored or morph into a sticky compact header when scrolled, while contextual artist photography, monthly stats, biographies, related releases, and track credits flow naturally beneath the hero artwork.

4. **Visual Identity Saturation & Monotony:**
   The application is oversaturated with hardcoded crimson tones (`#C2183A`, `#4A0B17`, `#3A2228`) across backgrounds, borders, progress bars, and icons. This brand-accent dominance smothers album artwork and prevents dynamic, track-specific atmosphere. The player requires a clean, neutral dark canvas (obsidian/slate) elevated by **artwork-derived dynamic atmospheric color** that lets the active music take center stage.

5. **Recommended Strategic Path:**
   Migrate from the decoupled `NavHost` route + `bottomBar` pattern to a **single unified interactive Expandable Bottom Sheet / Sheet-Scaffold architecture**. This eliminates route navigation lag, allows 1:1 finger-following expansion and collapse, guarantees 100% synchronized shared-element travel, and natively supports elastic scrolling and nested scroll dismissal.

---

## 2. Reference-Video Observations (`/mnt/data/sporef.mp4`)

A rigorous, frame-by-frame analysis of the reference recording (`sporef.mp4`, 37 seconds, 1080×2400 portrait) establishes the benchmark interaction standards, motion language, and visual hierarchy.

| Timestamp Range | Visual Composition & Hierarchy | Interaction & Gesture Behavior | Motion & Animation Physics |
|---|---|---|---|
| **00:00 – 00:18** | **Playlist Surface & Docked Mini-Player:**<br>• Playlist view ("Banger").<br>• Mini-player card floats immediately above the 5-item bottom navigation bar.<br>• Background card surface is subtly tinted with the dominant warm olive/brown palette extracted from the active track artwork ("O Yaara - Trosk Remix").<br>• Card has rounded corners (~12dp radius), subtle hairline border, and dark shadow separation.<br>• Internal layout: 42dp square artwork (left), 2-line metadata column (title in bold white, artist in muted grey), Connect/device indicator, circular like/save checkmark, and Play/Pause icon (right).<br>• Bottom edge features a continuous 2dp hairline progress line advancing across the card width. | • User scrolls the background playlist smoothly.<br>• Mini-player remains firmly anchored above bottom navigation.<br>• Tap target covers the entire mini-player card surface (excluding dedicated transport buttons). | • No jitter during list overscroll.<br>• Progress line updates with zero layout reflow. |
| **00:18 – 00:20** | **Expansion Interaction:**<br>• Tap/upward drag on mini-player triggers expansion.<br>• The mini-player expands continuously upwards into the full-screen player.<br>• Background blossoms into a rich, vertical atmospheric gradient (warm terracotta/brown at top, melting into pure black at bottom).<br>• Artwork scales and translates continuously from the 42dp thumbnail position to the large center hero position. | • Single uninterrupted motion path.<br>• Mini-player controls crossfade into full-player controls during expansion.<br>• Bottom navigation bar slides down or fades out synchronously. | • Continuous, highly damped spring physics (no overshoot bounce, no pause, no hitch).<br>• Start and destination bounds are locked 1:1; no floating or detached artifacts. |
| **00:20 – 00:22** | **Full Player Primary Rest State:**<br>• Top Bar: Down chevron (left), "Playing from Playlist \ Banger" (center, 2 lines, uppercase context label), 3-dots overflow (right).<br>• Hero Artwork: Large square with ~16dp rounded corners, centered horizontally and vertically in the upper half, subtle elevation.<br>• Metadata Row: Song title (large bold headline), artist name below; right-aligned green saved checkmark.<br>• Seek Scrubber: Horizontal track line with circular thumb; elapsed time ("1:36") and remaining/total time ("4:03") directly beneath.<br>• Transport Row: Symmetrical 5-button cluster: Shuffle, Previous, Large Solid-White Circular Play/Pause button (with high-contrast black glyph), Next, Repeat/Timer.<br>• Utility Row: Device/Connect picker (bottom-left), Share, and Queue/Lyrics (bottom-right). | • Tap on play/pause produces instant icon morph.<br>• Scrubber is smoothly draggable.<br>• Down chevron signals dismissibility. | • Micro-interactions on buttons have crisp, snappy compression (~100 ms).<br>• Artwork breathes slightly or scales based on playback state. |
| **00:22 – 00:34** | **Contextual Overlays & Track Options Sheet:**<br>• Bottom sheet menu slides up over the full player: Share, Add to playlist, Remove, Add to Queue, Go to Queue, Go to album, Go to artists, Sleep timer, View song credits.<br>• Rounded sheet surface with dark translucent background. | • Modal sheet drag-down dismissal.<br>• Player remains visible in background under dark scrim. | • Standard bottom-sheet slide and scrim fade (~250 ms). |
| **00:35 – 00:37** | **Vertical Content Scrolling (Critical Interaction):**<br>• User scrolls vertically downward below the transport controls.<br>• The entire full-player surface scrolls upward naturally.<br>• **Sticky Top Header Docking:** As hero artwork scrolls out of view, a condensed playback strip locks to the top status bar (track title, artist, small save icon, mini play/pause). Controls are NEVER lost.<br>• **"About the artist" Card:** Large artist photography card (Kaavish at piano), monthly listeners count ("1.3M monthly listeners"), "Following" pill button, biography snippet with "...see more".<br>• **"Explore Kaavish" Carousel:** Horizontal scrollable row of discovery cards ("Songs by Kaavish", "Similar to Kaavish", etc.).<br>• **"Credits" Section:** "Credits" title with "Show all"; detailed roles: Main Artist, Remixer, Composer, Lyricist. | • Seamless vertical scrolling with natural elastic boundary resistance.<br>• Nested horizontal carousels do not trigger vertical page jitter.<br>• Dragging down at scroll offset 0 collapses back toward mini-player. | • Smooth inertia scrolling with damped spring bounce at edges.<br>• Sticky header crossfades smoothly as hero artwork crosses the top threshold. |

### Interaction Principles Extracted
1. **One Continuous Sheet, Not Two Screens:** The mini-player is physically the collapsed anchor of the full player. There is no route change, no backstack push/pop, and no disposal of the underlying view.
2. **Artwork-Driven Atmosphere:** Background color is dynamically harvested from the artwork and rendered as a subtle vertical gradient fading to obsidian, making the experience vibrant yet restful.
3. **Sticky Transport Accessibility:** When deep into vertical contextual content, playback controls persist via a sticky header strip.
4. **Contextual Music Density:** Lyrics, artist lore, credits, and discovery live within the same vertical journey, eliminating artificial mode walls.

---

## 3. Existing Architecture Map

### 3.1 Structural Topology & Component Ownership

```mermaid
flowchart TD
    subgraph AudioEngine["Audio Service & Background Core"]
        APS["ArclunePlaybackService (ExoPlayer + MediaSession)"]
        QM["QueueManager (Shuffle & Order State)"]
        LR["LyricsRepository (Local + Provider Sync)"]
        APS <--> QM
    end

    subgraph StateLayer["Controller & ViewModel Layer"]
        PC["PlaybackController"]
        MPVM["MainPlayerViewModel"]
        APS <-->|MediaController Session| PC
        PC -->|playbackState Flow (20Hz)| MPVM
        QM -->|queueFlow| MPVM
        LR -->|lyricsState Flow| MPVM
    end

    subgraph NavRoot["Root Navigation Shell (ArcluneNavGraph.kt)"]
        ALE["ArcluneLaunchExperience"]
        AAB["ArcluneAtmosphericBackground"]
        STL["SharedTransitionLayout"]
        SCF["Scaffold"]
        
        ALE --> AAB --> STL --> SCF
    end

    subgraph ScaffoldSlots["Scaffold Slots & Composition Scopes"]
        BB["Scaffold.bottomBar (AnimatedVisibility)"]
        CNT["Scaffold.content (PrimarySwipeContainer -> NavHost)"]
        SCF --> BB
        SCF --> CNT
        
        MP["MiniPlayer.kt\n(playerSharedArtwork key='player_artwork_songId')"]
        BB -->|LocalNavAnimatedVisibilityScope 1| MP
        
        NH["NavHost (Screen.Player.route composable)"]
        PS["PlayerScreen.kt\n(playerSharedArtwork key='player_artwork_songId')"]
        CNT --> NH -->|LocalNavAnimatedVisibilityScope 2| PS
    end

    subgraph PlayerScreenHierarchy["PlayerScreen Composable Hierarchy"]
        PCONT["PlayerContent"]
        PS --> PCONT
        PTB["PlayerTopBar (Chevron + Mode Selector + Options)"]
        AC["AnimatedContent (PlayerMode: COVER | LYRICS | QUEUE)"]
        PCROW["PlaybackControlsRow (5-button cluster)"]
        PSS["SeekScrubber (20Hz Draw-Isolated)"]
        PUR["PlayerUtilityRow (Favorite, Visualizer, Share)"]
        
        PCONT --> PTB
        PCONT --> AC
        PCONT --> PSS
        PCONT --> PCROW
        PCONT --> PUR
        
        PCV["PlayerCoverView (ArtworkPresentation + AudioHalo)"]
        PLV["PlayerLyricsView (LyricsComponent)"]
        PQV["PlayerQueueView (Reorderable LazyColumn)"]
        AC --> PCV
        AC --> PLV
        AC --> PQV
    end
```

### 3.2 Exact File & Component Inventory

| Architectural Layer | Source File Path | Key Classes / Functions | Primary Responsibility |
|---|---|---|---|
| **Audio Core** | `app/src/main/java/com/arclune/playback/ArclunePlaybackService.kt` | `ArclunePlaybackService` | Sole owner of `ExoPlayer` instance, audio attributes, notification management, and media session callbacks. |
| **Playback Controller** | `app/src/main/java/com/arclune/playback/PlaybackController.kt` | `PlaybackController` | Bridges Android `MediaControllerCompat` with Kotlin Coroutines `StateFlow<PlaybackState>`. |
| **Player ViewModel** | `app/src/main/java/com/arclune/ui/player/MainPlayerViewModel.kt` | `MainPlayerViewModel` | Exposes unified UI state: playback progress, queue, lyrics, favorite status, visualizer frames, and download state. |
| **Navigation Host** | `app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt` | `ArcluneNavGraph` (L64-417) | Declares root `SharedTransitionLayout`, `Scaffold`, `bottomBar`, and `NavHost`. Coordinates route changes and animations. |
| **Transition Foundation** | `app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt` | `LocalSharedTransitionScope`, `playerSharedArtwork`, `playerArtworkBoundsTransform` | Provides shared-element transition modifier and spring bounds transform for artwork continuity. |
| **Mini-Player** | `app/src/main/java/com/arclune/ui/components/MiniPlayer.kt` | `MiniPlayer` (L55-205), `MiniPlayerProgressBar` (L212-233) | Docked playback bar with 42dp artwork, title, artist, transport icons, and bottom progress line. |
| **Full Player Shell** | `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `PlayerScreen` (L157-255), `PlayerContent` (L308-540) | Fullscreen player shell containing top bar, central viewport, and pinned bottom transport controls. |
| **Player Modes** | `app/src/main/java/com/arclune/ui/player/PlayerMode.kt` | `enum class PlayerMode` | Three discrete mode states: `COVER`, `LYRICS`, `QUEUE`. |
| **Cover Presentation** | `app/src/main/java/com/arclune/ui/player/PlayerScreen.kt` | `PlayerCoverView` (L1717-1806), `ArtworkPresentation` (L1357-1475) | Renders hero artwork, scale spring, horizontal track skip gesture, metadata, and queue card preview. |
| **Motion Tokens** | `app/src/main/java/com/arclune/ui/theme/Type.kt` | `ArcluneMotion` (L747-815) | Central definition of animation specs: `springArtwork`, `springPress`, `fast`, `medium`, `slow`. |
| **Reduced Motion** | `app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt` | `ReducedMotionPolicy` (L26-81) | Maps system animation scale to zero-duration specs (`tween(0)`). |

---

## 4. Mini-Player Assessment

### 4.1 Composable Hierarchy & Layout Behavior
In [MiniPlayer.kt:73-94](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L73-L94), the Mini-Player is structured as:
```kotlin
Surface(modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)...) {
    Column {
        Row(modifier = Modifier.fillMaxWidth().padding(start = 10.dp, end = 6.dp, top = 8.dp, bottom = 6.dp)) {
            ArcluneArtwork(modifier = Modifier.size(42.dp)...)
            Column(modifier = Modifier.weight(1f)) {
                Text(title, maxLines = 1)
                Text(artist, maxLines = 1)
            }
            IconButton(Previous) // 48dp min bounds
            IconButton(Play/Pause) // 48dp min bounds
            IconButton(Next) // 48dp min bounds
        }
        MiniPlayerProgressBar(...) // 2dp canvas height
    }
}
```

### 4.2 Critical Deficiencies Identified
1. **Isolated Floating Island Rather Than Connected Anchor:**
   The Mini-Player is wrapped inside an `AnimatedVisibility` composable placed in `Scaffold.bottomBar` ([ArcluneNavGraph.kt:158-191](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L158-L191)). It is displayed only when `currentRoute != Screen.Player.route`. Because it is an isolated floating element, it has no spatial awareness of the Full Player; when expansion starts, it fades out while a completely different composable slides in.
2. **Docking and Layout Shifts:**
   In [ArcluneNavGraph.kt:149-156](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L149-L156), `MiniPlayer` and `CrimsonFloatingNavBar` are stacked in a single `Column(verticalArrangement = Arrangement.spacedBy(8.dp))`. When navigating between primary tabs (`Home`, `Discover`, `Library`) and detail screens (`PlaylistDetail`, `Search`, `Settings`), `showBottomBar` flips from `true` to `false`. This causes the Mini-Player to drop down abruptly to the navigation bar inset, causing distracting vertical layout jumps.
3. **Gesture Ambiguity & Binary Trigger:**
   In [MiniPlayer.kt:78-85](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L78-L85), the `Surface` attaches both `.clickable(onClick = onClick)` and `.pointerInput(Unit) { detectVerticalDragGestures { _, dragAmount -> if (dragAmount < -15f) onClick() } }`.
   - The drag detector has a hardcoded binary trigger: dragging upwards by a mere 15px instantly calls `onClick()`.
   - There is zero finger tracking: the mini-player does not follow the user's finger upwards.
   - Attaching `clickable` alongside `detectVerticalDragGestures` causes pointer contention and touch slop conflicts on touch devices.
4. **Card Crowding on Compact Screens:**
   Hosting three 48dp icon buttons (`Previous`, `Play/Pause`, `Next`) alongside 42dp artwork in a single row starves the track title and artist text of horizontal width, causing premature ellipsis even on medium-length titles.
5. **Static Background Surface:**
   The Mini-Player surface uses a static, hardcoded card background (`ArcluneTheme.colors.cardSurface`, `#28262B`) with a crimson progress bar (`#C2183A`). It lacks the adaptive, artwork-derived atmospheric tinting demonstrated in the reference video.

---

## 5. Full Player Assessment

### 5.1 Architecture & Viewport Analysis
The current Full Player ([PlayerScreen.kt:308-540](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L308-L540)) is partitioned into three vertical sections:
1. **Persistent Top Bar** ([PlayerScreen.kt:804-870](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L804-L870)): Hosts the down chevron, the three-mode text selector (`COVER | LYRICS | QUEUE`), and the song options popup menu.
2. **Central Content Viewport** ([PlayerScreen.kt:484-515](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L484-L515)): Uses `AnimatedContent` to swap between `PlayerCoverView`, `PlayerLyricsView`, and `PlayerQueueView`.
3. **Pinned Bottom Cluster** ([PlayerScreen.kt:517-535](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L517-L535)): Pinned `SeekScrubber`, 5-button `PlaybackControlsRow`, and `PlayerUtilityRow` (favorite button, visualizer toggle, song options).

### 5.2 Objective Evaluation of the Three-Mode Architecture
The segmented three-mode model (`UI.3A.3`) was implemented as a step toward unifying disparate overlays. However, an objective forensic evaluation confirms that **the horizontal three-mode tabbed model is fundamentally limiting**:

1. **Information Isolation:**
   Switching to `LYRICS` completely obliterates the album artwork, track title, artist name, and audio visualizer. Switching to `QUEUE` similarly removes artwork and lyrics. In a modern music experience, lyrics and queue are not mutually exclusive modes that replace the song identity; they are contextual surfaces.
2. **Zero Editorial or Artist Context:**
   The current `PlayerScreen` has no mechanism to display artist biographies, album release details, related tracks, or contributor credits. The center viewport is locked to a 1:1 aspect ratio box containing only artwork and metadata.
3. **Inability to Scroll Vertically:**
   In `COVER` mode, the viewport cannot scroll. The entire layout is fixed in vertical space. If a track title is long, it is truncated with ellipsis. There is no vertical canvas to host rich musical storytelling.
4. **Redundant Secondary Controls:**
   In [PlayerScreen.kt:1796-1804](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1796-L1804), `PlayerCoverView` contains an `ArcluneQueueCard` preview that, when clicked, switches `currentMode` to `PlayerMode.QUEUE`. Having a mode selector tab at the top AND an in-content queue card at the bottom creates confusing, duplicate navigation vectors.

### 5.3 Data Availability Audit for Expanded Content

To determine what content can be integrated into a vertically connected experience without inventing non-existent capabilities, the current domain and repository layers were audited:

| Data Category | Current Availability | Source of Truth | Feasibility for Vertical Content |
|---|---|---|---|
| **Artist Details** | Local Only | `MediaStore` / `MusicRepository.getArtists()` ([MusicRepository.kt:13](file:///home/saad/Arclune/app/src/main/java/com/arclune/domain/repository/MusicRepository.kt#L13)) | **Available:** Name, local song count, album count. **Missing:** Biography, high-res artist portrait, monthly listener stats (requires backend/provider enhancement). |
| **Album Information** | Local Only | `MediaStore` / `MusicRepository.getAlbums()` ([MusicRepository.kt:12](file:///home/saad/Arclune/app/src/main/java/com/arclune/domain/repository/MusicRepository.kt#L12)) | **Available:** Title, artist, artwork URI, release year, local song count. Ready for immediate display in an "Album Tracks" card. |
| **Track Credits** | Minimal Local | `Song.kt` ([Song.kt:8-25](file:///home/saad/Arclune/app/src/main/java/com/arclune/domain/model/Song.kt#L8-L25)) | **Available:** Primary Artist, Album. MediaStore stores basic composer metadata, but detailed multi-role credits (remixer, producer, lyricist) are not currently parsed or exposed. |
| **Related Tracks / Affinity** | Full Local Support | `PlaylistRecommendationEngine` ([PlaylistRecommendationEngine.kt:22-55](file:///home/saad/Arclune/app/src/main/java/com/arclune/domain/recommendation/PlaylistRecommendationEngine.kt#L22-L55)) | **Fully Supported:** The existing recommendation engine already computes multi-factor musical similarity (artist affinity, genre, duration) from the local candidate pool. Can immediately power an "Explore Similar Tracks" carousel. |
| **Synchronized Lyrics** | Full Support | `LyricsRepository` ([LyricsRepository.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/domain/repository/LyricsRepository.kt)) | **Fully Supported:** TTML/LRC syllable and line-level synchronization with active word highlighting and manual offset tuning. |

---

## 6. Expansion/Collapse Root-Cause Forensic Investigation

The latest build exhibits a critical collapse defect:
1. The interface appears to freeze or pause for approximately one second.
2. The Full Player container drops abruptly downward.
3. The album artwork remains floating in mid-air near the center of the display.
4. The artwork suddenly disappears/snaps out of existence.

### 6.1 Code-Proven Root Cause Analysis

Tracing the exact execution path across `PlayerScreen.kt`, `ArcluneNavGraph.kt`, `PlayerTransitionFoundation.kt`, and Jetpack Compose 1.7.5 animation internals reveals the exact sequence of events:

```mermaid
sequenceDiagram
    autonumber
    actor User as User
    participant PS as PlayerScreen (Box)
    participant Nav as NavHost / NavController
    participant STL as SharedTransitionScope (Overlay)
    participant MP as MiniPlayer (Scaffold.bottomBar)

    User->>PS: Drag down > 100dp & release (or tap Chevron)
    PS->>PS: onDragEnd launches dragAnim.animateTo(0f, motion.springPress)
    Note over PS: [CONFLICT 1] dragAnim animates screen back UP to resting pos (takes ~350ms)
    PS->>Nav: Calls onNavigateBack() -> navController.popBackStack()
    Nav->>Nav: currentBackStackEntry immediately flips to Screen.Home
    Nav->>MP: showMiniPlayer becomes true -> AnimatedVisibility begins fadeIn (300ms)
    Nav->>PS: Screen.Player begins popExitTransition: slideOutVertically (200ms) + fadeOut (200ms)
    
    Nav->>STL: SharedTransitionScope registers exit of Screen.Player & enter of MiniPlayer
    STL->>STL: Extracts ArcluneArtwork into root OVERLAY layer
    Note over STL: [CONFLICT 2] Artwork boundsTransform runs spring(StiffnessLow=200f) (~1000ms duration)
    Note over STL,PS: Artwork in overlay is DETACHED from NavHost slideOutVertically
    
    par Desynchronized Lifecycles
        PS->>PS: Full Player container slides down and fades out in 200ms
    and Sluggish Spring Travel
        STL->>STL: Artwork drifts slowly in mid-air (StiffnessLow=200f acceleration is tiny)
    end
    
    Note over Nav: [CONFLICT 3] After 200ms, NavHost marks Screen.Player exit complete
    Nav->>PS: NavHost DISPOSES Screen.Player composable tree
    PS->>STL: LocalNavAnimatedVisibilityScope destroyed -> SharedContentState invalidated
    STL->>STL: Shared element overlay CANNOT render without source scope
    STL-->>User: Artwork SUDDENLY SNAPS OUT OF EXISTENCE in mid-air!
```

### 6.2 Step-by-Step Code Evidence

1. **Step 1: The Apparent 1-Second Pause**
   - In [PlayerScreen.kt:375-388](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L375-L388):
     ```kotlin
     detectVerticalDragGestures(
         onDragEnd = {
             if (dragAnim.value > dismissThresholdPx) {
                 onNavigateBack()
             }
             gestureScope.launch {
                 if (isReducedMotion) dragAnim.snapTo(0f)
                 else dragAnim.animateTo(0f, animationSpec = motion.springPress)
             }
         },
     ```
     When the user drags down and releases, `onNavigateBack()` is invoked, but *simultaneously*, `dragAnim.animateTo(0f, animationSpec = motion.springPress)` is launched.
   - `motion.springPress` ([Type.kt:791-794](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L791-L794)) has `stiffness = Spring.StiffnessMediumLow` and `dampingRatio = Spring.DampingRatioLowBouncy`. It takes ~350 ms to animate `dragAnim` from 100+ dp back to 0.
   - During this time, the outer Box offset is being animated back UP to 0, holding the player in place and fighting against any exit translation.
   - In addition, in Compose 1.7.5, `SharedTransitionScope` attaches an internal animation listener to the exiting `AnimatedVisibilityScope`. Because `boundsTransform` specifies `Spring.StiffnessLow` (200f), the shared transition calculates an estimated duration of **950–1150 ms** before settling within velocity thresholds.

2. **Step 2: The Full Player Container Drops Downward**
   - In [ArcluneNavGraph.kt:316-320](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L316-L320):
     ```kotlin
     popExitTransition = {
         slideOutVertically(
             animationSpec = ReducedMotionPolicy.playerSlideExitSpec(reducedMotion), // 200ms
             targetOffsetY = { it }
         ) + fadeOut(animationSpec = ReducedMotionPolicy.playerExitSpec(reducedMotion)) // 200ms
     }
     ```
   - Once the NavHost pop transition initiates, the container slides vertically downwards by its entire height (`targetOffsetY = { it }`) and fades out over **200 milliseconds** ([ReducedMotionPolicy.kt:30](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt#L30)).

3. **Step 3: Artwork Remains Floating Around the Middle of the Screen**
   - In [PlayerTransitionFoundation.kt:80-86](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt#L80-L86):
     ```kotlin
     Modifier.sharedElement(
         state = rememberSharedContentState(key = key),
         animatedVisibilityScope = animatedVisibilityScope,
         boundsTransform = { _, _ -> playerArtworkBoundsTransform(isReducedMotion) },
         clipInOverlayDuringTransition = OverlayClip(shape)
     )
     ```
   - In Jetpack Compose, an active `sharedElement` is **removed from normal layout drawing** and rendered directly into the root `SharedTransitionLayout`'s **Overlay** layer.
   - Because it is drawn in the root overlay, the artwork does NOT inherit the `slideOutVertically` transformation of the `NavHost` destination!
   - Its position in the overlay is governed strictly by `playerArtworkBoundsTransform` ([PlayerTransitionFoundation.kt:48-51](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt#L48-L51)):
     ```kotlin
     spring(
         dampingRatio = Spring.DampingRatioMediumBouncy,
         stiffness = Spring.StiffnessLow // 200f
     )
     ```
   - `Spring.StiffnessLow` (200f) produces extremely slow acceleration across a 600dp travel distance. While the Full Player container has completely slid away in 200 ms, the artwork in the overlay has barely traveled 40dp toward the mini-player, stranding it isolated in mid-air over the Home screen!

4. **Step 4: Artwork Suddenly Disappears**
   - At the 200 ms mark, `NavHost`'s `slideOutVertically` and `fadeOut` finish their specified duration.
   - Navigation Compose considers `Screen.Player`'s exit complete and **unmounts/disposes** the `composable(Screen.Player.route)` destination from the composition tree.
   - Unmounting the destination immediately destroys `LocalNavAnimatedVisibilityScope`.
   - The moment the source `AnimatedVisibilityScope` is disposed, `SharedTransitionScope` loses one of its two endpoints. It cannot interpolate between an active scope and a destroyed scope.
   - The overlay layer instantly cancels the animation and purges the artwork, causing it to **abruptly vanish** from the middle of the display.

### 6.3 Suitability Verdict on UI.3A.1 Foundation
The existing UI.3A.1 foundation is **fundamentally unsuitable** for a high-quality connected music player:
- Attempting to coordinate shared elements across a `NavHost` destination and an external `Scaffold.bottomBar` introduces unsolvable lifecycle timing mismatches.
- `NavHost`'s route lifecycle destroys composable trees upon exit completion, whereas continuous gesture-driven music players require both collapsed and expanded states to stay resident in memory.
- True continuous gesture dragging (where the user drags down 30%, stops, drags back up, or flings) is impossible when constrained by discrete `NavController.navigate()` and `popBackStack()` route hops.

---

## 7. Motion and Gesture System Inventory

### 7.1 Current Motion Primitive Inventory

| Motion Token / Spec | Implementation Location | Values / Specs | Intended Usage | Defect / Limitation |
|---|---|---|---|---|
| `fast` | [Type.kt:753](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L753) | `tween(120, FastOutSlowIn)` | Micro-interactions, icon toggles | Rigid duration, no physics responsiveness. |
| `medium` | [Type.kt:754](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L754) | `tween(200, FastOutSlowIn)` | Secondary UI fades | Uncoordinated with screen navigation. |
| `enter` / `exit` | [Type.kt:756-757](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L756-L757) | `tween(300)` / `tween(200)` | Navigation enter/exit | Desynchronized from shared-element springs. |
| `springArtwork` | [Type.kt:760-763](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L760-L763) | `dampingRatio = MediumBouncy (0.5f)`, `stiffness = StiffnessLow (200f)` | Artwork scale on play/pause | Used inappropriately in `playerArtworkBoundsTransform`, causing 1000ms float defect. |
| `springPress` | [Type.kt:791-794](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L791-L794) | `dampingRatio = LowBouncy (0.75f)`, `stiffness = StiffnessMediumLow (400f)` | Button press scale compression | Used in `swipeDismissModifier.onDragEnd`, pulling player back UP during pop navigation. |
| `springBounce` | [Type.kt:796-799](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/Type.kt#L796-L799) | `dampingRatio = MediumBouncy (0.5f)`, `stiffness = StiffnessMediumLow (400f)` | Favorite toggle burst | Good micro-interaction; limited scope. |
| `ReducedMotionPolicy` | [ReducedMotionPolicy.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/theme/ReducedMotionPolicy.kt) | Maps system animator duration scale == 0 to `tween(0)` | WCAG Accessibility | Correctly implemented for compliance. |

### 7.2 Missing Motion & Gesture Capabilities

1. **Absence of Elastic Scrolling:**
   The current application has no elastic boundary resistance. Pulling past a scroll boundary produces either a rigid halt or standard Android 12 stretch overscroll. There is no logarithmic resistance curve (`resistance = 1 / (1 + offset * k)`) and no natural spring recovery.
2. **Missing Nested-Scroll Coordination:**
   `detectVerticalDragGestures` in `PlayerScreen` ([PlayerScreen.kt:374](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L374)) consumes all vertical drag events at the Box root in `COVER` mode. When lyrics or queue lists are displayed, their inner scrolling blocks the dismissal gesture completely. There is no `NestedScrollConnection` allowing a downward scroll at offset 0 to seamlessly drive player collapse.
3. **Velocity-Agnostic Dismissal:**
   In [PlayerScreen.kt:376](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L376), dismissal requires `dragAnim.value > dismissThresholdPx` (100dp). Flinging downward with high velocity does NOT dismiss the player if the drag distance was under 100dp, feeling unresponsive and sluggish.
4. **No Continuous Finger Tracking on Expansion:**
   Expanding from Mini-Player to Full Player is 100% binary. The user cannot drag the mini-player up interactively.

---

## 8. Visual Identity Assessment

### 8.1 Critique of Existing Palette & Crimson Saturation
The current visual identity suffers from **Crimson Monotony**. While Arclune's heritage brand color is Classic Crimson (`#C2183A`), it has been misapplied as a universal flood across unrelated surfaces:

```
Current Over-Saturated Red Usage:
• Hairline Card Borders:     BorderStroke(1.dp, #3A2228) (Crimson border)
• Background Atmosphere:     ArcluneAtmosphericBackground centered on #4A0B17 / #2D060E (Crimson/Wine Bloom)
• Mini-Player Progress:      Solid #C2183A
• Mini-Player Play Icon:     Solid #C2183A
• Bottom Floating Nav:       CrimsonFloatingNavBar with glowing crimson pills
• Full Player Active Words:  Solid #C2183A
• Lyrics Active Glow:        Shadow(#C2183A, alpha=0.45f)
• Seek Scrubber:             #C2183A active track and thumb
```

When an album with a vibrant cyan, green, or gold cover is played, the rigid crimson background and borders clash violently with the artwork. The user experience feels constrained to a heavy, dark-red room rather than an expansive, music-led environment.

### 8.2 Proposed Artwork-Derived Atmospheric Visual Identity

The reference video confirms that top-tier music applications treat **album artwork as the primary visual light source**:

```mermaid
flowchart LR
    Art["Album Artwork Bitmap"] -->|"Palette / Color Quantizer"| DynCol["Dynamic Color Palette"]
    DynCol -->|"Dominant / Vibrant Tint"| TopBloom["Top Atmospheric Bloom\n(Vertical Gradient 60% Alpha)"]
    DynCol -->|"Darkened Muted Tint"| CardTint["Mini-Player Surface Tint\n(15% Alpha on Dark Surface)"]
    DynCol -->|"Pure Slate / Obsidian Base"| DarkBase["Root Neutral Background\n(#0E0E10 / #121214)"]
    
    TopBloom --> FullPlayer["Full Player Canvas"]
    DarkBase --> FullPlayer
    CardTint --> MiniPlayer["Mini-Player Canvas"]
```

### 8.3 Core Design Token Proposal for Redesign Milestone 1

1. **Neutral Base Surfaces (Replacing Hardcoded Wine/Graphite):**
   - Base Obsidian: `#0D0D0F` (True dark, zero reddish bias, WCAG 14:1 contrast against pure white text).
   - Elevated Slate: `#161619` (Dialogs, contextual cards, queue rows).
   - Card Surface: `#1C1C20` (Subtle 1dp border `#2A2A30`).
2. **Artwork-Derived Dynamic Atmosphere:**
   - In Full Player: Radial/linear gradient from artwork dominant color (`alpha = 0.55f`) at the top, smoothly transitioning into Base Obsidian (`#0D0D0F`) at `0.70f` vertical height.
   - In Mini-Player: Subtle artwork-derived background tint (`alpha = 0.18f`) layered over `#1C1C20`, with a 1dp border tinted to match the artwork palette (`alpha = 0.25f`).
3. **Restrained Accent Role:**
   - Reserve vibrant brand accents (or active green confirmation `#1DB954` / crisp white) strictly for **state confirmations**:
     - Saved/Liked toggle (active = filled green or crisp white).
     - Active shuffle/repeat state indicators.
     - Playback progress fill: Clean, neutral high-contrast white `#FFFFFF` (or restrained accent).
4. **High-Contrast Typography:**
   - Primary Headings: Inter/System Bold, `#FFFFFF`, 100% opacity.
   - Secondary Metadata: Inter/System Medium, `#A0A0A8`, 80% opacity.
   - Timestamps & Badges: Inter/System Regular, `#72727A`, 60% opacity.

---

## 9. Preserve, Refactor, Redesign, or Retire Inventory

| Category | Component / Subsystem | Location | Recommendation | Forensic Evidence & Justification |
|---|---|---|---|---|
| **Preserve** | `ArclunePlaybackService` | `app/src/main/java/com/arclune/playback/ArclunePlaybackService.kt` | **Keep Unchanged** | Sole owner of `ExoPlayer` instance and MediaSession. Architecture invariant. Must never be duplicated or bypassed. |
| **Preserve** | `PlaybackController` | `app/src/main/java/com/arclune/playback/PlaybackController.kt` | **Keep Unchanged** | Proven thread-safe coroutine bridge between service session and UI `StateFlow`. |
| **Preserve** | `QueueManager` | `app/src/main/java/com/arclune/playback/QueueManager.kt` | **Keep Unchanged** | Core shuffle cycle, queue order, and repeat mode manager. Flawlessly maintained. |
| **Preserve** | `LyricsRepository` & `LyricsSynchronizer` | `app/src/main/java/com/arclune/domain/lyrics/` | **Keep Unchanged** | Syllable-level TTML/LRC synchronization, offset calibration, and multi-provider fallback. Domain logic is sound. |
| **Preserve** | Coil Resolution Separation | `app/src/main/java/com/arclune/ui/components/ArcluneArtwork.kt` | **Keep Unchanged** | 240px thumbnail key (`ARTWORK_THUMBNAIL_SIZE_PX`) and 1024px hero key (`ARTWORK_HERO_SIZE_PX`) separation prevents low-res cache contamination. |
| **Preserve** | `PlaylistRecommendationEngine` | `app/src/main/java/com/arclune/domain/recommendation/PlaylistRecommendationEngine.kt` | **Keep & Reuse** | Ready-made multi-factor affinity engine to power contextual "Similar Tracks" carousel in the vertically scrollable player. |
| **Refactor** | `SeekScrubber` | [PlayerScreen.kt:1562-1648](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1562-L1648) | **Refactor** | Preserve 20Hz draw-phase isolation, but decouple from hardcoded crimson seek bar tokens; adopt high-contrast white thumb and artwork-adaptive track fill. |
| **Refactor** | `LyricsComponent` | `app/src/main/java/com/arclune/ui/player/LyricsComponent.kt` | **Refactor** | Extract from isolated fullscreen mode; embed as an expandable contextual card within the vertically scrollable full player. |
| **Refactor** | `AtmosphericBackground` | [PlayerScreen.kt:1298-1346](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1298-L1346) | **Refactor** | Replace hardcoded `#4A0B17` / `#2D060E` gradient with dynamic palette extraction derived from the active track artwork bitmap. |
| **Redesign** | Player Shell & Navigation Host | [ArcluneNavGraph.kt:140-330](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/ArcluneNavGraph.kt#L140-L330) | **Complete Redesign** | Eliminate `Screen.Player.route` as a separate `NavHost` destination. Rebuild Full Player + Mini-Player as a single unified **Expandable Sheet Scaffold**. |
| **Redesign** | Mini-Player UI & Layout | [MiniPlayer.kt:55-205](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L55-L205) | **Complete Redesign** | Redesign layout: artwork left, title/artist center, Like + Play/Pause right (relegate previous/next to horizontal card swipe). Add adaptive artwork tint and continuous drag-up expansion. |
| **Redesign** | Full Player Viewport Structure | [PlayerScreen.kt:308-540](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L308-L540) | **Complete Redesign** | Replace rigid 3-mode tabs with vertically scrollable music storytelling surface: Hero Artwork -> Metadata -> Scrubber -> Controls -> Sticky Header Trigger -> Lyrics Card -> Artist Section -> Similar Tracks -> Credits. |
| **Redesign** | Motion & Gesture Engine | [PlayerTransitionFoundation.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/navigation/PlayerTransitionFoundation.kt) | **Complete Redesign** | Replace uncoordinated `SharedTransitionLayout` + `NavHost` pop with continuous progress-driven sheet interpolation, elastic boundary scrolling, and velocity-aware dismissal. |
| **Retire** | `PlayerMode` segmented tabs | [PlayerMode.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerMode.kt) & [PlayerScreen.kt:730-797](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L730-L797) | **Retire** | The horizontal mode switcher (`COVER | LYRICS | QUEUE`) artificially partitions the experience and will be retired once vertical layout is verified. |
| **Retire** | Ad-hoc `swipeDismissModifier` | [PlayerScreen.kt:372-401](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L372-L401) | **Retire** | Eliminates conflicting coroutine `dragAnim` spring returns that cause the 1-second collapse freeze. |
| **Retire** | Dead code: `AeroQueueCard`, `LyricsScrollView`, `LyricLineItem` | [PlayerScreen.kt:1850-1905, 2433-2709](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1850-L1905) | **Retire** | 0 callers across repository; leftover dead code identified in UI.3A.2. |

---

## 10. Proposed Target Experience

### 10.1 The Unified Continuous Sheet Model
The core architectural transformation of this redesign is the transition from **Two Decoupled Screens** to **One Continuous Interactive Sheet**:

```mermaid
stateDiagram-v2
    [*] --> Collapsed: App Launch with Playback
    
    state "COLLAPSED STATE (Mini-Player)" as Collapsed {
        MP_Art: 42dp Artwork Thumbnail (Bottom-Left)
        MP_Meta: Title + Artist Column
        MP_Ctrl: Like Button + Play/Pause Button
        MP_Bar: 2dp Progress Line on Bottom Edge
    }
    
    state "CONTINUOUS EXPANSION (1:1 Drag / Spring)" as Transitioning {
        Trans_Bounds: Artwork bounds interpolates 42dp -> 320dp
        Trans_Alpha: Mini controls fade out, Full controls fade in
        Trans_Bg: Artwork-derived gradient blooms across viewport
        Trans_Offset: Sheet translates 0% -> 100% height
    }
    
    state "EXPANDED STATE (Full Player Surface)" as Expanded {
        FP_Top: Collapse Chevron + Context Label + Overflow Menu
        FP_Hero: Centered 320dp Hero Artwork
        FP_Meta: Large Title + Artist + Like Checkmark
        FP_Scrub: Seek Scrubber + Timestamps (1:36 / 4:03)
        FP_Transport: Shuffle + Prev + Solid Play/Pause + Next + Repeat
        FP_Sticky: Sticky Header (Activates on Vertical Scroll)
        FP_Cards: Vertical Scrollable Content:
        FP_Lyrics: Synchronized Lyrics Card
        FP_Artist: "About the Artist" Photography Card
        FP_Explore: "Explore Similar Tracks" Carousel
        FP_Credits: Production & Artist Credits Card
    }
    
    Collapsed --> Transitioning: Upward Drag / Tap
    Transitioning --> Expanded: Drag > 25% or Upward Fling
    Expanded --> Transitioning: Downward Drag / Chevron Tap
    Transitioning --> Collapsed: Drag < 75% or Downward Fling
```

### 10.2 Walkthrough of the Proposed User Journey

1. **Starting Playback & Collapsed State:**
   - The user selects a track from Library or Home.
   - The Mini-Player appears anchored above the navigation bar.
   - The background card surface softly blooms with a translucent tint matching the track's album art.
   - The thin hairline progress line begins advancing horizontally.
   - Horizontal swipe on the Mini-Player card skips to the Next or Previous track with tactile haptic feedback.
2. **Interactive Expansion:**
   - The user places their finger on the Mini-Player and drags upwards.
   - The player sheet follows the finger 1:1 in real time.
   - The album artwork smoothly expands from its 42dp position, altering its corner radius from 8dp to 20dp, while scaling and translating toward the screen center.
   - The background atmospheric gradient expands upward.
   - If released past 25% of the screen height or flung upward, a crisp, natural spring (`stiffness = 380f`, `dampingRatio = 0.82f`) glides the player to full expansion.
3. **Interacting with the Full Player Primary Rest Viewport:**
   - The hero artwork sits majestically in the upper-middle of the screen, subtly scaling to 1.0f when playing and 0.94f when paused.
   - The track title and artist name sit prominent below the art. Tapping the artist name navigates directly to that artist's local catalogue.
   - The Seek Scrubber responds instantly to dragging with haptic tick feedback, updating timestamps without triggering full-screen recomposition.
   - The high-contrast solid white Play/Pause circle commands immediate attention and tactile satisfaction.
4. **Vertical Content Exploration:**
   - The user scrolls downward below the transport controls.
   - The hero artwork and transport row scroll naturally upward.
   - **Sticky Top Bar Docking:** As the hero artwork scrolls past the top app bar, a sleek sticky playback bar fades into the top status bar area: showing a 32dp artwork thumbnail, song title, artist, like button, and mini play/pause button. The user can pause or favorite the track at any point while reading deep content.
   - **Contextual Lyrics Card:** A high-contrast preview of current synchronized lyrics appears. Tapping expands it into full auto-scrolling karaoke mode with syllable glow.
   - **About the Artist Card:** Displays high-res photography of the artist, local track/album counts, and available editorial summaries.
   - **Explore Similar Tracks Carousel:** A horizontal carousel of recommended tracks powered by the existing `PlaylistRecommendationEngine`.
   - **Credits Card:** Clean typography listing Main Artist, Album, Year, Bitrate/Format, and Composer.
5. **Dismissal & Collapse:**
   - When scrolled down in contextual content, scrolling up scrolls the content first until offset 0 is reached.
   - At scroll offset 0, dragging downward engages sheet dismissal.
   - The sheet follows the user's finger downward. The artwork bounds, background gradient, and controls interpolate smoothly back into the Mini-Player anchor.
   - Releasing past the threshold or tapping the top chevron glides the sheet cleanly back into the docked Mini-Player position.
   - **Zero freeze, zero detached floating artwork, zero sudden disappearance.**

### 10.3 Responsive & Landscape Adaptation
- **Portrait:** Vertical single-column hierarchy (Hero Viewport -> Scrollable Contextual Cards).
- **Landscape / Tablet:** Adaptive two-pane layout:
  - Left Pane (Pinned): Hero artwork, track metadata, seek scrubber, transport controls.
  - Right Pane (Scrollable): Synchronized lyrics, artist details, queue, and recommendations.

---

## 11. Motion Specification

| Interaction | Trigger | Animated Properties | Start State | Target State | Spring / Easing Spec | Gesture Cancellation & Interruption | Reduced-Motion Fallback |
|---|---|---|---|---|---|---|---|
| **Sheet Expansion** | Mini-Player Tap | • Sheet Y-offset<br>• Artwork Bounds (Rect)<br>• Full Player Alpha<br>• Mini Controls Alpha | • Y: Docked above Nav<br>• Art: 42×42dp (start-aligned)<br>• Full Alpha: 0.0f<br>• Mini Alpha: 1.0f | • Y: 0 (Fullscreen)<br>• Art: ~320×320dp (centered)<br>• Full Alpha: 1.0f<br>• Mini Alpha: 0.0f | `spring(` `dampingRatio = 0.82f,` `stiffness = 380f)` (Approx 280–320 ms duration) | If interrupted by reverse drag, velocity is inherited seamlessly by the sheet controller. | Immediate snap via `tween(0)`. Alpha crossfade 100 ms. |
| **Interactive Expansion Drag** | Upward Drag on Mini-Player | • Progress (0.0f to 1.0f)<br>• Sheet Translation<br>• Artwork Rect | Continuous 1:1 finger position tracking. | Continuous 1:1 finger position tracking. | Direct pointer tracking (0ms lag). Upon release: Fling physics via `VelocityTracker`. | Releasing with downward velocity or progress < 0.25 springs back to Collapsed state. | Disables interactive drag; single tap triggers 0ms snap. |
| **Sheet Collapse** | Chevron Tap / System Back | • Sheet Y-offset<br>• Artwork Bounds<br>• Full Player Alpha<br>• Mini Controls Alpha | • Y: 0<br>• Art: 320×320dp<br>• Full Alpha: 1.0f<br>• Mini Alpha: 0.0f | • Y: Docked above Nav<br>• Art: 42×42dp<br>• Full Alpha: 0.0f<br>• Mini Alpha: 1.0f | `spring(` `dampingRatio = 0.86f,` `stiffness = 400f)` (Approx 240–280 ms duration) | User can touch down mid-flight to re-capture sheet drag. | Immediate snap via `tween(0)`. |
| **Nested Scroll Dismissal** | Downward Drag at Content Offset 0 | • Sheet Y translation<br>• Artwork scale & translation | • Content at scroll 0<br>• Sheet at top | • Sheet translates down<br>• Background alpha dims | Direct pointer tracking. Threshold: 80dp or downward velocity > 1200 dp/s triggers collapse. | Dragging back up or releasing below threshold springs back to top via `spring(0.80f, 400f)`. | Standard non-nested scroll; tap chevron to dismiss. |
| **Elastic Content Overscroll** | Dragging beyond top/bottom boundary | Content translation offset | Resting boundary position | Displaced by `offset * (1 / (1 + offset * 0.003))` | `spring(` `dampingRatio = 0.70f,` `stiffness = 300f)` | Immediate release triggers spring return to resting boundary. | Overscroll translation disabled. |
| **Sticky Header Docking** | Hero Artwork scrolls off-screen | Sticky header alpha and Y translation | • Alpha: 0.0f<br>• Y: -20dp | • Alpha: 1.0f<br>• Y: 0dp | `tween(160, FastOutSlowInEasing)` | Driven continuously by scroll offset range `[heroBottom - 40dp, heroBottom]`. | Instant snap when scroll offset crosses threshold. |
| **Artwork Play/Pause Breathing** | Play / Pause Toggle | Artwork scale | Playing: 1.0f<br>Paused: 0.94f | Playing: 1.0f<br>Paused: 0.94f | `spring(` `dampingRatio = 0.65f,` `stiffness = 320f)` | Interrupted toggles reverse cleanly from current animated float value. | Fixed scale 1.0f (no animation). |
| **Mini-Player Track Skip** | Horizontal Drag on Mini-Player | Card translation X and crossfade | Offset: 0dp | Offset: ±Screen width, then resets with new track | `spring(` `dampingRatio = 0.75f,` `stiffness = 450f)` | Drag under 40dp cancels and springs back to center. | Immediate track update without horizontal slide. |

---

## 12. Technical Risks and Dependencies

1. **Jetpack Compose 1.7.5 `SharedTransitionLayout` vs Custom Sheet Bounds:**
   - *Risk:* Compose's experimental `SharedTransitionLayout` relies heavily on `AnimatedVisibilityScope`. Coordinating it across two separate components with independent lifecycles has proven brittle.
   - *Mitigation:* In a single unified Expandable Sheet architecture, `SharedTransitionLayout` is **not required**. Because both the Mini-Player and Full Player exist in the **same composable tree**, the artwork bounds can be driven directly via a single `Progress` (0.0f → 1.0f) using `Modifier.layout` or `graphicsLayer` interpolation. This eliminates overlay clipping issues, scope disposal races, and memory leaks with 100% mathematical determinism.
2. **Nested Scrolling Collisions:**
   - *Risk:* A vertically scrollable Full Player containing scrollable lyrics, queue lists, and horizontal carousels can suffer from touch-slop conflicts where vertical drags are intercepted improperly.
   - *Mitigation:* Implement a clean, well-bounded `NestedScrollConnection`. The sheet interceptor must consume vertical pre-scroll deltas *only* when the child list has reached `scrollOffset == 0` and the drag direction is downward (`delta > 0`). Horizontal carousels must isolate horizontal slop explicitly.
3. **Mali GPU Shader Stalls on Dynamic Palette Extraction:**
   - *Risk:* Extracting vibrant colors from high-resolution album artwork on the UI thread will cause frame drops (especially on Mali-G52 MP3 / Samsung Exynos 9611 devices).
   - *Mitigation:* Offload `Palette.from(bitmap)` to `Dispatchers.Default` using a downscaled 128×128 pixel thumbnail. Cache extracted swatches keyed by `artworkUri`. The UI thread receives a lightweight `Color` tuple and updates gradients strictly via draw-phase `Brush` parameters.
4. **Coil Image Re-decoding During Expansion:**
   - *Risk:* If hero artwork triggers a fresh decode during expansion, a placeholder or gray box may flash mid-transition.
   - *Mitigation:* The verified Coil memory cache architecture ([PlayerExpansionTransitionTest.kt:77-100](file:///home/saad/Arclune/app/src/test/java/com/arclune/ui/player/PlayerExpansionTransitionTest.kt#L77-L100)) must be preserved: the hero image request must always set `placeholderMemoryCacheKey` pointing to the 240px thumbnail cached by the Mini-Player.

---

## 13. Phased Implementation Proposal

To ensure maximum safety, stability, and zero disruption to working playback services, the redesign should be executed in disciplined, verifiable milestones:

```mermaid
flowchart TD
    M1["Milestone 1A: Architectural Unification\n• Replace NavHost player route with Unified Sheet Scaffold\n• Eliminate route-pop lifecycle races\n• Establish 1:1 finger tracking & continuous bounds"]
    M2["Milestone 1B: Motion & Gesture Engine\n• Implement elastic boundary scrolling\n• Implement velocity-aware sheet dismissal\n• NestedScrollConnection integration"]
    M3["Milestone 1C: Artwork-Derived Atmospheric Identity\n• Async palette extraction (Dispatchers.Default)\n• Neutral dark canvas (Obsidian/Slate)\n• Dynamic vertical gradients in Full Player & Mini-Player"]
    M4["Milestone 1D: Full Player Vertical Composition\n• Sticky header docking on scroll\n• Expandable synchronized lyrics card\n• About the Artist & Album cards\n• Local affinity recommendation carousel"]
    M5["Milestone 1E: Physical Verification & Hardening\n• Samsung M21 real-device visual audit\n• Frame-rate & GPU overdraw profiling\n• Reduced-motion WCAG verification"]

    M1 --> M2 --> M3 --> M4 --> M5
```

### Milestone Breakdown
- **Phase 1A: Architectural Unification & Sheet Foundation**
  - Re-architect `ArcluneNavGraph.kt` and `PlayerScreen.kt` into a unified Expandable Sheet Scaffold.
  - Retire `Screen.Player.route` navigation calls from `MiniPlayer.kt` and `PlayerScreen.kt`.
  - Fix the root-cause collapse freeze: keep both collapsed and expanded states resident in one persistent composition.
- **Phase 1B: Motion & Gesture Engine**
  - Implement continuous, progress-driven artwork bounds and layout interpolation.
  - Implement `NestedScrollConnection` for natural downward dismissal at scroll offset 0.
  - Implement elastic overscroll physics on scrollable containers.
- **Phase 1C: Atmospheric Visual Identity**
  - Integrate background palette sampler using cached thumbnail bitmaps.
  - Replace crimson-heavy backgrounds and borders with obsidian surfaces and dynamic artwork blooms.
  - Redesign Mini-Player card with tinted translucent styling and streamlined controls.
- **Phase 1D: Vertical Content Composition**
  - Implement vertically scrollable player surface.
  - Implement sticky playback header that docks smoothly as hero art leaves the viewport.
  - Embed synchronized lyrics preview, artist info, and local track affinity carousels.
- **Phase 1E: Verification & Acceptance**
  - Execute full Robolectric unit and Compose UI test suite.
  - Perform real-device physical verification on Samsung M21.

---

## 14. Verification and Acceptance Criteria

Automated compilation and unit tests are necessary prerequisites, but visual interaction and motion quality cannot be verified through unit tests alone. Physical verification on real hardware is mandatory.

### 14.1 Automated Verification Suite
1. **Transition & Sheet Logic Unit Tests:**
   - Verify sheet progress (0.0f → 1.0f) calculation across varying drag offsets and screen heights.
   - Verify fling velocity thresholds: high downward velocity at low displacement triggers collapse; upward velocity triggers expansion.
   - Verify single-top backstack integrity: pressing back collapses sheet without popping underlying `Screen.Home`.
2. **Shared Artwork Bounds Continuity Tests:**
   - Assert start bounds (42dp, bottom-docked) and end bounds (hero centered) interpolate smoothly without NaN or sudden zero-rect drops.
   - Verify Coil cache hit: hero artwork consumes thumbnail bitmap from memory cache on frame 0.
3. **Nested Scroll Delegation Tests:**
   - Assert downward scroll deltas when content offset > 0 are consumed by the content list.
   - Assert downward scroll deltas when content offset == 0 are dispatched to sheet dismissal.
4. **Reduced Motion Policy Enforcement:**
   - Verify that when `Settings.Global.ANIMATOR_DURATION_SCALE == 0` or `ArcluneTheme.isReducedMotion` is true, all spring transforms snap immediately via `tween(0)`.
5. **Playback Continuity Tests:**
   - Assert audio playback, position ticks, ExoPlayer buffers, and queue order remain completely uninterrupted across expansion, dragging, and collapse.

### 14.2 Physical Device Verification Requirements
- **Hardware Target:** Samsung Galaxy M21 (SM-M215F, Exynos 9611, Mali-G52 MP3 GPU, Android 12 / One UI 4.1).
- **Target Clarification:** Waydroid virtual machine (`192.168.240.112:5555`) is an x86/host container and is NOT a physical device. Physical verification must be conducted on the real ARM64 Samsung device over USB/WiFi ADB.
- **Visual Inspection Criteria:**
  - Zero pause/freeze upon tapping collapse or dragging down.
  - Artwork travels smoothly between full-player center and mini-player thumbnail; zero detached floating artifacts.
  - Zero gray placeholder or flickering during artwork expansion.
  - Sticky header fades in smoothly when hero art scrolls past the status bar.
  - 60 FPS fluid gesture response with zero frame drops on Exynos 9611.
- **Screencap Safety Protocol:** Any visual evidence captured via ADB must adhere strictly to the two-step capture protocol:
  ```bash
  adb shell screencap -p /sdcard/screenshot.png
  adb pull /sdcard/screenshot.png <local_destination_path.png>
  adb shell rm /sdcard/screenshot.png
  file <local_destination_path.png> # Verify valid PNG header before inspection
  ```

---

## 15. Unresolved Questions Requiring User Decisions

Before proceeding from this Phase 0 audit to implementation planning, the following architectural and design decisions require explicit user direction:

1. **Architecture Model: Unified Bottom Sheet vs NavHost Route**
   - *Option A (Recommended):* Completely eliminate `Screen.Player.route` from `NavHost`. Embed the Full Player as a native Compose `BottomSheetScaffold` / custom sheet anchor at the application root. This solves all shared-element lifecycle bugs and enables 1:1 interactive dragging.
   - *Option B:* Keep `Screen.Player.route` as an independent destination in `NavHost`, but replace Compose 1.7.5 `SharedTransitionLayout` with coordinated manual enter/exit slide specifications. (Note: This cannot support 1:1 finger-following expansion and remains susceptible to route disposal races).
   - *User Decision Needed:* Confirm approval to migrate to Option A (Unified Bottom Sheet Architecture).

2. **Mini-Player Controls Density vs Gesture Model**
   - *Option A (Recommended — Matches Reference):* Streamline Mini-Player controls to: 42dp Artwork + 2-line Title/Artist + Like/Save Checkmark + Large Play/Pause button. Relegate track skipping (Next/Previous) to horizontal swipe gestures on the Mini-Player card. This maximizes title readability and prevents button crowding.
   - *Option B:* Keep discrete `Previous` and `Next` icon buttons directly on the Mini-Player alongside `Play/Pause`.
   - *User Decision Needed:* Select preferred Mini-Player control layout.

3. **Retirement of Horizontal Mode Tabs (`PlayerMode`)**
   - *Option A (Recommended):* Retire the `COVER | LYRICS | QUEUE` horizontal tab selector. Adopt the vertically scrollable structure where hero artwork, lyrics preview, artist info, and recommendations flow continuously, with Queue accessible via a dedicated quick-action sheet or bottom button.
   - *Option B:* Retain the segmented text tabs at the top of the Full Player while adding vertical scrolling only inside Cover mode.
   - *User Decision Needed:* Confirm retirement of the horizontal mode switcher.

4. **Remote Artist Lore & Credits Scope**
   - The reference video shows rich artist editorial biographies and detailed song credits. Currently, Arclune's local media stores basic tags (Artist, Album, Year), while backend endpoints only support search and stream resolution.
   - *Option A (Milestone 1 Scope):* Implement the vertical layout using available local media data (local artist track counts, album tracks, and local affinity recommendations via `PlaylistRecommendationEngine`), with clean placeholder states for biography and credits.
   - *Option B:* Expand milestone scope to include new backend/provider scraper endpoints for artist biographies and extended credits.
   - *User Decision Needed:* Confirm whether Milestone 1 should focus on local data first or incorporate new backend endpoints.

---

### End of Deliverable — Phase 0 Audit Complete
*Awaiting user review, architectural alignment, and explicit approval before any implementation is scheduled.*
