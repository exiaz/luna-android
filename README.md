# Luna Android

Fast, modern Android download manager built with Kotlin, Jetpack Compose, and Room.

## Features

- **Segmented Download Engine**: Multi-connection HTTP range transfers (`4–16` adaptive segments per file), `1–5` configurable parallel downloads, Wi-Fi-only auto-pause/resume via WorkManager, and a token-bucket speed limiter (`2–20 MB/s`).
- **Two Distribution Flavors**:
  - **`sideload`**: Includes the on-demand **Advanced Engine (`yt-dlp` + FFmpeg)** with quality presets (`Best`, `1080p`, `720p`), audio-only extraction (`M4A`, `MP3`), optional playlist support, and HTTPS cookie forwarding from `SessionVault`.
  - **`play`**: Standard segmented & social media extractor build without `yt-dlp`.
- **In-App Browser & Media Sniffer**: Chromium-style browser with Quick Dial, custom bookmarks, Forward/Back navigation, Desktop Mode toggle, and top-frame/scheme-hardened media detection.
- **Library Management**: Grid & List views, sorting (`Newest`, `Largest`, `A–Z`), category filters, batch share/delete, and missing-file detection with one-tap re-download.
- **System Integration**: In-app Dynamic Island capsule, live foreground progress notifications, Share-to-Luna & Quick Settings tile capture, customizable launcher icons, and English + Indonesian (`en` / `in`) localization.

## Download

Pre-built signed APKs are published on [GitHub Releases](https://github.com/exiaz/luna-android/releases):

- **`luna-sideloadRelease-<version>.apk`** — Full build with `yt-dlp` + FFmpeg (`arm64-v8a`).
- **`luna-playRelease-<version>.apk`** — Lightweight build without `yt-dlp`.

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
