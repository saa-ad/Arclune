# Deliverable 09 — Known Issues and Limitations

## 1. Upstream Provider Constraints

### 1.1 KuGou Music & Lyrics CDN
- **Network Protocol:** KuGou's mobile CDN servers (`mobilecdn.kugou.com` and `m.kugou.com`) do not support modern TLS (HTTPS requests encounter invalid or self-signed certificate errors).
- **Mitigation in Phase 10B:** Scoped `network_security_config.xml` strictly permits cleartext HTTP for these two domain names only. Global cleartext remains blocked (`cleartextTrafficPermitted="false"`).
- **Residual Risk:** If KuGou changes domain endpoints or completely deprecates HTTP endpoints, lyrics fetching for KuGou candidates will fail gracefully and fall back to NetEase/AMLL.

### 1.2 NetEase Overseas Geoblocking
- **Response Format:** Queries originating from outside Mainland China often return `{"result":"<hex_encrypted_payload>", "abroad":true}` on modern endpoints.
- **Mitigation in Phase 10B:** Added `resultElem.isJsonObject` defensive guards. When `abroad: true` is detected or the result is a raw string/hex payload, the provider cleanly activates the `/api/search/get` fallback route.

### 1.3 AMLL OpenAPI Rate Limits
- **Endpoint:** `https://amll.dev/api/ttml/search?q={query}`
- **Constraint:** AMLL is a community-hosted service subject to occasional upstream latency spikes.
- **Mitigation in Phase 10B:** Provider timeout was reduced to 4,000ms. If AMLL does not respond within this window, the waterfall moves immediately to secondary providers without blocking playback or UI.

---

## 2. Platform & Hardware Boundaries

### 2.1 Android Audio Session IDs on Virtualized Hardware
- In virtualized or containerized Android environments (such as Waydroid or certain emulators), the audio HAL may return dummy or constant `audioSessionId` values (e.g., 0 or 1409).
- The visualizer fallback controller gracefully handles missing PCM captures by rendering ambient synthesized waveforms.
- On physical devices (e.g. Samsung Galaxy M21), real hardware audio sessions are bound via `ArclunePlaybackService`.

### 2.2 Storage Permissions on Android 13+ (API 33+)
- Android 13 introduced `READ_MEDIA_AUDIO` replacing `READ_EXTERNAL_STORAGE`.
- `PermissionManager` handles both paths conditionally based on `Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU`.

---

## 3. Preserved Architecture & Zero-Touch Areas

1. **ExoPlayer Playback Engine:** Single engine owned exclusively by `ArclunePlaybackService`. No secondary engines created.
2. **Database Version:** Version 1 maintained with zero migrations.
3. **Master Design Identity:** Palette (`#7A0C16`), typography, and obsidian backgrounds remain preserved and uncompromised.
4. **Production Keystore:** Signing material in `releases/` untouched.
