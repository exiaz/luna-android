# Luna Android — Project Handoff

> **Self-contained handoff** untuk memindahkan `luna-android/` menjadi **standalone Android project** baru.
> **Aturan komunikasi:** Chat dengan pemilik proyek menggunakan **Bahasa Indonesia**; kode, identifier, dan dokumentasi teknis boleh menggunakan Bahasa Inggris.

---

## 1. Identitas & Ruang Lingkup Proyek (Locked)

- **Nama:** Luna Android
- **Tujuan:** Download manager Android yang cepat, sangat ringan di RAM & baterai, dengan antarmuka **Luna v3 Dark Mode** (fungsionalitas ala ADM + pengunduh media sosial).
- **Fitur Utama (Included):**
  - Download **foto & video dari Instagram** (Post, Carousel multi-foto/video, Reels, Stories) dan **media sosial lain** (TikTok, X/Twitter, Threads, Pinterest, Facebook).
  - Download **file besar** dengan multi-segment HTTP Range (`1–16` segmen adaptif), crash-safe pause/resume (`.lpart`), antrean paralel, dan speed limiter.
  - Alur cepat **Copy Link / Paste Link / Send to Luna** yang langsung berjalan di background.
  - **Bottom Live Control Bar** responsif & **Notifikasi Dynamic Island** (Compact, Expanded Control Card, Complete) + fallback Native Shade.
- **Dikecualikan (Excluded — JANGAN DIBUAT):**
  - **TIDAK ADA Walkman** (converter/MTP).
  - **TIDAK ADA Mornye** (Hi-Res music / pairing).
  - **TIDAK ADA Torrent**.
- **Fokus UI:** **Dark Mode terlebih dahulu** (Light Mode ditunda setelah MVP Dark selesai).
- **Distribusi:** **Sideload APK** terlebih dahulu (`sideload` flavor), namun arsitektur dan izin sejak awal patuh **Google Play Store** (`play` flavor).

---

## 2. Tech Stack & Arsitektur (Locked)

- **Bahasa & UI:** **Native Kotlin + Jetpack Compose + Material 3** (Custom Luna v3 Dark Theme).
- **Core Libraries:** `OkHttp` (HTTP/2 & connection pooling), `Kotlin Coroutines` & `StateFlow`, `Room` (SQLite untuk state unduhan & segmen), `WorkManager`, `ForegroundService` (`foregroundServiceType="dataSync"`), `MediaStore` + `SAF` (`ACTION_OPEN_DOCUMENT_TREE`).
- **2-Tier Social Extractor + Gradle Product Flavors:**
  - **Tier 1 (Core, ~6–10 MB APK):** Parser HTTP/JSON Kotlin murni + **Built-in Android `WebView` Media Sniffer** (`shouldInterceptRequest`) + opsi **local IG WebView login** (cookie tersimpan lokal di `CookieManager`, tidak pernah dikirim ke server luar) untuk stabilitas Reels/Carousel/Stories.
  - **Tier 2 (`sideload` flavor saja):** Opsional `youtubedl-android` (`yt-dlp` + `ffmpeg`, split `arm64-v8a`, ~35–45 MB APK) yang dijalankan **on-demand** lalu langsung dimatikan (**0 MB idle RAM**, **0% idle battery**).
  - **Pemisahan Flavor:**
    - `sideload`: Fitur penuh (ADM Segmented + IG/Medsos Tier 1 & 2 + Dynamic Island overlay + opsi Background Clipboard).
    - `play`: 100% patuh Play Store (ADM Segmented + Scoped Storage + General File/Media Manager, **tanpa `yt-dlp`** / tanpa klaim pengunduh YouTube, AAB **4–8 MB**).
- **3 Jalur Input Cepat (Menghormati Pembatasan Clipboard Android 10+):**
  1. **Send to Luna (`ACTION_SEND`) + Silent Auto-Download:** *Transparent Activity* (`< 100 ms`) langsung memulai download di background + memunculkan Dynamic Island / Notifikasi tanpa mengeluarkan user dari IG/browser.
  2. **Copy Link → Auto-Paste & Quick Settings Tile ("Luna Grab"):** Auto-paste saat aplikasi dibuka, plus 1-tap Quick Settings Tile / tombol Paste notifikasi untuk membaca clipboard sesaat dan langsung auto-download di background (100% aman Play Store).
  3. **True Background Clipboard Monitor (Opsional `sideload`):** Toggle di Settings memakai **ADB/Shizuku (`READ_CLIPBOARD_IN_BACKGROUND`)** — **TIDAK memakai `AccessibilityService`**.
- **Notifikasi Dynamic Island:**
  - **Mode A (Default & Play Store Safe):** Native `ForegroundService` notification di shade/heads-up.
  - **Mode B (Opsional Opt-in):** Floating overlay (`SYSTEM_ALERT_WINDOW`) di area punch-hole atas, **hanya aktif saat ada unduhan berjalan** (0% baterai saat idle).
- **Budget Performa & Baterai:**
  - APK: `4–8 MB` (`play`) / `~35–45 MB` (`sideload` dengan `arm64-v8a` `yt-dlp`).
  - RAM: `< 25–40 MB` saat download aktif, **`0 MB` saat idle** (`stopSelf()` langsung saat antrean kosong/paused).
  - **Zero polling:** Gunakan `ConnectivityManager.NetworkCallback` & `WorkManager`.
  - Disk I/O: Buffered `FileChannel` (`256–512 KB`).
  - Progress throttling: UI `StateFlow` `250–300 ms`, Notifikasi `1–2 Hz` (`500–1000 ms`).

---

## 3. Design System Snapshot (Luna v3 Dark Tokens)

Referensi visual utama ada di [design/luna-android-dark.html](design/luna-android-dark.html) (`390 × 844`), menggabungkan **Dark Bento Home Layout** dan **Dynamic Island Notification States**.

- **Warna Dark (Primary):**
  - Ground / Bottom Nav (`panel`): `#0E0B0F`
  - Solid Card (`card`): `#110E13` (border `1px` `rgba(255,255,255,0.08)`)
  - Nested Tile / Input (`tile`): `#1C181E`
  - Hover / Pressed (`hover`): `#251F28`
  - Row Divider (`rule`): `rgba(255,255,255,0.07)`
  - Accent (Lilac-Mauve): `#D8B4E8` | Accent-2 (Progress): `#BB89D2` | On-Accent: `#1A0F1F`
  - Text Primary: `#F5F1F7` | Muted: `#BFB6C3` | Faint: `#9C91A1`
  - Status: Video `#D8B4E8` · Photo `#A9D0FA` · Ok/Large File `#6FE0A0` (`#163323`) · Warn/Pause `#F0CE85` (`#33291A`) · Error/Cancel `#EF8197` (`#3A1D24`)
  - Dynamic Island Surface: `#050407` (edge `rgba(216,180,232,0.24)`)
- **Bentuk & Tipografi:**
  - Soft rounded rectangles: Card `20dp`, Tile `14dp`, Control/Button `12dp`, Inner `10dp`, Status Chip `8dp`.
  - Wajib **Tabular Figures (`fontFeatureSettings = "tnum"`)** pada semua kecepatan, ukuran, persentase, dan ETA.
  - **Tanpa live runtime blur** pada list yang di-scroll agar tetap 60/120 fps.

---

## 4. Lingkungan PC & Peta File Saat Ini

- **Sudah terpasang di PC:** JDK 21 (Adoptium), Git, Node.js, Rust (`cargo`/`rustc`).
- **Belum terpasang (perlu disiapkan untuk build Android):** Android Studio atau Android SDK Command-Line Tools (`platform-tools` / `adb`, `platforms;android-35`, `build-tools;35.0.0`) + set `ANDROID_HOME`.
- **Peta File di `luna-android/`:**
  - [HANDOFF.md](HANDOFF.md) — Dokumen ini (ringkasan & titik mulai proyek baru).
  - [RESEARCH.md](RESEARCH.md) — Riset teknis lengkap (stack, engine ADM, 2-tier IG/Medsos, baterai, Dynamic Island).
  - [PLAN.md](PLAN.md) — Roadmap M0–M5, langkah sideload, dan checklist lengkap upload Google Play Store.
  - [.gitignore](.gitignore) — Ignore rules standar Android/Gradle/Keystore untuk repo baru.
  - [design/README.md](design/README.md) — Panduan workflow mockup-first & token Luna v3.
  - [design/luna-android-dark.html](design/luna-android-dark.html) — Mockup HTML/CSS interaktif Dark Mode (`390 × 844`).

---

## 5. Langkah Selanjutnya (Mulai di Proyek Baru)

1. **Pisahkan ke Repo Baru:** Salin/pindahkan isi folder `luna-android/` ke folder proyek baru (tanpa spasi pada nama folder, mis. `D:\Work\LunaAndroid`), lalu jalankan `git init`.
2. **Pasang Android SDK:** Install Android Studio atau Android SDK Command-Line Tools (`platforms;android-35`, `build-tools;35.0.0`, `platform-tools`).
3. **Mulai M0 (Scaffold):** Buat proyek Gradle + Kotlin + Jetpack Compose dengan product flavors `sideload` & `play`, serta implementasikan `LunaTheme` (Dark v3) dan layar Home + Live Queue + Bottom Control Bar sesuai `design/luna-android-dark.html`.
4. **Lanjut M1 (Engine):** Bangun `SegDownloadEngine` (`OkHttp` + `FileChannel` + `Room`) dengan unit test sebelum masuk ke `ForegroundService` (M2) dan capture IG/Medsos (M3).
