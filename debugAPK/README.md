# ARCLUNE — Debug APKs

This directory holds **only** the latest phase-specific debug APK builds required for manual device playtesting and distribution through a **dedicated APK-only GitHub repository** (not the full ARCLUNE source repository).

## Contents

- `arclune-redesigned-v2.0.0-vc2-playlist-bookmarks-debug.apk` — Debug build (`com.arclune.redesigned`, `versionName = 2.0.0`, `versionCode = 2`) for manual playtesting of the Search Ranking, Playability, Discover Cleanup, Your Activity Redesign, Settings Responsive Layout, Immersive Playlist Detail, and Unified Bookmarks phases.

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
  adb install -r debugAPK/arclune-redesigned-v2.0.0-vc2-playlist-bookmarks-debug.apk
  ```
- Package ID is `com.arclune.redesigned`, so it installs side-by-side with the stable build (`com.arclune`).

## Distribution Scope

Only the contents of `debugAPK/` (the `.apk` and this `README.md`) should be published to a **separate, APK-only GitHub repository**. Never push the full ARCLUNE source repository or its Git history as part of APK distribution.
