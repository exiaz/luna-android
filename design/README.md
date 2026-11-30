# Luna Android — Design & Layout Reference

Folder ini menyimpan referensi layout dari pemilik proyek serta mockup HTML/CSS mobile (`390 x 844`) sebelum diimplementasikan ke Jetpack Compose.

## Fokus Saat Ini: Dark Mode (v3)
- **Mockup Aktif:** [luna-android-dark.html](luna-android-dark.html) — menggabungkan **Dark Bento Home Layout** dengan **Dynamic Island Notification States** (Compact, Expanded Control Card, Download Complete, dan Native Shade fallback) menggunakan token **Luna v3 Dark**.
- Buka `luna-android-dark.html` di browser untuk mencoba toggle interaktif Dynamic Island (`Compact` / `Expanded` / `Complete`) dan kontrol bar.

## Alur Kerja UI (Mockup-First)
1. Terima gambar/sketsa referensi layout dari pemilik proyek (file `.png` otomatis di-ignore oleh Git).
2. Buat mockup HTML/CSS mobile (`390 x 844`) dengan mengadaptasi token **Luna v3** (`../../design/luna-v3/tokens.css`).
3. Review tata letak, kontras, hierarki, dan ergonomi jempol (terutama **Bottom Control Bar** dan **Dynamic Island**).
4. Terjemahkan ke komponen Jetpack Compose (`Theme.kt`, `Color.kt`, `Shape.kt`, `Type.kt`).

## Ringkasan Token Luna v3 untuk Android
- **Dark (Primary):**
  - Ground/Panel: `#0E0B0F` | Card: `#110E13` | Tile: `#1C181E` | Hover: `#251F28`
  - Accent: `#D8B4E8` | Accent-2: `#BB89D2` | On-Accent: `#1A0F1F`
  - Text: `#F5F1F7` | Muted: `#BFB6C3` | Faint: `#9C91A1`
  - Border/Rule: `rgba(255,255,255,0.08)` / `rgba(255,255,255,0.07)`
- **Light:**
  - Panel: `#F8F6F9` | Card: `#FBFAFC` | Tile: `#F1EEF2`
  - Accent: `#8D49AB` | Primary/Active Pill: `#141016` | Hero Card: `#121014`
  - Text: `#141016` | Muted: `#5F5463` | Faint: `#6E6573`
- **Corner Radius (Soft Rounded Rectangles):**
  - Card: `20dp` | Tile: `14dp` | Control/Button: `12dp` | Inner: `10dp` | Status Pill: `8dp`
- **Angka:** Wajib `tnum` (tabular figures) untuk kecepatan, ukuran file, dan ETA.

## v4 UX audit (2026-11-30)
- [ux-audit-v4-mockup.html](ux-audit-v4-mockup.html): Beranda dengan kolom tempel nyata, onboarding 3 langkah, Antrean (gagal+Coba lagi+Urungkan), empty state, dialog konfirmasi. Semua teks Indonesia, target sentuh >=48dp.
