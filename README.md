# Orbit Files

![Orbit Files Hero Banner](docs/images/hero-banner.png)

[![Kotlin](https://img.shields.io/badge/Kotlin-2.0.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-BOM%202024.10.01-4285F4?style=flat-square&logo=jetpackcompose&logoColor=white)](https://developer.android.com/jetpack/compose)
[![Android](https://img.shields.io/badge/Android-API%2026--34-3DDC84?style=flat-square&logo=android&logoColor=white)](https://developer.android.com/)
[![HTTP 206](https://img.shields.io/badge/Streaming-RFC%207233%20HTTP%20206-00E5FF?style=flat-square)](#architecture--local-rest-api)
[![Web UI](https://img.shields.io/badge/Web%20Explorer-100%25%20Offline-0F172A?style=flat-square)](#100-offline-web-explorer)
[![License: MIT](https://img.shields.io/badge/License-MIT-yellow?style=flat-square)](LICENSE)

**Orbit Files** is a native Android file manager and local Wi-Fi / Hotspot media server built with Kotlin and Jetpack Compose (Material 3). It pairs fast on-device file management with an embedded **RFC 7233 HTTP 206** byte-range streaming server, automatic **NSD / mDNS** LAN discovery, a **100% offline web explorer** + cinema video player, and a **zero-dependency embedded MKV/MP4 & external `.srt`/`.vtt` subtitle engine**.

---

## Android App Screens

![Orbit Files Android App Screens](docs/images/android-screens.png)

### 1. Files — Clean On-Device Storage Manager
- **Multi-volume support & breakdown**: Inspect Internal Storage and removable SD storage with live free-space indicators and a category breakdown sheet (`FilesScreen.kt`, `FileDialogs.kt`).
- **Quick Buckets & instant search**: Filter by Downloads, Recent, Images, Documents, Videos, or APKs, sort by name/date/size/type, switch between list and grid layouts, and run copy/move/rename/delete/share operations.
- **System & hidden file protection (`FileVisibilityPolicy`)**:
  - Automatically hides dot-prefixed hidden/OEM folders and files (`.temp`, `.$recycle_bin$`, `.nomedia`, OEM recycle/crash folders) and vital OS metadata (`LOST.DIR`, `System Volume Information`, `$RECYCLE.BIN`, `Thumbs.db`, `desktop.ini`).
  - Completely blocks browsing or opening Android system directories (`/storage/.../Android`, `/sdcard/Android`, and `data`/`obb`/`media` subfolders).
- **Edge-to-edge UI**: Applies system status bar and display-cutout insets in `OrbitTopBar` so top bars stay unobstructed beneath notches and camera cutouts.

### 2. Share — Seamless Background HTTP 206 Server
- **Folder-scoped LAN sharing**: Select specific local or SAF (`content://`) folders to share without exposing your entire device storage. Configurable server name and TCP port (default `8080`).
- **True background operation (`FileServerService`)**:
  - Runs as a `specialUse` Android Foreground Service (`android:stopWithTask="false"`), acquiring `PARTIAL_WAKE_LOCK`, `WIFI_MODE_FULL_LOW_LATENCY` `WifiLock`, and `MulticastLock` so connected clients can seek and stream even with the screen off or after swiping the UI from Recents.
  - Displays an immediate, silent ongoing notification (**"Orbit Files Server Running"**) showing the live server URL and a one-tap **Stop Server** button powered by `FileServerStopReceiver`.
  - Automatically prompts for `POST_NOTIFICATIONS` on Android 13+ when starting the server and offers an in-app **Seamless Background Streaming** card to request `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

### 3. Network — Auto-NSD Discovery & Inline Explorer
- **Zero-typing LAN discovery**: Discovers nearby Orbit Files servers over `_http._tcp` via Android `NsdManager` + fallback `MdnsResponder` (`224.0.0.251:5353`) over local Wi-Fi or Hotspot.
- **Inline remote browser (`NetworkScreen`)**: Browse remote shares and folders directly inside the **Network** tab with full Back-button breadcrumb navigation, open any server in your mobile web browser, or stream media files to external Android player apps.

---

## 100% Offline Web Explorer

![Orbit Files Offline Web Explorer](docs/images/web-explorer.png)

Open the server URL shown on the **Share** screen from any desktop, tablet, or mobile browser on the same Wi-Fi/Hotspot — **zero internet connection or external CDNs required** (`app/src/main/assets/web/index.html` is fully self-contained):

- **Live Device Identity & Themes**: Displays the host Android phone's device name fetched from `/api/status`, plus persisted **Obsidian Dark / Clean Light** themes and **Cyan / Amber / White** accent presets.
- **Dedicated Media Tabs**: Switch between **Files**, **Videos**, **Music** (with continuous playback and a floating glass **Music Bar**), and **Photos** (with lightbox viewer & slideshow).
- **Sidebar & Discovery**: Left panel surfaces **Shared Folders** and local **Continue Watching** resume progress cards, plus a **Connect QR** modal for scanning from another device.
- **Mobile-friendly Navigation**: Full History API (`pushState` / `popstate`) integration lets phone Back buttons step cleanly through video/photo overlays, folder depth, shares, and tabs instead of exiting the web app.

---

## Cinema Video Player & Zero-Dependency Subtitles

![Orbit Files Cinema Video Player](docs/images/cinema-player.png)

- **Fullscreen Cinema HUD**: Custom `<video>` overlay with auto-hiding controls, draggable timeline scrubber with buffered progress visualization, skip `±10s`, playback speed (`0.5×`–`2×`), picture framing (`contain` / `cover` / `fill`), sleep timer, screen touch-lock, Picture-in-Picture, and click-to-toggle elapsed/remaining timer.
- **Web Audio 150% Boost**: Built-in Web Audio API `GainNode` amplifies quiet dialog up to **150%** without clipping controls.
- **Mobile Landscape Fullscreen**: Entering fullscreen on mobile automatically locks orientation to landscape for widescreen videos (`screen.orientation.lock('landscape')` with iOS `webkitEnterFullscreen` fallback) and unlocks on exit.
- **Disk-Cached Embedded + External Subtitles (0 ms Clock Drift)**:
  - **MKV / WebM (`MkvSubtitleExtractor`)**: Pure-Kotlin EBML parser using 64 KB buffered `FileChannel` seeks (skipping multi-GB video/audio blocks in milliseconds) with `SeekHead` support, zlib `ContentCompression` inflation, ASS/SSA override-tag stripping (`{...}`, `\N`), and direct millisecond WebVTT cue output.
  - **MP4 / MOV (`SubtitleManager`)**: Android `MediaExtractor` fallback converting embedded text subtitle tracks (`tx3g`, SubRip, WebVTT, SSA/ASS) into normalized `WEBVTT`.
  - **External Sidecar Files**: Auto-discovers sibling `.srt` and `.vtt` files (e.g., `movie.srt`, `movie.en.vtt`) in the same folder and converts `.srt` cues on the fly.
  - **Disk Cache & Session Isolation**: Extracted WebVTT tracks are SHA-256 disk-cached under `cacheDir/orbit_subtitles` (auto-pruned to 100 files / 30 MB) and isolated per playback session via `AbortController` + `TextTrack` cleanup so cues never bleed between videos.

---

## Architecture & Local REST API

![Orbit Files Local Network Architecture](docs/images/architecture-diagram.png)

### Project Structure

```text
app/src/main/
├── assets/web/index.html                    # 100% offline Web Explorer + Cinema Player
├── AndroidManifest.xml                      # Foreground service, receiver, permissions, TV Leanback
├── java/com/orbitfiles/app/
│   ├── MainActivity.kt                      # Edge-to-edge scaffold, runtime permissions, 3-tab NavHost
│   ├── AppContainer.kt                      # Manual dependency injection container
│   ├── data/
│   │   ├── local/db/                        # Room database (v1) & DAOs
│   │   ├── local/preferences/               # DataStore SettingsRepository (shares, port, theme)
│   │   ├── server/
│   │   │   ├── Http206FileServer.kt         # Embedded HTTP/1.1 RFC 7233 streaming & REST API
│   │   │   ├── FileServerController.kt      # Lifecycle, shares binding, NSD/mDNS coordination
│   │   │   ├── FileServerService.kt         # Foreground service + ongoing notification
│   │   │   ├── FileServerStopReceiver.kt    # Notification "Stop Server" BroadcastReceiver
│   │   │   ├── NsdDiscoveryManager.kt       # Android NSD + mDNS discovery client
│   │   │   ├── MdnsResponder.kt             # Raw UDP 5353 mDNS responder (_http._tcp)
│   │   │   ├── ShareFileResolver.kt         # Unified file:// and SAF content:// random-access I/O
│   │   │   └── SubtitleManager.kt           # Disk-cached embedded & external subtitle provider
│   │   └── storage/                         # FileManagerRepository, StorageUriHelper
│   ├── domain/
│   │   ├── engine/
│   │   │   ├── FileVisibilityPolicy.kt      # Hides dot-files, vital OS entries & Android/ folders
│   │   │   ├── MkvSubtitleExtractor.kt      # Pure-Kotlin EBML MKV/WebM subtitle extractor
│   │   │   ├── HttpRangeParser.kt           # Byte-range request parser (RFC 7233)
│   │   │   └── PathSanitizer.kt             # Traversal-safe relative path normalization
│   │   └── model/                           # Immutable domain models & server DTOs
│   └── ui/
│       ├── files/                           # FilesScreen, FilesViewModel, FileDialogs
│       ├── share/                           # ShareScreen, ShareViewModel
│       ├── network/                         # NetworkScreen, NetworkViewModel
│       ├── components/                      # OrbitTopBar, OrbitBottomNavBar, FolderPickerSheet, SettingsSheet
│       └── theme/                           # Material 3 Obsidian Dark & Clean Light themes
└── test/java/com/orbitfiles/app/            # JUnit 4 unit tests (HTTP 206, MKV, NSD, visibility, paths)
```

### Local HTTP Endpoints

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `GET` | `/` | Serves the offline Web Explorer (`assets/web/index.html`). |
| `GET` | `/api/status` | Server state, port, server name, host `deviceName`, active NIC URLs, and share count. |
| `GET` | `/api/shares` | Lists configured shared folders and their accessibility status. |
| `GET` | `/api/shares/{id}/browse?path=...` | Lists directories and files inside a share (`PathSanitizer`-validated). |
| `GET` | `/api/media?type=all\|video\|audio\|image` | Aggregates media across shares or lists a specific folder (`?shareId=...&path=...`). |
| `GET` / `HEAD` | `/api/stream?shareId=...&path=...` | Streams media with RFC 7233 `206 Partial Content`, `Accept-Ranges: bytes`, and seekable file/SAF I/O. |
| `GET` / `HEAD` | `/api/shares/{id}/files/{path}/stream` | Path-based alias for byte-range media streaming. |
| `GET` / `HEAD` | `/api/shares/{id}/files/{path}/download` | Serves files with `Content-Disposition: attachment` and range resume support. |
| `GET` | `/api/subtitles?shareId=...&path=...` | Discovers embedded MKV/MP4 tracks and sibling `.srt`/`.vtt` files. |
| `GET` | `/api/subtitles/track?shareId=...&path=...&track=N` | Returns disk-cached `text/vtt` cues for embedded track index `N`. |

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| **Language & JVM** | Kotlin `2.0.21`, Java `17` toolchain, Kotlinx Coroutines `1.9.0`, Kotlinx Serialization JSON `1.7.3` |
| **UI Framework** | Jetpack Compose (BOM `2024.10.01`), Material 3, Navigation Compose `2.8.3`, Material Icons Extended |
| **Persistence & Storage** | Jetpack DataStore Preferences `1.1.1`, Room `2.6.1` (KSP), `DocumentFile` `1.0.1` (`file://` + SAF `content://`) |
| **Networking & Media** | `java.net.ServerSocket` HTTP/1.1 (`206 Partial Content`), Android `NsdManager`, raw mDNS (`224.0.0.251:5353`), Android `MediaExtractor` |
| **Build & Testing** | Android Gradle Plugin `8.7.3`, Gradle `8.10.2`, `minSdk 26`, `targetSdk 34`, JUnit `4.13.2` |

---

## Getting Started

### Prerequisites
- **Android Studio** / **JDK 17**
- **Android SDK** (`compileSdk = 34`, `minSdk = 26`)

### Build, Test & Install

**Windows (PowerShell):**

```powershell
# Run all unit tests and build the debug APK
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon

# Install and launch on a connected Android device via ADB
adb install -r "app\build\outputs\apk\debug\app-debug.apk"; if ($LASTEXITCODE -eq 0) { adb shell am start -n com.orbitfiles.app/.MainActivity }
```

**macOS / Linux:**

```bash
./gradlew testDebugUnitTest assembleDebug --no-daemon
adb install -r app/build/outputs/apk/debug/app-debug.apk && adb shell am start -n com.orbitfiles.app/.MainActivity
```

---

## Permissions Used

| Permission | Purpose |
| :--- | :--- |
| `MANAGE_EXTERNAL_STORAGE` / `READ_EXTERNAL_STORAGE` | Full internal & SD storage browsing in the **Files** tab (still filtered by `FileVisibilityPolicy`). |
| `INTERNET`, `ACCESS_WIFI_STATE`, `ACCESS_NETWORK_STATE`, `CHANGE_WIFI_MULTICAST_STATE` | Binding the LAN HTTP 206 server and discovering/advertising `_http._tcp` services over local Wi-Fi/Hotspot. |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `WAKE_LOCK` | Keeping the file server responsive in the background with screen off or app minimized. |
| `POST_NOTIFICATIONS` | Showing the active server status notification with the one-tap **Stop Server** button (Android 13+). |
| `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` | Optional prompt on the **Share** tab to prevent aggressive OEM battery killers from pausing active streams. |

---

## License

This project is licensed under the MIT License — see the [LICENSE](LICENSE) file for details.
