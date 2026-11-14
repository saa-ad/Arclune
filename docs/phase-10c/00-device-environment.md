# Stage 0 — Device Environment and Baseline

**Device Serial:** `RZ8N70Z9BEZ`  
**Timestamp:** 2026-11-10T11:55:00+05:30  
**Phase:** 10C  
**Operator:** Antigravity AI Assistant  

---

## 1. Physical Device Identification

The primary validation target is a physical Samsung Galaxy M21 connected via USB ADB.

| Parameter | Value | Collection Command |
|---|---|---|
| **Model** | SM-M215F | `adb -s RZ8N70Z9BEZ shell getprop ro.product.model` |
| **Manufacturer** | Samsung | `adb -s RZ8N70Z9BEZ shell getprop ro.product.manufacturer` |
| **Brand** | Samsung | `adb -s RZ8N70Z9BEZ shell getprop ro.product.brand` |
| **Device Codename** | m21 | `adb -s RZ8N70Z9BEZ shell getprop ro.product.device` |
| **Android Version** | 15 (AOSP/Lineage-derived port) | `adb -s RZ8N70Z9BEZ shell getprop ro.build.version.release` |
| **API Level** | 35 | `adb -s RZ8N70Z9BEZ shell getprop ro.build.version.sdk` |
| **Build Fingerprint** | `samsung/m21nsxx/m21:12/SP1A.210812.016/M215FXXU3CWB1:user/release-keys` | `adb -s RZ8N70Z9BEZ shell getprop ro.build.fingerprint` |
| **Kernel Version** | `Linux localhost 4.14.355-openela-g18e224450caf #1 SMP PREEMPT Sun Feb 23 01:53:24 +05 2025 aarch64` | `adb -s RZ8N70Z9BEZ shell uname -a` |
| **Primary ABI** | `arm64-v8a` | `adb -s RZ8N70Z9BEZ shell getprop ro.product.cpu.abi` |
| **Supported ABIs** | `arm64-v8a, armeabi-v7a, armeabi` | `adb -s RZ8N70Z9BEZ shell getprop ro.product.cpu.abilist` |
| **CPU Architecture** | ARMv8-A (64-bit) / Exynos 9611 | `adb -s RZ8N70Z9BEZ shell cat /proc/cpuinfo` |
| **CPU Cores** | 8 cores (4x Cortex-A73 @ 2.3GHz + 4x Cortex-A53 @ 1.7GHz) | `adb -s RZ8N70Z9BEZ shell cat /proc/cpuinfo` |
| **GPU / Driver** | ARM Mali-G72, OpenGL ES 3.2 v1.r38p1 | `adb -s RZ8N70Z9BEZ shell dumpsys SurfaceFlinger` |

---

## 2. Display, Power, and Thermals

| Metric | Measured Baseline | Collection Command |
|---|---|---|
| **Screen Resolution** | 1080 x 2340 px | `adb -s RZ8N70Z9BEZ shell wm size` |
| **Screen Density** | 420 dpi | `adb -s RZ8N70Z9BEZ shell wm density` |
| **Refresh Rate** | 60.000004 Hz | `adb -s RZ8N70Z9BEZ shell dumpsys display` |
| **Battery Level** | 59% (USB powered, charging current 475 mA) | `adb -s RZ8N70Z9BEZ shell dumpsys battery` |
| **Battery Temperature** | 36.3°C | `adb -s RZ8N70Z9BEZ shell dumpsys battery` |
| **Thermal Status** | 0 (`THERMAL_STATUS_NONE` / Normal) | `adb -s RZ8N70Z9BEZ shell dumpsys thermalservice` |
| **HAL Sensor Temperatures** | Battery: 36.3°C, BIG: 43.0°C, LITTLE: 43.0°C, G3D: 44.0°C | `adb -s RZ8N70Z9BEZ shell dumpsys thermalservice` |

---

## 3. Memory and Storage Baseline

| Metric | Value | Collection Command |
|---|---|---|
| **Total Physical RAM** | 3,655,748 kB (~3.7 GB / 4.0 GB) | `adb -s RZ8N70Z9BEZ shell cat /proc/meminfo` |
| **Available RAM** | 1,152,680 kB (~1.15 GB) | `adb -s RZ8N70Z9BEZ shell cat /proc/meminfo` |
| **Cached RAM** | 1,324,360 kB | `adb -s RZ8N70Z9BEZ shell cat /proc/meminfo` |
| **Total Swap (ZRAM)** | 1,827,868 kB (~1.8 GB) | `adb -s RZ8N70Z9BEZ shell cat /proc/meminfo` |
| **Available Swap** | 857,104 kB | `adb -s RZ8N70Z9BEZ shell cat /proc/meminfo` |
| **Internal Data Capacity** | 52 GB | `adb -s RZ8N70Z9BEZ shell df -h /data` |
| **Internal Data Used** | 37 GB (72% utilized) | `adb -s RZ8N70Z9BEZ shell df -h /data` |
| **Internal Data Free** | 15 GB available | `adb -s RZ8N70Z9BEZ shell df -h /data` |

---

## 4. Network Interfaces

| Interface | State | Details |
|---|---|---|
| **Cellular (`rmnet0`)** | CONNECTED & VALIDATED | Carrier: **Airtel**, LTE (Bands 1/3/40), IPv4 `100.89.72.2/24`, DNS `117.96.122.162` |
| **Wi-Fi (`wlan0`)** | CONNECTED & VALIDATED | SSID: `"Khan-House-5G"`, 802.11ac, 5200 MHz, RSSI: -69 dBm, Link Speed: 97 Mbps, IPv4 `192.168.0.149/24` |

---

## 5. Idle Baseline Performance

- **Idle CPU:** 766% idle / 800% max (8 cores active, ~4.2% total system idle background load).
- **Background Tasks:** 509 tasks total (2 running, 507 sleeping).
- **Active Background Processes:** System server (436M RES), Google Play Services, Instagram.
- **Pre-installed Production App:** `com.arclune.redesigned` present at `/data/app/~~9jwXqikoHwbjjiSQebvWcA==/com.arclune.redesigned-R562JaoRL2GJs8dORXv54w==/base.apk`, `versionCode=1`, `versionName=1.0.0`, signatures: `PackageSignatures{8f9eb7b version:2, signatures:[c20f4e68]}`.

## 6. Measurement Limitations
- Kernel 4.14.355 does not expose energy-model per-core mW power telemetry via simple sysfs; thermal sensors are read via `dumpsys thermalservice` AIDL HAL.
- Device is charging over USB connection; battery percentage remains stable or slowly charges during tests.
