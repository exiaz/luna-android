# Luna Android

Fast, modern Android download manager built with Kotlin, Jetpack Compose, and Room.

## Features

- **Segmented Download Engine**: Multi-connection HTTP range transfers (`4–16` adaptive segments per file), `1–5` configurable parallel downloads, Wi-Fi-only auto-pause/resume via WorkManager, and a token-bucket speed limiter (`2–20 MB/s`).
- **Advanced Engine (`yt-dlp` + FFmpeg)**: quality presets (`Best`, `1080p`, `720p`), audio-only extraction (`M4A`, `MP3`), optional playlist support, and HTTPS cookie forwarding from `SessionVault`. Bundles the [yt-dlp 2026.12.06 zipapp](https://github.com/yt-dlp/yt-dlp/releases/tag/2026.12.06) (SHA-256 `72dc239eb5d7706361f166198753981d5353ef2d44672d0a5034a57ce595b26d`); use **Settings → Download engine → Update** for later fixes.
- **Mornye Engine**: lossless music downloads through the bundled `luna-mornye` sidecar.
- **In-App Browser & Media Sniffer**: Chromium-style browser with Quick Dial, custom bookmarks, Forward/Back navigation, Desktop Mode toggle, and top-frame/scheme-hardened media detection.
- **Library Management**: Grid & List views, sorting (`Newest`, `Largest`, `A–Z`), category filters, batch share/delete, and missing-file detection with one-tap re-download.
- **System Integration**: In-app Dynamic Island capsule, live foreground progress notifications, Share-to-Luna & Quick Settings tile capture, customizable launcher icons, and English + Indonesian (`en` / `in`) localization.

## Download

Pre-built signed APKs are published on [GitHub Releases](https://github.com/exiaz/luna-android/releases):

- **`luna-release-<version>.apk`** — The single full-feature build (`arm64-v8a`, package `com.luna.android.sideload`).

### Updating the Mornye Engine

1. Check out a stable [Mornye release](https://github.com/mornyeapp/Mornye/releases/latest) in the sibling `../Luna-deps/Mornye` folder, and update `MORNYE_REV` in the sidecar and `engine/mornye-version.txt` to match.
2. Run `pwsh -File engine/build-android.ps1`, then check that the rebuilt sidecar starts, loads an extension, and produces a playable lossless download.

## Build & Test

Requirements: JDK 17, Android SDK (compileSdk 35, minSdk 26).

```bash
# Run unit tests
./gradlew testDebugUnitTest

# Build the debug APK
./gradlew assembleDebug

# Build the signed release APK (output copied to dist/<variant>/)
./gradlew assembleRelease
```

For release signing, configure `LUNA_KEYSTORE_PATH`, `LUNA_KEYSTORE_PASSWORD`, `LUNA_KEY_ALIAS`, and `LUNA_KEY_PASSWORD` in `local.properties` or environment variables.

## Tech Stack & Tools

- **Language & UI**: Kotlin 2.0, Jetpack Compose (BOM `2024.10.01`), Material 3
- **Networking & Concurrency**: OkHttp 4.12, Kotlin Coroutines
- **Persistence & Background Work**: Room 2.6 (with KSP), AndroidX WorkManager, Android Keystore (`SessionVault`)
- **Advanced Media Engine**: [`youtubedl-android`](https://github.com/yausername/youtubedl-android) (`yt-dlp` + FFmpeg)
- **Browser & Media Sniffer**: Android System WebView
- **Build & Testing**: Android Gradle Plugin 8.7.3, JUnit 4, OkHttp MockWebServer, Kotlinx Coroutines Test

## License

Luna Android source code is licensed under the [MIT License](LICENSE).

Third-party components bundled in the app (`youtubedl-android`, `yt-dlp`, and `FFmpeg`) remain subject to their respective open-source licenses.
