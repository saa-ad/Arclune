# ARCLUNE — Debug APKs

This directory holds **only** the latest phase-specific debug APK builds required for manual device playtesting and distribution through a **dedicated APK-only GitHub repository** (not the full ARCLUNE source repository).

## Contents

- `arclune-redesigned-v2.1.0-vc3-queue-reorder-settings-debug.apk` — Debug build (`com.arclune.redesigned`, `versionName = 2.1.0`, `versionCode = 3`) for manual playtesting of Playback Selection & Context Provenance, Intelligent Single-Song Queue Recommendations, Full-Version Search Lifecycle, Playlist Hold-and-Drag Reordering, Redesigned Settings & Learn ARCLUNE Help Center, Search Filter Cleanup, Provider-Label Hiding, Public Spotify/Apple Music/Tracklist Playlist Import, and Canonical Bookmarks Consolidation.

## Naming Convention

```
arclune-redesigned-v<versionName>-vc<versionCode>-<phase-id>-debug.apk
```

Only the latest required playtest APK is kept here unless multiple builds are explicitly needed for side-by-side comparison. Do **not** place Gradle outputs, intermediates, mapping files, logs, or source files in this directory.

## When to Update

- Only build and copy a debug APK here **after a phase that explicitly requires manual device playtesting**.
- Do **not** rebuild/copy automatically after every phase.
- Verify the APK exists, is non-empty, and is well below GitHub's 100 MB per-file limit before distributing.

## Build & Copy Workflow

```bash
./gradlew assembleDebug
rm -f debugAPK/*.apk
cp app/build/outputs/apk/debug/app-debug.apk \
   debugAPK/arclune-redesigned-v<versionName>-vc<versionCode>-<phase-id>-debug.apk
```

## Installing on a Device

- **Direct download:** Open the dedicated APK-only GitHub repo on your Android device, download the `.apk`, and install it (enable *Install unknown apps* if prompted).
- **Via ADB:**
  ```bash
  adb install -r debugAPK/arclune-redesigned-v2.1.0-vc3-queue-reorder-settings-debug.apk
  ```
- Package ID is `com.arclune.redesigned`, so it installs side-by-side with the stable build (`com.arclune`).

## Distribution Scope

Only the contents of `debugAPK/` (the `.apk` and this `README.md`) should be published to a **separate, APK-only GitHub repository**. Never push the full ARCLUNE source repository or its Git history as part of APK distribution.
