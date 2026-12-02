# Luna Android · Rencana UI dan alur unduhan

Usulan desain, 2 Desember 2026. Baseline lokal 0.5.5, commit a08977d. [Mockup dua layar (lokal)](../design/luna-liquid-glass-concept.png). Angka progres dan media di gambar adalah data ilustrasi. Konsistensi Instagram, refresh ikon dan visibilitas island perlu dibuktikan di perangkat.

## 1. Satukan pekerjaan utama

Home saat ini membuka alur tambah URL dari tiga tempat (HomeScreen.kt baris 127, 189, 346) dan browser dari dua tempat (150, 400). LunaApp.kt baris 404 dan 421 juga memisahkan Home dan Live Queue. Usulan navigasi bawah: Unduhan, Browser, Pustaka. Pengaturan melalui roda gigi.

- Unduhan: satu input URL dengan aksi kirim; antrean aktif di bawahnya. Baris mengandung nama, progres dan satu aksi sesuai status. Detail membuka ukuran, ETA bila tersedia, dan kontrol lanjutan. Aksi massal hanya saat relevan. Hapus dock progres ketika antrean sudah terlihat.
- Terbaru di bawah antrean hanya untuk membuka hasil terakhir. Batasi ke dua atau tiga file, tanpa pencarian atau filter di sana. Pustaka memiliki pencarian, filter, buka, bagikan dan pengelolaan file. Saat antrean kosong, padatkan bagian antrean sampai satu baris; saat penuh, dahulukan antrean.
- Liquid glass: ambil navy dan panel biru es dari referensi, rim terang tipis pada lapisan atas, gradasi transparan dan pantulan lokal pada panel mengambang. Teks isi tetap di permukaan tenang. Gunakan material solid bergradasi jika blur mahal; jangan memproses seluruh WebView tiap frame. Gambar gunung pada konsep adalah ilustrasi, bukan syarat wallpaper.
- Persetujuan desain: tinjau pada lebar 360 dan 390 dp, font sistem besar, target sentuh minimal 48 dp, rasio kontras teks biasa minimal 4,5:1, TalkBack dan reduced motion. Uji keyboard terbuka, antrean kosong, penuh, serta nama file panjang.

## 2. Pulihkan kontinuitas Browser

WebViewSnifferDialog.kt mempunyai lifecycle WebView, mobile user-agent eksplisit, dan aksi post. Rekam perilaku 0.5.5 untuk feed → post → carousel → kembali, login, rotasi dan pindah tab. Catat versi Android System WebView dan kondisi sesi; pakai akun uji. Pisahkan perubahan layout halaman IG, hilangnya scroll/sesi, dan jank saat pemindaian. Penyebab belum terkonfirmasi.

Jadikan browser tujuan penuh. Satu bilah alamat, konten mendapat tinggi tersisa. Pertahankan URL, riwayat dan posisi saat berganti tab; pulihkan setelah proses dibuat ulang sejauh WebView mendukungnya. Tampilkan satu aksi “Pilih media” ketika halaman punya kandidat relevan. Sheet menampilkan urutan, thumbnail, resolusi bila diketahui, pilihan item, dan satu tombol dengan jumlah pilihan. Abaikan hasil scan lama setelah navigasi. Ukur waktu hingga picker siap dan frame lambat sebelum/sesudah. Pastikan post sebelumnya tidak ikut terunduh.

## 3. URL masuk dan notifikasi

Toggle sideload saat ini membalik MutableStateFlow di LunaApp.kt baris 501–503. Tampilan ON belum membuktikan ada pembaca clipboard yang bekerja di background. Jadikan Share → Luna jalur utama: terima URL saat dibagikan, simpan pekerjaan sekali, lalu kembalikan pengguna ke aplikasi asal. Tile Luna Grab atau tempel saat Luna fokus melayani alur copy. Uji share saat proses mati, URL invalid, kiriman ganda, dan penanganan saat offline. Beri status “menunggu jaringan” bila sesuai. Pengguna tetap dapat sengaja mengunduh file yang sama lagi.

Android 10+ membatasi akses clipboard aplikasi biasa tanpa fokus. Foreground service atau WorkManager saja tidak menyelesaikannya. Untuk sideload, investigasi kapabilitas istimewa secara terpisah pada OS/OEM target. Tampilkan status tersedia, perlu setup, atau tidak didukung berdasarkan pengujian akses aktual. Jangan menjanjikan bahwa ADB/Shizuku otomatis memberikan izin tersebut. Jangan simpan isi clipboard lain. [Android clipboard](https://developer.android.com/privacy-and-security/risks/secure-clipboard-handling)

DownloadForegroundService.kt baris 344–353 sudah memiliki progres, pause/resume semua, dan cancel semua. Pertahankan satu notifikasi ongoing per antrean. Ringkas: nama atau jumlah aktif, persen bila ukuran diketahui. Diperluas: byte, kecepatan, Jeda/Lanjutkan; untuk banyak item, ketuk membuka antrean sebelum pembatalan massal. Event selesai membuka hasil, gagal memberi alasan dan Coba lagi. Update senyap selama progres; lindungi nama file pada lock screen privat.

Island di dalam Luna muncul di bawah inset status bar saat transfer aktif dan layar lain sedang terbuka. Ketuk untuk detail, lalu arahkan ke antrean. Sembunyikan ketika antrean terlihat atau idle. Pada banyak transfer, tampilkan jumlah aktif; jangan tampilkan persen gabungan bila total byte tidak diketahui. Di luar Luna, gunakan shade sebagai dasar. Evaluasi overlay sideload opt-in sesuai handoff secara terpisah dengan uji izin, cutout, rotasi, sentuhan, dan penghentian service. Live Updates Android hanya untuk aktivitas yang memenuhi kriteria; periksa kelayakan, versi SDK dan kebijakan OEM sebelum menjanjikan chip sistem. [Android Live Updates](https://developer.android.com/develop/ui/views/notifications/live-update)

## 4. Kualitas media dan fungsi dasar

Bekukan baseline 0.5.5 sebelum memindahkan entry point. Gunakan input deterministik dengan beberapa rendition, URL preview terpisah, carousel campuran, dan video dengan audio. Bandingkan Share, Tempel dan Browser: media terpilih, urutan, jumlah, resolusi, rasio, durasi, audio dan MIME aktual. Untuk foto Original, bandingkan hash dengan bytes dari rendition sumber yang sama. Metadata tidak tersedia ditulis “Resolusi belum diketahui”. Jangan beri label “asli” untuk preview atau mengasumsikan kualitas unggahan yang tidak ditawarkan platform. Konversi format memerlukan pilihan eksplisit. Pertahankan kebijakan pemilihan yang telah bekerja; ubah extractor hanya bila fixture membuktikan regresi.

Audit fungsi dasar menurut perjalanan pengguna: tambah → antre → jeda → lanjut → selesai → buka/bagikan. Verifikasi juga retry per item, URL kedaluwarsa, ruang habis, file hasil dipindah, kehilangan jaringan, serta pemulihan setelah process death. Catat per fungsi: sudah lulus, gagal, atau belum diuji. Implementasikan hanya celah yang ditemukan.

## 5. Ganti ikon dari Pengaturan

Luna sudah mendaftarkan alias Lilac, Mono dan Glow (AndroidManifest.xml baris 37–75). AppIconSwitcher.apply mengaktifkan pilihan lalu menonaktifkan alias lain. LunaApp.kt baris 453–471 menerapkan pilihan saat diketuk dan kemudian menawarkan buka ulang task. getLaunchIntentForPackage dapat menghasilkan null; alur sekarang tetap memanggil finishAffinity.

Gunakan alur Pengaturan → Ikon aplikasi → pratinjau preset → Terapkan dan buka ulang. Terapkan satu kali saat konfirmasi, resolusi tujuan peluncuran harus valid sebelum menutup task. Untuk API 33+ gunakan setComponentEnabledSettings agar perubahan alias atomik; API 26–32 aktifkan dan periksa alias tujuan lebih dulu, lalu nonaktifkan lainnya, pulihkan jika gagal. Setelah kembali, baca ulang status alias dari PackageManager. Buka ulang activity tanpa mematikan proses unduhan. Cache launcher bisa tertinggal.

Ikon launcher utama memakai resource yang dikemas di APK. Untuk foto galeri, pertahankan fitur shortcut sebagai “Buat pintasan foto” dengan penjelasan bahwa ini menambah ikon di Home. Preset tetap dapat dipakai dari app drawer. Hindari menyembunyikan semua alias sebagai default. Uji Lilac → Glow → Mono → Lilac, batal, upgrade, restart saat mengunduh, dan shortcut lama pada launcher Android standar dan HyperOS. Catat waktu refresh serta perbedaan home screen dan app drawer. [Activity alias](https://developer.android.com/guide/topics/manifest/activity-alias-element) · [PackageManager](https://developer.android.com/reference/android/content/pm/PackageManager#setComponentEnabledSettings(java.util.List))

## Urutan pengerjaan

| Tahap | Hasil yang dapat ditinjau | Syarat lanjut |
|---|---|---|
| 0 | Rekaman masalah 0.5.5, fixture kualitas, inventaris fungsi | Hasil referensi tersedia untuk ketiga jalur masuk |
| 1 | Prototipe Compose Unduhan, Browser dan Pustaka dari mockup | Satu aksi utama per konteks, ukuran kecil dan font besar lolos |
| 2 | Browser, picker dan capture terhubung ke mesin lama | Kembali ke IG mempertahankan konteks; tidak ada media salah post, duplikat atau penurunan kualitas |
| 3 | Notifikasi, island dalam aplikasi dan penggantian ikon | State sesuai antrean setelah rotasi/relaunch, fallback terlihat, satu alias preset aktif, unduhan bertahan |
| 4 | Uji perangkat, perbaikan fitur dasar yang gagal, keputusan overlay/clipboard khusus sideload | Build play dan sideload lulus pemeriksaan terkait; hasil perangkat dan keterbatasan OEM tercatat |
