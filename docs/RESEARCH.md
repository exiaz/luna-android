# Riset & Arsitektur: Luna Android

Dokumen ini merangkum kebutuhan tools, rekomendasi tech stack, arsitektur download engine ala ADM, strategi efisiensi RAM/baterai, serta panduan UI/UX Luna v3 untuk Android.

---

## 1. Ringkasan Scope & Target

- **Tujuan:** Download manager Android yang cepat, ringan, dan hemat baterai dengan antarmuka **Luna v3** (mirip ADM dalam fungsionalitas, tetapi dengan desain bersih dan modern khas Luna).
- **Fitur Inti:** Download **foto & video dari Instagram (Post, Carousel, Reels, Stories) dan media sosial lain (TikTok, X/Twitter, Threads, Pinterest, Facebook)**, serta **file besar** (multi-segment HTTP Range, pause/resume, antrean paralel, auto-kategorisasi, dan kontrol bar responsif).
- **Yang Dikecualikan:** **Tidak ada Walkman** (converter/MTP), **tidak ada Mornye** (Hi-Res music / pairing), dan **tidak ada Torrent**.
- **Distribusi:** Tahap awal **Sideload APK** untuk penggunaan pribadi/pengujian, dengan pemisahan build flavor (`sideload` vs `play`) agar sejak awal siap rilis ke **Google Play Store**.

---

## 2. Audit Lingkungan Lokal & Prasyarat Tools

### Sudah Terpasang di PC Ini
- **JDK 21** (`C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot\bin\java.exe`) — siap untuk Android Gradle Plugin 8.x+.
- **Git**, **Node.js**, dan **Rust (`cargo`/`rustc`)** sudah tersedia.

### Perlu Dipasang
1. **Android Studio** (atau **Android SDK Command-Line Tools** jika ingin build headless tanpa IDE).
2. Paket SDK melalui `sdkmanager` / Android Studio SDK Manager:
   - `platform-tools` (`adb` untuk instalasi sideload & profiling baterai/RAM).
   - `platforms;android-35` (Android 15 — target API minimum Google Play saat ini).
   - `build-tools;35.0.0`.
3. **Gradle Wrapper (`gradlew`)**: akan dibundel langsung di dalam repo `luna-android/` sehingga tidak perlu instalasi Gradle global.
4. **Penamaan Folder:** Folder `luna-android` sengaja dibuat **tanpa spasi** agar terhindar dari bug path Gradle/NDK/SDK di Windows.

---

## 3. Rekomendasi Tech Stack & Perbandingan

**Rekomendasi Utama:** **Native Kotlin + Jetpack Compose + Material 3 (Custom Luna v3 Theme)**

| Aspek | **Kotlin + Jetpack Compose (Rekomendasi)** | Flutter | React Native | Rust Core + JNI |
| :--- | :--- | :--- | :--- | :--- |
| **Ukuran APK (Release)** | **~4–8 MB** (dengan R8 + resource shrink) | ~18–25 MB (engine Skia/Impeller) | ~20–30 MB (Hermes + JS bundle) | ~8–14 MB (tergantung ABI) |
| **Idle RAM** | **~0 MB** (service mati saat idle) | Lebih berat saat engine aktif | Lebih berat (JS VM) | Mirip native, ada overhead JNI |
| **Integrasi Background OS** | **Langsung** (`ForegroundService`, `WorkManager`, `Notification`, `MediaStore`, `SAF`) | Harus lewat MethodChannel / plugin pihak ke-3 | Harus lewat Native Module | Tetap butuh wrapper Kotlin untuk Service/Storage |
| **Efisiensi Baterai** | **Optimal** (zero-bridge overhead) | Baik, tapi UI engine lebih berat | Sedang | Baik untuk komputasi berat, overkill untuk HTTP I/O |
| **Kompleksitas Build** | **Rendah** (1 toolchain: Gradle + Kotlin) | Sedang | Sedang-Tinggi | Tinggi (Gradle + Cargo NDK + cross-compile 2–4 ABI) |

**Kenapa Pure Kotlin + OkHttp + `FileChannel` lebih cocok daripada Rust+JNI?**
Untuk download manager HTTP, bottleneck ada pada jaringan dan I/O disk, bukan CPU. `OkHttp` + `Kotlin Coroutines` + `java.nio.channels.FileChannel` sudah berjalan di layer native ART/Linux syscall tanpa overhead marshaling JNI, menjaga ukuran APK tetap sangat kecil (~4–8 MB), dan mempermudah integrasi `Scoped Storage` / `ForegroundService`.

### Library Inti yang Direkomendasikan (Minimalis & Teruji)
- **Networking:** `OkHttp` (connection pooling, HTTP/2, TLS efisien, retry/timeout presisi).
- **Concurrency:** `Kotlin Coroutines` & `StateFlow` / `Flow`.
- **Database Lokal:** `Room` (SQLite) untuk menyimpan metadata unduhan, status segmen, ETag/Last-Modified, dan riwayat.
- **Background Scheduling:** `WorkManager` (untuk antrean tertunda, mode Wi-Fi only, atau retry otomatis saat jaringan pulih).
- **UI & Navigasi:** `Jetpack Compose` + `Navigation Compose` + `Material Icons Extended` (atau vektor SVG minimal).
- **Dependency Injection (Opsional Ringan):** Manual DI container (`AppContainer`) untuk meminimalkan ukuran APK dan waktu cold-start, atau Hilt jika modul membesar.

---

## 4. Arsitektur Download Engine (ADM-Style)

Mengadaptasi konsep `SegDownload.cs` dari Luna Desktop ke ekosistem Android:

### A. Multi-Segment HTTP Range Engine
1. **Probe Awal (`HEAD` / `GET` `Range: bytes=0-0`):**
   - Cek dukungan `Accept-Ranges: bytes`, `Content-Length`, `ETag`, `Last-Modified`, dan `Content-Disposition` (nama file asli).
2. **Segmentasi Adaptif (Hemat Baterai & Koneksi):**
   - File `< 2 MB` atau server tidak mendukung `Range` → **1 koneksi** (menghindari overhead TLS handshake).
   - File `2 MB – 50 MB` → **4 segmen**.
   - File `> 50 MB` → **8 segmen** (maksimal **16 segmen** sesuai preferensi user).
3. **Crash-Safe Pause & Resume:**
   - File sementara disimpan sebagai `<nama>.lpart` (atau di app cache/SAF document) dengan tabel `download_segments` di Room (`startByte`, `endByte`, `currentOffset`, `etag`, `lastModified`).
   - Saat **Resume**, kirim `If-Range` / verifikasi `ETag` & `Last-Modified`. Jika berubah (link kedaluwarsa), tandai status *Link Expired* dan tawarkan fitur **Refresh Link** (mirip Luna Desktop) tanpa menghapus progres jika user memperbarui URL dari file yang sama.
4. **Parallel Queue:**
   - Default 2–3 unduhan paralel (dapat diatur 1–5) dengan throttling bandwidth opsional (token bucket per-chunk).

### B. Penangkapan Link & Media (IG, Medsos & Web — Arsitektur Hybrid 2-Tier)
- **Android Share Sheet (`ACTION_SEND`):** User cukup tekan **Share -> Luna** langsung dari aplikasi Instagram, TikTok, X, Threads, atau browser. Luna membuka *Media Picker Sheet* (untuk memilih semua foto dalam carousel atau memilih resolusi video).
- **Browser Download Intercept (`ACTION_VIEW`):** Menangkap link file langsung (`mp4`, `mkv`, `jpg`, `png`, `zip`, `pdf`, `apk`, dll.) saat user membuka link dari browser.
- **Clipboard Watcher (Opsional & Aman Privasi):** Android 10+ membatasi pembacaan clipboard di background. Luna hanya membaca clipboard **saat aplikasi dibuka/foreground** (atau lewat tombol cepat "Tempel Link"), menampilkan banner konfirmasi tanpa mengganggu.

Untuk mengunduh foto & video IG/Medsos tanpa membuat aplikasi berat, gunakan pendekatan **2-Tier** dan pemisahan **Gradle Product Flavors (`sideload` vs `play`)**:

1. **Tier 1 — Lightweight Native Extractors + WebView Session Sniffer (Core, ~6–10 MB APK):**
   - Parser HTTP/JSON ringan (Kotlin murni) untuk endpoint publik + **Built-in Android `WebView` Sniffer** (`shouldInterceptRequest` + script ringan) untuk menangkap URL foto resolusi asli (`.jpg`/`.webp`) & video (`.mp4`/`.m3u8`) langsung dari halaman tanpa menambah ukuran APK.
   - **Khusus Instagram (Anti Rate-Limit, Carousel & Stories):** mendukung *optional local WebView login* (cookie disimpan lokal di `CookieManager` perangkat, tidak pernah dikirim ke server luar) agar unduhan IG Reels, Carousel multi-foto/video, dan Stories tetap stabil saat endpoint anonim terkena limit.
2. **Tier 2 — On-Demand `yt-dlp` + `FFmpeg` (`youtubedl-android`) — Khusus Flavor `sideload`:**
   - Untuk link medsos kompleks (stream DASH audio+video terpisah atau situs lain di luar Tier 1), gunakan `youtubedl-android` (`yt-dlp` + `ffmpeg`) dengan build split **`arm64-v8a`** saja (~35–45 MB APK sideload) serta dukungan update `yt-dlp` di dalam aplikasi.
   - **Hemat RAM & Baterai:** proses `yt-dlp`/`ffmpeg` hanya dijalankan *on-demand* saat mengekstrak/muxing, lalu langsung dimatikan (**0 MB idle RAM**, **0% idle battery**). Transfer byte tetap memakai engine HTTP segmented Kotlin bila URL langsung tersedia.
3. **Pemisahan Gradle Product Flavors:**
   - `sideload`: Fitur penuh (ADM Segmented + IG/Medsos Native & WebView Extractor + opsional `yt-dlp`/`FFmpeg` + Dynamic Island overlay).
   - `play`: 100% patuh Google Play (ADM Segmented + Scoped Storage + General File/Media Manager, tanpa `yt-dlp` / tanpa klaim pengunduh YouTube atau platform berhak cipta, APK **4–8 MB**).

### C. Alur Cepat: Copy Link, Paste Link & Send to Luna (Silent Auto-Download)
- **Kendala OS Android 10+ (Fakta Teknis):** Mulai Android 10, sistem operasi memblokir pembacaan clipboard oleh background service biasa (`getPrimaryClip()` mengembalikan `null` jika aplikasi tidak sedang *foreground/focused*).
- **3 Jalur Input Cepat di Luna Android (Ringan & Hemat Baterai):**
  1. **Send to Luna (`ACTION_SEND`) + Silent Auto-Download (Paling Cepat & 0% Idle Battery):**
     - Dari IG / TikTok / X / Browser → tekan **Share → Luna** (bisa di-pin di atas Share Sheet).
     - Jika opsi **Auto-Download** aktif, Luna memakai *Transparent Activity* (`< 100 ms`) yang langsung memulai download di background + memunculkan **Dynamic Island / Notifikasi**, tanpa memindahkan user keluar dari IG atau browser.
  2. **Copy Link → Auto-Paste & Quick Settings Tile (100% Aman Play Store & Semua ROM):**
     - **Auto-Paste on Open:** begitu user copy link lalu membuka Luna, clipboard otomatis terbaca & langsung menawarkan/memulai download.
     - **Quick Settings Tile ("Luna Grab") / Tombol Paste di Notifikasi:** cukup 1 tap setelah copy link → *Transparent Activity* mendapat fokus sesaat, membaca clipboard, lalu langsung auto-download di background.
  3. **True Background Clipboard Monitor (Opsional Khusus Flavor `sideload`):**
     - Toggle opsional **"Background Clipboard Auto-Download"** di Settings (hanya hidup saat user mengaktifkannya agar tidak boros baterai).
     - Menggunakan izin ADB/Shizuku (`READ_CLIPBOARD_IN_BACKGROUND`) bila didukung ROM, dengan fallback otomatis ke Quick Settings Tile / Share Sheet jika diblokir ROM OEM. **Tidak memakai `AccessibilityService`** agar hemat baterai dan tidak melanggar kebijakan Google Play.

### C. Storage & Kategorisasi Otomatis
- **Scoped Storage (`MediaStore` API + SAF):**
  - Simpan Foto ke `Pictures/Luna`, Video ke `Movies/Luna`, dan file lain ke `Downloads/Luna/<Kategori>` menggunakan `MediaStore` (Android 10+).
  - Untuk folder kustom / SD Card, gunakan **Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE`)**.
  - **Hindari `MANAGE_EXTERNAL_STORAGE`**, karena sangat ketat ditolak Google Play untuk aplikasi downloader biasa.

---

## 5. Engineering untuk Ringan (RAM, APK, Baterai)

### Target Budget
- **Ukuran APK Release:** `4–8 MB` (aktifkan `isMinifyEnabled = true` R8 full mode, `isShrinkResources = true`, serta filter bahasa/ABI bila perlu).
- **RAM Aktif (saat download):** `< 25–40 MB`.
- **RAM Idle (antrean kosong/paused):** `0 MB` (tidak ada background service yang tetap hidup).
- **Cold Start:** `< 400 ms` (gunakan **Baseline Profiles** untuk Compose).

### Aturan Ketat Hemat Baterai
1. **On-Demand `ForegroundService` (`foregroundServiceType="dataSync"`):**
   - Service **hanya berjalan** saat ada minimal 1 unduhan berstatus *Downloading*.
   - Begitu seluruh antrean selesai, dijeda (*Paused*), atau gagal, panggil `stopForeground(STOP_FOREGROUND_REMOVE)` dan `stopSelf()` seketika.
2. **Zero Polling:**
   - Jangan pernah menggunakan `while(true)` atau timer periodik untuk mengecek koneksi internet atau status antrean.
   - Gunakan `ConnectivityManager.NetworkCallback` (reaktif dari OS) untuk mendeteksi perubahan Wi-Fi / seluler, dan `WorkManager` dengan `Constraints(requiredNetworkType = UNMETERED)` untuk mode *Wi-Fi Only*.
3. **Buffered Disk I/O:**
   - Gunakan buffer memori `256 KB – 512 KB` per segmen sebelum menulis ke `FileChannel`, mengurangi frekuensi wakeup flash storage dan CPU.
4. **Throttled Progress Updates (Anti-Battery Drain):**
   - Jangan emit update UI/notifikasi setiap `read()` socket!
   - Update `StateFlow` UI maksimal setiap **250–300 ms**.
   - Update `NotificationManager.notify()` maksimal **1–2 kali per detik (500–1000 ms)** agar SystemUI tidak boros baterai dan tidak terkena *rate-limit* notifikasi Android.
5. **WakeLock Minimalis:**
   - Gunakan `PARTIAL_WAKE_LOCK` dengan timeout aman hanya selama koneksi aktif jika user mengaktifkan opsi "Keep downloading when screen off", dan lepaskan segera di blok `finally`.

---

## 6. UI/UX Modern, Luna v3 Design System & Kontrol Bar Responsif

Desain Android mengadaptasi **Luna v3 (`design/luna-v3/tokens.css` & `DESIGN.md`)** agar terasa identik dengan Luna Desktop namun ergonomis untuk jempol di layar ponsel.

### Token Visual Luna v3 (Dark Utama & Light)
- **Dark Theme (Primary):**
  - Background/Panel: `#0E0B0F` | Card: `#110E13` | Nested Tile: `#1C181E` | Hover/Pressed: `#251F28`
  - Hairline Border: `rgba(255, 255, 255, 0.08)` | Row Divider: `rgba(255, 255, 255, 0.07)`
  - Accent: `#D8B4E8` (Lilac-Mauve) | Accent-2 (Progress/Gradient): `#BB89D2` | On-Accent: `#1A0F1F`
  - Text Primary: `#F5F1F7` | Muted: `#BFB6C3` | Faint: `#9C91A1`
- **Light Theme:**
  - Panel: `#F8F6F9` | Card: `#FBFAFC` | Tile: `#F1EEF2`
  - Accent: `#8D49AB` | Primary Action / Active Pill: `#141016` (teks putih) | Hero Card: `#121014`
- **Bentuk & Tipografi:**
  - Soft rounded rectangles (bukan pill penuh yang terlalu agresif): Card `20dp`, Tile `14dp`, Control/Button `12dp`, Inner `10dp`, Status Chip `8dp`.
  - Angka kecepatan, ukuran file, dan ETA wajib menggunakan **Tabular Figures (`fontFeatureSettings = "tnum"`)** agar angka tidak bergeser/bergetar saat berubah tiap detik.
  - **Tanpa live blur** pada list yang di-scroll (backdrop glow dibuat statis menggunakan gradient Compose agar scrolling tetap 60/120 fps mulus).

### Kontrol Bar Intuitif & Responsif
1. **Floating/Docked Live Control Bar (In-App):**
   - Muncul halus di bagian bawah layar (di atas Bottom Navigation) saat ada unduhan aktif/paused.
   - Menampilkan: ringkasan kecepatan total (mis. `12.4 MB/s`), jumlah aktif, tombol cepat **Pause All / Resume All**, **Speed Limit**, dan **Expand** (membuka *Bottom Sheet* antrean Live dengan log teknis ringkas & kontrol per-segmen).
2. **Aksi Cepat Per-Item:**
   - Tap untuk lihat detail/progres segmen, tombol ikon Pause/Resume/Retry langsung di sisi kanan row, serta swipe/long-press untuk Cancel/Delete/Open Folder dengan haptic feedback ringan.
3. **Notification Shade Control Bar:**
   - Notifikasi persisten bergaya bersih yang menampilkan nama file, progress bar, kecepatan, ETA, serta tombol aksi langsung **Pause / Resume** dan **Cancel** dari luar aplikasi.

### Strategi Notifikasi Dynamic Island di Android
Mengadaptasi referensi Dynamic Island ke Android secara aman dan hemat baterai menggunakan dua mode:
- **Mode A — Native Shade Notification (Default & 100% Aman Play Store):** Menggunakan `ForegroundService` + notifikasi progres Android standar (`RemoteViews` dark Luna v3) dengan tombol Pause/Resume/Cancel.
- **Mode B — Dynamic Island Overlay (Opsional di Sideload / Opt-in User):** Memakai floating window (`SYSTEM_ALERT_WINDOW`) yang diposisikan di area kamera punch-hole atas:
  - **Hanya muncul saat download aktif** (0% konsumsi baterai saat idle).
  - **Compact Pill (`~244×34 dp`):** Kecepatan (`18.4 MB/s`) + progres ringkas (`68%`).
  - **Tap-to-Expand (`~366×196 dp`):** Thumbnail media, judul, equalizer kecepatan, progress bar, dan 4 tombol kontrol (Speed Limit, Pause/Resume, Cancel, Open Queue).
  - **Completed Pill (`~366×74 dp`):** Notifikasi selesai singkat dengan tombol Share & Open sebelum otomatis menghilang.
