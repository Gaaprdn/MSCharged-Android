# MSCharged-Android

Proyek mandiri Android untuk **Mario Strikers Charged (Recharged)** bergaya **Street2-Android** (`ekstrak` + `build`).
Seluruh source code **`recharged/`** sudah berada langsung di dalam repo ini dan **sudah ter-patch untuk Android** (termasuk perbaikan sentuh/geser pointer Wii & default performa Android).

## Struktur Proyek

```text
.github/workflows/
  ekstrak.yml       # Mengekstrak mscharged.zip ke repo, memproses HAPUS.txt, commit & push
  build.yml         # Build langsung dari recharged/ + kemas & tandatangani APK Android
recharged/          # Seluruh source code Recharged (sudah ter-patch Android)
  recharged_pins.json # Pin versi submodule extern/* untuk build
android/
  AndroidManifest.xml
  java/
    dev/encounter/aurora/AuroraSurface.java
    id/uji/recharged/
      GameActivity.java
      LauncherActivity.java
      StrikersStorage.java
      TouchControlsOverlay.java  # Kontrol sentuh + drag/tap pointer Wii
scripts/
  fetch_submodules.py # Mengambil extern/* submodule sesuai pin saat build CI
  check_symbols.sh    # Cek simbol libmain.so dan recharged_game_eu.so
  generate_stubs.py   # Generator stub simbol + redirect logcat
  build_apk.sh        # Kemas DEX, native libs, manifest, dan sign APK
  patch_android.py    # Arsip skrip patch yang sudah diterapkan ke recharged/
HAPUS.txt             # Opsional: daftar file lama untuk dihapus saat ekstrak
```

## Cara Pakai Workflows

1. **Workflow `ekstrak`** (`.github/workflows/ekstrak.yml`):
   - Upload file `.zip` **dengan nama apa saja** ke root repo (atau jalankan manual lewat **Actions → ekstrak**).
   - Otomatis mengekstrak semua `.zip` di root (folder `.github/` dilewati), menghapus file `.zip`, memproses `HAPUS.txt`, lalu commit & push.
   - Setelah selesai, workflow `build` otomatis berjalan.

2. **Workflow `build`** (`.github/workflows/build.yml`):
   - Tidak lagi men-clone `previouslevelgames/recharged.git` karena semua file `recharged/` sudah ada langsung di repo.
   - Hanya mengambil library pihak ketiga (`extern/*`) sesuai pin di `recharged/recharged_pins.json` (seperti Dawn, SDL, Aurora, FreeType, dll.).
   - Hasil APK diunggah sebagai artifact **`MSCharged-apk`** (`MSCharged.apk`) beserta log di **`log-dan-simbol`**.

## Opsional: Release Keystore Secrets
Tambahkan secrets berikut di repo GitHub jika ingin APK menggunakan keystore tetap:
- `KEYSTORE64`
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Jika tidak diisi, workflow otomatis memakai keystore uji sementara.

## Catatan File Game
File disc game **`Strikers.rvz` / `.iso` / `.wbfs`** (`R4QP01`) tetap **tidak** disimpan di repo maupun APK; letakkan di folder `PrdnID/Strikers/` di HP Anda.
