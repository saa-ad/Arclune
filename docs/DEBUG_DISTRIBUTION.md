# Arclune — Local Wi-Fi Debug APK Distribution

Distribute locally built Arclune debug APKs (`com.arclune.redesigned`) directly to Android devices over your local Wi-Fi network without USB cables, ADB, GitHub Releases, or cloud hosting.

## Prerequisites

- **Same Wi-Fi / LAN network:** Your development laptop and your Android device must be connected to the same local network, with client/AP isolation disabled on the router/hotspot.
- **Fish shell:** `fish` installed on the development machine.
- **Python 3:** `python3` available in `PATH` (uses Python 3 standard library only — no third-party Python packages or Node.js required).
- **Android build environment:** Working Gradle wrapper (`./gradlew`) and local Android SDK build-tools (`aapt2` and `apksigner` are used automatically when present).

## Starting the Server

From the repository root (`/home/saad/Arclune`), run:

```fish
fish tools/share-debug.fish
```

This runs `./gradlew :app:assembleDebug`, validates [app-debug.apk](file:///home/saad/Arclune/app/build/outputs/apk/debug/app-debug.apk) (existence, non-empty size, ZIP integrity, package ID `com.arclune.redesigned`, SDK signing certificate, and SHA-256), discovers your reachable private LAN IPv4 address, generates an ephemeral per-session token, prints a terminal QR code, and starts a temporary local HTTP server on an open port.

### Custom Port Mode

To bind a specific available TCP port (instead of automatic port selection):

```fish
fish tools/share-debug.fish --port 8765
```

### `--no-build` Mode

If you already ran a build and only want to re-share the existing APK immediately:

```fish
fish tools/share-debug.fish --no-build
```

In `--no-build` mode, the script still validates that `app/build/outputs/apk/debug/app-debug.apk` exists, is non-empty, passes ZIP/APK integrity checks, and reports its version, timestamp, signer digest, and SHA-256 before serving.

To display CLI usage:

```fish
fish tools/share-debug.fish --help
```

## QR Scanning

1. Wait for Gradle to finish and display the QR code and `Download Page:` URL in the terminal.
2. Open your Android device's Camera app, Google Lens, or a QR scanner.
3. Point it at the terminal QR code and tap the detected `http://<LAN-IP>:<PORT>/s/<token>` link.
4. If your terminal font distorts block characters, open the printed `Download Page:` URL directly in your Android browser.

## Downloading and Installing

1. The QR link opens the Arclune local download page showing the app ID (`com.arclune.redesigned`), version name, version code, file size, build timestamp, and SHA-256 checksum.
2. Tap **Download Arclune-debug.apk**.
   - The server delivers the file with MIME type `application/vnd.android.package-archive`, stable filename `Arclune-debug.apk`, and HTTP byte-range support for reliable browser downloads.
3. Open the downloaded file from the browser notification or Android Files app.
4. Confirm **Update** (or **Install**) in Android's system package installer.

### Android Installation Permission

On first install from a given browser (such as Chrome or Firefox), Android asks you to enable **Install unknown apps** for that specific browser:

- Tap **Settings** on the prompt, toggle **Allow from this source**, and return to complete installation.

## Same-Network Requirements & Security Model

- **Local LAN only:** The server binds to your laptop's discovered private LAN IPv4 address and never creates public tunnels or uploads APKs externally.
- **Per-session access token:** Every launch generates a fresh high-entropy token kept only in memory (`http://<LAN-IP>:<PORT>/s/<token>`). Routes without the active token return `404`, and no arbitrary filesystem paths are accessible.
- **Same Wi-Fi required:** Devices on mobile data, a guest Wi-Fi VLAN with AP isolation enabled, or a different subnet cannot reach the temporary server.

## Firewall Troubleshooting

The distribution tool does **not** touch system firewall rules or request root privileges. If your phone times out opening the URL:

1. Check whether `ufw`, `firewalld`, or `iptables` blocks incoming TCP connections on your laptop.
2. Either pick a port you already allow with `--port <PORT>` or temporarily open only your chosen port on your local subnet:
   - **UFW example (Debian/Ubuntu):** `sudo ufw allow proto tcp from 192.168.0.0/16 to any port 8765` (adjust subnet to match your LAN and remove the rule when finished).
   - **firewalld example (Fedora/RHEL):** `sudo firewall-cmd --add-port=8765/tcp` (non-permanent, drops on reload).
3. Ensure your laptop is not on an active VPN or router guest network that isolates Wi-Fi clients from one another.

## Signing Identity & Signature Mismatch Explanation

- **Same-machine continuity:** Arclune's `debug` build type uses the local machine's standard Android debug keystore (`~/.android/debug.keystore`) without custom debug overrides. Rebuilds from this laptop preserve the same signing certificate so Android performs an in-place update without erasing app data.
- **If Android reports "App not installed as package appears to be invalid / conflicts with an existing package":**
  - This usually means the APK already installed on the phone was signed by a **different** keystore (for example, a debug keystore from another computer or a release build) or has a **higher `versionCode`** than the build being installed.
  - **Stop and inspect the cause** rather than clearing app data or uninstalling:
    - Compare the `Cert SHA-256` printed by `share-debug.fish` with the signing certificate of the build currently on the phone.
    - Check whether `versionCode` decreased relative to the installed build.
  - Do **not** blindly clear Arclune's app data, as doing so deletes local library playlists, history, and downloaded tracks.

## SHA-256 Verification

Before starting the server, the script prints the APK's full `SHA-256` digest in the terminal and embeds the same checksum on the web download page. To verify the downloaded file independently on Linux or Termux:

```fish
sha256sum app/build/outputs/apk/debug/app-debug.apk
```

Confirm the hash matches both the terminal output and the download page before tapping install.

## Stopping the Server

Press **Ctrl+C** in the terminal running `share-debug.fish`. The server traps `SIGINT`/`SIGTERM`, closes the listening socket, discards the in-memory session token, and exits cleanly while leaving `app/build/outputs/apk/debug/app-debug.apk` intact.

## Limitations of Local Wi-Fi Distribution

- Plain HTTP over LAN is used (no self-signed HTTPS setup on phones), protected on the local network by an unguessable ephemeral per-session token; do not run it on untrusted public Wi-Fi networks.
- Requires both laptop and Android device on the same LAN with peer-to-peer traffic allowed by the router/AP.
- Intended strictly for local development builds of `com.arclune.redesigned`; not a replacement for signed release distribution.
