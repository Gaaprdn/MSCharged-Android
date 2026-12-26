# Roadmap Performa MSCharged Android

_Terakhir diperbarui: 2026-12-26 (berdasarkan repo `origin/main` commit `feb5fd8`)_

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

## Hasil ukur terbaru (`frame-times_20261224_*.csv`, match saja `arena != Menus`)
| Sesi CSV | Frame match | FPS | p50 | p90 | p99 | game CPU | FIFO | parse wait | GPU wait | Pipe baru |
|---|---:|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| `113301_9549` | 3.937 | **59,0** | **16,7** | 20,4 | 28,6 | 9,57 | 4,12 | 3,06 | 0,04 | 0 |
| `113934_11939` | 11.423 | **59,5** | **16,7** | 19,8 | 23,3 | 9,25 | 3,91 | 2,38 | 0,23 | 3 |
| `135021_21463` | 6.259 | **59,3** | **16,7** | **18,5** | **23,5** | **8,45** | **2,45** | **1,38** | **0,03** | **0** |

## Fase 0: Ambil source Aurora
- [x] Tambahkan step upload artifact `aurora-patched` di akhir `.github/workflows/build.yml` (commit `24a18ac`).
- [x] Jalankan **Actions → build**, lalu unduh artifact `aurora-patched` (`aurora-patched_(1)-8ksiec.zip`, 383 file; `lib/gx/decode_memo.hpp` terkonfirmasi sudah masuk).

## Fase 1: Ukur ulang
- [x] `StrikersStorage.copyRechargedLog()` sudah menyalin `frame-times_*.csv` dan `*.profraw` ke `PrdnID/Strikers/logs/` (commit `89796f9`).
- [x] Data CSV match > 3 menit sudah terkumpul (`113934`: 11.423 frame, 59,5 FPS; `135021`: 6.259 frame, 59,3 FPS).
- [ ] Ulangi tes dengan layar terkunci **60 Hz**, hemat baterai mati, HP dingin, dan catat RAM awal/akhir (log terbaru masih terbaca mode `45.00 Hz` dengan `vsync off`).

## Fase 2: PGO + ThinLTO
- [x] Siapkan infrastruktur CMake, runtime flush profil, dan skrip merge (`AndroidPgoLto.cmake`, `pgo_runtime.cpp`, `scripts/merge_pgo.sh` di commit `012e36d`).
- [x] Tambah input `workflow_dispatch` (`pgo_mode`, `thinlto`, `pgo_profile`) di `.github/workflows/build.yml` (`83d6c44`) dan salin otomatis `*.profraw` di `StrikersStorage.java` (`89796f9`).
- [x] Build instrumentasi `pgo_mode: generate` **sukses** (`feb5fd8`) dengan cakupan target `mscharged` saja (ternyata **tidak** mencakup Aurora/GX/FIFO; lihat di bawah).
  - _Catatan: instrumentasi `recharged_game_eu.so` sementara ditunda karena `-fprofile-generate` pada modul game memunculkan simbol undefined `DesireUpdate& DesireUpdate::operator=<int>(int)` (`_ZN12DesireUpdateaSIiEERS_T_`) yang ditangkap stub `abort()` di `libstubs.so`._
- [x] Tes pertama Build 1 (`feb5fd8`, 2026-12-25): match 2:32 selesai tanpa crash di layar 60 Hz, tetapi **tidak menghasilkan data**. Penyebab (dari membaca kode): `std::_Exit` melewati penulisan `.profraw`; pencatatan frame Android tertahan `IsFrameLogEnabled()` yang selalu `false`; flag PGO hanya mengenai sumber target `mscharged`, bukan library statisnya (Aurora dan runtime).
- [~] Perbaikan ketiganya sudah ditulis, **belum teruji lewat build**. CI juga bisa menggabungkan `pgo/*.profraw` sendiri saat `pgo_mode: use`.
- [ ] Build `pgo_mode: generate` (manual), lalu pastikan `configure.log` memuat baris `Android PGO/LTO:` berisi target `aurora_*`.
- [~] Profil kini juga ditulis tiap 30 detik; CI memeriksa instrumentasi; mode build push diatur lewat `pgo/MODE` (belum teruji).
- [ ] Pasang APK hasil build tersebut, mainkan beberapa pertandingan (60 Hz, termasuk Mega Strike), keluar normal via **`QUIT RECHARGED`**, lalu ambil `pgo_*.profraw` dari `PrdnID/Strikers/logs/`.
- [ ] Upload `pgo_*.profraw` ke folder `pgo/` di repo (penggabungan dilakukan CI).
- [ ] Build ulang dengan profil (`pgo_mode: use`, `thinlto: true`), lalu bandingkan p50 dan p90 terhadap hasil `135021` (59,3 FPS, p50 16,7 / p90 18,5 ms).

_Catatan tambahan: CI saat ini masih membangun ke-4 modul region (`_us`, `_eu`, `_jp`, `_kr`) padahal Android hanya mengemas `recharged_game_eu.so` — bisa dipangkas nanti agar build jauh lebih cepat._

### Hasil PGO + ThinLTO (2026-12-25, commit `95a6cfd`, `frame-times_20261225_131507_30960.csv`)
- [x] Build `use` berhasil dan stabil: 58,4 FPS, p50 16,8 / p90 19,7 / p99 27,6 ms, maksimum 48,7 ms (match Vice, sekitar 5 menit, layar 45 Hz).
- Efek PGO **belum dibuktikan** (beban draw call berbeda dari `135021`); pembandingan dilewati atas keputusan pemilik proyek.
- [~] Build otomatis memakai `use` + ThinLTO (`pgo/MODE`). Permintaan 60 FPS pada surface ditambahkan di `GameActivity` (belum teruji).
- Jika kode native banyak berubah, rekam ulang profil dengan `generate`.

## Fase 3: Port `decode_memo` dari B2H
- [x] Sambungkan `decode_memo.hpp` ke `command_processor.cpp` dan `gx.cpp` sebagai patch baru di `recharged/patches/aurora/` (`0139-memoize-gx-array-rebind-and-bind-group-lookup.patch`, commit `012e36d`).
- [x] Periksa apakah patch MSCharged sudah punya optimasi serupa (sudah dicatat di header patch `0139`: XF register sudah ditangani di `store_xf_f32()`, `SourceDigestMemo` sengaja dilewati agar tidak berisiko tekstur basi; patch FIFO `0005`, `0007`, `0008`, `0010` dari `aurora-switch` juga sudah diport sebagai `0140` dan `0141`).
- [~] Waktu FIFO turun dari patokan awal **6,67 ms** menjadi **2,45 ms** (`135021`); tinggal konfirmasi grafis tidak rusak di build terbaru (`feb5fd8`).

### FPS drop di cutscene, replay, selebrasi (2026-12-26)
- [x] Penyebab pemicu: DRS cutscene (maks. 720p) sudah ada tetapi tidak pernah aktif, karena status match hanya dibaca saat `scene_count > 0` (saat match kosong kecuali pause). Log sesi 06:53 tidak memuat satu pun baris `cutscene DRS`.
- [~] Perbaikan di `original_game.cpp` (ikut memeriksa `in_match`), **belum teruji lewat build**.
- [ ] Tes di HP: log harus memuat `Display: cutscene DRS cap -> 720p`; kirim `frame-times_*.csv` bila masih drop.

- [~] `.profraw` kini dipindahkan (bukan disalin) ke `PrdnID/Strikers/logs/`, agar file lama tidak muncul lagi (belum teruji).

## Rilis 0.1.1 (rilis resmi pertama)
- [~] Versi diubah ke 0.1.1 (`versionCode` 2), belum teruji lewat build.
- [~] Lencana/tautan komunitas Discord dan bagian Discord di Settings dihapus permanen.
- [ ] Pasang 4 secret keystore baru di GitHub, lalu build.
- [ ] Uji pemasangan bersih di HP, lalu buat GitHub Release dengan tag `v0.1.1`.

### Ikon, identitas, dan menu (2026-12-26)
- [~] Ikon baru, paket `recomp.PrdnID.MSCharged`, nama `MSCharged`, teks versi 0.1.1.
- [~] Gameplay digabung ke Settings (tab GAMEPLAY).
- [~] Unlock all meminta password, dengan disclaimer dan tautan Telegram.
- [~] `debuggable="false"`; mode dev lewat ketuk VERSION 10x (Settings > Credits) dan kode.
- [x] README rilis (termasuk bagian Legal dengan repo build) ditulis ulang.
- [ ] Uji semuanya lewat build.

### Perbaikan build (2026-12-26)
- [x] Build gagal di `launcher/main.cpp`: `kQuickGuide`/`kManual` ikut terhapus bersama `community.h`; dipulihkan.
- [~] Link Telegram di dialog Unlock all menjadi `t.me/PrdnID`.
- [ ] Build ulang (tahap link, Java, dan kemas APK belum pernah tercapai).

### Android 8+ (2026-12-26)
- [~] `minSdk` 26, target NDK `android-26`, izin penyimpanan untuk Android 8-10, `backtrace()` hanya API 33+. Belum teruji build.
- [ ] Uji di HP Android 8-12; GPU harus mendukung Vulkan 1.1.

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
