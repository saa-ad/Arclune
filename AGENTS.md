# ARCLUNE — AGENT INSTRUCTIONS

## Project Identity
- ARCLUNE is an offline-first Android music player.
- The Master Design Specification is authoritative for UI/UX.
- Preserve the existing architecture and completed phases.
- Implement only the requested phase/slice. Do not add future-phase functionality.

## Architecture Rules
- UI → ViewModel → Use Case → Repository → Data Source.
- Playback UI/ViewModels never own ExoPlayer directly.
- ArclunePlaybackService owns ExoPlayer and MediaSession.
- MediaStore is the source of truth for device media.
- Room stores app-owned state only.
- SongSource.DEVICE and SongSource.ARCLUNE_DOWNLOAD are unified local media.
- SongSource.PREVIEW is transient catalog preview playback only.
- Do not create a second playback engine.

## Online/Download Rules
- Discovery must use authorized provider APIs.
- Never scrape, rip, bypass DRM, or turn preview URLs into full-track downloads.
- iTunes previewUrl is preview playback only.
- Downloads require an explicitly authorized downloadable source.

## Design Rules
- Treat Design_Sheet/ARCLUNEDS.png as the visual source of truth.
- Do not redesign frozen implementations.
- Preserve locked palette, typography character, artwork language, lyrics, visualizer, navigation, spacing, components, states, and motion language.
- Respect accessibility, adaptive layouts, reduced motion, and touch targets.

## Reliability Rules
- Do not trust another agents claim that a bug is fixed.
- Inspect the current repository state before changing anything.
- Preserve working behavior.
- Handle lifecycle, cancellation, stale callbacks, missing files, and process death explicitly where relevant.

## Verification
- Run focused tests for changed code.
- Run ./gradlew testDebugUnitTest.
- Run ./gradlew assembleDebug.
- Run git diff --check.
- Inspect git diff before committing.
- Runtime/UI/playback fixes require real-device verification when an ADB device is available.
- Never claim a runtime fix is verified from compilation alone.

## Git Rules
- Never reset, discard, or overwrite unrelated user work.
- Do not amend historical commits unless explicitly requested.
- Keep commits scoped and use conventional commit messages.
