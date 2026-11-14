# ARCLUNE ANDROID — PHASE 10B
# DELIVERABLE 02: LYRICS ENGINE OVERHAUL & SYNCHRONIZATION IMPLEMENTATION

**Package:** `com.arclune.redesigned`  
**Core Files Modified:**
- `app/src/main/java/com/arclune/data/lyrics/AmllLyricsProvider.kt`
- `app/src/main/res/xml/network_security_config.xml`
- `app/src/main/AndroidManifest.xml`
- `app/src/main/java/com/arclune/data/lyrics/NetEaseLyricsProvider.kt`
- `app/src/main/java/com/arclune/data/repository/LyricsRepositoryImpl.kt`
- `app/src/main/java/com/arclune/ui/player/LyricsComponent.kt`
- `app/src/main/java/com/arclune/data/lyrics/LyricsCandidateResolver.kt`
**Investigation Findings Addressed:** Broken AMLL query parameters, KuGou cleartext HTTP crash, NetEase abroad hex crash, plain text line dropping, instrumental gap highlight locking, 8s resolver wait.  
**Status:** Implemented & Verified

---

## 1. IMPLEMENTED ARCHITECTURAL CHANGES

### 1.1 AMLL Upstream Contract Alignment
In `AmllLyricsProvider.kt`:
- **The Defect:** Android client was querying `https://api.amll.dev/v1/lyrics/search?musicName={title}&artistName={artist}`. The official AMLL OpenAPI specification explicitly defines `q` as the required query parameter. The upstream server returned `HTTP 400 Invalid query parameters`.
- **The Fix:** Updated query construction to pass `q = "$title $artist".trim()`.
- **Result:** Live curl verification returns HTTP 200 with 79+ TTML candidate items carrying genuine word-level `<span begin="..." end="...">` syllable timestamps for popular tracks.

### 1.2 KuGou Cleartext Security Exception
In `app/src/main/res/xml/network_security_config.xml` & `AndroidManifest.xml`:
- **The Defect:** Android 9+ default cleartext restrictions threw `CLEARTEXT communication to mobilecdn.kugou.com not permitted by network security policy`. KuGou's HTTPS endpoint uses an invalid/self-signed SSL certificate (curl exit code 60).
- **The Fix:** In strict adherence to security boundaries, global cleartext was NOT enabled. Instead, a narrowly scoped `network_security_config.xml` was created restricting plain HTTP strictly to `mobilecdn.kugou.com` and `m.kugou.com`.

### 1.3 NetEase Overseas Hex Payload Fallback
In `NetEaseLyricsProvider.kt`:
- **The Defect:** When queried from overseas/abroad IP addresses, NetEase returns `{"result":"<hex string>", "abroad":true}`. Calling `root.getAsJsonObject("result")` threw `IllegalStateException: Not a JSON Object: "<hex>"`.
- **The Fix:** Added structural verification `val resultElem = root.get("result"); if (resultElem == null || !resultElem.isJsonObject) return null`. When abroad hex encryption is detected, it cleanly falls back to `/api/search/get` immediately without throwing.

### 1.4 Plain Lyrics Line Preservation
In `LyricsRepositoryImpl.kt`:
- **The Defect:** `lyricsStateToLines` mapped `LyricsState.Plain` to `emptyList()`. Any caller requesting lines for tracks with plain lyrics received an empty list.
- **The Fix:** `LyricsState.Plain` is mapped to structured `LyricsLine` instances with sentinel timestamp `-1L`, preserving individual lyric rows without fabricating fake timestamps.

### 1.5 Instrumental Gap Boundary Calculation
In `LyricsComponent.kt` (`findActiveLineIndex`):
- **The Defect:** Binary search matched the last line where `timeMs <= positionMs`. During long instrumental solos (e.g. 40s), the preceding line remained highlighted in bright Crimson with glowing text.
- **The Fix:** When `matchedLine.endMs` (or the last word's `endMs`) is defined, the algorithm checks `if (positionMs > lineEndMs && positionMs < lines[result + 1].timeMs) return -1`. This ensures the active highlight clears during instrumental pauses, matching Apple Music behavior.

### 1.6 Resolver Latency Reduction
In `LyricsCandidateResolver.kt`:
- Reduced `perProviderTimeoutMs` from 8,000 ms to 4,000 ms, halving the maximum wait time for slow providers like OVH.
