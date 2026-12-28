# Third-Party Licenses and Attributions

Arclune is licensed under the **GNU General Public License v3.0 (GPL-3.0)** (see [LICENSE](LICENSE)).

## Reused & Adapted GPL-3.0 Components

The following playback, InnerTube, and stream-resolution components in Arclune incorporate or adapt code from **BeatWave v6.1.1** (GPL-3.0) and its upstream foundations **vivi-music** / **ViMusic** (GPL-3.0):

- **YouTube Music InnerTube Client Profiles, Request Construction, VisitorData Seeding/Rotation & Stream Resolution**
  - Upstream origin: BeatWave v6.1.1 (`YouTubeClient.kt`, `InnerTube.kt`, `YTPlayerUtils.kt`, `BotDetectionMitigator.kt`) and Vivi Music / ViMusic (`innertube`).
  - License: **GNU General Public License v3.0 (GPL-3.0)**.
  - Arclune files:
    - `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicClient.kt`
    - `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicModels.kt`
    - `app/src/main/java/com/arclune/data/discovery/ytm/YouTubeMusicStreamResolver.kt`
  - Modifications: Adapted from Ktor/kotlinx.serialization to Arclune's OkHttp + Gson stack, integrated with Arclune's `YouTubeMusicProvider`, `PlaybackResolutionCoordinator`, and `ArclunePlaybackService`, and scoped to non-ciphered, non-DRM-circumventing direct audio streams.

- **Media3 ResolvingDataSource, CacheDataSource, Chunked Subrange & HTTP 403/410 Recovery**
  - Upstream origin: BeatWave v6.1.1 (`MusicService.kt`) and Vivi Music.
  - License: **GNU General Public License v3.0 (GPL-3.0)**.
  - Arclune files:
    - `app/src/main/java/com/arclune/playback/service/ArclunePlaybackService.kt`
    - `app/src/main/java/com/arclune/playback/PlaybackControllerImpl.kt`
  - Modifications: Integrated with Arclune's `ArclunePlaybackService` (`MediaSessionService`), `QueueManager`, `AudioSessionBroadcaster`, and `YouTubeMusicStreamResolver` using `OkHttpDataSource.Factory` (or `DefaultHttpDataSource`), bounded `SimpleCache` playback cache, `10 MB` chunked `DataSpec.subrange`, and 403/410 stream invalidation + retry.

---

## Third-Party Libraries (Not GPL-Licensed)

The following libraries are used under their own permissive licenses (compatible with GPL-3.0):

- **AndroidX / Jetpack** (Core, Lifecycle, Activity, Navigation, Room, WorkManager, Compose, Media3 ExoPlayer & Session) — **Apache License 2.0**
- **Kotlin & Kotlinx Coroutines** — **Apache License 2.0**
- **Dagger / Hilt** — **Apache License 2.0**
- **OkHttp & OkHttp Logging Interceptor** (`com.squareup.okhttp3`) — **Apache License 2.0**
- **Retrofit & Converter-Gson** (`com.squareup.retrofit2`) — **Apache License 2.0**
- **Gson** (`com.google.code.gson`) — **Apache License 2.0**
- **Coil** (`io.coil-kt`) — **Apache License 2.0**
- **JUnit 4** — **Eclipse Public License 1.0 (EPL-1.0)**
- **Google Truth** — **Apache License 2.0**
- **Robolectric** — **MIT License**
- **Mockito / Mockito-Kotlin** — **MIT License**
