# Luna Android

Fast, modern Android download manager built with Kotlin, Jetpack Compose, and Room.

## Features

- **Segmented Download Engine**: Multi-connection HTTP range transfers (`4–16` adaptive segments per file), `1–5` configurable parallel downloads, Wi-Fi-only auto-pause/resume via WorkManager, and a token-bucket speed limiter (`2–20 MB/s`).
- **In-App Browser & Media Sniffer**: Chromium-style browser with Quick Dial, custom bookmarks, Forward/Back navigation, Desktop Mode toggle, and top-frame/scheme-hardened media detection.
- **Library Management**: Grid and list views, sorting (`Newest`, `Largest`, `A–Z`), category filters, batch share/delete, and missing-file detection with one-tap re-download. Library shows the saved file type and size, plus image or video resolution, audio sample rate, or bit depth when available.
- **System Integration**: In-app Dynamic Island, foreground download notifications, customizable launcher icons, and English and Indonesian localization. Share receives the URL from the sharing app. The Quick Settings tile and notification Paste action read the clipboard on demand.

| Feature | Play | Sideload |
| --- | --- | --- |
| Segmented downloads, Browser, media picker, and Library | Yes | Yes |
| Share, Quick Settings tile, Dynamic Island, and download notifications | Yes | Yes |
| Promoted Live Updates | On supported Android devices when enabled | On supported Android devices when enabled |
| Social post extraction from shared links | No | Yes |
| Mornye music downloads with compatible extensions | No | Yes |
| Advanced Engine with `yt-dlp` and FFmpeg | No | Yes |

The Advanced Engine supports `Best`, `1080p`, and `720p` presets, audio-only extraction (`M4A`, `MP3`), optional playlists, and HTTPS cookie forwarding from `SessionVault`.

Sideload bundles the [yt-dlp 2026.12.06 zipapp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06). Its SHA-256 is `72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d`. The APK includes the upstream license notices. Use **Settings → Download engine → Update** for later upstream fixes.

## Download

Pre-built signed APKs are published on [GitHub Releases](https://github.com/exiaz/luna-android/releases):

- **`luna-sideloadRelease-<version>.apk`** — Full build with `yt-dlp` and FFmpeg (`arm64-v8a`). The Sideload debug build also supports `x86_64` emulators.
- **`luna-playRelease-<version>.apk`** — Lightweight build without `yt-dlp`.

### Mornye Engine updates

In Luna Sideload, open **Settings → Mornye Engine → Check for updates**. Luna shows the bundled engine version and checks the latest stable Luna release. If a newer Sideload APK is available, **Download APK** opens the official asset in the browser. Open the downloaded APK and confirm the update in Android. When Mornye publishes a newer engine and Luna has no newer Sideload APK, Settings reports the upstream version.

To ship a newer engine from the main checkout:

1. Select a stable [Mornye release](https://github.com/mornyeapp/Mornye/releases/latest). Use its Git revision in the sibling `../Luna-deps/Mornye` checkout and update the sidecar's `MORNYE_REV` and `engine/mornye-version.txt` to match.
2. Run `pwsh -File engine/build-android.ps1` from Luna's root. Check that the rebuilt sidecar responds to the RPC bootstrap, loads an extension, and produces a playable lossless download.
3. Bump Luna's `versionName` and `versionCode`. Build and verify a signed Sideload APK. The updater recognizes the stable GitHub release asset named `luna-sideloadRelease-<version>.apk`. Install over the previous release to check that Library and extensions remain accessible.

## Build & Test

Requirements: JDK 17, Android SDK (compileSdk 35, minSdk 26).

```bash
# Run unit tests for both flavors
./gradlew testPlayDebugUnitTest testSideloadDebugUnitTest

# Build debug APKs
./gradlew assemblePlayDebug assembleSideloadDebug

# Build signed release APKs (outputs copied to dist/<variant>/)
./gradlew assemblePlayRelease assembleSideloadRelease
```

For release signing, configure `LUNA_KEYSTORE_PATH`, `LUNA_KEYSTORE_PASSWORD`, `LUNA_KEY_ALIAS`, and `LUNA_KEY_PASSWORD` in `local.properties` or environment variables.

## Tech Stack & Tools

- **Language & UI**: Kotlin 2.0, Jetpack Compose (BOM `2024.10.01`), Material 3
- **Networking & Concurrency**: OkHttp 4.12, Kotlin Coroutines
- **Persistence & Background Work**: Room 2.6 (with KSP), AndroidX WorkManager, Android Keystore (`SessionVault`)
- **Advanced Media Engine (`sideload` flavor)**: [`youtubedl-android`](https://github.com/yausername/youtubedl-android) (`yt-dlp` + FFmpeg)
- **Browser & Media Sniffer**: Android System WebView
- **Build & Testing**: Android Gradle Plugin 8.7.3, JUnit 4, OkHttp MockWebServer, Kotlinx Coroutines Test

## License

Luna Android source code is licensed under the [MIT License](LICENSE).

Third-party components bundled in the `sideload` flavor (`youtubedl-android`, `yt-dlp`, and `FFmpeg`) remain subject to their respective open-source licenses.
