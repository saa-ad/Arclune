# Arclune V3 — UI.3A.2: Semantic Theme Decoupling
## Phase 1 — Read-Only Audit & Forensic Architecture Report

> **Authoritative Pre-Implementation Audit: Semantic Theme Decoupling & Component Polymorphism**  
> **Repository Baseline:** Branch `new-arclune-redesigned` (`~/Arclune`)  
> **Status:** COMPLETED AUDIT (Strictly Read-Only — Zero Code Modifications)  
> **Author:** Antigravity Agent  
> **Date:** November 2026  

---

## 1. Executive Summary

This audit evaluates the Android player UI (`PlayerScreen.kt`, `MiniPlayer.kt`, and related primitives) for direct Crimson-specific component dependencies, hardcoded theme conditionals (`isAero`), and dead code remnants.

The core objective of **UI.3A.2** is to make shared player UI components genuinely theme-aware through the existing `ArcluneTheme` semantic token system. The player must fluidly support all three primary design languages—**Legacy Crimson**, **Frutiger Aero**, and **Editorial Sketch**—without duplicating component implementations, without forking playback logic, and without visually flattening the three themes into a generic single appearance.

### Key High-Level Findings

1. **Direct Crimson Component Dependencies in Player UI:**
   - [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L555) portrait mode hardcodes `CrimsonQueueCard`.
   - [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1655) and [MiniPlayer.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L171) bind directly to `crimsonPress`.
   - [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L761) and [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L804) use `CrimsonIconButton` in non-Aero branches.
   - [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1106) (`LyricSyncPanel`) and [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1468) (`SeekScrubber`) invoke `CrimsonSeekBar`.
   - [PlayerScreen.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1784) (`PlayerUtilityRow`) invokes `CrimsonFavoriteButton`.

2. **Seek Bar Redundancy:**
   - Both `CrimsonSeekBar` ([CrimsonComponents.kt:168](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/CrimsonComponents.kt#L168)) and `AeroSeekBar` ([AeroComponents.kt:619](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/AeroComponents.kt#L619)) are already thin pass-through wrappers that delegate directly to `ArcluneSeekBar`.
   - In `SeekScrubber`, the branch `if (isAero) AeroSeekBar else CrimsonSeekBar` is 100% redundant because `ArcluneSeekBar` already resolves theme-specific tokens dynamically via `ArcluneTheme.seekBar` (`ArcluneSeekBarTokens.forTheme`).
   - In `LyricSyncPanel`, `CrimsonSeekBar` is hardcoded, preventing Frutiger Aero and Sketch users from seeing their theme's seek bar styling.

3. **Duplicated Control Rows from Semantic Component Gaps:**
   - `PlayerControlsRow` ([PlayerScreen.kt:1535-1715](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1535-L1715)) and `PlayerUtilityRow` ([PlayerScreen.kt:1752-1835](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1752-L1835)) contain entire duplicated layouts for `isAero` vs `non-Aero`.
   - **Root Cause:** While non-player screens migrated to `ArcluneIconButton` in UI.2C, `ArcluneIconButton` was never updated with Frutiger Aero glossy surface/gradient styling. Replacing `AeroIconButton` with current `ArcluneIconButton` would strip Aero of its glossy gradients, highlights, and glass borders, flattening it into standard Crimson/Sketch surfaces.

4. **Confirmed Dead Code:**
   - `AeroQueueCard` ([PlayerScreen.kt:1850-1905](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1850-L1905)): `private fun` with 0 callers across the repository.
   - `LyricsScrollView` ([PlayerScreen.kt:2433-2604](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2433-L2604)): `private fun` with 0 callers across the repository (~171 lines).
   - `LyricLineItem` ([PlayerScreen.kt:2605-2709](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2605-L2709)): `private fun` called only inside `LyricsScrollView` (~104 lines).
   - Both were superseded in Phase 4 by [LyricsComponent.kt](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/LyricsComponent.kt).

---

## 2. Architecture & Dependency Audit Findings

```mermaid
flowchart TD
    subgraph Current Monolithic Coupling
        PS["PlayerScreen.kt"]
        PS -->|"direct call (L555)"| CQC["CrimsonQueueCard"]
        PS -->|"direct call (L1106)"| CSB["CrimsonSeekBar"]
        PS -->|"isAero branching (L752, L1752)"| CIB["CrimsonIconButton vs AeroIconButton"]
        PS -->|"isAero branching (L1452)"| SSB["AeroSeekBar vs CrimsonSeekBar"]
        PS -->|"isAero branching (L1535)"| PCR["Duplicated Transport Row"]
        PS -->|"dead private fun (L1850)"| AQC["AeroQueueCard (0 callers)"]
        PS -->|"dead private fun (L2433)"| LSV["LyricsScrollView (0 callers)"]
        PS -->|"dead private fun (L2605)"| LLI["LyricLineItem (0 callers)"]
        MP["MiniPlayer.kt"] -->|"direct call (L171)"| CP["crimsonPress"]
    end

    subgraph Proposed Semantic Target
        APS["PlayerScreen.kt"]
        APS --> AQC2["ArcluneQueueCard (Theme-polymorphic)"]
        APS --> ASB["ArcluneSeekBar (Canvas, Tokenized)"]
        APS --> AIB["ArcluneIconButton (Polymorphic: Crimson/Aero/Sketch)"]
        APS --> APM["arclunePress"]
        APS --> LC["LyricsComponent.kt (Unified, Active)"]
    end
```

### 2.1 Target Component Analysis

#### 1. `CrimsonQueueCard`
- **Location:** Defined in [CrimsonComponents.kt:672](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/CrimsonComponents.kt#L672).
- **Call Sites:** Used *exclusively* in [PlayerScreen.kt:555](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L555) (portrait mode).
- **Current Dependency:** Rigidly coupled to Crimson geometry: `RoundedCornerShape(10.dp)`, `ArcluneTheme.colors.elevatedSurface`, `border.copy(alpha = 0.6f)`, fixed `accent` tint for queue info and tap label.
- **Defect:** Landscape mode completely omits the queue card, and Aero/Sketch modes receive Crimson styling.

#### 2. `crimsonPress`
- **Location:** Defined in [ArclunePrimitives.kt:123](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/ArclunePrimitives.kt#L123).
- **Player Call Sites:**
  - [PlayerScreen.kt:1655](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1655) (Hero play/pause button).
  - [MiniPlayer.kt:171](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/MiniPlayer.kt#L171) (Mini-player play/pause button).
- **Current Dependency:** Named after legacy Crimson. However, in `ArclunePrimitives.kt`, `crimsonPress` is already an exact wrapper delegating to `arclunePress(interactionSource, enabled, pressedScale)`.
- **Finding:** Replacing `.crimsonPress(...)` with `.arclunePress(...)` is a 1:1 drop-in replacement with zero behavioral delta.

#### 3. `CrimsonIconButton`
- **Location:** Defined in [CrimsonComponents.kt:272](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/CrimsonComponents.kt#L272).
- **Player Call Sites:**
  - [PlayerScreen.kt:761](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L761) (Top bar collapse chevron).
  - [PlayerScreen.kt:804](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L804) (Top bar song options menu button).
  - [PlayerScreen.kt:1812](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1812) (Queue sheet button in `PlayerUtilityRow`).
- **Current Dependency:** Delegates directly to `ArcluneIconButton(customButtonSize = size, customIconSize = iconSize, tint = tint, containerColor = containerColor, enabled = enabled)`.
- **Finding:** It is paired in `if (isAero) AeroIconButton else CrimsonIconButton` branches.

#### 4. `CrimsonSeekBar`
- **Location:** Defined in [CrimsonComponents.kt:168](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/CrimsonComponents.kt#L168).
- **Player Call Sites:**
  - [PlayerScreen.kt:1106](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1106) (`LyricSyncPanel`).
  - [PlayerScreen.kt:1468](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1468) (`SeekScrubber`).
- **Current Dependency:** Pure pass-through wrapper delegating directly to `ArcluneSeekBar`.
- **Finding:** Hardcoded in `LyricSyncPanel` with no Aero/Sketch polymorphism.

#### 5. `SeekScrubber`
- **Location:** Defined in [PlayerScreen.kt:1419](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1419) (`private fun SeekScrubber`).
- **Player Call Sites:**
  - [PlayerScreen.kt:539](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L539) (Portrait).
  - [PlayerScreen.kt:637](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L637) (Landscape).
- **Current Dependency:**
  ```kotlin
  if (isAero) {
      AeroSeekBar(fraction = displayFraction, ...)
  } else {
      CrimsonSeekBar(fraction = displayFraction, ...)
  }
  ```
- **Finding:** Both branches call identical parameters on wrappers that delegate to `ArcluneSeekBar`. Direct migration to `ArcluneSeekBar` eliminates 17 redundant lines without altering behavior.

#### 6. `LyricSyncPanel`
- **Location:** Defined in [PlayerScreen.kt:1068](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1068) (`private fun LyricSyncPanel`).
- **Player Call Sites:** [PlayerScreen.kt:986](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L986) (In song options dropdown menu).
- **Current Dependency:** Directly invokes `CrimsonSeekBar` (line 1106).
- **Finding:** Replacing `CrimsonSeekBar` with `ArcluneSeekBar` immediately gives `LyricSyncPanel` full Aero and Sketch theme fidelity.

#### 7. `AeroQueueCard`
- **Location:** Defined in [PlayerScreen.kt:1850](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1850) (`private fun AeroQueueCard`).
- **Call Sites:** **0 callers across the entire repository.**
- **Finding:** Marked `private`. Was implemented to provide Frutiger Aero glassmorphic styling for the queue preview card, but portrait mode directly called `CrimsonQueueCard`, leaving `AeroQueueCard` completely uncalled. Furthermore, it lacks an `onClick` callback parameter.

#### 8. `LyricsScrollView`
- **Location:** Defined in [PlayerScreen.kt:2433](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2433) (`private fun LyricsScrollView`).
- **Call Sites:** **0 callers across the entire repository.**
- **Finding:** Marked `private`. 171 lines of dead code left behind when lyrics were consolidated into `LyricsComponent.kt` in Phase 4 (P4-007).

#### 9. `LyricLineItem`
- **Location:** Defined in [PlayerScreen.kt:2605](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2605) (`private fun LyricLineItem`).
- **Call Sites:** Lines 2474 and 2577 (only inside `LyricsScrollView`).
- **Finding:** Marked `private`. 104 lines of dead code unreachable outside `LyricsScrollView`.

---

### 2.2 Direct `isAero` and Theme-Specific Branching in Player UI

Forensic audit of `PlayerScreen.kt` revealed six distinct theme-branching sites:

| Site | Line Range | Current Branching Logic | Defect / Architectural Problem |
| :--- | :--- | :--- | :--- |
| **Top Bar Chevron** | [L752-L768](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L752-L768) | `if (isAero) AeroIconButton(38.dp, 22.dp) else CrimsonIconButton(36.dp, 20.dp)` | Bypasses `ArcluneIconButton` due to missing Aero support. |
| **Top Bar Title** | [L774](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L774) | `text = if (isAero) "NOW PLAYING" else "FULL PLAYER"` | Hardcoded string bifurcation. Crimson/Sketch get "FULL PLAYER", Aero gets "NOW PLAYING". |
| **Top Bar Queue Info** | [L787](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L787) | `color = if (isAero) (if (dark) AeroAqua else AeroDeepSky) else colors.accent` | **Redundant:** `ArcluneTheme.colors.accent` in Aero already resolves to `AeroAqua` (dark) and `AeroDeepSky` (light). |
| **Top Bar Options Button** | [L795-L811](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L795-L811) | `if (isAero) AeroIconButton(38.dp, 20.dp) else CrimsonIconButton(36.dp, 18.dp)` | Bypasses `ArcluneIconButton`. |
| **SeekScrubber** | [L1452-L1475](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1452-L1475) | `if (isAero) AeroSeekBar(...) else CrimsonSeekBar(...)` | **Redundant:** Both wrappers delegate to `ArcluneSeekBar` which already resolves theme tokens. |
| **PlayerControlsRow** | [L1535-L1720](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1535-L1720) | Entire 5-button transport row branched on `isAero` | Duplicates layout, accessibility labels, and haptics; Aero lacks `AnimatedContent` for play/pause; non-Aero lacks Aero gloss. |
| **PlayerUtilityRow** | [L1752-L1835](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L1752-L1835) | Entire 4-button utility row branched on `isAero` | Aero uses `AeroButton`/`AeroIconButton`; non-Aero uses `CrimsonFavoriteButton`, inline pills, and `CrimsonIconButton`. |
| **Maximized Lyrics Close** | [L2328-L2348](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/player/PlayerScreen.kt#L2328-L2348) | `if (ArcluneTheme.isAero()) AeroIconButton(...) else IconButton(...)` | Bypasses `ArcluneIconButton`. |

---

## 3. Exact Files and References Involved

```
com.arclune
├── ui.components
│   ├── AeroComponents.kt ........... AeroIconButton (L355), AeroSeekBar (L619), AeroCard (L172), AeroButton (L228)
│   ├── ArclunePrimitives.kt ........ arclunePress (L101), crimsonPress (L123), ArcluneSeekBar (L570), ArcluneIconButton (L420)
│   ├── CrimsonComponents.kt ........ CrimsonFavoriteButton (L148), CrimsonSeekBar (L168), CrimsonIconButton (L272), CrimsonQueueCard (L672)
│   └── MiniPlayer.kt ............... crimsonPress (L171)
├── ui.player
│   ├── PlayerScreen.kt ............. Primary audit target: imports (L136-L157), CrimsonQueueCard (L555), TopBar (L743-L811),
│   │                                 LyricSyncPanel (L1068-L1130), SeekScrubber (L1419-L1500), ControlsRow (L1521-L1720),
│   │                                 UtilityRow (L1744-L1840), AeroQueueCard (L1850), MaximizedLyrics (L2328),
│   │                                 LyricsScrollView (L2433), LyricLineItem (L2605)
│   └── LyricsComponent.kt .......... Authoritative lyrics renderer (L788, L812: Sketch pencil underline)
└── ui.theme
    ├── Color.kt .................... Aero, Crimson, and Sketch raw color palettes
    ├── Theme.kt .................... ArcluneTheme object (L67), LocalArcluneSeekBarTokens (L52), isAero() (L293)
    └── Type.kt ..................... ArcluneColorScheme definitions (L120-L205), ArcluneSeekBarTokens (L419-L480)
```

---

## 4. Dead-Code Reference Evidence

An exhaustive search across all files in the repository (`app/`, `web/`, `backend/`, and documentation) confirms that the following components have zero active callers:

### Evidence A: `AeroQueueCard`
```bash
$ git grep -n "AeroQueueCard"
app/src/main/java/com/arclune/ui/player/PlayerScreen.kt:1847: * AeroQueueCard: Glassmorphic queue preview card per the Frutiger Aero design sheet.
app/src/main/java/com/arclune/ui/player/PlayerScreen.kt:1850:private fun AeroQueueCard(
```
- **Visibility:** `private fun AeroQueueCard(...)` in `PlayerScreen.kt`.
- **References:** Defined on line 1850; never invoked within `PlayerScreen.kt` or any other file.
- **Root Cause:** When portrait full player was assembled, `PlayerContent` directly called `CrimsonQueueCard` on line 555. `AeroQueueCard` was never wired into an `if (isAero)` branch or unified primitive.
- **Status:** **CONFIRMED DEAD CODE (55 lines).**

### Evidence B: `LyricsScrollView`
```bash
$ git grep -n "LyricsScrollView"
app/src/main/java/com/arclune/ui/player/PlayerScreen.kt:2433:private fun LyricsScrollView(
docs/phase-10a/01_LYRICS_DEEP_AUDIT.md:169: In PlayerScreen.kt, LyricsPanel renders LyricsScrollView...
```
- **Visibility:** `private fun LyricsScrollView(...)` in `PlayerScreen.kt`.
- **References:** Zero active callers. The only mention outside `PlayerScreen.kt` is historical documentation from Phase 10a.
- **Root Cause:** In Phase 4 (task P4-007), all lyrics rendering was migrated to the standalone `LyricsComponent.kt`. `LyricsPanel` (embedded, line 2270) and `MaximizedLyricsView` (full-screen, line 2381) call `LyricsComponent` directly. `LyricsScrollView` was left as an orphaned private function.
- **Status:** **CONFIRMED DEAD CODE (171 lines).**

### Evidence C: `LyricLineItem`
```bash
$ git grep -n "LyricLineItem"
app/src/main/java/com/arclune/ui/player/PlayerScreen.kt:2474:    LyricLineItem(
app/src/main/java/com/arclune/ui/player/PlayerScreen.kt:2577:    LyricLineItem(
app/src/main/java/com/arclune/ui/player/PlayerScreen.kt:2605:private fun LyricLineItem(
```
- **Visibility:** `private fun LyricLineItem(...)` in `PlayerScreen.kt`.
- **References:** Only called on lines 2474 and 2577 inside `LyricsScrollView`.
- **Status:** **CONFIRMED DEAD CODE (104 lines).**

> [!NOTE]
> Removing `LyricsScrollView` and `LyricLineItem` eliminates 275 lines of dead legacy code from `PlayerScreen.kt`, reducing file size by 10% without affecting runtime behavior.

---

## 5. Proposed Migration Table

The following table evaluates every proposed migration against the core requirements:

| # | Current Component & File Location | Current Theme-Specific Dependency | Proposed Semantic Replacement | Supports All 3 Themes? | Regression Risk & Mitigation |
| :-: | :--- | :--- | :--- | :-: | :--- |
| **1** | `CrimsonQueueCard`<br>`PlayerScreen.kt:555` | Hardcoded Crimson styling, border, and colors | Introduce shared `ArcluneQueueCard` in `ArclunePrimitives.kt` with theme branching for Crimson, Aero, and Sketch. | **Yes**<br>(Crimson, Aero, Sketch) | **Low.** Must ensure `onClick = { showQueueSheet = true }` is preserved and entire card remains clickable with 48dp min touch height. |
| **2** | `crimsonPress`<br>`PlayerScreen.kt:1655`<br>`MiniPlayer.kt:171` | Named after Crimson; wraps `arclunePress` | Replace with `arclunePress(interactionSource = ..., pressedScale = ...)` | **Yes**<br>(Fully supported) | **Zero.** `crimsonPress` is already a 1:1 forwarder to `arclunePress`. Identical runtime bytecode and spring physics. |
| **3** | `CrimsonIconButton`<br>`PlayerScreen.kt:761, 804, 1812` | Delegates to `ArcluneIconButton`, but bypassed in Aero | Upgrade `ArcluneIconButton` to support Aero glossy gradient and glass border; migrate callers to `ArcluneIconButton`. | **Yes**<br>(Once tokenized) | **Medium.** If `ArcluneIconButton` is used before adding Aero styling, Aero buttons will lose gloss. Must upgrade `ArcluneIconButton` first. |
| **4** | `CrimsonSeekBar`<br>`PlayerScreen.kt:1106, 1468` | Wraps `ArcluneSeekBar` | Call `ArcluneSeekBar` directly | **Yes**<br>(Already supported) | **Zero.** `CrimsonSeekBar` is a pure wrapper around `ArcluneSeekBar`. Eliminating wrapper preserves all Canvas drawing and haptics. |
| **5** | `SeekScrubber`<br>`PlayerScreen.kt:1452` | `if (isAero) AeroSeekBar else CrimsonSeekBar` | Call `ArcluneSeekBar` directly without branching | **Yes**<br>(Already supported) | **Zero.** Tokens resolve dynamically from `ArcluneTheme.seekBar`. 20Hz isolation via `currentPositionMsProvider` preserved. |
| **6** | `LyricSyncPanel`<br>`PlayerScreen.kt:1106` | Calls `CrimsonSeekBar` directly | Call `ArcluneSeekBar` directly | **Yes**<br>(Already supported) | **Zero.** Preserves `onOffsetCommit` on gesture release, range ±5000ms, and reset action. |
| **7** | `PlayerTopBar`<br>`PlayerScreen.kt:743-811` | `if (isAero)` for chevron, options button, and title string | Use `ArcluneIconButton`; replace redundant queueInfo color with `ArcluneTheme.colors.accent`; evaluate title string token. | **Yes** | **Low.** Retain distinct button sizes (38dp in Aero, 36dp in Crimson) via `customButtonSize` if visual fidelity requires. |
| **8** | `PlayerControlsRow`<br>`PlayerScreen.kt:1535-1715` | Entire transport row branched on `isAero` | Unify row using `ArcluneIconButton` with variants (`HERO_PRIMARY` for play/pause, `STANDARD` for previous/next, toggle variant for shuffle/repeat). | **Yes** | **Medium.** Must preserve animated play/pause transition, spring bounce, haptics, and distinct Aero green glossy hero styling. |
| **9** | `PlayerUtilityRow`<br>`PlayerScreen.kt:1752-1835` | Entire utility row branched on `isAero` | Replace `CrimsonFavoriteButton` with `ArcluneFavoriteButton`; replace inline pills and `AeroButton` with unified pill button/chip. | **Yes** | **Medium.** Visualizer and Lyrics pill styling must retain Aero accent/gloss while retaining Crimson/Sketch flat accent. |
| **10**| `AeroQueueCard`<br>`PlayerScreen.kt:1850` | Dead private composable | Consolidate glassmorphic design into `ArcluneQueueCard` and delete dead private function. | **N/A** | **Zero.** Confirmed 0 callers. |
| **11**| `LyricsScrollView`<br>`LyricLineItem`<br>`PlayerScreen.kt:2433-2709` | Dead legacy private composables | Delete dead code (275 lines) | **N/A** | **Zero.** Confirmed 0 callers. Active lyrics rendering handled by `LyricsComponent.kt`. |

---

## 6. Semantic Token Gaps & Architectural Insights

### Gap 1: `ArcluneIconButton` Lacks Aero Gloss Styling
In [ArclunePrimitives.kt:420-530](file:///home/saad/Arclune/app/src/main/java/com/arclune/ui/components/ArclunePrimitives.kt#L420-L530), `ArcluneIconButton` supports:
- Crimson / Default: flat elevated surface, accent fill, subtle border.
- Sketch: `if (isSketch)` applies organic shape (`ArcluneTheme.shapes.organicSmall`) and hand-drawn ink stroke (`SketchStroke`).
- **Missing:** When `variant == ArcluneThemeVariant.AERO`, `ArcluneIconButton` does **not** apply:
  - Glossy vertical gradient (`listOf(Color(0x401AA6C8), Color(0x20111822))` dark / `listOf(Color(0xEEFFFFFF), Color(0xD9E9FAFF))` light).
  - Glass border (`AeroGlassBorder` or `AeroDarkBorderStrong`).
  - Top gloss reflection arc (`drawCircle` gradient highlight).
  - Aqua / DeepSky ambient spot shadows (`shadow(ambientColor = AeroAqua, spotColor = AeroDeepSky)`).
  - Hero play button: Glossy fresh green gradient (`listOf(AeroFreshGreen, AeroLeafGreen)`).

> [!IMPORTANT]
> If `AeroIconButton` is replaced by `ArcluneIconButton` before `ArcluneIconButton` receives Aero styling, the Frutiger Aero player UI will be visually downgraded. `ArcluneIconButton` must be made genuinely theme-polymorphic first.

### Gap 2: Missing `ArcluneQueueCard` Shared Primitive
Currently, only `CrimsonQueueCard` exists in shared components. `AeroQueueCard` was implemented as a private function in `PlayerScreen.kt` and never wired up.
- **Solution:** Create `ArcluneQueueCard` in `ArclunePrimitives.kt` accepting `(queueInfo, title, artist, onClick, modifier)`.
- **Thematic Behavior:**
  - **Crimson:** `elevatedSurface`, `RoundedCornerShape(10.dp)`, `border.copy(alpha = 0.6f)`, accent text.
  - **Aero:** Glassmorphic card surface with `Icons.Outlined.QueueMusic` aqua icon, bold uppercase "UP NEXT", and sky/aqua accents.
  - **Sketch:** Paper card texture (`CardVariant.PAPER` or `CardVariant.OUTLINE`), organic shape, and ink border.

### Gap 3: Missing Semantic Utility Pill / Button
In `PlayerUtilityRow`, non-Aero uses inline `Row`s clipped with `RoundedCornerShape(20.dp)` for "Lyrics" and "Visualizer", while Aero uses `AeroButton` (`variant = ACCENT_GREEN` / `PRIMARY`).
- **Solution:** Use `ArcluneButton` with a `PILL` / `COMPACT` size variant, or create an `ArclunePlayerPill` that renders glossy pill buttons in Aero and flat accent pills in Crimson/Sketch.

### Gap 4: Player Top-Bar Title Bifurcation
At line 774: `text = if (isAero) "NOW PLAYING" else "FULL PLAYER"`.
- In the original design sheets:
  - Crimson full player uses `"FULL PLAYER"`.
  - Frutiger Aero full player uses `"NOW PLAYING"`.
- **Recommendation:** Add a `playerTitle: String` property to `ArcluneComponentTokens`, or keep a clean helper in `PlayerTopBar` deriving the title from `ArcluneTheme.config.variant`.

---

## 7. Regression Risks & Invariant Protection

```mermaid
flowchart LR
    subgraph Invariants Protected
        EXO["ArclunePlaybackService<br/>(Sole ExoPlayer Owner)"]
        QM["QueueManager & State<br/>(Unchanged)"]
        ISOL["20Hz State Isolation<br/>(Draw-phase only)"]
        ACC["48dp Touch Targets<br/>(Guaranteed)"]
        RM["Reduced Motion Snapping<br/>(Zero duration)"]
    end
```

| Invariant / System | Protection Requirement | Verification Strategy |
| :--- | :--- | :--- |
| **ExoPlayer Ownership** | `ArclunePlaybackService` must remain the sole owner of ExoPlayer. No UI component may reference ExoPlayer directly. | Code inspection: zero player service or ExoPlayer imports in UI changes. |
| **20Hz Isolation** | `SeekScrubber` and position updates must NOT trigger full `PlayerScreen` or `PlayerContent` recompositions. | Keep `currentPositionMsProvider: () -> Long` lambda boundary. In `ArcluneSeekBar`, position is read exclusively during the Canvas draw phase. |
| **Touch Target Accessibility** | Minimum 48dp x 48dp touch bounds must be maintained across all buttons. | `ArcluneIconButton` and `ArcluneSeekBar` already enforce `minWidth = 48.dp, minHeight = 48.dp`. Replacing `AeroIconButton` (which used 36-42dp without min size) actually *improves* compliance. |
| **Reduced Motion** | Snapping behavior on touch press and play/pause icon changes must be respected when `isReducedMotion == true`. | `arclunePress` automatically checks `ArcluneTheme.isReducedMotion` and applies `snap()`. |
| **Queue & Lyrics Logic** | Tapping the queue card or queue button must open `QueueBottomSheet`. Lyrics sync offset commitment on drag end must be preserved. | Robolectric behavioral tests asserting modal sheet state transitions and offset commits. |
| **Shared Artwork Continuity** | UI.3A.1 mini-player ↔ full-player shared artwork transition and Coil cache key identity must NOT be altered. | `PlayerExpansionTransitionTest.kt` must remain 100% green without modification. |

---

## 8. Exact Implementation Scope for UI.3A.2 (When Approved)

When approved for implementation, the changes will be strictly scoped to the following file edits:

### 1. Upgrade `ArclunePrimitives.kt`
- Add theme-aware Aero styling to `ArcluneIconButton`:
  - When `variant == ArcluneThemeVariant.AERO`, draw glossy vertical gradient, glass border, gloss highlight circle, and aqua/sky shadows.
  - When `variant == IconButtonVariant.HERO_PRIMARY` in Aero, apply `listOf(AeroFreshGreen, AeroLeafGreen)` gradient with white icon.
- Introduce `ArcluneQueueCard`:
  ```kotlin
  @Composable
  fun ArcluneQueueCard(
      queueInfo: String?,
      title: String?,
      artist: String?,
      onClick: (() -> Unit)? = null,
      modifier: Modifier = Modifier
  )
  ```
  Consolidating `CrimsonQueueCard` styling (Crimson), `AeroQueueCard` styling (Aero), and `ArcluneCard(CardVariant.PAPER)` styling (Sketch).
- Deprecate `crimsonPress` in favor of `arclunePress`.

### 2. Refactor `PlayerScreen.kt`
- Replace `CrimsonQueueCard` (line 555) with `ArcluneQueueCard`.
- Replace `crimsonPress` (line 1655) with `arclunePress`.
- Replace `CrimsonSeekBar` (line 1106, 1468) and `AeroSeekBar` (line 1453) with `ArcluneSeekBar`.
- Eliminate the `if (isAero) AeroSeekBar else CrimsonSeekBar` branch in `SeekScrubber`.
- Unify `PlayerTopBar`:
  - Replace chevron and options branching with `ArcluneIconButton`.
  - Replace redundant queueInfo color branching with `ArcluneTheme.colors.accent`.
- Unify `PlayerControlsRow`:
  - Replace the branched 5-button layouts with unified `ArcluneIconButton` instances that render Aero gloss in Aero, flat crimson accent in Crimson, and organic sketch styling in Sketch.
- Unify `PlayerUtilityRow`:
  - Replace `CrimsonFavoriteButton` with `ArcluneFavoriteButton`.
  - Replace `CrimsonIconButton` with `ArcluneIconButton`.
- Remove dead code:
  - Delete `AeroQueueCard` (lines 1850-1905).
  - Delete `LyricsScrollView` (lines 2433-2604).
  - Delete `LyricLineItem` (lines 2605-2709).
  - Remove unused imports (`CrimsonQueueCard`, `CrimsonSeekBar`, `CrimsonIconButton`, `AeroSeekBar`, `AeroFreshGreen`, `AeroWater`).

### 3. Clean up `MiniPlayer.kt`
- Replace `.crimsonPress(...)` (line 171) with `.arclunePress(...)`.
- Remove unused `crimsonPress` import.

---

## 9. Concrete Verification, Test, and Build Plan

### 9.1 Existing Automated Tests to Run
The following existing test suites verify that core primitives, tokens, and playback transitions remain intact:

```bash
# 1. Primitives behavioral test suite (SeekBar, IconButton, FavoriteButton, Card, Chip)
./gradlew testDebugUnitTest --tests "com.arclune.ui.theme.ArclunePrimitivesTest"

# 2. Design tokens & theme contract tests
./gradlew testDebugUnitTest --tests "com.arclune.ui.theme.Phase1DesignTokensTest"
./gradlew testDebugUnitTest --tests "com.arclune.ui.theme.SketchThemeContractTest"
./gradlew testDebugUnitTest --tests "com.arclune.ui.theme.Phase5MotionTokensTest"
./gradlew testDebugUnitTest --tests "com.arclune.ui.theme.Phase6SystemAccessibilityTest"

# 3. Mini-player expansion & shared artwork transition suite (from UI.3A.1)
./gradlew testDebugUnitTest --tests "com.arclune.ui.player.PlayerExpansionTransitionTest"

# 4. Player UI & lyrics synchronization suites
./gradlew testDebugUnitTest --tests "com.arclune.ui.player.PlayerUiLogicTest"
./gradlew testDebugUnitTest --tests "com.arclune.ui.player.LyricsComponentTest"
./gradlew testDebugUnitTest --tests "com.arclune.ui.player.LyricsSynchronizationTest"
```

### 9.2 Additional Tests Required for UI.3A.2
To prove that decoupling does not regress theme fidelity, new unit tests must be added to `ArclunePrimitivesTest.kt` or a new `PlayerThemeDecouplingTest.kt`:

1. **`arcluneQueueCard_thematicPolymorphism`**:
   - Render `ArcluneQueueCard` in Crimson, Aero, and Sketch themes.
   - Assert `onClick` triggers callback in all themes.
   - Assert queue info, title, and artist text nodes publish correct semantics.
2. **`arcluneIconButton_aeroGlossParity`**:
   - Render `ArcluneIconButton` under `ArcluneThemeVariant.AERO`.
   - Verify that primary variant resolves green accent and standard variant resolves aero aqua/sky styling.
   - Verify 48dp minimum touch bounds are maintained.
3. **`seekScrubber_unification`**:
   - Verify that `SeekScrubber` renders `ArcluneSeekBar` with identical fraction and drag callbacks across Crimson, Aero, and Sketch without triggering recompositions outside `SeekScrubber`.
4. **`lyricSyncPanel_commitsOffsetAcrossThemes`**:
   - Verify that dragging and releasing the seek bar in `LyricSyncPanel` commits the exact calculated offset `(-5000L..5000L)` in both Aero and Crimson themes.

### 9.3 Build Verification
```bash
# Clean debug compilation
./gradlew assembleDebug

# Git diff formatting check
git diff --check
```

---

## 10. Unresolved Questions & Confirmed Findings

### Confirmed Findings (Forensically Verified)
1. **Wrappers are Pass-Throughs:** `CrimsonSeekBar` and `AeroSeekBar` both call `ArcluneSeekBar` verbatim. Removing their calls from `PlayerScreen` has zero behavioral impact.
2. **`crimsonPress` is an Alias:** `crimsonPress` in `ArclunePrimitives.kt` calls `arclunePress`. Replacing it is a 100% safe drop-in.
3. **Dead Code Confirmed:** `AeroQueueCard`, `LyricsScrollView`, and `LyricLineItem` have zero callers across the entire repository and can be safely deleted.
4. **Redundant Color Branching:** In `PlayerTopBar`, `if (isAero) (if (dark) AeroAqua else AeroDeepSky) else colors.accent` is identical to `ArcluneTheme.colors.accent`.
5. **Aero Styling Gap in `ArcluneIconButton`:** `ArcluneIconButton` does not yet contain Aero glassmorphic styling, which explains why previous developers duplicated control rows rather than using the shared primitive.

### Open Questions for Implementation Review
1. **Top Bar Header Text:** Should the top-bar title remain theme-specific (`"NOW PLAYING"` for Aero, `"FULL PLAYER"` for Crimson/Sketch), or should it be standardized across all themes to `"NOW PLAYING"`?
   - *Recommendation:* Keep the subtle theme character by deriving the label from `ArcluneTheme.config.variant` or a `playerTitle` token, preserving the design sheet fidelity.
2. **Queue Card in Landscape:** `PlayerContent` currently renders `CrimsonQueueCard` only in portrait mode (`else` branch for landscape renders controls on the right column without a queue card preview).
   - *Recommendation:* Maintain this existing layout architecture per Preservation Requirement 3 ("Do not modify: Player layout or navigation architecture").

---

## 11. Conclusion & Stop Condition

This audit report completes the Phase 1 Read-Only Audit for **UI.3A.2**. All targets have been inspected, dependencies mapped, dead code confirmed, and a clear architectural path established.

**Status:** Awaiting review and explicit approval before any code modifications are made.
