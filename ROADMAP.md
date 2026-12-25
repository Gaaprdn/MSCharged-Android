# Roadmap Performa MSCharged Android

_Terakhir diperbarui: 2026-12-25 (berdasarkan repo commit `012e36d` + branch lokal `fase2-pgo-thinlto` commit `43457d9`)_

## Target
- 60 FPS stabil (waktu frame di bawah 16,7 ms) saat pertandingan ramai.
- Tidak crash dan RAM tidak terus naik selama 30 menit.

## Patokan awal (Pixel 7a, Mali-G710, rekaman 40,1 detik)
| Ukuran | Nilai |
|---|---|
| FPS rata-rata | 46,1 |
| Waktu frame p50 / p90 / p99 | 20,8 / 31,9 / 42,6 ms |
| Thread game (CPU) | 13,06 ms per frame |
| Thread FIFO membaca perintah GX | 6,67 ms per frame |
| Thread game menunggu FIFO | 4,01 ms per frame |
| Menunggu GPU | hampir 0 ms |
| Pipeline baru saat main | 0 |

Kesimpulan sementara: hambatan utama di CPU. Sesi ini memakai layar 45 Hz, vsync mati, dan performance mode aktif, jadi perlu diukur ulang.

> Catatan tes terbaru (`012e36d`, `recharged-73p2sn.log`): 656 pipeline siap dengan `0 demand misses`, match 3:13 selesai dan keluar bersih tanpa crash, namun layar masih `45.00 Hz`, `vsync off`, dan frame timing tercatat `fewer than two frames recorded`.

## Fase 0: Ambil source Aurora
- [x] Tambahkan step upload artifact `aurora-patched` di akhir `.github/workflows/build.yml` (commit `24a18ac`).
- [x] Jalankan **Actions → build**, lalu unduh artifact `aurora-patched` (`aurora-patched_(1)-8ksiec.zip`, 383 file; `lib/gx/decode_memo.hpp` terkonfirmasi sudah masuk).

## Fase 1: Ukur ulang
- [ ] Layar 60 Hz, hemat baterai mati, HP dingin, pengaturan sama di setiap tes.
- [ ] Rekam pertandingan minimal 3 menit, termasuk Mega Strike.
- [ ] Simpan `frame-times_*.csv`, `recharged.log`, dan catatan RAM awal/akhir.
  - _Catatan: di APK `012e36d`, `frame-times_*.csv` tidak muncul di `PrdnID/Strikers/logs/` karena `StrikersStorage.copyRechargedLog()` belum menyalinnya. Sudah diperbaiki di branch lokal `fase2-pgo-thinlto` (`43457d9`). Cek juga isi CSV nanti karena log `012e36d` mencatat `fewer than two frames recorded`._

## Fase 2: PGO + ThinLTO
- [x] Siapkan infrastruktur CMake, runtime flush profil, dan skrip merge (`AndroidPgoLto.cmake`, `pgo_runtime.cpp`, `scripts/merge_pgo.sh` di commit `012e36d`).
- [x] Perbaiki target modul game asli (`mscharged_original_frontend_module_eu/_us/_jp/_kr`, bukan hanya `mscharged_original_loading_module`), salin otomatis `*.profraw`, dan tambah input `workflow_dispatch` (`pgo_mode`, `thinlto`, `pgo_profile`) di `.github/workflows/build.yml` (branch lokal `fase2-pgo-thinlto`, commit `43457d9`).
- [ ] Push perubahan ke GitHub (termasuk `.github/workflows/build.yml`).
- [ ] Buat build instrumentasi (`pgo_mode: generate`, `thinlto: false`), mainkan beberapa pertandingan (keluar normal via `QUIT RECHARGED`), ambil `pgo_*.profraw` dari `PrdnID/Strikers/logs/`.
- [ ] Gabungkan profil dengan `scripts/merge_pgo.sh` menjadi `pgo/default.profdata`, lalu upload ke repo.
- [ ] Build ulang dengan profil (`pgo_mode: use`, `thinlto: true`), lalu bandingkan p50 dan p90.

Catatan: kode game ada di modul terpisah (`recharged_game_eu.so`), dan target tersebut sudah dimasukkan di `AndroidPgoLto.cmake` pada branch `fase2-pgo-thinlto`.

## Fase 3: Port `decode_memo` dari B2H
- [x] Sambungkan `decode_memo.hpp` ke `command_processor.cpp` dan `gx.cpp` sebagai patch baru di `recharged/patches/aurora/` (`0139-memoize-gx-array-rebind-and-bind-group-lookup.patch`, commit `012e36d`).
- [x] Periksa apakah patch MSCharged sudah punya optimasi serupa (sudah dicatat di header patch `0139`: XF register sudah ditangani di `store_xf_f32()`, `SourceDigestMemo` sengaja dilewati agar tidak berisiko tekstur basi; patch FIFO `0005`, `0007`, `0008`, `0010` dari `aurora-switch` juga sudah diport sebagai `0140` dan `0141`).
- [ ] Bandingkan waktu "reading GX commands" (dengan CSV frame-time 60 Hz yang valid) dan pastikan grafis tidak rusak.

## Fase 4: Sisa hambatan
- [ ] Selidiki thread game saat frame 45-55 ms.
- [ ] `rgba8_tile` hanya jika profil menunjukkan konversi tekstur berat.
- [ ] Pipeline cache hanya jika muncul pipeline yang terlewat (saat ini `0 demand misses`).

## Fase 5: Stabilisasi
- [ ] Main 30 menit dan pantau RAM serta suhu (pernah tercatat 4,9 GB).
- [ ] Port `lib/gfx/memory_guard.{cpp,hpp}` dan `lib/vulkan/vk_memory_stats.h` dari **B3H (`sb3utage-indo`)** untuk:
  - Memantau penggunaan memori Vulkan (VMA, texture, target, buffer, staging bytes, `oomEvents`/`oomRecovered`).
  - Memangkas cache tekstur & pipeline saat menerima `onTrimMemory` dari Android atau saat `VK_ERROR_OUT_OF_DEVICE_MEMORY`.
  - Log penggunaan memori berkala selama sesi 30 menit dan mode low-RAM otomatis untuk HP ≤ 4 GB.
- [ ] Uji di HP Adreno juga.
- [ ] Buang patch yang tidak memberi hasil terukur.
- [ ] Cek lisensi kode B2H dan B3H yang disalin sebelum rilis (catatan: `0139` ditulis sebagai clean-room MIT-compatible port; cek lisensi GPLv3 sebelum menyalin langsung dari B3H/B2H).
- [ ] Jika nanti menurunkan syarat minimum ke Android 10 (Fase 6), tinjau perbedaan varian `aurora10/` milik **B2H**.

## Fase 6: Jadi versi ponsel sepenuhnya

### Kontrol
- [ ] Semua aksi game bisa dimainkan dengan sentuhan, tanpa Wii Remote atau keyboard.
- [ ] Ganti gerakan goyang dan pointer (mis. menepis Mega Strike) dengan geser/tap.
- [ ] Editor tata letak tombol: posisi, ukuran, transparansi.
- [ ] Dukungan gamepad; tombol sentuh otomatis sembunyi saat gamepad dipakai.
- [ ] Getar HP dan opsi giroskop.

### Tampilan
- [ ] Menu besar dan ramah jari; sembunyikan opsi desktop (window, fullscreen, hotkey F1/F2, Discord).
- [ ] Rasio 20:9 tanpa gambar gepeng (bukan `stretch`); HUD aman dari notch.
- [ ] Perbaiki font launcher yang gagal dimuat (`LiberationSans-Bold.ttf`, `Roboto-Medium.ttf`).

### Sistem Android
- [ ] Pemilih file disc pertama kali, tanpa harus menaruh file di folder tertentu.
- [ ] Pause otomatis saat ada telepon atau pindah aplikasi; lanjut tanpa crash.
- [ ] Tombol Back membuka menu pause.
- [ ] Backup dan impor save.
- [ ] Preset grafis otomatis sesuai HP, plus mode hemat baterai 30 FPS.

### Online dan rilis
- [ ] Sertakan `libcurl` agar fitur online dan laporan pertandingan bisa jalan.
- [ ] Ikon, nama aplikasi, dan keystore rilis tetap.
- [ ] Turunkan syarat minimum dari Android 13 ke 10-12 hanya jika teruji stabil.

Selesai jika: pemain baru bisa memasang APK, memilih file game, dan menamatkan satu pertandingan hanya dengan HP.

## Fase 7: Hapus proyek Switch dan PC (Android saja)
Kerjakan setelah build Android stabil. Hapus sedikit demi sedikit, build ulang setiap langkah.

- [ ] Simpan cadangan lewat branch atau tag sebelum menghapus.
- [~] Sebelum menghapus `patches/aurora-switch/`, periksa patch optimasi FIFO (0003-0008) dan 0010. _(Catatan: `0005`, `0007`, `0008`, dan `0010` sudah diport ke `patches/aurora/0140` & `0141` di commit `012e36d`; sisa `0003`, `0004`, `0006` perlu dicek sebelum dihapus.)_
- [ ] Hapus `patches/aurora-switch/`, `patches/dawn-switch/`, `patches/uam/` (jika hanya dipakai Switch).
- [ ] Hapus `cmake/Switch*.cmake` dan source khusus Switch.
- [ ] Hapus preset, installer, dan alat rilis Windows, Linux, macOS, dan Steam Deck.
- [ ] Bersihkan pemanggilan file yang dihapus di `CMakeLists.txt` dan `CMakePresets.json`.
- [ ] Perbarui README.

Jangan hapus: `patches/aurora/` (dipakai build Android), kode bersama di `src/`, dan alat yang dijalankan di komputer saat build. Simpan juga file lisensi.

Catatan: setelah dipangkas, mengambil pembaruan dari Recharged asli akan lebih sulit.

## Referensi: B2H dan strikers-droid
Perbandingan dari membaca source, belum diuji dengan benchmark.

### Performa, dari B2H (masuk Fase 3 dan 4)
- [x] `decode_memo` sudah diport sebagai `patches/aurora/0139-memoize-gx-array-rebind-and-bind-group-lookup.patch`.
- [ ] `rgba8_tile` (NEON) hanya jika konversi tekstur terbukti berat.

### Perbaikan Android, dari strikers-droid (masuk Fase 3)
- [ ] Bandingkan `tools/aurora-local-changes.patch` dengan artifact `aurora-patched`.
- [ ] Ambil hanya perbaikan yang relevan, satu patch per tahap, lalu ukur ulang.

### Versi ponsel, dari strikers-droid (masuk Fase 6)
- [ ] Pelajari editor tombol sentuh dan label tombol yang berubah sesuai situasi bola.
- [ ] Pelajari pemilih file disc, dukungan gamepad, preset grafis, dan tombol berbagi log.
- [ ] Rancang sendiri gesture Wii seperti menepis Mega Strike (tidak ada di versi GameCube).

Sebelum menyalin kode, cek lisensi tiap file. Kode game hasil rekonstruksi dan komponen pihak ketiga tidak otomatis bebas dipakai.
