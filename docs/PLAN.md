# Rencana Pengembangan & Rilis: Luna Android

Dokumen ini berisi roadmap pengembangan bertahap (M0–M5), rencana distribusi **Sideload APK**, dan panduan lengkap persiapan rilis ke **Google Play Store**.

---

## 1. Roadmap Pengembangan (Milestones)

### M0 — Layout Reference, Mockup Mobile & Project Scaffold
- Mengumpulkan referensi layout dari pemilik proyek di `luna-android/design/`.
- Membuat mockup HTML/CSS mobile (`390 x 844`) dengan token Luna v3 Dark & Light untuk memvalidasi tata letak sebelum menulis kode Compose:
  - Halaman Utama / **Downloads** (Link input + tombol Download, Hero status/storage, Live & Recent list, **Bottom Control Bar**).
  - **Live Queue Sheet** (detail segmen, kecepatan total, speed limit slider).
  - **Browser / Media Sniffer** (opsional ringan berbasis WebView).
  - **Settings** (Tema Dark/Light, folder penyimpanan, maks paralel, maks segmen, Wi-Fi only).
- Inisialisasi proyek Gradle + Kotlin + Jetpack Compose di `luna-android/`.

### M1 — Core Segmented Download Engine
- Implementasi HTTP probe (`HEAD` / `Range: bytes=0-0`), validasi `ETag` & `Last-Modified`.
- Implementasi multi-segment downloader (`OkHttp` + `FileChannel` + buffer 256–512 KB).
- Skema database `Room` (`downloads`, `download_segments`, `history`) + crash-safe `.lpart` resume.
- Unit test untuk segment splitting, pause/resume, dan penanganan server tanpa dukungan `Range`.

### M2 — Background Service, Battery Guards & Responsive Control Bar
- Implementasi `DownloadForegroundService` (`dataSync`) dengan lifecycle *auto-stop* saat antrean kosong/paused.
- Throttling update UI (250 ms) dan notifikasi (1 Hz) + tombol aksi Pause/Resume/Cancel di notifikasi.
- Implementasi **Bottom Live Control Bar** di Compose yang responsif (60/120 fps, `@Immutable` state, `tnum` figures).
- Integrasi `WorkManager` dan `ConnectivityManager.NetworkCallback` untuk mode Wi-Fi Only & auto-retry.

### M3 — IG & Social Capture, Categorization, Speed Limit & Storage
- Flow **Share-to-Luna (`ACTION_SEND`) dari IG & Medsos** + `ACTION_VIEW` (browser link) → *Silent Auto-Download Activity* (`< 100 ms`, langsung jalan di BG tanpa keluar dari IG/browser) atau *Media/Carousel Picker Sheet*.
- **Auto-Paste on Foreground**, **Quick Settings Tile ("Luna Grab")** untuk 1-tap grab setelah copy link, serta toggle opsional **Background Clipboard Monitor** (khusus flavor `sideload` via ADB/Shizuku, tanpa `AccessibilityService`).
- **Tier 1 Native Extractor + WebView Session Sniffer** (termasuk opsi login lokal IG di `WebView` untuk stabilitas Reels, Carousel, dan Stories).
- Konfigurasi **Gradle Product Flavors (`sideload` vs `play`)** + integrasi opsional `youtubedl-android` (`yt-dlp` + `ffmpeg` *on-demand*, khusus flavor `sideload`).
- Penyimpanan aman via `MediaStore` (Downloads/Pictures/Movies) dan `SAF` untuk folder kustom.
- Speed limiter (token bucket) & fitur Refresh Link untuk URL yang kedaluwarsa.

### M4 — Sideload Release & Profiling
- Build flavor `sideload` (`./gradlew assembleSideloadRelease`) dengan optimasi R8 (`isMinifyEnabled = true`, `isShrinkResources = true`) & Baseline Profiles.
- Pengukuran nyata via `adb`:
  - Ukuran APK: core/play `4–8 MB`, sideload dengan `yt-dlp` (`arm64-v8a`) `~35–45 MB`.
  - RAM aktif `< 40 MB`, RAM idle `0 MB`.
  - Konsumsi baterai & wakeups (`adb shell dumpsys batterystats`).
- Build Signed Release APK untuk instalasi sideload.

### M5 — Google Play Store Preparation & Release
- Build varian `play` (`./gradlew bundlePlayRelease` -> AAB, tanpa `yt-dlp`, verifikasi 100% kepatuhan kebijakan Play Store).
- Pemenuhan seluruh syarat administrasi, deklarasi teknis, dan Closed Testing sebelum rilis publik.

### Roadmap Opsional (setelah UI dan fungsi stabil)
- **Verifikasi arm64 di perangkat fisik:** APK rilis sideload sudah arm64-only (~56 MB) dan hanya diperiksa isi paketnya; emulator di host x86 tidak bisa menjalankan image ARM64. Uji di ponsel arm64: start, unduhan yt-dlp, island dengan lubang kamera nyata, ganti ikon di launcher, migrasi database dari data unduhan asli.
- Opsi ukuran APK: pertimbangkan App Bundle/split per ABI bila distribusi diperluas.
- Pemantauan baterai dan RAM saat unduhan berjalan lama (profiling di perangkat nyata).

---

## 2. Rencana Sideload (Tahap Awal / Pribadi)

1. **Signing Keystore Lokal:**
   - Buat keystore rilis (`luna-release.jks`) dan simpan di luar repo (tidak pernah di-commit ke Git).
   - Simpan path & password di `local.properties` atau environment variable.
2. **Build Release APK (Flavor Sideload):**
   - Jalankan `./gradlew assembleSideloadRelease` untuk menghasilkan APK sideload teroptimasi R8.
3. **Instalasi ke Perangkat:**
   - Via USB/Wi-Fi debugging: `adb install -r app/build/outputs/apk/sideload/release/app-sideload-release.apk`
   - Atau transfer langsung file `.apk` ke HP dan aktifkan *Install unknown apps* untuk file manager.
4. **Update Mandiri (Opsional):**
   - Dapat menambahkan pengecekan versi ringan ke GitHub Releases (JSON manifest + SHA-256) khusus untuk build sideload.

---

## 3. Rencana Upload ke Google Play Store (Checklist Lengkap)

Meskipun tahap awal menggunakan sideload, struktur kode dan izin aplikasi dirancang agar langsung memenuhi syarat Google Play berikut:

### A. Akun & Persyaratan Pengujian (Wajib untuk Akun Personal)
- **Google Play Console Account:** Registrasi akun developer ($25 sekali bayar) + verifikasi identitas (KTP/Paspor & nomor telepon).
- **Aturan Akun Personal Baru:** Google mewajibkan **Closed Testing dengan minimal 12 tester yang opt-in secara aktif selama 14 hari berturut-turut** sebelum tombol *Apply for Production* terbuka. (Siapkan 12+ rekan/perangkat uji sejak awal M4).

### B. Persyaratan Teknis Build
- **Format Paket:** Wajib **AAB (Android App Bundle)** dari flavor Play (`./gradlew bundlePlayRelease`), bukan APK.
- **Play App Signing:** Aktifkan Play App Signing di Play Console (upload key terpisah dari app signing key).
- **Target API Level:** Wajib menargetkan API level terbaru yang disyaratkan Play Store (minimal **Target SDK 35 / Android 15**).
- **64-bit Support:** Jika tidak memakai library native C/C++/Rust, Kotlin murni otomatis memenuhi syarat 64-bit.

### C. Deklarasi Izin Sensitif (Sangat Penting untuk Downloader)
1. **`FOREGROUND_SERVICE_DATA_SYNC`:**
   - Wajib mengisi deklarasi penggunaan di Play Console (**App content -> Foreground service permissions**).
   - Google meminta **video demo singkat (Screen Recording)** yang menunjukkan aplikasi memulai unduhan, notifikasi persisten muncul di status bar, dan pengguna bisa mengontrol/menghentikan proses tersebut.
2. **`POST_NOTIFICATIONS` (Android 13+):**
   - Minta izin secara kontekstual (saat user pertama kali memulai download), jelaskan bahwa izin diperlukan untuk menampilkan progres dan kontrol background.
3. **Storage Compliance:**
   - **JANGAN** ajukan `MANAGE_EXTERNAL_STORAGE` (All Files Access), karena hampir pasti ditolak untuk app downloader. Gunakan `MediaStore` + `SAF` (`ACTION_OPEN_DOCUMENT_TREE`).
4. **Kebijakan Konten & Hak Cipta:**
   - Build Play Store **tidak boleh** mempromosikan atau menyediakan fitur download dari YouTube atau bypass DRM/platform berhak cipta. Posisikan aplikasi sebagai *General File & Media Download Manager* untuk file dan URL yang diizinkan pengguna.

### D. Kepatuhan Kebijakan & Store Listing
- **Privacy Policy:** Sediakan URL Privacy Policy publik (bisa di-host gratis via GitHub Pages) yang menjelaskan bahwa Luna Android bekerja lokal di perangkat tanpa mengumpulkan/mengirim data pribadi ke server eksternal.
- **Data Safety Form:** Isi formulir Data Safety di Play Console (nyatakan jika tidak ada data yang dikumpulkan/dibagikan ke pihak ketiga).
- **Content Rating (IARC):** Isi kuesioner rating usia di Play Console.
- **Aset Store Listing:**
  - App Icon: `512 x 512 px` (PNG, 32-bit).
  - Feature Graphic: `1024 x 500 px` (JPG/PNG).
  - Screenshots: Minimal 2–4 screenshot ponsel (aspek 9:16, mis. `1080 x 1920` atau `1080 x 2400`) dalam tema Dark/Light Luna v3.
  - Deskripsi singkat & lengkap yang akurat dan tidak mengandung *keyword stuffing* (hindari menyebut merek pesaing seperti "IDM" atau "ADM" secara berlebihan di judul/deskripsi).

### E. Strategi Rilis Bertahap (Staged Rollout)
1. **Internal Testing:** Uji crash & flow izin di perangkat sendiri.
2. **Closed Testing (14 hari):** Penuhi syarat 12 tester aktif + kumpulkan feedback UI/baterai.
3. **Production Staged Rollout:** Mulai dari **10% -> 50% -> 100%** sambil memantau *Android Vitals* (Crash rate & ANR rate) di Play Console.
