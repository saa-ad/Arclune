# ARCLUNE ANDROID — PHASE 10A
# WORKSTREAM H: PHASE 10B COMPREHENSIVE TEST STRATEGY & VERIFICATION MATRIX

**Target Package:** `com.arclune.redesigned`  
**Branch:** `new-arclune-redesigned`  
**Execution Environments:** Local JVM, Waydroid (x86_64, API 33), Physical Device (API 35)  
**Investigation Date:** November 2026  
**Status:** Audit & Architecture Planning Only (No production code modified)

---

## 1. TESTING PHILOSOPHY & OBJECTIVES

The core principle established in Phase 10A is that **passing automated compilation or green unit tests alone does not guarantee a release-ready music player**. The existing 35 test suites passed cleanly while release-blocking playback delays (8s+), broken lyrics, and absent search capabilities existed in the application.

Phase 10B must enforce a **Multi-Tiered Verification Matrix** combining:
1. **Deterministic Unit Tests** (Robolectric / Mockito / Turbine for coroutines and Flows).
2. **Compose UI Component Tests** (`createComposeRule` for state transitions, recomposition, and layout).
3. **End-to-End Runtime Instrumentation Tests** on Waydroid (real media playback, IPC, network resilience).
4. **Perceptual Listening & Latency Benchmarks** (measuring wall-clock audio delivery and acoustic sync).

---

## 2. MULTI-TIERED VERIFICATION MATRIX

```mermaid
graph TD
    subgraph Tier1["Tier 1: Unit & Domain Tests (Local JVM)"]
        UT1["TTML & Syllable Parser Tests"]
        UT2["Asynchronous Queue Resolver Tests"]
        UT3["Unified Search Flow & Debounce Tests"]
        UT4["Progressive Discovery Timeout Tests"]
    end

    subgraph Tier2["Tier 2: Compose UI Tests (Robolectric / AndroidX)"]
        UI1["Library Hierarchy & Tab Switching Test"]
        UI2["Lyrics Word Highlight & Autoscroll Test"]
        UI3["Search Filter Chips & Badging Test"]
    end

    subgraph Tier3["Tier 3: Runtime Integration (Waydroid ADB)"]
        IT1["Single-Track Resolution Latency (<350ms)"]
        IT2["Volume Ramp Audit (No 2s Silence)"]
        IT3["KuGou & AMLL Network Security Validation"]
    end

    subgraph Tier4["Tier 4: Perceptual Verification"]
        PV1["Vocal Transient Lyric Alignment Check"]
        PV2["Gapless / Clean Track Transition Audio Check"]
    end

    Tier1 --> Tier2
    Tier2 --> Tier3
    Tier3 --> Tier4
```

---

## 3. UNIT TESTING SPECIFICATION FOR PHASE 10B

### 3.1 Playback Controller & Asynchronous Resolver Tests

**Target Class:** `PlaybackControllerImplTest.kt` & `SongResolverTest.kt`

| Test Case Name | Objective / Scenario | Pass Criteria |
|---|---|---|
| `testImmediateSingleTrackResolution` | Tap song 0 in a 25-song playlist | `resolveSingle` called for song 0; `controller.prepare()` and `play()` called in < 50ms without waiting for songs 1..24 |
| `testBackgroundQueueResolutionOrder` | Background resolution begins after track 0 plays | Resolves `startIndex + 1` first, followed by `startIndex - 1`, updating the queue asynchronously |
| `testRapidTrackTapCancellation` | User rapidly taps track A then track B | Job for track A is cleanly cancelled; track B begins playback immediately without mutex deadlock |
| `testVolumeInstantAudibility` | Media transition event fired | `player.volume` is immediately set to `1.0f` or achieves `1.0f` in $\le$ 50ms (never muted for 2000ms) |

### 3.2 Lyrics Parser & Pipeline Tests

**Target Class:** `TtmlLyricsParserTest.kt`, `LrcLyricsParserTest.kt`, `LyricsCandidateResolverTest.kt`

| Test Case Name | Objective / Scenario | Pass Criteria |
|---|---|---|
| `testAmllTtmlWordLevelParsing` | Parse AMLL XML with `<span begin="00:12.30" end="00:12.80">` | Returns `WordLyric` objects with accurate millisecond boundaries |
| `testInstrumentalGapHandling` | 40-second instrumental interlude between line 1 and 2 | `findActiveLineIndex` returns `null` or idle state between `line1.endMs` and `line2.startMs` |
| `testPlainLyricsPreservation` | Plain lyrics received from provider | Transformed into structured plain lines; never dropped to empty list or dumped unformatted |
| `testProviderPriorityOrder` | Both AMLL (word-sync) and LRCLIB (line-sync) return | Candidate resolver selects AMLL due to higher `LyricsFormatCapability.WORD_SYNC` score |

### 3.3 Search & Discovery Progressive Flow Tests

**Target Class:** `SearchViewModelTest.kt` & `CompositeDiscoveryDataSourceTest.kt`

| Test Case Name | Objective / Scenario | Pass Criteria |
|---|---|---|
| `testSearchDebounce300ms` | User types 5 characters within 200ms | Only 1 network request fired; intermediate queries cancelled |
| `testUnifiedSearchResultsMerge` | Query matches 2 local songs and 10 online songs | Emits local songs instantly (<10ms), followed by merged ranked results with provider badges |
| `testIsolatedProviderTimeout` | Provider X hangs for 10s; Provider Y returns in 300ms | Provider Y results emitted at 300ms; total flow completes at 3.5s without crashing |

---

## 4. COMPOSE UI COMPONENT TESTING SPECIFICATION

### 4.1 Library Navigation Hierarchy Test (`LibraryScreenTest.kt`)

```kotlin
@Test
fun verifyLibraryTopShelfContainsFavoritesAndPlaylists() {
    composeTestRule.setContent {
        LibraryScreen(viewModel = fakeLibraryViewModel, ...)
    }

    // Verify top shelf cards
    composeTestRule.onNodeWithText("Favorites").assertIsDisplayed()
    composeTestRule.onNodeWithText("Playlists").assertIsDisplayed()
    
    // Verify tabs
    composeTestRule.onNodeWithText("Downloads").assertIsDisplayed()
    composeTestRule.onNodeWithText("Songs").assertIsDisplayed()
    composeTestRule.onNodeWithText("Albums").assertIsDisplayed()
    composeTestRule.onNodeWithText("Artists").assertIsDisplayed()
}
```

### 4.2 Lyrics Active Highlighting Test (`LyricsComponentTest.kt`)

- Verify that when `playbackPositionMs` falls within a word's `[beginMs, endMs]`, that specific word's Composable receives the active Crimson highlight.
- Verify that during an instrumental pause, the scroll view holds position without falsely highlighting the previous line.

---

## 5. RUNTIME VALIDATION SCRIPT (WAYDROID / ADB)

The following test harness script will be executed in Phase 10B to measure empirical latency:

```bash
#!/usr/bin/env bash
set -e

echo "=== BENCHMARKING TAP-TO-AUDIO LATENCY ON WAYDROID ==="
# Clear logcat buffer
adb logcat -c

# Simulate song tap on screen
adb shell input tap 300 365

# Capture timestamps of tap vs ExoPlayer READY state
TAP_TIME=$(date +%s%3N)
adb logcat -v time -s ArclunePlayback ExoPlayerImpl | grep -m 1 "BUFFERING -> READY" &
WAIT_PID=$!
wait $WAIT_PID
READY_TIME=$(date +%s%3N)

ELAPSED=$((READY_TIME - TAP_TIME))
echo "Measured Tap-to-Audio Latency: ${ELAPSED} ms"

if [ "$ELAPSED" -lt 500 ]; then
    echo "✅ PASS: Latency < 500ms benchmark satisfied!"
else
    echo "❌ FAIL: Latency exceeded 500ms benchmark!"
fi
```

---

## 6. PERCEPTUAL & MANUAL LISTENING CHECKLIST

Before any release candidate approval, the following manual acoustic checks must be passed:

1. **Volume Attack Check**:
   - Play a song with a punchy intro (e.g. drum snare at 0.0s).
   - Verify that the first transient is fully audible and not truncated by a fade-in ramp.
2. **Track Switching Click/Pop Check**:
   - Rapidly skip tracks 10 times in succession.
   - Verify that no audible digital clicks, pops, or audio buffer underflows occur.
3. **Lyric Syllable Synchronization Check**:
   - Play a known vocal track (e.g. *Taylor Swift - Cruel Summer* or *Lemon - Kenshi Yonezu*).
   - Visually observe word-level text highlighting while listening to vocals.
   - Timing discrepancy must be within $\pm 75$ ms of vocal utterance.
