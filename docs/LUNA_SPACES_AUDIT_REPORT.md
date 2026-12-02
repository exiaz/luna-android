# Laporan Audit Mockup Luna Spaces (Revisi 2 → Revisi Kerja Lokal)

Tanggal audit: 2 Desember 2026  
Baseline mockup yang diaudit: [luna-spaces.html](../design/spaces-audit/luna-spaces.html) (SHA-256: `760e673bab59c776daf89f60a2e52c6a3499f972a4f7824696f848133eea2700`, tidak diubah)  
Revisi kerja lokal: [luna-spaces-revised.html](../design/spaces-audit/luna-spaces-revised.html)  
Referensi pemilik: `design/spaces-audit/reference-2.png` (utama) dan `design/spaces-audit/reference-1.png` (kedalaman kaca & hierarki)  
Rencana produk: [LUNA_UI_GRAND_PLAN.md](LUNA_UI_GRAND_PLAN.md) · Baseline Android: Luna 0.5.5 (`a08977d`, tidak diubah)

---

## 1. Ringkasan Eksekutif & Keputusan GO / NO-GO

- **Baseline Spaces Revisi 2 (`luna-spaces.html`): `NO-GO` untuk translasi langsung ke Jetpack Compose.**  
  Meskipun arah visual (palet charcoal + olive/indigo, kartu fokus cobalt, filter lime, dan dok melayang) sudah mendekati Reference 2, prototipe masih memiliki cacat fungsional dan aksesibilitas penting: tidak ada tombol kembali pada layar Detail di lebar ponsel, item yang dijeda menghilang dari filter `Aktif`, kapsul status menduplikasi progres pada layar `Unduhan` dan `Detail`, ikon navigasi kosong jika dibuka standalone tanpa host Lucide, serta target sentuh di bawah 48 dp.
- **Revisi Kerja Lokal (`luna-spaces-revised.html`): `GO` (bersyarat) sebagai acuan visual dan alur prototipe Compose Tahap 1**, dengan catatan seluruh perilaku perangkat nyata (rendering Instagram, sesi WebView, notifikasi foreground/lockscreen, refresh ikon launcher, dan kualitas unduhan mesin 0.5.5) **belum diuji** di perangkat Android dan tetap wajib melewati gerbang kualitas pada `LUNA_UI_GRAND_PLAN.md`.

---

## 2. Pemisahan Jenis Bukti

1. **Inspeksi Sumber (`luna-spaces.html`)**: pemeriksaan langsung kode HTML/CSS/JS pada snapshot SHA-256 `760e673...`.
2. **Observasi Render (Chrome Headless + CDP)**: pengukuran DOM (`getBoundingClientRect`, `getComputedStyle`, `scrollWidth`) dan tangkapan layar pada `360×780`, `390×844`, `560×800`, `580×800`, dan `960×860`.
3. **Perilaku Perangkat yang Belum Diuji**: seluruh perilaku runtime Android/WebView/OEM yang tidak dapat disimulasikan di browser desktop.

---

## 3. Temuan Audit Terprioritas (Baseline `luna-spaces.html`)

### [KRITIS-1] Tidak ada tombol Kembali di layar Detail pada lebar ponsel (360 px & 390 px)
- **Layar & state**: `Detail` pada viewport `360×780` dan `390×844` (saat `#right` disembunyikan).
- **Perilaku diharapkan**: Tersedia tombol kembali yang jelas di header Detail (mengikuti tombol tutup/kembali lingkaran kanan/kiri atas pada Reference 2) serta penanda tab aktif pada navigasi.
- **Perilaku teramati**: Tidak ada tombol kembali di area konten Detail (`hasBackButtonInContent: ["Kini", "Ringkasan", "Jeda unduhan"]`), dan tidak ada tombol navigasi bawah yang aktif (`navOnCount: 0`).
- **Bukti**:
  - *Inspeksi sumber*: `luna-spaces.html` baris 4 (`else if(tab==='Detail'){body=report()}`); aturan `.compact{display:none}` di CSS tidak pernah dipakai di DOM (`compactElements: 0`).
  - *Observasi render*: terverifikasi pada tangkapan layar `360×780` Detail (`navOnCount: 0`).
- **Perbaikan terkecil**: Tambahkan tombol kembali `48×48 px` di header `Detail` mode compact (`<=570px`) dan pertahankan sorotan tab `Unduhan` di dok bawah. (Sudah diterapkan di `luna-spaces-revised.html`).

### [KRITIS-2] Item yang dijeda menghilang dari filter `Aktif`
- **Layar & state**: `Unduhan` → filter `Aktif` setelah pengguna menekan `Jeda unduhan` pada `Senja Bromo`.
- **Perilaku diharapkan**: Item yang sedang dijeda tetap muncul di filter `Aktif` dengan status `Dijeda` agar pengguna dapat memantau dan melanjutkannya kembali.
- **Perilaku teramati**: `Senja Bromo` menghilang seluruhnya; daftar `Aktif` hanya menampilkan tile kosong `＋ Tambah tautan`.
- **Bukti**:
  - *Inspeksi sumber*: `luna-spaces.html` baris 4 menggunakan kondisi `((filter==='Aktif'&&(i||paused))||...)` yang menyembunyikan item `i===0` ketika `paused===true`.
  - *Observasi render*: pada `360×780` setelah jeda dan pindah ke `Aktif`, `cards` hanya berisi `["＋\nTambah tautan"]`.
- **Perbaikan terkecil**: Simpan `status` per objek item (`active` | `paused` | `queued`) dan tampilkan `active` serta `paused` pada filter `Aktif`. (Sudah diterapkan).

### [TINGGI-1] Kapsul status (`.isle`) menduplikasi progres di layar `Unduhan` dan `Detail`, serta tidak sinkron di mode lebar
- **Layar & state**: Semua layar (`Unduhan`, `Detail`, dan mode berdampingan `960×860`).
- **Perilaku diharapkan**: Sesuai `LUNA_UI_GRAND_PLAN.md` §3, island hanya muncul saat transfer aktif dan **layar lain** sedang terbuka, disembunyikan ketika antrean/detail sudah terlihat atau saat idle, dan dapat diketuk untuk membuka detail.
- **Perilaku teramati**: `.isle` (`↓ 68%` / `Ⅱ Dijeda`) selalu tampil di kedua perangkat termasuk di atas kartu `Senja Bromo 68%` pada `Unduhan` dan di atas `Progres transfer 68%` pada `Detail`. Pada `960×860` ketika kartu #1 (`Kabut pagi`, `0%`) dipilih di panel kanan, `.isle` di panel kanan tetap menampilkan `↓ 68%`. Selain itu, `.isle` berupa `<span>` statis yang tidak dapat diketuk.
- **Bukti**:
  - *Inspeksi sumber*: `top()` di `luna-spaces.html` baris 4 selalu merender `<span class="isle">`.
  - *Observasi render*: pada `960×860`, `leftIsle: "↓  68%"` dan `rightIsle: "↓  68%"` tampil bersamaan saat `rightTitle: "Dalam antrean"` untuk `Kabut pagi`.
- **Perbaikan terkecil**: Sembunyikan kapsul di `Unduhan` dan `Detail`; tampilkan sebagai tombol interaktif (`min-height: 48px`) di bawah status bar hanya pada `Browser`, `Pustaka`, `Pengaturan`, dan `Tambah` saat ada transfer `active`/`paused`. (Sudah diterapkan).

### [TINGGI-2] Ikon navigasi bawah kosong saat dibuka standalone tanpa host Lucide
- **Layar & state**: Semua layar saat `luna-spaces.html` dibuka langsung di browser tanpa runtime host ChatGPT Spaces.
- **Perilaku diharapkan**: Tombol dok bawah menampilkan ikon rumah, kompas, folder, dan roda gigi secara mandiri.
- **Perilaku teramati**: Keempat tombol dok bawah tampil sebagai lingkaran kosong (`svgCount: 0`, `textLen: 0`).
- **Bukti**:
  - *Inspeksi sumber*: `luna-spaces.html` baris 4 memakai `<i data-lucide="...">` dan `globalThis.lucide?.createIcons()`.
  - *Observasi render*: hasil audit standalone `390×844` mencatat `svgCount: 0` pada keempat tombol `nav button`.
- **Perbaikan terkecil**: Sertakan inline SVG bergaya Lucide pada `luna-spaces-revised.html` agar prototipe selalu dapat diaudit secara mandiri. (Sudah diterapkan).

### [TINGGI-3] Pilihan kosong pada Browser diam-diam tidak memberi umpan balik, dan CTA tidak menampilkan jumlah item
- **Layar & state**: `Browser` → `Pilih media` → hapus semua centang → tekan `Unduh pilihan`.
- **Perilaku diharapkan**: Sesuai `LUNA_UI_GRAND_PLAN.md` §2, picker menampilkan urutan, resolusi (atau `Resolusi belum diketahui`), tanda duplikat, tombol CTA dengan jumlah pilihan (`Unduh pilihan (N)`), serta menonaktifkan CTA / memberi pesan jelas bila 0 item dipilih.
- **Perilaku teramati**: Menekan `Unduh pilihan` saat 0 item dicentang tidak memberi pesan galat maupun menonaktifkan tombol (`btnDisabled: false`, `errorMsg: null`). Item juga tidak menampilkan urutan maupun info resolusi.
- **Bukti**:
  - *Inspeksi sumber*: handler `enqueue` langsung `if(!inputs.length)return;` tanpa menonaktifkan tombol atau menampilkan pesan.
  - *Observasi render*: terverifikasi pada `360×780` (`v360_browser_empty_selection`).
- **Perbaikan terkecil**: Perbarui teks tombol menjadi `Unduh pilihan (N)`, nonaktifkan tombol saat `N === 0`, tampilkan pesan bantu, urutan, metadata resolusi, penanda `Sudah ada`, dan tombol `Batal`. (Sudah diterapkan).

### [TINGGI-4] Target sentuh di bawah standar 48 dp dan teks kecil beropasitas rendah pada kartu cobalt
- **Layar & state**: `Unduhan`, `Detail`, `Browser`, dan `Pengaturan`.
- **Perilaku diharapkan**: Target sentuh minimal `48 dp` (`48 px` CSS pada 1x) dan rasio kontras teks biasa minimal `4,5:1` (`LUNA_UI_GRAND_PLAN.md` §1).
- **Perilaku teramati**: Tombol dok navigasi berukuran `44×43 px`, tombol tab filter (`Semua`, `Aktif`, `Menunggu`) berukuran `96×37 px`. Teks `<small>` memakai `font-size: 11px` dan `opacity: .82` di atas gradasi `#526de9`–`#4b60df`.
- **Bukti**:
  - *Inspeksi sumber*: CSS `nav button{width:44px;height:43px}`, `.tabs button{min-height:37px}`, `small{font-size:11px;opacity:.82}`.
  - *Observasi render*: terukur pada `360×780` (`v360_home.btns`).
- **Perbaikan terkecil**: Naikkan seluruh tombol dan baris pilihan interaktif ke minimal `48×48 px`, ukuran teks minimum `12px`, gelapkan gradasi cobalt ke `#3b52d4`–`#2d40b0`, dan pakai `#eef2ff` penuh tanpa `opacity` pada `<small>`. (Sudah diterapkan).

### [SEDANG-1] Ukuran judul `h2` dan breakpoint `@container` mengikuti lebar papan luar, bukan perangkat
- **Layar & state**: `Unduhan` pada `960×860` vs `360×780`, serta sekitar breakpoint `570 px`.
- **Perilaku diharapkan**: Tipografi di dalam layar ponsel tetap proporsional terhadap lebar kartu perangkat (`350–370 px`), bukan membesar saat layar papan luar melebar.
- **Perilaku teramati**: `h2` membesar dari `30px` (`360×780`) menjadi `42px` (`960×860`) karena `5.8cqw` merujuk ke `#luna-r3` yang memiliki `container-type: inline-size`. Pada lebar viewport `580×800`, `#right` masih `display: none` karena padding horizontal `#luna-r3` (`18px`) membuat lebar konten menjadi `562px <= 570px`.
- **Bukti**:
  - *Observasi render*: `v960_wide.leftH2FontSize: "42px"`, `bp_580.rightDisplay: "none"` (`r3W: 580`).
- **Perbaikan terkecil**: Pindahkan `container-type: inline-size` ke `.device` untuk skala tipografi (`h2` stabil di `26–27.5 px`) dan pindahkan padding luar ke `.pair`. (Sudah diterapkan).

### [SEDANG-2] Tile kosong `+ Tambah tautan` persisten di semua filter, dan antrean panjang mendorong dok ke bawah
- **Layar & state**: `Unduhan` pada filter `Aktif` / `Menunggu`, serta setelah menambahkan beberapa item dari Browser.
- **Perilaku diharapkan**: Tidak ada tile kosong persisten di filter yang sedang difilter, dan dok navigasi bawah selalu tetap berada di bagian bawah layar sementara daftar antrean dapat digulir.
- **Perilaku teramati**: Tile `＋ Tambah tautan` tetap muncul di `Aktif` dan `Menunggu`, dan tinggi `.device` terus memanjang seiring jumlah item (`721.75 px` setelah tambah 2 item) tanpa area gulir internal.
- **Bukti**:
  - *Inspeksi sumber*: `luna-spaces.html` baris 4 merender `.card.add` di luar kondisi filter dan tidak memiliki `overflow-y: auto` pada konten.
- **Perbaikan terkecil**: Ganti tile `+ Tambah tautan` di grid dengan satu tombol aksi `+` (`48×48 px`) di pojok kanan atas header `Unduhan` (sejalan dengan slot aksi kanan atas Reference 2), dan buat `.screen-body` dapat digulir di dalam `.device` ber tinggi tetap. (Sudah diterapkan).

### [SEDANG-3] Tidak ada penanda kartu terpilih di mode lebar, serta tidak ada kontrol antrean/selesai di Detail
- **Layar & state**: `960×860` mode berdampingan dan layar `Detail`.
- **Perilaku diharapkan**: Di mode lebar, kartu yang sedang dibuka di panel kanan ditandai jelas pada panel kiri; di `Detail`, item menunggu memiliki aksi antrean dan ada transisi selesai ke `Pustaka`.
- **Perilaku teramati**: Mengklik `Kabut pagi` menampilkan detailnya di kanan, tetapi panel kiri tidak menunjukkan kartu mana yang aktif dipilih (`selectedCardMarkedInLeft: false`). Item `Menunggu` tidak memiliki aksi di Detail, dan `.track` di CSS tidak pernah dipakai (`trackElements: 0`).
- **Perbaikan terkecil**: Tambahkan cincin seleksi `.is-selected` pada kartu aktif di mode lebar, aksi `Mulai sekarang` / `Hapus dari antrean` untuk item menunggu, serta `Simulasikan selesai` untuk memindahkan item ke `Pustaka`. (Sudah diterapkan).

---

## 4. Keputusan Audit: Navigasi & Titik Masuk Tambah Tautan

1. **Navigasi 4 tab (`Unduhan`, `Browser`, `Pustaka`, `Pengaturan`)**: Dipertahankan sesuai prototipe Spaces terbaru (menggantikan usulan awal 3 tab + ikon roda gigi di Grand Plan), karena memisahkan `Pengaturan` sebagai tujuan sejajar membuat ukuran target dok seragam (`48×48 px`) dan konsisten dengan 4 slot dok pada Reference 2.
2. **Satu titik masuk `+` di header `Unduhan`**: Menghilangkan duplikasi antara tombol `+` dan tile `+ Tambah tautan` yang sebelumnya memakan satu sel grid secara permanen di semua filter.

---

## 5. Hasil Verifikasi `luna-spaces-revised.html`

Pengujian otomatis CDP (`verify_revised.mjs`) dan inspeksi visual tangkapan layar pada `luna-spaces-revised.html` mengonfirmasi:
- **360×780 px**: `overflowX: false`, seluruh tombol & tab memiliki tinggi/lebar `>= 48 px` (`minBtnH: 48`, `minBtnW: 48`), 4 ikon SVG navigasi tampil tanpa CDN, `.isle-btn` tersembunyi di `Unduhan` dan `Detail`, tombol Kembali `48×48 px` tampil di `Detail`, jeda `Senja Bromo.mp4` tetap mempertahankan item di filter `Aktif` (`Dijeda · 68%`), empty selection di `Browser` menonaktifkan CTA (`Unduh pilihan (0)`) dan menampilkan pesan bantu, pilih 2 item menampilkan `Unduh pilihan (2)`, dan setelah enqueue 2 item dok tetap berada di dalam viewport (`navBottom: 752 <= 780`).
- **390×844 px**: `overflowX: false`, `h2FontSize: 27.552px`, `#right` tersembunyi (`none`).
- **960×860 px**: `overflowX: false`, `leftH2FontSize: 27.224px` (stabil, tidak membesar ke 42 px), panel kiri dan kanan tampil berdampingan (`rightDisplay: flex`), kartu terpilih (`id: 2`) memiliki tanda seleksi di panel kiri, dan nama file panjang tampil penuh di panel Detail kanan.
- **Catatan breakpoint `580 px` di Windows headless**: Karena lebar scrollbar vertikal sistem (~17 px) mengurangi ruang inline konten menjadi `~563 px <= 570 px`, transisi container query `>570px` baru aktif sekitar `588 px` lebar jendela pada browser dengan scrollbar klasik.

---

## 6. Perilaku Perangkat Android yang Belum Diuji (Wajib di Perangkat Nyata)

1. Rendering halaman Instagram nyata, kestabilan sesi login, rotasi, dan pemindaian WebView (`WebViewSnifferDialog.kt`) pada Android System WebView aktual.
2. Jalur masuk `Share → Luna`, penanganan URL invalid/duplikat, status offline, dan pembatasan akses clipboard background Android 10+.
3. Notifikasi ongoing foreground service, tampilan lockscreen privat, serta perilaku island/overlay di luar aplikasi.
4. Penggantian alias ikon launcher (`Lilac`, `Mono`, `Glow`) dan waktu refresh ikon pada launcher Android standar maupun HyperOS tanpa mematikan proses unduhan.
5. Verifikasi hash/resolusi/audio/MIME aktual hasil unduhan pada baseline mesin Luna 0.5.5 (`a08977d`).

---

## 7. Daftar Sinkronisasi ke ChatGPT Spaces Page

Karena penyuntingan dilakukan pada salinan kerja lokal [luna-spaces-revised.html](../design/spaces-audit/luna-spaces-revised.html), perubahan berikut perlu disalin kembali ke Spaces Page jika ingin menjadikan Spaces tetap kanonis:
1. CSS: pindahkan `container-type: inline-size` ke `.device`, tambahkan `.screen-body` gulir internal, gelapkan gradasi `.blue`, naikkan ukuran minimum teks ke `12px` dan target sentuh ke `48px`, serta tambahkan kelas `.is-selected` dan `.mini-track`.
2. HTML/JS: ganti `<i data-lucide>` dengan inline SVG (atau pertahankan `lucide` bila hanya untuk viewer Spaces), ubah data antrean menjadi objek status per item, sembunyikan `.isle-btn` di `Unduhan`/`Detail`, tambahkan tombol kembali di `Detail` compact, tombol `+` di header `Unduhan`, metadata & validasi pilihan kosong di `Browser`, serta pratinjau/status simulasi di `Pengaturan` dan `Pustaka`.

---

## 8. Revisi v2 (Mockup UI Lengkap & Kelayakan Implementasi Android)

Pembaruan lanjutan pada [luna-spaces-revised.html](../design/spaces-audit/luna-spaces-revised.html) menuntaskan bug visual dari tangkapan layar pemilik serta melengkapi seluruh alur fitur:

1. **Perbaikan Bug Visual Pengaturan & Dynamic Island**:
   - **Orb Pengaturan simetris (`38×38 px`, `round: true`)**: Menambahkan `aspect-ratio: 1/1`, `min-width/height`, dan `flex: 0 0 ...` agar ikon bulan sabit dan foto custom tidak pernah tertekan menjadi oval.
   - **Dynamic Island 1 baris (`isleSingleLine: true`, `pillSingleLine: true`)**: Nama file memakai `text-overflow: ellipsis` satu baris dan badge status memakai `white-space: nowrap; flex-shrink: 0`.
2. **In-App Browser ala Instagram / Threads**:
   - Tata letak penuh (*full-bleed*) dengan bilah krom tunggal (`←`, `→`, pill domain interaktif untuk beralih antara adegan *IG Carousel `@jelajah.bromo`* dan *Threads `@gunung.id`*, serta tombol `↻` dengan bilah pemuatan).
   - Konten post dapat digulir dengan indikator slide carousel (`1/3`) dan tombol melayang `↓ Pilih media (N)`.
3. **Pop-Up Media Picker Bottom-Sheet**:
   - Muncul di atas *backdrop blur* dengan animasi geser naik (`cubic-bezier(.22, 1, .36, 1)`), *drag handle*, tombol `Pilih semua` / `Batal pilih`, tombol tutup `×` (`48×48 px`), grid pratinjau 2 kolom (`#1`, `#2`, `#3` beserta resolusi dan penanda `Sudah ada`), serta footer `Batal` + `Unduh pilihan (N)` yang nonaktif saat 0 item dipilih.
4. **Dynamic Island Interaktif (Collapsed & Expanded)**:
   - Mengetuk kapsul membuka kartu kontrol cepat langsung di tempat (`Jeda` / `Lanjutkan`, `Buka detail`, dan `×` tutup) tanpa meninggalkan tab aktif, disertai sakelar di `Pengaturan` (`Island in-app`, `Pratinjau overlay luar`, `Notifikasi ongoing`, dan `Simulasi Share → Luna`).
5. **Logo Custom Menggunakan Foto Pengguna & Kelengkapan Fitur Lain**:
   - `Pengaturan → Ikon & Logo Custom` mendukung pilihan preset (`Lilac`, `Mono`, `Glow`) dan `Foto Custom (Galeri)` melalui `<input type="file" accept="image/*">` maupun tombol `Gunakan foto contoh`, lengkap dengan pratinjau *squircle* launcher dan pembaruan orb header Luna secara langsung.
   - `Tambah tautan` dan aksi file `Pustaka` (`Buka`, `Bagikan`, `Hapus`) kini juga memakai *bottom-sheet* yang konsisten, serta `Pustaka` dilengkapi pencarian dan chip filter tipe (`Semua`, `Foto`, `Video`, `Dokumen`).

### Catatan Kelayakan Teknis Android (Jujur terhadap Platform)

- **In-App Browser**: Dapat diterapkan penuh di Compose + Android `WebView` (mengubah `WebViewSnifferDialog.kt` menjadi tujuan layar penuh dengan penyimpanan state/riwayat per sesi dan pemindaian terisolasi per URL).
- **Dynamic Island**:
  - **Di dalam aplikasi**: Dapat diterapkan penuh sebagai overlay Compose di bawah `statusBarsPadding()` saat transfer aktif dan layar lain terbuka.
  - **Di luar aplikasi**: Untuk distribusi standar/Play menggunakan **Notifikasi Ongoing** (`DownloadForegroundService.kt`) dan **Android 16 Live Updates** bila perangkat mendukung; overlay melayang bebas memerlukan izin `SYSTEM_ALERT_WINDOW` khusus varian sideload.
- **Logo Custom Foto Pengguna**:
  - Foto dari galeri dapat langsung diterapkan sebagai **logo/avatar di dalam aplikasi** serta **pintasan foto di Home Screen** (`ShortcutManager.requestPinShortcut` dengan bitmap foto pengguna).
  - Ikon utama aplikasi di **App Drawer Android** tetap harus menggunakan resource yang dikemas dalam APK melalui `activity-alias` (`Lilac`, `Mono`, `Glow`), karena Android tidak mengizinkan aplikasi mengganti ikon APK di App Drawer dengan file gambar galeri secara dinamis.

### Ringkasan Verifikasi CDP v2 (`360×780`, `960×860`)
- `browser_collapsed`: `overflowX: false`, `isleSingleLine: true`, `pillSingleLine: true`, riwayat `Threads` ↔ `Back` ke `Instagram` berjalan.
- `picker`: `Pilih semua` menghasilkan `Unduh pilihan (3)`, pilihan kosong menonaktifkan CTA (`Unduh pilihan (0)`, `disabled: true`), dan setelah menambah 2 item dok bawah tetap terlihat (`dockVisible: true`).
- `island_expanded`: panel kontrol cepat terbuka dengan tombol `Jeda` dan `Buka detail`.
- `settings_orbs` & `header_custom_img`: seluruh 4 orb di Pengaturan berbentuk lingkaran simetris (`38×38 px`), dan menerapkan foto custom langsung memperbarui orb header (`<img>` aktif).
